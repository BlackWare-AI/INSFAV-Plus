package com.instagram.insfav.fetcher;

import android.app.*;
import android.content.*;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;
import com.instagram.insfav.MainActivity;
import com.instagram.insfav.R;
import java.util.*;

/** Minimal queue-backed notification: progress, current account, downloaded count and controls. */
final class DownloadNotification {
  private static long lastAt;
  private static String lastPhase = "";

  static void channel(Context c) {
    c.getSystemService(NotificationManager.class)
        .createNotificationChannel(
            new NotificationChannel(
                "downloads", "INSFAV Plus", NotificationManager.IMPORTANCE_LOW));
  }

  static final class Progress {
    final int downloaded, existing, failed, skipped, pending, total, done, percent, held;
    final String status;

    Progress(Map<String, Integer> counts, String phase, String blocked) {
      this(counts, phase, blocked, 0);
    }

    Progress(Map<String, Integer> counts, String phase, String blocked, int savedRetries) {
      held = Math.max(0, Math.min(savedRetries, counts.getOrDefault("RETRY_LATER", 0)));
      downloaded = counts.getOrDefault("SUCCESS", 0);
      existing = counts.getOrDefault("EXISTING", 0);
      failed = counts.getOrDefault("FAILED", 0);
      skipped =
          counts.getOrDefault("SKIPPED_UNAVAILABLE", 0)
              + counts.getOrDefault("SKIPPED_NO_IMAGE", 0);
      pending = counts.getOrDefault("PENDING", 0) + counts.getOrDefault("RETRY_LATER", 0) - held;
      total = downloaded + existing + failed + skipped + pending + held;
      done = total - pending;
      percent = total == 0 ? 0 : (int) (100L * done / total);
      status =
          phase.equals("Paused") || phase.equals("Stopped")
              ? "Paused"
              : blocked.equals("RATE_LIMITED")
                  ? "Rate Limited"
                  : blocked.matches(".*(COOKIE|LOGIN|CHALLENGE|AUTH).*")
                      ? "Authentication Required"
                      : !blocked.isEmpty()
                          ? "Failed"
                          : phase.startsWith("Starting") || phase.equals("Preparing")
                              ? "Starting"
                              : (phase.equals("Completed") || phase.startsWith("Finished:"))
                                      && pending == 0
                                  ? (held > 0
                                      ? "Completed — Retry available"
                                      : failed > 0 ? "Completed with failures" : "Completed")
                                  : phase.startsWith("Paused")
                                      ? "Paused"
                                      : phase.startsWith("Interrupted")
                                              || phase.startsWith("Stopped")
                                          ? "Interrupted"
                                          : phase.startsWith("Waiting")
                                                  || phase.equals("Checking existing thumbnails")
                                                  || QueueControl.activeAccounts == 0
                                              ? "Waiting"
                                              : "Downloading";
    }

    String summary() {
      return String.format(
          Locale.ROOT,
          "Downloaded %d · Existing %d · Failed %d · Skipped %d · Pending %d",
          downloaded,
          existing,
          failed,
          skipped,
          pending);
    }
  }

  static Notification preparing(Context c) {
    channel(c);
    Notification.Builder builder =
        new Notification.Builder(c, "downloads")
            .setSmallIcon(R.drawable.ic_download_status)
            .setContentTitle("INSFAV Plus")
            .setContentText("0%")
            .setStyle(new Notification.BigTextStyle().bigText("0%\nİndirilenler 0"))
            .setProgress(100, 0, false)
            .setOnlyAlertOnce(true)
            .setOngoing(true);
    addActions(c, builder, true);
    return builder.build();
  }

  private static String currentAccount() {
    List<String> active = QueueControl.activeUsernames();
    if (!active.isEmpty()) return active.get(0);
    return QueueControl.lastAccount();
  }

  private static boolean lastAccountCompleted() {
    if (!QueueControl.activeUsernames().isEmpty()) return false;
    String result = QueueControl.lastAccountResult();
    return result.equals("Downloaded") || result.equals("Existing");
  }

  private static CharSequence accountLine(Context c, Progress progress) {
    String username = currentAccount();
    SpannableStringBuilder line =
        new SpannableStringBuilder(progress.percent + "%");
    if (!username.isEmpty()) {
      line.append("  @").append(username);
      if (lastAccountCompleted()) {
        line.append("  ");
        Drawable check = c.getDrawable(R.drawable.ic_account_check);
        if (check != null) {
          int size = Math.round(18 * c.getResources().getDisplayMetrics().density);
          check.setBounds(0, 0, size, size);
          line.append("\uFFFC");
          line.setSpan(
              new ImageSpan(check, ImageSpan.ALIGN_CENTER),
              line.length() - 1,
              line.length(),
              Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else {
          line.append("  ✓");
        }
      }
    }
    return line;
  }

  static Notification create(Context c, String phase) {
    channel(c);
    Map<String, Integer> counts;
    int held;
    try (QueueStore queue = new QueueStore(c)) {
      counts = queue.counts();
      held = queue.held();
    }
    SharedPreferences prefs = SessionState.prefs(c);
    Progress progress =
        new Progress(counts, phase, prefs.getString("blocked", ""), held);
    boolean completed = progress.status.startsWith("Completed"),
        rate = progress.status.equals("Rate Limited"),
        failed = progress.status.equals("Failed"),
        keepAwake = KeepAwakeController.enabled(c);
    boolean terminal =
        completed
            || rate
            || failed
            || progress.status.equals("Interrupted")
            || progress.status.equals("Paused")
            || progress.status.equals("Authentication Required");
    boolean keepAfterCompletion =
        keepAwake && phase.equals("Completed") && progress.status.equals("Completed");
    boolean keepForRecovery =
        keepAwake
            && WorkScheduler.enabled(prefs)
            && (phase.equals("Rate Limited") || phase.startsWith("Paused") || phase.startsWith("Interrupted"));

    PendingIntent open =
        PendingIntent.getActivity(
            c,
            0,
            new Intent(c, MainActivity.class),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

    CharSequence account = accountLine(c, progress);
    String detail = account + "\nİndirilenler " + progress.downloaded;
    int icon =
        rate || progress.status.equals("Authentication Required")
                || progress.status.equals("Completed with failures")
            ? R.drawable.ic_download_warning
            : failed
                ? R.drawable.ic_download_error
                : completed ? R.drawable.ic_download_done : R.drawable.ic_download_status;
    Notification.Builder builder =
        new Notification.Builder(c, "downloads")
            .setSmallIcon(icon)
            .setContentTitle("INSFAV Plus")
            .setContentText(account)
            .setStyle(new Notification.BigTextStyle().bigText(detail))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(!terminal || keepAfterCompletion || keepForRecovery)
            .setAutoCancel(terminal && !keepAfterCompletion && !keepForRecovery)
            .setProgress(100, progress.percent, false);
    if (rate && prefs.getLong("retryAt", 0) > System.currentTimeMillis())
      builder
          .setWhen(prefs.getLong("retryAt", 0))
          .setUsesChronometer(true)
          .setChronometerCountDown(true);
    if (completed && !keepAfterCompletion) builder.setTimeoutAfter(6000);
    addActions(c, builder, !terminal);
    return builder.build();
  }

  private static void addActions(Context c, Notification.Builder builder, boolean includeStop) {
    if (includeStop) {
      PendingIntent stop =
          PendingIntent.getBroadcast(
              c,
              2,
              new Intent(c, QueueControlReceiver.class).setAction("stop"),
              PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
      builder.addAction(new Notification.Action.Builder(null, "Durdur", stop).build());
    }
    boolean enabled = KeepAwakeController.enabled(c);
    PendingIntent toggle =
        PendingIntent.getBroadcast(
            c,
            3,
            new Intent(c, QueueControlReceiver.class).setAction("keep_awake"),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    builder.addAction(
        new Notification.Action.Builder(
                null, enabled ? "Açık tut: Açık" : "Açık tut", toggle)
            .build());
  }

  static synchronized void publish(Context c, int id, String phase) {
    if (BulkControl.disabled(c)) {
      KeepAwakeController.setEnabled(c, false, false);
      clear(c);
      return;
    }

    boolean terminal =
        phase.equals("Completed")
            || phase.startsWith("Finished:")
            || phase.equals("Rate Limited")
            || phase.startsWith("Paused")
            || phase.startsWith("Stopped")
            || phase.startsWith("Interrupted");
    if (terminal) {
      Progress progress;
      Map<String, Integer> counts;
      int held;
      try (QueueStore queue = new QueueStore(c)) {
        counts = queue.counts();
        held = queue.held();
      }
      progress =
          new Progress(counts, phase, SessionState.prefs(c).getString("blocked", ""), held);
      boolean keepAwake = KeepAwakeController.enabled(c);
      boolean keepCompleted =
          phase.equals("Completed") && progress.status.equals("Completed") && keepAwake;
      boolean keepRecoverable =
          keepAwake
              && WorkScheduler.enabled(SessionState.prefs(c))
              && (phase.equals("Rate Limited") || phase.startsWith("Paused") || phase.startsWith("Interrupted"));
      if (!keepCompleted && !keepRecoverable) {
        KeepAwakeController.setEnabled(c, false, false);
        clear(c);
        return;
      }
      try {
        c.getSystemService(NotificationManager.class).notify(id, create(c, phase));
      } catch (RuntimeException ignored) {
      }
      return;
    }

    if (!QueueControl.lock.get()) {
      finish(c);
      return;
    }

    long now = android.os.SystemClock.elapsedRealtime();
    if (now - lastAt < 1000 && phase.equals(lastPhase)) return;
    if (now - lastAt < 1000) return;
    lastAt = now;
    lastPhase = phase;
    try {
      c.getSystemService(NotificationManager.class).notify(id, create(c, phase));
    } catch (RuntimeException ignored) {
    }
  }

  static synchronized void refresh(Context c) {
    if (QueueControl.lock.get()) {
      int id = SessionState.prefs(c).getInt("notificationId", 1);
      String phase = SessionState.prefs(c).getString("state", "Downloading");
      try {
        c.getSystemService(NotificationManager.class).notify(id, create(c, phase));
      } catch (RuntimeException ignored) {
      }
    } else {
      finish(c);
    }
  }

  static void clear(Context c) {
    NotificationManager manager = c.getSystemService(NotificationManager.class);
    manager.cancel(1);
    manager.cancel(2);
    manager.cancel(3);
  }

  static synchronized void finish(Context c) {
    if (QueueControl.lock.get()) return;
    if (!KeepAwakeController.enabled(c) || BulkControl.disabled(c)) {
      clear(c);
      return;
    }
    SharedPreferences prefs = SessionState.prefs(c);
    int id = prefs.getInt("notificationId", 1);
    String phase = prefs.getString("state", "Completed");
    try {
      c.getSystemService(NotificationManager.class).notify(id, create(c, phase));
    } catch (RuntimeException ignored) {
    }
    c.getSystemService(NotificationManager.class).cancel(id == 1 ? 2 : 1);
    c.getSystemService(NotificationManager.class).cancel(3);
  }
}
