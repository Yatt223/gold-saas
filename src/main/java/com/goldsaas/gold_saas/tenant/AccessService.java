package com.goldsaas.gold_saas.tenant;

import com.goldsaas.gold_saas.identity.User;
import com.goldsaas.gold_saas.identity.UserRepository;
import com.goldsaas.gold_saas.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AccessService {
    private final UserRepository users;
    private final BranchRepository branches;
    private final CompanyRepository companies;

    public UUID requireCompany(AuthUser me) {
        if (me.companyId() == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return me.companyId();
    }

    /** Utilisateur relu en base : actif, dans une entreprise active. */
    public User loadActiveUser(AuthUser me, UUID companyId) {
        companies.findById(companyId)
                .filter(c -> "ACTIVE".equals(c.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        return users.findById(me.userId())
                .filter(u -> "ACTIVE".equals(u.getStatus()) && companyId.equals(u.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }

    public boolean isCompanyWide(User u) {
        return u.getRoles().stream().anyMatch(r -> "OWNER".equals(r.getCode()));
    }

    public Set<UUID> accessibleBranchIds(AuthUser me) {
        UUID companyId = requireCompany(me);
        User u = loadActiveUser(me, companyId);
        if (isCompanyWide(u)) {
            return branches.findByCompanyId(companyId).stream().map(Branch::getId).collect(Collectors.toSet());
        }
        return u.getBranchIds();
    }

    public void requireBranchForWrite(AuthUser me, UUID branchId) {
        if (!accessibleBranchIds(me).contains(branchId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agence non autorisée");
        }
    }
}