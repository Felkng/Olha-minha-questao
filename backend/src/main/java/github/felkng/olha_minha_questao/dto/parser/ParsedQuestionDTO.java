package github.felkng.olha_minha_questao.dto.parser;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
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
public class ParsedQuestionDTO {
    private String identifier;
    @Builder.Default
    private String questionType = "OBJECTIVE";
    private String enunciado;
    private String section;
    private String areaName;
    private Integer textualReferenceIndex;
    @Builder.Default
    private List<Integer> textualReferenceIndices = new ArrayList<>();
    @Builder.Default
    private List<String> textualReferenceLabels = new ArrayList<>();
    @JsonProperty("isDuplicate")
    private Boolean isDuplicate;
    private Boolean continuesFromPrevious;
    @Builder.Default
    private List<ParsedAlternativeDTO> alternatives = new ArrayList<>();
    @Builder.Default
    private List<String> images = new ArrayList<>();
}
