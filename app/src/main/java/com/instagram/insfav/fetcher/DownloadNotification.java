package com.instagram.insfav.fetcher;

import android.app.*;
import android.content.*;
import com.instagram.insfav.MainActivity;
import com.instagram.insfav.R;
import java.util.*;

/** Queue-backed progress and account-level activity. */
final class DownloadNotification {
  private static String t(Context context, String value) {
    return com.instagram.insfav.UiText.text(context, value);
  }

  private static long lastAt;
  private static String lastPhase = "";

  static void channel(Context c) {
    c.getSystemService(NotificationManager.class)
        .createNotificationChannel(
            new NotificationChannel(
                "downloads", "Thumbnail downloads", NotificationManager.IMPORTANCE_LOW));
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
            .setContentTitle("INSFAV Plus · " + t(c, "Thumbnail Fetcher"))
            .setContentText("STARTING · Loading saved queue and index")
            .setProgress(0, 0, true)
            .setOnlyAlertOnce(true)
            .setOngoing(true);
    addKeepAwakeAction(c, builder);
    return builder.build();
  }

  private static String accountActivity(Context c) {
    List<String> active = QueueControl.activeUsernames();
    if (!active.isEmpty()) {
      String line = t(c, "Downloading") + " @" + active.get(0);
      if (active.size() > 1) line += " · +" + (active.size() - 1);
      return line;
    }

    String user = QueueControl.lastAccount();
    if (user.isEmpty()) return "";
    String result = QueueControl.lastAccountResult();
    if (result.equals("Downloaded"))
      return "✓ @" + user + " · " + t(c, "Downloaded");
    if (result.equals("Existing"))
      return "✓ @" + user + " · " + t(c, "Existing");
    if (result.equals("Retry later"))
      return "@" + user + " · " + t(c, "Retry Later");
    if (result.equals("Unavailable"))
      return "@" + user + " · " + t(c, "Unavailable");
    if (result.equals("No image"))
      return "@" + user + " · " + t(c, "Skipped No Image");
    if (result.equals("Paused"))
      return "@" + user + " · " + t(c, "Paused");
    if (result.equals("Waiting"))
      return "@" + user + " · " + t(c, "Waiting");
    return "@" + user + " · " + t(c, "Failed");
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

    String activity = accountActivity(c);
    String compact =
        activity.isEmpty()
            ? t(c, progress.status) + " · " + t(c, "Downloaded") + " " + progress.downloaded
            : activity;
    String detail =
        "Downloaded "
            + progress.downloaded
            + " · Remaining "
            + progress.pending
            + "\nExisting "
            + progress.existing
            + " · Skipped "
            + progress.skipped
            + " · Failed "
            + progress.failed;
    if (!activity.isEmpty()) detail = activity + "\n" + detail;
    if (progress.held > 0) detail += "\n" + progress.held + " saved for manual Retry";

    if (rate) {
      long until = prefs.getLong("retryAt", 0);
      detail +=
          "\n"
              + (prefs.getInt("blockedHttp", 0) == 429 ? "HTTP 429" : "Instagram rate-limit page")
              + (until > 0
                  ? " · Cooldown until "
                      + new java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                          .format(new Date(until))
                  : " · Cooldown duration unknown")
              + "\n"
              + (WorkScheduler.enabled(prefs)
                  ? "Automatic resume scheduled within working hours; Android may defer"
                  : "Resume manually after cooldown");
    }
    if (progress.status.equals("Paused") && prefs.getBoolean("userPaused", false))
      detail += "\nPaused by user; saved progress retained";
    if (failed)
      detail +=
          "\n" + prefs.getString("blocked", "Unknown error") + " · Queue and images preserved";

    int icon =
        rate
                || progress.status.equals("Authentication Required")
                || progress.status.equals("Completed with failures")
            ? R.drawable.ic_download_warning
            : failed
                ? R.drawable.ic_download_error
                : completed ? R.drawable.ic_download_done : R.drawable.ic_download_status;
    Notification.Builder builder =
        new Notification.Builder(c, "downloads")
            .setSmallIcon(icon)
            .setContentTitle("INSFAV Plus · " + t(c, "Thumbnail Fetcher"))
            .setContentText(compact)
            .setStyle(new Notification.BigTextStyle().bigText(detail))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(!terminal || keepAfterCompletion || keepForRecovery)
            .setAutoCancel(terminal && !keepAfterCompletion && !keepForRecovery)
            .setProgress(Math.max(1, progress.total), progress.done, false);
    if (keepAwake) builder.setSubText(t(c, "Keep awake: ON"));
    if (progress.status.equals("Starting")) {
      int total = prefs.getInt("indexTotal", 0), processed = prefs.getInt("indexProcessed", 0);
      builder
          .setProgress(total, processed, total == 0)
          .setContentText(
              total > 0
                  ? "STARTING · Indexing " + processed + " / " + total
                  : "STARTING · Loading persistent index");
    }
    if (rate && prefs.getLong("retryAt", 0) > System.currentTimeMillis())
      builder
          .setWhen(prefs.getLong("retryAt", 0))
          .setUsesChronometer(true)
          .setChronometerCountDown(true);
    if (completed && !keepAfterCompletion) builder.setTimeoutAfter(6000);
    if (!terminal)
      for (String action : new String[] {"pause", "stop"}) {
        PendingIntent control =
            PendingIntent.getBroadcast(
                c,
                action.equals("pause") ? 1 : 2,
                new Intent(c, QueueControlReceiver.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        builder.addAction(
            new Notification.Action.Builder(
                    null, t(c, action.equals("pause") ? "Pause" : "Stop"), control)
                .build());
      }
    addKeepAwakeAction(c, builder);
    return builder.build();
  }

  private static void addKeepAwakeAction(Context c, Notification.Builder builder) {
    boolean enabled = KeepAwakeController.enabled(c);
    PendingIntent toggle =
        PendingIntent.getBroadcast(
            c,
            3,
            new Intent(c, QueueControlReceiver.class).setAction("keep_awake"),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    builder.addAction(
        new Notification.Action.Builder(
                null,
                t(c, enabled ? "Turn keep awake off" : "Keep awake"),
                toggle)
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
    // Account changes are reflected without producing a notification update for every poll.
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
