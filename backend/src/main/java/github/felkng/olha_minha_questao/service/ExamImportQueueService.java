package github.felkng.olha_minha_questao.service;

import tools.jackson.databind.ObjectMapper;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJob;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJobStatus;
import github.felkng.olha_minha_questao.domain.repository.ExamImportJobRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.dto.parser.DuplicateQuestionGroupDTO;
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
            @Value("${app.import-queue.max-concurrent-jobs:2}") int maxConcurrentJobs,
            @Value("${app.import-queue.max-parallel-batches:3}") int maxParallelBatchesPerJob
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

    @PostConstruct
    public void init() {
        this.queueDispatcherPool = Executors.newFixedThreadPool(maxConcurrentJobs);
        // Recover jobs interrupted during container restart
        List<ExamImportJob> interrupted = jobRepository.findByStatusOrderByPriorityDescCreatedAtAsc(ExamImportJobStatus.PROCESSING);
        for (ExamImportJob job : interrupted) {
            job.setStatus(ExamImportJobStatus.QUEUED);
            job.setProgressPercent(0);
            job.setCompletedBatches(0);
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

    private void processSingleJob(Long jobId) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        cancellationFlags.put(jobId, cancelled);
        ExecutorService batchPool = Executors.newFixedThreadPool(maxParallelBatchesPerJob);

        try {
            ExamImportJob job = jobRepository.findById(jobId).orElse(null);
            if (job == null || job.getStatus() == ExamImportJobStatus.CANCELLED) {
                return;
            }

            byte[] examBytes = Files.readAllBytes(Paths.get(job.getExamPdfPath()));
            PdfInspectionDTO inspection = examParserService.inspectPdf(examBytes, job.getExamFileName());
            int totalPages = inspection.getTotalPages() != null && inspection.getTotalPages() > 0 ? inspection.getTotalPages() : 1;
            int pagesPerBatch = inspection.getPagesPerBatch() != null && inspection.getPagesPerBatch() > 0 ? inspection.getPagesPerBatch() : 3;

            List<int[]> pageRanges = new ArrayList<>();
            for (int start = 1; start <= totalPages; start += pagesPerBatch) {
                int end = Math.min(totalPages, start + pagesPerBatch - 1);
                pageRanges.add(new int[]{start, end});
            }

            job.setTotalPages(totalPages);
            job.setTotalBatches(pageRanges.size());
            job.setCompletedBatches(0);
            job.setProgressPercent(5);
            if (inspection.getFingerprint() != null) {
                job.setFingerprintJson(writeJsonQuietly(inspection.getFingerprint()));
            }
            jobRepository.save(job);

            boolean hasAnswerKey = job.getAnswerKeyPdfPath() != null && !job.getAnswerKeyPdfPath().isBlank();
            int examMaxProgress = hasAnswerKey ? 85 : 98;

            Map<Integer, ParsedExamResponseDTO> batchResults = new ConcurrentHashMap<>();
            AtomicInteger completedCounter = new AtomicInteger(0);
            Object mergeLock = new Object();

            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (int i = 0; i < pageRanges.size(); i++) {
                final int batchIdx = i;
                final int startPage = pageRanges.get(i)[0];
                final int endPage = pageRanges.get(i)[1];

                CompletableFuture<Void> f = CompletableFuture.runAsync(() -> {
                    if (cancelled.get()) {
                        return;
                    }
                    ParsedExamResponseDTO batchDto = examParserService.parseExamPdfBatch(
                            examBytes, job.getExamFileName(), startPage, endPage, totalPages
                    );
                    if (cancelled.get()) {
                        return;
                    }
                    batchResults.put(batchIdx, batchDto);
                    int done = completedCounter.incrementAndGet();

                    synchronized (mergeLock) {
                        ParsedExamResponseDTO merged = mergeBatchResults(batchResults, pageRanges.size());
                        int pct = 5 + (int) Math.round(((double) done / pageRanges.size()) * (examMaxProgress - 5));
                        ExamImportJob fresh = jobRepository.findById(jobId).orElse(null);
                        if (fresh == null || fresh.getStatus() == ExamImportJobStatus.CANCELLED) {
                            cancelled.set(true);
                            return;
                        }
                        fresh.setCompletedBatches(done);
                        fresh.setProgressPercent(Math.min(examMaxProgress, pct));
                        fresh.setExtractionEngine(merged.getExtractionEngine());
                        fresh.setExtractionModel(merged.getExtractionModel());
                        fresh.setFallbackReason(merged.getFallbackReason());
                        fresh.setPartialResultJson(writeJsonQuietly(merged));
                        jobRepository.save(fresh);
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

            ParsedExamResponseDTO finalExam = mergeBatchResults(batchResults, pageRanges.size());
            finalJob.setPartialResultJson(writeJsonQuietly(finalExam));
            finalJob.setExtractionEngine(finalExam.getExtractionEngine());
            finalJob.setExtractionModel(finalExam.getExtractionModel());
            finalJob.setFallbackReason(finalExam.getFallbackReason());

            if (hasAnswerKey) {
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
            }

            finalJob.setStatus(ExamImportJobStatus.READY_FOR_REVIEW);
            finalJob.setProgressPercent(100);
            jobRepository.save(finalJob);
            log.info("Job {} concluido com {} questoes ({})", jobId, finalExam.getQuestions().size(), finalExam.getExtractionEngine());

        } catch (Exception e) {
            log.error("Erro no processamento assincrono do job {}", jobId, e);
            jobRepository.findById(jobId).ifPresent(failedJob -> {
                if (failedJob.getStatus() != ExamImportJobStatus.CANCELLED) {
                    failedJob.setStatus(ExamImportJobStatus.FAILED);
                    String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
                    failedJob.setErrorMessage(msg != null ? msg : "Erro inesperado ao processar PDF.");
                    jobRepository.save(failedJob);
                }
            });
        } finally {
            batchPool.shutdownNow();
            cancellationFlags.remove(jobId);
        }
    }

    ParsedExamResponseDTO mergeBatchResults(Map<Integer, ParsedExamResponseDTO> batchResults, int totalBatches) {
        List<ParsedQuestionDTO> mergedQuestions = new ArrayList<>();
        List<String> questionEngines = new ArrayList<>();
        List<ParsedTextualReferenceDTO> mergedRefs = new ArrayList<>();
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

            int refOffset = mergedRefs.size();
            if (batch.getTextualReferences() != null) {
                for (ParsedTextualReferenceDTO ref : batch.getTextualReferences()) {
                    mergedRefs.add(ref);
                }
            }
            if (batch.getQuestions() != null) {
                for (ParsedQuestionDTO q : batch.getQuestions()) {
                    List<Integer> globalRefIndices = new ArrayList<>();
                    if (q.getTextualReferenceIndices() != null) {
                        for (Integer localIdx : q.getTextualReferenceIndices()) {
                            if (localIdx != null && localIdx >= 0) {
                                int gIdx = refOffset + localIdx;
                                if (!globalRefIndices.contains(gIdx)) {
                                    globalRefIndices.add(gIdx);
                                }
                            }
                        }
                    }
                    Integer localRefIdx = q.getTextualReferenceIndex();
                    Integer globalRefIdx = (localRefIdx != null && localRefIdx >= 0) ? (refOffset + localRefIdx) : null;
                    if (globalRefIdx != null && !globalRefIndices.contains(globalRefIdx)) {
                        globalRefIndices.add(0, globalRefIdx);
                    } else if (globalRefIdx == null && !globalRefIndices.isEmpty()) {
                        globalRefIdx = globalRefIndices.get(0);
                    }

                    List<github.felkng.olha_minha_questao.dto.parser.ParsedAlternativeDTO> safeAlts =
                            q.getAlternatives() != null ? new ArrayList<>(q.getAlternatives()) : new ArrayList<>();
                    List<String> safeImages =
                            q.getImages() != null ? new ArrayList<>(q.getImages()) : new ArrayList<>();

                    ParsedQuestionDTO candidate = ParsedQuestionDTO.builder()
                            .identifier(q.getIdentifier())
                            .questionType(q.getQuestionType() != null ? q.getQuestionType() : "OBJECTIVE")
                            .enunciado(q.getEnunciado())
                            .section(q.getSection())
                            .textualReferenceIndex(globalRefIdx)
                            .textualReferenceIndices(globalRefIndices)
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
                        }
                        continue;
                    }

                    mergedQuestions.add(candidate);
                    questionEngines.add(batchEngine);
                }
            }
        }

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

    private ExamImportJobSummaryDTO toSummaryDTO(ExamImportJob job) {
        ParsedExamResponseDTO partial = readJsonQuietly(job.getPartialResultJson(), ParsedExamResponseDTO.class);
        int qCount = (partial != null && partial.getQuestions() != null) ? partial.getQuestions().size() : 0;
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
                .totalBatches(job.getTotalBatches())
                .totalPages(job.getTotalPages())
                .extractedQuestionCount(qCount)
                .extractionEngine(job.getExtractionEngine())
                .extractionModel(job.getExtractionModel())
                .fallbackReason(job.getFallbackReason())
                .examFileName(job.getExamFileName())
                .answerKeyFileName(job.getAnswerKeyFileName())
                .hasAnswerKey(job.getAnswerKeyPdfPath() != null && !job.getAnswerKeyPdfPath().isBlank())
                .errorMessage(job.getErrorMessage())
                .createdTestId(job.getCreatedTestId())
                .createdAt(job.getCreatedAt())
                .updatedAt(job.getUpdatedAt())
                .build();
    }

    private ExamImportJobDetailDTO toDetailDTO(ExamImportJob job) {
        ParsedExamResponseDTO partial = readJsonQuietly(job.getPartialResultJson(), ParsedExamResponseDTO.class);
        ParsedAnswerKeyResponseDTO ak = readJsonQuietly(job.getAnswerKeyJson(), ParsedAnswerKeyResponseDTO.class);
        int qCount = (partial != null && partial.getQuestions() != null) ? partial.getQuestions().size() : 0;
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
                .totalBatches(job.getTotalBatches())
                .totalPages(job.getTotalPages())
                .extractedQuestionCount(qCount)
                .extractionEngine(job.getExtractionEngine())
                .extractionModel(job.getExtractionModel())
                .fallbackReason(job.getFallbackReason())
                .examFileName(job.getExamFileName())
                .answerKeyFileName(job.getAnswerKeyFileName())
                .hasAnswerKey(job.getAnswerKeyPdfPath() != null && !job.getAnswerKeyPdfPath().isBlank())
                .errorMessage(job.getErrorMessage())
                .createdTestId(job.getCreatedTestId())
                .partialResult(partial)
                .answerKeyResult(ak)
                .createdAt(job.getCreatedAt())
                .updatedAt(job.getUpdatedAt())
                .build();
    }
}
