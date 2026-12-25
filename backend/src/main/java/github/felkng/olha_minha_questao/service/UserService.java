package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.DifficultyLevel;
import github.felkng.olha_minha_questao.domain.entity.QuestionAttempt;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.entity.UserRole;
import github.felkng.olha_minha_questao.domain.repository.QuestionAttemptRepository;
import github.felkng.olha_minha_questao.domain.repository.UserRepository;
import github.felkng.olha_minha_questao.dto.user.DailyActivityDTO;
import github.felkng.olha_minha_questao.dto.user.UserProfileDTO;
import github.felkng.olha_minha_questao.dto.user.UserSummaryDTO;
import github.felkng.olha_minha_questao.dto.user.UserUpdateRequestDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final QuestionAttemptRepository questionAttemptRepository;
    private final github.felkng.olha_minha_questao.domain.repository.FlashcardSessionRepository flashcardSessionRepository;
    private final UserMapper userMapper;
    private final AuthService authService;

    @Transactional(readOnly = true)
    public UserProfileDTO getUserProfile(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com id: " + id));

        List<QuestionAttempt> attempts = questionAttemptRepository.findByUserId(id);
        long totalResolved = attempts.size();
        long totalCorrect = 0;

        long easyTotal = 0;
        long easyCorrect = 0;
        long mediumTotal = 0;
        long mediumCorrect = 0;
        long hardTotal = 0;
        long hardCorrect = 0;

        // Mapas para agregar por Área, Matéria e Banca
        java.util.Map<Long, String> areaNames = new java.util.HashMap<>();
        java.util.Map<Long, long[]> areaStats = new java.util.HashMap<>(); // [total, correct]

        java.util.Map<Long, String> subjectNames = new java.util.HashMap<>();
        java.util.Map<Long, long[]> subjectStats = new java.util.HashMap<>();

        java.util.Map<Long, String> originNames = new java.util.HashMap<>();
        java.util.Map<Long, long[]> originStats = new java.util.HashMap<>();

        for (QuestionAttempt qa : attempts) {
            boolean isCorrect = Boolean.TRUE.equals(qa.getIsCorrect());
            if (isCorrect) totalCorrect++;

            DifficultyLevel diff = qa.getQuestion().getStatistic() != null
                    ? qa.getQuestion().getStatistic().getDifficultyLevel()
                    : DifficultyLevel.SEM_DADOS;

            if (diff == DifficultyLevel.FACIL) {
                easyTotal++;
                if (isCorrect) easyCorrect++;
            } else if (diff == DifficultyLevel.MEDIA) {
                mediumTotal++;
                if (isCorrect) mediumCorrect++;
            } else if (diff == DifficultyLevel.DIFICIL) {
                hardTotal++;
                if (isCorrect) hardCorrect++;
            }

            // Agregação por Área
            if (qa.getQuestion().getArea() != null) {
                Long aId = qa.getQuestion().getArea().getId();
                areaNames.put(aId, qa.getQuestion().getArea().getName());
                long[] stats = areaStats.computeIfAbsent(aId, k -> new long[2]);
                stats[0]++;
                if (isCorrect) stats[1]++;
            }

            // Agregação por Matéria
            if (qa.getQuestion().getSubject() != null) {
                Long sId = qa.getQuestion().getSubject().getId();
                subjectNames.put(sId, qa.getQuestion().getSubject().getName());
                long[] stats = subjectStats.computeIfAbsent(sId, k -> new long[2]);
                stats[0]++;
                if (isCorrect) stats[1]++;
            }

            // Agregação por Banca
            if (qa.getQuestion().getOrigin() != null) {
                Long oId = qa.getQuestion().getOrigin().getId();
                originNames.put(oId, qa.getQuestion().getOrigin().getName());
                long[] stats = originStats.computeIfAbsent(oId, k -> new long[2]);
                stats[0]++;
                if (isCorrect) stats[1]++;
            }
        }

        double easyAcc = easyTotal > 0 ? (double) easyCorrect / easyTotal * 100.0 : 0.0;
        double mediumAcc = mediumTotal > 0 ? (double) mediumCorrect / mediumTotal * 100.0 : 0.0;
        double hardAcc = hardTotal > 0 ? (double) hardCorrect / hardTotal * 100.0 : 0.0;
        double generalAcc = totalResolved > 0 ? (double) totalCorrect / totalResolved * 100.0 : 0.0;

        List<github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO> performanceByArea = areaStats.entrySet().stream()
                .map(e -> {
                    long tot = e.getValue()[0];
                    long corr = e.getValue()[1];
                    double acc = tot > 0 ? (double) corr / tot * 100.0 : 0.0;
                    return github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO.builder()
                            .id(e.getKey())
                            .name(areaNames.get(e.getKey()))
                            .totalQuestions(tot)
                            .correctAnswers(corr)
                            .accuracyPercentage(Math.round(acc * 100.0) / 100.0)
                            .build();
                })
                .sorted((a, b) -> Long.compare(b.getTotalQuestions(), a.getTotalQuestions()))
                .toList();

        List<github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO> performanceBySubject = subjectStats.entrySet().stream()
                .map(e -> {
                    long tot = e.getValue()[0];
                    long corr = e.getValue()[1];
                    double acc = tot > 0 ? (double) corr / tot * 100.0 : 0.0;
                    return github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO.builder()
                            .id(e.getKey())
                            .name(subjectNames.get(e.getKey()))
                            .totalQuestions(tot)
                            .correctAnswers(corr)
                            .accuracyPercentage(Math.round(acc * 100.0) / 100.0)
                            .build();
                })
                .sorted((a, b) -> Long.compare(b.getTotalQuestions(), a.getTotalQuestions()))
                .toList();

        List<github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO> performanceByOrigin = originStats.entrySet().stream()
                .map(e -> {
                    long tot = e.getValue()[0];
                    long corr = e.getValue()[1];
                    double acc = tot > 0 ? (double) corr / tot * 100.0 : 0.0;
                    return github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO.builder()
                            .id(e.getKey())
                            .name(originNames.get(e.getKey()))
                            .totalQuestions(tot)
                            .correctAnswers(corr)
                            .accuracyPercentage(Math.round(acc * 100.0) / 100.0)
                            .build();
                })
                .sorted((a, b) -> Long.compare(b.getTotalQuestions(), a.getTotalQuestions()))
                .toList();

        // Cálculo comparativo com os outros usuários (Top % Ranking)
        List<User> allUsers = userRepository.findAll();
        long totalUsersCount = Math.max(allUsers.size(), 1);

        // Agrega estatísticas por usuário para compor o ranking
        List<long[]> userRankingData = new ArrayList<>(); // [userId, total, correct]
        double globalAccSum = 0.0;
        long globalResolvedSum = 0;
        int activeUsersCount = 0;

        for (User u : allUsers) {
            List<QuestionAttempt> uAttempts = questionAttemptRepository.findByUserId(u.getId());
            long uTotal = uAttempts.size();
            long uCorrect = uAttempts.stream().filter(qa -> Boolean.TRUE.equals(qa.getIsCorrect())).count();
            userRankingData.add(new long[]{u.getId(), uTotal, uCorrect});

            boolean hasFlashcards = !flashcardSessionRepository.findByUserIdOrderByCreatedAtDesc(u.getId()).isEmpty();

            if (uTotal > 0 || hasFlashcards) {
                double uAcc = uTotal > 0 ? (double) uCorrect / uTotal * 100.0 : 0.0;
                globalAccSum += uAcc;
                globalResolvedSum += uTotal;
                activeUsersCount++;
            }
        }

        // Ordena por maior pontuação (prioriza acertos e acurácia)
        userRankingData.sort((a, b) -> {
            long aTotal = a[1];
            long aCorrect = a[2];
            double aScore = (aCorrect * 10.0) + (aTotal > 0 ? ((double) aCorrect / aTotal * 100.0) : 0.0);

            long bTotal = b[1];
            long bCorrect = b[2];
            double bScore = (bCorrect * 10.0) + (bTotal > 0 ? ((double) bCorrect / bTotal * 100.0) : 0.0);

            return Double.compare(bScore, aScore);
        });

        long userRank = 1;
        for (int i = 0; i < userRankingData.size(); i++) {
            if (userRankingData.get(i)[0] == user.getId()) {
                userRank = i + 1;
                break;
            }
        }

        double topPercentage = Math.max(1.0, Math.round(((double) userRank / totalUsersCount) * 100.0 * 10.0) / 10.0);
        double percentileRank = Math.max(0.0, Math.round((100.0 - (((double) (userRank - 1) / totalUsersCount) * 100.0)) * 10.0) / 10.0);
        double globalAvgAcc = activeUsersCount > 0 ? Math.round((globalAccSum / activeUsersCount) * 100.0) / 100.0 : 0.0;
        double globalAvgResolved = activeUsersCount > 0 ? Math.round(((double) globalResolvedSum / activeUsersCount) * 10.0) / 10.0 : 0.0;

        github.felkng.olha_minha_questao.dto.user.UserComparisonDTO comparison = github.felkng.olha_minha_questao.dto.user.UserComparisonDTO.builder()
                .userRank(userRank)
                .totalUsers(totalUsersCount)
                .topPercentage(topPercentage)
                .percentileRank(percentileRank)
                .userAccuracy(Math.round(generalAcc * 100.0) / 100.0)
                .globalAverageAccuracy(globalAvgAcc)
                .userTotalResolved(totalResolved)
                .globalAverageResolved(globalAvgResolved)
                .build();

        // Métricas de Sessões de Flashcard
        List<github.felkng.olha_minha_questao.domain.entity.FlashcardSession> userSessions = flashcardSessionRepository.findByUserIdOrderByCreatedAtDesc(id);
        long totalSessions = userSessions.size();
        long totalCardsStudied = 0;
        long totalCardsCorrect = 0;
        long totalCardsWrong = 0;
        long totalCardsSkipped = 0;
        long totalFlashcardTimeSpent = 0;

        java.util.Map<Long, String> fcAreaNames = new java.util.HashMap<>();
        java.util.Map<Long, long[]> fcAreaStats = new java.util.HashMap<>();

        java.util.Map<Long, String> fcSubjectNames = new java.util.HashMap<>();
        java.util.Map<Long, long[]> fcSubjectStats = new java.util.HashMap<>();

        for (github.felkng.olha_minha_questao.domain.entity.FlashcardSession s : userSessions) {
            int corr = s.getCorrectCount() != null ? s.getCorrectCount() : 0;
            int wrg = s.getWrongCount() != null ? s.getWrongCount() : 0;
            int skp = s.getSkippedCount() != null ? s.getSkippedCount() : 0;
            int answeredCards = corr + wrg + skp;
            int cards = Boolean.TRUE.equals(s.getCompleted()) ? (s.getTotalCards() != null ? s.getTotalCards() : answeredCards) : answeredCards;
            int time = s.getTimeSpentSeconds() != null ? s.getTimeSpentSeconds() : 0;

            totalCardsStudied += cards;
            totalCardsCorrect += corr;
            totalCardsWrong += wrg;
            totalCardsSkipped += skp;
            totalFlashcardTimeSpent += time;

            if (s.getArea() != null) {
                Long aId = s.getArea().getId();
                fcAreaNames.put(aId, s.getArea().getName());
                long[] stats = fcAreaStats.computeIfAbsent(aId, k -> new long[2]);
                stats[0] += cards;
                stats[1] += corr;
            }

            if (s.getSubject() != null) {
                Long subId = s.getSubject().getId();
                fcSubjectNames.put(subId, s.getSubject().getName());
                long[] stats = fcSubjectStats.computeIfAbsent(subId, k -> new long[2]);
                stats[0] += cards;
                stats[1] += corr;
            }
        }

        double fcGeneralAcc = totalCardsStudied > 0 ? (double) totalCardsCorrect / totalCardsStudied * 100.0 : 0.0;

        List<github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO> fcPerfByArea = fcAreaStats.entrySet().stream()
                .map(e -> {
                    long tot = e.getValue()[0];
                    long corr = e.getValue()[1];
                    double acc = tot > 0 ? (double) corr / tot * 100.0 : 0.0;
                    return github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO.builder()
                            .id(e.getKey())
                            .name(fcAreaNames.get(e.getKey()))
                            .totalQuestions(tot)
                            .correctAnswers(corr)
                            .accuracyPercentage(Math.round(acc * 100.0) / 100.0)
                            .build();
                })
                .sorted((a, b) -> Long.compare(b.getTotalQuestions(), a.getTotalQuestions()))
                .toList();

        List<github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO> fcPerfBySubject = fcSubjectStats.entrySet().stream()
                .map(e -> {
                    long tot = e.getValue()[0];
                    long corr = e.getValue()[1];
                    double acc = tot > 0 ? (double) corr / tot * 100.0 : 0.0;
                    return github.felkng.olha_minha_questao.dto.user.CategoryPerformanceDTO.builder()
                            .id(e.getKey())
                            .name(fcSubjectNames.get(e.getKey()))
                            .totalQuestions(tot)
                            .correctAnswers(corr)
                            .accuracyPercentage(Math.round(acc * 100.0) / 100.0)
                            .build();
                })
                .sorted((a, b) -> Long.compare(b.getTotalQuestions(), a.getTotalQuestions()))
                .toList();

        github.felkng.olha_minha_questao.dto.user.UserFlashcardStatsDTO flashcardStats = github.felkng.olha_minha_questao.dto.user.UserFlashcardStatsDTO.builder()
                .totalSessions(totalSessions)
                .totalCardsStudied(totalCardsStudied)
                .totalCorrect(totalCardsCorrect)
                .totalWrong(totalCardsWrong)
                .totalSkipped(totalCardsSkipped)
                .totalTimeSpentSeconds(totalFlashcardTimeSpent)
                .generalAccuracyPercentage(Math.round(fcGeneralAcc * 100.0) / 100.0)
                .performanceByArea(fcPerfByArea)
                .performanceBySubject(fcPerfBySubject)
                .build();

        // Carimbo de Frequência Diária (Questões + Flashcards)
        List<Object[]> rawDailyQuestions = questionAttemptRepository.findDailyAttemptCountsByUserId(id);
        List<Object[]> rawDailyFlashcards = flashcardSessionRepository.findDailySessionCountsByUserId(id);

        java.util.Map<String, DailyActivityDTO> activityMap = new java.util.HashMap<>();

        for (Object[] row : rawDailyQuestions) {
            if (row != null && row.length >= 2 && row[0] != null) {
                String dateStr = row[0].toString();
                long qCount = ((Number) row[1]).longValue();
                DailyActivityDTO dto = activityMap.computeIfAbsent(dateStr, d -> DailyActivityDTO.builder().date(d).build());
                dto.setQuestionsCount(qCount);
            }
        }

        for (Object[] row : rawDailyFlashcards) {
            if (row != null && row.length >= 3 && row[0] != null) {
                String dateStr = row[0].toString();
                long sCount = ((Number) row[1]).longValue();
                long cardsCount = ((Number) row[2]).longValue();
                DailyActivityDTO dto = activityMap.computeIfAbsent(dateStr, d -> DailyActivityDTO.builder().date(d).build());
                dto.setFlashcardSessionsCount(sCount);
                dto.setFlashcardsCount(cardsCount);
            }
        }

        List<DailyActivityDTO> dailyActivity = activityMap.values().stream()
                .peek(dto -> {
                    long totalActivity = dto.getQuestionsCount() + (dto.getFlashcardsCount() > 0 ? dto.getFlashcardsCount() : dto.getFlashcardSessionsCount());
                    dto.setCount(totalActivity);
                })
                .sorted(java.util.Comparator.comparing(DailyActivityDTO::getDate))
                .toList();

        return UserProfileDTO.builder()
                .id(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .role(user.getRole())
                .createdAt(user.getCreatedAt())
                .totalQuestionsResolved(totalResolved)
                .totalCorrectAnswers(totalCorrect)
                .generalAccuracyPercentage(Math.round(generalAcc * 100.0) / 100.0)
                .easyAccuracyPercentage(Math.round(easyAcc * 100.0) / 100.0)
                .mediumAccuracyPercentage(Math.round(mediumAcc * 100.0) / 100.0)
                .hardAccuracyPercentage(Math.round(hardAcc * 100.0) / 100.0)
                .dailyActivity(dailyActivity)
                .performanceByArea(performanceByArea)
                .performanceBySubject(performanceBySubject)
                .performanceByOrigin(performanceByOrigin)
                .comparison(comparison)
                .flashcardStats(flashcardStats)
                .build();
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<UserSummaryDTO> findAllUsers(
            String search,
            UserRole role,
            Boolean isBlocked,
            org.springframework.data.domain.Pageable pageable,
            Long actingUserId) {
        if (actingUserId != null) {
            User actingUser = userRepository.findById(actingUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário solicitante não encontrado com id: " + actingUserId));
            if (actingUser.getRole() != UserRole.ADMIN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem listar os usuários.");
            }
        }

        org.springframework.data.jpa.domain.Specification<User> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();

            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }

            if (isBlocked != null) {
                predicates.add(cb.equal(root.get("isBlocked"), isBlocked));
            }

            if (search != null && !search.trim().isEmpty()) {
                String searchPattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), searchPattern),
                        cb.like(cb.lower(root.get("email")), searchPattern)
                ));
            }

            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };

        return userRepository.findAll(spec, pageable).map(userMapper::toSummaryDTO);
    }

    @Transactional
    public UserSummaryDTO toggleBlockUser(Long targetUserId, Long actingUserId) {
        if (actingUserId != null) {
            User actingUser = userRepository.findById(actingUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário solicitante não encontrado com id: " + actingUserId));
            if (actingUser.getRole() != UserRole.ADMIN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem bloquear ou desbloquear usuários.");
            }
            if (actingUserId.equals(targetUserId)) {
                throw new IllegalArgumentException("Você não pode bloquear a sua própria conta.");
            }
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com id: " + targetUserId));

        boolean currentBlocked = Boolean.TRUE.equals(targetUser.getIsBlocked());
        targetUser.setIsBlocked(!currentBlocked);

        User saved = userRepository.save(targetUser);
        return userMapper.toSummaryDTO(saved);
    }

    @Transactional
    public UserSummaryDTO setUserRole(Long targetUserId, UserRole newRole, Long actingUserId) {
        if (actingUserId != null) {
            User actingUser = userRepository.findById(actingUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário solicitante não encontrado com id: " + actingUserId));
            if (actingUser.getRole() != UserRole.ADMIN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem alterar o cargo de usuários.");
            }
            if (actingUserId.equals(targetUserId) && newRole != UserRole.ADMIN) {
                throw new IllegalArgumentException("Você não pode remover o seu próprio privilégio de administrador.");
            }
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com id: " + targetUserId));

        targetUser.setRole(newRole);
        User saved = userRepository.save(targetUser);
        return userMapper.toSummaryDTO(saved);
    }

    @Transactional
    public void deleteUser(Long targetUserId, Long actingUserId) {
        if (actingUserId != null) {
            User actingUser = userRepository.findById(actingUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário solicitante não encontrado com id: " + actingUserId));
            if (actingUser.getRole() != UserRole.ADMIN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem excluir usuários.");
            }
            if (actingUserId.equals(targetUserId)) {
                throw new IllegalArgumentException("Você não pode excluir a sua própria conta de administrador.");
            }
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com id: " + targetUserId));

        userRepository.delete(targetUser);
    }

    @Transactional
    public UserSummaryDTO promoteToAdmin(Long targetUserId, Long actingUserId) {
        return setUserRole(targetUserId, UserRole.ADMIN, actingUserId);
    }

    @Transactional
    public UserSummaryDTO updateUser(Long id, UserUpdateRequestDTO dto, Long actingUserId) {
        User actingUser = null;
        if (actingUserId != null) {
            actingUser = userRepository.findById(actingUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário solicitante não encontrado com id: " + actingUserId));
            if (!actingUser.getId().equals(id) && actingUser.getRole() != UserRole.ADMIN) {
                throw new IllegalArgumentException("Você não tem permissão para alterar as informações deste usuário.");
            }
        }

        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com id: " + id));

        boolean isActingAdmin = actingUser != null && actingUser.getRole() == UserRole.ADMIN;
        boolean isAdminEditingOther = isActingAdmin && !actingUser.getId().equals(id);

        // Atualização de Nome
        if (dto.getName() != null && !dto.getName().trim().isEmpty()) {
            user.setName(dto.getName().trim());
        }

        // Atualização de E-mail
        if (dto.getEmail() != null && !dto.getEmail().trim().isEmpty()) {
            String newEmail = dto.getEmail().toLowerCase().trim();
            if (!newEmail.equals(user.getEmail())) {
                if (userRepository.existsByEmail(newEmail)) {
                    throw new IllegalArgumentException("Este e-mail já está sendo utilizado por outro usuário.");
                }
                user.setEmail(newEmail);
            }
        }

        // Atualização de Cargo (apenas ADMIN)
        if (dto.getRole() != null) {
            if (!isActingAdmin) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem alterar o cargo de usuários.");
            }
            if (actingUser.getId().equals(id) && dto.getRole() != UserRole.ADMIN) {
                throw new IllegalArgumentException("Você não pode remover o seu próprio privilégio de administrador.");
            }
            user.setRole(dto.getRole());
        }

        // Atualização de Status de Bloqueio (apenas ADMIN)
        if (dto.getIsBlocked() != null) {
            if (!isActingAdmin) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem bloquear ou desbloquear usuários.");
            }
            if (actingUser.getId().equals(id) && Boolean.TRUE.equals(dto.getIsBlocked())) {
                throw new IllegalArgumentException("Você não pode bloquear a sua própria conta.");
            }
            user.setIsBlocked(dto.getIsBlocked());
        }

        // Atualização de Senha
        if (dto.getNewPassword() != null && !dto.getNewPassword().trim().isEmpty()) {
            String newPass = dto.getNewPassword().trim();
            if (newPass.length() < 6) {
                throw new IllegalArgumentException("A nova senha deve ter no mínimo 6 caracteres.");
            }

            if (!isAdminEditingOther) {
                if (dto.getCurrentPassword() == null || dto.getCurrentPassword().trim().isEmpty()) {
                    throw new IllegalArgumentException("Para alterar a senha, informe sua senha atual.");
                }
                String currentPassHash = authService.hashPassword(dto.getCurrentPassword().trim());
                if (!currentPassHash.equals(user.getPasswordHash())) {
                    throw new IllegalArgumentException("Senha atual incorreta.");
                }
            }

            user.setPasswordHash(authService.hashPassword(newPass));
        }

        User saved = userRepository.save(user);
        return userMapper.toSummaryDTO(saved);
    }
}
