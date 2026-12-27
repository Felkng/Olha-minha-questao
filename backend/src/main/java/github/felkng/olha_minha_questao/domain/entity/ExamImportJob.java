package github.felkng.olha_minha_questao.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "exam_import_job")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExamImportJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "test_name", nullable = false)
    private String testName;

    @Column(nullable = false)
    private Integer year;

    @Column(name = "origin_id")
    private Long originId;

    @Column(name = "area_id")
    private Long areaId;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "is_public", nullable = false)
    @Builder.Default
    private Boolean isPublic = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Builder.Default
    private ExamImportJobStatus status = ExamImportJobStatus.QUEUED;

    @Column(nullable = false)
    @Builder.Default
    private Integer priority = 5;

    @Column(name = "progress_percent", nullable = false)
    @Builder.Default
    private Integer progressPercent = 0;

    @Column(name = "completed_batches", nullable = false)
    @Builder.Default
    private Integer completedBatches = 0;

    @Column(name = "total_batches", nullable = false)
    @Builder.Default
    private Integer totalBatches = 0;

    @Column(name = "total_pages", nullable = false)
    @Builder.Default
    private Integer totalPages = 0;

    @Column(name = "extraction_engine", length = 32)
    private String extractionEngine;

    @Column(name = "extraction_model", length = 120)
    private String extractionModel;

    @Column(name = "fallback_reason", columnDefinition = "TEXT")
    private String fallbackReason;

    @Column(name = "exam_pdf_path", nullable = false, columnDefinition = "TEXT")
    private String examPdfPath;

    @Column(name = "answer_key_pdf_path", columnDefinition = "TEXT")
    private String answerKeyPdfPath;

    @Column(name = "exam_file_name")
    private String examFileName;

    @Column(name = "answer_key_file_name")
    private String answerKeyFileName;

    @Column(name = "fingerprint_json", columnDefinition = "TEXT")
    private String fingerprintJson;

    @Column(name = "partial_result_json", columnDefinition = "TEXT")
    private String partialResultJson;

    @Column(name = "answer_key_json", columnDefinition = "TEXT")
    private String answerKeyJson;

    @Column(name = "batches_json", columnDefinition = "TEXT")
    private String batchesJson;

    @Column(name = "answer_key_status", nullable = false, length = 32)
    @Builder.Default
    private String answerKeyStatus = "NONE";

    @Column(name = "answer_key_error", columnDefinition = "TEXT")
    private String answerKeyError;

    @Column(name = "textual_mapping_status", nullable = false, length = 32)
    @Builder.Default
    private String textualMappingStatus = "NONE";

    @Column(name = "textual_mapping_error", columnDefinition = "TEXT")
    private String textualMappingError;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "user_friendly_error", columnDefinition = "TEXT")
    private String userFriendlyError;

    @Column(name = "created_test_id")
    private Long createdTestId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
