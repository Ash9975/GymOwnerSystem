package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

/**
 * What the public setup page shows before the owner types a password: whose
 * invite this is and which gym it opens. Deliberately everything and nothing
 * else — a token that does not resolve answers with a generic error and
 * never confirms whether an account exists.
 */
@Data
@Builder
public class InvitePreviewDTO {
    private String email;
    private String gymName;
}
