package com.gym.backend.repository;

import com.gym.backend.entity.WhatsAppMessageLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface WhatsAppMessageLogRepository extends JpaRepository<WhatsAppMessageLog, UUID> {

    /**
     * Everything sent to one member — the expiry sweep reads it to decide
     * whether it already warned this person about this expiry date.
     *
     * Scoped by member rather than by gym on purpose: the caller is the
     * sweep, which runs across every gym and resolves the gym from the row.
     */
    List<WhatsAppMessageLog> findByMemberId(UUID memberId);
}
