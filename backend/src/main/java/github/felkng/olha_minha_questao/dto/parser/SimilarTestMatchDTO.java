package github.felkng.olha_minha_questao.dto.parser;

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
public class SimilarTestMatchDTO {
    private Long testId;
    private String name;
    private Integer year;
    private String originName;
    private String areaName;
    private Integer questionCount;
    private Integer similarityScore;
    private String matchStatus; // ACTIVE_PUBLIC | ARCHIVED_DELETED | PRIVATE_MATCH
}
