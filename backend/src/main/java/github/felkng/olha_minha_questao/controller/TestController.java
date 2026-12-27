package github.felkng.olha_minha_questao.controller;

import github.felkng.olha_minha_questao.dto.test.TestRequestDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.ratelimit.ClientIpResolver;
import github.felkng.olha_minha_questao.ratelimit.RateLimitAction;
import github.felkng.olha_minha_questao.ratelimit.RateLimitService;
import github.felkng.olha_minha_questao.service.TestService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/v1/tests")
@RequiredArgsConstructor
public class TestController {

    private final TestService testService;
    private final github.felkng.olha_minha_questao.service.TestSessionService testSessionService;
    private final github.felkng.olha_minha_questao.service.StatisticsService statisticsService;
    private final github.felkng.olha_minha_questao.service.ExamParserService examParserService;
    private final github.felkng.olha_minha_questao.service.ExamImportQueueService examImportQueueService;
    private final github.felkng.olha_minha_questao.service.ExamSimilarityService examSimilarityService;
    private final RateLimitService rateLimitService;
    private final ClientIpResolver clientIpResolver;

    @GetMapping
    public ResponseEntity<List<TestResponseDTO>> findAll(
            @RequestParam(required = false) Long originId,
            @RequestParam(required = false) Long areaId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Long createdByUserId,
            @RequestHeader(value = "X-User-Id", required = false) Long currentUserId) {
        return ResponseEntity.ok(testService.findAll(originId, areaId, year, createdByUserId, currentUserId));
    }

    @GetMapping("/cards")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.test.TestCardDTO>> findTestCards(
            @RequestHeader(value = "X-User-Id", required = false) Long currentUserId) {
        return ResponseEntity.ok(testService.findTestCards(currentUserId));
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}/visibility")
    public ResponseEntity<TestResponseDTO> toggleVisibility(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(testService.toggleVisibility(id, userId));
    }

    @GetMapping("/{id}/evaluation")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestEvaluationDTO> getTestEvaluation(@PathVariable Long id) {
        return ResponseEntity.ok(testService.getTestEvaluation(id));
    }

    @PostMapping("/{id}/submit")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestSubmissionResponseDTO> submitTest(
            @PathVariable Long id,
            @RequestBody github.felkng.olha_minha_questao.dto.test.TestSubmissionRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userIdHeader) {
        Long userId = dto.getUserId() != null ? dto.getUserId() : userIdHeader;
        return ResponseEntity.ok(statisticsService.submitTestAttempt(id, dto, userId));
    }

    @GetMapping("/{id}/attempts")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.test.TestAttemptSummaryDTO>> getTestAttempts(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userIdHeader,
            @RequestParam(required = false) Long userId) {
        Long targetUser = userId != null ? userId : userIdHeader;
        return ResponseEntity.ok(statisticsService.getTestAttempts(id, targetUser));
    }

    @GetMapping("/attempts/{attemptId}")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestAttemptDetailDTO> getTestAttemptDetail(
            @PathVariable Long attemptId) {
        return ResponseEntity.ok(statisticsService.getTestAttemptDetail(attemptId));
    }

    @GetMapping("/user-attempts/{userId}")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.test.TestAttemptSummaryDTO>> getUserTestAttempts(
            @PathVariable Long userId) {
        return ResponseEntity.ok(statisticsService.getUserTestAttempts(userId));
    }

    @GetMapping("/sessions/my")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.test.TestSessionResponseDTO>> getMyTestSessions(
            @RequestHeader(value = "X-User-Id") Long userId) {
        return ResponseEntity.ok(testSessionService.getUserSessions(userId));
    }

    @GetMapping("/sessions/user/{targetUserId}")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.test.TestSessionResponseDTO>> getUserTestSessions(
            @PathVariable Long targetUserId) {
        return ResponseEntity.ok(testSessionService.getUserSessions(targetUserId));
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestSessionResponseDTO> getTestSessionById(
            @PathVariable Long sessionId,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(testSessionService.getSessionById(sessionId, userId));
    }

    @PutMapping("/sessions/{sessionId}")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestSessionResponseDTO> updateTestSession(
            @PathVariable Long sessionId,
            @RequestBody github.felkng.olha_minha_questao.dto.test.TestSessionRequestDTO dto,
            @RequestHeader(value = "X-User-Id") Long userId) {
        return ResponseEntity.ok(testSessionService.updateSession(sessionId, dto, userId));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteTestSession(
            @PathVariable Long sessionId,
            @RequestHeader(value = "X-User-Id") Long userId) {
        testSessionService.deleteSession(sessionId, userId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/sessions")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestSessionResponseDTO> createOrUpdateTestSession(
            @PathVariable Long id,
            @RequestBody(required = false) github.felkng.olha_minha_questao.dto.test.TestSessionRequestDTO dto,
            @RequestHeader(value = "X-User-Id") Long userId) {
        var result = testSessionService.createOrUpdateSession(id, dto != null ? dto : new github.felkng.olha_minha_questao.dto.test.TestSessionRequestDTO(), userId);
        if (result.isCreated()) {
            return ResponseEntity.status(HttpStatus.CREATED).body(result.getResponse());
        }
        return ResponseEntity.ok(result.getResponse());
    }

    @GetMapping("/{id}/sessions/active")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestSessionResponseDTO> getActiveTestSession(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return testSessionService.getActiveSession(id, userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public ResponseEntity<TestResponseDTO> findById(@PathVariable Long id) {
        return ResponseEntity.ok(testService.findById(id));
    }

    @PostMapping
    public ResponseEntity<TestResponseDTO> create(
            @Valid @RequestBody TestRequestDTO dto,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        TestResponseDTO created = testService.create(dto, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/with-questions")
    public ResponseEntity<TestResponseDTO> createWithQuestions(
            @Valid @RequestBody github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO dto,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        TestResponseDTO created = testService.createWithQuestions(dto, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/parser-status")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ParserStatusDTO> getParserStatus() {
        return ResponseEntity.ok(examParserService.getParserStatus());
    }

    @PostMapping(value = "/check-similar", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.parser.SimilarTestMatchDTO>> checkSimilarTests(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "originName", required = false) String originName) {
        return ResponseEntity.ok(examSimilarityService.checkSimilar(file, name, year, originName));
    }

    @GetMapping("/{sourceTestId}/similar-preview")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.TestEvaluationDTO> getSimilarTestPreview(
            @PathVariable Long sourceTestId) {
        return ResponseEntity.ok(examSimilarityService.getSimilarPreview(sourceTestId));
    }

    @PostMapping("/{sourceTestId}/clone")
    public ResponseEntity<TestResponseDTO> cloneTest(
            @PathVariable Long sourceTestId,
            @RequestBody(required = false) github.felkng.olha_minha_questao.dto.test.CloneTestRequestDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        TestResponseDTO cloned = examSimilarityService.cloneTest(sourceTestId, dto, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(cloned);
    }

    @PostMapping(value = "/import-jobs", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> enqueueImportJob(
            @RequestParam("examFile") org.springframework.web.multipart.MultipartFile examFile,
            @RequestParam(value = "answerKeyFile", required = false) org.springframework.web.multipart.MultipartFile answerKeyFile,
            @RequestParam("name") String name,
            @RequestParam("year") Integer year,
            @RequestParam(value = "originId", required = false) Long originId,
            @RequestParam(value = "areaId", required = false) Long areaId,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "isPublic", required = false) Boolean isPublic,
            @RequestParam(value = "priority", required = false) Integer priority,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            HttpServletRequest request) {
        rateLimitService.checkAndConsume(RateLimitAction.EXAM_IMPORT, userId, clientIpResolver.resolve(request));
        var created = examImportQueueService.enqueueJob(
                examFile, answerKeyFile, name, year, originId, areaId, description, isPublic, priority, userId
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(created);
    }

    @GetMapping("/import-jobs/my")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO>> getMyImportJobs(
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(examImportQueueService.getMyJobs(userId));
    }

    @GetMapping("/import-jobs/{jobId}")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobDetailDTO> getImportJobDetail(
            @PathVariable Long jobId,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(examImportQueueService.getJobDetail(jobId, userId));
    }

    @org.springframework.web.bind.annotation.PatchMapping("/import-jobs/{jobId}/priority")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> updateImportJobPriority(
            @PathVariable Long jobId,
            @RequestBody java.util.Map<String, Integer> body,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        Integer priority = body != null ? body.get("priority") : null;
        return ResponseEntity.ok(examImportQueueService.updatePriority(jobId, priority, userId));
    }

    @PostMapping("/import-jobs/{jobId}/complete")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> completeImportJob(
            @PathVariable Long jobId,
            @RequestBody(required = false) java.util.Map<String, Long> body,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        Long createdTestId = body != null ? body.get("createdTestId") : null;
        return ResponseEntity.ok(examImportQueueService.markCompleted(jobId, createdTestId, userId));
    }

    @DeleteMapping("/import-jobs/{jobId}")
    public ResponseEntity<Void> cancelOrDeleteImportJob(
            @PathVariable Long jobId,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        examImportQueueService.cancelOrDeleteJob(jobId, userId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/import-jobs/{jobId}/retry")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> retryImportJob(
            @PathVariable Long jobId,
            @RequestParam(value = "mode", defaultValue = "FAILED_ONLY") String mode,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(examImportQueueService.retryJob(jobId, mode, userId));
    }

    @PostMapping("/import-jobs/{jobId}/batches/{batchIndex}/retry")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> retryImportJobBatch(
            @PathVariable Long jobId,
            @PathVariable int batchIndex,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(examImportQueueService.retryBatch(jobId, batchIndex, userId));
    }

    @PostMapping("/import-jobs/{jobId}/answer-key/retry")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> retryImportJobAnswerKey(
            @PathVariable Long jobId,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(examImportQueueService.retryAnswerKey(jobId, userId));
    }

    @PostMapping("/import-jobs/{jobId}/textual-mapping/retry")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO> retryImportJobTextualMapping(
            @PathVariable Long jobId,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(examImportQueueService.retryTextualMapping(jobId, userId));
    }

    @PostMapping(value = "/parse-exam-pdf", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO> parseExamPdf(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            HttpServletRequest request) {
        rateLimitService.checkAndConsume(RateLimitAction.EXAM_IMPORT, userId, clientIpResolver.resolve(request));
        return ResponseEntity.ok(examParserService.parseExamPdf(file));
    }

    @PostMapping(value = "/parse-answer-key-pdf", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<github.felkng.olha_minha_questao.dto.parser.ParsedAnswerKeyResponseDTO> parseAnswerKeyPdf(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestParam(value = "provaName", required = false) String provaName,
            @RequestParam(value = "userTitle", required = false) String userTitle,
            @RequestParam(value = "examDetectedTitle", required = false) String examDetectedTitle,
            @RequestParam(value = "examBanca", required = false) String examBanca,
            @RequestParam(value = "examYear", required = false) Integer examYear,
            @RequestParam(value = "examQuestionCount", required = false) Integer examQuestionCount,
            @RequestParam(value = "examSections", required = false) String examSections,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            HttpServletRequest request) {
        java.util.Map<String, String> examContext = new java.util.LinkedHashMap<>();
        if (userTitle != null && !userTitle.isBlank()) examContext.put("user_title", userTitle);
        if (examDetectedTitle != null && !examDetectedTitle.isBlank()) examContext.put("exam_detected_title", examDetectedTitle);
        if (examBanca != null && !examBanca.isBlank()) examContext.put("exam_banca", examBanca);
        if (examYear != null) examContext.put("exam_year", String.valueOf(examYear));
        if (examQuestionCount != null) examContext.put("exam_question_count", String.valueOf(examQuestionCount));
        if (examSections != null && !examSections.isBlank()) examContext.put("exam_sections", examSections);
        String clientIp = clientIpResolver.resolve(request);
        return ResponseEntity.ok(examParserService.parseAnswerKeyPdf(
                file,
                provaName,
                examContext,
                () -> rateLimitService.checkAndConsume(RateLimitAction.EXAM_IMPORT, userId, clientIp)
        ));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TestResponseDTO> update(
            @PathVariable Long id,
            @Valid @RequestBody TestRequestDTO dto,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(testService.update(id, dto, userId));
    }

    @PutMapping("/{id}/answer-key")
    public ResponseEntity<github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateResponseDTO> updateAnswerKeyBulk(
            @PathVariable Long id,
            @RequestBody github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateRequestDTO dto,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(testService.updateAnswerKeyBulk(id, dto, userId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestParam(required = false, defaultValue = "false") boolean deleteQuestions,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        testService.delete(id, userId, deleteQuestions);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/questions/{questionId}")
    public ResponseEntity<Void> addQuestionToTest(
            @PathVariable Long id,
            @PathVariable Long questionId) {
        testService.addQuestionToTest(id, questionId);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/{id}/questions/{questionId}")
    public ResponseEntity<Void> removeQuestionFromTest(
            @PathVariable Long id,
            @PathVariable Long questionId) {
        testService.removeQuestionFromTest(id, questionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/by-question/{questionId}")
    public ResponseEntity<List<Long>> getTestIdsForQuestion(@PathVariable Long questionId) {
        return ResponseEntity.ok(testService.getTestIdsForQuestion(questionId));
    }
}
