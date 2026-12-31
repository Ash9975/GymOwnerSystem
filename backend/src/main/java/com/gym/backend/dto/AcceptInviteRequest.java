package com.gym.backend.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * The password the owner chooses to activate the account. Minimum eight
 * characters, the same floor the first-run setup enforces; there is no
 * "confirm" field on the wire — the page checks it twice before sending.
 */
@Data
public class AcceptInviteRequest {

    @Size(min = 8, max = 72,
            message = "Password must be between 8 and 72 characters")
    private String password;
}
