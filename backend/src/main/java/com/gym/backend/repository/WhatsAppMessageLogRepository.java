package com.gym.backend.repository;

import com.gym.backend.entity.WhatsAppMessageLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface WhatsAppMessageLogRepository extends JpaRepository<WhatsAppMessageLog, UUID> {

    List<WhatsAppMessageLog> findByMemberId(UUID memberId);

    List<WhatsAppMessageLog> findByRecipientPhone(String phoneNumber);

    List<WhatsAppMessageLog> findByStatus(WhatsAppMessageLog.MessageStatus status);

    List<WhatsAppMessageLog> findByMessageType(WhatsAppMessageLog.MessageType type);
}