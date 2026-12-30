package com.gym.backend.repository;

import com.gym.backend.entity.Membership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    /** The membership currently in force, used when closing a cycle on renewal. */
    Optional<Membership> findFirstByMemberIdAndStatusOrderByExpiryDateDesc(
            UUID memberId, Membership.MembershipStatus status);

    long countByMemberId(UUID memberId);
}
