package com.nexflow.security;

import com.nexflow.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {}

    public static UserPrincipal getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication required");
        }
        return principal;
    }

    public static Long getScopedOrgId(UserPrincipal user) {
        return user.isSuperAdmin() ? null : user.getOrganizationId();
    }

    public static void assertOrgAccess(UserPrincipal user, Long targetOrgId) {
        if (!user.isSuperAdmin() && !user.getOrganizationId().equals(targetOrgId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TENANT_ACCESS_DENIED",
                    "You cannot access resources belonging to another organization");
        }
    }
}
