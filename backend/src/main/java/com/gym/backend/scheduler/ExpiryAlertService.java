package com.gym.backend.scheduler;

import com.gym.backend.entity.Member;
import com.gym.backend.entity.WhatsAppMessageLog;
import com.gym.backend.integration.whatsapp.WhatsAppService;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.WhatsAppMessageLogRepository;
import com.gym.backend.util.GymTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Watches membership expiry and nudges both sides of the relationship.
 *
 * A member gets a WhatsApp when their month runs out; the owner gets a
 * separate alert listing who is about to lapse, because the owner is the one
 * who has to chase the renewal.
 *
 * <p>Deduplication matters more than the sending does: this runs every hour,
 * and without it a gym with 200 members would fire the same 200 messages 24
 * times a day. Each (member, offset) pair is sent at most once per expiry date
 * — the check below looks for an existing log of the same type addressed to
 * the same number before sending again.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ExpiryAlertService {

    /** Days before expiry at which the member is warned. */
    private static final int[] MEMBER_WARN_OFFSETS = {3, 1, 0};

    /** How far past expiry we still chase someone. */
    private static final int GRACE_DAYS = 7;

    private final MemberRepository memberRepository;
    private final WhatsAppMessageLogRepository messageLogRepository;
    private final WhatsAppService whatsAppService;
    private final GymRepository gymRepository;

    /**
     * Hourly sweep, at a minute chosen to avoid the top of the hour so it
     * doesn't collide with whatever else the deployment runs then.
     *
     * <p>Overridable rather than hardcoded so a deployment can move it — and
     * so the behaviour can be exercised on demand instead of waiting out an
     * hour to see whether a reminder actually went.
     */
    @Scheduled(cron = "${app.scheduling.expiry-alert-cron:0 17 * * * *}")
    @Transactional
    public void runSweep() {
        int sent = 0;

        for (Member member : activeMembers()) {
            if (member.getMembershipExpiryDate() == null) {
                continue;
            }

            // The gym's day, not the JVM's: "expires today" is a statement
            // about the gym's calendar, and the sweep covers every gym at
            // once (see GymTime).
            LocalDate today = GymTime.today(member.getGym());
            LocalDate expiry = member.getMembershipExpiryDate();
            long daysLeft = java.time.temporal.ChronoUnit.DAYS.between(today, expiry);

            // Already renewed or far in the future — nothing to say.
            if (daysLeft > MEMBER_WARN_OFFSETS[0] || daysLeft < -GRACE_DAYS) {
                continue;
            }

            int offset = daysLeft > 0 ? (int) daysLeft : 0;

            // Only warn at one of the chosen offsets, and only once per date.
            if (!isWarnOffset(offset, daysLeft)) {
                continue;
            }
            if (alreadySent(member, WhatsAppMessageLog.MessageType.EXPIRY_REMINDER, expiry, offset)) {
                continue;
            }

            try {
                whatsAppService.sendExpiryReminder(member, (int) daysLeft, false);
                sent++;
            } catch (Exception e) {
                log.warn("Member expiry alert failed for {}: {}", member.getFullName(), e.getMessage());
            }

            // The owner hears about it too — on the day-of and the day before,
            // not on every offset, so their phone isn't a car alarm.
            if ((daysLeft == 0 || daysLeft == 1)
                    && !alreadySent(member, WhatsAppMessageLog.MessageType.OWNER_ALERT, expiry, offset)) {
                try {
                    whatsAppService.sendExpiryReminder(member, (int) daysLeft, true);
                    sent++;
                } catch (Exception e) {
                    log.warn("Owner expiry alert failed for {}: {}", member.getFullName(), e.getMessage());
                }
            }
        }

        if (sent > 0) {
            log.info("Expiry sweep sent {} message(s)", sent);
        }
    }

    private boolean isWarnOffset(int offset, long daysLeft) {
        // Expired-but-in-grace members get one final chase, keyed to offset 0
        // so it doesn't repeat for the whole grace window.
        if (daysLeft <= 0) {
            return offset == 0;
        }
        for (int candidate : MEMBER_WARN_OFFSETS) {
            if (candidate == offset) {
                return true;
            }
        }
        return false;
    }

    private List<Member> activeMembers() {
        // All gyms: the scheduler runs on the deployment, not on one gym's
        // behalf, so it must not filter by a gym id it doesn't have.
        //
        // The window is two days wider at each end than the offsets actually
        // need, because which calendar day it is depends on the member's own
        // gym zone: the fetch has to reach someone whose local "today" is
        // ahead of or behind the JVM's. Loading a couple of extra rows costs
        // nothing — the precise per-member offset check still decides whether
        // anything is sent.
        LocalDate today = LocalDate.now();
        return memberRepository.findExpiringSoonAllGyms(
                today.minusDays(GRACE_DAYS + 2),
                today.plusDays(MEMBER_WARN_OFFSETS[0] + 2));
    }

    /**
     * True when the same message type already went to this number for this
     * expiry date at this offset.
     *
     * Keyed on expiry date + offset rather than the calendar day so a member
     * whose membership rolls forward doesn't inherit the old warning, a restart
     * mid-sweep doesn't re-send what it already sent, and each of the three
     * warning points still fires exactly once.
     */
    private boolean alreadySent(Member member, WhatsAppMessageLog.MessageType type,
                                LocalDate expiry, int offset) {
        String marker = "expiry:" + expiry + ":d" + offset;
        return messageLogRepository.findByMemberId(member.getId()).stream()
                .anyMatch(log -> log.getMessageType() == type
                        && log.getMetadata() != null
                        && log.getMetadata().contains(marker));
    }

    /** Exposed for the dashboard: members expiring inside the warning window. */
    public List<Member> expiringWithin(UUID gymId, int days) {
        LocalDate today = todayFor(gymId);
        return memberRepository.findExpiringSoon(gymId, today, today.plusDays(days));
    }

    /** Members past expiry still inside the grace window. */
    public List<Member> recentlyExpired(UUID gymId) {
        LocalDate today = todayFor(gymId);
        return memberRepository.findExpiringSoon(gymId, today.minusDays(GRACE_DAYS), today);
    }

    /** The gym's own today — same rule the dashboard and the sweep use. */
    private LocalDate todayFor(UUID gymId) {
        return GymTime.today(gymRepository.findById(gymId).orElse(null));
    }
}
