package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.dto.area.AreaRequestDTO;
import github.felkng.olha_minha_questao.dto.area.AreaResponseDTO;
import github.felkng.olha_minha_questao.dto.origin.OriginRequestDTO;
import github.felkng.olha_minha_questao.dto.origin.OriginResponseDTO;
import github.felkng.olha_minha_questao.dto.test.TestRequestDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class TestServiceTest {

    @Autowired
    private TestService testService;

    @Autowired
    private OriginService originService;

    @Autowired
    private AreaService areaService;

    @Autowired
    private StatisticsService statisticsService;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("Deve criar uma prova com sucesso e buscar por ID")
    void testCreateAndFindById() {
        OriginResponseDTO origin = originService.create(OriginRequestDTO.builder().name("ENEM_TS_TEST").build());
        AreaResponseDTO area = areaService.create(AreaRequestDTO.builder().name("Ciências Humanas_TS_TEST").build());
        entityManager.flush();

        TestRequestDTO request = TestRequestDTO.builder()
                .name("ENEM 2024 - Caderno Branco")
                .year(2024)
                .originId(origin.getId())
                .areaId(area.getId())
                .build();

        TestResponseDTO created = testService.create(request);
        entityManager.flush();

        assertThat(created.getId()).isNotNull();
        assertThat(created.getName()).isEqualTo("ENEM 2024 - Caderno Branco");
        assertThat(created.getOriginName()).isEqualTo("ENEM_TS_TEST");
        assertThat(created.getAreaName()).isEqualTo("CIÊNCIAS HUMANAS_TS_TEST");

        TestResponseDTO found = testService.findById(created.getId());
        assertThat(found.getName()).isEqualTo("ENEM 2024 - Caderno Branco");
        assertThat(found.getQuestionCount()).isEqualTo(0);
    }

    @Test
    @DisplayName("Deve lançar exceção ao criar prova com origem inexistente")
    void testCreateWithInvalidOrigin_ThrowsException() {
        TestRequestDTO request = TestRequestDTO.builder()
                .name("Prova Inexistente")
                .year(2024)
                .originId(99999L)
                .build();

        assertThatThrownBy(() -> testService.create(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Origem não encontrada");
    }

    @Test
    @DisplayName("Deve buscar provas por filtros de ano, origem e área")
    void testFindByFilters() {
        OriginResponseDTO origin = originService.create(OriginRequestDTO.builder().name("FUVEST_TS_TEST").build());
        AreaResponseDTO area = areaService.create(AreaRequestDTO.builder().name("Exatas_TS_TEST").build());

        testService.create(TestRequestDTO.builder().name("FUVEST 2023").year(2023).originId(origin.getId()).areaId(area.getId()).build());
        testService.create(TestRequestDTO.builder().name("FUVEST 2024").year(2024).originId(origin.getId()).areaId(area.getId()).build());
        entityManager.flush();

        List<TestResponseDTO> byYear = testService.findAll(origin.getId(), null, 2024);
        assertThat(byYear).isNotEmpty();
        assertThat(byYear).allMatch(t -> t.getYear().equals(2024));

        List<TestResponseDTO> byOrigin = testService.findAll(origin.getId(), null, null);
        assertThat(byOrigin).hasSize(2);
    }

    @Test
    @DisplayName("Deve atualizar uma prova com sucesso")
    void testUpdate() {
        OriginResponseDTO origin = originService.create(OriginRequestDTO.builder().name("UNICAMP_TS_TEST").build());
        TestResponseDTO created = testService.create(TestRequestDTO.builder()
                .name("UNICAMP 2023")
                .year(2023)
                .originId(origin.getId())
                .build());
        entityManager.flush();

        TestRequestDTO updateRequest = TestRequestDTO.builder()
                .name("UNICAMP 2023 - 2ª Fase")
                .year(2023)
                .originId(origin.getId())
                .build();

        TestResponseDTO updated = testService.update(created.getId(), updateRequest);
        entityManager.flush();

        assertThat(updated.getName()).isEqualTo("UNICAMP 2023 - 2ª Fase");
    }

    @Test
    @DisplayName("Deve deletar uma prova com sucesso")
    void testDelete() {
        OriginResponseDTO origin = originService.create(OriginRequestDTO.builder().name("ITA_TS_TEST").build());
        TestResponseDTO created = testService.create(TestRequestDTO.builder()
                .name("ITA 2024")
                .year(2024)
                .originId(origin.getId())
                .build());
        entityManager.flush();

        testService.delete(created.getId());
        entityManager.flush();

        assertThatThrownBy(() -> testService.findById(created.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve criar prova com questões em transação atômica (wizard)")
    void testCreateWithQuestions_Success() {
        OriginResponseDTO origin = originService.create(OriginRequestDTO.builder().name("WIZARD_TEST").build());
        AreaResponseDTO area = areaService.create(AreaRequestDTO.builder().name("Exatas_WIZARD").build());
        entityManager.flush();

        var q1Alts = List.of(
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt 1A").isCorrect(false).build(),
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt 1B").isCorrect(true).build()
        );

        var q2Alts = List.of(
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt 2A").isCorrect(true).build(),
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt 2B").isCorrect(false).build()
        );

        var q1 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("1")
                .enunciado("Enunciado 1")
                .year(2024)
                .alternatives(q1Alts)
                .build();

        var q2 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("2")
                .enunciado("Enunciado 2")
                .year(2024)
                .alternatives(q2Alts)
                .build();

        var request = github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                .name("Prova Wizard Completa")
                .year(2024)
                .originId(origin.getId())
                .areaId(area.getId())
                .questions(List.of(q1, q2))
                .build();

        TestResponseDTO created = testService.createWithQuestions(request, null);
        entityManager.flush();

        assertThat(created.getId()).isNotNull();
        assertThat(created.getName()).isEqualTo("Prova Wizard Completa");
        assertThat(created.getQuestionCount()).isEqualTo(2);

        var evaluation = testService.getTestEvaluation(created.getId());
        assertThat(evaluation.getQuestions()).hasSize(2);
        assertThat(evaluation.getQuestions().get(0).getIdentifier()).isEqualTo("1");
        assertThat(evaluation.getQuestions().get(1).getIdentifier()).isEqualTo("2");
    }

    @Test
    @DisplayName("Deve lançar exceção ao criar prova com identificadores de questão duplicados")
    void testCreateWithQuestions_DuplicateIdentifiers_ThrowsException() {
        var q1Alts = List.of(
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt 1A").build(),
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt 1B").build()
        );

        var q1 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("01")
                .enunciado("Enunciado 1")
                .year(2024)
                .alternatives(q1Alts)
                .build();

        var q2 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("01")
                .enunciado("Enunciado 2")
                .year(2024)
                .alternatives(q1Alts)
                .build();

        var request = github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                .name("Prova com Duplicatas")
                .year(2024)
                .questions(List.of(q1, q2))
                .build();

        assertThatThrownBy(() -> testService.createWithQuestions(request, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Identificador duplicado");
    }

    @Test
    @DisplayName("Deve deletar prova e manter questões desvinculadas quando deleteQuestions=false")
    void testDelete_WithoutDeletingQuestions() {
        var qAlts = List.of(
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt A").isCorrect(true).build(),
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt B").build()
        );

        var q1 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("101")
                .enunciado("Enunciado da Questão 101")
                .year(2024)
                .alternatives(qAlts)
                .build();

        var request = github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                .name("Prova Para Excluir Sem Questoes")
                .year(2024)
                .questions(List.of(q1))
                .build();

        TestResponseDTO created = testService.createWithQuestions(request, null);
        entityManager.flush();

        Long testId = created.getId();
        testService.delete(testId, null, false);
        entityManager.flush();

        assertThatThrownBy(() -> testService.findById(testId))
                .isInstanceOf(ResourceNotFoundException.class);

        var standalone = entityManager.createQuery("SELECT q FROM Question q WHERE q.identifier = '101'", github.felkng.olha_minha_questao.domain.entity.Question.class).getResultList();
        assertThat(standalone).isNotEmpty();
        assertThat(standalone.get(0).getTest()).isNull();
    }

    @Test
    @DisplayName("Deve deletar prova e suas questões em cascata quando deleteQuestions=true")
    void testDelete_WithDeletingQuestions() {
        var qAlts = List.of(
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt A").isCorrect(true).build(),
                github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt B").build()
        );

        var q1 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("202")
                .enunciado("Enunciado da Questão 202")
                .year(2024)
                .alternatives(qAlts)
                .build();

        var request = github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                .name("Prova Para Excluir Com Questoes")
                .year(2024)
                .questions(List.of(q1))
                .build();

        TestResponseDTO created = testService.createWithQuestions(request, null);
        entityManager.flush();

        Long testId = created.getId();
        testService.delete(testId, null, true);
        entityManager.flush();

        assertThatThrownBy(() -> testService.findById(testId))
                .isInstanceOf(ResourceNotFoundException.class);

        var standalone = entityManager.createQuery("SELECT q FROM Question q WHERE q.identifier = '202'", github.felkng.olha_minha_questao.domain.entity.Question.class).getResultList();
        assertThat(standalone).isEmpty();
    }

    @Test
    @DisplayName("Deve atualizar o gabarito em lote preservando alternativas e recalculando tentativas")
    void testUpdateAnswerKeyBulk_RecalculatesAttempts() {
        var q1 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("1")
                .enunciado("Questão 1 bulk")
                .year(2025)
                .alternatives(List.of(
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt A").isCorrect(true).build(),
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt B").isCorrect(false).build()
                ))
                .build();

        var q2 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("2")
                .enunciado("Questão 2 bulk")
                .year(2025)
                .alternatives(List.of(
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt A").isCorrect(true).build(),
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt B").isCorrect(false).build()
                ))
                .build();

        TestResponseDTO created = testService.createWithQuestions(
                github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                        .name("Prova Gabarito em Lote")
                        .year(2025)
                        .questions(List.of(q1, q2))
                        .build(),
                null
        );
        entityManager.flush();

        var eval = testService.getTestEvaluation(created.getId());
        var savedQ1 = eval.getQuestions().get(0);
        var savedQ2 = eval.getQuestions().get(1);
        Long q1AltBId = savedQ1.getAlternatives().stream().filter(a -> "B".equals(a.getIdentifier())).findFirst().get().getId();
        Long q2AltBId = savedQ2.getAlternatives().stream().filter(a -> "B".equals(a.getIdentifier())).findFirst().get().getId();

        // Usuário marca B em ambas (inicialmente erra as duas porque o gabarito era A)
        var submitResp = statisticsService.submitTestAttempt(
                created.getId(),
                github.felkng.olha_minha_questao.dto.test.TestSubmissionRequestDTO.builder()
                        .sessionId("session-bulk-ak-test")
                        .timeSpentSeconds(60)
                        .answers(List.of(
                                github.felkng.olha_minha_questao.dto.test.TestSubmissionRequestDTO.QuestionAnswerDTO.builder()
                                        .questionId(savedQ1.getId())
                                        .selectedAlternativeId(q1AltBId)
                                        .selectedAlternativeLetter("B")
                                        .timeSpentSeconds(30)
                                        .build(),
                                github.felkng.olha_minha_questao.dto.test.TestSubmissionRequestDTO.QuestionAnswerDTO.builder()
                                        .questionId(savedQ2.getId())
                                        .selectedAlternativeId(q2AltBId)
                                        .selectedAlternativeLetter("B")
                                        .timeSpentSeconds(30)
                                        .build()
                        ))
                        .build()
        );
        entityManager.flush();
        assertThat(submitResp.getCorrectAnswers()).isEqualTo(0);

        // Atualiza gabarito em lote: Q1 -> B, Q2 -> Anulada
        var bulkResp = testService.updateAnswerKeyBulk(
                created.getId(),
                github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateRequestDTO.builder()
                        .items(List.of(
                                github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateRequestDTO.QuestionAnswerKeyItemDTO.builder()
                                        .questionId(savedQ1.getId())
                                        .correctAlternativeIdentifier("B")
                                        .annulled(false)
                                        .build(),
                                github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateRequestDTO.QuestionAnswerKeyItemDTO.builder()
                                        .questionId(savedQ2.getId())
                                        .annulled(true)
                                        .build()
                        ))
                        .build(),
                null
        );
        entityManager.flush();

        assertThat(bulkResp.getUpdatedCount()).isEqualTo(2);
        assertThat(bulkResp.getSkippedCount()).isEqualTo(0);

        // Verifica que os IDs das alternativas foram preservados e a tentativa foi recalculada para 2/2 (100%)
        var updatedEval = testService.getTestEvaluation(created.getId());
        assertThat(updatedEval.getQuestions().get(0).getCorrectAlternativeIdentifier()).isEqualTo("B");
        assertThat(updatedEval.getQuestions().get(1).getAlternatives()).allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

        var attempts = statisticsService.getTestAttempts(created.getId(), null);
        assertThat(attempts).hasSize(1);
        assertThat(attempts.get(0).getCorrectAnswers()).isEqualTo(2);
        assertThat(attempts.get(0).getScorePercentage()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("Deve criar automaticamente área em UPPERCASE e reutilizar área existente ao cadastrar questões")
    void testCreateWithQuestionsAutoCreatesUppercaseAreaAndReusesExisting() {
        AreaResponseDTO existing = areaService.create(
                AreaRequestDTO.builder().name("Engenharia de Software AutoTest").build()
        );
        entityManager.flush();
        assertThat(existing.getName()).isEqualTo("ENGENHARIA DE SOFTWARE AUTOTEST");

        var q1 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("1")
                .enunciado("Questão sobre arquitetura.")
                .year(2025)
                .areaName("engenharia de software autotest")
                .alternatives(List.of(
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt A").isCorrect(true).build(),
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt B").isCorrect(false).build()
                ))
                .build();

        var q2 = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("2")
                .enunciado("Questão sobre cálculo: $$\\int_0^1 x^2 dx = \\frac{1}{3}$$")
                .year(2025)
                .areaName("Cálculo Diferencial AutoTest")
                .alternatives(List.of(
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt A").isCorrect(false).build(),
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("B").text("Alt B").isCorrect(true).build()
                ))
                .build();

        var req = github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                .name("Prova Auto Área 2025")
                .year(2025)
                .questions(List.of(q1, q2))
                .build();

        TestResponseDTO created = testService.createWithQuestions(req, null);
        entityManager.flush();

        var eval = testService.getTestEvaluation(created.getId());
        assertThat(eval.getQuestions()).hasSize(2);
        assertThat(eval.getQuestions().get(0).getArea().getId()).isEqualTo(existing.getId());
        assertThat(eval.getQuestions().get(0).getArea().getName()).isEqualTo("ENGENHARIA DE SOFTWARE AUTOTEST");
        assertThat(eval.getQuestions().get(1).getArea().getId()).isNotNull();
        assertThat(eval.getQuestions().get(1).getArea().getName()).isEqualTo("CÁLCULO DIFERENCIAL AUTOTEST");
    }

    @Test
    @DisplayName("Deve rejeitar questão objetiva com identificadores de alternativas repetidos")
    void testCreateWithQuestionsRejectsDuplicateAlternativeIdentifiers() {
        var qDup = github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO.builder()
                .identifier("1")
                .enunciado("Questão com alternativas repetidas.")
                .year(2025)
                .alternatives(List.of(
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("A").text("Alt 1").isCorrect(true).build(),
                        github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO.builder().identifier("a").text("Alt 2").isCorrect(false).build()
                ))
                .build();

        var req = github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO.builder()
                .name("Prova Inválida 2025")
                .year(2025)
                .questions(List.of(qDup))
                .build();

        assertThatThrownBy(() -> testService.createWithQuestions(req, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Identificador de alternativa duplicado");
    }
}
