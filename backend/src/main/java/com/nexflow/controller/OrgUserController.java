package com.nexflow.controller;

import com.nexflow.dto.AuthDtos.UserSummaryDto;
import com.nexflow.dto.OrgUserDtos.*;
import com.nexflow.dto.PageResponse;
import com.nexflow.security.SecurityUtils;
import com.nexflow.service.OrgUserService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class OrgUserController {

    private final OrgUserService orgUserService;

    public OrgUserController(OrgUserService orgUserService) {
        this.orgUserService = orgUserService;
    }

    // Organizations
    @GetMapping("/organizations")
    public ResponseEntity<List<OrganizationDto>> listOrgs() {
        return ResponseEntity.ok(orgUserService.listOrganizations(SecurityUtils.getCurrentUser()));
    }

    @PostMapping("/organizations")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<OrganizationDto> createOrg(@Valid @RequestBody CreateOrganizationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgUserService.createOrganization(SecurityUtils.getCurrentUser(), req));
    }

    @PutMapping("/organizations/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<OrganizationDto> updateOrg(@PathVariable Long id,
                                                     @Valid @RequestBody UpdateOrganizationRequest req) {
        return ResponseEntity.ok(orgUserService.updateOrganization(SecurityUtils.getCurrentUser(), id, req));
    }

    // Roles
    @GetMapping("/roles")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<List<RoleDto>> listRoles() {
        return ResponseEntity.ok(orgUserService.listRoles());
    }

    // Users
    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<PageResponse<UserSummaryDto>> listUsers(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageRequest pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("createdAt").descending());
        return ResponseEntity.ok(orgUserService.listUsers(SecurityUtils.getCurrentUser(), organizationId, search, pageable));
    }

    @PostMapping("/users")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<UserSummaryDto> createUser(@Valid @RequestBody CreateUserRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgUserService.createUser(SecurityUtils.getCurrentUser(), req));
    }

    @PutMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<UserSummaryDto> updateUser(@PathVariable Long id,
                                                     @Valid @RequestBody UpdateUserRequest req) {
        return ResponseEntity.ok(orgUserService.updateUser(SecurityUtils.getCurrentUser(), id, req));
    }

    @PatchMapping("/users/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<UserSummaryDto> toggleUserStatus(@PathVariable Long id,
                                                           @RequestBody Map<String, Boolean> body) {
        boolean active = Boolean.TRUE.equals(body.get("active"));
        return ResponseEntity.ok(orgUserService.toggleUserStatus(SecurityUtils.getCurrentUser(), id, active));
    }

    // Retry Policies
    @GetMapping("/retry-policies")
    public ResponseEntity<List<RetryPolicyDto>> listRetryPolicies() {
        return ResponseEntity.ok(orgUserService.listRetryPolicies(SecurityUtils.getCurrentUser()));
    }

    @PostMapping("/retry-policies")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<RetryPolicyDto> createRetryPolicy(@Valid @RequestBody SaveRetryPolicyRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orgUserService.createRetryPolicy(SecurityUtils.getCurrentUser(), req));
    }

    @PutMapping("/retry-policies/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<RetryPolicyDto> updateRetryPolicy(@PathVariable Long id,
                                                            @Valid @RequestBody SaveRetryPolicyRequest req) {
        return ResponseEntity.ok(orgUserService.updateRetryPolicy(SecurityUtils.getCurrentUser(), id, req));
    }
}
