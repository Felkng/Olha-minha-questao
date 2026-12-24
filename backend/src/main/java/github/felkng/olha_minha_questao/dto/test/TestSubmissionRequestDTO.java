package github.felkng.olha_minha_questao.dto.test;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestSubmissionRequestDTO {
    private Long userId;
    private Integer timeSpentSeconds;
    private String sessionId;
    private Long testSessionId;
    private List<QuestionAnswerDTO> answers;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class QuestionAnswerDTO {
        private Long questionId;
        private Long selectedAlternativeId;
        private String selectedAlternativeLetter;
        private String discursiveAnswer;
        private Integer timeSpentSeconds;
    }
}
