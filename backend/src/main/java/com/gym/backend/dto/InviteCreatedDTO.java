package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

/**
 * The one response that carries the setup link. Shown once on the admin's
 * screen with a copy button and then gone: the token is not stored in the
 * clear anywhere, so this is the only time anyone will see it.
 */
@Data
@Builder
public class InviteCreatedDTO {
    private InviteDTO invite;
    /** {@code <public base url>/activate/<token>} — hand this to the owner. */
    private String setupUrl;
}
