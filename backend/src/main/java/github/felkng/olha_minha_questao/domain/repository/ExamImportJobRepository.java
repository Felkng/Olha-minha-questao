package github.felkng.olha_minha_questao.domain.repository;

import github.felkng.olha_minha_questao.domain.entity.ExamImportJob;
import github.felkng.olha_minha_questao.domain.entity.ExamImportJobStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExamImportJobRepository extends JpaRepository<ExamImportJob, Long> {

    List<ExamImportJob> findByUserIdOrderByPriorityDescCreatedAtDesc(Long userId);

    List<ExamImportJob> findAllByOrderByPriorityDescCreatedAtDesc();

    Optional<ExamImportJob> findFirstByStatusOrderByPriorityDescCreatedAtAsc(ExamImportJobStatus status);

    List<ExamImportJob> findByStatusOrderByPriorityDescCreatedAtAsc(ExamImportJobStatus status);
}
