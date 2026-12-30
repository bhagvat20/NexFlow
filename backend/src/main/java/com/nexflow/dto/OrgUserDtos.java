package com.nexflow.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.Set;

public class OrgUserDtos {

    public record OrganizationDto(
            Long id,
            String name,
            String slug,
            String description,
            boolean active,
            String settingsJson,
            Instant createdAt
    ) {}

    public record CreateOrganizationRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Pattern(regexp = "^[a-z0-9-]+$") @Size(max = 100) String slug,
            @Size(max = 500) String description,
            String settingsJson
    ) {}

    public record UpdateOrganizationRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 500) String description,
            Boolean active,
            String settingsJson
    ) {}

    public record CreateUserRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank @Size(max = 150) String fullName,
            @Size(max = 120) String jobTitle,
            Long organizationId,
            @NotEmpty Set<String> roles
    ) {}

    public record UpdateUserRequest(
            @NotBlank @Size(max = 150) String fullName,
            @Size(max = 120) String jobTitle,
            Set<String> roles,
            Boolean active
    ) {}

    public record RoleDto(Long id, String name, String description) {}

    public record RetryPolicyDto(
            Long id,
            Long organizationId,
            String name,
            String description,
            int maxAttempts,
            long initialDelayMs,
            double backoffMultiplier,
            long maxDelayMs,
            String retryableErrors
    ) {}

    public record SaveRetryPolicyRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 400) String description,
            @Min(1) @Max(10) int maxAttempts,
            @Min(100) @Max(300000) long initialDelayMs,
            @DecimalMin("1.0") @DecimalMax("5.0") double backoffMultiplier,
            @Min(100) @Max(3600000) long maxDelayMs,
            @Size(max = 500) String retryableErrors
    ) {}
}
