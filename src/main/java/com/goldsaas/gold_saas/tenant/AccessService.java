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

    public UUID requireCompany(AuthUser me) {
        if (me.companyId() == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return me.companyId();
    }

    /** Agences dans lesquelles l'utilisateur a le droit de travailler (relu en base à chaque appel). */
    public Set<UUID> accessibleBranchIds(AuthUser me) {
        UUID companyId = requireCompany(me);
        User u = users.findById(me.userId())
                .filter(x -> "ACTIVE".equals(x.getStatus()) && companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        boolean companyWide = u.getRoles().stream().anyMatch(r -> "OWNER".equals(r.getCode()));
        if (companyWide) {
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