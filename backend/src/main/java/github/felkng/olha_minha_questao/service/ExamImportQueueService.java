package github.felkng.olha_minha_questao.service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJob;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJobStatus;
import github.felkng.olha_minha_questao.domain.repository.ExamImportJobRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.dto.parser.DuplicateQuestionGroupDTO;
import github.felkng.olha_minha_questao.dto.parser.ExamImportBatchSummaryDTO;
import github.felkng.olha_minha_questao.dto.parser.ExamImportJobDetailDTO;
import github.felkng.olha_minha_questao.dto.parser.ExamImportJobSummaryDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedAnswerKeyResponseDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedQuestionDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedTextualReferenceDTO;
import github.felkng.olha_minha_questao.dto.parser.PdfFingerprintDTO;
import github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@Slf4j
public class ExamImportQueueService {

    private final ExamImportJobRepository jobRepository;
    private final TestRepository testRepository;
    private final ExamParserService examParserService;
    private final ObjectMapper objectMapper;
    private final Path importsDir;
    private final int maxConcurrentJobs;
    private final int maxParallelBatchesPerJob;

    private ExecutorService queueDispatcherPool;
    private final ConcurrentHashMap<Long, AtomicBoolean> cancellationFlags = new ConcurrentHashMap<>();
    private final Object claimLock = new Object();

    public ExamImportQueueService(
            ExamImportJobRepository jobRepository,
            TestRepository testRepository,
            ExamParserService examParserService,
            ObjectMapper objectMapper,
            @Value("${app.storage.imports-dir:storage/imports}") String importsDirStr,
            @Value("${app.import-queue.max-concurrent-jobs:1}") int maxConcurrentJobs,
            @Value("${app.import-queue.max-parallel-batches:2}") int maxParallelBatchesPerJob
    ) {
        this.jobRepository = jobRepository;
        this.testRepository = testRepository;
        this.examParserService = examParserService;
        this.objectMapper = objectMapper;
        this.importsDir = Paths.get(importsDirStr).toAbsolutePath().normalize();
        this.maxConcurrentJobs = Math.max(1, maxConcurrentJobs);
        this.maxParallelBatchesPerJob = Math.max(1, maxParallelBatchesPerJob);
        try {
            Files.createDirectories(this.importsDir);
        } catch (IOException e) {
            throw new RuntimeException("Falha ao criar diretorio de importacao: " + this.importsDir, e);
        }
    }

    public static final String BATCH_PENDING = "PENDING";
    public static final String BATCH_PROCESSING = "PROCESSING";
    public static final String BATCH_COMPLETED = "COMPLETED";
    public static final String BATCH_FAILED = "FAILED";

    @lombok.Getter
    @lombok.Setter
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    @lombok.Builder
    static class BatchExecutionRecord {
        private int batchIndex;
        private int startPage;
        private int endPage;
        private String status;
        private int questionCount;
        private int attemptCount;
        private String errorMessage;
        private String userFriendlyError;
        private ParsedExamResponseDTO result;
    }

    @PostConstruct
    public void init() {
        this.queueDispatcherPool = Executors.newFixedThreadPool(maxConcurrentJobs);
        // Recover jobs interrupted during container restart, keeping already completed batches
        List<ExamImportJob> interrupted = jobRepository.findByStatusOrderByPriorityDescCreatedAtAsc(ExamImportJobStatus.PROCESSING);
        for (ExamImportJob job : interrupted) {
            List<BatchExecutionRecord> batches = readBatchesQuietly(job.getBatchesJson());
            if (!batches.isEmpty()) {
                for (BatchExecutionRecord b : batches) {
                    if (BATCH_PROCESSING.equals(b.getStatus())) {
                        b.setStatus(BATCH_PENDING);
                    }
                }
                job.setBatchesJson(writeJsonQuietly(batches));
                long doneCount = batches.stream().filter(b -> BATCH_COMPLETED.equals(b.getStatus())).count();
                job.setCompletedBatches((int) doneCount);
            } else {
                job.setProgressPercent(0);
                job.setCompletedBatches(0);
            }
            if ("PROCESSING".equals(job.getAnswerKeyStatus())) {
                job.setAnswerKeyStatus("PENDING");
            }
            if ("PROCESSING".equals(job.getTextualMappingStatus())) {
                job.setTextualMappingStatus("PENDING");
            }
            job.setStatus(ExamImportJobStatus.QUEUED);
            jobRepository.save(job);
        }
        triggerDispatch();
    }

    @PreDestroy
    public void shutdown() {
        if (queueDispatcherPool != null) {
            queueDispatcherPool.shutdownNow();
        }
    }

    public ExamImportJobSummaryDTO enqueueJob(
            MultipartFile examFile,
            MultipartFile answerKeyFile,
            String testName,
            Integer year,
            Long originId,
            Long areaId,
            String description,
            Boolean isPublic,
            Integer priority,
            Long userId
    ) {
        if (examFile == null || examFile.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Arquivo PDF da prova é obrigatório.");
        }
        if (testName == null || testName.isBlank() || year == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nome e ano da prova são obrigatórios.");
        }

        try {
            String folderName = "job_" + UUID.randomUUID();
            Path jobFolder = importsDir.resolve(folderName);
            Files.createDirectories(jobFolder);

            Path examPath = jobFolder.resolve("exam.pdf");
            Files.write(examPath, examFile.getBytes());

            String answerKeyPathStr = null;
            String answerKeyName = null;
            if (answerKeyFile != null && !answerKeyFile.isEmpty()) {
                Path akPath = jobFolder.resolve("answer_key.pdf");
                Files.write(akPath, answerKeyFile.getBytes());
                answerKeyPathStr = akPath.toString();
                answerKeyName = answerKeyFile.getOriginalFilename();
            }

            int safePriority = priority != null ? Math.max(1, Math.min(100, priority)) : 5;

            ExamImportJob job = ExamImportJob.builder()
                    .userId(userId)
                    .testName(testName.trim())
                    .year(year)
                    .originId(originId)
                    .areaId(areaId)
                    .description(description != null ? description.trim() : null)
                    .isPublic(isPublic != null ? isPublic : true)
                    .status(ExamImportJobStatus.QUEUED)
                    .priority(safePriority)
                    .progressPercent(0)
                    .completedBatches(0)
                    .totalBatches(0)
                    .totalPages(0)
                    .examPdfPath(examPath.toString())
                    .answerKeyPdfPath(answerKeyPathStr)
                    .examFileName(examFile.getOriginalFilename() != null ? examFile.getOriginalFilename() : "prova.pdf")
                    .answerKeyFileName(answerKeyName)
                    .answerKeyStatus(answerKeyPathStr != null ? "PENDING" : "NONE")
                    .build();

            ExamImportJob saved = jobRepository.save(job);
            triggerDispatch();
            return toSummaryDTO(saved);
        } catch (IOException e) {
            log.error("Erro ao salvar PDFs na fila de importacao", e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Falha ao armazenar arquivos da prova para processamento.");
        }
    }

    public List<ExamImportJobSummaryDTO> getMyJobs(Long userId) {
        List<ExamImportJob> jobs = userId != null
                ? jobRepository.findByUserIdOrderByPriorityDescCreatedAtDesc(userId)
                : jobRepository.findAllByOrderByPriorityDescCreatedAtDesc();

        return jobs.stream()
                .filter(j -> j.getStatus() != ExamImportJobStatus.CANCELLED)
                .sorted(Comparator
                        .comparingInt((ExamImportJob j) -> statusRank(j.getStatus()))
                        .thenComparing(ExamImportJob::getPriority, Comparator.reverseOrder())
                        .thenComparing(ExamImportJob::getCreatedAt, Comparator.reverseOrder()))
                .map(this::toSummaryDTO)
                .toList();
    }

    public ExamImportJobDetailDTO getJobDetail(Long jobId, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);
        return toDetailDTO(job);
    }

    public ExamImportJobSummaryDTO updatePriority(Long jobId, Integer newPriority, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);
        int safePriority = newPriority != null ? Math.max(1, Math.min(100, newPriority)) : 5;
        job.setPriority(safePriority);
        ExamImportJob saved = jobRepository.save(job);
        return toSummaryDTO(saved);
    }

    public ExamImportJobSummaryDTO markCompleted(Long jobId, Long createdTestId, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);
        job.setStatus(ExamImportJobStatus.COMPLETED);
        job.setCreatedTestId(createdTestId);
        job.setProgressPercent(100);
        ExamImportJob saved = jobRepository.save(job);

        if (createdTestId != null && saved.getFingerprintJson() != null && !saved.getFingerprintJson().isBlank()) {
            PdfFingerprintDTO fp = readJsonQuietly(saved.getFingerprintJson(), PdfFingerprintDTO.class);
            if (fp != null) {
                testRepository.findById(createdTestId).ifPresent(test -> {
                    test.setSourceFileHash(fp.getFileHash());
                    test.setExamCode(fp.getExamCode());
                    test.setFingerprintTitle(fp.getDetectedTitle());
                    test.setFingerprintBanca(fp.getDetectedBanca());
                    test.setFingerprintTextSignature(fp.getTextSignature());
                    testRepository.save(test);
                });
            }
        }

        cleanupTempFiles(saved);
        return toSummaryDTO(saved);
    }

    public void cancelOrDeleteJob(Long jobId, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);

        AtomicBoolean flag = cancellationFlags.get(jobId);
        if (flag != null) {
            flag.set(true);
        }

        if (job.getStatus() == ExamImportJobStatus.QUEUED || job.getStatus() == ExamImportJobStatus.PROCESSING) {
            job.setStatus(ExamImportJobStatus.CANCELLED);
            jobRepository.save(job);
            cleanupTempFiles(job);
        } else {
            cleanupTempFiles(job);
            jobRepository.delete(job);
        }
    }

    public ExamImportJobSummaryDTO retryJob(Long jobId, String mode, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);

        if (job.getStatus() == ExamImportJobStatus.PROCESSING || job.getStatus() == ExamImportJobStatus.QUEUED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este processamento já está em andamento.");
        }
        if (!isExamFileAvailable(job)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "O arquivo original da prova não está mais disponível. Envie o PDF novamente."
            );
        }

        boolean fullRetry = "FULL".equalsIgnoreCase(mode);
        boolean hasAnswerKey = hasAnswerKeyFile(job);

        if (fullRetry) {
            job.setBatchesJson(null);
            job.setPartialResultJson(null);
            job.setAnswerKeyJson(null);
            job.setCompletedBatches(0);
            job.setTotalBatches(0);
            job.setProgressPercent(0);
            job.setAnswerKeyStatus(hasAnswerKey ? "PENDING" : "NONE");
            job.setAnswerKeyError(null);
            job.setTextualMappingStatus("NONE");
            job.setTextualMappingError(null);
        } else {
            List<BatchExecutionRecord> batches = readBatchesQuietly(job.getBatchesJson());
            if (!batches.isEmpty()) {
                boolean hadFailedBatches = false;
                for (BatchExecutionRecord b : batches) {
                    if (!BATCH_COMPLETED.equals(b.getStatus())) {
                        b.setStatus(BATCH_PENDING);
                        b.setErrorMessage(null);
                        b.setUserFriendlyError(null);
                        hadFailedBatches = true;
                    }
                }
                job.setBatchesJson(writeJsonQuietly(batches));
                long doneCount = batches.stream().filter(b -> BATCH_COMPLETED.equals(b.getStatus())).count();
                job.setCompletedBatches((int) doneCount);
                job.setProgressPercent(computeProgressPercent(batches, hasAnswerKey, job.getAnswerKeyStatus()));
                if (hadFailedBatches && !"NONE".equals(job.getTextualMappingStatus())) {
                    job.setTextualMappingStatus("PENDING");
                    job.setTextualMappingError(null);
                }
            } else {
                job.setCompletedBatches(0);
                job.setProgressPercent(0);
            }
            if ("FAILED".equals(job.getTextualMappingStatus())) {
                job.setTextualMappingStatus("PENDING");
                job.setTextualMappingError(null);
            }
            if (hasAnswerKey && !"COMPLETED".equals(job.getAnswerKeyStatus())) {
                job.setAnswerKeyStatus("PENDING");
                job.setAnswerKeyError(null);
            }
        }

        job.setErrorMessage(null);
        job.setUserFriendlyError(null);
        job.setStatus(ExamImportJobStatus.QUEUED);
        ExamImportJob saved = jobRepository.save(job);
        triggerDispatch();
        return toSummaryDTO(saved);
    }

    public ExamImportJobSummaryDTO retryBatch(Long jobId, int batchIndex, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);

        if (job.getStatus() == ExamImportJobStatus.PROCESSING || job.getStatus() == ExamImportJobStatus.QUEUED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Aguarde o término do processamento atual antes de reprocessar um bloco.");
        }
        if (!isExamFileAvailable(job)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "O arquivo original da prova não está mais disponível. Envie o PDF novamente."
            );
        }

        List<BatchExecutionRecord> batches = readBatchesQuietly(job.getBatchesJson());
        BatchExecutionRecord target = batches.stream()
                .filter(b -> b.getBatchIndex() == batchIndex)
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Bloco não encontrado: " + batchIndex));

        target.setStatus(BATCH_PENDING);
        target.setErrorMessage(null);
        target.setUserFriendlyError(null);
        target.setResult(null);
        target.setQuestionCount(0);

        job.setBatchesJson(writeJsonQuietly(batches));
        long doneCount = batches.stream().filter(b -> BATCH_COMPLETED.equals(b.getStatus())).count();
        job.setCompletedBatches((int) doneCount);
        job.setProgressPercent(computeProgressPercent(batches, hasAnswerKeyFile(job), job.getAnswerKeyStatus()));
        job.setTextualMappingStatus("PENDING");
        job.setTextualMappingError(null);
        job.setErrorMessage(null);
        job.setUserFriendlyError(null);
        job.setStatus(ExamImportJobStatus.QUEUED);
        ExamImportJob saved = jobRepository.save(job);
        triggerDispatch();
        return toSummaryDTO(saved);
    }

    public ExamImportJobSummaryDTO retryAnswerKey(Long jobId, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);

        if (job.getStatus() == ExamImportJobStatus.PROCESSING || job.getStatus() == ExamImportJobStatus.QUEUED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este processamento já está em andamento.");
        }
        if (!hasAnswerKeyFile(job)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O arquivo do gabarito não está disponível para reprocessamento.");
        }

        job.setAnswerKeyStatus("PENDING");
        job.setAnswerKeyError(null);
        job.setAnswerKeyJson(null);
        job.setErrorMessage(null);
        job.setUserFriendlyError(null);
        job.setStatus(ExamImportJobStatus.QUEUED);
        ExamImportJob saved = jobRepository.save(job);
        triggerDispatch();
        return toSummaryDTO(saved);
    }

    public ExamImportJobSummaryDTO retryTextualMapping(Long jobId, Long userId) {
        ExamImportJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job de importação não encontrado: " + jobId));
        validateOwnership(job, userId);

        if (job.getStatus() == ExamImportJobStatus.PROCESSING || job.getStatus() == ExamImportJobStatus.QUEUED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este processamento já está em andamento.");
        }

        job.setTextualMappingStatus("PENDING");
        job.setTextualMappingError(null);
        job.setErrorMessage(null);
        job.setUserFriendlyError(null);
        job.setStatus(ExamImportJobStatus.QUEUED);
        ExamImportJob saved = jobRepository.save(job);
        triggerDispatch();
        return toSummaryDTO(saved);
    }

    public void triggerDispatch() {
        if (queueDispatcherPool == null || queueDispatcherPool.isShutdown()) {
            return;
        }
        queueDispatcherPool.submit(this::drainQueueLoop);
    }

    private void drainQueueLoop() {
        while (true) {
            ExamImportJob claimed = claimNextQueuedJob();
            if (claimed == null) {
                return;
            }
            processSingleJob(claimed.getId());
        }
    }

    private ExamImportJob claimNextQueuedJob() {
        synchronized (claimLock) {
            Optional<ExamImportJob> nextOpt = jobRepository.findFirstByStatusOrderByPriorityDescCreatedAtAsc(ExamImportJobStatus.QUEUED);
            if (nextOpt.isEmpty()) {
                return null;
            }
            ExamImportJob job = nextOpt.get();
            job.setStatus(ExamImportJobStatus.PROCESSING);
            job.setProgressPercent(2);
            return jobRepository.save(job);
        }
    }

    void processSingleJob(Long jobId) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        cancellationFlags.put(jobId, cancelled);
        ExecutorService batchPool = Executors.newFixedThreadPool(maxParallelBatchesPerJob);

        try {
            ExamImportJob job = jobRepository.findById(jobId).orElse(null);
            if (job == null || job.getStatus() == ExamImportJobStatus.CANCELLED) {
                return;
            }

            if (!isExamFileAvailable(job)) {
                job.setStatus(ExamImportJobStatus.FAILED);
                job.setErrorMessage("Arquivo PDF da prova nao encontrado em disco: " + job.getExamPdfPath());
                job.setUserFriendlyError("O arquivo da prova não está mais disponível. Envie o PDF novamente.");
                jobRepository.save(job);
                return;
            }

            byte[] examBytes = Files.readAllBytes(Paths.get(job.getExamPdfPath()));
            List<BatchExecutionRecord> batches = readBatchesQuietly(job.getBatchesJson());
            int totalPages = job.getTotalPages() != null && job.getTotalPages() > 0 ? job.getTotalPages() : 0;

            if (batches.isEmpty()) {
                PdfInspectionDTO inspection = examParserService.inspectPdf(examBytes, job.getExamFileName());
                totalPages = inspection.getTotalPages() != null && inspection.getTotalPages() > 0 ? inspection.getTotalPages() : 1;
                int pagesPerBatch = inspection.getPagesPerBatch() != null && inspection.getPagesPerBatch() > 0 ? inspection.getPagesPerBatch() : 2;

                int idx = 0;
                for (int start = 1; start <= totalPages; start += pagesPerBatch) {
                    int end = Math.min(totalPages, start + pagesPerBatch - 1);
                    batches.add(BatchExecutionRecord.builder()
                            .batchIndex(idx++)
                            .startPage(start)
                            .endPage(end)
                            .status(BATCH_PENDING)
                            .questionCount(0)
                            .attemptCount(0)
                            .build());
                }

                job.setTotalPages(totalPages);
                job.setTotalBatches(batches.size());
                job.setCompletedBatches(0);
                job.setProgressPercent(5);
                if (inspection.getFingerprint() != null) {
                    job.setFingerprintJson(writeJsonQuietly(inspection.getFingerprint()));
                }
                job.setBatchesJson(writeJsonQuietly(batches));
                jobRepository.save(job);
            } else {
                if (totalPages <= 0) {
                    totalPages = batches.stream().mapToInt(BatchExecutionRecord::getEndPage).max().orElse(1);
                }
                job.setTotalPages(totalPages);
                job.setTotalBatches(batches.size());
                jobRepository.save(job);
            }

            boolean hasAnswerKey = hasAnswerKeyFile(job);
            final int effectiveTotalPages = totalPages;
            final int totalBatchCount = batches.size();

            Map<Integer, ParsedExamResponseDTO> batchResults = new ConcurrentHashMap<>();
            for (BatchExecutionRecord b : batches) {
                if (BATCH_COMPLETED.equals(b.getStatus()) && b.getResult() != null) {
                    batchResults.put(b.getBatchIndex(), b.getResult());
                }
            }

            Object mergeLock = new Object();
            List<CompletableFuture<Void>> futures = new ArrayList<>();

            for (BatchExecutionRecord record : batches) {
                if (BATCH_COMPLETED.equals(record.getStatus())) {
                    continue;
                }
                final int batchIdx = record.getBatchIndex();
                final int startPage = record.getStartPage();
                final int endPage = record.getEndPage();

                CompletableFuture<Void> f = CompletableFuture.runAsync(() -> {
                    if (cancelled.get()) {
                        return;
                    }
                    synchronized (mergeLock) {
                        record.setStatus(BATCH_PROCESSING);
                        record.setAttemptCount(record.getAttemptCount() + 1);
                        record.setErrorMessage(null);
                        record.setUserFriendlyError(null);
                        persistBatchSnapshot(jobId, batches, batchResults, totalBatchCount, hasAnswerKey, cancelled);
                    }

                    try {
                        ParsedExamResponseDTO batchDto = examParserService.parseExamPdfBatch(
                                examBytes, job.getExamFileName(), startPage, endPage, effectiveTotalPages
                        );
                        if (cancelled.get()) {
                            return;
                        }
                        batchResults.put(batchIdx, batchDto);
                        synchronized (mergeLock) {
                            record.setStatus(BATCH_COMPLETED);
                            record.setResult(batchDto);
                            record.setQuestionCount(batchDto.getQuestions() != null ? batchDto.getQuestions().size() : 0);
                            record.setErrorMessage(null);
                            record.setUserFriendlyError(null);
                            persistBatchSnapshot(jobId, batches, batchResults, totalBatchCount, hasAnswerKey, cancelled);
                        }
                    } catch (Exception batchEx) {
                        if (cancelled.get()) {
                            return;
                        }
                        String rawMsg = extractRootMessage(batchEx);
                        String friendlyMsg = classifyUserFriendlyError(batchEx, startPage, endPage);
                        log.error("Falha no bloco {} (paginas {}-{}) do job {}: {}", batchIdx + 1, startPage, endPage, jobId, rawMsg, batchEx);
                        synchronized (mergeLock) {
                            record.setStatus(BATCH_FAILED);
                            record.setResult(null);
                            record.setQuestionCount(0);
                            record.setErrorMessage(rawMsg);
                            record.setUserFriendlyError(friendlyMsg);
                            persistBatchSnapshot(jobId, batches, batchResults, totalBatchCount, hasAnswerKey, cancelled);
                        }
                    }
                }, batchPool);

                futures.add(f);
            }

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

            if (cancelled.get()) {
                return;
            }

            ExamImportJob finalJob = jobRepository.findById(jobId).orElse(null);
            if (finalJob == null || finalJob.getStatus() == ExamImportJobStatus.CANCELLED) {
                return;
            }

            ParsedExamResponseDTO finalExam = mergeBatchResults(batchResults, totalBatchCount);
            finalJob.setPartialResultJson(writeJsonQuietly(finalExam));
            finalJob.setBatchesJson(writeJsonQuietly(batches));
            finalJob.setExtractionEngine(finalExam.getExtractionEngine());
            finalJob.setExtractionModel(finalExam.getExtractionModel());
            finalJob.setFallbackReason(finalExam.getFallbackReason());

            long completedCount = batches.stream().filter(b -> BATCH_COMPLETED.equals(b.getStatus())).count();
            long failedCount = batches.stream().filter(b -> BATCH_FAILED.equals(b.getStatus())).count();
            finalJob.setCompletedBatches((int) completedCount);

            // Stage 2: Dedicated Textual Mapping Agent (runs after all exam batches finish and before answer key)
            boolean hasTextualRefs = finalExam.getTextualReferences() != null && !finalExam.getTextualReferences().isEmpty();
            boolean hasQuestions = finalExam.getQuestions() != null && !finalExam.getQuestions().isEmpty();
            if (!hasTextualRefs || !hasQuestions) {
                finalJob.setTextualMappingStatus("NONE");
                finalJob.setTextualMappingError(null);
            } else if (failedCount == 0 && !"COMPLETED".equals(finalJob.getTextualMappingStatus())) {
                finalJob.setTextualMappingStatus("PROCESSING");
                finalJob.setTextualMappingError(null);
                finalJob.setProgressPercent(Math.max(finalJob.getProgressPercent() != null ? finalJob.getProgressPercent() : 80, 82));
                jobRepository.save(finalJob);
                try {
                    Map<Integer, List<Integer>> aiMappings = examParserService.mapTextualReferences(
                            finalExam.getQuestions(), finalExam.getTextualReferences()
                    );
                    applyAiTextualMappings(finalExam.getQuestions(), finalExam.getTextualReferences().size(), aiMappings);
                    finalJob.setPartialResultJson(writeJsonQuietly(finalExam));
                    finalJob.setTextualMappingStatus("COMPLETED");
                    finalJob.setTextualMappingError(null);
                    jobRepository.save(finalJob);
                    log.info("Mapeamento textual do job {} concluido ({} questoes mapeadas pelo agente).", jobId, aiMappings.size());
                } catch (Exception mapEx) {
                    log.error("Falha no mapeamento textual do job {}: {}", jobId, extractRootMessage(mapEx), mapEx);
                    finalJob.setTextualMappingStatus("FAILED");
                    finalJob.setTextualMappingError(classifyUserFriendlyError(mapEx, null, null));
                    jobRepository.save(finalJob);
                }
            } else if (failedCount > 0 && !"COMPLETED".equals(finalJob.getTextualMappingStatus())) {
                finalJob.setTextualMappingStatus("PENDING");
            }

            // Stage 3: Process answer key independently if attached and not yet completed
            if (hasAnswerKey && !"COMPLETED".equals(finalJob.getAnswerKeyStatus())) {
                finalJob.setAnswerKeyStatus("PROCESSING");
                finalJob.setAnswerKeyError(null);
                finalJob.setProgressPercent(Math.max(finalJob.getProgressPercent() != null ? finalJob.getProgressPercent() : 85, 90));
                jobRepository.save(finalJob);
                try {
                    byte[] akBytes = Files.readAllBytes(Paths.get(finalJob.getAnswerKeyPdfPath()));
                    String targetProvaHint = (finalExam.getDetectedTitle() != null && !finalExam.getDetectedTitle().isBlank())
                            ? finalExam.getDetectedTitle()
                            : finalJob.getTestName();

                    Map<String, String> examContext = new LinkedHashMap<>();
                    if (finalJob.getTestName() != null && !finalJob.getTestName().isBlank()) {
                        examContext.put("user_title", finalJob.getTestName());
                    }
                    if (finalExam.getDetectedTitle() != null && !finalExam.getDetectedTitle().isBlank()) {
                        examContext.put("exam_detected_title", finalExam.getDetectedTitle());
                    }
                    if (finalJob.getYear() != null) {
                        examContext.put("exam_year", String.valueOf(finalJob.getYear()));
                    }
                    long objectiveCount = finalExam.getQuestions().stream()
                            .filter(q -> !"DISCURSIVE".equalsIgnoreCase(q.getQuestionType()))
                            .count();
                    if (objectiveCount > 0) {
                        examContext.put("exam_question_count", String.valueOf(objectiveCount));
                    }
                    String sectionsCsv = finalExam.getQuestions().stream()
                            .map(ParsedQuestionDTO::getSection)
                            .filter(s -> s != null && !s.isBlank())
                            .distinct()
                            .collect(java.util.stream.Collectors.joining(", "));
                    if (!sectionsCsv.isBlank()) {
                        examContext.put("exam_sections", sectionsCsv);
                    }

                    ParsedAnswerKeyResponseDTO akResult = examParserService.parseAnswerKeyPdfBytes(
                            akBytes, finalJob.getAnswerKeyFileName(), targetProvaHint, examContext
                    );
                    finalJob.setAnswerKeyJson(writeJsonQuietly(akResult));
                    finalJob.setAnswerKeyStatus("COMPLETED");
                    finalJob.setAnswerKeyError(null);
                } catch (Exception akEx) {
                    log.error("Falha ao processar gabarito do job {}: {}", jobId, extractRootMessage(akEx), akEx);
                    finalJob.setAnswerKeyStatus("FAILED");
                    finalJob.setAnswerKeyError(classifyUserFriendlyError(akEx, null, null));
                }
            }

            boolean textualMappingFailed = "FAILED".equals(finalJob.getTextualMappingStatus());
            boolean answerKeyFailed = hasAnswerKey && "FAILED".equals(finalJob.getAnswerKeyStatus());

            if (failedCount == 0 && !textualMappingFailed && !answerKeyFailed) {
                finalJob.setStatus(ExamImportJobStatus.READY_FOR_REVIEW);
                finalJob.setProgressPercent(100);
                finalJob.setErrorMessage(null);
                finalJob.setUserFriendlyError(null);
                jobRepository.save(finalJob);
                log.info("Job {} concluido com {} questoes ({})", jobId, finalExam.getQuestions().size(), finalExam.getExtractionEngine());
            } else {
                finalJob.setStatus(ExamImportJobStatus.FAILED);
                finalJob.setProgressPercent(computeProgressPercent(batches, hasAnswerKey, finalJob.getAnswerKeyStatus()));
                List<String> failedParts = new ArrayList<>();
                if (failedCount > 0) {
                    failedParts.add(failedCount + " de " + totalBatchCount + " bloco(s) de páginas");
                }
                if (textualMappingFailed) {
                    failedParts.add("o mapeamento textual");
                }
                if (answerKeyFailed) {
                    failedParts.add("o gabarito");
                }
                String summaryFriendly = "Não foi possível concluir " + String.join(" e ", failedParts)
                        + ". Você pode reprocessar apenas o que falhou sem perder as questões já extraídas.";
                finalJob.setUserFriendlyError(summaryFriendly);
                String firstRawErr = batches.stream()
                        .filter(b -> BATCH_FAILED.equals(b.getStatus()) && b.getErrorMessage() != null)
                        .map(BatchExecutionRecord::getErrorMessage)
                        .findFirst()
                        .orElse(textualMappingFailed ? finalJob.getTextualMappingError() : finalJob.getAnswerKeyError());
                finalJob.setErrorMessage(firstRawErr != null ? firstRawErr : summaryFriendly);
                jobRepository.save(finalJob);
                log.warn("Job {} finalizado com falhas parciais: {}/{} blocos falharam, mapeamentoFalhou={}, gabaritoFalhou={}",
                        jobId, failedCount, totalBatchCount, textualMappingFailed, answerKeyFailed);
            }

        } catch (Exception e) {
            log.error("Erro no processamento assincrono do job {}", jobId, e);
            jobRepository.findById(jobId).ifPresent(failedJob -> {
                if (failedJob.getStatus() != ExamImportJobStatus.CANCELLED) {
                    failedJob.setStatus(ExamImportJobStatus.FAILED);
                    String msg = extractRootMessage(e);
                    failedJob.setErrorMessage(msg != null ? msg : "Erro inesperado ao processar PDF.");
                    failedJob.setUserFriendlyError(classifyUserFriendlyError(e, null, null));
                    jobRepository.save(failedJob);
                }
            });
        } finally {
            batchPool.shutdownNow();
            cancellationFlags.remove(jobId);
        }
    }

    private void applyAiTextualMappings(
            List<ParsedQuestionDTO> questions,
            int refCount,
            Map<Integer, List<Integer>> aiMappings
    ) {
        if (questions == null || aiMappings == null || aiMappings.isEmpty()) {
            return;
        }
        for (int qIdx = 0; qIdx < questions.size(); qIdx++) {
            ParsedQuestionDTO q = questions.get(qIdx);
            List<Integer> mapped = aiMappings.getOrDefault(qIdx, List.of());
            List<Integer> valid = new ArrayList<>();
            for (Integer rIdx : mapped) {
                if (rIdx != null && rIdx >= 0 && rIdx < refCount && !valid.contains(rIdx)) {
                    valid.add(rIdx);
                }
            }
            q.setTextualReferenceIndices(valid);
            q.setTextualReferenceIndex(valid.isEmpty() ? null : valid.get(0));
        }
    }

    private void persistBatchSnapshot(
            Long jobId,
            List<BatchExecutionRecord> batches,
            Map<Integer, ParsedExamResponseDTO> batchResults,
            int totalBatchCount,
            boolean hasAnswerKey,
            AtomicBoolean cancelled
    ) {
        ExamImportJob fresh = jobRepository.findById(jobId).orElse(null);
        if (fresh == null || fresh.getStatus() == ExamImportJobStatus.CANCELLED) {
            cancelled.set(true);
            return;
        }
        ParsedExamResponseDTO merged = mergeBatchResults(batchResults, totalBatchCount);
        long doneCount = batches.stream().filter(b -> BATCH_COMPLETED.equals(b.getStatus())).count();
        fresh.setCompletedBatches((int) doneCount);
        fresh.setProgressPercent(computeProgressPercent(batches, hasAnswerKey, fresh.getAnswerKeyStatus()));
        fresh.setExtractionEngine(merged.getExtractionEngine());
        fresh.setExtractionModel(merged.getExtractionModel());
        fresh.setFallbackReason(merged.getFallbackReason());
        fresh.setPartialResultJson(writeJsonQuietly(merged));
        fresh.setBatchesJson(writeJsonQuietly(batches));
        jobRepository.save(fresh);
    }

    private int computeProgressPercent(List<BatchExecutionRecord> batches, boolean hasAnswerKey, String answerKeyStatus) {
        if (batches == null || batches.isEmpty()) {
            return 5;
        }
        long done = batches.stream().filter(b -> BATCH_COMPLETED.equals(b.getStatus())).count();
        int examMax = hasAnswerKey ? 85 : 98;
        int pct = 5 + (int) Math.round(((double) done / batches.size()) * (examMax - 5));
        if (hasAnswerKey && "COMPLETED".equals(answerKeyStatus) && done == batches.size()) {
            return 100;
        }
        return Math.max(5, Math.min(examMax, pct));
    }

    private boolean isExamFileAvailable(ExamImportJob job) {
        if (job == null || job.getExamPdfPath() == null || job.getExamPdfPath().isBlank()) {
            return false;
        }
        try {
            return Files.exists(Paths.get(job.getExamPdfPath()));
        } catch (Exception e) {
            return false;
        }
    }

    private boolean hasAnswerKeyFile(ExamImportJob job) {
        if (job == null || job.getAnswerKeyPdfPath() == null || job.getAnswerKeyPdfPath().isBlank()) {
            return false;
        }
        try {
            return Files.exists(Paths.get(job.getAnswerKeyPdfPath()));
        } catch (Exception e) {
            return false;
        }
    }

    private String extractRootMessage(Throwable e) {
        Throwable cur = e;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur.getMessage() != null ? cur.getMessage() : e.getMessage();
    }

    String classifyUserFriendlyError(Throwable e, Integer startPage, Integer endPage) {
        String raw = (e != null ? (extractRootMessage(e) + " " + e.getMessage()) : "").toLowerCase();
        String pageLabel = (startPage != null && endPage != null)
                ? (startPage.equals(endPage) ? " na página " + startPage : " nas páginas " + startPage + " a " + endPage)
                : "";
        if (raw.contains("429") || raw.contains("quota") || raw.contains("rate limit") || raw.contains("resource_exhausted")) {
            return "O serviço de leitura atingiu o limite temporário de requisições" + pageLabel + ". Aguarde alguns instantes e clique em reprocessar.";
        }
        if (raw.contains("timeout") || raw.contains("timed out") || raw.contains("read timed out") || raw.contains("deadline")) {
            return "A leitura demorou mais do que o esperado" + pageLabel + ". Tente reprocessar este trecho.";
        }
        if (raw.contains("connection refused") || raw.contains("connect timed out") || raw.contains("503") || raw.contains("unavailable")) {
            return "O serviço de processamento ficou temporariamente indisponível" + pageLabel + ". Tente reprocessar em instantes.";
        }
        if (raw.contains("recitation")) {
            return "Este trecho contém textos extensos que impediram a leitura automática" + pageLabel + ". Tente reprocessar este bloco.";
        }
        if (raw.contains("max_tokens") || raw.contains("truncad")) {
            return "Este trecho possui muito conteúdo denso" + pageLabel + ". Tente reprocessar para nova análise.";
        }
        if (raw.contains("pdf") && (raw.contains("corrupt") || raw.contains("invalid") || raw.contains("password") || raw.contains("encrypted"))) {
            return "Não foi possível abrir este arquivo PDF" + pageLabel + ". Verifique se o arquivo está protegido por senha ou danificado.";
        }
        return "Ocorreu uma instabilidade durante a leitura" + pageLabel + ". Você pode tentar reprocessar.";
    }

    ParsedExamResponseDTO mergeBatchResults(Map<Integer, ParsedExamResponseDTO> batchResults, int totalBatches) {
        List<ParsedQuestionDTO> mergedQuestions = new ArrayList<>();
        List<String> questionEngines = new ArrayList<>();
        List<Integer> questionBatchIndexes = new ArrayList<>();
        List<ParsedTextualReferenceDTO> mergedRefs = new ArrayList<>();
        List<Integer> refBatchIndexes = new ArrayList<>();
        String detectedTitle = null;
        String engine = null;
        String model = null;
        String fallbackReason = null;

        for (int i = 0; i < totalBatches; i++) {
            ParsedExamResponseDTO batch = batchResults.get(i);
            if (batch == null) {
                continue;
            }
            String batchEngine = batch.getExtractionEngine() != null ? batch.getExtractionEngine() : "legacy";
            if (detectedTitle == null && batch.getDetectedTitle() != null && !batch.getDetectedTitle().isBlank()) {
                detectedTitle = batch.getDetectedTitle();
            }
            if ("ai".equals(batchEngine)) {
                engine = "ai";
                if (model == null && batch.getExtractionModel() != null) {
                    model = batch.getExtractionModel();
                }
            } else if (engine == null) {
                engine = batchEngine;
            }
            if (fallbackReason == null && batch.getFallbackReason() != null) {
                fallbackReason = batch.getFallbackReason();
            }

            Map<Integer, Integer> localRefToGlobal = new LinkedHashMap<>();
            if (batch.getTextualReferences() != null) {
                for (int localIdx = 0; localIdx < batch.getTextualReferences().size(); localIdx++) {
                    ParsedTextualReferenceDTO ref = batch.getTextualReferences().get(localIdx);
                    if (Boolean.TRUE.equals(ref.getContinuesFromPrevious()) && !mergedRefs.isEmpty()) {
                        int targetIdx = mergedRefs.size() - 1;
                        stitchTextualReferenceContinuation(mergedRefs.get(targetIdx), ref);
                        localRefToGlobal.put(localIdx, targetIdx);
                    } else {
                        int globalIdx = mergedRefs.size();
                        mergedRefs.add(copyTextualReference(ref, globalIdx));
                        refBatchIndexes.add(i);
                        localRefToGlobal.put(localIdx, globalIdx);
                    }
                }
            }
            if (batch.getQuestions() != null) {
                for (ParsedQuestionDTO q : batch.getQuestions()) {
                    List<Integer> globalRefIndices = new ArrayList<>();
                    if (q.getTextualReferenceIndices() != null) {
                        for (Integer localIdx : q.getTextualReferenceIndices()) {
                            if (localIdx != null && localRefToGlobal.containsKey(localIdx)) {
                                int gIdx = localRefToGlobal.get(localIdx);
                                if (!globalRefIndices.contains(gIdx)) {
                                    globalRefIndices.add(gIdx);
                                }
                            }
                        }
                    }
                    Integer localRefIdx = q.getTextualReferenceIndex();
                    Integer globalRefIdx = (localRefIdx != null && localRefToGlobal.containsKey(localRefIdx))
                            ? localRefToGlobal.get(localRefIdx)
                            : null;
                    if (globalRefIdx != null && !globalRefIndices.contains(globalRefIdx)) {
                        globalRefIndices.add(0, globalRefIdx);
                    } else if (globalRefIdx == null && !globalRefIndices.isEmpty()) {
                        globalRefIdx = globalRefIndices.get(0);
                    }

                    List<github.felkng.olha_minha_questao.dto.parser.ParsedAlternativeDTO> safeAlts =
                            q.getAlternatives() != null ? new ArrayList<>(q.getAlternatives()) : new ArrayList<>();
                    List<String> safeImages =
                            q.getImages() != null ? new ArrayList<>(q.getImages()) : new ArrayList<>();
                    List<String> safeRefLabels =
                            q.getTextualReferenceLabels() != null ? new ArrayList<>(q.getTextualReferenceLabels()) : new ArrayList<>();

                    ParsedQuestionDTO candidate = ParsedQuestionDTO.builder()
                            .identifier(q.getIdentifier())
                            .questionType(q.getQuestionType() != null ? q.getQuestionType() : "OBJECTIVE")
                            .enunciado(q.getEnunciado())
                            .section(q.getSection())
                            .areaName(q.getAreaName())
                            .textualReferenceIndex(globalRefIdx)
                            .textualReferenceIndices(globalRefIndices)
                            .textualReferenceLabels(safeRefLabels)
                            .isDuplicate(false)
                            .continuesFromPrevious(q.getContinuesFromPrevious())
                            .alternatives(safeAlts)
                            .images(safeImages)
                            .build();

                    // 1. Stitch cross-batch continuations into previous question
                    if (Boolean.TRUE.equals(candidate.getContinuesFromPrevious()) && !mergedQuestions.isEmpty()) {
                        ParsedQuestionDTO prev = mergedQuestions.get(mergedQuestions.size() - 1);
                        boolean sameOrEmptyId = candidate.getIdentifier() == null
                                || candidate.getIdentifier().isBlank()
                                || candidate.getIdentifier().equals(prev.getIdentifier());
                        if (sameOrEmptyId) {
                            stitchQuestionContinuation(prev, candidate);
                            continue;
                        }
                    }

                    // 1b. Merge split DISCURSIVE questions with the same identifier across batches
                    if ("DISCURSIVE".equalsIgnoreCase(candidate.getQuestionType())) {
                        int existingDiscursiveIdx = findMatchingDiscursiveIndex(mergedQuestions, candidate);
                        if (existingDiscursiveIdx >= 0) {
                            stitchQuestionContinuation(mergedQuestions.get(existingDiscursiveIdx), candidate);
                            continue;
                        }
                    }

                    // 2. Smart deduplication across batches (prefer AI over legacy, then richer content)
                    int existingIdx = findDuplicateQuestionIndex(mergedQuestions, candidate);
                    if (existingIdx >= 0) {
                        ParsedQuestionDTO existing = mergedQuestions.get(existingIdx);
                        String existingEngine = questionEngines.get(existingIdx);
                        boolean preferCandidate = false;
                        if ("ai".equals(batchEngine) && !"ai".equals(existingEngine)) {
                            preferCandidate = true;
                        } else if (batchEngine.equals(existingEngine)) {
                            int candAlts = candidate.getAlternatives() != null ? candidate.getAlternatives().size() : 0;
                            int existAlts = existing.getAlternatives() != null ? existing.getAlternatives().size() : 0;
                            int candLen = candidate.getEnunciado() != null ? candidate.getEnunciado().length() : 0;
                            int existLen = existing.getEnunciado() != null ? existing.getEnunciado().length() : 0;
                            if (candAlts > existAlts || (candAlts == existAlts && candLen > existLen)) {
                                preferCandidate = true;
                            }
                        }
                        if (preferCandidate) {
                            mergedQuestions.set(existingIdx, candidate);
                            questionEngines.set(existingIdx, batchEngine);
                            questionBatchIndexes.set(existingIdx, i);
                        }
                        continue;
                    }

                    mergedQuestions.add(candidate);
                    questionEngines.add(batchEngine);
                    questionBatchIndexes.add(i);
                }
            }
        }

        // Cross-batch textual reference mapping strictly scoped to this exam's own mergedRefs
        resolveCrossBatchTextualReferences(mergedQuestions, mergedRefs, questionBatchIndexes, refBatchIndexes);

        // Compute duplicateGroups (legitimate duplicates in different sections, e.g. English vs Spanish)
        Map<String, List<ParsedQuestionDTO>> byId = new LinkedHashMap<>();
        for (ParsedQuestionDTO q : mergedQuestions) {
            if (q.getIdentifier() != null) {
                byId.computeIfAbsent(q.getIdentifier(), k -> new ArrayList<>()).add(q);
            }
        }
        List<DuplicateQuestionGroupDTO> duplicateGroups = new ArrayList<>();
        for (Map.Entry<String, List<ParsedQuestionDTO>> entry : byId.entrySet()) {
            if (entry.getValue().size() > 1) {
                List<String> sections = entry.getValue().stream()
                        .map(ParsedQuestionDTO::getSection)
                        .filter(Objects::nonNull)
                        .toList();
                entry.getValue().forEach(q -> q.setIsDuplicate(true));
                duplicateGroups.add(DuplicateQuestionGroupDTO.builder()
                        .identifier(entry.getKey())
                        .count(entry.getValue().size())
                        .sections(sections)
                        .build());
            }
        }

        return ParsedExamResponseDTO.builder()
                .questions(mergedQuestions)
                .textualReferences(mergedRefs)
                .duplicateGroups(duplicateGroups)
                .detectedTitle(detectedTitle)
                .extractionEngine(engine != null ? engine : "legacy")
                .extractionModel(model)
                .fallbackReason(fallbackReason)
                .build();
    }

    private void stitchQuestionContinuation(ParsedQuestionDTO target, ParsedQuestionDTO cont) {
        if (cont.getEnunciado() != null && !cont.getEnunciado().isBlank()) {
            String prevEnunc = target.getEnunciado() != null ? target.getEnunciado().trim() : "";
            target.setEnunciado(prevEnunc.isEmpty() ? cont.getEnunciado().trim() : prevEnunc + "\n\n" + cont.getEnunciado().trim());
        }
        if (cont.getAlternatives() != null) {
            java.util.Set<String> existingAltIds = new java.util.HashSet<>();
            for (var alt : target.getAlternatives()) {
                if (alt.getIdentifier() != null) {
                    existingAltIds.add(alt.getIdentifier().trim().toUpperCase());
                }
            }
            for (var alt : cont.getAlternatives()) {
                String aid = alt.getIdentifier() != null ? alt.getIdentifier().trim().toUpperCase() : "";
                if (!aid.isEmpty() && !existingAltIds.contains(aid)) {
                    target.getAlternatives().add(alt);
                    existingAltIds.add(aid);
                }
            }
        }
        if (cont.getImages() != null) {
            for (String img : cont.getImages()) {
                if (img != null && !target.getImages().contains(img)) {
                    target.getImages().add(img);
                }
            }
        }
        if (cont.getTextualReferenceIndices() != null) {
            if (target.getTextualReferenceIndices() == null) {
                target.setTextualReferenceIndices(new ArrayList<>());
            }
            for (Integer refIdx : cont.getTextualReferenceIndices()) {
                if (refIdx != null && !target.getTextualReferenceIndices().contains(refIdx)) {
                    target.getTextualReferenceIndices().add(refIdx);
                }
            }
            if (target.getTextualReferenceIndex() == null && !target.getTextualReferenceIndices().isEmpty()) {
                target.setTextualReferenceIndex(target.getTextualReferenceIndices().get(0));
            }
        }
        if ((target.getAreaName() == null || target.getAreaName().isBlank())
                && cont.getAreaName() != null && !cont.getAreaName().isBlank()) {
            target.setAreaName(cont.getAreaName());
        }
        if (cont.getTextualReferenceLabels() != null && !cont.getTextualReferenceLabels().isEmpty()) {
            if (target.getTextualReferenceLabels() == null) {
                target.setTextualReferenceLabels(new ArrayList<>());
            }
            for (String lbl : cont.getTextualReferenceLabels()) {
                if (lbl != null && !lbl.isBlank() && !target.getTextualReferenceLabels().contains(lbl)) {
                    target.getTextualReferenceLabels().add(lbl);
                }
            }
        }
    }

    private ParsedTextualReferenceDTO copyTextualReference(ParsedTextualReferenceDTO src, int globalIdx) {
        return ParsedTextualReferenceDTO.builder()
                .id("ref_" + (globalIdx + 1))
                .label(src.getLabel())
                .title(src.getTitle())
                .subtitle(src.getSubtitle())
                .content(src.getContent())
                .author(src.getAuthor())
                .reference(src.getReference())
                .caption(src.getCaption())
                .source(src.getSource())
                .mediaUrl(src.getMediaUrl())
                .questionRangeStart(src.getQuestionRangeStart())
                .questionRangeEnd(src.getQuestionRangeEnd())
                .referencedQuestionIds(src.getReferencedQuestionIds() != null
                        ? new ArrayList<>(src.getReferencedQuestionIds())
                        : new ArrayList<>())
                .continuesFromPrevious(false)
                .build();
    }

    private void stitchTextualReferenceContinuation(ParsedTextualReferenceDTO target, ParsedTextualReferenceDTO cont) {
        if (cont.getContent() != null && !cont.getContent().isBlank()) {
            String prev = target.getContent() != null ? target.getContent().trim() : "";
            target.setContent(prev.isEmpty() ? cont.getContent().trim() : prev + "\n\n" + cont.getContent().trim());
        }
        if ((target.getAuthor() == null || target.getAuthor().isBlank()) && cont.getAuthor() != null && !cont.getAuthor().isBlank()) {
            target.setAuthor(cont.getAuthor());
        }
        if ((target.getSource() == null || target.getSource().isBlank()) && cont.getSource() != null && !cont.getSource().isBlank()) {
            target.setSource(cont.getSource());
        }
        if ((target.getReference() == null || target.getReference().isBlank()) && cont.getReference() != null && !cont.getReference().isBlank()) {
            target.setReference(cont.getReference());
        }
        if ((target.getCaption() == null || target.getCaption().isBlank()) && cont.getCaption() != null && !cont.getCaption().isBlank()) {
            target.setCaption(cont.getCaption());
        }
        if ((target.getMediaUrl() == null || target.getMediaUrl().isBlank()) && cont.getMediaUrl() != null && !cont.getMediaUrl().isBlank()) {
            target.setMediaUrl(cont.getMediaUrl());
        }
        if (target.getQuestionRangeStart() == null && cont.getQuestionRangeStart() != null) {
            target.setQuestionRangeStart(cont.getQuestionRangeStart());
        }
        if (target.getQuestionRangeEnd() == null && cont.getQuestionRangeEnd() != null) {
            target.setQuestionRangeEnd(cont.getQuestionRangeEnd());
        }
        if (cont.getReferencedQuestionIds() != null && !cont.getReferencedQuestionIds().isEmpty()) {
            if (target.getReferencedQuestionIds() == null) {
                target.setReferencedQuestionIds(new ArrayList<>());
            }
            for (String qid : cont.getReferencedQuestionIds()) {
                if (qid != null && !qid.isBlank() && !target.getReferencedQuestionIds().contains(qid)) {
                    target.getReferencedQuestionIds().add(qid);
                }
            }
        }
    }

    /**
     * Resolves cross-batch links strictly between the questions and textual references
     * extracted for THIS exam import job (never referencing other exams in the database).
     */
    private void resolveCrossBatchTextualReferences(
            List<ParsedQuestionDTO> questions,
            List<ParsedTextualReferenceDTO> refs,
            List<Integer> questionBatchIndexes,
            List<Integer> refBatchIndexes
    ) {
        if (questions.isEmpty() || refs.isEmpty()) {
            return;
        }

        for (int qIdx = 0; qIdx < questions.size(); qIdx++) {
            ParsedQuestionDTO q = questions.get(qIdx);
            int qBatch = qIdx < questionBatchIndexes.size() ? questionBatchIndexes.get(qIdx) : Integer.MAX_VALUE;
            Integer qNum = parsePositiveInt(q.getIdentifier());
            String qIdNorm = q.getIdentifier() != null ? q.getIdentifier().trim() : "";

            List<Integer> linked = q.getTextualReferenceIndices() != null
                    ? new ArrayList<>(q.getTextualReferenceIndices())
                    : new ArrayList<>();

            // Rule 1: Explicit question range or explicit question IDs declared by a textual reference
            for (int rIdx = 0; rIdx < refs.size(); rIdx++) {
                int rBatch = rIdx < refBatchIndexes.size() ? refBatchIndexes.get(rIdx) : 0;
                if (rBatch > qBatch) {
                    continue;
                }
                ParsedTextualReferenceDTO ref = refs.get(rIdx);
                boolean matchedByRange = qNum != null
                        && ref.getQuestionRangeStart() != null
                        && ref.getQuestionRangeEnd() != null
                        && qNum >= ref.getQuestionRangeStart()
                        && qNum <= ref.getQuestionRangeEnd();
                boolean matchedByExplicitId = !qIdNorm.isEmpty()
                        && ref.getReferencedQuestionIds() != null
                        && ref.getReferencedQuestionIds().stream()
                        .anyMatch(id -> id != null && id.trim().equalsIgnoreCase(qIdNorm));

                if ((matchedByRange || matchedByExplicitId) && !linked.contains(rIdx)) {
                    linked.add(rIdx);
                }
            }

            // Rule 2: Explicit labels referenced by the question (e.g. ["TEXTO I"], ["TEXTO II"])
            List<String> qLabels = q.getTextualReferenceLabels() != null ? q.getTextualReferenceLabels() : List.of();
            boolean hasGenericLabel = false;
            for (String rawLabel : qLabels) {
                String normLabel = normalizeRefLabel(rawLabel);
                if (normLabel.isEmpty()) {
                    continue;
                }
                if (isGenericRefLabel(normLabel)) {
                    hasGenericLabel = true;
                    continue;
                }
                int bestRefIdx = findBestRefByLabel(refs, refBatchIndexes, qBatch, normLabel);
                if (bestRefIdx >= 0 && !linked.contains(bestRefIdx)) {
                    linked.add(bestRefIdx);
                }
            }

            // Rule 3: Generic reference ("TEXTO" / "TEXTO BASE") -> closest preceding textual reference in this exam
            if (linked.isEmpty() && hasGenericLabel) {
                int closestPrev = findClosestPrecedingRef(refBatchIndexes, qBatch);
                if (closestPrev >= 0) {
                    linked.add(closestPrev);
                }
            }

            if (!linked.isEmpty()) {
                q.setTextualReferenceIndices(linked);
                q.setTextualReferenceIndex(linked.get(0));
            }
        }
    }

    private int findBestRefByLabel(
            List<ParsedTextualReferenceDTO> refs,
            List<Integer> refBatchIndexes,
            int qBatch,
            String normTargetLabel
    ) {
        int bestPreceding = -1;
        int bestAny = -1;
        for (int rIdx = 0; rIdx < refs.size(); rIdx++) {
            ParsedTextualReferenceDTO ref = refs.get(rIdx);
            String refLabel = normalizeRefLabel(ref.getLabel());
            String refTitle = normalizeRefLabel(ref.getTitle());
            boolean matches = (!refLabel.isEmpty() && (refLabel.equals(normTargetLabel) || refLabel.contains(normTargetLabel) || normTargetLabel.contains(refLabel)))
                    || (!refTitle.isEmpty() && (refTitle.equals(normTargetLabel) || refTitle.startsWith(normTargetLabel + " ") || refTitle.contains(normTargetLabel)));
            if (matches) {
                int rBatch = rIdx < refBatchIndexes.size() ? refBatchIndexes.get(rIdx) : 0;
                if (rBatch <= qBatch) {
                    bestPreceding = rIdx;
                } else if (bestAny == -1) {
                    bestAny = rIdx;
                }
            }
        }
        return bestPreceding >= 0 ? bestPreceding : bestAny;
    }

    private int findClosestPrecedingRef(List<Integer> refBatchIndexes, int qBatch) {
        int best = -1;
        for (int rIdx = 0; rIdx < refBatchIndexes.size(); rIdx++) {
            if (refBatchIndexes.get(rIdx) <= qBatch) {
                best = rIdx;
            }
        }
        return best;
    }

    private boolean isGenericRefLabel(String normLabel) {
        return normLabel.equals("TEXTO")
                || normLabel.equals("TEXTO BASE")
                || normLabel.equals("TEXTO DE APOIO")
                || normLabel.equals("TEXTO ANTERIOR")
                || normLabel.equals("TEXTO MOTIVADOR");
    }

    private String normalizeRefLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String nfd = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD);
        String ascii = nfd.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[^A-Z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        // Normalize common Roman numerals after "TEXTO" (e.g. "TEXTO II" -> "TEXTO 2")
        return ascii
                .replaceAll("\\bTEXTO\\s+X\\b", "TEXTO 10")
                .replaceAll("\\bTEXTO\\s+IX\\b", "TEXTO 9")
                .replaceAll("\\bTEXTO\\s+VIII\\b", "TEXTO 8")
                .replaceAll("\\bTEXTO\\s+VII\\b", "TEXTO 7")
                .replaceAll("\\bTEXTO\\s+VI\\b", "TEXTO 6")
                .replaceAll("\\bTEXTO\\s+V\\b", "TEXTO 5")
                .replaceAll("\\bTEXTO\\s+IV\\b", "TEXTO 4")
                .replaceAll("\\bTEXTO\\s+III\\b", "TEXTO 3")
                .replaceAll("\\bTEXTO\\s+II\\b", "TEXTO 2")
                .replaceAll("\\bTEXTO\\s+I\\b", "TEXTO 1");
    }

    private Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("\\d+")) {
            return null;
        }
        try {
            int val = Integer.parseInt(trimmed);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int findMatchingDiscursiveIndex(List<ParsedQuestionDTO> list, ParsedQuestionDTO candidate) {
        String candId = candidate.getIdentifier() != null ? candidate.getIdentifier().trim().toLowerCase() : "";
        if (candId.isEmpty()) {
            return -1;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            ParsedQuestionDTO existing = list.get(i);
            if (!"DISCURSIVE".equalsIgnoreCase(existing.getQuestionType())) {
                continue;
            }
            String existId = existing.getIdentifier() != null ? existing.getIdentifier().trim().toLowerCase() : "";
            if (candId.equals(existId)) {
                return i;
            }
        }
        return -1;
    }

    private int findDuplicateQuestionIndex(List<ParsedQuestionDTO> list, ParsedQuestionDTO candidate) {
        if (candidate.getIdentifier() == null || candidate.getIdentifier().isBlank()) {
            return -1;
        }
        String candId = candidate.getIdentifier().trim();
        String candNorm = normalizeForDedup(candidate.getEnunciado());
        for (int i = 0; i < list.size(); i++) {
            ParsedQuestionDTO existing = list.get(i);
            if (!candId.equals(existing.getIdentifier() != null ? existing.getIdentifier().trim() : "")) {
                continue;
            }
            String existNorm = normalizeForDedup(existing.getEnunciado());
            if (!candNorm.isEmpty() && !existNorm.isEmpty()) {
                if (candNorm.equals(existNorm)) {
                    return i;
                }
                String shorter = candNorm.length() <= existNorm.length() ? candNorm : existNorm;
                String longer = candNorm.length() > existNorm.length() ? candNorm : existNorm;
                if (shorter.length() >= 25 && longer.contains(shorter)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private String normalizeForDedup(String text) {
        if (text == null) return "";
        String cleaned = text.replaceAll("!\\[[^\\]]*\\]\\([^)]+\\)", " ")
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .toLowerCase()
                .replaceAll("\\s+", " ")
                .trim();
        return cleaned.length() > 160 ? cleaned.substring(0, 160) : cleaned;
    }

    private void validateOwnership(ExamImportJob job, Long userId) {
        if (userId != null && job.getUserId() != null && !job.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não tem permissão para acessar este processamento.");
        }
    }

    private int statusRank(ExamImportJobStatus status) {
        if (status == null) return 9;
        return switch (status) {
            case PROCESSING -> 0;
            case QUEUED -> 1;
            case READY_FOR_REVIEW -> 2;
            case FAILED -> 3;
            case COMPLETED -> 4;
            case CANCELLED -> 5;
        };
    }

    private void cleanupTempFiles(ExamImportJob job) {
        try {
            if (job.getExamPdfPath() != null) {
                Path examPath = Paths.get(job.getExamPdfPath());
                Files.deleteIfExists(examPath);
                if (job.getAnswerKeyPdfPath() != null) {
                    Files.deleteIfExists(Paths.get(job.getAnswerKeyPdfPath()));
                }
                Path parent = examPath.getParent();
                if (parent != null && parent.startsWith(importsDir)) {
                    Files.deleteIfExists(parent);
                }
            }
        } catch (Exception e) {
            log.debug("Nao foi possivel limpar arquivos temporarios do job {}: {}", job.getId(), e.getMessage());
        }
    }

    private String writeJsonQuietly(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            log.warn("Erro ao serializar JSON do job: {}", e.getMessage());
            return null;
        }
    }

    private <T> T readJsonQuietly(String json, Class<T> clazz) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception e) {
            log.warn("Erro ao desserializar JSON do job: {}", e.getMessage());
            return null;
        }
    }

    private List<BatchExecutionRecord> readBatchesQuietly(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<BatchExecutionRecord> list = objectMapper.readValue(
                    json,
                    new TypeReference<List<BatchExecutionRecord>>() {}
            );
            return list != null ? new ArrayList<>(list) : new ArrayList<>();
        } catch (Exception e) {
            log.warn("Erro ao desserializar batches_json do job: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private List<ExamImportBatchSummaryDTO> toBatchSummaries(List<BatchExecutionRecord> batches) {
        return batches.stream()
                .map(b -> ExamImportBatchSummaryDTO.builder()
                        .batchIndex(b.getBatchIndex())
                        .startPage(b.getStartPage())
                        .endPage(b.getEndPage())
                        .status(b.getStatus())
                        .questionCount(b.getQuestionCount())
                        .attemptCount(b.getAttemptCount())
                        .userFriendlyError(b.getUserFriendlyError())
                        .build())
                .toList();
    }

    private ExamImportJobSummaryDTO toSummaryDTO(ExamImportJob job) {
        ParsedExamResponseDTO partial = readJsonQuietly(job.getPartialResultJson(), ParsedExamResponseDTO.class);
        List<BatchExecutionRecord> batches = readBatchesQuietly(job.getBatchesJson());
        int qCount = (partial != null && partial.getQuestions() != null) ? partial.getQuestions().size() : 0;
        int refCount = (partial != null && partial.getTextualReferences() != null) ? partial.getTextualReferences().size() : 0;
        int failedCount = (int) batches.stream().filter(b -> BATCH_FAILED.equals(b.getStatus())).count();
        boolean hasAk = job.getAnswerKeyPdfPath() != null && !job.getAnswerKeyPdfPath().isBlank();
        return ExamImportJobSummaryDTO.builder()
                .id(job.getId())
                .userId(job.getUserId())
                .testName(job.getTestName())
                .year(job.getYear())
                .originId(job.getOriginId())
                .areaId(job.getAreaId())
                .description(job.getDescription())
                .isPublic(job.getIsPublic())
                .status(job.getStatus())
                .priority(job.getPriority())
                .progressPercent(job.getProgressPercent())
                .completedBatches(job.getCompletedBatches())
                .failedBatches(failedCount)
                .totalBatches(job.getTotalBatches())
                .totalPages(job.getTotalPages())
                .extractedQuestionCount(qCount)
                .extractionEngine(job.getExtractionEngine())
                .extractionModel(job.getExtractionModel())
                .fallbackReason(job.getFallbackReason())
                .examFileName(job.getExamFileName())
                .answerKeyFileName(job.getAnswerKeyFileName())
                .hasAnswerKey(hasAk)
                .answerKeyStatus(job.getAnswerKeyStatus() != null ? job.getAnswerKeyStatus() : (hasAk ? "PENDING" : "NONE"))
                .answerKeyError(job.getAnswerKeyError())
                .textualMappingStatus(job.getTextualMappingStatus() != null ? job.getTextualMappingStatus() : "NONE")
                .textualMappingError(job.getTextualMappingError())
                .textualReferenceCount(refCount)
                .errorMessage(job.getErrorMessage())
                .userFriendlyError(job.getUserFriendlyError())
                .canRetry(isExamFileAvailable(job))
                .createdTestId(job.getCreatedTestId())
                .createdAt(job.getCreatedAt())
                .updatedAt(job.getUpdatedAt())
                .build();
    }

    private ExamImportJobDetailDTO toDetailDTO(ExamImportJob job) {
        ParsedExamResponseDTO partial = readJsonQuietly(job.getPartialResultJson(), ParsedExamResponseDTO.class);
        ParsedAnswerKeyResponseDTO ak = readJsonQuietly(job.getAnswerKeyJson(), ParsedAnswerKeyResponseDTO.class);
        List<BatchExecutionRecord> batches = readBatchesQuietly(job.getBatchesJson());
        int qCount = (partial != null && partial.getQuestions() != null) ? partial.getQuestions().size() : 0;
        int refCount = (partial != null && partial.getTextualReferences() != null) ? partial.getTextualReferences().size() : 0;
        int failedCount = (int) batches.stream().filter(b -> BATCH_FAILED.equals(b.getStatus())).count();
        boolean hasAk = job.getAnswerKeyPdfPath() != null && !job.getAnswerKeyPdfPath().isBlank();
        return ExamImportJobDetailDTO.builder()
                .id(job.getId())
                .userId(job.getUserId())
                .testName(job.getTestName())
                .year(job.getYear())
                .originId(job.getOriginId())
                .areaId(job.getAreaId())
                .description(job.getDescription())
                .isPublic(job.getIsPublic())
                .status(job.getStatus())
                .priority(job.getPriority())
                .progressPercent(job.getProgressPercent())
                .completedBatches(job.getCompletedBatches())
                .failedBatches(failedCount)
                .totalBatches(job.getTotalBatches())
                .totalPages(job.getTotalPages())
                .extractedQuestionCount(qCount)
                .extractionEngine(job.getExtractionEngine())
                .extractionModel(job.getExtractionModel())
                .fallbackReason(job.getFallbackReason())
                .examFileName(job.getExamFileName())
                .answerKeyFileName(job.getAnswerKeyFileName())
                .hasAnswerKey(hasAk)
                .answerKeyStatus(job.getAnswerKeyStatus() != null ? job.getAnswerKeyStatus() : (hasAk ? "PENDING" : "NONE"))
                .answerKeyError(job.getAnswerKeyError())
                .textualMappingStatus(job.getTextualMappingStatus() != null ? job.getTextualMappingStatus() : "NONE")
                .textualMappingError(job.getTextualMappingError())
                .textualReferenceCount(refCount)
                .errorMessage(job.getErrorMessage())
                .userFriendlyError(job.getUserFriendlyError())
                .canRetry(isExamFileAvailable(job))
                .createdTestId(job.getCreatedTestId())
                .batches(toBatchSummaries(batches))
                .partialResult(partial)
                .answerKeyResult(ak)
                .createdAt(job.getCreatedAt())
                .updatedAt(job.getUpdatedAt())
                .build();
    }
}
