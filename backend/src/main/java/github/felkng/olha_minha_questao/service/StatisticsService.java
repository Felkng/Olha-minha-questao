package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Alternative;
import github.felkng.olha_minha_questao.domain.entity.DifficultyLevel;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.QuestionAttempt;
import github.felkng.olha_minha_questao.domain.entity.QuestionStatistic;
import github.felkng.olha_minha_questao.domain.entity.Test;
import github.felkng.olha_minha_questao.domain.entity.TestAttempt;
import github.felkng.olha_minha_questao.domain.entity.TestStatistic;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.FlashcardRepository;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionStatisticRepository;
import github.felkng.olha_minha_questao.domain.repository.TestAttemptRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.domain.repository.TestStatisticRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.question.QuestionAttemptHistoryDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionAttemptRequestDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionAttemptResponseDTO;
import github.felkng.olha_minha_questao.dto.statistics.PlatformSummaryDTO;
import github.felkng.olha_minha_questao.dto.test.TestSubmissionRequestDTO;
import github.felkng.olha_minha_questao.dto.test.TestSubmissionResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StatisticsService {

    private final QuestionRepository questionRepository;
    private final QuestionAttemptRepository questionAttemptRepository;
    private final QuestionStatisticRepository questionStatisticRepository;
    private final TestRepository testRepository;
    private final TestAttemptRepository testAttemptRepository;
    private final TestStatisticRepository testStatisticRepository;
    private final UserRepository userRepository;
    private final OriginRepository originRepository;
    private final AreaRepository areaRepository;
    private final FlashcardRepository flashcardRepository;
    private final AiTutorService aiTutorService;
    private final github.felkng.olha_minha_questao.domain.repository.FlashcardSessionRepository flashcardSessionRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TestSessionRepository testSessionRepository;
    private final github.felkng.olha_minha_questao.domain.repository.AlternativeRepository alternativeRepository;

    @Transactional
    public QuestionAttemptResponseDTO registerQuestionAttempt(Long questionId, QuestionAttemptRequestDTO dto) {
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + questionId));

        User user = null;
        if (dto.getUserId() != null) {
            user = userRepository.findById(dto.getUserId()).orElse(null);
        }

        boolean isAllCorrect = question.getAlternatives() != null && !question.getAlternatives().isEmpty()
                && question.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

        Alternative selectedAlt = null;
        if (dto.getSelectedAlternativeId() != null) {
            if (question.getAlternatives() != null) {
                selectedAlt = question.getAlternatives().stream()
                        .filter(a -> a.getId().equals(dto.getSelectedAlternativeId()))
                        .findFirst()
                        .orElse(null);
            }
            if (selectedAlt == null) {
                selectedAlt = alternativeRepository.findById(dto.getSelectedAlternativeId()).orElse(null);
            }
        }
        if (selectedAlt == null && dto.getSelectedAlternativeLetter() != null && question.getAlternatives() != null) {
            selectedAlt = question.getAlternatives().stream()
                    .filter(a -> dto.getSelectedAlternativeLetter().trim().equalsIgnoreCase(a.getIdentifier()))
                    .findFirst()
                    .orElse(null);
        }

        String selectedAltLetter = selectedAlt != null ? selectedAlt.getIdentifier() : dto.getSelectedAlternativeLetter();

        boolean isCorrect = false;
        if (isAllCorrect) {
            isCorrect = true;
        } else if (selectedAlt != null) {
            if (question.getCorrectAlternative() != null && question.getCorrectAlternative().getId() != null) {
                isCorrect = question.getCorrectAlternative().getId().equals(selectedAlt.getId());
            } else {
                isCorrect = Boolean.TRUE.equals(selectedAlt.getIsCorrect());
            }
        }

        boolean isFirstAttempt = true;
        if (dto.getIsFirstAttempt() != null) {
            isFirstAttempt = dto.getIsFirstAttempt();
        } else if (user != null) {
            boolean alreadyAttemptedByUser = questionAttemptRepository.existsByQuestionIdAndUserId(questionId, user.getId());
            if (alreadyAttemptedByUser) {
                isFirstAttempt = false;
            }
        } else if (dto.getSessionId() != null && !dto.getSessionId().isBlank()) {
            boolean alreadyAttemptedInSession = questionAttemptRepository.existsByQuestionIdAndSessionId(questionId, dto.getSessionId());
            if (alreadyAttemptedInSession) {
                isFirstAttempt = false;
            }
        }

        QuestionAttempt attempt = QuestionAttempt.builder()
                .question(question)
                .user(user)
                .selectedAlternative(selectedAlt)
                .selectedAlternativeLetter(selectedAltLetter)
                .isCorrect(isCorrect)
                .isFirstAttempt(isFirstAttempt)
                .timeSpentSeconds(dto.getTimeSpentSeconds())
                .sessionId(dto.getSessionId())
                .build();
        questionAttemptRepository.save(attempt);

        QuestionStatistic statistic = question.getStatistic();
        if (statistic == null) {
            statistic = questionStatisticRepository.findById(questionId)
                    .orElseGet(() -> {
                        QuestionStatistic newStat = QuestionStatistic.builder()
                                .question(question)
                                .questionId(question.getId())
                                .totalAttempts(0L)
                                .firstAttempts(0L)
                                .firstAttemptCorrect(0L)
                                .firstAttemptAccuracy(0.0)
                                .difficultyLevel(DifficultyLevel.SEM_DADOS)
                                .build();
                        question.setStatistic(newStat);
                        return newStat;
                    });
        }
        statistic.setQuestion(question);
        statistic.setQuestionId(question.getId());

        statistic.setTotalAttempts(statistic.getTotalAttempts() + 1);

        if (isFirstAttempt) {
            statistic.setFirstAttempts(statistic.getFirstAttempts() + 1);
            if (isCorrect) {
                statistic.setFirstAttemptCorrect(statistic.getFirstAttemptCorrect() + 1);
            }
            double accuracy = (statistic.getFirstAttemptCorrect() * 100.0) / statistic.getFirstAttempts();
            accuracy = Math.round(accuracy * 100.0) / 100.0;
            statistic.setFirstAttemptAccuracy(accuracy);
            statistic.setDifficultyLevel(DifficultyLevel.fromAccuracy(accuracy));
        }

        QuestionStatistic savedStat = questionStatisticRepository.save(statistic);

        return QuestionAttemptResponseDTO.builder()
                .isCorrect(isCorrect)
                .correctAlternativeId(question.getCorrectAlternative() != null ? question.getCorrectAlternative().getId() : null)
                .accuracyPercentage(savedStat.getFirstAttemptAccuracy())
                .difficultyLevel(savedStat.getDifficultyLevel())
                .totalAttempts(savedStat.getTotalAttempts())
                .build();
    }

    @Transactional
    public TestSubmissionResponseDTO submitTestAttempt(Long testId, TestSubmissionRequestDTO dto) {
        return submitTestAttempt(testId, dto, dto != null ? dto.getUserId() : null);
    }

    @Transactional
    public TestSubmissionResponseDTO submitTestAttempt(Long testId, TestSubmissionRequestDTO dto, Long userId) {
        Test test = testRepository.findById(testId)
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + testId));

        User user = (userId != null) ? userRepository.findById(userId).orElse(null) : null;

        List<Question> testQuestions = questionRepository.findAllQuestionsByTestId(testId);

        // Mapeia respostas enviadas pelo usuário
        java.util.Map<Long, Long> answersMap = new java.util.HashMap<>();
        java.util.Map<Long, String> answersLetterMap = new java.util.HashMap<>();
        java.util.Map<Long, String> discursiveAnswersMap = new java.util.HashMap<>();
        java.util.Map<Long, Integer> timeSpentMap = new java.util.HashMap<>();
        if (dto.getAnswers() != null) {
            for (TestSubmissionRequestDTO.QuestionAnswerDTO answer : dto.getAnswers()) {
                if (answer.getQuestionId() != null) {
                    answersMap.put(answer.getQuestionId(), answer.getSelectedAlternativeId());
                    answersLetterMap.put(answer.getQuestionId(), answer.getSelectedAlternativeLetter());
                    if (answer.getDiscursiveAnswer() != null) {
                        discursiveAnswersMap.put(answer.getQuestionId(), answer.getDiscursiveAnswer());
                    }
                    timeSpentMap.put(answer.getQuestionId(), answer.getTimeSpentSeconds());
                }
            }
        }

        List<TestSubmissionResponseDTO.QuestionResultDTO> detailedResults = new ArrayList<>();
        int correctCount = 0;

        // Itera sobre todas as questões da prova
        List<Question> questionsToProcess = !testQuestions.isEmpty() ? testQuestions :
                (dto.getAnswers() != null ? dto.getAnswers().stream()
                        .map(a -> questionRepository.findById(a.getQuestionId()).orElse(null))
                        .filter(java.util.Objects::nonNull)
                        .toList() : List.of());

        for (Question question : questionsToProcess) {
            Long selectedAltId = answersMap.get(question.getId());
            String selectedAltLetter = answersLetterMap.get(question.getId());
            String discursiveAnswer = discursiveAnswersMap.get(question.getId());
            Integer qTimeSpent = timeSpentMap.getOrDefault(question.getId(), 0);
            boolean isDiscursive = question.getQuestionType() == github.felkng.olha_minha_questao.domain.entity.QuestionType.DISCURSIVE;

            if (isDiscursive) {
                github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeResponseDTO grade;
                try {
                    grade = aiTutorService.gradeDiscursiveInline(question, discursiveAnswer);
                } catch (Exception ex) {
                    grade = github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeResponseDTO.builder()
                            .score(0)
                            .grammarScore(0)
                            .contentScore(0)
                            .summary("Não foi possível corrigir automaticamente esta questão no momento.")
                            .strengths(List.of())
                            .grammarFeedback(List.of())
                            .contentFeedback(List.of())
                            .suggestedImprovements("Você pode abrir a questão individualmente para solicitar uma nova correção.")
                            .build();
                }
                boolean passed = grade.getScore() != null && grade.getScore() >= 60;
                if (passed) {
                    correctCount++;
                }
                QuestionAttempt discursiveAttempt = QuestionAttempt.builder()
                        .question(question)
                        .isCorrect(passed)
                        .isFirstAttempt(true)
                        .timeSpentSeconds(qTimeSpent)
                        .sessionId(dto.getSessionId())
                        .user(user)
                        .discursiveAnswer(discursiveAnswer)
                        .discursiveScore(grade.getScore())
                        .discursiveFeedbackJson(aiTutorService.serializeQuietly(grade))
                        .build();
                questionAttemptRepository.save(discursiveAttempt);

                DifficultyLevel diffLevel = question.getStatistic() != null ? question.getStatistic().getDifficultyLevel() : DifficultyLevel.SEM_DADOS;
                detailedResults.add(TestSubmissionResponseDTO.QuestionResultDTO.builder()
                        .questionId(question.getId())
                        .isCorrect(passed)
                        .difficultyLevel(diffLevel)
                        .discursiveAnswer(discursiveAnswer)
                        .discursiveScore(grade.getScore())
                        .discursiveFeedback(grade)
                        .build());
                continue;
            }

            boolean isQuestionAnnulled = question.getAlternatives() != null && !question.getAlternatives().isEmpty()
                    && question.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

            if (selectedAltId != null || selectedAltLetter != null) {
                QuestionAttemptRequestDTO attemptRequest = QuestionAttemptRequestDTO.builder()
                        .selectedAlternativeId(selectedAltId)
                        .selectedAlternativeLetter(selectedAltLetter)
                        .timeSpentSeconds(qTimeSpent)
                        .sessionId(dto.getSessionId())
                        .userId(userId)
                        .build();

                QuestionAttemptResponseDTO attemptResponse = registerQuestionAttempt(question.getId(), attemptRequest);

                if (Boolean.TRUE.equals(attemptResponse.getIsCorrect())) {
                    correctCount++;
                }

                Long resolvedAltId = selectedAltId;
                String resolvedAltLetter = selectedAltLetter;

                if (resolvedAltId == null && resolvedAltLetter != null && question.getAlternatives() != null) {
                    final String lookupLetter = resolvedAltLetter.trim();
                    resolvedAltId = question.getAlternatives().stream()
                            .filter(a -> lookupLetter.equalsIgnoreCase(a.getIdentifier()))
                            .map(Alternative::getId)
                            .findFirst()
                            .orElse(null);
                }

                if (resolvedAltLetter == null && resolvedAltId != null && question.getAlternatives() != null) {
                    final Long lookupId = resolvedAltId;
                    resolvedAltLetter = question.getAlternatives().stream()
                            .filter(a -> lookupId.equals(a.getId()))
                            .map(Alternative::getIdentifier)
                            .findFirst()
                            .orElse(null);
                }

                detailedResults.add(TestSubmissionResponseDTO.QuestionResultDTO.builder()
                        .questionId(question.getId())
                        .selectedAlternativeId(resolvedAltId)
                        .selectedAlternativeLetter(resolvedAltLetter)
                        .correctAlternativeId(attemptResponse.getCorrectAlternativeId())
                        .isCorrect(attemptResponse.getIsCorrect())
                        .difficultyLevel(attemptResponse.getDifficultyLevel())
                        .build());
            } else {
                Long correctAltId = null;
                if (question.getCorrectAlternative() != null && question.getCorrectAlternative().getId() != null) {
                    correctAltId = question.getCorrectAlternative().getId();
                } else if (question.getAlternatives() != null) {
                    correctAltId = question.getAlternatives().stream()
                            .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                            .map(Alternative::getId)
                            .findFirst()
                            .orElse(null);
                }
                DifficultyLevel diffLevel = question.getStatistic() != null ? question.getStatistic().getDifficultyLevel() : DifficultyLevel.SEM_DADOS;

                boolean isUnansweredCorrect = isQuestionAnnulled;
                if (isUnansweredCorrect) {
                    correctCount++;
                }

                detailedResults.add(TestSubmissionResponseDTO.QuestionResultDTO.builder()
                        .questionId(question.getId())
                        .selectedAlternativeId(null)
                        .correctAlternativeId(correctAltId)
                        .isCorrect(isUnansweredCorrect)
                        .difficultyLevel(diffLevel)
                        .build());
            }
        }

        int totalQuestions = !questionsToProcess.isEmpty() ? questionsToProcess.size() :
                (dto.getAnswers() != null ? dto.getAnswers().size() : 0);
        double scorePercentage = totalQuestions > 0 ? (correctCount * 100.0) / totalQuestions : 0.0;
        scorePercentage = Math.round(scorePercentage * 100.0) / 100.0;

        TestAttempt testAttempt = TestAttempt.builder()
                .test(test)
                .user(user)
                .totalQuestions(totalQuestions)
                .correctAnswers(correctCount)
                .scorePercentage(scorePercentage)
                .timeSpentSeconds(dto.getTimeSpentSeconds())
                .sessionId(dto.getSessionId())
                .build();
        TestAttempt savedAttempt = testAttemptRepository.save(testAttempt);

        java.util.Set<Long> updatedSessionIds = new java.util.HashSet<>();
        if (dto.getTestSessionId() != null) {
            testSessionRepository.findById(dto.getTestSessionId()).ifPresent(session -> {
                if (session.getTest() != null && session.getTest().getId().equals(testId)) {
                    session.setCompleted(true);
                    if (dto.getTimeSpentSeconds() != null) {
                        session.setTimeSpentSeconds(dto.getTimeSpentSeconds());
                    }
                    session.setTestAttempt(savedAttempt);
                    session.setUpdatedAt(java.time.Instant.now());
                    testSessionRepository.save(session);
                    updatedSessionIds.add(session.getId());
                }
            });
        }

        Long effectiveUserId = user != null ? user.getId() : userId;
        if (effectiveUserId != null) {
            List<github.felkng.olha_minha_questao.domain.entity.TestSession> incompleteSessions =
                    testSessionRepository.findByUserIdAndTestIdAndCompletedFalse(effectiveUserId, testId);
            for (github.felkng.olha_minha_questao.domain.entity.TestSession session : incompleteSessions) {
                if (!updatedSessionIds.contains(session.getId())) {
                    session.setCompleted(true);
                    if (dto.getTimeSpentSeconds() != null) {
                        session.setTimeSpentSeconds(dto.getTimeSpentSeconds());
                    }
                    session.setTestAttempt(savedAttempt);
                    session.setUpdatedAt(java.time.Instant.now());
                    testSessionRepository.save(session);
                }
            }
        }

        TestStatistic statistic = testStatisticRepository.findById(testId)
                .orElseGet(() -> {
                    TestStatistic newStat = TestStatistic.builder()
                            .test(test)
                            .testId(test.getId())
                            .totalAttempts(0L)
                            .averageScore(0.0)
                            .difficultyLevel(DifficultyLevel.SEM_DADOS)
                            .build();
                    return newStat;
                });
        statistic.setTest(test);
        statistic.setTestId(test.getId());

        long previousAttempts = statistic.getTotalAttempts();
        long newTotalAttempts = previousAttempts + 1;
        double newAverageScore = ((statistic.getAverageScore() * previousAttempts) + scorePercentage) / newTotalAttempts;
        newAverageScore = Math.round(newAverageScore * 100.0) / 100.0;

        statistic.setTotalAttempts(newTotalAttempts);
        statistic.setAverageScore(newAverageScore);
        statistic.setDifficultyLevel(DifficultyLevel.fromAccuracy(newAverageScore));
        testStatisticRepository.save(statistic);

        return TestSubmissionResponseDTO.builder()
                .testId(testId)
                .totalQuestions(totalQuestions)
                .correctAnswers(correctCount)
                .scorePercentage(scorePercentage)
                .timeSpentSeconds(dto.getTimeSpentSeconds())
                .difficultyLevel(statistic.getDifficultyLevel())
                .detailedResults(detailedResults)
                .build();
    }

    @Transactional(readOnly = true)
    public List<QuestionAttemptHistoryDTO> getUserQuestionAttempts(Long userId) {
        List<QuestionAttempt> attempts = questionAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId);
        return attempts.stream().map(this::toQuestionAttemptHistoryDTO).toList();
    }

    private QuestionAttemptHistoryDTO toQuestionAttemptHistoryDTO(QuestionAttempt qa) {
        Question q = qa.getQuestion();
        Alternative selectedAlt = qa.getSelectedAlternative();

        Alternative correctAlt = null;
        if (q != null) {
            if (q.getCorrectAlternative() != null) {
                correctAlt = q.getCorrectAlternative();
            } else if (q.getAlternatives() != null) {
                correctAlt = q.getAlternatives().stream()
                        .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                        .findFirst()
                        .orElse(null);
            }
        }

        return QuestionAttemptHistoryDTO.builder()
                .id(qa.getId())
                .questionId(q != null ? q.getId() : null)
                .questionEnunciado(q != null ? q.getEnunciado() : null)
                .questionIdentifier(q != null ? q.getIdentifier() : null)
                .questionType(q != null && q.getQuestionType() != null ? q.getQuestionType().name() : "OBJECTIVE")
                .year(q != null ? q.getYear() : null)
                .originId(q != null && q.getOrigin() != null ? q.getOrigin().getId() : null)
                .originName(q != null && q.getOrigin() != null ? q.getOrigin().getName() : null)
                .subjectId(q != null && q.getSubject() != null ? q.getSubject().getId() : null)
                .subjectName(q != null && q.getSubject() != null ? q.getSubject().getName() : null)
                .areaId(q != null && q.getArea() != null ? q.getArea().getId() : null)
                .areaName(q != null && q.getArea() != null ? q.getArea().getName() : null)
                .selectedAlternativeId(selectedAlt != null ? selectedAlt.getId() : null)
                .selectedAlternativeLetter(selectedAlt != null ? selectedAlt.getIdentifier() : qa.getSelectedAlternativeLetter())
                .selectedAlternativeText(selectedAlt != null ? selectedAlt.getText() : null)
                .correctAlternativeId(correctAlt != null ? correctAlt.getId() : null)
                .correctAlternativeLetter(correctAlt != null ? correctAlt.getIdentifier() : null)
                .correctAlternativeText(correctAlt != null ? correctAlt.getText() : null)
                .isCorrect(qa.getIsCorrect())
                .isFirstAttempt(qa.getIsFirstAttempt())
                .timeSpentSeconds(qa.getTimeSpentSeconds())
                .sessionId(qa.getSessionId())
                .discursiveAnswer(qa.getDiscursiveAnswer())
                .discursiveScore(qa.getDiscursiveScore())
                .discursiveFeedback(aiTutorService.deserializeGradeQuietly(qa.getDiscursiveFeedbackJson()))
                .createdAt(qa.getCreatedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public List<github.felkng.olha_minha_questao.dto.test.TestAttemptSummaryDTO> getUserTestAttempts(Long userId) {
        List<TestAttempt> attempts = testAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId);
        return attempts.stream().map(this::toSummaryDTO).toList();
    }

    @Transactional(readOnly = true)
    public List<github.felkng.olha_minha_questao.dto.test.TestAttemptSummaryDTO> getTestAttempts(Long testId, Long userId) {
        List<TestAttempt> attempts;
        if (userId != null) {
            attempts = testAttemptRepository.findByTestIdAndUserIdOrderByCreatedAtDesc(testId, userId);
        } else {
            attempts = testAttemptRepository.findByTestId(testId);
        }
        return attempts.stream().map(this::toSummaryDTO).toList();
    }

    @Transactional
    public github.felkng.olha_minha_questao.dto.test.TestAttemptDetailDTO getTestAttemptDetail(Long attemptId) {
        TestAttempt attempt = testAttemptRepository.findById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Tentativa de simulado não encontrada com o id: " + attemptId));

        Test test = attempt.getTest();
        List<Question> questions = questionRepository.findAllQuestionsByTestId(test.getId());

        List<QuestionAttempt> questionAttempts = attempt.getSessionId() != null && !attempt.getSessionId().isBlank()
                ? questionAttemptRepository.findBySessionId(attempt.getSessionId())
                : List.of();

        java.util.Map<Long, QuestionAttempt> qaMap = new java.util.HashMap<>();
        for (QuestionAttempt qa : questionAttempts) {
            if (qa.getQuestion() != null) {
                qaMap.put(qa.getQuestion().getId(), qa);
            }
        }

        List<TestSubmissionResponseDTO.QuestionResultDTO> detailedResults = new ArrayList<>();
        int recalculatedCorrectCount = 0;

        for (Question q : questions) {
            QuestionAttempt qa = qaMap.get(q.getId());

            Alternative selectedAlt = qa != null ? qa.getSelectedAlternative() : null;
            if (selectedAlt == null && qa != null && qa.getSelectedAlternativeLetter() != null && q.getAlternatives() != null) {
                selectedAlt = q.getAlternatives().stream()
                        .filter(a -> qa.getSelectedAlternativeLetter().trim().equalsIgnoreCase(a.getIdentifier()))
                        .findFirst()
                        .orElse(null);
                if (selectedAlt != null) {
                    qa.setSelectedAlternative(selectedAlt);
                    questionAttemptRepository.save(qa);
                }
            } else if (selectedAlt != null && qa != null && qa.getSelectedAlternativeLetter() == null) {
                qa.setSelectedAlternativeLetter(selectedAlt.getIdentifier());
                questionAttemptRepository.save(qa);
            }

            Long selectedAltId = selectedAlt != null ? selectedAlt.getId() : null;
            String selectedAltLetter = selectedAlt != null ? selectedAlt.getIdentifier() : (qa != null ? qa.getSelectedAlternativeLetter() : null);

            boolean isQuestionAnnulled = q.getAlternatives() != null && !q.getAlternatives().isEmpty()
                    && q.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

            boolean isCorrect;
            if (isQuestionAnnulled) {
                isCorrect = true;
            } else if (selectedAlt != null) {
                isCorrect = Boolean.TRUE.equals(selectedAlt.getIsCorrect())
                        || (q.getCorrectAlternative() != null && selectedAlt.getId().equals(q.getCorrectAlternative().getId()));
            } else if (qa != null) {
                isCorrect = Boolean.TRUE.equals(qa.getIsCorrect());
            } else {
                isCorrect = false;
            }

            if (isCorrect) {
                recalculatedCorrectCount++;
            }

            Long correctAltId = null;
            if (q.getCorrectAlternative() != null && q.getCorrectAlternative().getId() != null) {
                correctAltId = q.getCorrectAlternative().getId();
            } else if (q.getAlternatives() != null) {
                correctAltId = q.getAlternatives().stream()
                        .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                        .map(Alternative::getId)
                        .findFirst()
                        .orElse(null);
            }

            DifficultyLevel diffLevel = q.getStatistic() != null ? q.getStatistic().getDifficultyLevel() : DifficultyLevel.SEM_DADOS;

            github.felkng.olha_minha_questao.dto.ai.DiscursiveGradeResponseDTO discursiveFeedback =
                    qa != null ? aiTutorService.deserializeGradeQuietly(qa.getDiscursiveFeedbackJson()) : null;

            detailedResults.add(TestSubmissionResponseDTO.QuestionResultDTO.builder()
                    .questionId(q.getId())
                    .selectedAlternativeId(selectedAltId)
                    .selectedAlternativeLetter(selectedAltLetter)
                    .correctAlternativeId(correctAltId)
                    .isCorrect(isCorrect)
                    .difficultyLevel(diffLevel)
                    .discursiveAnswer(qa != null ? qa.getDiscursiveAnswer() : null)
                    .discursiveScore(qa != null ? qa.getDiscursiveScore() : null)
                    .discursiveFeedback(discursiveFeedback)
                    .build());
        }

        int totalQuestions = !questions.isEmpty() ? questions.size() : (attempt.getTotalQuestions() != null ? attempt.getTotalQuestions() : 0);
        double recalculatedScorePercentage = totalQuestions > 0 ? (recalculatedCorrectCount * 100.0) / totalQuestions : 0.0;
        recalculatedScorePercentage = Math.round(recalculatedScorePercentage * 100.0) / 100.0;

        if (attempt.getCorrectAnswers() == null || attempt.getCorrectAnswers() != recalculatedCorrectCount
                || attempt.getScorePercentage() == null || !attempt.getScorePercentage().equals(recalculatedScorePercentage)
                || attempt.getTotalQuestions() == null || !attempt.getTotalQuestions().equals(totalQuestions)) {
            attempt.setCorrectAnswers(recalculatedCorrectCount);
            attempt.setScorePercentage(recalculatedScorePercentage);
            attempt.setTotalQuestions(totalQuestions);
            testAttemptRepository.save(attempt);
        }

        return github.felkng.olha_minha_questao.dto.test.TestAttemptDetailDTO.builder()
                .id(attempt.getId())
                .testId(test.getId())
                .testName(test.getName())
                .testYear(test.getYear())
                .originName(test.getOrigin() != null ? test.getOrigin().getName() : null)
                .areaName(test.getArea() != null ? test.getArea().getName() : null)
                .userId(attempt.getUser() != null ? attempt.getUser().getId() : null)
                .totalQuestions(attempt.getTotalQuestions())
                .correctAnswers(attempt.getCorrectAnswers())
                .scorePercentage(attempt.getScorePercentage())
                .timeSpentSeconds(attempt.getTimeSpentSeconds())
                .sessionId(attempt.getSessionId())
                .createdAt(attempt.getCreatedAt())
                .detailedResults(detailedResults)
                .build();
    }

    private github.felkng.olha_minha_questao.dto.test.TestAttemptSummaryDTO toSummaryDTO(TestAttempt attempt) {
        Test test = attempt.getTest();
        return github.felkng.olha_minha_questao.dto.test.TestAttemptSummaryDTO.builder()
                .id(attempt.getId())
                .testId(test != null ? test.getId() : null)
                .testName(test != null ? test.getName() : null)
                .testYear(test != null ? test.getYear() : null)
                .originName(test != null && test.getOrigin() != null ? test.getOrigin().getName() : null)
                .areaName(test != null && test.getArea() != null ? test.getArea().getName() : null)
                .userId(attempt.getUser() != null ? attempt.getUser().getId() : null)
                .totalQuestions(attempt.getTotalQuestions())
                .correctAnswers(attempt.getCorrectAnswers())
                .scorePercentage(attempt.getScorePercentage())
                .timeSpentSeconds(attempt.getTimeSpentSeconds())
                .sessionId(attempt.getSessionId())
                .createdAt(attempt.getCreatedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public PlatformSummaryDTO getPlatformSummary() {
        long totalQuestions = questionRepository.count();
        long totalTests = testRepository.count();
        long totalFlashcards = flashcardRepository.count();
        java.time.Instant fiveDaysAgo = java.time.Instant.now().minus(5, java.time.temporal.ChronoUnit.DAYS);
        java.util.Set<Long> activeUserIds = new java.util.HashSet<>(questionAttemptRepository.findDistinctUserIdsSince(fiveDaysAgo));
        activeUserIds.addAll(flashcardSessionRepository.findDistinctUserIdsSince(fiveDaysAgo));
        long activeUsers = activeUserIds.size();
        long totalOrigins = originRepository.count();
        long totalAreas = areaRepository.count();
        long totalAttempts = questionAttemptRepository.count();

        return PlatformSummaryDTO.builder()
                .totalQuestions(totalQuestions)
                .totalTests(totalTests)
                .totalFlashcards(totalFlashcards)
                .activeUsersLast5Days(activeUsers)
                .totalOrigins(totalOrigins)
                .totalAreas(totalAreas)
                .totalAttempts(totalAttempts)
                .build();
    }
}
