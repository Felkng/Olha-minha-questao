package github.felkng.olha_minha_questao.service;

import tools.jackson.databind.ObjectMapper;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJob;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJobStatus;
import github.felkng.olha_minha_questao.domain.repository.ExamImportJobRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedQuestionDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedTextualReferenceDTO;
import github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamImportQueueServiceTest {

    @TempDir
    Path tempDir;

    private ExamImportJobRepository jobRepository;
    private ExamParserService examParserService;
    private ExamImportQueueService queueService;

    @BeforeEach
    void setUp() {
        jobRepository = Mockito.mock(ExamImportJobRepository.class);
        TestRepository testRepository = Mockito.mock(TestRepository.class);
        examParserService = Mockito.mock(ExamParserService.class);
        queueService = new ExamImportQueueService(
                jobRepository,
                testRepository,
                examParserService,
                new ObjectMapper(),
                tempDir.toString(),
                2,
                3
        );
    }

    @Test
    void mergeBatchResultsOffsetsTextualReferencesAndMarksDuplicates() {
        ParsedExamResponseDTO batch0 = ParsedExamResponseDTO.builder()
                .detectedTitle("ANALISTA DE SISTEMAS")
                .extractionEngine("ai")
                .extractionModel("gemini-3.5-flash")
                .textualReferences(List.of(ParsedTextualReferenceDTO.builder().id("ref_1").title("Texto 1").build()))
                .questions(List.of(
                        ParsedQuestionDTO.builder().identifier("1").section("INGLES").enunciado("Q1 EN").textualReferenceIndex(0).build()
                ))
                .build();

        ParsedExamResponseDTO batch1 = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .extractionModel("gemini-3.5-flash")
                .textualReferences(List.of(ParsedTextualReferenceDTO.builder().id("ref_1").title("Texto 2").build()))
                .questions(List.of(
                        ParsedQuestionDTO.builder().identifier("1").section("ESPANHOL").enunciado("Q1 ES").textualReferenceIndex(0).build(),
                        ParsedQuestionDTO.builder().identifier("2").section("ESPECIFICOS").enunciado("Q2").build()
                ))
                .build();

        ParsedExamResponseDTO merged = queueService.mergeBatchResults(Map.of(0, batch0, 1, batch1), 2);

        assertEquals("ANALISTA DE SISTEMAS", merged.getDetectedTitle());
        assertEquals("ai", merged.getExtractionEngine());
        assertEquals("gemini-3.5-flash", merged.getExtractionModel());
        assertEquals(2, merged.getTextualReferences().size());
        assertEquals(3, merged.getQuestions().size());
        assertEquals(0, merged.getQuestions().get(0).getTextualReferenceIndex());
        assertEquals(1, merged.getQuestions().get(1).getTextualReferenceIndex());
        assertEquals(1, merged.getDuplicateGroups().size());
        assertEquals("1", merged.getDuplicateGroups().get(0).getIdentifier());
        assertTrue(Boolean.TRUE.equals(merged.getQuestions().get(0).getIsDuplicate()));
    }

    @Test
    void updatePriorityClampsAndPersists() {
        ExamImportJob job = ExamImportJob.builder()
                .id(10L)
                .userId(1L)
                .testName("Prova Teste")
                .year(2025)
                .status(ExamImportJobStatus.QUEUED)
                .priority(5)
                .examPdfPath("/tmp/exam.pdf")
                .build();

        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(ExamImportJob.class))).thenAnswer(inv -> inv.getArgument(0));

        var summary = queueService.updatePriority(10L, 150, 1L);
        assertEquals(100, summary.getPriority());
    }

    @Test
    void mergeBatchResultsStitchesContinuationsAndPrefersAiOverLegacy() {
        ParsedExamResponseDTO legacyBatch = ParsedExamResponseDTO.builder()
                .extractionEngine("legacy")
                .questions(List.of(
                        ParsedQuestionDTO.builder()
                                .identifier("16")
                                .section("DIREITO")
                                .enunciado("O Congresso Nacional realizou uma sessao solene para debater temas essenciais.")
                                .alternatives(List.of(
                                        github.felkng.olha_minha_questao.dto.parser.ParsedAlternativeDTO.builder().identifier("A").text("Alt A legado").build()
                                ))
                                .build()
                ))
                .build();

        ParsedExamResponseDTO aiBatch = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .extractionModel("gemini-3.5-flash-lite")
                .questions(List.of(
                        ParsedQuestionDTO.builder()
                                .identifier("16")
                                .section("DIREITO")
                                .enunciado("O Congresso Nacional realizou uma sessao solene para debater temas essenciais.")
                                .alternatives(List.of(
                                        github.felkng.olha_minha_questao.dto.parser.ParsedAlternativeDTO.builder().identifier("A").text("Alt A IA").build(),
                                        github.felkng.olha_minha_questao.dto.parser.ParsedAlternativeDTO.builder().identifier("B").text("Alt B IA").build()
                                ))
                                .build()
                ))
                .build();

        ParsedExamResponseDTO contBatch = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .extractionModel("gemini-3.5-flash-lite")
                .questions(List.of(
                        ParsedQuestionDTO.builder()
                                .identifier("16")
                                .continuesFromPrevious(true)
                                .alternatives(List.of(
                                        github.felkng.olha_minha_questao.dto.parser.ParsedAlternativeDTO.builder().identifier("C").text("Alt C IA").build()
                                ))
                                .build()
                ))
                .build();

        ParsedExamResponseDTO merged = queueService.mergeBatchResults(Map.of(0, legacyBatch, 1, aiBatch, 2, contBatch), 3);
        assertEquals(1, merged.getQuestions().size());
        assertEquals(3, merged.getQuestions().get(0).getAlternatives().size());
        assertEquals("Alt A IA", merged.getQuestions().get(0).getAlternatives().get(0).getText());
        assertEquals("C", merged.getQuestions().get(0).getAlternatives().get(2).getIdentifier());
    }

    @Test
    void partialBatchFailurePreservesCompletedBatchesAndRetryOnlyReprocessesFailed() throws Exception {
        Path pdfPath = tempDir.resolve("prova.pdf");
        Files.write(pdfPath, "fake-pdf".getBytes());

        ExamImportJob job = ExamImportJob.builder()
                .id(42L)
                .userId(7L)
                .testName("Prova Parcial")
                .year(2026)
                .status(ExamImportJobStatus.PROCESSING)
                .priority(5)
                .examPdfPath(pdfPath.toString())
                .examFileName("prova.pdf")
                .answerKeyStatus("NONE")
                .build();

        when(jobRepository.findById(42L)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(ExamImportJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(examParserService.inspectPdf(any(), anyString())).thenReturn(
                PdfInspectionDTO.builder().totalPages(4).pagesPerBatch(2).build()
        );

        ParsedExamResponseDTO batch0Resp = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .questions(List.of(ParsedQuestionDTO.builder().identifier("1").enunciado("Questão 1").build()))
                .build();
        ParsedExamResponseDTO batch1Resp = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .questions(List.of(ParsedQuestionDTO.builder().identifier("2").enunciado("Questão 2").build()))
                .build();

        when(examParserService.parseExamPdfBatch(any(), anyString(), eq(1), eq(2), eq(4)))
                .thenReturn(batch0Resp);
        when(examParserService.parseExamPdfBatch(any(), anyString(), eq(3), eq(4), eq(4)))
                .thenThrow(new RuntimeException("Read timed out"))
                .thenReturn(batch1Resp);

        // 1a execução: bloco 0 ok, bloco 1 falha
        queueService.processSingleJob(42L);

        assertEquals(ExamImportJobStatus.FAILED, job.getStatus());
        assertEquals(1, job.getCompletedBatches());
        assertNotNull(job.getUserFriendlyError());
        var detailAfterFail = queueService.getJobDetail(42L, 7L);
        assertEquals(1, detailAfterFail.getFailedBatches());
        assertEquals(2, detailAfterFail.getBatches().size());
        assertEquals("COMPLETED", detailAfterFail.getBatches().get(0).getStatus());
        assertEquals("FAILED", detailAfterFail.getBatches().get(1).getStatus());
        assertEquals(1, detailAfterFail.getPartialResult().getQuestions().size());
        assertTrue(Boolean.TRUE.equals(detailAfterFail.getCanRetry()));

        // Retry FAILED_ONLY: deve reprocessar somente o bloco 1 (págs 3-4)
        queueService.retryJob(42L, "FAILED_ONLY", 7L);
        assertEquals(ExamImportJobStatus.QUEUED, job.getStatus());
        job.setStatus(ExamImportJobStatus.PROCESSING);
        queueService.processSingleJob(42L);

        assertEquals(ExamImportJobStatus.READY_FOR_REVIEW, job.getStatus());
        assertEquals(100, job.getProgressPercent());
        assertNull(job.getUserFriendlyError());
        var detailAfterRetry = queueService.getJobDetail(42L, 7L);
        assertEquals(0, detailAfterRetry.getFailedBatches());
        assertEquals(2, detailAfterRetry.getPartialResult().getQuestions().size());

        // Bloco 0 (págs 1-2) foi chamado apenas 1 vez; Bloco 1 (págs 3-4) foi chamado 2 vezes
        verify(examParserService, times(1)).parseExamPdfBatch(any(), anyString(), eq(1), eq(2), eq(4));
        verify(examParserService, times(2)).parseExamPdfBatch(any(), anyString(), eq(3), eq(4), eq(4));
    }

    @Test
    void retrySingleBatchAndFullRetryResetStateProperly() throws Exception {
        Path pdfPath = tempDir.resolve("prova2.pdf");
        Files.write(pdfPath, "fake-pdf".getBytes());

        ExamImportJob job = ExamImportJob.builder()
                .id(43L)
                .userId(7L)
                .testName("Prova Retry")
                .year(2026)
                .status(ExamImportJobStatus.FAILED)
                .priority(5)
                .examPdfPath(pdfPath.toString())
                .examFileName("prova2.pdf")
                .answerKeyStatus("NONE")
                .batchesJson("[{\"batchIndex\":0,\"startPage\":1,\"endPage\":2,\"status\":\"COMPLETED\",\"questionCount\":3,\"attemptCount\":1},"
                        + "{\"batchIndex\":1,\"startPage\":3,\"endPage\":4,\"status\":\"FAILED\",\"questionCount\":0,\"attemptCount\":1}]")
                .build();

        when(jobRepository.findById(43L)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(ExamImportJob.class))).thenAnswer(inv -> inv.getArgument(0));

        var afterSingle = queueService.retryBatch(43L, 1, 7L);
        assertEquals(ExamImportJobStatus.QUEUED, afterSingle.getStatus());
        assertEquals(1, afterSingle.getCompletedBatches());

        job.setStatus(ExamImportJobStatus.FAILED);
        var afterFull = queueService.retryJob(43L, "FULL", 7L);
        assertEquals(ExamImportJobStatus.QUEUED, afterFull.getStatus());
        assertEquals(0, afterFull.getCompletedBatches());
        assertNull(job.getBatchesJson());
        assertNull(job.getPartialResultJson());
    }

    @Test
    void classifyUserFriendlyErrorNeverLeaksTechnicalTerms() {
        String msgRate = queueService.classifyUserFriendlyError(new RuntimeException("429 RESOURCE_EXHAUSTED Gemini"), 3, 4);
        assertTrue(msgRate.contains("páginas 3 a 4"));
        assertFalse(msgRate.toLowerCase().contains("gemini"));
        assertFalse(msgRate.contains("429"));

        String msgTimeout = queueService.classifyUserFriendlyError(new RuntimeException("Read timed out calling FastAPI Worker"), 5, 5);
        assertTrue(msgTimeout.contains("página 5"));
        assertFalse(msgTimeout.toLowerCase().contains("worker"));
        assertFalse(msgTimeout.toLowerCase().contains("fastapi"));

        String msgRecitation = queueService.classifyUserFriendlyError(
                new RuntimeException("Resposta vazia (finish_reason=FinishReason.RECITATION)"), 1, 2
        );
        assertTrue(msgRecitation.contains("páginas 1 a 2"));
        assertFalse(msgRecitation.toLowerCase().contains("recitation"));
    }

    @Test
    void mergeBatchResultsMapsCrossBatchTextualReferencesByRangeLabelAndContinuation() {
        ParsedExamResponseDTO batch0 = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .textualReferences(List.of(
                        ParsedTextualReferenceDTO.builder()
                                .id("ref_1")
                                .label("TEXTO I")
                                .title("A evolução da tecnologia")
                                .content("Primeiro parágrafo do Texto I.")
                                .questionRangeStart(1)
                                .questionRangeEnd(4)
                                .build()
                ))
                .questions(List.of(
                        ParsedQuestionDTO.builder()
                                .identifier("1")
                                .enunciado("Com base no Texto I, julgue.")
                                .textualReferenceIndex(0)
                                .textualReferenceIndices(List.of(0))
                                .textualReferenceLabels(List.of("TEXTO I"))
                                .build()
                ))
                .build();

        ParsedExamResponseDTO batch1 = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .textualReferences(List.of(
                        ParsedTextualReferenceDTO.builder()
                                .id("ref_1")
                                .content("Segundo parágrafo continuado do Texto I.")
                                .continuesFromPrevious(true)
                                .build()
                ))
                .questions(List.of(
                        ParsedQuestionDTO.builder()
                                .identifier("3")
                                .enunciado("Ainda sobre o texto...")
                                .build(),
                        ParsedQuestionDTO.builder()
                                .identifier("5")
                                .enunciado("Segundo o Texto 1, assinale a correta.")
                                .textualReferenceLabels(List.of("TEXTO 1"))
                                .build(),
                        ParsedQuestionDTO.builder()
                                .identifier("6")
                                .enunciado("De acordo com o texto base...")
                                .textualReferenceLabels(List.of("TEXTO BASE"))
                                .build()
                ))
                .build();

        ParsedExamResponseDTO merged = queueService.mergeBatchResults(Map.of(0, batch0, 1, batch1), 2);

        // Texto I continuado entre blocos deve ser consolidado em 1 único texto de apoio
        assertEquals(1, merged.getTextualReferences().size());
        assertTrue(merged.getTextualReferences().get(0).getContent().contains("Primeiro parágrafo"));
        assertTrue(merged.getTextualReferences().get(0).getContent().contains("Segundo parágrafo"));

        // Q1 (local), Q3 (por faixa 1..4), Q5 (por rótulo TEXTO 1 == TEXTO I) e Q6 (genérico TEXTO BASE) todos vinculados ao índice 0
        assertEquals(4, merged.getQuestions().size());
        for (ParsedQuestionDTO q : merged.getQuestions()) {
            assertEquals(0, q.getTextualReferenceIndex(), "Questão " + q.getIdentifier() + " deveria estar vinculada ao Texto I");
            assertEquals(List.of(0), q.getTextualReferenceIndices());
        }
    }

    @Test
    void dedicatedTextualMappingStageRunsAfterBatchesAndSupportsIsolatedRetry() throws Exception {
        Path pdfPath = tempDir.resolve("prova_com_texto.pdf");
        Files.write(pdfPath, "fake-pdf".getBytes());

        ExamImportJob job = ExamImportJob.builder()
                .id(55L)
                .userId(9L)
                .testName("Prova com Textos")
                .year(2026)
                .status(ExamImportJobStatus.PROCESSING)
                .priority(5)
                .examPdfPath(pdfPath.toString())
                .examFileName("prova_com_texto.pdf")
                .answerKeyStatus("NONE")
                .textualMappingStatus("NONE")
                .build();

        when(jobRepository.findById(55L)).thenReturn(Optional.of(job));
        when(jobRepository.save(any(ExamImportJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(examParserService.inspectPdf(any(), anyString())).thenReturn(
                PdfInspectionDTO.builder().totalPages(2).pagesPerBatch(2).build()
        );

        ParsedExamResponseDTO batchResp = ParsedExamResponseDTO.builder()
                .extractionEngine("ai")
                .textualReferences(List.of(
                        ParsedTextualReferenceDTO.builder().id("ref_1").label("TEXTO I").title("Charge").content("Imagem").build()
                ))
                .questions(List.of(
                        ParsedQuestionDTO.builder().identifier("1").enunciado("Na charge acima...").build(),
                        ParsedQuestionDTO.builder().identifier("2").enunciado("Quanto é 2+2?").build()
                ))
                .build();
        when(examParserService.parseExamPdfBatch(any(), anyString(), eq(1), eq(2), eq(2))).thenReturn(batchResp);

        // 1a tentativa do agente de mapeamento falha; 2a tentativa mapeia Q0 -> [0], Q1 -> []
        when(examParserService.mapTextualReferences(any(), any()))
                .thenThrow(new RuntimeException("503 UNAVAILABLE"))
                .thenReturn(Map.of(0, List.of(0), 1, List.of()));

        queueService.processSingleJob(55L);
        assertEquals(ExamImportJobStatus.FAILED, job.getStatus());
        assertEquals("FAILED", job.getTextualMappingStatus());

        // Retry apenas do mapeamento textual (sem reprocessar blocos da prova!)
        queueService.retryTextualMapping(55L, 9L);
        assertEquals(ExamImportJobStatus.QUEUED, job.getStatus());
        assertEquals("PENDING", job.getTextualMappingStatus());

        job.setStatus(ExamImportJobStatus.PROCESSING);
        queueService.processSingleJob(55L);

        assertEquals(ExamImportJobStatus.READY_FOR_REVIEW, job.getStatus());
        assertEquals("COMPLETED", job.getTextualMappingStatus());
        var detail = queueService.getJobDetail(55L, 9L);
        assertEquals(0, detail.getPartialResult().getQuestions().get(0).getTextualReferenceIndex());
        assertNull(detail.getPartialResult().getQuestions().get(1).getTextualReferenceIndex());
        verify(examParserService, times(1)).parseExamPdfBatch(any(), anyString(), eq(1), eq(2), eq(2));
        verify(examParserService, times(2)).mapTextualReferences(any(), any());
    }
}
