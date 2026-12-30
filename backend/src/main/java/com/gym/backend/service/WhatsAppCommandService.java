package com.gym.backend.service;

import com.gym.backend.dto.DashboardStatsDTO;
import com.gym.backend.dto.RenewMembershipRequest;
import com.gym.backend.dto.RenewMembershipResponse;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Owner;
import com.gym.backend.integration.whatsapp.WhatsAppService;
import com.gym.backend.integration.whatsapp.provider.MetaWhatsAppProvider;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.OwnerRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.util.GymTime;
import com.gym.backend.util.Money;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The owner's WhatsApp command desk: whatever the owner texts the gym's
 * number, the answer comes from their own gym's real data.
 *
 * <p>Every number here is the same number the dashboard shows — report and
 * due today read the same repositories the dashboard does, and paid runs
 * the same {@link MembershipRenewalService} the owner button uses, so a
 * payment taken over WhatsApp produces identical rows: payment, audit
 * entry, extended membership, member confirmation.
 *
 * <p>Scope is the owner's gym, resolved from the sender's phone number.
 * An unknown sender gets silence (no reply, nothing logged against a
 * member) — answering them would confirm the number is live and leak that
 * this is a gym's automation line.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WhatsAppCommandService {

    /**
     * Lower bound for "any expiry up to today". The repository query needs
     * both ends of a window; 1970 is simply "no lower bound" — real
     * memberships are never that old.
     */
    private static final LocalDate NO_LOWER_BOUND = LocalDate.of(1970, 1, 1);

    /** Longest member list the chat will print before truncating. */
    private static final int MAX_LISTED = 15;

    private final OwnerRepository ownerRepository;
    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final DashboardService dashboardService;
    private final MembershipRenewalService renewalService;
    private final WhatsAppService whatsAppService;

    /** Route one inbound text from an owner and send the reply. */
    public void handle(String from, String text) {
        Owner owner = resolveOwner(from);
        if (owner == null) {
            log.warn("Ignoring WhatsApp message from unauthorized number {}", from);
            return;
        }
        if (owner.getGym() == null) {
            send(from, "This owner account has no gym configured, so I can't look anything up. "
                    + "Finish the dashboard setup and try again.", null);
            return;
        }

        String reply;
        try {
            reply = compose(owner, text);
        } catch (Exception e) {
            // One broken command must not take the webhook down: the owner
            // gets a sentence they can act on, the stack trace goes to the log.
            log.error("Command '{}' from owner {} failed", text, owner.getId(), e);
            reply = "Sorry — that failed on our side. Nothing was recorded. "
                    + "Try again, or use the dashboard.";
        }
        send(from, reply, owner.getGym().getId());
    }

    /** The reply, logged against the gym that asked for it (V13). */
    private void send(String from, String reply, UUID gymId) {
        whatsAppService.sendMessage(from, reply,
                com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE,
                gymId);
    }

    /** Pure-ish routing: what to reply to this text. */
    private String compose(Owner owner, String rawText) {
        String text = rawText == null ? "" : rawText.trim().replaceAll("\\s+", " ");
        String lower = text.toLowerCase(Locale.ROOT);
        UUID gymId = owner.getGym().getId();
        ZoneId zone = GymTime.zone(owner.getGym());

        if (lower.equals("report")) {
            return report(gymId, zone);
        }
        if (lower.equals("due today")) {
            return dueToday(gymId, zone);
        }
        if (lower.equals("help")) {
            return help();
        }
        if (lower.equals("paid") || lower.startsWith("paid ")) {
            return paid(owner, text.substring("paid".length()).trim());
        }
        // Unknown text — including confirmations the old flow used to expect
        // ("yes", "cancel") and anything a member might send by mistake.
        return "I didn't understand that.\n\n" + help();
    }

    /**
     * report — the dashboard's headline numbers, in the chat.
     *
     * <p>Same zone and same day bounds as the dashboard, so the tile and the
     * text can never disagree about what "today" means.
     */
    private String report(UUID gymId, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        LocalDateTime[] day = dashboardService.dayRange(gymId);
        DashboardStatsDTO stats = dashboardService.getDashboardStats(gymId);
        BigDecimal todayCollected = paymentRepository.sumCompletedPaymentsByDateRange(
                gymId, day[0], day[1]);
        long expiringThisWeek = memberRepository
                .findExpiringSoon(gymId, today, today.plusDays(7)).size();

        return "REPORT — " + today + "\n\n"
                + "Collected today: ₹" + Money.display(todayCollected) + "\n"
                + "Collected this month: ₹" + Money.display(stats.getMonthlyRevenue()) + "\n\n"
                + "Active members: " + stats.getTotalActiveMembers() + "\n"
                + "Expiring this week: " + expiringThisWeek + "\n"
                + "Pending fees: ₹" + Money.display(stats.getTotalPendingAmount())
                + " (" + stats.getMembersWithPendingFees() + " members)";
    }

    /** due today — everyone whose membership runs out today (or already did). */
    private String dueToday(UUID gymId, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        List<Member> due = memberRepository.findExpiringSoon(gymId, NO_LOWER_BOUND, today)
                .stream()
                .sorted(Comparator.comparing(Member::getMembershipExpiryDate))
                .toList();

        if (due.isEmpty()) {
            return "Nobody is due today — every active membership runs past " + today + ".";
        }

        StringBuilder out = new StringBuilder()
                .append("DUE TODAY (").append(due.size()).append(")\n");
        for (Member m : due.subList(0, Math.min(due.size(), MAX_LISTED))) {
            LocalDate expiry = m.getMembershipExpiryDate();
            out.append("\n- ").append(m.getFullName());
            if (expiry != null && expiry.isBefore(today)) {
                out.append(" — expired ").append(expiry);
            } else {
                out.append(" — expires today");
            }
            out.append(" — ₹").append(Money.display(m.getMembershipAmount()));
        }
        if (due.size() > MAX_LISTED) {
            out.append("\n\n…and ").append(due.size() - MAX_LISTED)
                    .append(" more — see the dashboard.");
        }
        return out.toString();
    }

    /**
     * paid <member name> — take the cash and roll the membership forward.
     *
     * <p>One match renews immediately (the spec's flow: find, record,
     * confirm); several matches list options and wait for the full name —
     * no conversation state, so a restart can never lose a half-finished
     * confirmation. The renewal itself is the dashboard's own service, so
     * the payment row, audit entry and member WhatsApp confirmation are
     * identical to an owner tapping "renew".
     */
    private String paid(Owner owner, String name) {
        if (name.isEmpty()) {
            return "Usage: paid <member name>\nExample: paid Priya Nair";
        }

        String needle = name.toLowerCase(Locale.ROOT);
        // All of the gym's active members, filtered here rather than in SQL:
        // the dashboard's search uses case-sensitive LIKE, and an owner typing
        // "VIPIN" must find "vipin" just as the dashboard's filter box would
        // not be expected to.
        List<Member> matches = memberRepository
                .findByGymIdAndIsActiveTrue(owner.getGym().getId())
                .stream()
                .filter(m -> m.getFullName() != null
                        && m.getFullName().toLowerCase(Locale.ROOT).contains(needle))
                .limit(4)
                .toList();

        if (matches.isEmpty()) {
            return "No active member found named \"" + name + "\". "
                    + "Check the spelling, or reply: help";
        }

        if (matches.size() > 1) {
            StringBuilder out = new StringBuilder("Several members match — which one?\n");
            for (int i = 0; i < matches.size(); i++) {
                out.append("\n").append(i + 1).append(". ")
                        .append(matches.get(i).getFullName())
                        .append(" — ₹")
                        .append(Money.display(matches.get(i).getMembershipAmount()));
            }
            out.append("\n\nReply with: paid <full name>");
            return out.toString();
        }

        Member member = matches.get(0);
        RenewMembershipRequest request = new RenewMembershipRequest();
        request.setMemberId(member.getId());
        request.setPaymentMethod("CASH");
        request.setNotes("Recorded from WhatsApp by the owner");

        RenewMembershipResponse response = renewalService.renew(
                request, owner.getGym().getId(), owner.getId());

        String confirmNote = "SKIPPED".equals(response.getWhatsappStatus())
                ? "member confirmation queued"
                : "member confirmation " + response.getWhatsappStatus().toLowerCase(Locale.ROOT);
        return "PAID — recorded\n\n"
                + member.getFullName() + "\n"
                + "₹" + Money.display(response.getAmount()) + " via CASH\n"
                + "New expiry: " + response.getNewExpiryDate() + "\n"
                + confirmNote;
    }

    private String help() {
        return "COMMANDS\n\n"
                + "report — collected today & this month, active members\n"
                + "due today — memberships ending today\n"
                + "paid <member name> — record a cash payment, extend the membership\n"
                + "help — this message";
    }

    /** Digits-only comparison that tolerates an optional country code. */
    private static boolean sameNumber(String a, String b) {
        String x = MetaWhatsAppProvider.normalize(a);
        String y = MetaWhatsAppProvider.normalize(b);
        if (x.isEmpty() || y.isEmpty()) {
            return false;
        }
        if (x.equals(y)) {
            return true;
        }
        // Owner rows often store "9876543210" while Meta sends "919876543210".
        // Suffix matching only with both sides long enough to be real numbers,
        // so "1234" never matches "911234".
        return x.length() >= 10 && y.length() >= 10
                && (x.endsWith(y) || y.endsWith(x));
    }

    /**
     * The sender, or null when they are not an owner.
     *
     * <p>Matched against the owners table only, any formatting. There is no
     * configured-number fallback: one number mapping to "whichever owner
     * happens to be the only one" is exactly the ambiguity multi-gym installs
     * cannot afford, and an owner row with no phone cannot recognise itself
     * either way.
     */
    private Owner resolveOwner(String from) {
        if (from == null || from.isBlank()) {
            return null;
        }
        for (Owner owner : ownerRepository.findAll()) {
            if (sameNumber(owner.getPhoneNumber(), from)) {
                return owner;
            }
        }
        return null;
    }
}
