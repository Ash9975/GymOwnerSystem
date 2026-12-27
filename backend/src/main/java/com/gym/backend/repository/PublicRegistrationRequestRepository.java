package com.gym.backend.repository;

import com.gym.backend.entity.PublicRegistrationRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PublicRegistrationRequestRepository extends JpaRepository<PublicRegistrationRequest, UUID> {

    List<PublicRegistrationRequest> findByStatusAndGymId(PublicRegistrationRequest.RegistrationStatus status, UUID gymId);

    List<PublicRegistrationRequest> findByQrCodeToken(String qrCodeToken);

    List<PublicRegistrationRequest> findByPhoneNumber(String phoneNumber);
}