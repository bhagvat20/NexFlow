package com.nexflow.service;

import com.nexflow.domain.entity.RefreshToken;
import com.nexflow.domain.entity.User;
import com.nexflow.dto.AuthDtos.*;
import com.nexflow.exception.ApiException;
import com.nexflow.exception.ResourceNotFoundException;
import com.nexflow.repository.RefreshTokenRepository;
import com.nexflow.repository.UserRepository;
import com.nexflow.security.JwtService;
import com.nexflow.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public AuthService(AuthenticationManager authenticationManager,
                       UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       JwtService jwtService,
                       PasswordEncoder passwordEncoder,
                       AuditService auditService) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional
    public TokenResponse login(LoginRequest request, String ipAddress) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email().trim().toLowerCase(), request.password()));
        UserPrincipal principal = (UserPrincipal) auth.getPrincipal();

        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        String accessToken = jwtService.generateAccessToken(principal);
        String rawRefresh = issueRefreshToken(user);

        auditService.record(user.getOrganization(), user.getId(), user.getEmail(),
                "AUTH_LOGIN", "USER", String.valueOf(user.getId()),
                "User signed in successfully", null, null, ipAddress);

        return new TokenResponse(accessToken, rawRefresh, "Bearer", jwtService.getAccessExpirationMs(), toSummary(user));
    }

    @Transactional
    public TokenResponse refresh(RefreshRequest request) {
        String hash = jwtService.hashToken(request.refreshToken());
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Invalid refresh token"));

        if (stored.isRevoked() || stored.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "EXPIRED_REFRESH_TOKEN", "Refresh token is expired or revoked");
        }

        User user = stored.getUser();
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Account is deactivated");
        }

        // Rotate refresh token
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        UserPrincipal principal = new UserPrincipal(user);
        String newAccess = jwtService.generateAccessToken(principal);
        String newRefresh = issueRefreshToken(user);

        return new TokenResponse(newAccess, newRefresh, "Bearer", jwtService.getAccessExpirationMs(), toSummary(user));
    }

    @Transactional
    public void logout(LogoutRequest request, UserPrincipal currentUser) {
        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            String hash = jwtService.hashToken(request.refreshToken());
            refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
                rt.setRevoked(true);
                refreshTokenRepository.save(rt);
            });
        }
        if (currentUser != null) {
            refreshTokenRepository.revokeAllForUser(currentUser.getId());
        }
    }

    @Transactional(readOnly = true)
    public UserSummaryDto getMe(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return toSummary(user);
    }

    @Transactional
    public UserSummaryDto updateProfile(UserPrincipal principal, UpdateProfileRequest request) {
        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setFullName(request.fullName().trim());
        user.setJobTitle(request.jobTitle() != null ? request.jobTitle().trim() : null);
        userRepository.save(user);
        auditService.recordForActor(user.getOrganization(), principal,
                "PROFILE_UPDATED", "USER", String.valueOf(user.getId()),
                "Updated own profile details", null, null);
        return toSummary(user);
    }

    @Transactional
    public void changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WRONG_PASSWORD", "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenRepository.revokeAllForUser(user.getId());
        auditService.recordForActor(user.getOrganization(), principal,
                "PASSWORD_CHANGED", "USER", String.valueOf(user.getId()),
                "Changed account password and revoked active refresh tokens", null, null);
    }

    private String issueRefreshToken(User user) {
        String raw = jwtService.generateOpaqueRefreshToken();
        RefreshToken rt = new RefreshToken();
        rt.setUser(user);
        rt.setTokenHash(jwtService.hashToken(raw));
        rt.setExpiresAt(Instant.now().plusMillis(jwtService.getRefreshExpirationMs()));
        refreshTokenRepository.save(rt);
        return raw;
    }

    public static UserSummaryDto toSummary(User user) {
        return new UserSummaryDto(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getJobTitle(),
                user.getOrganization().getId(),
                user.getOrganization().getName(),
                user.isActive(),
                user.getRoles().stream().map(r -> r.getName().name()).collect(Collectors.toSet()),
                user.getLastLoginAt(),
                user.getCreatedAt()
        );
    }
}
