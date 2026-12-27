package com.gym.backend.controller;

import com.gym.backend.entity.Member;
import com.gym.backend.entity.Payment;
import com.gym.backend.entity.WhatsAppAuthorizedNumber;
import com.gym.backend.integration.whatsapp.WhatsAppService;
import com.gym.backend.integration.whatsapp.model.WhatsAppWebhookRequest;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.repository.WhatsAppAuthorizedNumberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/webhook/whatsapp")
@RequiredArgsConstructor
@Slf4j
public class WhatsAppWebhookController {

    private final WhatsAppService whatsAppService;
    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final WhatsAppAuthorizedNumberRepository authorizedNumberRepository;

    @GetMapping
    public ResponseEntity<String> verifyWebhook(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String verifyToken,
            @RequestParam("hub.challenge") String challenge) {

        // In production, verify against a configured verify token
        if ("subscribe".equals(mode) && "your_verify_token".equals(verifyToken)) {
            return ResponseEntity.ok(challenge);
        }

        return ResponseEntity.badRequest().body("Verification failed");
    }

    @PostMapping
    public ResponseEntity<String> handleWebhook(@RequestBody WhatsAppWebhookRequest webhookRequest,
                                                 @RequestHeader("X-Hub-Signature") String signature) {
        try {
            // Verify webhook signature (simplified)
            if (!verifyWhatsAppSignature(webhookRequest, signature)) {
                return ResponseEntity.status(403).body("Invalid signature");
            }

            // Process incoming messages
            if (webhookRequest.getEntry() != null && !webhookRequest.getEntry().isEmpty()) {
                for (WhatsAppWebhookRequest.Entry entry : webhookRequest.getEntry()) {
                    processEntry(entry);
                }
            }

            return ResponseEntity.ok("EVENT_RECEIVED");
        } catch (Exception e) {
            log.error("Error processing WhatsApp webhook: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error processing webhook");
        }
    }

    private void processEntry(WhatsAppWebhookRequest.Entry entry) {
        if (entry.getChanges() != null) {
            for (WhatsAppWebhookRequest.Change change : entry.getChanges()) {
                WhatsAppWebhookRequest.Value value = change.getValue();
                if (value != null && value.getMessages() != null) {
                    for (WhatsAppWebhookRequest.Message message : value.getMessages()) {
                        processMessage(message, value.getMetadata().getPhoneNumberId());
                    }
                }
            }
        }
    }

    private void processMessage(WhatsAppWebhookRequest.Message message, String phoneNumberId) {
        String from = message.getFrom();

        // Check if this is an authorized owner number
        if (!whatsAppService.isOwnerWhatsAppNumber(from)) {
            log.warn("Unauthorized WhatsApp number: {}", from);
            return;
        }

        String messageBody = message.getMessage().getText().getBody().trim().toLowerCase();

        switch (messageBody) {
            case "report":
                sendFinancialReport(from);
                break;
            case "pending":
                sendPendingPayments(from);
                break;
            case "members":
                sendMemberCount(from);
                break;
            case "help":
                sendHelpMessage(from);
                break;
            default:
                if (messageBody.startsWith("paid")) {
                    handlePaidCommand(from, messageBody);
                }
                break;
        }
    }

    private void sendFinancialReport(String from) {
        // In production, fetch real stats from dashboard service
        String report = String.format(
                "📊 *Financial Report*\n\n" +
                "Total Revenue: ₹1,25,000\n" +
                "Pending Payments: ₹12,500\n" +
                "Active Members: 127\n" +
                "New Members This Month: 12\n\n" +
                "Thank you!"
        );

        whatsAppService.sendMessage(from, report, com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
    }

    private void sendPendingPayments(String from) {
        List<Member> pendingMembers = memberRepository.findPendingPayments(UUID.randomUUID());
        StringBuilder report = new StringBuilder("💰 *Members with Pending Fees*\n\n");

        for (Member member : pendingMembers) {
            report.append(String.format("- %s: ₹%s\n", member.getFullName(), member.getMembershipAmount()));
        }

        report.append("\nThank you!");
        whatsAppService.sendMessage(from, report.toString(), com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
    }

    private void sendMemberCount(String from) {
        // In production, fetch from dashboard service
        String message = String.format(
                "👥 *Member Summary*\n\n" +
                "Total Active Members: 127\n" +
                "Pending Members: 23\n" +
                "Expired Members: 8\n\n" +
                "Thank you!"
        );
        whatsAppService.sendMessage(from, message, com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
    }

    private void sendHelpMessage(String from) {
        String help = String.format(
                "🤖 *Available Commands*\n\n" +
                "1. `paid <name>` - Record payment for a member\n" +
                "2. `report` - Get financial report\n" +
                "3. `pending` - Get members with pending fees\n" +
                "4. `members` - Get active member count\n" +
                "5. `help` - View this help message\n\n" +
                "Thank you!"
        );
        whatsAppService.sendMessage(from, help, com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
    }

    private void handlePaidCommand(String from, String messageBody) {
        String[] parts = messageBody.split(" ");
        if (parts.length < 2) {
            whatsAppService.sendMessage(from, "Usage: `paid <member name>`\nExample: `paid rahul`",
                    com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
            return;
        }

        String memberName = String.join(" ", java.util.Arrays.copyOfRange(parts, 1, parts.length));

        // Find members matching the name
        List<Member> matchingMembers = memberRepository.searchMembers(UUID.randomUUID(), memberName, null)
                .stream()
                .filter(Member::getIsActive)
                .filter(m -> m.getFullName().toLowerCase().contains(memberName.toLowerCase()))
                .limit(3)
                .toList();

        if (matchingMembers.isEmpty()) {
            whatsAppService.sendMessage(from, "No members found with name: " + memberName,
                    com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
            return;
        }

        if (matchingMembers.size() == 1) {
            // Single match - request confirmation
            Member member = matchingMembers.get(0);
            String confirmation = String.format(
                    "Confirm payment for %s?\n" +
                    "Current status: ₹%s pending\n" +
                    "Reply with `yes` to confirm or `cancel` to cancel.",
                    member.getFullName(),
                    member.getMembershipAmount()
            );
            whatsAppService.sendMessage(from, confirmation,
                    com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
        } else {
            // Multiple matches - show options
            StringBuilder options = new StringBuilder();
            for (int i = 0; i < matchingMembers.size(); i++) {
                Member m = matchingMembers.get(i);
                options.append(String.format("%d. %s (₹%s)\n", i + 1, m.getFullName(), m.getMembershipAmount()));
            }
            options.append("\nReply with: `paid <number> <amount>`");
            whatsAppService.sendMessage(from, options.toString(),
                    com.gym.backend.entity.WhatsAppMessageLog.MessageType.OWNER_COMMAND_RESPONSE);
        }
    }

    private boolean verifyWhatsAppSignature(WhatsAppWebhookRequest request, String signature) {
        // In production, verify the HMAC SHA256 signature
        // For now, accept all requests (use proper verification in production)
        return true;
    }
}