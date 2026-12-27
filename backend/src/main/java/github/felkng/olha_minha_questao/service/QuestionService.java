package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Alternative;
import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.entity.DifficultyLevel;
import github.felkng.olha_minha_questao.domain.entity.Origin;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.QuestionStatistic;
import github.felkng.olha_minha_questao.domain.entity.Subject;
import github.felkng.olha_minha_questao.domain.entity.Test;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.SubjectRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.mapper.AlternativeMapper;
import github.felkng.olha_minha_questao.mapper.QuestionMapper;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import github.felkng.olha_minha_questao.domain.entity.QuestionAttempt;
import github.felkng.olha_minha_questao.domain.entity.QuestionSession;
import github.felkng.olha_minha_questao.domain.entity.QuestionSessionItem;
import github.felkng.olha_minha_questao.domain.entity.TestAttempt;
import github.felkng.olha_minha_questao.domain.entity.TestQuestion;
import github.felkng.olha_minha_questao.domain.entity.TestStatistic;
import github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO;

@Service
@RequiredArgsConstructor
public class QuestionService {

    private final QuestionRepository questionRepository;
    private final OriginRepository originRepository;
    private final AreaRepository areaRepository;
    private final SubjectRepository subjectRepository;
    private final TestRepository testRepository;
    private final UserRepository userRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TextualReferenceRepository textualReferenceRepository;
    private final github.felkng.olha_minha_questao.storage.ImageStorageService imageStorageService;
    private final github.felkng.olha_minha_questao.domain.repository.ImageRepository imageRepository;
    private final QuestionMapper questionMapper;
    private final AlternativeMapper alternativeMapper;
    private final github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository questionAttemptRepository;
    private final github.felkng.olha_minha_questao.domain.repository.QuestionStatisticRepository questionStatisticRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TestAttemptRepository testAttemptRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TestStatisticRepository testStatisticRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TestQuestionRepository testQuestionRepository;
    private final github.felkng.olha_minha_questao.domain.repository.QuestionSessionItemRepository questionSessionItemRepository;
    private final github.felkng.olha_minha_questao.domain.repository.QuestionSessionRepository questionSessionRepository;

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findAll(Long originId, Long areaId, Long testId, Integer year, Pageable pageable) {
        return findAll(originId, areaId, testId, year, null, null, null, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findAll(Long originId, Long areaId, Long testId, Integer year,
                                             String difficulty, String search, String sort, Pageable pageable) {
        return findAll(originId, areaId, testId, year, difficulty, search, sort, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findAll(Long originId, Long areaId, Long testId, Integer year,
                                             String difficulty, String search, String sort, Long createdByUserId, Pageable pageable) {
        return findAll(originId, areaId, testId, year, difficulty, search, sort, createdByUserId, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findAll(Long originId, Long areaId, Long testId, Integer year,
                                             String difficulty, String search, String sort, Long createdByUserId, Long currentUserId, Pageable pageable) {
        return findAll(null, originId, areaId, null, testId, year, difficulty, search, sort, null, createdByUserId, currentUserId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findAll(List<Long> ids, Long originId, Long areaId, Long subjectId, Long testId, Integer year,
                                             String difficulty, String search, String sort, Boolean standaloneOnly,
                                             Long createdByUserId, Long currentUserId, Pageable pageable) {
        return findAll(ids, originId, areaId, subjectId, testId, year, difficulty, search, sort, standaloneOnly, null, createdByUserId, currentUserId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findAll(List<Long> ids, Long originId, Long areaId, Long subjectId, Long testId, Integer year,
                                             String difficulty, String search, String sort, Boolean standaloneOnly, String answeredStatus,
                                             Long createdByUserId, Long currentUserId, Pageable pageable) {
        User currentUser = currentUserId != null ? userRepository.findById(currentUserId).orElse(null) : null;
        boolean isAdmin = currentUser != null && currentUser.getRole() == github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN;

        Specification<Question> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            predicates.add(cb.isFalse(root.get("deleted")));

            if (ids != null && !ids.isEmpty()) {
                predicates.add(root.get("id").in(ids));
            }

            // Regra de Privacidade
            if (!isAdmin) {
                if (currentUserId == null) {
                    predicates.add(cb.isTrue(root.get("isPublic")));
                } else {
                    if (createdByUserId != null && createdByUserId.equals(currentUserId)) {
                        // Usuário visualizando suas próprias questões -> exibe públicas e privadas
                    } else {
                        predicates.add(cb.or(
                                cb.isTrue(root.get("isPublic")),
                                cb.equal(root.get("createdByUser").get("id"), currentUserId)
                        ));
                    }
                }
            }

            if (createdByUserId != null) {
                predicates.add(cb.equal(root.get("createdByUser").get("id"), createdByUserId));
            }
            if (originId != null) {
                predicates.add(cb.equal(root.get("origin").get("id"), originId));
            }
            if (areaId != null) {
                predicates.add(cb.equal(root.get("area").get("id"), areaId));
            }
            if (subjectId != null) {
                predicates.add(cb.equal(root.get("subject").get("id"), subjectId));
            }
            if (testId != null) {
                predicates.add(cb.equal(root.get("test").get("id"), testId));
            }
            if (Boolean.TRUE.equals(standaloneOnly)) {
                predicates.add(cb.isNull(root.get("test")));
                jakarta.persistence.criteria.Subquery<Long> tqSubquery = query.subquery(Long.class);
                jakarta.persistence.criteria.Root<github.felkng.olha_minha_questao.domain.entity.TestQuestion> tqRoot =
                        tqSubquery.from(github.felkng.olha_minha_questao.domain.entity.TestQuestion.class);
                tqSubquery.select(tqRoot.get("question").get("id"));
                predicates.add(cb.not(root.get("id").in(tqSubquery)));
            }
            if (currentUserId != null && answeredStatus != null && !answeredStatus.isBlank()) {
                String normalizedStatus = answeredStatus.trim().toUpperCase();
                if ("ANSWERED".equals(normalizedStatus) || "UNANSWERED".equals(normalizedStatus)) {
                    jakarta.persistence.criteria.Subquery<Long> attemptSubquery = query.subquery(Long.class);
                    jakarta.persistence.criteria.Root<QuestionAttempt> qaRoot = attemptSubquery.from(QuestionAttempt.class);
                    attemptSubquery.select(qaRoot.get("question").get("id"))
                            .where(cb.equal(qaRoot.get("user").get("id"), currentUserId));
                    if ("ANSWERED".equals(normalizedStatus)) {
                        predicates.add(root.get("id").in(attemptSubquery));
                    } else {
                        predicates.add(cb.not(root.get("id").in(attemptSubquery)));
                    }
                }
            }
            if (year != null) {
                predicates.add(cb.equal(root.get("year"), year));
            }
            if (difficulty != null && !difficulty.isBlank()) {
                try {
                    DifficultyLevel level = DifficultyLevel.valueOf(difficulty.toUpperCase());
                    Join<Question, QuestionStatistic> statJoin = root.join("statistic", JoinType.LEFT);
                    predicates.add(cb.equal(statJoin.get("difficultyLevel"), level));
                } catch (IllegalArgumentException ignored) {}
            }
            if (search != null && !search.isBlank()) {
                Join<Question, Origin> originJoin = root.join("origin", JoinType.LEFT);
                Join<Question, Area> areaJoin = root.join("area", JoinType.LEFT);
                Join<Question, Test> testJoin = root.join("test", JoinType.LEFT);
                Join<Question, Subject> subjectJoin = root.join("subject", JoinType.LEFT);

                String[] words = search.trim().split("\\s+");
                List<Predicate> wordPredicates = new ArrayList<>();

                for (String word : words) {
                    if (word.isBlank()) continue;
                    String normalized = java.text.Normalizer.normalize(word, java.text.Normalizer.Form.NFD)
                            .replaceAll("\\p{M}", "")
                            .toLowerCase();
                    String pattern = "%" + normalized + "%";
                    String rawPattern = "%" + word.toLowerCase() + "%";

                    jakarta.persistence.criteria.Expression<String> unaccentEnunciado = cb.function("translate", String.class,
                            cb.lower(root.get("enunciado")),
                            cb.literal("áàâãäéèêëíìîïóòôõöúùûüçÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇ"),
                            cb.literal("aaaaaeeeeiiiiooooouuuucAAAAAEEEEIIIIOOOOOUUUUC"));

                    jakarta.persistence.criteria.Expression<String> unaccentIdentifier = cb.function("translate", String.class,
                            cb.lower(root.get("identifier")),
                            cb.literal("áàâãäéèêëíìîïóòôõöúùûüçÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇ"),
                            cb.literal("aaaaaeeeeiiiiooooouuuucAAAAAEEEEIIIIOOOOOUUUUC"));

                    jakarta.persistence.criteria.Expression<String> unaccentOrigin = cb.function("translate", String.class,
                            cb.lower(originJoin.get("name")),
                            cb.literal("áàâãäéèêëíìîïóòôõöúùûüçÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇ"),
                            cb.literal("aaaaaeeeeiiiiooooouuuucAAAAAEEEEIIIIOOOOOUUUUC"));

                    jakarta.persistence.criteria.Expression<String> unaccentArea = cb.function("translate", String.class,
                            cb.lower(areaJoin.get("name")),
                            cb.literal("áàâãäéèêëíìîïóòôõöúùûüçÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇ"),
                            cb.literal("aaaaaeeeeiiiiooooouuuucAAAAAEEEEIIIIOOOOOUUUUC"));

                    jakarta.persistence.criteria.Expression<String> unaccentTest = cb.function("translate", String.class,
                            cb.lower(testJoin.get("name")),
                            cb.literal("áàâãäéèêëíìîïóòôõöúùûüçÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇ"),
                            cb.literal("aaaaaeeeeiiiiooooouuuucAAAAAEEEEIIIIOOOOOUUUUC"));

                    jakarta.persistence.criteria.Expression<String> unaccentSubject = cb.function("translate", String.class,
                            cb.lower(subjectJoin.get("name")),
                            cb.literal("áàâãäéèêëíìîïóòôõöúùûüçÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇ"),
                            cb.literal("aaaaaeeeeiiiiooooouuuucAAAAAEEEEIIIIOOOOOUUUUC"));

                    List<Predicate> fieldPredicates = new ArrayList<>();
                    // Unaccented matches
                    fieldPredicates.add(cb.like(unaccentEnunciado, pattern));
                    fieldPredicates.add(cb.like(unaccentIdentifier, pattern));
                    fieldPredicates.add(cb.like(unaccentOrigin, pattern));
                    fieldPredicates.add(cb.like(unaccentArea, pattern));
                    fieldPredicates.add(cb.like(unaccentTest, pattern));
                    fieldPredicates.add(cb.like(unaccentSubject, pattern));

                    // Raw LIKE matches
                    fieldPredicates.add(cb.like(cb.lower(root.get("enunciado")), rawPattern));
                    fieldPredicates.add(cb.like(cb.lower(root.get("identifier")), rawPattern));
                    fieldPredicates.add(cb.like(cb.lower(originJoin.get("name")), rawPattern));
                    fieldPredicates.add(cb.like(cb.lower(areaJoin.get("name")), rawPattern));
                    fieldPredicates.add(cb.like(cb.lower(testJoin.get("name")), rawPattern));
                    fieldPredicates.add(cb.like(cb.lower(subjectJoin.get("name")), rawPattern));

                    if (word.matches("\\d+")) {
                        try {
                            int parsed = Integer.parseInt(word);
                            fieldPredicates.add(cb.equal(root.get("year"), parsed));
                        } catch (NumberFormatException ignored) {}
                    }

                    wordPredicates.add(cb.or(fieldPredicates.toArray(new Predicate[0])));
                }

                if (!wordPredicates.isEmpty()) {
                    predicates.add(cb.and(wordPredicates.toArray(new Predicate[0])));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable sortedPageable;
        if ("mostAnswered".equalsIgnoreCase(sort)) {
            sortedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                    Sort.by(Sort.Direction.DESC, "statistic.totalAttempts")
                            .and(Sort.by(Sort.Direction.DESC, "createdAt")));
        } else if (sort == null || "recent".equalsIgnoreCase(sort) || pageable.getSort().isUnsorted() || pageable.getSort().getOrderFor("recent") != null) {
            sortedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                    Sort.by(Sort.Direction.DESC, "year")
                            .and(Sort.by(Sort.Direction.DESC, "id")));
        } else {
            sortedPageable = pageable;
        }

        return questionRepository.findAll(spec, sortedPageable)
                .map(questionMapper::toDTO);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findByOriginOrdered(Long originId, Pageable pageable) {
        return findAll(originId, null, null, null, null, null, "mostAnswered", pageable);
    }

    @Transactional(readOnly = true)
    public Page<QuestionResponseDTO> findByAreaOrdered(Long areaId, Pageable pageable) {
        return findAll(null, areaId, null, null, null, null, "mostAnswered", pageable);
    }

    @Transactional(readOnly = true)
    public QuestionResponseDTO findById(Long id) {
        Question question = questionRepository.findById(id)
                .filter(q -> !Boolean.TRUE.equals(q.getDeleted()))
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + id));
        return questionMapper.toDTO(question);
    }

    @Transactional
    public QuestionResponseDTO create(QuestionRequestDTO dto) {
        return create(dto, null);
    }

    @Transactional
    public QuestionResponseDTO create(QuestionRequestDTO dto, Long userId) {
        var qType = dto.getQuestionType() != null
                ? dto.getQuestionType()
                : github.felkng.olha_minha_questao.domain.entity.QuestionType.OBJECTIVE;
        boolean isDiscursive = qType == github.felkng.olha_minha_questao.domain.entity.QuestionType.DISCURSIVE;

        if (!isDiscursive && (dto.getAlternatives() == null || dto.getAlternatives().size() < 2)) {
            throw new IllegalArgumentException("A questão deve conter no mínimo 2 alternativas.");
        }
        if (!isDiscursive && dto.getAlternatives() != null) {
            java.util.Set<String> altIds = new java.util.HashSet<>();
            for (var altDto : dto.getAlternatives()) {
                String aid = altDto.getIdentifier() != null ? altDto.getIdentifier().trim().toUpperCase(java.util.Locale.ROOT) : "";
                if (aid.isEmpty()) {
                    throw new IllegalArgumentException("Todas as alternativas devem possuir um identificador.");
                }
                if (!altIds.add(aid)) {
                    throw new IllegalArgumentException("Identificador de alternativa duplicado: " + aid);
                }
            }
        }

        User creator = null;
        if (userId != null) {
            creator = userRepository.findById(userId).orElse(null);
        }

        Origin origin = null;
        if (dto.getOriginId() != null) {
            // Apenas administradores podem definir a banca da questão
            if (creator == null || creator.getRole() == github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                origin = originRepository.findById(dto.getOriginId())
                        .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + dto.getOriginId()));
            }
        }

        Area area = null;
        if (dto.getAreaId() != null) {
            area = areaRepository.findById(dto.getAreaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Área não encontrada com o id: " + dto.getAreaId()));
        } else if (dto.getAreaName() != null && !dto.getAreaName().isBlank()) {
            String normalizedArea = dto.getAreaName().trim().replaceAll("\\s+", " ").toUpperCase(java.util.Locale.ROOT);
            if (normalizedArea.length() > 100) {
                normalizedArea = normalizedArea.substring(0, 100).trim();
            }
            if (!normalizedArea.isEmpty()) {
                final String areaKey = normalizedArea;
                area = areaRepository.findByNameIgnoreCase(areaKey)
                        .orElseGet(() -> areaRepository.save(Area.builder().name(areaKey).build()));
            }
        }

        Subject subject = null;
        if (dto.getSubjectId() != null) {
            subject = subjectRepository.findById(dto.getSubjectId())
                    .orElseThrow(() -> new ResourceNotFoundException("Matéria não encontrada com o id: " + dto.getSubjectId()));
        }

        Test test = null;
        if (dto.getTestId() != null) {
            test = testRepository.findById(dto.getTestId())
                    .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + dto.getTestId()));

            // Usuários comuns só podem associar questões a provas criadas por eles mesmos
            if (creator != null && creator.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                if (test.getCreatedByUser() == null || !test.getCreatedByUser().getId().equals(creator.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Usuários comuns só podem associar questões a provas criadas por eles mesmos.");
                }
            }
        }

        github.felkng.olha_minha_questao.domain.entity.TextualReference textualReference = null;
        if (dto.getTextualReferenceId() != null) {
            textualReference = textualReferenceRepository.findById(dto.getTextualReferenceId())
                    .orElseThrow(() -> new ResourceNotFoundException("Referência textual não encontrada com o id: " + dto.getTextualReferenceId()));
        }

        Question question = questionMapper.toEntity(dto);
        question.setQuestionType(qType);
        question.setOrigin(origin);
        question.setArea(area);
        question.setSubject(subject);
        question.setTest(test);
        List<github.felkng.olha_minha_questao.domain.entity.TextualReference> qRefs = new ArrayList<>();
        if (textualReference != null) {
            qRefs.add(textualReference);
        }
        if (dto.getTextualReferenceIds() != null && !dto.getTextualReferenceIds().isEmpty()) {
            for (Long refId : dto.getTextualReferenceIds()) {
                if (refId != null) {
                    textualReferenceRepository.findById(refId).ifPresent(r -> {
                        if (!qRefs.contains(r)) qRefs.add(r);
                    });
                }
            }
        }
        question.setTextualReference(qRefs.isEmpty() ? null : qRefs.get(0));
        question.setTextualReferences(qRefs);
        question.setCreatedByUser(creator);

        if (!isDiscursive && dto.getAlternatives() != null && !dto.getAlternatives().isEmpty()) {
            List<Alternative> alternatives = dto.getAlternatives().stream()
                    .map(altDto -> {
                        Alternative alt = alternativeMapper.toEntity(altDto);
                        alt.setQuestion(question);
                        return alt;
                    })
                    .toList();
            question.setAlternatives(new ArrayList<>(alternatives));
        }

        if (dto.getIsPublic() != null) {
            question.setIsPublic(dto.getIsPublic());
        }

        processQuestionImages(question, dto.getImages());

        Question saved = questionRepository.save(question);

        // Define a alternativa correta a partir de isCorrect=true ou correctAlternativeId
        boolean isAllCorrect = saved.getAlternatives() != null && saved.getAlternatives().size() >= 2
                && saved.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

        Alternative correct = null;
        if (!isAllCorrect) {
            if (dto.getCorrectAlternativeId() != null) {
                correct = saved.getAlternatives().stream()
                        .filter(a -> dto.getCorrectAlternativeId().equals(a.getId()))
                        .findFirst()
                        .orElse(null);
            }
            if (correct == null) {
                correct = saved.getAlternatives().stream()
                        .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                        .findFirst()
                        .orElse(null);
            }
        }

        saved.setCorrectAlternative(correct);

        if (saved.getStatistic() == null) {
            QuestionStatistic stat = QuestionStatistic.builder()
                    .question(saved)
                    .questionId(saved.getId())
                    .totalAttempts(0L)
                    .firstAttempts(0L)
                    .firstAttemptCorrect(0L)
                    .firstAttemptAccuracy(0.0)
                    .difficultyLevel(DifficultyLevel.SEM_DADOS)
                    .build();
            saved.setStatistic(stat);
        }

        saved = questionRepository.save(saved);
        return questionMapper.toDTO(saved);
    }

    @Transactional
    public QuestionResponseDTO update(Long id, QuestionRequestDTO dto) {
        return update(id, dto, null);
    }

    @Transactional
    public QuestionResponseDTO update(Long id, QuestionRequestDTO dto, Long userId) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + id));

        if (userId != null) {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                if (question.getCreatedByUser() == null || !question.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para editar esta questão.");
                }
            }
        }

        var effectiveType = dto.getQuestionType() != null
                ? dto.getQuestionType()
                : (question.getQuestionType() != null
                        ? question.getQuestionType()
                        : github.felkng.olha_minha_questao.domain.entity.QuestionType.OBJECTIVE);
        if (effectiveType != github.felkng.olha_minha_questao.domain.entity.QuestionType.DISCURSIVE
                && dto.getAlternatives() != null && dto.getAlternatives().size() < 2) {
            throw new IllegalArgumentException("A questão deve conter no mínimo 2 alternativas.");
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

        Subject subject = null;
        if (dto.getSubjectId() != null) {
            subject = subjectRepository.findById(dto.getSubjectId())
                    .orElseThrow(() -> new ResourceNotFoundException("Matéria não encontrada com o id: " + dto.getSubjectId()));
        }

        Test test = null;
        if (dto.getTestId() != null) {
            test = testRepository.findById(dto.getTestId())
                    .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + dto.getTestId()));
        }

        github.felkng.olha_minha_questao.domain.entity.TextualReference textualReference = null;
        if (dto.getTextualReferenceId() != null && dto.getTextualReferenceId() > 0) {
            textualReference = textualReferenceRepository.findById(dto.getTextualReferenceId())
                    .orElseThrow(() -> new ResourceNotFoundException("Referência textual não encontrada com o id: " + dto.getTextualReferenceId()));
        }

        if (dto.getEnunciado() != null && !dto.getEnunciado().equals(question.getEnunciado())) {
            question.setAiHint(null);
        }

        questionMapper.updateEntityFromDTO(dto, question);
        question.setQuestionType(effectiveType);
        question.setOrigin(origin);
        question.setArea(area);
        question.setSubject(subject);
        question.setTest(test);
        question.setTextualReference(textualReference);
        if (dto.getIsPublic() != null) {
            question.setIsPublic(dto.getIsPublic());
        }

        if (dto.getAlternatives() != null) {
            question.setAiHint(null);
            updateAlternativesInPlace(question, dto.getAlternatives(), dto.getCorrectAlternativeId());
        }

        if (dto.getImages() != null) {
            processQuestionImages(question, dto.getImages());
        }

        Question updated = questionRepository.save(question);

        if (dto.getAlternatives() != null) {
            recalculateAttemptsAndStatisticsForQuestion(updated);
        }

        return questionMapper.toDTO(updated);
    }

    private void updateAlternativesInPlace(Question question, List<AlternativeRequestDTO> incomingAlts, Long correctAlternativeId) {
        if (question.getAlternatives() == null) {
            question.setAlternatives(new ArrayList<>());
        }

        List<Alternative> currentAlts = question.getAlternatives();
        Map<Long, Alternative> existingById = new HashMap<>();
        Map<String, Alternative> existingByIdentifier = new HashMap<>();

        for (Alternative existing : currentAlts) {
            if (existing.getId() != null) {
                existingById.put(existing.getId(), existing);
            }
            if (existing.getIdentifier() != null) {
                existingByIdentifier.put(existing.getIdentifier().trim().toUpperCase(), existing);
            }
        }

        List<Alternative> retainedAlts = new ArrayList<>();
        Set<Alternative> matchedExisting = new HashSet<>();

        for (AlternativeRequestDTO altDto : incomingAlts) {
            Alternative matched = null;
            if (altDto.getId() != null && existingById.containsKey(altDto.getId())) {
                matched = existingById.get(altDto.getId());
            } else if (altDto.getIdentifier() != null) {
                String idenKey = altDto.getIdentifier().trim().toUpperCase();
                Alternative candidate = existingByIdentifier.get(idenKey);
                if (candidate != null && !matchedExisting.contains(candidate)) {
                    matched = candidate;
                }
            }

            if (matched != null) {
                alternativeMapper.updateEntityFromDTO(altDto, matched);
                matched.setIsCorrect(Boolean.TRUE.equals(altDto.getIsCorrect()));
                retainedAlts.add(matched);
                matchedExisting.add(matched);
            } else {
                Alternative newAlt = alternativeMapper.toEntity(altDto);
                newAlt.setQuestion(question);
                newAlt.setIsCorrect(Boolean.TRUE.equals(altDto.getIsCorrect()));
                retainedAlts.add(newAlt);
            }
        }

        if (question.getCorrectAlternative() != null && !retainedAlts.contains(question.getCorrectAlternative())) {
            question.setCorrectAlternative(null);
        }

        currentAlts.retainAll(retainedAlts);

        for (Alternative alt : retainedAlts) {
            if (!currentAlts.contains(alt)) {
                currentAlts.add(alt);
            }
        }

        boolean isAllCorrect = currentAlts.size() >= 2 && currentAlts.stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

        Alternative correct = null;
        if (!isAllCorrect) {
            if (correctAlternativeId != null) {
                correct = currentAlts.stream()
                        .filter(a -> correctAlternativeId.equals(a.getId()))
                        .findFirst()
                        .orElse(null);
            }
            if (correct == null) {
                correct = currentAlts.stream()
                        .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                        .findFirst()
                        .orElse(null);
            }
        }
        question.setCorrectAlternative(correct);
    }

    @Transactional
    public void recalculateAttemptsAndStatisticsForQuestion(Question question) {
        if (question == null || question.getId() == null) {
            return;
        }

        boolean isQuestionAnnulled = question.getAlternatives() != null && !question.getAlternatives().isEmpty()
                && question.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));

        List<QuestionAttempt> attempts = questionAttemptRepository.findByQuestionId(question.getId());
        Set<String> affectedSessionIds = new HashSet<>();

        for (QuestionAttempt qa : attempts) {
            Alternative sel = qa.getSelectedAlternative();
            if (sel == null && qa.getSelectedAlternativeLetter() != null && question.getAlternatives() != null) {
                sel = question.getAlternatives().stream()
                        .filter(a -> qa.getSelectedAlternativeLetter().trim().equalsIgnoreCase(a.getIdentifier()))
                        .findFirst()
                        .orElse(null);
                if (sel != null) {
                    qa.setSelectedAlternative(sel);
                }
            } else if (sel != null && qa.getSelectedAlternativeLetter() == null) {
                qa.setSelectedAlternativeLetter(sel.getIdentifier());
            }

            boolean isCorrect;
            if (isQuestionAnnulled) {
                isCorrect = true;
            } else if (sel != null) {
                isCorrect = Boolean.TRUE.equals(sel.getIsCorrect())
                        || (question.getCorrectAlternative() != null && sel.getId().equals(question.getCorrectAlternative().getId()));
            } else {
                isCorrect = false;
            }

            qa.setIsCorrect(isCorrect);
            if (qa.getSessionId() != null && !qa.getSessionId().isBlank()) {
                affectedSessionIds.add(qa.getSessionId());
            }
        }
        questionAttemptRepository.saveAll(attempts);

        // Recalculate QuestionStatistic
        QuestionStatistic stat = question.getStatistic();
        if (stat == null) {
            stat = questionStatisticRepository.findById(question.getId()).orElse(null);
        }
        if (stat != null) {
            long totalAttempts = attempts.size();
            List<QuestionAttempt> firstAttempts = attempts.stream()
                    .filter(a -> Boolean.TRUE.equals(a.getIsFirstAttempt()))
                    .toList();
            long firstAttemptsCount = firstAttempts.size();
            long firstAttemptCorrect = firstAttempts.stream()
                    .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                    .count();
            double accuracy = firstAttemptsCount > 0 ? (firstAttemptCorrect * 100.0) / firstAttemptsCount : 0.0;
            accuracy = Math.round(accuracy * 100.0) / 100.0;

            stat.setTotalAttempts(totalAttempts);
            stat.setFirstAttempts(firstAttemptsCount);
            stat.setFirstAttemptCorrect(firstAttemptCorrect);
            stat.setFirstAttemptAccuracy(accuracy);
            stat.setDifficultyLevel(DifficultyLevel.fromAccuracy(accuracy));
            questionStatisticRepository.save(stat);
        }

        // Identify all affected tests
        Set<Long> affectedTestIds = new HashSet<>();
        if (question.getTest() != null && question.getTest().getId() != null) {
            affectedTestIds.add(question.getTest().getId());
        }
        affectedTestIds.addAll(testQuestionRepository.findTestIdsByQuestionId(question.getId()));

        for (Long testId : affectedTestIds) {
            List<Question> allTestQuestions = questionRepository.findAllQuestionsByTestId(testId);
            List<TestAttempt> testAttempts = testAttemptRepository.findByTestId(testId);

            for (TestAttempt ta : testAttempts) {
                if (ta.getSessionId() != null && !ta.getSessionId().isBlank()) {
                    List<QuestionAttempt> sessionQAs = questionAttemptRepository.findBySessionId(ta.getSessionId());
                    Map<Long, QuestionAttempt> qasByQuestionId = new HashMap<>();
                    for (QuestionAttempt sqa : sessionQAs) {
                        if (sqa.getQuestion() != null) {
                            qasByQuestionId.put(sqa.getQuestion().getId(), sqa);
                        }
                    }

                    int correctCount = 0;
                    for (Question tq : allTestQuestions) {
                        QuestionAttempt tqa = qasByQuestionId.get(tq.getId());
                        boolean isQAnn = tq.getAlternatives() != null && !tq.getAlternatives().isEmpty()
                                && tq.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));
                        if (tqa != null && Boolean.TRUE.equals(tqa.getIsCorrect())) {
                            correctCount++;
                        } else if (tqa == null && isQAnn) {
                            correctCount++;
                        }
                    }

                    ta.setCorrectAnswers(correctCount);
                    int total = !allTestQuestions.isEmpty() ? allTestQuestions.size() : (ta.getTotalQuestions() != null ? ta.getTotalQuestions() : 0);
                    ta.setTotalQuestions(total);
                    double score = total > 0 ? (correctCount * 100.0) / total : 0.0;
                    score = Math.round(score * 100.0) / 100.0;
                    ta.setScorePercentage(score);
                    testAttemptRepository.save(ta);
                }
            }

            TestStatistic testStat = testStatisticRepository.findById(testId).orElse(null);
            if (testStat != null) {
                List<TestAttempt> updatedAttempts = testAttemptRepository.findByTestId(testId);
                long totalAtts = updatedAttempts.size();
                double avgScore = updatedAttempts.stream()
                        .mapToDouble(TestAttempt::getScorePercentage)
                        .average()
                        .orElse(0.0);
                avgScore = Math.round(avgScore * 100.0) / 100.0;
                testStat.setTotalAttempts(totalAtts);
                testStat.setAverageScore(avgScore);
                testStat.setDifficultyLevel(DifficultyLevel.fromAccuracy(avgScore));
                testStatisticRepository.save(testStat);
            }
        }

        // Update QuestionSessionItems if any
        List<QuestionSessionItem> sessionItems = questionSessionItemRepository.findByQuestionId(question.getId());
        Set<QuestionSession> affectedQuestionSessions = new HashSet<>();
        for (QuestionSessionItem item : sessionItems) {
            Alternative sel = item.getSelectedAlternative();
            if (sel == null && item.getSelectedAlternativeLetter() != null && question.getAlternatives() != null) {
                sel = question.getAlternatives().stream()
                        .filter(a -> item.getSelectedAlternativeLetter().trim().equalsIgnoreCase(a.getIdentifier()))
                        .findFirst()
                        .orElse(null);
                if (sel != null) {
                    item.setSelectedAlternative(sel);
                }
            } else if (sel != null && item.getSelectedAlternativeLetter() == null) {
                item.setSelectedAlternativeLetter(sel.getIdentifier());
            }

            if (sel != null) {
                boolean isRight = isQuestionAnnulled
                        || (question.getCorrectAlternative() != null && sel.getId().equals(question.getCorrectAlternative().getId()))
                        || Boolean.TRUE.equals(sel.getIsCorrect());
                item.setStatus(isRight ? "CORRECT" : "WRONG");
            } else {
                item.setStatus("SKIPPED");
            }
            questionSessionItemRepository.save(item);
            if (item.getSession() != null) {
                affectedQuestionSessions.add(item.getSession());
            }
        }

        for (QuestionSession qs : affectedQuestionSessions) {
            List<QuestionSessionItem> qItems = questionSessionItemRepository.findBySessionIdOrderByIdAsc(qs.getId());
            int correctCount = (int) qItems.stream().filter(i -> "CORRECT".equals(i.getStatus())).count();
            int wrongCount = (int) qItems.stream().filter(i -> "WRONG".equals(i.getStatus())).count();
            int skippedCount = (int) qItems.stream().filter(i -> "SKIPPED".equals(i.getStatus())).count();
            qs.setCorrectCount(correctCount);
            qs.setWrongCount(wrongCount);
            qs.setSkippedCount(skippedCount);
            questionSessionRepository.save(qs);
        }
    }

    private void processQuestionImages(Question question, List<String> imageInputs) {
        if (imageInputs == null) {
            return;
        }
        question.getImages().clear();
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

    @Transactional
    public QuestionResponseDTO toggleVisibility(Long id, Long userId) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + id));

        if (userId != null) {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                if (question.getCreatedByUser() == null || !question.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para alterar a visibilidade desta questão.");
                }
            }
        }

        question.setIsPublic(!Boolean.TRUE.equals(question.getIsPublic()));
        Question updated = questionRepository.save(question);
        return questionMapper.toDTO(updated);
    }

    @Transactional
    public void delete(Long id) {
        delete(id, null);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Questão não encontrada com o id: " + id));

        if (userId != null) {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                // Usuário comum só pode excluir suas próprias questões
                if (question.getCreatedByUser() == null || !question.getCreatedByUser().getId().equals(user.getId())) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.FORBIDDEN,
                            "Você não tem permissão para excluir esta questão.");
                }
            }
        }

        question.setDeleted(true);
        question.setDeletedAt(java.time.Instant.now());
        questionRepository.save(question);
    }
}
