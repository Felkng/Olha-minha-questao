package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.entity.Origin;
import github.felkng.olha_minha_questao.domain.entity.Test;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.dto.test.TestRequestDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.domain.entity.DifficultyLevel;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.QuestionStatistic;
import github.felkng.olha_minha_questao.domain.entity.TestStatistic;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import github.felkng.olha_minha_questao.dto.test.TestCardDTO;
import github.felkng.olha_minha_questao.dto.test.TestEvaluationDTO;
import github.felkng.olha_minha_questao.dto.test.TestRequestDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.mapper.QuestionMapper;
import github.felkng.olha_minha_questao.mapper.TestMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TestService {

    private final TestRepository testRepository;
    private final OriginRepository originRepository;
    private final AreaRepository areaRepository;
    private final github.felkng.olha_minha_questao.domain.repository.SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TestQuestionRepository testQuestionRepository;
    private final github.felkng.olha_minha_questao.domain.repository.UserRepository userRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TextualReferenceRepository textualReferenceRepository;
    private final github.felkng.olha_minha_questao.storage.ImageStorageService imageStorageService;
    private final github.felkng.olha_minha_questao.domain.repository.ImageRepository imageRepository;
    private final TestMapper testMapper;
    private final QuestionMapper questionMapper;
    private final github.felkng.olha_minha_questao.mapper.AlternativeMapper alternativeMapper;
    private final github.felkng.olha_minha_questao.mapper.TextualReferenceMapper textualReferenceMapper;
    private final github.felkng.olha_minha_questao.mapper.UserMapper userMapper;
    private final QuestionService questionService;

    @Transactional(readOnly = true)
    public List<TestCardDTO> findTestCards() {
        return findTestCards(null);
    }

    @Transactional(readOnly = true)
    public List<TestCardDTO> findTestCards(Long currentUserId) {
        github.felkng.olha_minha_questao.domain.entity.User currentUser = currentUserId != null
                ? userRepository.findById(currentUserId).orElse(null)
                : null;
        boolean isAdmin = currentUser != null && currentUser.getRole() == github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN;
        List<Test> tests = testRepository.findAllByOrderByYearDescIdDesc();
        return tests.stream()
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .filter(t -> isAdmin || Boolean.TRUE.equals(t.getIsPublic()) || (currentUser != null && t.getCreatedByUser() != null && t.getCreatedByUser().getId().equals(currentUser.getId())))
                .map(test -> {
                    TestStatistic stat = test.getStatistic();
                    int qCount = questionRepository.findAllQuestionsByTestId(test.getId()).size();
                    return TestCardDTO.builder()
                            .id(test.getId())
                            .name(test.getName())
                            .year(test.getYear())
                            .originId(test.getOrigin() != null ? test.getOrigin().getId() : null)
                            .originName(test.getOrigin() != null ? test.getOrigin().getName() : null)
                            .areaId(test.getArea() != null ? test.getArea().getId() : null)
                            .areaName(test.getArea() != null ? test.getArea().getName() : null)
                            .questionCount(qCount)
                            .difficultyLevel(stat != null ? stat.getDifficultyLevel() : DifficultyLevel.SEM_DADOS)
                            .averageScore(stat != null ? stat.getAverageScore() : 0.0)
                            .totalAttempts(stat != null ? stat.getTotalAttempts() : 0L)
                            .createdByUser(userMapper.toSummaryDTO(test.getCreatedByUser()))
                            .isPublic(test.getIsPublic())
                            .build();
                }).toList();
    }

    @Transactional(readOnly = true)
    public TestEvaluationDTO getTestEvaluation(Long id) {
        Test test = testRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + id));

        List<Question> questions = questionRepository.findAllQuestionsByTestId(id);
        var comparator = new github.felkng.olha_minha_questao.util.QuestionIdentifierComparator();
        List<QuestionResponseDTO> questionDTOs = questions.stream()
                .sorted((q1, q2) -> comparator.compare(q1.getIdentifier(), q2.getIdentifier()))
                .map(questionMapper::toDTO)
                .toList();

        return TestEvaluationDTO.builder()
                .id(test.getId())
                .name(test.getName())
                .year(test.getYear())
                .originId(test.getOrigin() != null ? test.getOrigin().getId() : null)
                .originName(test.getOrigin() != null ? test.getOrigin().getName() : null)
                .areaId(test.getArea() != null ? test.getArea().getId() : null)
                .areaName(test.getArea() != null ? test.getArea().getName() : null)
                .questionCount(questionDTOs.size())
                .questions(questionDTOs)
                .build();
    }

    @Transactional(readOnly = true)
    public List<TestResponseDTO> findAll(Long originId, Long areaId, Integer year) {
        return findAll(originId, areaId, year, null, null);
    }

    @Transactional(readOnly = true)
    public List<TestResponseDTO> findAll(Long originId, Long areaId, Integer year, Long createdByUserId) {
        return findAll(originId, areaId, year, createdByUserId, null);
    }

    @Transactional(readOnly = true)
    public List<TestResponseDTO> findAll(Long originId, Long areaId, Integer year, Long createdByUserId, Long currentUserId) {
        github.felkng.olha_minha_questao.domain.entity.User currentUser = currentUserId != null
                ? userRepository.findById(currentUserId).orElse(null)
                : null;
        boolean isAdmin = currentUser != null && currentUser.getRole() == github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN;

        List<Test> tests;
        if (createdByUserId != null) {
            tests = testRepository.findByCreatedByUserIdOrderByYearDescIdDesc(createdByUserId);
        } else if (originId != null && year != null) {
            tests = testRepository.findByOriginIdAndYear(originId, year);
        } else if (originId != null) {
            tests = testRepository.findByOriginId(originId);
        } else if (areaId != null) {
            tests = testRepository.findByAreaId(areaId);
        } else if (year != null) {
            tests = testRepository.findByYear(year);
        } else {
            tests = testRepository.findAllByOrderByYearDescIdDesc();
        }

        return tests.stream()
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .filter(t -> {
                    if (isAdmin) {
                        return true;
                    }
                    if (createdByUserId != null && createdByUserId.equals(currentUserId)) {
                        return true;
                    }
                    return Boolean.TRUE.equals(t.getIsPublic()) || (currentUserId != null && t.getCreatedByUser() != null && t.getCreatedByUser().getId().equals(currentUserId));
                })
                .map(this::toDTOWithQuestionCount)
                .toList();
    }

    private TestResponseDTO toDTOWithQuestionCount(Test test) {
        TestResponseDTO dto = testMapper.toDTO(test);
        if (test != null && test.getId() != null) {
            dto.setQuestionCount(questionRepository.findAllQuestionsByTestId(test.getId()).size());
        } else {
            dto.setQuestionCount(0);
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public TestResponseDTO findById(Long id) {
        Test test = testRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + id));
        return toDTOWithQuestionCount(test);
    }

    @Transactional
    public TestResponseDTO create(TestRequestDTO dto) {
        return create(dto, null);
    }

    @Transactional
    public TestResponseDTO create(TestRequestDTO dto, Long userId) {
        Origin origin = null;
        if (dto.getOriginId() != null) {
            origin = originRepository.findById(dto.getOriginId())
                    .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + dto.getOriginId()));
        }

        Area area = null;
        if (dto.getAreaId() != null) {
            area = areaRepository.findById(dto.getAreaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Área não encontrada com o id: " + dto.getAreaId()));
        }

        github.felkng.olha_minha_questao.domain.entity.User user = null;
        if (userId != null) {
            user = userRepository.findById(userId).orElse(null);
        }

        Test test = testMapper.toEntity(dto);
        test.setOrigin(origin);
        test.setArea(area);
        test.setCreatedByUser(user);
        if (dto.getIsPublic() != null) {
            test.setIsPublic(dto.getIsPublic());
        }

        Test saved = testRepository.save(test);

        if (saved.getStatistic() == null) {
            TestStatistic stat = TestStatistic.builder()
                    .test(saved)
                    .testId(saved.getId())
                    .totalAttempts(0L)
                    .averageScore(0.0)
                    .difficultyLevel(DifficultyLevel.SEM_DADOS)
                    .build();
            saved.setStatistic(stat);
            saved = testRepository.save(saved);
        }

        return toDTOWithQuestionCount(saved);
    }

    @Transactional
    public TestResponseDTO createWithQuestions(github.felkng.olha_minha_questao.dto.test.TestWithQuestionsRequestDTO dto, Long userId) {
        if (dto.getQuestions() != null && !dto.getQuestions().isEmpty()) {
            var comparator = new github.felkng.olha_minha_questao.util.QuestionIdentifierComparator();
            var sortedQuestions = new java.util.ArrayList<>(dto.getQuestions());
            sortedQuestions.sort((q1, q2) -> comparator.compare(q1.getIdentifier(), q2.getIdentifier()));
            dto.setQuestions(sortedQuestions);

            java.util.Set<String> seen = new java.util.HashSet<>();
            for (var q : dto.getQuestions()) {
                String iden = q.getIdentifier() != null ? q.getIdentifier().trim().toLowerCase() : "";
                if (!iden.isEmpty()) {
                    if (!seen.add(iden)) {
                        throw new IllegalArgumentException("Identificador duplicado encontrado nas questões da prova: " + q.getIdentifier());
                    }
                }
            }
        }

        Origin origin = null;
        if (dto.getOriginId() != null) {
            origin = originRepository.findById(dto.getOriginId())
                    .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + dto.getOriginId()));
        }

        Area area = null;
        if (dto.getAreaId() != null) {
            area = areaRepository.findById(dto.getAreaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Área não encontrada com o id: " + dto.getAreaId()));
        }

        github.felkng.olha_minha_questao.domain.entity.User user = null;
        if (userId != null) {
            user = userRepository.findById(userId).orElse(null);
        }

        Test test = Test.builder()
                .name(dto.getName())
                .year(dto.getYear())
                .origin(origin)
                .area(area)
                .createdByUser(user)
                .isPublic(dto.getIsPublic() != null ? dto.getIsPublic() : true)
                .build();

        Test savedTest = testRepository.save(test);

        List<github.felkng.olha_minha_questao.domain.entity.TextualReference> savedReferences = new java.util.ArrayList<>();
        if (dto.getTextualReferences() != null && !dto.getTextualReferences().isEmpty()) {
            for (var refDto : dto.getTextualReferences()) {
                github.felkng.olha_minha_questao.domain.entity.TextualReference ref = textualReferenceMapper.toEntity(refDto);
                ref.setTest(savedTest);
                savedReferences.add(textualReferenceRepository.save(ref));
            }
            savedTest.getTextualReferences().addAll(savedReferences);
        }

        if (dto.getQuestions() != null) {
            java.util.Map<String, Area> areaCache = new java.util.HashMap<>();
            for (var qDto : dto.getQuestions()) {
                var qType = qDto.getQuestionType() != null
                        ? qDto.getQuestionType()
                        : github.felkng.olha_minha_questao.domain.entity.QuestionType.OBJECTIVE;
                boolean isDiscursive = qType == github.felkng.olha_minha_questao.domain.entity.QuestionType.DISCURSIVE;

                if (!isDiscursive && (qDto.getAlternatives() == null || qDto.getAlternatives().size() < 2)) {
                    throw new IllegalArgumentException("Cada questão objetiva deve conter no mínimo 2 alternativas.");
                }
                if (!isDiscursive && qDto.getAlternatives() != null) {
                    java.util.Set<String> altIds = new java.util.HashSet<>();
                    for (var altDto : qDto.getAlternatives()) {
                        String aid = altDto.getIdentifier() != null ? altDto.getIdentifier().trim().toUpperCase(java.util.Locale.ROOT) : "";
                        if (aid.isEmpty()) {
                            throw new IllegalArgumentException("Todas as alternativas da questão " + qDto.getIdentifier() + " devem possuir um identificador.");
                        }
                        if (!altIds.add(aid)) {
                            throw new IllegalArgumentException("Identificador de alternativa duplicado (" + aid + ") na questão " + qDto.getIdentifier() + ".");
                        }
                    }
                }

                Area qArea = resolveOrCreateArea(qDto.getAreaId(), qDto.getAreaName(), area, areaCache);

                github.felkng.olha_minha_questao.domain.entity.Subject qSubject = null;
                if (qDto.getSubjectId() != null) {
                    qSubject = subjectRepository.findById(qDto.getSubjectId()).orElse(null);
                }

                List<github.felkng.olha_minha_questao.domain.entity.TextualReference> qRefs = new java.util.ArrayList<>();
                if (qDto.getTextualReferenceIndices() != null && !qDto.getTextualReferenceIndices().isEmpty()) {
                    for (Integer idx : qDto.getTextualReferenceIndices()) {
                        if (idx != null && idx >= 0 && idx < savedReferences.size()) {
                            var refItem = savedReferences.get(idx);
                            if (!qRefs.contains(refItem)) {
                                qRefs.add(refItem);
                            }
                        }
                    }
                }
                if (qDto.getTextualReferenceIndex() != null && qDto.getTextualReferenceIndex() >= 0 && qDto.getTextualReferenceIndex() < savedReferences.size()) {
                    var primary = savedReferences.get(qDto.getTextualReferenceIndex());
                    if (!qRefs.contains(primary)) {
                        qRefs.add(0, primary);
                    }
                }
                if (qDto.getTextualReferenceIds() != null && !qDto.getTextualReferenceIds().isEmpty()) {
                    for (Long refId : qDto.getTextualReferenceIds()) {
                        if (refId != null) {
                            textualReferenceRepository.findById(refId).ifPresent(refItem -> {
                                if (!qRefs.contains(refItem)) {
                                    qRefs.add(refItem);
                                }
                            });
                        }
                    }
                }
                if (qRefs.isEmpty() && qDto.getTextualReferenceId() != null) {
                    textualReferenceRepository.findById(qDto.getTextualReferenceId()).ifPresent(qRefs::add);
                }
                github.felkng.olha_minha_questao.domain.entity.TextualReference qRef = qRefs.isEmpty() ? null : qRefs.get(0);

                Question question = Question.builder()
                        .enunciado(qDto.getEnunciado())
                        .identifier(qDto.getIdentifier())
                        .questionType(qType)
                        .year(qDto.getYear() != null ? qDto.getYear() : savedTest.getYear())
                        .origin(origin)
                        .area(qArea)
                        .subject(qSubject)
                        .test(savedTest)
                        .textualReference(qRef)
                        .textualReferences(qRefs)
                        .createdByUser(user)
                        .isPublic(qDto.getIsPublic() != null ? qDto.getIsPublic() : (dto.getIsPublic() != null ? dto.getIsPublic() : true))
                        .alternatives(new java.util.ArrayList<>())
                        .build();

                final Question fQuestion = question;
                if (!isDiscursive && qDto.getAlternatives() != null && !qDto.getAlternatives().isEmpty()) {
                    List<github.felkng.olha_minha_questao.domain.entity.Alternative> alternatives = qDto.getAlternatives().stream()
                            .map(altDto -> {
                                github.felkng.olha_minha_questao.domain.entity.Alternative alt = alternativeMapper.toEntity(altDto);
                                alt.setQuestion(fQuestion);
                                return alt;
                            })
                            .toList();
                    question.getAlternatives().addAll(alternatives);
                }

                Question savedQuestion = questionRepository.save(question);

                boolean isAllCorrect = !isDiscursive && savedQuestion.getAlternatives() != null && savedQuestion.getAlternatives().size() >= 2
                        && savedQuestion.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

                github.felkng.olha_minha_questao.domain.entity.Alternative correct = null;
                if (!isDiscursive && !isAllCorrect) {
                    if (qDto.getCorrectAlternativeId() != null) {
                        correct = savedQuestion.getAlternatives().stream()
                                .filter(a -> qDto.getCorrectAlternativeId().equals(a.getId()))
                                .findFirst()
                                .orElse(null);
                    }
                    if (correct == null) {
                        correct = savedQuestion.getAlternatives().stream()
                                .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                                .findFirst()
                                .orElse(null);
                    }
                }

                savedQuestion.setCorrectAlternative(correct);

                if (savedQuestion.getStatistic() == null) {
                    QuestionStatistic stat = QuestionStatistic.builder()
                            .question(savedQuestion)
                            .questionId(savedQuestion.getId())
                            .totalAttempts(0L)
                            .firstAttempts(0L)
                            .firstAttemptCorrect(0L)
                            .firstAttemptAccuracy(0.0)
                            .difficultyLevel(DifficultyLevel.SEM_DADOS)
                            .build();
                    savedQuestion.setStatistic(stat);
                }

                processQuestionImages(savedQuestion, qDto.getImages());

                questionRepository.save(savedQuestion);
            }
        }

        if (savedTest.getStatistic() == null) {
            TestStatistic stat = TestStatistic.builder()
                    .test(savedTest)
                    .testId(savedTest.getId())
                    .totalAttempts(0L)
                    .averageScore(0.0)
                    .difficultyLevel(DifficultyLevel.SEM_DADOS)
                    .build();
            savedTest.setStatistic(stat);
            savedTest = testRepository.save(savedTest);
        }

        return toDTOWithQuestionCount(savedTest);
    }

    @Transactional
    public TestResponseDTO update(Long id, TestRequestDTO dto) {
        return update(id, dto, null);
    }

    @Transactional
    public TestResponseDTO update(Long id, TestRequestDTO dto, Long userId) {
        Test test = testRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + id));

        if (userId != null) {
            github.felkng.olha_minha_questao.domain.entity.User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                if (test.getCreatedByUser() == null || !test.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para editar esta prova.");
                }
            }
        }

        Origin origin = null;
        if (dto.getOriginId() != null) {
            origin = originRepository.findById(dto.getOriginId())
                    .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + dto.getOriginId()));
        }

        Area area = null;
        if (dto.getAreaId() != null) {
            area = areaRepository.findById(dto.getAreaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Área não encontrada com o id: " + dto.getAreaId()));
        }

        testMapper.updateEntityFromDTO(dto, test);
        test.setOrigin(origin);
        test.setArea(area);
        if (dto.getIsPublic() != null) {
            test.setIsPublic(dto.getIsPublic());
        }

        Test updated = testRepository.save(test);
        return toDTOWithQuestionCount(updated);
    }

    @Transactional
    public github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateResponseDTO updateAnswerKeyBulk(
            Long testId,
            github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateRequestDTO dto,
            Long userId) {
        Test test = testRepository.findById(testId)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + testId));

        if (userId != null) {
            github.felkng.olha_minha_questao.domain.entity.User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                if (test.getCreatedByUser() == null || !test.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para editar o gabarito desta prova.");
                }
            }
        }

        List<Question> testQuestions = questionRepository.findAllQuestionsByTestId(testId);
        java.util.Map<Long, Question> questionsById = new java.util.HashMap<>();
        for (Question q : testQuestions) {
            questionsById.put(q.getId(), q);
        }

        int updatedCount = 0;
        int skippedCount = 0;
        List<Question> changedQuestions = new java.util.ArrayList<>();

        if (dto != null && dto.getItems() != null) {
            for (var item : dto.getItems()) {
                if (item == null || item.getQuestionId() == null) {
                    skippedCount++;
                    continue;
                }
                Question question = questionsById.get(item.getQuestionId());
                if (question == null
                        || question.getQuestionType() == github.felkng.olha_minha_questao.domain.entity.QuestionType.DISCURSIVE
                        || question.getAlternatives() == null
                        || question.getAlternatives().isEmpty()) {
                    skippedCount++;
                    continue;
                }

                List<github.felkng.olha_minha_questao.domain.entity.Alternative> alts = question.getAlternatives();
                boolean currentlyAnnulled = alts.size() >= 2 && alts.stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

                if (Boolean.TRUE.equals(item.getAnnulled())) {
                    if (currentlyAnnulled && question.getCorrectAlternative() == null) {
                        continue;
                    }
                    for (var alt : alts) {
                        alt.setIsCorrect(true);
                    }
                    question.setCorrectAlternative(null);
                    question.setAiHint(null);
                    changedQuestions.add(questionRepository.save(question));
                    updatedCount++;
                    continue;
                }

                String targetLetter = item.getCorrectAlternativeIdentifier() != null
                        ? item.getCorrectAlternativeIdentifier().trim().toUpperCase()
                        : "";
                if (targetLetter.isEmpty()) {
                    skippedCount++;
                    continue;
                }

                var matched = alts.stream()
                        .filter(a -> a.getIdentifier() != null && targetLetter.equalsIgnoreCase(a.getIdentifier().trim()))
                        .findFirst()
                        .orElse(null);
                if (matched == null) {
                    skippedCount++;
                    continue;
                }

                boolean alreadyMatches = !currentlyAnnulled
                        && question.getCorrectAlternative() != null
                        && question.getCorrectAlternative().getId() != null
                        && question.getCorrectAlternative().getId().equals(matched.getId())
                        && Boolean.TRUE.equals(matched.getIsCorrect())
                        && alts.stream().filter(a -> !a.equals(matched)).noneMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

                if (alreadyMatches) {
                    continue;
                }

                for (var alt : alts) {
                    alt.setIsCorrect(alt.equals(matched));
                }
                question.setCorrectAlternative(matched);
                question.setAiHint(null);
                changedQuestions.add(questionRepository.save(question));
                updatedCount++;
            }
        }

        for (Question changed : changedQuestions) {
            questionService.recalculateAttemptsAndStatisticsForQuestion(changed);
        }

        return github.felkng.olha_minha_questao.dto.test.BulkAnswerKeyUpdateResponseDTO.builder()
                .testId(testId)
                .updatedCount(updatedCount)
                .skippedCount(skippedCount)
                .build();
    }

    @Transactional
    public TestResponseDTO toggleVisibility(Long id, Long userId) {
        Test test = testRepository.findById(id)
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + id));

        if (userId != null) {
            github.felkng.olha_minha_questao.domain.entity.User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                if (test.getCreatedByUser() == null || !test.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para alterar a visibilidade desta prova.");
                }
            }
        }

        test.setIsPublic(!Boolean.TRUE.equals(test.getIsPublic()));
        Test updated = testRepository.save(test);
        return toDTOWithQuestionCount(updated);
    }

    @Transactional
    public void delete(Long id) {
        delete(id, null, false);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        delete(id, userId, false);
    }

    @Transactional
    public void delete(Long id, Long userId, boolean deleteQuestions) {
        Test test = testRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + id));

        if (userId != null) {
            github.felkng.olha_minha_questao.domain.entity.User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                // Usuário comum só pode excluir suas próprias provas
                if (test.getCreatedByUser() == null || !test.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para excluir esta prova.");
                }
            }
        }

        java.time.Instant now = java.time.Instant.now();
        List<Question> linkedQuestions = questionRepository.findByTestId(test.getId());
        for (Question q : linkedQuestions) {
            if (!Boolean.TRUE.equals(q.getDeleted())) {
                q.setDeleted(true);
                q.setDeletedAt(now);
                questionRepository.save(q);
            }
        }

        test.setDeleted(true);
        test.setDeletedAt(now);
        testRepository.save(test);
    }

    @Transactional
    public void addQuestionToTest(Long testId, Long questionId) {
        Test test = testRepository.findById(testId)
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + testId));
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + questionId));

        if (!testQuestionRepository.existsByTestIdAndQuestionId(testId, questionId)) {
            github.felkng.olha_minha_questao.domain.entity.TestQuestion tq = github.felkng.olha_minha_questao.domain.entity.TestQuestion.builder()
                    .test(test)
                    .question(question)
                    .build();
            testQuestionRepository.save(tq);
        }
    }

    @Transactional
    public void removeQuestionFromTest(Long testId, Long questionId) {
        if (!testRepository.existsById(testId)) {
            throw new ResourceNotFoundException("Prova não encontrada com o id: " + testId);
        }
        if (!questionRepository.existsById(questionId)) {
            throw new ResourceNotFoundException("Questão não encontrada com o id: " + questionId);
        }
        testQuestionRepository.deleteByTestIdAndQuestionId(testId, questionId);
        questionRepository.findById(questionId).ifPresent(q -> {
            if (q.getTest() != null && q.getTest().getId().equals(testId)) {
                q.setTest(null);
                questionRepository.save(q);
            }
        });
    }

    @Transactional(readOnly = true)
    public List<Long> getTestIdsForQuestion(Long questionId) {
        List<Long> testIds = new java.util.ArrayList<>(testQuestionRepository.findTestIdsByQuestionId(questionId));
        questionRepository.findById(questionId).ifPresent(q -> {
            if (q.getTest() != null && !testIds.contains(q.getTest().getId())) {
                testIds.add(q.getTest().getId());
            }
        });
        return testIds;
    }

    private Area resolveOrCreateArea(Long areaId, String areaName, Area fallbackArea, java.util.Map<String, Area> areaCache) {
        if (areaId != null) {
            return areaRepository.findById(areaId).orElse(fallbackArea);
        }
        if (areaName != null && !areaName.isBlank()) {
            String normalized = areaName.trim().replaceAll("\\s+", " ").toUpperCase(java.util.Locale.ROOT);
            if (normalized.length() > 100) {
                normalized = normalized.substring(0, 100).trim();
            }
            if (normalized.isEmpty()) {
                return fallbackArea;
            }
            if (areaCache.containsKey(normalized)) {
                return areaCache.get(normalized);
            }
            Area resolved = areaRepository.findByNameIgnoreCase(normalized).orElse(null);
            if (resolved == null) {
                resolved = areaRepository.save(Area.builder().name(normalized).build());
            }
            areaCache.put(normalized, resolved);
            return resolved;
        }
        return fallbackArea;
    }

    private void processQuestionImages(Question question, List<String> imageInputs) {
        if (imageInputs == null || imageInputs.isEmpty()) {
            return;
        }
        int order = 0;
        for (String input : imageInputs) {
            if (input == null || input.isBlank()) continue;
            String url = imageStorageService.storeBase64Image(input);
            if (url != null) {
                github.felkng.olha_minha_questao.domain.entity.Image image = github.felkng.olha_minha_questao.domain.entity.Image.builder()
                        .url(url)
                        .fileName(url.substring(url.lastIndexOf('/') + 1))
                        .contentType(imageStorageService.getContentType(url))
                        .build();
                github.felkng.olha_minha_questao.domain.entity.Image savedImage = imageRepository.save(image);

                github.felkng.olha_minha_questao.domain.entity.QuestionImage qi = github.felkng.olha_minha_questao.domain.entity.QuestionImage.builder()
                        .question(question)
                        .image(savedImage)
                        .displayOrder(order++)
                        .build();
                question.getImages().add(qi);
            }
        }
    }
}
