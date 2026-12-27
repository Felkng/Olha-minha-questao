package github.felkng.olha_minha_questao.dto.question;

import github.felkng.olha_minha_questao.dto.alternative.AlternativeRequestDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
public class QuestionRequestDTO {

    @NotBlank(message = "O enunciado da questão é obrigatório")
    private String enunciado;

    @Size(max = 50, message = "O identificador deve ter no máximo 50 caracteres")
    private String identifier;

    @Builder.Default
    private github.felkng.olha_minha_questao.domain.entity.QuestionType questionType =
            github.felkng.olha_minha_questao.domain.entity.QuestionType.OBJECTIVE;

    @NotNull(message = "O ano da questão é obrigatório")
    @Min(value = 1900, message = "O ano deve ser válido")
    private Integer year;

    private Long originId;

    private Long areaId;

    @Size(max = 100, message = "O nome da área deve ter no máximo 100 caracteres")
    private String areaName;

    private Long subjectId;

    private Long testId;

    private Long textualReferenceId;

    private Integer textualReferenceIndex;

    @Builder.Default
    private List<Long> textualReferenceIds = new ArrayList<>();

    @Builder.Default
    private List<Integer> textualReferenceIndices = new ArrayList<>();

    private Long correctAlternativeId;

    @Builder.Default
    private Boolean isPublic = true;

    @Valid
    @Builder.Default
    private List<AlternativeRequestDTO> alternatives = new ArrayList<>();

    @Builder.Default
    private List<String> images = new ArrayList<>();
}
