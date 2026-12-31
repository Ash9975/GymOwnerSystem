package com.gym.backend.util;

import com.gym.backend.entity.Gym;
import lombok.extern.slf4j.Slf4j;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Which calendar day it is for a gym.
 *
 * <p>"Collected today", "expires today" and "new this month" are statements
 * about a gym's day, not the JVM's: a deployment running in UTC would call
 * yesterday's collection today's for half of an Indian day. gyms.timezone
 * exists for exactly this, with Asia/Kolkata as the default and as the
 * fallback for a gym that has none or has one that will not parse — an
 * unparseable zone must not take the dashboard down.
 */
@Slf4j
public final class GymTime {

    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Kolkata");

    private GymTime() {
    }

    public static ZoneId zone(Gym gym) {
        if (gym == null || gym.getTimezone() == null || gym.getTimezone().isBlank()) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(gym.getTimezone());
        } catch (DateTimeException e) {
            log.warn("Gym {} has an unusable timezone '{}', falling back to {}",
                    gym.getId(), gym.getTimezone(), DEFAULT_ZONE);
            return DEFAULT_ZONE;
        }
    }

    /** Today's date in the gym's zone. */
    public static LocalDate today(Gym gym) {
        return LocalDate.now(zone(gym));
    }
}
