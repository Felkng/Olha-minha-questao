package github.felkng.olha_minha_questao.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "question_attempt")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QuestionAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "selected_alternative_id")
    private Alternative selectedAlternative;

    @Column(name = "selected_alternative_letter", length = 10)
    private String selectedAlternativeLetter;

    @Column(name = "is_correct", nullable = false)
    private Boolean isCorrect;

    @Column(name = "is_first_attempt", nullable = false)
    @Builder.Default
    private Boolean isFirstAttempt = true;

    @Column(name = "time_spent_seconds")
    private Integer timeSpentSeconds;

    @Column(name = "session_id", length = 100)
    private String sessionId;

    @Column(name = "discursive_answer", columnDefinition = "TEXT")
    private String discursiveAnswer;

    @Column(name = "discursive_score")
    private Integer discursiveScore;

    @Column(name = "discursive_feedback_json", columnDefinition = "TEXT")
    private String discursiveFeedbackJson;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
