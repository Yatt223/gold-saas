package com.goldsaas.gold_saas.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);
    List<User> findByCompanyId(UUID companyId);

    boolean existsByRolesCode(String code);
}