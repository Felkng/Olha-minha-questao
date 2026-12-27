package github.felkng.olha_minha_questao.dto.parser;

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
public class ParsedTextualReferenceDTO {
    private String id;
    private String label;
    private String title;
    private String subtitle;
    private String content;
    private String author;
    private String reference;
    private String caption;
    private String source;
    private String mediaUrl;
    private Integer questionRangeStart;
    private Integer questionRangeEnd;
    @Builder.Default
    private List<String> referencedQuestionIds = new ArrayList<>();
    private Boolean continuesFromPrevious;
}
