package github.felkng.olha_minha_questao.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DiscursiveGradeRequestDTO {
    private String answerText;
    private String sessionId;
    private Integer timeSpentSeconds;
}
