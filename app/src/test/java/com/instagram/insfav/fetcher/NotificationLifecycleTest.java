package com.instagram.insfav.fetcher;

import static org.junit.Assert.*;

import android.app.Notification;
import android.content.Context;
import android.text.Spanned;
import android.text.style.ImageSpan;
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
  public void notificationUsesOnlyRequestedTitleAndCompactInformation() {
    Notification done = DownloadNotification.create(c, "Completed");
    assertEquals("INSFAV Plus", done.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
    assertTrue(done.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("0%"));
    assertTrue(done.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("İndirilenler 0"));
    assertEquals(6000, done.getTimeoutAfter());

    SessionState.prefs(c).edit().putString("blocked", "PROCESSING_ERROR").commit();
    Notification failed = DownloadNotification.create(c, "Paused: processing error");
    assertEquals("INSFAV Plus", failed.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
    assertFalse(failed.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Failed"));
    assertFalse(failed.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("PROCESSING_ERROR"));
    assertEquals(0, failed.getTimeoutAfter());
  }

  @Test
  public void rateLimitDoesNotAddTechnicalDetailsToNotification() {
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
    String detail = rate.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString();
    assertFalse(detail.contains("HTTP 429"));
    assertFalse(detail.contains("Automatic resume"));
    assertEquals(0, rate.getTimeoutAfter());
    assertTrue(WorkScheduler.enabled(SessionState.prefs(c)));
  }

  @Test
  public void expandedNotificationContainsOnlyDownloadedCountAndProgress() {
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
    assertTrue(compact.startsWith("100%"));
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
  public void accountCompletionShowsModernInlineCheckAndKeepAwakeActionWorks() throws Exception {
    QueueControl.clearActiveUsernames();
    QueueControl.accountStarted("active_account");
    Notification active = DownloadNotification.create(c, "Downloading");
    String activeText = active.extras.getCharSequence(Notification.EXTRA_TEXT).toString();
    assertTrue(activeText.contains("@active_account"));
    assertTrue(activeText.contains("0%"));
    assertEquals(2, active.actions.length);
    assertEquals("Durdur", active.actions[0].title.toString());
    assertEquals("Açık tut", active.actions[1].title.toString());

    QueueControl.accountFinished("active_account", "Downloaded");
    Notification completed = DownloadNotification.create(c, "Downloading");
    CharSequence completedText = completed.extras.getCharSequence(Notification.EXTRA_TEXT);
    assertTrue(completedText.toString().contains("@active_account"));
    assertTrue(completedText instanceof Spanned);
    Spanned styled = (Spanned) completedText;
    assertTrue(styled.getSpans(0, styled.length(), ImageSpan.class).length > 0);

    KeepAwakeController.setEnabled(c, true, false);
    java.lang.reflect.Field wakeLockField = KeepAwakeController.class.getDeclaredField("wakeLock");
    wakeLockField.setAccessible(true);
    android.os.PowerManager.WakeLock wakeLock =
        (android.os.PowerManager.WakeLock) wakeLockField.get(null);
    assertNotNull(wakeLock);
    assertTrue(wakeLock.isHeld());
    Notification awake = DownloadNotification.create(c, "Downloading");
    assertEquals(2, awake.actions.length);
    assertEquals("Durdur", awake.actions[0].title.toString());
    assertEquals("Açık tut: Açık", awake.actions[1].title.toString());
    awake.actions[1].actionIntent.send();
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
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
    assertFalse(rate.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("Automatic resume"));

    KeepAwakeController.setEnabled(c, false, false);
  }
}
