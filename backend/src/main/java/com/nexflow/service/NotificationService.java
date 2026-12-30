package com.nexflow.service;

import com.nexflow.domain.entity.Notification;
import com.nexflow.domain.entity.Organization;
import com.nexflow.domain.entity.User;
import com.nexflow.domain.enums.NotificationSeverity;
import com.nexflow.domain.enums.NotificationType;
import com.nexflow.domain.enums.RoleName;
import com.nexflow.dto.ExecutionDtos.NotificationDto;
import com.nexflow.dto.PageResponse;
import com.nexflow.exception.ResourceNotFoundException;
import com.nexflow.repository.NotificationRepository;
import com.nexflow.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationService(NotificationRepository notificationRepository, UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void notifyUser(Organization org, User recipient, NotificationSeverity severity,
                           NotificationType type, String title, String message, String linkPath) {
        Notification n = new Notification();
        n.setOrganization(org);
        n.setRecipient(recipient);
        n.setSeverity(severity);
        n.setType(type);
        n.setTitle(title);
        n.setMessage(message);
        n.setLinkPath(linkPath);
        notificationRepository.save(n);
    }

    @Transactional
    public void notifyRoles(Organization org, List<RoleName> roles, NotificationSeverity severity,
                            NotificationType type, String title, String message, String linkPath) {
        List<User> recipients = userRepository.findActiveByOrgAndRoles(org.getId(), roles);
        for (User recipient : recipients) {
            notifyUser(org, recipient, severity, type, title, message, linkPath);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationDto> getForUser(Long userId, Pageable pageable) {
        Page<NotificationDto> page = notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId, pageable)
                .map(n -> new NotificationDto(
                        n.getId(), n.getSeverity(), n.getType(), n.getTitle(),
                        n.getMessage(), n.getLinkPath(), n.isRead(), n.getReadAt(), n.getCreatedAt()
                ));
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByRecipientIdAndReadFalse(userId);
    }

    @Transactional
    public void markRead(Long userId, Long notificationId) {
        Notification n = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!n.getRecipient().getId().equals(userId)) {
            throw new ResourceNotFoundException("Notification not found");
        }
        n.setRead(true);
        n.setReadAt(Instant.now());
        notificationRepository.save(n);
    }

    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.markAllRead(userId, Instant.now());
    }
}
