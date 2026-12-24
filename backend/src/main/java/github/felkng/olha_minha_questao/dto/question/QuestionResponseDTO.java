package github.felkng.olha_minha_questao.dto.question;

import github.felkng.olha_minha_questao.dto.alternative.AlternativeResponseDTO;
import github.felkng.olha_minha_questao.dto.area.AreaResponseDTO;
import github.felkng.olha_minha_questao.dto.origin.OriginResponseDTO;
import github.felkng.olha_minha_questao.dto.subject.SubjectResponseDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.dto.user.UserSummaryDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QuestionResponseDTO {
    private Long id;
    private String enunciado;
    private String identifier;
    private github.felkng.olha_minha_questao.domain.entity.QuestionType questionType;
    private Integer year;
    private OriginResponseDTO origin;
    private AreaResponseDTO area;
    private SubjectResponseDTO subject;
    private TestResponseDTO test;
    private github.felkng.olha_minha_questao.dto.reference.TextualReferenceResponseDTO textualReference;
    @Builder.Default
    private List<github.felkng.olha_minha_questao.dto.reference.TextualReferenceResponseDTO> textualReferences = new ArrayList<>();
    private UserSummaryDTO createdByUser;
    private Boolean isPublic;
    @Builder.Default
    private List<AlternativeResponseDTO> alternatives = new ArrayList<>();
    @Builder.Default
    private List<String> images = new ArrayList<>();
    private Long correctAlternativeId;
    private String correctAlternativeIdentifier;
    private github.felkng.olha_minha_questao.domain.entity.DifficultyLevel difficultyLevel;
    private Double accuracyPercentage;
    private Long totalAttempts;
    private Instant createdAt;
    private Instant updatedAt;
}
