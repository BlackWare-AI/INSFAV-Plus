package com.instagram.insfav.fetcher;

import android.content.*;

public final class QueueControlReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context c, Intent intent) {
    if (intent != null && "keep_awake".equals(intent.getAction())) {
      KeepAwakeController.toggle(c);
      return;
    }
    QueueControl.pause(c, intent != null && "stop".equals(intent.getAction()));
  }
}
