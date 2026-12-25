package github.felkng.olha_minha_questao.dto.user;

import github.felkng.olha_minha_questao.domain.entity.UserRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserUpdateRequestDTO {
    private String name;
    private String email;
    private String currentPassword;
    private String newPassword;
    private UserRole role;
    private Boolean isBlocked;
}
