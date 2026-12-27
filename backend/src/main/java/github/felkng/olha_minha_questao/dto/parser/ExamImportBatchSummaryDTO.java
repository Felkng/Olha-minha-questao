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
public class ExamImportBatchSummaryDTO {
    private Integer batchIndex;
    private Integer startPage;
    private Integer endPage;
    private String status; // PENDING | PROCESSING | COMPLETED | FAILED
    private Integer questionCount;
    private Integer attemptCount;
    private String userFriendlyError;
}
