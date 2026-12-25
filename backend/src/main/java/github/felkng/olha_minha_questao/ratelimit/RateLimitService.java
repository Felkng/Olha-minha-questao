package github.felkng.olha_minha_questao.ratelimit;

import github.felkng.olha_minha_questao.exception.RateLimitExceededException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
@Slf4j
public class RateLimitService {

    private static final int CLEANUP_EVERY_N_CALLS = 256;

    private final boolean enabled;
    private final int maxRequests;
    private final long windowSeconds;
    private final Clock clock;

    private final Map<RateLimitAction, Object> actionLocks = new EnumMap<>(RateLimitAction.class);
    private final ConcurrentHashMap<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();
    private final AtomicLong callCounter = new AtomicLong(0);

    @Autowired
    public RateLimitService(
            @Value("${app.rate-limit.ai.enabled:true}") boolean enabled,
            @Value("${app.rate-limit.ai.max-requests:1}") int maxRequests,
            @Value("${app.rate-limit.ai.window-seconds:30}") long windowSeconds
    ) {
        this(enabled, maxRequests, windowSeconds, Clock.systemUTC());
    }

    public RateLimitService(boolean enabled, int maxRequests, long windowSeconds, Clock clock) {
        this.enabled = enabled;
        this.maxRequests = Math.max(1, maxRequests);
        this.windowSeconds = Math.max(1L, windowSeconds);
        this.clock = clock != null ? clock : Clock.systemUTC();
        for (RateLimitAction action : RateLimitAction.values()) {
            this.actionLocks.put(action, new Object());
        }
    }

    public void checkAndConsume(RateLimitAction action, Long userId, String clientIp) {
        if (!enabled || action == null) {
            return;
        }

        String userKey = userId != null ? buildKey(action, "user", String.valueOf(userId)) : null;
        String ipKey = (clientIp != null && !clientIp.isBlank()) ? buildKey(action, "ip", clientIp.trim()) : null;

        if (userKey == null && ipKey == null) {
            return;
        }

        Object lock = actionLocks.get(action);
        synchronized (lock) {
            Instant now = clock.instant();
            Instant cutoff = now.minusSeconds(windowSeconds);

            long userRetry = userKey != null ? computeRetryAfterSeconds(userKey, now, cutoff) : 0L;
            long ipRetry = ipKey != null ? computeRetryAfterSeconds(ipKey, now, cutoff) : 0L;

            long retryAfter = Math.max(userRetry, ipRetry);
            if (retryAfter > 0L) {
                log.warn("Rate limit atingido para acao={} userId={} ip={} retryAfter={}s",
                        action, userId, clientIp, retryAfter);
                throw new RateLimitExceededException(retryAfter);
            }

            if (userKey != null) {
                recordRequest(userKey, now);
            }
            if (ipKey != null) {
                recordRequest(ipKey, now);
            }

            if (callCounter.incrementAndGet() % CLEANUP_EVERY_N_CALLS == 0) {
                evictExpiredBuckets(cutoff);
            }
        }
    }

    private long computeRetryAfterSeconds(String key, Instant now, Instant cutoff) {
        Deque<Instant> timestamps = buckets.get(key);
        if (timestamps == null || timestamps.isEmpty()) {
            return 0L;
        }

        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.pollFirst();
        }

        if (timestamps.size() < maxRequests) {
            return 0L;
        }

        Instant oldestActive = timestamps.peekFirst();
        Instant unlockAt = oldestActive.plusSeconds(windowSeconds);
        long remainingMillis = Duration.between(now, unlockAt).toMillis();
        if (remainingMillis <= 0L) {
            return 1L;
        }
        return (remainingMillis + 999L) / 1000L;
    }

    private void recordRequest(String key, Instant now) {
        buckets.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
    }

    private void evictExpiredBuckets(Instant cutoff) {
        buckets.entrySet().removeIf(entry -> {
            Deque<Instant> deque = entry.getValue();
            if (deque == null || deque.isEmpty()) {
                return true;
            }
            Instant newest = deque.peekLast();
            return newest == null || !newest.isAfter(cutoff);
        });
    }

    private String buildKey(RateLimitAction action, String scope, String identifier) {
        return action.name() + ":" + scope + ":" + identifier;
    }
}
