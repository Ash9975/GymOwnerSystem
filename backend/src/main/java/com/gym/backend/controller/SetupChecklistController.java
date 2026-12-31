package com.gym.backend.controller;

import com.gym.backend.dto.SetupChecklistDTO;
import com.gym.backend.security.UserDetailsImpl;
import com.gym.backend.service.SetupChecklistService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a new gym still needs, for the setup checklist. Any signed-in session
 * may read it — it is this owner's own gym's four booleans, nothing about
 * anyone else — and it is what the sign-in screen consults to decide whether
 * a fresh owner goes to the checklist or straight to the dashboard.
 */
@RestController
@RequestMapping("/api/setup")
@RequiredArgsConstructor
@Slf4j
public class SetupChecklistController {

    private final SetupChecklistService checklistService;

    @GetMapping("/checklist")
    public ResponseEntity<SetupChecklistDTO> checklist(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {

        return ResponseEntity.ok(
                checklistService.checklist(userDetails.getId(), userDetails.getGymId()));
    }
}
