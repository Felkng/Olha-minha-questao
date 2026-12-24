package github.felkng.olha_minha_questao.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LatestDiscursiveAttemptDTO {
    private Long attemptId;
    private String answerText;
    private Integer score;
    private DiscursiveGradeResponseDTO feedback;
    private Instant createdAt;
}
