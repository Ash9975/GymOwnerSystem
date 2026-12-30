package com.gym.backend.service;

import com.gym.backend.entity.AuditLog;
import com.gym.backend.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Writes the paper trail: who did what, to which row, when — and which gym
 * it happened to (V13), so a future read path can be scoped instead of
 * starting from "the newest 50 rows in the table".
 *
 * <p>Deliberately best-effort. An audit write must never take down the thing
 * being audited — a member's payment failing because the audit table was
 * locked would be a far worse outcome than one missing line of history, so a
 * failure here is logged and swallowed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    /** Record an action against an entity, attributed to a user or SYSTEM. */
    public void record(String action, String entityType, Object entityId,
                       String details, String recordedBy) {
        record(action, entityType, entityId, details, recordedBy, null, null, null);
    }

    /** As above, with the request's ip and user agent. */
    public void record(String action, String entityType, Object entityId,
                       String details, String recordedBy,
                       String ipAddress, String userAgent) {
        record(action, entityType, entityId, details, recordedBy, ipAddress, userAgent, null);
    }

    /** As above, attributed to a gym. */
    public void record(String action, String entityType, Object entityId,
                       String details, String recordedBy, UUID gymId) {
        record(action, entityType, entityId, details, recordedBy, null, null, gymId);
    }

    public void record(String action, String entityType, Object entityId,
                       String details, String recordedBy,
                       String ipAddress, String userAgent, UUID gymId) {
        try {
            auditLogRepository.save(AuditLog.builder()
                    .action(action)
                    .entityType(entityType)
                    .entityId(entityId != null ? entityId.toString() : null)
                    .details(details)
                    .recordedBy(recordedBy != null ? recordedBy : "SYSTEM")
                    .ipAddress(ipAddress)
                    .userAgent(userAgent)
                    .gymId(gymId)
                    .build());
        } catch (Exception e) {
            log.warn("Could not write audit log for {} {}: {}",
                    action, entityId, e.getMessage());
        }
    }

    /** Convenience for the common "something happened to this member" case. */
    public void recordMember(String action, UUID memberId, String details, String recordedBy) {
        record(action, "MEMBER", memberId, details, recordedBy, (UUID) null);
    }

    /** As above, attributed to the member's gym. */
    public void recordMember(String action, UUID memberId, String details,
                             String recordedBy, UUID gymId) {
        record(action, "MEMBER", memberId, details, recordedBy, gymId);
    }
}
