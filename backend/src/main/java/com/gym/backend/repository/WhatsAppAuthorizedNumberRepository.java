package com.gym.backend.repository;

import com.gym.backend.entity.WhatsAppAuthorizedNumber;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WhatsAppAuthorizedNumberRepository extends JpaRepository<WhatsAppAuthorizedNumber, UUID> {

    Optional<WhatsAppAuthorizedNumber> findByPhoneNumber(String phoneNumber);

    List<WhatsAppAuthorizedNumber> findByIsActiveTrue();

    List<WhatsAppAuthorizedNumber> findByIsOwnerTrue();
}
