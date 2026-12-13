package com.mentia.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.mentia.progress.ProgressService;
import com.mentia.progress.ProgressService.StreakStatus;

@ExtendWith(MockitoExtension.class)
class StreakReminderJobTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 17);

    @Mock NotificationService notifications;
    @Mock ProgressService progress;
    @Mock PushSender sender;
    StreakReminderJob job;

    final UUID user = UUID.randomUUID();
    final UUID subscription = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        job = withMinimum(2);
    }

    private StreakReminderJob withMinimum(int minimum) {
        NotificationProperties properties = new NotificationProperties(true, PushTestKeys.PUBLIC, PushTestKeys.PRIVATE,
                PushTestKeys.SUBJECT, "0 0 19 * * *", minimum, 5, Duration.ofHours(6), Duration.ofSeconds(3),
                Duration.ofSeconds(10), List.of("fcm.googleapis.com"),
                new NotificationProperties.Reminder(19, 28, 3));
        return new StreakReminderJob(notifications, progress, sender, properties, Clock.systemUTC());
    }

    private void due(UUID... subscriptions) {
        given(notifications.due(TODAY)).willReturn(Arrays.stream(subscriptions)
                .map(id -> new NotificationService.Due(id, user, PushTestKeys.ENDPOINT + id)).toList());
    }

    @Test
    void remindsSomeoneWithAStreakWhoHasNotTrainedToday() {
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(3, false));
        given(sender.send(any())).willReturn(PushSender.Result.SENT);

        assertThat(job.run(TODAY, 23)).isEqualTo(1);
        verify(notifications).markReminded(subscription, TODAY);
    }

    @Test
    void remindsAtTheHourThePersonUsuallyTrains() {
        due(subscription);
        given(progress.usualTrainingHour(user, 28, 3)).willReturn(OptionalInt.of(8));
        given(progress.streakStatus(user)).willReturn(new StreakStatus(3, false));
        given(sender.send(any())).willReturn(PushSender.Result.SENT);

        assertThat(job.run(TODAY, 7)).isZero();
        assertThat(job.run(TODAY, 8)).isEqualTo(1);
    }

    @Test
    void withoutHistoryWaitsForTheDefaultHour() {
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(3, false));
        given(sender.send(any())).willReturn(PushSender.Result.SENT);

        assertThat(job.run(TODAY, 18)).isZero();
        verify(sender, never()).send(any());
        assertThat(job.run(TODAY, 19)).isEqualTo(1);
    }

    @Test
    void remindsSomeoneWithoutAStreakWhoHasNotTrainedToday() {
        job = withMinimum(0);
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(0, false));
        given(sender.send(any())).willReturn(PushSender.Result.SENT);

        assertThat(job.run(TODAY, 23)).isEqualTo(1);
        verify(notifications).markReminded(subscription, TODAY);
    }

    @Test
    void someoneWithoutAStreakIsNotRemindedIfTheyAlreadyTrainedToday() {
        job = withMinimum(0);
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(0, true));

        assertThat(job.run(TODAY, 23)).isZero();
        verifyNoInteractions(sender);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 1, 5})
    void choosesTheMessageFromTheCurrentStreak(int streak) {
        job = withMinimum(0);
        String endpoint = PushTestKeys.ENDPOINT;
        given(notifications.due(TODAY)).willReturn(List.of(new NotificationService.Due(subscription, user,
                endpoint, WebPushEncryptionTest.RECEIVER, WebPushEncryptionTest.AUTH)));
        given(progress.streakStatus(user)).willReturn(new StreakStatus(streak, false));
        given(sender.send(endpoint, WebPushEncryptionTest.RECEIVER, WebPushEncryptionTest.AUTH, streak > 0))
                .willReturn(PushSender.Result.SENT);
        assertThat(job.run(TODAY, 23)).isEqualTo(1);
        verify(sender).send(endpoint, WebPushEncryptionTest.RECEIVER, WebPushEncryptionTest.AUTH, streak > 0);
    }

    @Test
    void doesNotRemindSomeoneWhoAlreadyTrainedToday() {
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(3, true));

        assertThat(job.run(TODAY, 23)).isZero();
        verifyNoInteractions(sender);
    }

    @Test
    void doesNotRemindSomeoneBelowTheMinimumStreak() {
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(1, false));

        assertThat(job.run(TODAY, 23)).isZero();
        verifyNoInteractions(sender);
    }

    @Test
    void removesSubscriptionsThatNoLongerExist() {
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(5, false));
        given(sender.send(any())).willReturn(PushSender.Result.GONE);

        assertThat(job.run(TODAY, 23)).isZero();
        verify(notifications).remove(subscription);
        verify(notifications, never()).markReminded(any(), any());
    }

    @Test
    void aFailureIsRetriedNextRunAndDoesNotMarkTheDay() {
        due(subscription);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(5, false));
        given(sender.send(any())).willReturn(PushSender.Result.FAILED);

        assertThat(job.run(TODAY, 23)).isZero();
        verify(notifications, never()).markReminded(any(), any());
        verify(notifications, never()).remove(any());
    }

    @Test
    void looksUpTheStreakOncePerUserEvenWithSeveralDevices() {
        UUID second = UUID.randomUUID();
        due(subscription, second);
        given(progress.streakStatus(user)).willReturn(new StreakStatus(4, false));
        given(sender.send(any())).willReturn(PushSender.Result.SENT);

        assertThat(job.run(TODAY, 23)).isEqualTo(2);
        verify(progress).streakStatus(user);
    }
}
