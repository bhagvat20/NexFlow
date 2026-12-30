package com.nexflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexflow.domain.entity.AuditLog;
import com.nexflow.domain.entity.Organization;
import com.nexflow.dto.ExecutionDtos.AuditLogDto;
import com.nexflow.dto.PageResponse;
import com.nexflow.repository.AuditLogRepository;
import com.nexflow.security.UserPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(Organization org, Long actorUserId, String actorEmail,
                       String action, String entityType, String entityId,
                       String summary, Object before, Object after, String ipAddress) {
        AuditLog log = new AuditLog();
        log.setOrganization(org);
        log.setActorUserId(actorUserId);
        log.setActorEmail(actorEmail);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setSummary(summary);
        log.setBeforeJson(toJson(before));
        log.setAfterJson(toJson(after));
        log.setIpAddress(ipAddress);
        auditLogRepository.save(log);
    }

    @Transactional
    public void recordForActor(Organization org, UserPrincipal actor,
                               String action, String entityType, String entityId,
                               String summary, Object before, Object after) {
        record(org, actor != null ? actor.getId() : null,
                actor != null ? actor.getEmail() : "system@nexflow.io",
                action, entityType, entityId, summary, before, after, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogDto> search(Long orgId, String action, String entityType, String search, Pageable pageable) {
        String cleanAction = (action == null || action.isBlank()) ? null : action;
        String cleanEntity = (entityType == null || entityType.isBlank()) ? null : entityType;
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        Page<AuditLogDto> page = auditLogRepository.searchAuditLogs(orgId, cleanAction, cleanEntity, cleanSearch, pageable)
                .map(a -> new AuditLogDto(
                        a.getId(),
                        a.getOrganization() != null ? a.getOrganization().getId() : null,
                        a.getActorUserId(),
                        a.getActorEmail(),
                        a.getAction(),
                        a.getEntityType(),
                        a.getEntityId(),
                        a.getSummary(),
                        a.getBeforeJson(),
                        a.getAfterJson(),
                        a.getIpAddress(),
                        a.getCreatedAt()
                ));
        return PageResponse.from(page);
    }

    private String toJson(Object value) {
        if (value == null) return null;
        if (value instanceof String s) return s;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }
}
