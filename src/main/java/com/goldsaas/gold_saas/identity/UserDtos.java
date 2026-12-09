package com.goldsaas.gold_saas.identity;

import jakarta.validation.constraints.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class UserDtos {
    private UserDtos() {}

    public record CreateUserRequest(
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(max = 200) String fullName,
            @NotBlank String role,
            Set<UUID> branchIds,
            Set<String> extraPermissions) {}

    public record UpdateAccessRequest(Set<UUID> branchIds, Set<String> extraPermissions) {}

    public record StatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|DISABLED") String status) {}

    /** Le mot de passe temporaire n'est renvoyé qu'ici, une seule fois. */
    public record CreatedUser(UUID userId, String email, String temporaryPassword) {}

    public record UserDto(UUID id, String email, String fullName, String status, List<String> roles,
                          Set<UUID> branchIds, List<String> extraPermissions, boolean mustChangePassword) {
        static UserDto from(User u) {
            return new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getStatus(),
                    u.getRoles().stream().map(Role::getCode).sorted().toList(),
                    Set.copyOf(u.getBranchIds()),
                    u.getExtraPermissions().stream().map(Permission::getCode).sorted().toList(),
                    u.isMustChangePassword());
        }
    }
}