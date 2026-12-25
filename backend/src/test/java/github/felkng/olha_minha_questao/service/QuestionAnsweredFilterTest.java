package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.entity.Origin;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.QuestionAttempt;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.entity.UserRole;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class QuestionAnsweredFilterTest {

    @Autowired
    private QuestionService questionService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OriginRepository originRepository;

    @Autowired
    private AreaRepository areaRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionAttemptRepository questionAttemptRepository;

    @Test
    void filtersQuestionsByAnsweredAndUnansweredForCurrentUser() {
        User user = userRepository.save(User.builder()
                .name("Aluno Filtro")
                .email("aluno.filtro." + System.nanoTime() + "@test.com")
                .passwordHash("hash")
                .role(UserRole.GENERAL)
                .build());

        Origin origin = originRepository.save(Origin.builder()
                .name("Banca Filtro " + System.nanoTime())
                .build());

        Area area = areaRepository.save(Area.builder()
                .name("Area Filtro " + System.nanoTime())
                .build());

        Question qAnswered = questionRepository.save(Question.builder()
                .enunciado("Questao ja respondida pelo usuario")
                .year(2025)
                .origin(origin)
                .area(area)
                .isPublic(true)
                .deleted(false)
                .build());

        Question qUnanswered = questionRepository.save(Question.builder()
                .enunciado("Questao ainda nao respondida pelo usuario")
                .year(2025)
                .origin(origin)
                .area(area)
                .isPublic(true)
                .deleted(false)
                .build());

        questionAttemptRepository.save(QuestionAttempt.builder()
                .question(qAnswered)
                .user(user)
                .isCorrect(true)
                .isFirstAttempt(true)
                .build());

        Page<QuestionResponseDTO> answeredPage = questionService.findAll(
                List.of(qAnswered.getId(), qUnanswered.getId()),
                null, null, null, null, null,
                null, null, null, null, "ANSWERED",
                null, user.getId(), PageRequest.of(0, 10)
        );
        assertEquals(1, answeredPage.getTotalElements());
        assertEquals(qAnswered.getId(), answeredPage.getContent().get(0).getId());

        Page<QuestionResponseDTO> unansweredPage = questionService.findAll(
                List.of(qAnswered.getId(), qUnanswered.getId()),
                null, null, null, null, null,
                null, null, null, null, "UNANSWERED",
                null, user.getId(), PageRequest.of(0, 10)
        );
        assertEquals(1, unansweredPage.getTotalElements());
        assertEquals(qUnanswered.getId(), unansweredPage.getContent().get(0).getId());

        Page<QuestionResponseDTO> allPage = questionService.findAll(
                List.of(qAnswered.getId(), qUnanswered.getId()),
                null, null, null, null, null,
                null, null, null, null, null,
                null, user.getId(), PageRequest.of(0, 10)
        );
        assertEquals(2, allPage.getTotalElements());
        List<Long> allIds = allPage.getContent().stream().map(QuestionResponseDTO::getId).toList();
        assertTrue(allIds.contains(qAnswered.getId()));
        assertTrue(allIds.contains(qUnanswered.getId()));
        assertFalse(answeredPage.getContent().stream().anyMatch(q -> q.getId().equals(qUnanswered.getId())));
    }
}
