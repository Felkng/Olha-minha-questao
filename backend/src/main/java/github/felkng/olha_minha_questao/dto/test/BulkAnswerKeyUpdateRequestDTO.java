package github.felkng.olha_minha_questao.dto.test;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BulkAnswerKeyUpdateRequestDTO {

    @Builder.Default
    private List<QuestionAnswerKeyItemDTO> items = new ArrayList<>();

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class QuestionAnswerKeyItemDTO {
        private Long questionId;
        private String correctAlternativeIdentifier;
        private Boolean annulled;
    }
}
