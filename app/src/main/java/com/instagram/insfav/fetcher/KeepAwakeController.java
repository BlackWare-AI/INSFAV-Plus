package com.instagram.insfav.fetcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.PowerManager;

/** User-controlled partial wake lock, exposed as a real notification action. */
final class KeepAwakeController {
  private static final String PREF = "keepAwake";
  private static final String TAG = "INSFAV Plus:ThumbnailFetcher";
  private static PowerManager.WakeLock wakeLock;

  static boolean enabled(Context context) {
    return SessionState.prefs(context).getBoolean(PREF, false);
  }

  static synchronized void restore(Context context) {
    SharedPreferences prefs = SessionState.prefs(context);
    if (prefs.getBoolean(PREF, false) && !BulkControl.disabled(context)) {
      acquire(context);
    } else {
      prefs.edit().putBoolean(PREF, false).apply();
      release();
    }
  }

  static synchronized void toggle(Context context) {
    setEnabled(context, !enabled(context), true);
  }

  static synchronized void setEnabled(Context context, boolean enabled, boolean refresh) {
    if (enabled && BulkControl.disabled(context)) enabled = false;
    SharedPreferences prefs = SessionState.prefs(context);
    if (!prefs.edit().putBoolean(PREF, enabled).commit())
      throw new IllegalStateException("Keep-awake preference could not be saved");
    if (enabled) {
      acquire(context);
      WorkScheduler.recovery(context);
      if (!QueueControl.lock.get() && SessionState.userStarted(context))
        WorkScheduler.plan(context, false);
    } else {
      release();
      if (!prefs.getBoolean("background", false) && !QueueControl.lock.get())
        WorkScheduler.cancel(context);
    }
    if (refresh) DownloadNotification.refresh(context);
  }

  private static void acquire(Context context) {
    PowerManager manager = context.getSystemService(PowerManager.class);
    if (manager == null) return;
    if (wakeLock == null || !wakeLock.isHeld()) {
      wakeLock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG);
      wakeLock.setReferenceCounted(false);
    }
    if (!wakeLock.isHeld()) wakeLock.acquire();
  }

  private static void release() {
    if (wakeLock != null) {
      if (wakeLock.isHeld()) wakeLock.release();
      wakeLock = null;
    }
  }

  private KeepAwakeController() {}
}
