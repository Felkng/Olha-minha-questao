package github.felkng.olha_minha_questao.domain.repository;

import github.felkng.olha_minha_questao.domain.entity.AnswerKeyCache;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AnswerKeyCacheRepository extends JpaRepository<AnswerKeyCache, Long> {

    Optional<AnswerKeyCache> findByFileHash(String fileHash);
}
