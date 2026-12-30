package com.nexflow.service;

import com.nexflow.domain.entity.Organization;
import com.nexflow.domain.entity.RetryPolicy;
import com.nexflow.domain.entity.Role;
import com.nexflow.domain.entity.User;
import com.nexflow.domain.enums.RoleName;
import com.nexflow.dto.AuthDtos.UserSummaryDto;
import com.nexflow.dto.OrgUserDtos.*;
import com.nexflow.dto.PageResponse;
import com.nexflow.exception.ApiException;
import com.nexflow.exception.ResourceNotFoundException;
import com.nexflow.repository.OrganizationRepository;
import com.nexflow.repository.RetryPolicyRepository;
import com.nexflow.repository.RoleRepository;
import com.nexflow.repository.UserRepository;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class OrgUserService {

    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RetryPolicyRepository retryPolicyRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public OrgUserService(OrganizationRepository organizationRepository,
                          UserRepository userRepository,
                          RoleRepository roleRepository,
                          RetryPolicyRepository retryPolicyRepository,
                          PasswordEncoder passwordEncoder,
                          AuditService auditService) {
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.retryPolicyRepository = retryPolicyRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<OrganizationDto> listOrganizations(UserPrincipal actor) {
        if (actor.isSuperAdmin()) {
            return organizationRepository.findAll().stream().map(this::toOrgDto).toList();
        }
        return organizationRepository.findById(actor.getOrganizationId())
                .map(o -> List.of(toOrgDto(o)))
                .orElse(List.of());
    }

    @Transactional
    public OrganizationDto createOrganization(UserPrincipal actor, CreateOrganizationRequest req) {
        if (organizationRepository.existsBySlug(req.slug())) {
            throw new ApiException(HttpStatus.CONFLICT, "ORG_SLUG_EXISTS", "Organization slug already exists");
        }
        Organization org = new Organization();
        org.setName(req.name().trim());
        org.setSlug(req.slug().trim());
        org.setDescription(req.description());
        org.setSettingsJson(req.settingsJson());
        org = organizationRepository.save(org);
        auditService.recordForActor(org, actor, "ORG_CREATED", "ORGANIZATION", String.valueOf(org.getId()),
                "Created organization " + org.getName(), null, org.getName());
        return toOrgDto(org);
    }

    @Transactional
    public OrganizationDto updateOrganization(UserPrincipal actor, Long orgId, UpdateOrganizationRequest req) {
        SecurityUtils.assertOrgAccess(actor, orgId);
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        org.setName(req.name().trim());
        org.setDescription(req.description());
        if (req.active() != null && actor.isSuperAdmin()) {
            org.setActive(req.active());
        }
        if (req.settingsJson() != null) {
            org.setSettingsJson(req.settingsJson());
        }
        org = organizationRepository.save(org);
        auditService.recordForActor(org, actor, "ORG_UPDATED", "ORGANIZATION", String.valueOf(org.getId()),
                "Updated organization settings for " + org.getName(), null, null);
        return toOrgDto(org);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummaryDto> listUsers(UserPrincipal actor, Long orgFilter, String search, Pageable pageable) {
        Long scopedOrgId = actor.isSuperAdmin() ? orgFilter : actor.getOrganizationId();
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        Page<UserSummaryDto> page = userRepository.searchUsers(scopedOrgId, cleanSearch, pageable)
                .map(AuthService::toSummary);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public List<RoleDto> listRoles() {
        return roleRepository.findAll().stream()
                .map(r -> new RoleDto(r.getId(), r.getName().name(), r.getDescription()))
                .toList();
    }

    @Transactional
    public UserSummaryDto createUser(UserPrincipal actor, CreateUserRequest req) {
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_EXISTS", "A user with this email already exists");
        }
        Long targetOrgId = actor.isSuperAdmin() && req.organizationId() != null
                ? req.organizationId() : actor.getOrganizationId();
        Organization org = organizationRepository.findById(targetOrgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        Set<Role> roles = resolveRoles(actor, req.roles());

        User user = new User();
        user.setOrganization(org);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setFullName(req.fullName().trim());
        user.setJobTitle(req.jobTitle());
        user.setRoles(roles);
        user.setActive(true);
        user = userRepository.save(user);

        auditService.recordForActor(org, actor, "USER_CREATED", "USER", String.valueOf(user.getId()),
                "Created user " + user.getEmail() + " with roles " + req.roles(), null, null);
        return AuthService.toSummary(user);
    }

    @Transactional
    public UserSummaryDto updateUser(UserPrincipal actor, Long userId, UpdateUserRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        SecurityUtils.assertOrgAccess(actor, user.getOrganization().getId());

        user.setFullName(req.fullName().trim());
        user.setJobTitle(req.jobTitle());
        if (req.roles() != null && !req.roles().isEmpty()) {
            user.setRoles(resolveRoles(actor, req.roles()));
        }
        if (req.active() != null) {
            user.setActive(req.active());
        }
        user = userRepository.save(user);
        auditService.recordForActor(user.getOrganization(), actor, "USER_UPDATED", "USER", String.valueOf(user.getId()),
                "Updated user " + user.getEmail(), null, null);
        return AuthService.toSummary(user);
    }

    @Transactional
    public UserSummaryDto toggleUserStatus(UserPrincipal actor, Long userId, boolean active) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        SecurityUtils.assertOrgAccess(actor, user.getOrganization().getId());
        if (user.getId().equals(actor.getId()) && !active) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_DISABLE_SELF", "You cannot deactivate your own account");
        }
        user.setActive(active);
        user = userRepository.save(user);
        auditService.recordForActor(user.getOrganization(), actor,
                active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", String.valueOf(user.getId()),
                (active ? "Activated" : "Deactivated") + " user " + user.getEmail(), null, null);
        return AuthService.toSummary(user);
    }

    @Transactional(readOnly = true)
    public List<RetryPolicyDto> listRetryPolicies(UserPrincipal actor) {
        return retryPolicyRepository.findAvailableForOrg(actor.getOrganizationId()).stream()
                .map(this::toRetryDto).toList();
    }

    @Transactional
    public RetryPolicyDto createRetryPolicy(UserPrincipal actor, SaveRetryPolicyRequest req) {
        Organization org = organizationRepository.findById(actor.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        RetryPolicy rp = new RetryPolicy();
        rp.setOrganization(org);
        applyRetryFields(rp, req);
        rp = retryPolicyRepository.save(rp);
        auditService.recordForActor(org, actor, "RETRY_POLICY_CREATED", "RETRY_POLICY", String.valueOf(rp.getId()),
                "Created retry policy " + rp.getName(), null, null);
        return toRetryDto(rp);
    }

    @Transactional
    public RetryPolicyDto updateRetryPolicy(UserPrincipal actor, Long id, SaveRetryPolicyRequest req) {
        RetryPolicy rp = retryPolicyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Retry policy not found"));
        if (rp.getOrganization() != null) {
            SecurityUtils.assertOrgAccess(actor, rp.getOrganization().getId());
        } else if (!actor.isSuperAdmin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "GLOBAL_POLICY_READONLY",
                    "Only Super Admins can modify global retry policies");
        }
        applyRetryFields(rp, req);
        rp = retryPolicyRepository.save(rp);
        auditService.recordForActor(rp.getOrganization(), actor, "RETRY_POLICY_UPDATED", "RETRY_POLICY",
                String.valueOf(rp.getId()), "Updated retry policy " + rp.getName(), null, null);
        return toRetryDto(rp);
    }

    private void applyRetryFields(RetryPolicy rp, SaveRetryPolicyRequest req) {
        rp.setName(req.name().trim());
        rp.setDescription(req.description());
        rp.setMaxAttempts(req.maxAttempts());
        rp.setInitialDelayMs(req.initialDelayMs());
        rp.setBackoffMultiplier(req.backoffMultiplier());
        rp.setMaxDelayMs(Math.max(req.maxDelayMs(), req.initialDelayMs()));
        rp.setRetryableErrors(req.retryableErrors());
    }

    private Set<Role> resolveRoles(UserPrincipal actor, Set<String> roleNames) {
        Set<Role> result = new HashSet<>();
        for (String name : roleNames) {
            RoleName rn;
            try {
                rn = RoleName.valueOf(name.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Unknown role: " + name);
            }
            if (rn == RoleName.SUPER_ADMIN && !actor.isSuperAdmin()) {
                throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_ESCALATION_DENIED",
                        "Only Super Admins can assign the SUPER_ADMIN role");
            }
            Role role = roleRepository.findByName(rn)
                    .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + rn));
            result.add(role);
        }
        return result;
    }

    private OrganizationDto toOrgDto(Organization o) {
        return new OrganizationDto(o.getId(), o.getName(), o.getSlug(), o.getDescription(),
                o.isActive(), o.getSettingsJson(), o.getCreatedAt());
    }

    private RetryPolicyDto toRetryDto(RetryPolicy rp) {
        return new RetryPolicyDto(rp.getId(),
                rp.getOrganization() != null ? rp.getOrganization().getId() : null,
                rp.getName(), rp.getDescription(), rp.getMaxAttempts(),
                rp.getInitialDelayMs(), rp.getBackoffMultiplier(), rp.getMaxDelayMs(),
                rp.getRetryableErrors());
    }
}
