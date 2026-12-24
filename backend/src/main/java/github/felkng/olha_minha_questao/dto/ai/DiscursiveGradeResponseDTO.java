package github.felkng.olha_minha_questao.dto.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
@JsonIgnoreProperties(ignoreUnknown = true)
public class DiscursiveGradeResponseDTO {
    private Integer score;
    private Integer grammarScore;
    private Integer contentScore;
    private String summary;
    @Builder.Default
    private List<String> strengths = new ArrayList<>();
    @Builder.Default
    private List<String> grammarFeedback = new ArrayList<>();
    @Builder.Default
    private List<String> contentFeedback = new ArrayList<>();
    private String suggestedImprovements;
}
