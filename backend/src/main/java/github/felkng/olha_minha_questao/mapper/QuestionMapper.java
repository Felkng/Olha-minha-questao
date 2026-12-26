package github.felkng.olha_minha_questao.mapper;

import github.felkng.olha_minha_questao.domain.entity.Question;
import github.felkng.olha_minha_questao.dto.question.QuestionRequestDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring", uses = {OriginMapper.class, AreaMapper.class, SubjectMapper.class, TestMapper.class, AlternativeMapper.class, UserMapper.class, TextualReferenceMapper.class})
public interface QuestionMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "origin", ignore = true)
    @Mapping(target = "area", ignore = true)
    @Mapping(target = "subject", ignore = true)
    @Mapping(target = "test", ignore = true)
    @Mapping(target = "createdByUser", ignore = true)
    @Mapping(target = "images", ignore = true)
    @Mapping(target = "correctAlternative", ignore = true)
    @Mapping(target = "textualReference", ignore = true)
    @Mapping(target = "textualReferences", ignore = true)
    @Mapping(target = "statistic", ignore = true)
    @Mapping(target = "alternatives", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Question toEntity(QuestionRequestDTO dto);

    @Mapping(target = "correctAlternativeId", source = "correctAlternative.id")
    @Mapping(target = "correctAlternativeIdentifier", source = "correctAlternative.identifier")
    @Mapping(target = "difficultyLevel", source = "statistic.difficultyLevel")
    @Mapping(target = "accuracyPercentage", source = "statistic.firstAttemptAccuracy")
    @Mapping(target = "totalAttempts", source = "statistic.totalAttempts")
    @Mapping(target = "images", source = "images")
    QuestionResponseDTO toDTO(Question entity);

    default java.util.List<String> mapQuestionImages(java.util.List<github.felkng.olha_minha_questao.domain.entity.QuestionImage> images) {
        if (images == null || images.isEmpty()) {
            return new java.util.ArrayList<>();
        }
        return images.stream()
                .sorted(java.util.Comparator.comparing(github.felkng.olha_minha_questao.domain.entity.QuestionImage::getDisplayOrder, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .map(qi -> qi.getImage() != null ? qi.getImage().getUrl() : null)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "questionType", ignore = true)
    @Mapping(target = "isPublic", ignore = true)
    @Mapping(target = "origin", ignore = true)
    @Mapping(target = "area", ignore = true)
    @Mapping(target = "subject", ignore = true)
    @Mapping(target = "test", ignore = true)
    @Mapping(target = "createdByUser", ignore = true)
    @Mapping(target = "images", ignore = true)
    @Mapping(target = "correctAlternative", ignore = true)
    @Mapping(target = "textualReference", ignore = true)
    @Mapping(target = "textualReferences", ignore = true)
    @Mapping(target = "statistic", ignore = true)
    @Mapping(target = "alternatives", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void updateEntityFromDTO(QuestionRequestDTO dto, @MappingTarget Question entity);
}
