package com.gym.backend.repository;

import com.gym.backend.entity.OwnerInvite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OwnerInviteRepository extends JpaRepository<OwnerInvite, UUID> {

    /** The only way a token is ever looked up: hashed, never in the clear. */
    Optional<OwnerInvite> findByTokenHash(String tokenHash);

    /** Every invite, newest first — the admin's list. */
    List<OwnerInvite> findAllByOrderByCreatedAtDesc();

    /** All invites ever issued to one owner, newest first. */
    List<OwnerInvite> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    /**
     * Is a live invite out for this owner? Used to reject a duplicate email
     * with a message that says what to do about it, rather than silently
     * issuing a second token for the same account.
     */
    long countByOwnerIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfter(
            UUID ownerId, LocalDateTime now);
}
