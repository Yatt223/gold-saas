package com.goldsaas.gold_saas.identity;

import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('USER_MANAGE')")
public class UserAdminController {
    private final UserAdminService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserDtos.CreatedUser create(@AuthenticationPrincipal AuthUser me,
                                       @Valid @RequestBody UserDtos.CreateUserRequest r) {
        return service.create(me, r);
    }

    @GetMapping
    public List<UserDtos.UserDto> list(@AuthenticationPrincipal AuthUser me) {
        return service.list(me);
    }

    @PutMapping("/{id}/access")
    public UserDtos.UserDto updateAccess(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                         @Valid @RequestBody UserDtos.UpdateAccessRequest r) {
        return service.updateAccess(me, id, r);
    }

    @PostMapping("/{id}/status")
    public UserDtos.UserDto setStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                      @Valid @RequestBody UserDtos.StatusRequest r) {
        return service.setStatus(me, id, r.status());
    }

    @PostMapping("/{id}/reset-password")
    public UserDtos.CreatedUser resetPassword(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return service.resetPassword(me, id);
    }
}