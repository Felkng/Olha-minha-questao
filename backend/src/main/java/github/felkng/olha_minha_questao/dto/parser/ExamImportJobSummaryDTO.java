package github.felkng.olha_minha_questao.dto.parser;

import github.felkng.olha_minha_questao.domain.entity.ExamImportJobStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExamImportJobSummaryDTO {
    private Long id;
    private Long userId;
    private String testName;
    private Integer year;
    private Long originId;
    private Long areaId;
    private String description;
    private Boolean isPublic;
    private ExamImportJobStatus status;
    private Integer priority;
    private Integer progressPercent;
    private Integer completedBatches;
    private Integer failedBatches;
    private Integer totalBatches;
    private Integer totalPages;
    private Integer extractedQuestionCount;
    private String extractionEngine;
    private String extractionModel;
    private String fallbackReason;
    private String examFileName;
    private String answerKeyFileName;
    private Boolean hasAnswerKey;
    private String answerKeyStatus;
    private String answerKeyError;
    private String textualMappingStatus;
    private String textualMappingError;
    private Integer textualReferenceCount;
    private String errorMessage;
    private String userFriendlyError;
    private Boolean canRetry;
    private Long createdTestId;
    private Instant createdAt;
    private Instant updatedAt;
}
