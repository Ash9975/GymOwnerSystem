package com.gym.backend.repository;

import com.gym.backend.entity.PublicRegistrationRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PublicRegistrationRequestRepository extends JpaRepository<PublicRegistrationRequest, UUID> {

    /** The owner's pending queue: always filtered by gym, never global. */
    List<PublicRegistrationRequest> findByStatusAndGymId(PublicRegistrationRequest.RegistrationStatus status, UUID gymId);

    /**
     * Binds an incoming Razorpay webhook to the join request whose order it
     * settles — the browser-side confirmation may never have arrived.
     */
    Optional<PublicRegistrationRequest> findByRazorpayOrderId(String razorpayOrderId);
}
