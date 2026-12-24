package github.felkng.olha_minha_questao.service;

import tools.jackson.databind.ObjectMapper;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJob;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJobStatus;
import github.felkng.olha_minha_questao.domain.repository.ExamImportJobRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedQuestionDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedTextualReferenceDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
}
