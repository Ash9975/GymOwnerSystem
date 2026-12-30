package com.gym.backend.scheduler;

import com.gym.backend.entity.Member;
import com.gym.backend.entity.Reminder;
import com.gym.backend.integration.whatsapp.WhatsAppService;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.ReminderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ReminderScheduler {

    private final MemberRepository memberRepository;
    private final ReminderRepository reminderRepository;
    private final WhatsAppService whatsAppService;

    // Run every hour to check for due reminders
    @Scheduled(fixedRate = 3600000) // 1 hour
    public void processDueReminders() {
        log.info("Checking for due reminders...");

        List<Reminder> dueReminders = reminderRepository.findDueReminders(LocalDateTime.now());

        for (Reminder reminder : dueReminders) {
            stampGym(reminder);
            try {
                processReminder(reminder);
                reminder.setStatus(Reminder.ReminderStatus.SENT);
                reminder.setSentTime(LocalDateTime.now());
                reminderRepository.save(reminder);
            } catch (Exception e) {
                log.error("Error processing reminder: {}", e.getMessage(), e);
                reminder.setStatus(Reminder.ReminderStatus.FAILED);
                reminder.setFailureReason(e.getMessage());
                reminder.setRetryCount(reminder.getRetryCount() + 1);
                reminderRepository.save(reminder);
            }
        }

        log.info("Processed {} due reminders", dueReminders.size());
    }

    /**
     * Which gym the reminder belongs to (V13), taken from its member — the
     * reminder row itself predates the column.
     */
    private void stampGym(Reminder reminder) {
        if (reminder.getGymId() == null
                && reminder.getMember() != null
                && reminder.getMember().getGym() != null) {
            reminder.setGymId(reminder.getMember().getGym().getId());
        }
    }

    private void processReminder(Reminder reminder) {
        switch (reminder.getReminderType()) {
            case EXPIRY_REMINDER:
                processExpiryReminder(reminder);
                break;
            case PAYMENT_REMINDER:
                processPaymentReminder(reminder);
                break;
            case WELCOME_MESSAGE:
                processWelcomeMessage(reminder);
                break;
        }
    }

    private void processExpiryReminder(Reminder reminder) {
        Member member = reminder.getMember();
        if (member != null && member.getIsActive()) {
            whatsAppService.sendExpiryReminder(member, 0);
            log.info("Sent expiry reminder for member: {}", member.getFullName());
        }
    }

    private void processPaymentReminder(Reminder reminder) {
        Member member = reminder.getMember();
        if (member != null) {
            String message = String.format(
                    "Dear %s,\n\nThis is a reminder about your pending gym fees of ₹%s.\nPlease make the payment at your earliest convenience.\n\nThank you!",
                    member.getFullName(),
                    member.getMembershipAmount()
            );
            whatsAppService.sendMessage(member.getPhoneNumber(), message,
                    com.gym.backend.entity.WhatsAppMessageLog.MessageType.PAYMENT_REMINDER,
                    member.getGym() != null ? member.getGym().getId() : null);
            log.info("Sent payment reminder for member: {}", member.getFullName());
        }
    }

    private void processWelcomeMessage(Reminder reminder) {
        Member member = reminder.getMember();
        if (member != null) {
            whatsAppService.sendWelcomeMessage(member);
            log.info("Sent welcome message for member: {}", member.getFullName());
        }
    }
}