package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Origin;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.Test;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.domain.repository.TextualReferenceRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.parser.PdfFingerprintDTO;
import github.felkng.olha_minha_questao.dto.parser.SimilarTestMatchDTO;
import github.felkng.olha_minha_questao.mapper.QuestionMapper;
import github.felkng.olha_minha_questao.mapper.TestMapper;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

class ExamSimilarityServiceTest {

    private TestRepository testRepository;
    private QuestionRepository questionRepository;
    private ExamSimilarityService service;

    @BeforeEach
    void setUp() {
        ExamParserService examParserService = Mockito.mock(ExamParserService.class);
        testRepository = Mockito.mock(TestRepository.class);
        questionRepository = Mockito.mock(QuestionRepository.class);
        TextualReferenceRepository textualReferenceRepository = Mockito.mock(TextualReferenceRepository.class);
        OriginRepository originRepository = Mockito.mock(OriginRepository.class);
        AreaRepository areaRepository = Mockito.mock(AreaRepository.class);
        UserRepository userRepository = Mockito.mock(UserRepository.class);
        TestMapper testMapper = Mockito.mock(TestMapper.class);
        QuestionMapper questionMapper = Mockito.mock(QuestionMapper.class);

        service = new ExamSimilarityService(
                examParserService,
                testRepository,
                questionRepository,
                textualReferenceRepository,
                originRepository,
                areaRepository,
                userRepository,
                testMapper,
                questionMapper
        );
    }

    @org.junit.jupiter.api.Test
    void exactHashReturns100EvenForDeletedTest() {
        Test archived = Test.builder()
                .id(10L)
                .name("Concurso Analista 2025")
                .year(2025)
                .isPublic(true)
                .deleted(true)
                .sourceFileHash("abc123def456")
                .build();

        when(testRepository.findAll()).thenReturn(List.of(archived));
        when(questionRepository.findAllQuestionsByTestIdIncludingDeleted(10L))
                .thenReturn(List.of(Question.builder().id(1L).build(), Question.builder().id(2L).build()));

        PdfFingerprintDTO fp = PdfFingerprintDTO.builder()
                .fileHash("abc123def456")
                .build();

        List<SimilarTestMatchDTO> matches = service.findSimilarMatches(fp, "Outro Nome", 2025, null);
        assertEquals(1, matches.size());
        assertEquals(100, matches.get(0).getSimilarityScore());
        assertEquals("ARCHIVED_DELETED", matches.get(0).getMatchStatus());
        assertEquals(2, matches.get(0).getQuestionCount());
    }

    @org.junit.jupiter.api.Test
    void fuzzyMatchDetectsSameExamWithDifferentHash() {
        Test privateTest = Test.builder()
                .id(20L)
                .name("FUVEST 2025 - Prova Tipo A")
                .year(2025)
                .origin(Origin.builder().id(1L).name("FUVEST").build())
                .isPublic(false)
                .deleted(false)
                .sourceFileHash("different_hash")
                .examCode("TIPO A")
                .fingerprintTitle("FUVEST 2025 PRIMEIRA FASE")
                .fingerprintBanca("FUVEST")
                .fingerprintTextSignature("fuvest 2025 primeira fase questao 01 assinale a alternativa correta sobre algoritmos e estruturas de dados")
                .build();

        when(testRepository.findAll()).thenReturn(List.of(privateTest));
        when(questionRepository.findAllQuestionsByTestIdIncludingDeleted(20L))
                .thenReturn(List.of(Question.builder().id(1L).build()));

        PdfFingerprintDTO fp = PdfFingerprintDTO.builder()
                .fileHash("new_reencoded_pdf_hash")
                .examCode("TIPO A")
                .detectedTitle("FUVEST 2025 PRIMEIRA FASE")
                .detectedYear(2025)
                .detectedBanca("FUVEST")
                .textSignature("fuvest 2025 primeira fase questao 01 assinale a alternativa correta sobre algoritmos estruturas dados")
                .build();

        List<SimilarTestMatchDTO> matches = service.findSimilarMatches(fp, "FUVEST 2025", 2025, "FUVEST");
        assertEquals(1, matches.size());
        assertTrue(matches.get(0).getSimilarityScore() >= 85);
        assertEquals("PRIVATE_MATCH", matches.get(0).getMatchStatus());
    }

    @org.junit.jupiter.api.Test
    void unrelatedExamDoesNotMatch() {
        Test other = Test.builder()
                .id(30L)
                .name("ENEM 2022 Caderno Azul")
                .year(2022)
                .isPublic(true)
                .deleted(false)
                .fingerprintTitle("ENEM 2022 CADERNO AZUL")
                .fingerprintBanca("ENEM")
                .fingerprintTextSignature("enem 2022 ciencias humanas filosofia sociologia historia do brasil republica velha")
                .build();

        when(testRepository.findAll()).thenReturn(List.of(other));
        when(questionRepository.findAllQuestionsByTestIdIncludingDeleted(30L))
                .thenReturn(List.of(Question.builder().id(1L).build()));

        PdfFingerprintDTO fp = PdfFingerprintDTO.builder()
                .fileHash("hash_xyz")
                .detectedTitle("POSCOMP 2025 COMPUTACAO")
                .detectedYear(2025)
                .detectedBanca("SBC")
                .textSignature("poscomp 2025 matematica discreta teoria da computacao automatos finitos linguagens formais")
                .build();

        List<SimilarTestMatchDTO> matches = service.findSimilarMatches(fp, "POSCOMP 2025", 2025, "SBC");
        assertTrue(matches.isEmpty());
    }
}
