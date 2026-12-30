package com.nexflow.controller;

import com.nexflow.dto.ExecutionDtos.AuditLogDto;
import com.nexflow.dto.ExecutionDtos.NotificationDto;
import com.nexflow.dto.PageResponse;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import com.nexflow.service.AuditService;
import com.nexflow.service.NotificationService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class AuditNotificationController {

    private final AuditService auditService;
    private final NotificationService notificationService;

    public AuditNotificationController(AuditService auditService, NotificationService notificationService) {
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<PageResponse<AuditLogDto>> auditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        UserPrincipal actor = SecurityUtils.getCurrentUser();
        PageRequest pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("createdAt").descending());
        return ResponseEntity.ok(auditService.search(SecurityUtils.getScopedOrgId(actor), action, entityType, search, pageable));
    }

    @GetMapping("/notifications")
    public ResponseEntity<PageResponse<NotificationDto>> notifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(notificationService.getForUser(
                SecurityUtils.getCurrentUser().getId(),
                PageRequest.of(page, Math.min(size, 50))));
    }

    @GetMapping("/notifications/unread-count")
    public ResponseEntity<Map<String, Long>> unreadCount() {
        return ResponseEntity.ok(Map.of("count", notificationService.unreadCount(SecurityUtils.getCurrentUser().getId())));
    }

    @PatchMapping("/notifications/{id}/read")
    public ResponseEntity<Map<String, String>> markRead(@PathVariable Long id) {
        notificationService.markRead(SecurityUtils.getCurrentUser().getId(), id);
        return ResponseEntity.ok(Map.of("message", "Marked as read"));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<Map<String, String>> markAllRead() {
        notificationService.markAllRead(SecurityUtils.getCurrentUser().getId());
        return ResponseEntity.ok(Map.of("message", "All notifications marked as read"));
    }
}
