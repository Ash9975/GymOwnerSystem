package com.gym.backend.repository;

import com.gym.backend.entity.Owner;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OwnerRepository extends JpaRepository<Owner, UUID> {

    /** Login identity — globally unique, so one gym per login email. */
    Optional<Owner> findByEmail(String email);

    /**
     * The WhatsApp number on an account. Also globally unique: an invite for
     * a number that already belongs to someone is rejected rather than
     * quietly pointing two gyms at one phone.
     */
    Optional<Owner> findByPhoneNumber(String phoneNumber);

    /**
     * Every owner of one gym. Used to address a gym's own WhatsApp: the
     * expiry alert goes to this gym's owner, never to a number read from
     * configuration.
     */
    List<Owner> findByGymId(UUID gymId);
}
