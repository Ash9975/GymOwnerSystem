package com.gym.backend.repository;

import com.gym.backend.entity.MembershipPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface MembershipPlanRepository extends JpaRepository<MembershipPlan, UUID> {

    List<MembershipPlan> findByGymIdAndIsActiveTrue(UUID gymId);

    List<MembershipPlan> findByGymId(UUID gymId);

    /** How many plans a gym has at all — 0 is what "never set up yet" means. */
    long countByGymId(UUID gymId);

    @Query("SELECT p FROM MembershipPlan p WHERE p.gym.id = :gymId AND p.name = :name")
    MembershipPlan findByNameAndGymId(@Param("gymId") UUID gymId, @Param("name") String name);
}