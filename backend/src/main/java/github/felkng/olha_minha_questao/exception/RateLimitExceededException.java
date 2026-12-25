package github.felkng.olha_minha_questao.exception;

public class RateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(long retryAfterSeconds) {
        super(buildMessage(retryAfterSeconds));
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    private static String buildMessage(long seconds) {
        long safeSeconds = Math.max(1L, seconds);
        String unit = safeSeconds == 1L ? "segundo" : "segundos";
        return "Você atingiu o limite de solicitações. Aguarde " + safeSeconds + " " + unit + " antes de tentar novamente.";
    }
}
