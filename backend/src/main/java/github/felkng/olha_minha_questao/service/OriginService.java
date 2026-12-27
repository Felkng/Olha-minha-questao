package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Origin;
import github.felkng.olha_minha_questao.domain.repository.OriginRepository;
import github.felkng.olha_minha_questao.dto.origin.OriginRequestDTO;
import github.felkng.olha_minha_questao.dto.origin.OriginResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import github.felkng.olha_minha_questao.mapper.OriginMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class OriginService {

    private final OriginRepository originRepository;
    private final github.felkng.olha_minha_questao.domain.repository.QuestionRepository questionRepository;
    private final github.felkng.olha_minha_questao.domain.repository.TestRepository testRepository;
    private final github.felkng.olha_minha_questao.domain.repository.UserRepository userRepository;
    private final OriginMapper originMapper;

    @Transactional(readOnly = true)
    public java.util.List<github.felkng.olha_minha_questao.dto.origin.OriginCardDTO> findOriginCards() {
        return originRepository.findAllByOrderByNameAsc().stream()
                .map(origin -> github.felkng.olha_minha_questao.dto.origin.OriginCardDTO.builder()
                        .id(origin.getId())
                        .name(origin.getName())
                        .description(origin.getDescription())
                        .questionCount(questionRepository.countByOriginId(origin.getId()))
                        .testCount(testRepository.countByOriginId(origin.getId()))
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OriginResponseDTO> findAll() {
        return originRepository.findAll()
                .stream()
                .map(originMapper::toDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public OriginResponseDTO findById(Long id) {
        Origin origin = originRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + id));
        return originMapper.toDTO(origin);
    }

    @Transactional
    public OriginResponseDTO create(OriginRequestDTO dto) {
        return create(dto, null);
    }

    @Transactional
    public OriginResponseDTO create(OriginRequestDTO dto, Long userId) {
        String normalizedName = normalizeName(dto.getName());
        dto.setName(normalizedName);
        if (originRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new IllegalArgumentException("Já existe uma origem cadastrada com o nome: " + normalizedName);
        }
        Origin origin = originMapper.toEntity(dto);
        origin.setName(normalizedName);
        Origin saved = originRepository.save(origin);
        return originMapper.toDTO(saved);
    }

    @Transactional
    public OriginResponseDTO update(Long id, OriginRequestDTO dto) {
        return update(id, dto, null);
    }

    @Transactional
    public OriginResponseDTO update(Long id, OriginRequestDTO dto, Long userId) {
        if (userId != null) {
            github.felkng.olha_minha_questao.domain.entity.User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem atualizar bancas.");
            }
        }

        Origin origin = originRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Origem não encontrada com o id: " + id));

        String normalizedName = normalizeName(dto.getName());
        dto.setName(normalizedName);

        originRepository.findByNameIgnoreCase(normalizedName)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("Já existe outra origem cadastrada com o nome: " + normalizedName);
                });

        originMapper.updateEntityFromDTO(dto, origin);
        origin.setName(normalizedName);
        Origin updated = originRepository.save(origin);
        return originMapper.toDTO(updated);
    }

    private String normalizeName(String raw) {
        if (raw == null) return null;
        return raw.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    @Transactional
    public void delete(Long id) {
        delete(id, null);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        if (userId != null) {
            github.felkng.olha_minha_questao.domain.entity.User user = userRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com o id: " + userId));
            if (user.getRole() != github.felkng.olha_minha_questao.domain.entity.UserRole.ADMIN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Apenas administradores podem excluir bancas.");
            }
        }

        if (!originRepository.existsById(id)) {
            throw new ResourceNotFoundException("Origem não encontrada com o id: " + id);
        }
        originRepository.deleteById(id);
    }
}
