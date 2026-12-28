package com.gym.backend.repository;

import com.gym.backend.entity.PublicRegistrationRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PublicRegistrationRequestRepository extends JpaRepository<PublicRegistrationRequest, UUID> {

    List<PublicRegistrationRequest> findByStatusAndGymId(PublicRegistrationRequest.RegistrationStatus status, UUID gymId);

    List<PublicRegistrationRequest> findByQrCodeToken(String qrCodeToken);

    List<PublicRegistrationRequest> findByPhoneNumber(String phoneNumber);

    /**
     * Binds an incoming Razorpay webhook to the join request whose order it
     * settles — the browser-side confirmation may never have arrived.
     */
    Optional<PublicRegistrationRequest> findByRazorpayOrderId(String razorpayOrderId);
}