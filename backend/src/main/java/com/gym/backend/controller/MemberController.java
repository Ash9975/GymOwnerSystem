package com.gym.backend.controller;

import com.gym.backend.dto.CreateMemberRequest;
import com.gym.backend.dto.MemberDTO;
import com.gym.backend.service.MemberService;
import com.gym.backend.security.UserDetailsImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @PostMapping
    public ResponseEntity<MemberDTO> createMember(
            @Valid @RequestBody CreateMemberRequest request,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        MemberDTO member = memberService.createMember(request, userDetails.getGymId(), userDetails.getId());
        return ResponseEntity.ok(member);
    }

    @GetMapping
    public ResponseEntity<Page<MemberDTO>> searchMembers(
            @RequestParam(required = false) String search,
            @PageableDefault Pageable pageable,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        Page<MemberDTO> members = memberService.searchMembers(userDetails.getGymId(), search, pageable);
        return ResponseEntity.ok(members);
    }

    @GetMapping("/{id}")
    public ResponseEntity<MemberDTO> getMember(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        MemberDTO member = memberService.getMemberById(id, userDetails.getGymId());
        return ResponseEntity.ok(member);
    }

    @PutMapping("/{id}")
    public ResponseEntity<MemberDTO> updateMember(
            @PathVariable UUID id,
            @Valid @RequestBody CreateMemberRequest request,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        MemberDTO member = memberService.updateMember(id, request, userDetails.getGymId());
        return ResponseEntity.ok(member);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteMember(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        memberService.deleteMember(id, userDetails.getGymId());
        return ResponseEntity.noContent().build();
    }
}