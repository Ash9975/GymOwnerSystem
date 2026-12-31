package com.gym.backend.service;

import com.gym.backend.dto.CreateMemberRequest;
import com.gym.backend.dto.MemberDTO;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Membership;
import com.gym.backend.entity.MembershipPlan;
import com.gym.backend.entity.Gym;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.MembershipPlanRepository;
import com.gym.backend.repository.MembershipRepository;
import com.gym.backend.repository.GymRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class MemberService {

    private final MemberRepository memberRepository;
    private final MembershipPlanRepository planRepository;
    private final MembershipRepository membershipRepository;
    private final GymRepository gymRepository;
    private final com.gym.backend.integration.whatsapp.WhatsAppService whatsAppService;

    public MemberDTO createMember(CreateMemberRequest request, UUID gymId, UUID ownerId) {
        // Validate plan exists, and that it is *this* gym's plan: a plan id
        // read off another gym's screen would attach their price list to our
        // member and record the wrong money.
        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("MembershipPlan", "id", request.getPlanId()));
        requireOwnPlan(plan, gymId);

        // Check for duplicate phone number
        if (memberRepository.findByPhoneNumberAndGymId(request.getPhoneNumber(), gymId).isPresent()) {
            throw new IllegalArgumentException("Member with this phone number already exists");
        }

        // Create member
        Member member = Member.builder()
                .fullName(request.getFullName())
                .phoneNumber(request.getPhoneNumber())
                .email(request.getEmail())
                .notes(request.getNotes())
                .membershipStartDate(request.getMembershipStartDate())
                .isActive(true)
                .registrationSource(Member.RegistrationSource.ONLINE)
                .gym(gymRepository.findById(gymId).orElseThrow(() ->
                        new ResourceNotFoundException("Gym", "id", gymId)))
                .plan(plan)
                .build();

        // Set membership expiry based on plan duration
        LocalDate expiryDate = request.getMembershipStartDate().plusMonths(plan.getDurationMonths());
        member.setMembershipExpiryDate(expiryDate);
        member.setMembershipAmount(plan.getBasePrice());

        // Create membership record
        Membership membership = Membership.builder()
                .member(member)
                .plan(plan)
                .startDate(request.getMembershipStartDate())
                .expiryDate(expiryDate)
                .amount(plan.getBasePrice())
                .status(Membership.MembershipStatus.ACTIVE)
                .gym(gymRepository.findById(gymId).orElseThrow(() ->
                        new ResourceNotFoundException("Gym", "id", gymId)))
                .build();

        member = memberRepository.save(member);
        membershipRepository.save(membership);

        return MemberDTO.fromEntity(member);
    }

    public Page<MemberDTO> searchMembers(UUID gymId, String search, Pageable pageable) {
        // The query builds its LIKE pattern with CONCAT, and PostgreSQL's
        // CONCAT returns NULL if any argument is NULL — so an absent search
        // term would make every row fail the LIKE and the owner would see an
        // empty member list. An empty string produces '%%', which matches.
        Page<Member> members = memberRepository.searchMembers(gymId, search == null ? "" : search, pageable);
        return members.map(MemberDTO::fromEntity);
    }

    public MemberDTO getMemberById(UUID id, UUID gymId) {
        Member member = memberRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Member", "id", id));

        if (!member.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this member");
        }

        return MemberDTO.fromEntity(member);
    }

    public MemberDTO updateMember(UUID id, CreateMemberRequest request, UUID gymId) {
        Member member = memberRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Member", "id", id));

        if (!member.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this member");
        }

        member.setFullName(request.getFullName());
        member.setPhoneNumber(request.getPhoneNumber());
        member.setEmail(request.getEmail());
        member.setNotes(request.getNotes());

        // Update plan if changed
        if (!request.getPlanId().equals(member.getPlan().getId())) {
            MembershipPlan plan = planRepository.findById(request.getPlanId())
                    .orElseThrow(() -> new ResourceNotFoundException("MembershipPlan", "id", request.getPlanId()));
            requireOwnPlan(plan, gymId);
            member.setPlan(plan);

            // Update membership expiry
            LocalDate newExpiryDate = request.getMembershipStartDate().plusMonths(plan.getDurationMonths());
            member.setMembershipExpiryDate(newExpiryDate);
            member.setMembershipAmount(plan.getBasePrice());
        } else {
            member.setMembershipStartDate(request.getMembershipStartDate());
        }

        return MemberDTO.fromEntity(member);
    }

    public void deleteMember(UUID id, UUID gymId) {
        Member member = memberRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Member", "id", id));

        if (!member.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this member");
        }

        member.setIsActive(false);
    }

    /**
     * The plan must belong to the caller's gym — unconditionally, including
     * when the plan row has no gym of its own (a plan outside any gym is not
     * this gym's plan either). Answered as "not found" rather than "forbidden"
     * so a stranger probing plan ids cannot tell one from the other.
     */
    private void requireOwnPlan(MembershipPlan plan, UUID gymId) {
        if (plan.getGym() == null || !plan.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this plan");
        }
    }

    public void sendWhatsappWelcome(UUID memberId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member", "id", memberId));

        // Best-effort by design: a welcome message that throws must not roll
        // back whatever the caller was doing.
        try {
            whatsAppService.sendWelcomeMessage(member);
        } catch (Exception e) {
            log.warn("Welcome message failed for member {}: {}", memberId, e.getMessage());
        }
    }
}