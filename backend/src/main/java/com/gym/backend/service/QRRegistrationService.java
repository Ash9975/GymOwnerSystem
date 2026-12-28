package com.gym.backend.service;

import com.gym.backend.dto.PublicRegistrationRequestDTO;
import com.gym.backend.dto.PublicRegistrationResponseDTO;
import com.gym.backend.dto.MembershipPlanDTO;
import com.gym.backend.entity.Gym;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Membership;
import com.gym.backend.entity.MembershipPlan;
import com.gym.backend.entity.Payment;
import com.gym.backend.entity.PublicRegistrationRequest;
import com.gym.backend.entity.WhatsAppMessageLog;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.integration.whatsapp.WhatsAppService;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.MembershipPlanRepository;
import com.gym.backend.repository.MembershipRepository;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.repository.PublicRegistrationRequestRepository;
import com.gym.backend.repository.WhatsAppMessageLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class QRRegistrationService {

    private final PublicRegistrationRequestRepository registrationRepository;
    private final GymRepository gymRepository;
    private final MembershipPlanRepository planRepository;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final PaymentRepository paymentRepository;
    private final WhatsAppService whatsAppService;
    private final WhatsAppMessageLogRepository messageLogRepository;

    /** Origin the printed QR points at — see getRegistrationUrl. */
    @org.springframework.beans.factory.annotation.Value("${app.public-base-url:http://localhost:5173}")
    private String publicBaseUrl;

    /** Plans shown to a visitor on the QR landing page. Only active plans, newest price first. */
    public List<MembershipPlanDTO> getPublicPlans(UUID gymId) {
        return planRepository.findByGymIdAndIsActiveTrue(gymId).stream()
                .map(MembershipPlanDTO::fromEntity)
                .toList();
    }

    public PublicRegistrationResponseDTO createRegistrationRequest(PublicRegistrationRequestDTO request, String ipAddress) {
        // Reject before anything is written: a bad number would otherwise be
        // stored, welcomed on WhatsApp and only fail later at the unique
        // constraint or the send.
        String phone = normalizePhone(request.getPhoneNumber());

        // Validate plan exists
        MembershipPlan plan = planRepository.findById(request.getSelectedPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("MembershipPlan", "id", request.getSelectedPlanId()));

        // Resolve the gym from the QR token first, falling back to an explicit id.
        Gym gym = resolveGym(request.getGymId());

        // The plan must belong to that gym — otherwise a visitor could post a
        // plan id from a different gym and poison the join request.
        if (plan.getGym() != null && gym != null && !plan.getGym().getId().equals(gym.getId())) {
            throw new BadRequestException("Selected plan does not belong to this gym");
        }

        // Same phone + same gym = someone who already trains here. Prompt them
        // to renew rather than writing a second member — the members table
        // forbids that anyway, and the visitor would only see a 500.
        if (gym != null) {
            Member existing = findExistingMember(gym.getId(), phone);
            if (existing != null) {
                log.info("Duplicate QR scan for gym {} -> member {} already exists, prompting renewal",
                        gym.getId(), existing.getId());
                return renewalPrompt(existing, gym);
            }
        }

        LocalDate today = LocalDate.now();
        LocalDate expiry = today.plusMonths(plan.getDurationMonths());
        BigDecimal amount = plan.getBasePrice() != null ? plan.getBasePrice() : BigDecimal.ZERO;

        // The member exists from the moment the form is submitted — pending
        // payment, but real: it shows on the dashboard, it can be chased for
        // dues, and it is what the welcome WhatsApp is addressed to. Owner
        // approval later records the money, it does not conjure the person.
        Member member = memberRepository.save(Member.builder()
                .fullName(request.getFullName().trim())
                .phoneNumber(phone)
                .email(request.getEmail())
                .notes(request.getNotes())
                .registrationSource(Member.RegistrationSource.QR_SCAN)
                .gym(gym)
                .plan(plan)
                .membershipStartDate(today)
                .membershipExpiryDate(expiry)
                .membershipAmount(amount)
                .paymentStatus(Member.PaymentStatus.PENDING_PAYMENT)
                .isActive(true)
                .build());

        // Generate unique QR token
        String qrToken = UUID.randomUUID().toString();

        // Create registration request as pending, linked to the member it
        // created so approval records the fee instead of creating a person.
        PublicRegistrationRequest registration = registrationRepository.save(
                PublicRegistrationRequest.builder()
                        .fullName(request.getFullName())
                        .phoneNumber(phone)
                        .email(request.getEmail())
                        .selectedPlanId(request.getSelectedPlanId())
                        .qrCodeToken(qrToken)
                        .notes(request.getNotes())
                        .ipAddress(ipAddress)
                        .paymentMethod(request.getPaymentMethod() != null
                                ? request.getPaymentMethod() : "CASH")
                        .gym(gym)
                        .member(member)
                        .status(PublicRegistrationRequest.RegistrationStatus.PENDING)
                        .build());

        // Best-effort: an unconfigured provider queues the message instead of
        // failing, and a WhatsApp outage must never undo a registration.
        WhatsAppMessageLog welcome = sendWelcomeQuietly(member);

        log.info("Public registration {} -> member {} (gym {})",
                registration.getId(), member.getId(), gym != null ? gym.getId() : null);

        return PublicRegistrationResponseDTO.builder()
                .status(PublicRegistrationResponseDTO.STATUS_REGISTERED)
                .registrationId(registration.getId())
                .memberId(member.getId())
                .message(String.format(
                        "Registered! Your %s membership at %s is valid till %s. "
                                + "The details are on their way to your WhatsApp.",
                        plan.getName(),
                        gym != null && gym.getName() != null ? gym.getName() : "the gym",
                        expiry))
                .whatsappStatus(welcome != null ? welcome.getStatus().name() : "SKIPPED")
                .whatsappLink(WhatsAppService.manualSendLink(welcome))
                .expiryDate(expiry)
                .planName(plan.getName())
                .amountDue(com.gym.backend.util.Money.normalize(amount))
                .build();
    }

    /**
     * A scan from a number this gym already has on file.
     *
     * <p>No member row and no registration row are written: the response
     * itself is the prompt, carrying the existing membership's expiry and
     * outstanding amount so the form can offer the renewal instead of
     * silently swallowing the scan.
     */
    private PublicRegistrationResponseDTO renewalPrompt(Member existing, Gym gym) {
        LocalDate expiry = existing.getMembershipExpiryDate();
        boolean stillValid = expiry != null && !expiry.isBefore(LocalDate.now());
        String planName = existing.getPlan() != null ? existing.getPlan().getName() : "Membership";
        BigDecimal amountDue = existing.getMembershipAmount() != null
                ? existing.getMembershipAmount()
                : (existing.getPlan() != null && existing.getPlan().getBasePrice() != null
                        ? existing.getPlan().getBasePrice()
                        : BigDecimal.ZERO);
        String gymName = gym != null && gym.getName() != null ? gym.getName() : "this gym";

        String message = stillValid
                ? String.format(
                        "%s, this number is already registered at %s. Your %s membership "
                                + "is valid till %s — nothing to pay right now. Renew before "
                                + "that date to keep training.",
                        existing.getFullName(), gymName, planName, expiry)
                : String.format(
                        "%s, this number was registered at %s but the membership expired on %s. "
                                + "Renew for ₹%s to continue — pay at the gym or reply to our WhatsApp.",
                        existing.getFullName(), gymName, expiry,
                        com.gym.backend.util.Money.display(amountDue));

        return PublicRegistrationResponseDTO.builder()
                .status(PublicRegistrationResponseDTO.STATUS_RENEWAL_REQUIRED)
                .registrationId(null)
                .memberId(existing.getId())
                .message(message)
                .whatsappStatus(null)
                .whatsappLink(null)
                .expiryDate(expiry)
                .planName(planName)
                .amountDue(com.gym.backend.util.Money.normalize(amountDue))
                .build();
    }

    /**
     * Send the welcome, never letting it undo the registration.
     *
     * @return the log row (SENT or QUEUED), or null when the send itself
     *         blew up — the caller reports that as SKIPPED rather than
     *         failing the form the visitor is staring at.
     */
    private WhatsAppMessageLog sendWelcomeQuietly(Member member) {
        try {
            return whatsAppService.sendWelcomeMessage(member);
        } catch (Exception e) {
            log.warn("Welcome message failed for member {}: {}", member.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * Validate and normalise to E.164, turning a visitor's typo into the
     * standard 400 the rest of the API returns.
     */
    private static String normalizePhone(String raw) {
        try {
            return com.gym.backend.util.PhoneNumberUtil.toE164(raw);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    /**
     * The member this phone already maps to in this gym, in whatever format
     * the row was originally written — E.164 today, bare digits for anything
     * registered before the form started normalising.
     */
    private Member findExistingMember(UUID gymId, String phone) {
        return memberRepository
                .findByGymIdAndPhoneNumberIn(gymId,
                        com.gym.backend.util.PhoneNumberUtil.lookupVariants(phone))
                .stream()
                .findFirst()
                .orElse(null);
    }

    /**
     * Gym ownership is derived from the request rather than trusted from the
     * client: an unknown/absent gym id is accepted as null instead of throwing,
     * so a stale QR code degrades to an unassigned request the owner can still
     * see, rather than a 500 in the member's face.
     */
    private Gym resolveGym(UUID gymId) {
        if (gymId == null) {
            return null;
        }
        return gymRepository.findById(gymId).orElse(null);
    }

    /** Default size for on-screen use. */
    public byte[] generateQRCodeImage(UUID gymId) {
        return generateQRCodeImage(gymId, 300);
    }

    /**
     * The join QR as a PNG.
     *
     * @param size edge length in pixels; clamped so a caller can't ask for a
     *             poster that takes a second to render, and can't go so small
     *             the code stops decoding
     */
    public byte[] generateQRCodeImage(UUID gymId, int size) {
        // 300 is the old fixed size (still fine on screen); 1600 is roughly an
        // A4 poster at 300dpi, beyond which nobody prints.
        int px = Math.max(300, Math.min(size, 1600));

        try {
            String registrationUrl = getRegistrationUrl(gymId);

            // Generate QR code using ZXing
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix bitMatrix = writer.encode(registrationUrl, BarcodeFormat.QR_CODE, px, px);

            // Convert to BufferedImage
            BufferedImage image = new BufferedImage(px, px, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < px; x++) {
                for (int y = 0; y < px; y++) {
                    image.setRGB(x, y, bitMatrix.get(x, y) ? 0x000000 : 0xFFFFFF);
                }
            }

            // Convert to PNG bytes
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", baos);

            return baos.toByteArray();
        } catch (Exception e) {
            log.error("Error generating QR code: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to generate QR code", e);
        }
    }

    /**
     * The URL baked into the printed QR code. It must stay byte-identical across
     * calls — a token regenerated per request would mean the poster on the wall
     * and the /info endpoint disagree, and only one of them would work.
     *
     * app.public-base-url is the origin members actually reach (your public IP
     * or domain); it falls back to the local dev server.
     */
    public String getRegistrationUrl(UUID gymId) {
        return String.format("%s/register?gym=%s", publicBaseUrl, gymId);
    }

    /**
     * Owner confirms a join request: the scan becomes a real member.
     *
     * Before this ran, approval only flipped a status flag — the registration
     * never reached the members table, so a person could scan the QR, fill in
     * their details and still be invisible on the dashboard. Now approval
     * creates (or relinks) the member, opens the membership cycle, records the
     * payment and sends the welcome WhatsApp, all in one transaction so a
     * failure can't leave a member with no membership or a membership with no
     * member.
     *
     * @return a summary for the UI: which member this became, and whether the
     *         welcome message actually went out
     */
    public Map<String, Object> activateRegistration(UUID id, UUID gymId) {
        PublicRegistrationRequest registration = registrationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PublicRegistrationRequest", "id", id));

        if (registration.getGym() == null || !registration.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this registration");
        }

        // Re-approving must be a no-op, not a second member with the same
        // phone number (the members table forbids that anyway, so the second
        // attempt would fail with an opaque constraint error).
        if (registration.getStatus() == PublicRegistrationRequest.RegistrationStatus.ACTIVATED) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("registrationId", registration.getId());
            out.put("memberId", registration.getMember() != null
                    ? registration.getMember().getId() : null);
            out.put("alreadyActivated", true);
            out.put("message", "This join request was already approved.");
            return out;
        }

        MembershipPlan plan = planRepository.findById(registration.getSelectedPlanId())
                .orElseThrow(() -> new BadRequestException(
                        "The selected plan no longer exists — pick a plan for this member first"));

        Gym gym = registration.getGym();
        LocalDate today = LocalDate.now();
        LocalDate expiry = today.plusMonths(plan.getDurationMonths());
        BigDecimal amount = plan.getBasePrice() != null ? plan.getBasePrice() : BigDecimal.ZERO;

        // Someone who already trains here re-joins rather than duplicating —
        // the unique (phone, gym) constraint would reject a second row. The
        // variant lookup covers a registration written before the form started
        // storing E.164, where the stored string won't equal the member's.
        Member member = memberRepository
                .findByPhoneNumberAndGymId(registration.getPhoneNumber(), gymId)
                .or(() -> memberRepository
                        .findByGymIdAndPhoneNumberIn(gymId,
                                com.gym.backend.util.PhoneNumberUtil.lookupVariants(
                                        registration.getPhoneNumber()))
                        .stream()
                        .findFirst())
                .orElse(null);

        if (member == null) {
            member = Member.builder()
                    .fullName(registration.getFullName())
                    .phoneNumber(normalizeLenient(registration.getPhoneNumber()))
                    .email(registration.getEmail())
                    .notes(registration.getNotes())
                    .registrationSource(Member.RegistrationSource.QR_SCAN)
                    .gym(gym)
                    .plan(plan)
                    .build();
        } else {
            member.setPlan(plan);
            if (registration.getEmail() != null && !registration.getEmail().isBlank()) {
                member.setEmail(registration.getEmail());
            }
        }

        // The cycle starts the day the owner approves, not the day the visitor
        // scanned — otherwise a request approved a week late would hand out a
        // week of free membership.
        member.setMembershipStartDate(today);
        member.setMembershipExpiryDate(expiry);
        member.setMembershipAmount(amount);
        member.setPaymentStatus(Member.PaymentStatus.ACTIVE);
        member.setIsActive(true);
        member = memberRepository.save(member);

        // Close any cycle still running before opening the next one.
        membershipRepository
                .findFirstByMemberIdAndStatusOrderByExpiryDateDesc(
                        member.getId(), Membership.MembershipStatus.ACTIVE)
                .ifPresent(open -> {
                    open.setStatus(Membership.MembershipStatus.EXPIRED);
                    open.setExpiryDate(today);
                    membershipRepository.save(open);
                });

        Membership membership = membershipRepository.save(Membership.builder()
                .member(member)
                .plan(plan)
                .startDate(today)
                .expiryDate(expiry)
                .amount(amount)
                .status(Membership.MembershipStatus.ACTIVE)
                .renewalCount(0)
                .gym(gym)
                .build());

        Payment payment = recordJoinPayment(registration, member, membership, gym, amount, today);

        registration.setStatus(PublicRegistrationRequest.RegistrationStatus.ACTIVATED);
        registration.setActivatedAt(LocalDateTime.now());
        registration.setMember(member);
        registrationRepository.save(registration);

        log.info("Registration {} activated -> member {} (payment {})",
                registration.getId(), member.getId(), payment.getId());

        Map<String, Object> out = welcomeMessage(member);
        if (payment.getPaymentStatus() == Payment.PaymentStatus.PENDING) {
            out.put("paymentNote",
                    "No online payment arrived for this join, so the fee is still outstanding.");
        }
        return out;
    }

    /**
     * The fee for an approved join.
     *
     * If the visitor already paid online, that payment row exists with no
     * member on it — attaching it here is what keeps the money recorded once.
     * Only when nothing came in is a new row written, and one chosen to be
     * paid online but never completed is recorded as outstanding rather than
     * as cash that was never handed over.
     */
    private Payment recordJoinPayment(PublicRegistrationRequest registration,
                                      Member member,
                                      Membership membership,
                                      Gym gym,
                                      BigDecimal amount,
                                      LocalDate today) {

        var alreadyPaid = paymentRepository.findByRegistrationId(registration.getId());
        if (alreadyPaid.isPresent()) {
            Payment online = alreadyPaid.get();
            online.setMember(member);
            online.setMembership(membership);
            online.setPaymentStatus(Payment.PaymentStatus.COMPLETED);
            online.setPaymentDate(today);
            return paymentRepository.save(online);
        }

        boolean choseOnline = "RAZORPAY".equalsIgnoreCase(registration.getPaymentMethod());

        return paymentRepository.save(Payment.builder()
                .member(member)
                .registrationId(registration.getId())
                .amount(amount)
                .paymentMethod(parsePaymentMethod(registration.getPaymentMethod()))
                .paymentStatus(choseOnline
                        ? Payment.PaymentStatus.PENDING
                        : Payment.PaymentStatus.COMPLETED)
                .paymentDate(today)
                .notes(choseOnline
                        ? "Chosen to pay online but no payment received - registration " + registration.getId()
                        : "Join payment recorded on approval of registration " + registration.getId())
                .recordedBy("OWNER")
                .gym(gym)
                .build());
    }

    /**
     * The "you're in" message — best-effort, never allowed to fail the
     * approval that triggered it. Nobody should have to re-approve because
     * WhatsApp was down.
     *
     * <p>A member created at scan time was already welcomed, so approval
     * reports that first message instead of sending a second one — two
     * welcomes for one join reads like the system lost track of them.
     */
    private Map<String, Object> welcomeMessage(Member member) {
        WhatsAppMessageLog logEntry = previouslyWelcomed(member);
        String status;

        if (logEntry != null) {
            status = logEntry.getStatus().name();
        } else {
            try {
                logEntry = whatsAppService.sendWelcomeMessage(member);
                status = logEntry != null ? logEntry.getStatus().name() : "SKIPPED";
            } catch (Exception e) {
                log.warn("Welcome message failed for member {}: {}", member.getId(), e.getMessage());
                status = "FAILED";
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("memberId", member.getId());
        out.put("whatsappStatus", status);
        // The deep-link driver doesn't send anything — it hands back a URL.
        // Passing it along is what lets the UI offer an "Open WhatsApp"
        // button instead of telling the owner to go find the message.
        out.put("whatsappLink", WhatsAppService.manualSendLink(logEntry));
        out.put("message", "Membership active until "
                + member.getMembershipExpiryDate()
                + (status.equals("SENT") ? ". Welcome message sent." : "."));
        return out;
    }

    /**
     * The welcome this member already received, if any — the one sent the
     * moment they submitted the QR form. Only a successful or queued send
     * counts: a FAILED row means nobody was ever told, so approval retries.
     */
    private WhatsAppMessageLog previouslyWelcomed(Member member) {
        return messageLogRepository.findByMemberId(member.getId()).stream()
                .filter(entry -> entry.getMessageType() == WhatsAppMessageLog.MessageType.WELCOME
                        && entry.getStatus() != WhatsAppMessageLog.MessageStatus.FAILED)
                .findFirst()
                .orElse(null);
    }

    /**
     * E.164 when the stored number parses, verbatim when it does not — an
     * odd legacy row must not make approval throw.
     */
    private static String normalizeLenient(String raw) {
        try {
            return com.gym.backend.util.PhoneNumberUtil.toE164(raw);
        } catch (IllegalArgumentException e) {
            return raw;
        }
    }

    /**
     * Forgiving on purpose: a typo in how the visitor chose to pay must not
     * stop the owner taking the money and activating the membership.
     */
    private static Payment.PaymentMethod parsePaymentMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return Payment.PaymentMethod.CASH;
        }
        try {
            return Payment.PaymentMethod.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return Payment.PaymentMethod.CASH;
        }
    }

    public List<PublicRegistrationRequest> getPendingRegistrations(UUID gymId) {
        return registrationRepository.findByStatusAndGymId(
                PublicRegistrationRequest.RegistrationStatus.PENDING, gymId);
    }
}