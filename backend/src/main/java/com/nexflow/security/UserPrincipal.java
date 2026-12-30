package com.nexflow.security;

import com.nexflow.domain.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

public class UserPrincipal implements UserDetails {

    private final Long id;
    private final Long organizationId;
    private final String organizationName;
    private final String email;
    private final String passwordHash;
    private final String fullName;
    private final boolean active;
    private final Set<String> roleNames;
    private final Collection<? extends GrantedAuthority> authorities;

    public UserPrincipal(User user) {
        this.id = user.getId();
        this.organizationId = user.getOrganization().getId();
        this.organizationName = user.getOrganization().getName();
        this.email = user.getEmail();
        this.passwordHash = user.getPasswordHash();
        this.fullName = user.getFullName();
        this.active = user.isActive();
        this.roleNames = user.getRoles().stream()
                .map(r -> r.getName().name())
                .collect(Collectors.toSet());
        this.authorities = this.roleNames.stream()
                .map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                .collect(Collectors.toSet());
    }

    public Long getId() { return id; }
    public Long getOrganizationId() { return organizationId; }
    public String getOrganizationName() { return organizationName; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public Set<String> getRoleNames() { return roleNames; }
    public boolean isSuperAdmin() { return roleNames.contains("SUPER_ADMIN"); }
    public boolean isAdmin() { return roleNames.contains("ADMIN") || isSuperAdmin(); }
    public boolean isManagerOrAbove() { return roleNames.contains("WORKFLOW_MANAGER") || isAdmin(); }

    @Override public Collection<? extends GrantedAuthority> getAuthorities() { return authorities; }
    @Override public String getPassword() { return passwordHash; }
    @Override public String getUsername() { return email; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return active; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return active; }
}
