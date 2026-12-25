package github.felkng.olha_minha_questao.ratelimit;

import github.felkng.olha_minha_questao.domain.entity.AnswerKeyCache;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.repository.AnswerKeyCacheRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.ai.QuestionHintResponseDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedAnswerKeyResponseDTO;
import github.felkng.olha_minha_questao.exception.RateLimitExceededException;
import github.felkng.olha_minha_questao.service.AiTutorService;
import github.felkng.olha_minha_questao.service.ExamParserService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiRateLimitCacheBypassTest {

    @Test
    void generateHintSkipsRateLimitWhenHintIsCached() {
        QuestionRepository questionRepository = Mockito.mock(QuestionRepository.class);
        QuestionAttemptRepository attemptRepository = Mockito.mock(QuestionAttemptRepository.class);
        UserRepository userRepository = Mockito.mock(UserRepository.class);
        RateLimitService rateLimitService = Mockito.mock(RateLimitService.class);

        Question question = Question.builder()
                .id(100L)
                .enunciado("Enunciado teste")
                .aiHint("Dica salva no banco")
                .build();
        when(questionRepository.findById(100L)).thenReturn(Optional.of(question));

        AiTutorService service = new AiTutorService(
                "http://localhost:8001",
                "storage/images",
                questionRepository,
                attemptRepository,
                userRepository,
                new ObjectMapper(),
                rateLimitService
        );

        QuestionHintResponseDTO res = service.generateHint(100L, 1L, "127.0.0.1");

        assertEquals("Dica salva no banco", res.getHint());
        verify(rateLimitService, never()).checkAndConsume(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    void generateHintEnforcesRateLimitWhenHintIsNotCached() {
        QuestionRepository questionRepository = Mockito.mock(QuestionRepository.class);
        QuestionAttemptRepository attemptRepository = Mockito.mock(QuestionAttemptRepository.class);
        UserRepository userRepository = Mockito.mock(UserRepository.class);
        RateLimitService rateLimitService = Mockito.mock(RateLimitService.class);

        Question question = Question.builder()
                .id(101L)
                .enunciado("Enunciado sem cache")
                .aiHint(null)
                .build();
        when(questionRepository.findById(101L)).thenReturn(Optional.of(question));
        doThrow(new RateLimitExceededException(30L))
                .when(rateLimitService).checkAndConsume(RateLimitAction.AI_HINT, 1L, "127.0.0.1");

        AiTutorService service = new AiTutorService(
                "http://localhost:8001",
                "storage/images",
                questionRepository,
                attemptRepository,
                userRepository,
                new ObjectMapper(),
                rateLimitService
        );

        RateLimitExceededException ex = assertThrows(
                RateLimitExceededException.class,
                () -> service.generateHint(101L, 1L, "127.0.0.1")
        );
        assertEquals(30L, ex.getRetryAfterSeconds());
        verify(rateLimitService).checkAndConsume(RateLimitAction.AI_HINT, 1L, "127.0.0.1");
    }

    @Test
    void parseAnswerKeySkipsRateLimitOnCacheHitAndPropagatesOnCacheMiss() {
        AnswerKeyCacheRepository cacheRepository = Mockito.mock(AnswerKeyCacheRepository.class);
        ExamParserService parserService = new ExamParserService(
                "http://localhost:8001",
                cacheRepository,
                new ObjectMapper()
        );

        String cachedPayload = "{\"answers\":[{\"identifier\":\"1\",\"correctAlternative\":\"A\"}],\"extractionEngine\":\"ai\"}";
        when(cacheRepository.findByFileHash(anyString()))
                .thenReturn(Optional.of(AnswerKeyCache.builder().payloadJson(cachedPayload).build()));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "gabarito.pdf",
                "application/pdf",
                "pdf-bytes".getBytes(StandardCharsets.UTF_8)
        );

        AtomicInteger hookCalls = new AtomicInteger(0);
        ParsedAnswerKeyResponseDTO cachedRes = parserService.parseAnswerKeyPdf(file, null, null, hookCalls::incrementAndGet);
        assertEquals(1, cachedRes.getAnswers().size());
        assertEquals(0, hookCalls.get());

        when(cacheRepository.findByFileHash(anyString())).thenReturn(Optional.empty());
        RateLimitExceededException ex = assertThrows(
                RateLimitExceededException.class,
                () -> parserService.parseAnswerKeyPdf(file, null, null, () -> {
                    throw new RateLimitExceededException(50L);
                })
        );
        assertEquals(50L, ex.getRetryAfterSeconds());
    }
}
