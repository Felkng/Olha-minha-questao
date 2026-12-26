package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Alternative;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.QuestionAttempt;
import github.felkng.olha_minha_questao.domain.entity.QuestionImage;
import github.felkng.olha_minha_questao.domain.entity.QuestionType;
import github.felkng.olha_minha_questao.domain.entity.TextualReference;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeRequestDTO;
import github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeResponseDTO;
import github.felkng.olha_minha_questao.dto.ai.LatestDiscursiveAttemptDTO;
import github.felkng.olha_minha_questao.dto.ai.MistakeReviewRequestDTO;
import github.felkng.olha_minha_questao.dto.ai.MistakeReviewResponseDTO;
import github.felkng.olha_minha_questao.dto.ai.QuestionHintResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.ratelimit.RateLimitAction;
import github.felkng.olha_minha_questao.ratelimit.RateLimitService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class AiTutorService {

    private final RestClient restClient;
    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository questionAttemptRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final Path imagesDir;

    @Autowired
    public AiTutorService(
            @Value("${app.pdf-worker.url:http://localhost:8001}") String workerUrl,
            @Value("${app.storage.images-dir:storage/images}") String imagesDirStr,
            QuestionRepository questionRepository,
            QuestionAttemptRepository questionAttemptRepository,
            UserRepository userRepository,
            ObjectMapper objectMapper,
            RateLimitService rateLimitService
    ) {
        this.questionRepository = questionRepository;
        this.questionAttemptRepository = questionAttemptRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.rateLimitService = rateLimitService;
        this.imagesDir = Paths.get(imagesDirStr).toAbsolutePath().normalize();

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(15).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(120).toMillis());

        this.restClient = RestClient.builder()
                .baseUrl(workerUrl)
                .requestFactory(factory)
                .build();
    }

    @Transactional
    public QuestionHintResponseDTO generateHint(Long questionId) {
        return generateHint(questionId, null, null);
    }

    @Transactional
    public QuestionHintResponseDTO generateHint(Long questionId, Long userId, String clientIp) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + questionId));

        if (question.getAiHint() != null && !question.getAiHint().isBlank()) {
            log.debug("Retornando dica em cache do banco para questao {}", questionId);
            return QuestionHintResponseDTO.builder()
                    .hint(question.getAiHint())
                    .build();
        }

        if (rateLimitService != null) {
            rateLimitService.checkAndConsume(RateLimitAction.AI_HINT, userId, clientIp);
        }

        Map<String, Object> payload = buildBaseQuestionPayload(question);

        try {
            QuestionHintResponseDTO res = restClient.post()
                    .uri("/ai/question-hint")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(QuestionHintResponseDTO.class);

            if (res == null || res.getHint() == null || res.getHint().isBlank()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Não foi possível gerar uma dica no momento.");
            }
            question.setAiHint(res.getHint().trim());
            questionRepository.save(question);
            return res;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao gerar dica com IA para questao {}", questionId, e);
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível gerar a dica no momento. Tente novamente em instantes."
            );
        }
    }

    @Transactional(readOnly = true)
    public LatestDiscursiveAttemptDTO getLatestDiscursiveAttempt(Long questionId, Long userId) {
        if (userId == null) {
            return null;
        }
        List<QuestionAttempt> attempts = questionAttemptRepository.findByQuestionIdAndUserIdOrderByCreatedAtDesc(questionId, userId);
        for (QuestionAttempt qa : attempts) {
            if (qa.getDiscursiveAnswer() != null && !qa.getDiscursiveAnswer().isBlank()) {
                return LatestDiscursiveAttemptDTO.builder()
                        .attemptId(qa.getId())
                        .answerText(qa.getDiscursiveAnswer())
                        .score(qa.getDiscursiveScore())
                        .feedback(deserializeGradeQuietly(qa.getDiscursiveFeedbackJson()))
                        .createdAt(qa.getCreatedAt())
                        .build();
            }
        }
        return null;
    }

    @Transactional(readOnly = true)
    public MistakeReviewResponseDTO reviewMistake(Long questionId, MistakeReviewRequestDTO req) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + questionId));

        Alternative selected = resolveAlternative(question,
                req != null ? req.getSelectedAlternativeId() : null,
                req != null ? req.getSelectedAlternativeLetter() : null);
        Alternative correct = resolveCorrectAlternative(question);

        if (selected == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Alternativa selecionada não encontrada.");
        }
        if (correct == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Esta questão não possui gabarito definido para revisão.");
        }

        Map<String, Object> payload = buildBaseQuestionPayload(question);
        payload.put("selectedAlternativeIdentifier", selected.getIdentifier());
        payload.put("selectedAlternativeText", selected.getText());
        payload.put("correctAlternativeIdentifier", correct.getIdentifier());
        payload.put("correctAlternativeText", correct.getText());

        try {
            MistakeReviewResponseDTO res = restClient.post()
                    .uri("/ai/review-mistake")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(MistakeReviewResponseDTO.class);

            if (res == null || res.getCorrectReasoning() == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Não foi possível revisar a questão no momento.");
            }
            return res;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao revisar erro com IA para questao {}", questionId, e);
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível gerar a revisão no momento. Tente novamente em instantes."
            );
        }
    }

    @Transactional
    public DiscursiveGradeResponseDTO gradeDiscursive(
            Long questionId,
            DiscursiveGradeRequestDTO req,
            Long userId,
            boolean persistAttempt
    ) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + questionId));

        String answerText = req != null && req.getAnswerText() != null ? req.getAnswerText().trim() : "";
        if (answerText.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escreva sua resposta antes de solicitar a correção.");
        }

        DiscursiveGradeResponseDTO grade = callWorkerGradeDiscursive(question, answerText);

        if (persistAttempt) {
            User user = userId != null ? userRepository.findById(userId).orElse(null) : null;
            String feedbackJson = serializeQuietly(grade);
            QuestionAttempt attempt = QuestionAttempt.builder()
                    .question(question)
                    .isCorrect(grade.getScore() != null && grade.getScore() >= 60)
                    .isFirstAttempt(true)
                    .timeSpentSeconds(req != null ? req.getTimeSpentSeconds() : null)
                    .sessionId(req != null ? req.getSessionId() : null)
                    .user(user)
                    .discursiveAnswer(answerText)
                    .discursiveScore(grade.getScore())
                    .discursiveFeedbackJson(feedbackJson)
                    .build();
            questionAttemptRepository.save(attempt);
        }

        return grade;
    }

    public DiscursiveGradeResponseDTO gradeDiscursiveInline(Question question, String answerText) {
        if (answerText == null || answerText.isBlank()) {
            return DiscursiveGradeResponseDTO.builder()
                    .score(0)
                    .grammarScore(0)
                    .contentScore(0)
                    .summary("Questão discursiva não respondida.")
                    .strengths(List.of())
                    .grammarFeedback(List.of())
                    .contentFeedback(List.of("Nenhuma resposta foi enviada para correção."))
                    .suggestedImprovements("Escreva sua resposta com base na proposta e nos textos de apoio.")
                    .build();
        }
        return callWorkerGradeDiscursive(question, answerText.trim());
    }

    public String serializeQuietly(Object obj) {
        if (obj == null) return null;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            log.warn("Falha ao serializar JSON de feedback discursivo: {}", e.getMessage());
            return null;
        }
    }

    public DiscursiveGradeResponseDTO deserializeGradeQuietly(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, DiscursiveGradeResponseDTO.class);
        } catch (Exception e) {
            log.warn("Falha ao desserializar feedback discursivo: {}", e.getMessage());
            return null;
        }
    }

    private DiscursiveGradeResponseDTO callWorkerGradeDiscursive(Question question, String answerText) {
        Map<String, Object> payload = buildBaseQuestionPayload(question);
        payload.put("userAnswerText", answerText);

        try {
            DiscursiveGradeResponseDTO res = restClient.post()
                    .uri("/ai/grade-discursive")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(DiscursiveGradeResponseDTO.class);

            if (res == null || res.getScore() == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Não foi possível corrigir a resposta no momento.");
            }
            return res;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao corrigir questao discursiva {} com IA", question.getId(), e);
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível concluir a correção no momento. Tente novamente em instantes."
            );
        }
    }

    private Map<String, Object> buildBaseQuestionPayload(Question question) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("enunciado", question.getEnunciado() != null ? question.getEnunciado() : "");
        payload.put("questionType", question.getQuestionType() != null ? question.getQuestionType().name() : QuestionType.OBJECTIVE.name());
        if (question.getArea() != null && question.getArea().getName() != null) {
            payload.put("areaName", question.getArea().getName());
        }
        if (question.getSubject() != null && question.getSubject().getName() != null) {
            payload.put("subjectName", question.getSubject().getName());
        }
        if (question.getOrigin() != null && question.getOrigin().getName() != null) {
            payload.put("originName", question.getOrigin().getName());
        }
        if (question.getYear() != null) {
            payload.put("year", question.getYear());
        }

        List<Map<String, Object>> refs = new ArrayList<>();
        List<TextualReference> allRefs = new ArrayList<>();
        if (question.getTextualReferences() != null && !question.getTextualReferences().isEmpty()) {
            allRefs.addAll(question.getTextualReferences());
        } else if (question.getTextualReference() != null) {
            allRefs.add(question.getTextualReference());
        }
        for (TextualReference ref : allRefs) {
            Map<String, Object> refMap = new LinkedHashMap<>();
            refMap.put("title", ref.getTitle() != null ? ref.getTitle() : "");
            refMap.put("content", ref.getContent() != null ? ref.getContent() : "");
            refs.add(refMap);
        }
        payload.put("textualReferences", refs);

        List<Map<String, Object>> alts = new ArrayList<>();
        if (question.getAlternatives() != null) {
            for (Alternative alt : question.getAlternatives()) {
                Map<String, Object> altMap = new LinkedHashMap<>();
                altMap.put("identifier", alt.getIdentifier());
                altMap.put("text", alt.getText());
                altMap.put("isCorrect", Boolean.TRUE.equals(alt.getIsCorrect())
                        || (question.getCorrectAlternative() != null && alt.getId().equals(question.getCorrectAlternative().getId())));
                alts.add(altMap);
            }
        }
        payload.put("alternatives", alts);

        List<String> imagesBase64 = loadLocalQuestionImages(question);
        if (!imagesBase64.isEmpty()) {
            payload.put("imagesBase64", imagesBase64);
        }
        return payload;
    }

    private List<String> loadLocalQuestionImages(Question question) {
        List<String> encoded = new ArrayList<>();
        if (question.getImages() == null || question.getImages().isEmpty()) {
            return encoded;
        }
        for (QuestionImage qi : question.getImages()) {
            if (encoded.size() >= 3) break;
            if (qi.getImage() == null || qi.getImage().getFileName() == null) continue;
            try {
                Path filePath = imagesDir.resolve(qi.getImage().getFileName()).normalize();
                if (filePath.startsWith(imagesDir) && Files.exists(filePath) && Files.size(filePath) <= 3_000_000) {
                    byte[] bytes = Files.readAllBytes(filePath);
                    String mime = qi.getImage().getContentType() != null ? qi.getImage().getContentType() : "image/png";
                    encoded.add("data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
                }
            } catch (Exception ignored) {
            }
        }
        return encoded;
    }

    private Alternative resolveAlternative(Question question, Long altId, String altLetter) {
        if (question.getAlternatives() == null) return null;
        if (altId != null) {
            for (Alternative alt : question.getAlternatives()) {
                if (altId.equals(alt.getId())) return alt;
            }
        }
        if (altLetter != null && !altLetter.isBlank()) {
            String target = altLetter.trim();
            for (Alternative alt : question.getAlternatives()) {
                if (alt.getIdentifier() != null && target.equalsIgnoreCase(alt.getIdentifier().trim())) {
                    return alt;
                }
            }
        }
        return null;
    }

    private Alternative resolveCorrectAlternative(Question question) {
        if (question.getCorrectAlternative() != null) {
            return question.getCorrectAlternative();
        }
        if (question.getAlternatives() != null) {
            return question.getAlternatives().stream()
                    .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                    .findFirst()
                    .orElse(null);
        }
        return null;
    }
}
