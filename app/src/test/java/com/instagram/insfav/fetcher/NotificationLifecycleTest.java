package com.instagram.insfav.fetcher;

import static org.junit.Assert.*;

import android.app.Notification;
import android.content.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class NotificationLifecycleTest {
  Context c;

  @Before
  public void setup() {
    c = RuntimeEnvironment.getApplication();
    c.deleteDatabase("fetcher-queue.db");
    SessionState.prefs(c).edit().clear().commit();
    QueueControl.resetAccountActivity();
    QueueControl.lock.set(false);
    KeepAwakeController.restore(c);
  }

  @Test
  public void completedNotificationExpiresButFatalErrorRemains() {
    Notification done = DownloadNotification.create(c, "Completed");
    assertEquals(6000, done.getTimeoutAfter());
    SessionState.prefs(c).edit().putString("blocked", "PROCESSING_ERROR").commit();
    Notification failed = DownloadNotification.create(c, "Paused: processing error");
    assertEquals(0, failed.getTimeoutAfter());
    assertTrue(
        failed.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Failed"));
  }

  @Test
  public void realRateLimitCarriesCooldownAndDoesNotLookLikeUserPause() {
    SessionState.prefs(c)
        .edit()
        .putString("blocked", "RATE_LIMITED")
        .putInt("blockedHttp", 429)
        .putLong("retryAt", System.currentTimeMillis() + 60000)
        .putBoolean("background", true)
        .putBoolean("armed", true)
        .putBoolean("userPaused", false)
        .commit();
    Notification rate = DownloadNotification.create(c, "Rate Limited");
    assertTrue(
        rate.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("HTTP 429"));
    assertTrue(
        rate.extras
            .getCharSequence(Notification.EXTRA_BIG_TEXT)
            .toString()
            .contains("Automatic resume"));
    assertEquals(0, rate.getTimeoutAfter());
    assertTrue(WorkScheduler.enabled(SessionState.prefs(c)));
  }

  @Test
  public void savedTimeoutsFinishClearlyWithoutDebugCountersOrPermanentWaiting() {
    try (QueueStore q = new QueueStore(c)) {
      q.sync(java.util.Arrays.asList("done", "later"));
      q.mark("done", "SUCCESS", "VALID_WEBP");
      q.attempted("later");
      q.mark("later", "RETRY_LATER", "WEBVIEW_TIMEOUT");
    }
    Notification n =
        DownloadNotification.create(c, "Finished: previous failures saved; use Retry to try again");
    String compact = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString(),
        detail = n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString();
    assertTrue(compact.startsWith("0%"));
    assertTrue(detail.contains("İndirilenler 1"));
    assertFalse(detail.contains("Remaining"));
    assertFalse(detail.contains("saved for manual Retry"));
    assertFalse(detail.contains("WebViews"));
    assertFalse(detail.contains("accounts/min"));
    assertFalse(detail.contains("ETA"));
    assertFalse(detail.contains("later"));
    assertNull(n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
    assertEquals(6000, n.getTimeoutAfter());
    assertEquals(100, n.extras.getInt(Notification.EXTRA_PROGRESS_MAX));
  }
  @Test
  public void notificationShowsActiveThenCompletedAccountAndKeepAwakeActionWorks() throws Exception {
    QueueControl.clearActiveUsernames();
    QueueControl.accountStarted("active_account");
    Notification active = DownloadNotification.create(c, "Downloading");
    String activeText = active.extras.getCharSequence(Notification.EXTRA_TEXT).toString();
    assertTrue(activeText.contains("@active_account"));
    assertTrue(activeText.contains("0%"));

    QueueControl.accountFinished("active_account", "Downloaded");
    Notification completed = DownloadNotification.create(c, "Downloading");
    String completedText = completed.extras.getCharSequence(Notification.EXTRA_TEXT).toString();
    assertTrue(completedText.contains("✓ @active_account"));
    assertTrue(completedText.contains("Downloaded"));

    KeepAwakeController.setEnabled(c, true, false);
    java.lang.reflect.Field wakeLockField = KeepAwakeController.class.getDeclaredField("wakeLock");
    wakeLockField.setAccessible(true);
    android.os.PowerManager.WakeLock wakeLock =
        (android.os.PowerManager.WakeLock) wakeLockField.get(null);
    assertNotNull(wakeLock);
    assertTrue(wakeLock.isHeld());
    Notification awake = DownloadNotification.create(c, "Downloading");
    assertEquals(2, awake.actions.length);
    assertEquals("Turn keep awake off", awake.actions[2].title.toString());
    awake.actions[2].actionIntent.send();
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertFalse(KeepAwakeController.enabled(c));
    assertFalse(wakeLock.isHeld());
  }

  @Test
  public void keepAwakePersistsAcrossRecoverableScheduleAndRateLimitPauses() {
    SessionState.prefs(c).edit()
        .putBoolean("keepAwake", true)
        .putBoolean("background", false)
        .putBoolean("armed", true)
        .putBoolean("userPaused", false)
        .putString("blocked", "")
        .commit();
    KeepAwakeController.restore(c);

    DownloadNotification.publish(c, 1, "Paused — Outside Schedule");
    assertTrue(KeepAwakeController.enabled(c));
    Notification schedule = DownloadNotification.create(c, "Paused — Outside Schedule");
    assertTrue((schedule.flags & Notification.FLAG_ONGOING_EVENT) != 0);
    assertEquals(0, schedule.flags & Notification.FLAG_AUTO_CANCEL);

    SessionState.prefs(c).edit()
        .putString("blocked", "RATE_LIMITED")
        .putInt("blockedHttp", 429)
        .putLong("retryAt", System.currentTimeMillis() + 60000)
        .commit();
    DownloadNotification.publish(c, 1, "Rate Limited");
    assertTrue(KeepAwakeController.enabled(c));
    Notification rate = DownloadNotification.create(c, "Rate Limited");
    assertTrue((rate.flags & Notification.FLAG_ONGOING_EVENT) != 0);
    assertTrue(rate.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
        .contains("Automatic resume"));

    KeepAwakeController.setEnabled(c, false, false);
  }

}
