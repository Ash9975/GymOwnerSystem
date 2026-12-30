package com.gym.backend.repository;

import com.gym.backend.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Write-only. Nothing in the application reads the audit trail back yet, so
 * there are deliberately no finders here: an unscoped finder is one future
 * {@code save()} call away from becoming an IDOR. When a read path is built
 * it should start from gym_id (V13), not from "the newest 50 rows".
 */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
}
