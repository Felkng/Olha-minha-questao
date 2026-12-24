package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Alternative;
import github.felkng.olha_minha_questao.domain.entity.AlternativeImage;
import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.entity.DifficultyLevel;
import github.felkng.olha_minha_questao.domain.entity.Origin;
import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.domain.entity.QuestionImage;
import github.felkng.olha_minha_questao.domain.entity.QuestionStatistic;
import github.felkng.olha_minha_questao.domain.entity.QuestionType;
import github.felkng.olha_minha_questao.domain.entity.Test;
import github.felkng.olha_minha_questao.domain.entity.TestStatistic;
import github.felkng.olha_minha_questao.domain.entity.TextualReference;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.domain.repository.QuestionRepository;
import github.felkng.olha_minha_questao.domain.repository.TestRepository;
import github.felkng.olha_minha_questao.domain.repository.TextualReferenceRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.parser.PdfFingerprintDTO;
import github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO;
import github.felkng.olha_minha_questao.dto.parser.SimilarTestMatchDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import github.felkng.olha_minha_questao.dto.test.CloneTestRequestDTO;
import github.felkng.olha_minha_questao.dto.test.TestEvaluationDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.mapper.QuestionMapper;
import github.felkng.olha_minha_questao.mapper.TestMapper;
import github.felkng.olha_minha_questao.util.QuestionIdentifierComparator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class ExamSimilarityService {

    static final int SIMILARITY_THRESHOLD = 75;

    private final ExamParserService examParserService;
    private final TestRepository testRepository;
    private final QuestionRepository questionRepository;
    private final TextualReferenceRepository textualReferenceRepository;
    private final OriginRepository originRepository;
    private final AreaRepository areaRepository;
    private final UserRepository userRepository;
    private final TestMapper testMapper;
    private final QuestionMapper questionMapper;

    @Transactional(readOnly = true)
    public List<SimilarTestMatchDTO> checkSimilar(
            MultipartFile file,
            String userTitle,
            Integer year,
            String originName
    ) {
        if (file == null || file.isEmpty()) {
            return List.of();
        }
        try {
            byte[] pdfBytes = file.getBytes();
            PdfInspectionDTO inspection = examParserService.inspectPdf(pdfBytes, file.getOriginalFilename());
            if (inspection == null || inspection.getFingerprint() == null) {
                return List.of();
            }
            return findSimilarMatches(inspection.getFingerprint(), userTitle, year, originName);
        } catch (IOException e) {
            log.warn("Falha ao ler PDF para verificacao de similaridade: {}", e.getMessage());
            return List.of();
        } catch (Exception e) {
            log.warn("Erro ao verificar provas similares (seguindo fluxo normal): {}", e.getMessage());
            return List.of();
        }
    }

    List<SimilarTestMatchDTO> findSimilarMatches(
            PdfFingerprintDTO fp,
            String userTitle,
            Integer year,
            String originName
    ) {
        if (fp == null) {
            return List.of();
        }
        List<Test> allTests = testRepository.findAll();
        List<SimilarTestMatchDTO> matches = new ArrayList<>();

        for (Test candidate : allTests) {
            List<Question> candidateQuestions = questionRepository.findAllQuestionsByTestIdIncludingDeleted(candidate.getId());
            if (candidateQuestions.isEmpty()) {
                continue;
            }

            int score = computeSimilarityScore(fp, userTitle, year, originName, candidate);
            if (score >= SIMILARITY_THRESHOLD) {
                String status;
                if (Boolean.TRUE.equals(candidate.getDeleted())) {
                    status = "ARCHIVED_DELETED";
                } else if (!Boolean.TRUE.equals(candidate.getIsPublic())) {
                    status = "PRIVATE_MATCH";
                } else {
                    status = "ACTIVE_PUBLIC";
                }

                matches.add(SimilarTestMatchDTO.builder()
                        .testId(candidate.getId())
                        .name(candidate.getName())
                        .year(candidate.getYear())
                        .originName(candidate.getOrigin() != null ? candidate.getOrigin().getName() : candidate.getFingerprintBanca())
                        .areaName(candidate.getArea() != null ? candidate.getArea().getName() : null)
                        .questionCount(candidateQuestions.size())
                        .similarityScore(score)
                        .matchStatus(status)
                        .build());
            }
        }

        matches.sort(Comparator
                .comparingInt(SimilarTestMatchDTO::getSimilarityScore).reversed()
                .thenComparingInt(m -> statusPriority(m.getMatchStatus()))
                .thenComparingInt(SimilarTestMatchDTO::getQuestionCount).reversed());

        return matches.size() > 5 ? matches.subList(0, 5) : matches;
    }

    int computeSimilarityScore(
            PdfFingerprintDTO fp,
            String userTitle,
            Integer userYear,
            String userOriginName,
            Test candidate
    ) {
        // 1. Exact SHA-256 hash match
        if (fp.getFileHash() != null && !fp.getFileHash().isBlank()
                && candidate.getSourceFileHash() != null
                && fp.getFileHash().equalsIgnoreCase(candidate.getSourceFileHash())) {
            return 100;
        }

        double titleSim = computeBestTitleSimilarity(fp.getDetectedTitle(), userTitle,
                candidate.getFingerprintTitle(), candidate.getName());

        Integer effectiveYear = fp.getDetectedYear() != null ? fp.getDetectedYear() : userYear;
        double yearSim = (effectiveYear != null && candidate.getYear() != null)
                ? (effectiveYear.equals(candidate.getYear()) ? 1.0 : 0.0)
                : -1.0;

        String incomingBanca = firstNonBlank(fp.getDetectedBanca(), userOriginName);
        String candidateBanca = firstNonBlank(
                candidate.getFingerprintBanca(),
                candidate.getOrigin() != null ? candidate.getOrigin().getName() : null
        );
        double bancaSim = (incomingBanca != null && candidateBanca != null)
                ? computeTokenDiceJaccard(incomingBanca, candidateBanca)
                : -1.0;

        boolean hasIncomingSig = fp.getTextSignature() != null && !fp.getTextSignature().isBlank();
        boolean hasCandidateSig = candidate.getFingerprintTextSignature() != null && !candidate.getFingerprintTextSignature().isBlank();

        if (hasIncomingSig && hasCandidateSig) {
            double sigSim = computeTokenDiceJaccard(fp.getTextSignature(), candidate.getFingerprintTextSignature());

            double weightedSum = 0.0;
            double totalWeight = 0.0;

            // Text signature: 55%
            weightedSum += sigSim * 0.55;
            totalWeight += 0.55;

            // Title: 20%
            weightedSum += titleSim * 0.20;
            totalWeight += 0.20;

            // Exam code: 15% (only counted if at least one has examCode)
            boolean hasIncomingCode = fp.getExamCode() != null && !fp.getExamCode().isBlank();
            boolean hasCandidateCode = candidate.getExamCode() != null && !candidate.getExamCode().isBlank();
            if (hasIncomingCode && hasCandidateCode) {
                double codeSim = computeExamCodeSimilarity(fp.getExamCode(), candidate.getExamCode());
                weightedSum += codeSim * 0.15;
                totalWeight += 0.15;
            }

            // Year & Banca: 10% (5% each when available)
            if (yearSim >= 0) {
                weightedSum += yearSim * 0.05;
                totalWeight += 0.05;
            }
            if (bancaSim >= 0) {
                weightedSum += bancaSim * 0.05;
                totalWeight += 0.05;
            }

            double normalized = totalWeight > 0 ? (weightedSum / totalWeight) : 0.0;
            return (int) Math.round(Math.max(0.0, Math.min(1.0, normalized)) * 100.0);
        }

        // Fallback for legacy tests created before Phase 4 (no stored textSignature):
        // Require strong title similarity + compatible year/banca to avoid false positives.
        if (titleSim < 0.78) {
            return (int) Math.round(titleSim * 65.0);
        }
        if (yearSim == 0.0) {
            return (int) Math.round(titleSim * 65.0);
        }
        double legacyScore = titleSim * 78.0;
        if (yearSim == 1.0) {
            legacyScore += 12.0;
        }
        if (bancaSim >= 0.7) {
            legacyScore += 10.0;
        }
        return (int) Math.round(Math.min(95.0, legacyScore));
    }

    @Transactional(readOnly = true)
    public TestEvaluationDTO getSimilarPreview(Long sourceTestId) {
        Test sourceTest = testRepository.findById(sourceTestId)
                .orElseThrow(() -> new ResourceNotFoundException("Prova não encontrada com o id: " + sourceTestId));

        List<Question> questions = questionRepository.findAllQuestionsByTestIdIncludingDeleted(sourceTestId);
        var comparator = new QuestionIdentifierComparator();
        List<QuestionResponseDTO> questionDTOs = questions.stream()
                .sorted((q1, q2) -> comparator.compare(q1.getIdentifier(), q2.getIdentifier()))
                .map(q -> {
                    QuestionResponseDTO dto = questionMapper.toDTO(q);
                    if (dto != null) {
                        dto.setCreatedByUser(null);
                    }
                    return dto;
                })
                .toList();

        return TestEvaluationDTO.builder()
                .id(sourceTest.getId())
                .name(sourceTest.getName())
                .year(sourceTest.getYear())
                .originId(sourceTest.getOrigin() != null ? sourceTest.getOrigin().getId() : null)
                .originName(sourceTest.getOrigin() != null ? sourceTest.getOrigin().getName() : sourceTest.getFingerprintBanca())
                .areaId(sourceTest.getArea() != null ? sourceTest.getArea().getId() : null)
                .areaName(sourceTest.getArea() != null ? sourceTest.getArea().getName() : null)
                .questionCount(questionDTOs.size())
                .questions(questionDTOs)
                .build();
    }

    @Transactional
    public TestResponseDTO cloneTest(Long sourceTestId, CloneTestRequestDTO req, Long userId) {
        Test sourceTest = testRepository.findById(sourceTestId)
                .orElseThrow(() -> new ResourceNotFoundException("Prova de origem não encontrada com o id: " + sourceTestId));

        Origin origin = sourceTest.getOrigin();
        if (req != null && req.getOriginId() != null) {
            origin = originRepository.findById(req.getOriginId())
                    .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + req.getOriginId()));
        }

        Area area = sourceTest.getArea();
        if (req != null && req.getAreaId() != null) {
            area = areaRepository.findById(req.getAreaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Área não encontrada com o id: " + req.getAreaId()));
        }

        User user = null;
        if (userId != null) {
            user = userRepository.findById(userId).orElse(null);
        }

        String clonedName = (req != null && req.getName() != null && !req.getName().isBlank())
                ? req.getName().trim()
                : sourceTest.getName();
        Integer clonedYear = (req != null && req.getYear() != null)
                ? req.getYear()
                : sourceTest.getYear();
        Boolean clonedIsPublic = (req != null && req.getIsPublic() != null)
                ? req.getIsPublic()
                : true;

        Test clonedTest = Test.builder()
                .name(clonedName)
                .year(clonedYear)
                .origin(origin)
                .area(area)
                .createdByUser(user)
                .isPublic(clonedIsPublic)
                .deleted(false)
                .deletedAt(null)
                .sourceFileHash(sourceTest.getSourceFileHash())
                .examCode(sourceTest.getExamCode())
                .fingerprintTitle(sourceTest.getFingerprintTitle())
                .fingerprintBanca(sourceTest.getFingerprintBanca())
                .fingerprintTextSignature(sourceTest.getFingerprintTextSignature())
                .sourceTestId(sourceTest.getId())
                .build();

        clonedTest = testRepository.save(clonedTest);

        // Clone textual references
        Map<Long, TextualReference> refMap = new LinkedHashMap<>();
        List<TextualReference> sourceRefs = sourceTest.getTextualReferences();
        if (sourceRefs != null) {
            for (TextualReference srcRef : sourceRefs) {
                TextualReference newRef = TextualReference.builder()
                        .title(srcRef.getTitle())
                        .subtitle(srcRef.getSubtitle())
                        .content(srcRef.getContent())
                        .author(srcRef.getAuthor())
                        .reference(srcRef.getReference())
                        .caption(srcRef.getCaption())
                        .source(srcRef.getSource())
                        .mediaUrl(srcRef.getMediaUrl())
                        .test(clonedTest)
                        .build();
                TextualReference savedRef = textualReferenceRepository.save(newRef);
                refMap.put(srcRef.getId(), savedRef);
                clonedTest.getTextualReferences().add(savedRef);
            }
        }

        // Clone questions (including those from soft-deleted tests)
        List<Question> sourceQuestions = new ArrayList<>(
                questionRepository.findAllQuestionsByTestIdIncludingDeleted(sourceTestId)
        );
        var comparator = new QuestionIdentifierComparator();
        sourceQuestions.sort((q1, q2) -> comparator.compare(q1.getIdentifier(), q2.getIdentifier()));

        for (Question srcQ : sourceQuestions) {
            List<TextualReference> clonedQRefs = new ArrayList<>();
            if (srcQ.getTextualReferences() != null) {
                for (TextualReference tr : srcQ.getTextualReferences()) {
                    TextualReference mapped = refMap.get(tr.getId());
                    if (mapped != null && !clonedQRefs.contains(mapped)) {
                        clonedQRefs.add(mapped);
                    }
                }
            }
            if (srcQ.getTextualReference() != null) {
                TextualReference mappedPrimary = refMap.get(srcQ.getTextualReference().getId());
                if (mappedPrimary != null && !clonedQRefs.contains(mappedPrimary)) {
                    clonedQRefs.add(0, mappedPrimary);
                }
            }
            TextualReference primaryRef = clonedQRefs.isEmpty() ? null : clonedQRefs.get(0);

            QuestionType qType = srcQ.getQuestionType() != null ? srcQ.getQuestionType() : QuestionType.OBJECTIVE;

            Question newQ = Question.builder()
                    .enunciado(srcQ.getEnunciado())
                    .identifier(srcQ.getIdentifier())
                    .questionType(qType)
                    .year(clonedYear != null ? clonedYear : srcQ.getYear())
                    .origin(origin != null ? origin : srcQ.getOrigin())
                    .area(srcQ.getArea() != null ? srcQ.getArea() : area)
                    .subject(srcQ.getSubject())
                    .test(clonedTest)
                    .textualReference(primaryRef)
                    .textualReferences(clonedQRefs)
                    .createdByUser(user)
                    .isPublic(clonedIsPublic)
                    .deleted(false)
                    .deletedAt(null)
                    .aiHint(srcQ.getAiHint())
                    .alternatives(new ArrayList<>())
                    .images(new ArrayList<>())
                    .build();

            // Clone alternatives
            Map<Long, Alternative> altMap = new HashMap<>();
            if (qType != QuestionType.DISCURSIVE && srcQ.getAlternatives() != null) {
                for (Alternative srcAlt : srcQ.getAlternatives()) {
                    Alternative newAlt = Alternative.builder()
                            .question(newQ)
                            .identifier(srcAlt.getIdentifier())
                            .text(srcAlt.getText())
                            .isCorrect(Boolean.TRUE.equals(srcAlt.getIsCorrect()))
                            .images(new ArrayList<>())
                            .build();
                    if (srcAlt.getImages() != null) {
                        for (AlternativeImage srcAltImg : srcAlt.getImages()) {
                            newAlt.getImages().add(AlternativeImage.builder()
                                    .alternative(newAlt)
                                    .image(srcAltImg.getImage())
                                    .displayOrder(srcAltImg.getDisplayOrder())
                                    .build());
                        }
                    }
                    newQ.getAlternatives().add(newAlt);
                    if (srcAlt.getId() != null) {
                        altMap.put(srcAlt.getId(), newAlt);
                    }
                }
            }

            // Clone question images (reuse stored Image records)
            if (srcQ.getImages() != null) {
                for (QuestionImage srcImg : srcQ.getImages()) {
                    newQ.getImages().add(QuestionImage.builder()
                            .question(newQ)
                            .image(srcImg.getImage())
                            .displayOrder(srcImg.getDisplayOrder())
                            .build());
                }
            }

            Question savedQ = questionRepository.save(newQ);

            // Set correctAlternative pointer
            if (qType != QuestionType.DISCURSIVE) {
                Alternative correct = null;
                if (srcQ.getCorrectAlternative() != null && srcQ.getCorrectAlternative().getId() != null) {
                    correct = altMap.get(srcQ.getCorrectAlternative().getId());
                }
                if (correct == null && savedQ.getAlternatives() != null) {
                    boolean allCorrect = savedQ.getAlternatives().size() >= 2
                            && savedQ.getAlternatives().stream().allMatch(a -> Boolean.TRUE.equals(a.getIsCorrect()));
                    if (!allCorrect) {
                        correct = savedQ.getAlternatives().stream()
                                .filter(a -> Boolean.TRUE.equals(a.getIsCorrect()))
                                .findFirst()
                                .orElse(null);
                    }
                }
                savedQ.setCorrectAlternative(correct);
            }

            QuestionStatistic qStat = QuestionStatistic.builder()
                    .question(savedQ)
                    .questionId(savedQ.getId())
                    .totalAttempts(0L)
                    .firstAttempts(0L)
                    .firstAttemptCorrect(0L)
                    .firstAttemptAccuracy(0.0)
                    .difficultyLevel(DifficultyLevel.SEM_DADOS)
                    .build();
            savedQ.setStatistic(qStat);
            questionRepository.save(savedQ);
        }

        TestStatistic testStat = TestStatistic.builder()
                .test(clonedTest)
                .testId(clonedTest.getId())
                .totalAttempts(0L)
                .averageScore(0.0)
                .difficultyLevel(DifficultyLevel.SEM_DADOS)
                .build();
        clonedTest.setStatistic(testStat);
        clonedTest = testRepository.save(clonedTest);

        TestResponseDTO dto = testMapper.toDTO(clonedTest);
        dto.setQuestionCount(sourceQuestions.size());
        log.info("Prova {} clonada para nova prova {} ({} questoes)", sourceTestId, clonedTest.getId(), sourceQuestions.size());
        return dto;
    }

    private int statusPriority(String status) {
        if ("ACTIVE_PUBLIC".equals(status)) return 0;
        if ("ARCHIVED_DELETED".equals(status)) return 1;
        return 2;
    }

    private double computeBestTitleSimilarity(String detectedA, String userA, String fpB, String nameB) {
        List<String> incoming = new ArrayList<>();
        if (detectedA != null && !detectedA.isBlank()) incoming.add(detectedA);
        if (userA != null && !userA.isBlank()) incoming.add(userA);

        List<String> existing = new ArrayList<>();
        if (fpB != null && !fpB.isBlank()) existing.add(fpB);
        if (nameB != null && !nameB.isBlank()) existing.add(nameB);

        double best = 0.0;
        for (String a : incoming) {
            for (String b : existing) {
                best = Math.max(best, computeTokenDiceJaccard(a, b));
            }
        }
        return best;
    }

    private double computeExamCodeSimilarity(String codeA, String codeB) {
        String a = normalizeCompact(codeA);
        String b = normalizeCompact(codeB);
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.equals(b)) return 1.0;
        if (a.contains(b) || b.contains(a)) return 0.65;
        return 0.0;
    }

    double computeTokenDiceJaccard(String textA, String textB) {
        Set<String> tokensA = tokenize(textA);
        Set<String> tokensB = tokenize(textB);
        if (tokensA.isEmpty() || tokensB.isEmpty()) {
            return 0.0;
        }
        int intersection = 0;
        for (String t : tokensA) {
            if (tokensB.contains(t)) {
                intersection++;
            }
        }
        int union = tokensA.size() + tokensB.size() - intersection;
        double jaccard = union > 0 ? (double) intersection / union : 0.0;
        double dice = (2.0 * intersection) / (tokensA.size() + tokensB.size());
        return (jaccard + dice) / 2.0;
    }

    private Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ");
        String[] parts = normalized.trim().split("\\s+");
        Set<String> tokens = new HashSet<>();
        for (String p : parts) {
            if (p.length() >= 2) {
                tokens.add(p);
            }
        }
        return tokens;
    }

    private String normalizeCompact(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }
}
