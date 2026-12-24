package github.felkng.olha_minha_questao.dto.test;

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
public class CloneTestRequestDTO {
    private String name;
    private Integer year;
    private Long originId;
    private Long areaId;
    private String description;
    private Boolean isPublic;
}
