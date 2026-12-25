package github.felkng.olha_minha_questao.controller;

import github.felkng.olha_minha_questao.dto.question.QuestionAttemptRequestDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionAttemptResponseDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import github.felkng.olha_minha_questao.ratelimit.ClientIpResolver;
import github.felkng.olha_minha_questao.ratelimit.RateLimitAction;
import github.felkng.olha_minha_questao.ratelimit.RateLimitService;
import github.felkng.olha_minha_questao.service.QuestionService;
import github.felkng.olha_minha_questao.service.StatisticsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/questions")
@RequiredArgsConstructor
public class QuestionController {

    private final QuestionService questionService;
    private final github.felkng.olha_minha_questao.service.QuestionSessionService questionSessionService;
    private final StatisticsService statisticsService;
    private final github.felkng.olha_minha_questao.service.AiTutorService aiTutorService;
    private final github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository questionAttemptRepository;
    private final RateLimitService rateLimitService;
    private final ClientIpResolver clientIpResolver;

    @GetMapping
    public ResponseEntity<Page<QuestionResponseDTO>> findAll(
            @RequestParam(required = false) List<Long> ids,
            @RequestParam(required = false) Long originId,
            @RequestParam(required = false) Long areaId,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long testId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Boolean standaloneOnly,
            @RequestParam(required = false) String answeredStatus,
            @RequestParam(required = false) Long createdByUserId,
            @RequestHeader(value = "X-User-Id", required = false) Long currentUserId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(questionService.findAll(
                ids, originId, areaId, subjectId, testId, year, difficulty, search, sort, standaloneOnly, answeredStatus, createdByUserId, currentUserId, pageable
        ));
    }

    @PostMapping("/sessions")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.question.QuestionSessionResponseDTO> saveSession(
            @Valid @RequestBody github.felkng.olha_minha_questao.dto.question.QuestionSessionRequestDTO dto,
            @RequestHeader(value = "X-User-Id") Long userId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(questionSessionService.saveSession(dto, userId));
    }

    @GetMapping("/sessions/my")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.question.QuestionSessionResponseDTO>> getMySessions(
            @RequestHeader(value = "X-User-Id") Long userId) {
        return ResponseEntity.ok(questionSessionService.getUserSessions(userId));
    }

    @GetMapping("/sessions/user/{targetUserId}")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.question.QuestionSessionResponseDTO>> getUserSessionsByTarget(
            @PathVariable Long targetUserId) {
        return ResponseEntity.ok(questionSessionService.getUserSessions(targetUserId));
    }

    @GetMapping("/sessions/{id}")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.question.QuestionSessionResponseDTO> getSessionById(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(questionSessionService.getSessionById(id, userId));
    }

    @PutMapping("/sessions/{id}")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.question.QuestionSessionResponseDTO> updateSession(
            @PathVariable Long id,
            @Valid @RequestBody github.felkng.olha_minha_questao.dto.question.QuestionSessionRequestDTO dto,
            @RequestHeader(value = "X-User-Id") Long userId) {
        return ResponseEntity.ok(questionSessionService.updateSession(id, dto, userId));
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> deleteSession(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id") Long userId) {
        questionSessionService.deleteSession(id, userId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/attempts")
    public ResponseEntity<QuestionAttemptResponseDTO> registerAttempt(
            @PathVariable Long id,
            @RequestBody QuestionAttemptRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userIdHeader) {
        if (dto.getUserId() == null && userIdHeader != null) {
            dto.setUserId(userIdHeader);
        }
        return ResponseEntity.ok(statisticsService.registerQuestionAttempt(id, dto));
    }

    @PostMapping("/{id}/ai-hint")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.ai.QuestionHintResponseDTO> generateAiHint(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            HttpServletRequest request) {
        return ResponseEntity.ok(aiTutorService.generateHint(id, userId, clientIpResolver.resolve(request)));
    }

    @PostMapping("/{id}/ai-review-mistake")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.ai.MistakeReviewResponseDTO> reviewMistakeWithAi(
            @PathVariable Long id,
            @RequestBody github.felkng.olha_minha_questao.dto.ai.MistakeReviewRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            HttpServletRequest request) {
        rateLimitService.checkAndConsume(RateLimitAction.AI_REVIEW_MISTAKE, userId, clientIpResolver.resolve(request));
        return ResponseEntity.ok(aiTutorService.reviewMistake(id, dto));
    }

    @PostMapping("/{id}/ai-grade-discursive")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeResponseDTO> gradeDiscursiveWithAi(
            @PathVariable Long id,
            @RequestBody github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            HttpServletRequest request) {
        rateLimitService.checkAndConsume(RateLimitAction.AI_GRADE_DISCURSIVE, userId, clientIpResolver.resolve(request));
        return ResponseEntity.ok(aiTutorService.gradeDiscursive(id, dto, userId, true));
    }

    @GetMapping("/{id}/discursive-latest")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.ai.LatestDiscursiveAttemptDTO> getLatestDiscursiveAttempt(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        var latest = aiTutorService.getLatestDiscursiveAttempt(id, userId);
        if (latest == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(latest);
    }

    @GetMapping("/attempted-ids")
    public ResponseEntity<List<Long>> getAttemptedQuestionIds(
            @RequestHeader(value = "X-User-Id", required = false) Long userIdHeader,
            @RequestParam(value = "userId", required = false) Long userIdParam) {
        Long userId = userIdHeader != null ? userIdHeader : userIdParam;
        if (userId == null) {
            return ResponseEntity.ok(List.of());
        }
        List<Long> qIds = questionAttemptRepository.findByUserId(userId).stream()
                .map(qa -> qa.getQuestion().getId())
                .distinct()
                .toList();
        return ResponseEntity.ok(qIds);
    }

    @GetMapping("/{id}")
    public ResponseEntity<QuestionResponseDTO> findById(@PathVariable Long id) {
        return ResponseEntity.ok(questionService.findById(id));
    }

    @PostMapping
    public ResponseEntity<QuestionResponseDTO> create(
            @Valid @RequestBody QuestionRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        QuestionResponseDTO created = questionService.create(dto, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<QuestionResponseDTO> update(
            @PathVariable Long id,
            @Valid @RequestBody QuestionRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(questionService.update(id, dto, userId));
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}/visibility")
    public ResponseEntity<QuestionResponseDTO> toggleVisibility(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(questionService.toggleVisibility(id, userId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        questionService.delete(id, userId);
        return ResponseEntity.noContent().build();
    }
}
