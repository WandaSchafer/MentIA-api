package com.mentia.notification;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import com.mentia.progress.ProgressService;
import com.mentia.progress.ProgressService.StreakStatus;

/**
 * Una vez por día avisa a quien todavía no cumplió la meta de hoy, incluso sin racha cuando min-streak es 0, a la hora
 * en que suele entrenar (E2-14).
 * Como mucho un aviso por suscripción por día
 * ({@code last_reminded_on}), así un reinicio o una corrida repetida no manda de más.
 */
public class StreakReminderJob {

    private static final Logger log = LoggerFactory.getLogger(StreakReminderJob.class);

    private final NotificationService notifications;
    private final ProgressService progress;
    private final PushSender sender;
    private final NotificationProperties properties;
    private final Clock clock;

    public StreakReminderJob(NotificationService notifications, ProgressService progress, PushSender sender,
            NotificationProperties properties, Clock clock) {
        this.notifications = notifications;
        this.progress = progress;
        this.sender = sender;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${mentia.notification.reminder-cron}", zone = "${mentia.progress.time-zone}")
    public void run() {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(progress.timeZone()));
        run(now.toLocalDate(), now.getHour());
    }

    /**
     * Avisa a quien todavía no cumplió la meta de hoy, si ya es su hora (E2-14): la hora en que suele entrenar o, sin
     * historia, {@code reminder.default-hour}. Devuelve cuántos avisos se mandaron.
     */
    int run(LocalDate today, int hour) {
        Map<UUID, StreakStatus> statuses = new HashMap<>();
        Map<UUID, Integer> reminderHours = new HashMap<>();
        NotificationProperties.Reminder reminder = properties.reminder();
        int sent = 0;
        for (NotificationService.Due due : notifications.due(today)) {
            int reminderHour = reminderHours.computeIfAbsent(due.userId(), user -> progress
                    .usualTrainingHour(user, reminder.lookbackDays(), reminder.minSessions())
                    .orElse(reminder.defaultHour()));
            if (hour < reminderHour) {
                continue;
            }
            StreakStatus status = statuses.computeIfAbsent(due.userId(), progress::streakStatus);
            if (status.streak() < properties.minStreak() || status.trainedToday()) {
                continue;
            }
            PushSender.Result result = due.p256dh() == null || due.auth() == null ? sender.send(due.endpoint())
                    : sender.send(due.endpoint(), due.p256dh(), due.auth(), status.streak() > 0);
            switch (result) {
                case SENT -> {
                    notifications.markReminded(due.subscriptionId(), today);
                    sent++;
                }
                case GONE -> notifications.remove(due.subscriptionId());
                case FAILED, UNAUTHORIZED, FORBIDDEN, RATE_LIMITED, PROVIDER_UNAVAILABLE, REJECTED, CONNECTION_FAILED -> { }
            }
        }
        log.info("Recordatorios de entrenamiento enviados: {}", sent);
        return sent;
    }
}
