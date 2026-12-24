package com.instagram.insfav;

import android.app.*;
import android.content.*;
import android.os.*;
import android.webkit.WebView;
import android.view.MotionEvent;
import android.view.InputDevice;
import com.instagram.insfav.fetcher.FavoriteAccounts;
import com.instagram.insfav.fetcher.Fetcher;
import java.util.List;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Real bridge → authoritative missing list → Android clipboard; synthetic app data only. */
public final class UiDeviceChecks {
  public static void run(Instrumentation instrumentation) throws Exception {
    Context c = instrumentation.getTargetContext();
    Store store = Store.get(c);
    String before = store.original();
    List<String> favoritesBefore = FavoriteAccounts.list(c);
    FavoriteAccounts.set(c, "fixture_one", false);
    Activity activity = null;
    String expected = "fixture_one\nfixture_two\nfixture_three";
    try {
      store.importDocument(
          "[{\"name\":\"Folder"
              + " A\",\"items\":[{\"pageId\":\"fixture_one\"},{\"pageId\":\"fixture_two\"}]},{\"name\":\"Folder"
              + " B\",\"items\":[{\"pageId\":\"@FIXTURE_ONE\"},{\"pageId\":\"fixture_three\"}]}]");
      activity =
          instrumentation.startActivitySync(
              new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      Field field = MainActivity.class.getDeclaredField("web");
      field.setAccessible(true);
      WebView web = (WebView) field.get(activity);
      java.util.concurrent.atomic.AtomicBoolean ready =
          new java.util.concurrent.atomic.AtomicBoolean();
      long deadline = SystemClock.elapsedRealtime() + 15000;
      while (!ready.get() && SystemClock.elapsedRealtime() < deadline) {
        instrumentation.runOnMainSync(
            () ->
                web.evaluateJavascript(
                    "!!window.request && document.getElementById('splash').hidden",
                    value -> ready.set("true".equals(value))));
        Thread.sleep(100);
      }
      if (!ready.get()) throw new AssertionError("App bridge not ready");

      // Exercise the actual WebView heart -> Android bridge -> persistent favorites path.
      instrumentation.runOnMainSync(
          () ->
              web.evaluateJavascript(
                  "document.getElementById('viewer').hidden=false;viewerUser='fixture_one';updateViewerFavorite();document.getElementById('viewer-favorite').click()",
                  null));
      deadline = SystemClock.elapsedRealtime() + 5000;
      while (!FavoriteAccounts.contains(c, "fixture_one")
          && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50);
      if (!FavoriteAccounts.contains(c, "fixture_one"))
        throw new AssertionError("HD Viewer favorite did not persist through the native bridge");
      if (!awaitWebBoolean(
          instrumentation, web,
          "document.getElementById('viewer-favorite').getAttribute('aria-pressed')==='true'", 5000))
        throw new AssertionError("HD Viewer did not receive the native favorite state");

      JSONObject favoriteBackup =
          new JSONObject(FavoriteAccounts.withExportedFavorites(c, store.original()));
      JSONArray exportedFavorites = favoriteBackup.getJSONArray("insfav_plus_favorites");
      boolean exportedFavorite = false;
      for (int i = 0; i < exportedFavorites.length(); i++)
        exportedFavorite |= "fixture_one".equals(exportedFavorites.optString(i));
      if (!exportedFavorite) throw new AssertionError("Favorite missing from JSON backup");

      java.util.concurrent.atomic.AtomicReference<String> palette =
          new java.util.concurrent.atomic.AtomicReference<>();
      java.util.concurrent.CountDownLatch paletteReady = new java.util.concurrent.CountDownLatch(1);
      instrumentation.runOnMainSync(
          () ->
              web.evaluateJavascript(
                  "(()=>{const heart=document.querySelector('#viewer-favorite svg'),filter=document.querySelector('#favorites-filter svg'),sample=document.createElement('span');document.body.append(sample);sample.style.color='var(--text)';const white=getComputedStyle(sample).color;sample.style.color='var(--danger)';const danger=getComputedStyle(sample).color;sample.remove();const rect=heart.getBoundingClientRect(),caption=document.getElementById('viewer-caption').getBoundingClientRect(),style=getComputedStyle(heart),filterStyle=getComputedStyle(filter);return [white,danger,style.fill,style.stroke,filterStyle.fill,filterStyle.stroke,rect.width,rect.left+rect.width/2,innerWidth/2,caption.top-(rect.top+rect.height/2),parseFloat(style.strokeWidth),parseFloat(filterStyle.strokeWidth),heart.querySelector('path')?.getAttribute('d'),filter.querySelector('path')?.getAttribute('d')]})()",
                  value -> { palette.set(value); paletteReady.countDown(); }));
      if (!paletteReady.await(5, java.util.concurrent.TimeUnit.SECONDS))
        throw new AssertionError("Favorite star palette was not readable");
      JSONArray colors = new JSONArray(palette.get());
      String heartPath = "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21l7.78-7.55 1.06-1.06a5.5 5.5 0 0 0 0-7.78Z";
      if (!"rgb(255, 255, 255)".equals(colors.getString(0))
          || !colors.getString(1).equals(colors.getString(2))
          || !colors.getString(1).equals(colors.getString(3))
          || !colors.getString(1).equals(colors.getString(4))
          || !colors.getString(1).equals(colors.getString(5))
          || colors.getDouble(6) != 40.0
          || Math.abs(colors.getDouble(7) - colors.getDouble(8)) > 1.0
          || colors.getDouble(9) < 120.0 || colors.getDouble(9) > 132.0
          || Math.abs(colors.getDouble(10) - 1.8) > 0.05
          || Math.abs(colors.getDouble(11) - 1.5) > 0.05
          || !heartPath.equals(colors.getString(12))
          || !heartPath.equals(colors.getString(13)))
        throw new AssertionError("Favorite hearts do not match the shared Add/Delete palette, size, position and stroke: " + colors);

      instrumentation.runOnMainSync(
          () -> web.evaluateJavascript("document.getElementById('viewer-favorite').click()", null));
      deadline = SystemClock.elapsedRealtime() + 5000;
      while (FavoriteAccounts.contains(c, "fixture_one")
          && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50);
      if (FavoriteAccounts.contains(c, "fixture_one"))
        throw new AssertionError("HD Viewer favorite could not be removed");
      if (!awaitWebBoolean(
          instrumentation, web,
          "document.getElementById('viewer-favorite').getAttribute('aria-pressed')==='false'", 5000))
        throw new AssertionError("HD Viewer did not receive the unfavorite state");
      java.util.concurrent.atomic.AtomicReference<String> unselected =
          new java.util.concurrent.atomic.AtomicReference<>();
      java.util.concurrent.CountDownLatch unselectedReady = new java.util.concurrent.CountDownLatch(1);
      instrumentation.runOnMainSync(
          () ->
              web.evaluateJavascript(
                  "(()=>{const star=document.querySelector('#viewer-favorite svg');return [getComputedStyle(star).fill,getComputedStyle(star).stroke]})()",
                  value -> { unselected.set(value); unselectedReady.countDown(); }));
      if (!unselectedReady.await(5, java.util.concurrent.TimeUnit.SECONDS))
        throw new AssertionError("Unselected favorite heart could not be checked");
      JSONArray whiteOutline = new JSONArray(unselected.get());
      if (!"none".equals(whiteOutline.getString(0))
          || !"rgb(255, 255, 255)".equals(whiteOutline.getString(1)))
        throw new AssertionError("Unselected favorite heart is not a white outline");
      instrumentation.runOnMainSync(() -> web.evaluateJavascript("closeViewer()", null));
      if (!awaitWebBoolean(
          instrumentation, web, "document.getElementById('viewer').hidden", 3000))
        throw new AssertionError("HD Viewer did not close after device favorite smoke test");

      // Exercise a system-injected touchscreen gesture through the actual Android WebView pipeline.
      java.util.concurrent.atomic.AtomicReference<String> matrixPoint =
          new java.util.concurrent.atomic.AtomicReference<>("null");
      long matrixDeadline = SystemClock.elapsedRealtime() + 5000;
      while ("null".equals(matrixPoint.get()) && SystemClock.elapsedRealtime() < matrixDeadline) {
        instrumentation.runOnMainSync(
            () -> web.evaluateJavascript(
                "(()=>{opened.add(0);applyViewMode(2);const avatar=[...document.querySelectorAll('.matrix-row .avatar')].find(node=>node.dataset.user==='fixture_one');if(!avatar)return null;const rect=avatar.getBoundingClientRect();return [rect.left+rect.width/2,rect.top+rect.height/2,innerWidth,innerHeight,typeof avatar.ontouchstart]})()",
                value -> matrixPoint.set(value)));
        if ("null".equals(matrixPoint.get())) Thread.sleep(100);
      }
      if ("null".equals(matrixPoint.get()))
        throw new AssertionError("Matrix fixture avatar could not be mounted in the WebView");
      JSONArray point = new JSONArray(matrixPoint.get());
      if (!"function".equals(point.getString(4)))
        throw new AssertionError("Matrix avatar did not register its native touchstart handler");
      java.util.concurrent.atomic.AtomicReference<int[]> webGeometry =
          new java.util.concurrent.atomic.AtomicReference<>(new int[4]);
      instrumentation.runOnMainSync(() -> {
        int[] location = new int[2];
        web.getLocationOnScreen(location);
        webGeometry.set(new int[] {location[0], location[1], web.getWidth(), web.getHeight()});
      });
      int[] geometry = webGeometry.get();
      float cssToScreen = (float) geometry[2] / (float) point.getDouble(2);
      float touchX = geometry[0] + (float) point.getDouble(0) * cssToScreen;
      float touchY = geometry[1] + (float) point.getDouble(1) * cssToScreen;
      if (touchX < geometry[0] || touchX >= geometry[0] + geometry[2]
          || touchY < geometry[1] || touchY >= geometry[1] + geometry[3])
        throw new AssertionError(
            "Matrix touch point is outside the WebView: point=" + point
                + ", geometry=" + java.util.Arrays.toString(geometry)
                + ", cssToScreen=" + cssToScreen);
      instrumentation.runOnMainSync(
          () -> web.evaluateJavascript(
              "(()=>{window.__matrixTouchProbe={starts:0,targetAvatar:false};document.addEventListener('touchstart',event=>{window.__matrixTouchProbe.starts++;window.__matrixTouchProbe.targetAvatar=!!event.target.closest('.matrix-row .avatar')},true)})()",
              null));
      long downTime = SystemClock.uptimeMillis();
      MotionEvent down = MotionEvent.obtain(
          downTime, downTime, MotionEvent.ACTION_DOWN, touchX, touchY, 0);
      boolean downInjected;
      try {
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        downInjected = instrumentation.getUiAutomation().injectInputEvent(down, true);
      } finally { down.recycle(); }
      if (!downInjected)
        throw new AssertionError("Android rejected the matrix avatar ACTION_DOWN event");
      if (!awaitWebBoolean(
          instrumentation, web, "window.__matrixTouchProbe.starts>0", 1500))
        throw new AssertionError(
            "Android touch did not reach WebView: point=" + point
                + ", geometry=" + java.util.Arrays.toString(geometry)
                + ", cssToScreen=" + cssToScreen);
      if (!awaitWebBoolean(
          instrumentation, web, "window.__matrixTouchProbe.targetAvatar===true", 1000))
        throw new AssertionError("Android touch reached WebView but missed the matrix avatar");
      // Measure the early-release checkpoint from ACTION_DOWN, not from the later
      // JavaScript acknowledgement; otherwise instrumentation latency can cross 1s.
      while (SystemClock.uptimeMillis() < downTime + 800) Thread.sleep(10);
      if (FavoriteAccounts.contains(c, "fixture_one"))
        throw new AssertionError("Matrix favorite triggered before the one-second hold threshold");
      Thread.sleep(350);
      long favoriteDeadline = SystemClock.elapsedRealtime() + 2000;
      while (!FavoriteAccounts.contains(c, "fixture_one")
          && SystemClock.elapsedRealtime() < favoriteDeadline) Thread.sleep(50);
      if (!FavoriteAccounts.contains(c, "fixture_one"))
        throw new AssertionError("A one-second Android WebView touch did not persist the matrix favorite");
      if (!awaitWebBoolean(
          instrumentation, web,
          "document.querySelector('.matrix-row .avatar[data-user=\\\"fixture_one\\\"]').classList.contains('favorite-confirm')",
          1000))
        throw new AssertionError("Android matrix long-press did not show the inward heart confirmation");
      long upTime = SystemClock.uptimeMillis();
      MotionEvent up = MotionEvent.obtain(
          downTime, upTime, MotionEvent.ACTION_UP, touchX, touchY, 0);
      try {
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (!instrumentation.getUiAutomation().injectInputEvent(up, true))
          throw new AssertionError("Android rejected the matrix avatar ACTION_UP event");
      } finally { up.recycle(); }
      if (!awaitWebBoolean(
          instrumentation, web, "document.getElementById('viewer').hidden", 2000))
        throw new AssertionError("Matrix long-press also opened the HD Viewer");

      // The favorite action starts an HD request in production. Release that test request
      // before running the unrelated manual-cookie clipboard fixture.
      Fetcher.closeViewer();
      instrumentation.runOnMainSync(
          () -> web.evaluateJavascript("request('copy-missing-users')", null));
      java.util.concurrent.atomic.AtomicReference<String> actual =
          new java.util.concurrent.atomic.AtomicReference<>("");
      deadline = SystemClock.elapsedRealtime() + 10000;
      while (!expected.equals(actual.get()) && SystemClock.elapsedRealtime() < deadline) {
        instrumentation.runOnMainSync(
            () -> {
              ClipData clip = c.getSystemService(ClipboardManager.class).getPrimaryClip();
              if (clip != null && clip.getItemCount() > 0)
                actual.set(clip.getItemAt(0).coerceToText(c).toString());
            });
        Thread.sleep(100);
      }
      if (!expected.equals(actual.get()))
        throw new AssertionError(
            "Clipboard must contain exactly three unique usernames and no folders");
      CookiePasteDeviceCheck.run(instrumentation,c,web);
      JSONObject proof=
          new JSONObject()
              .put("sdk", Build.VERSION.SDK_INT)
              .put("nativeBridgeClipboardVerified", true).put("manualCookiePasteVerified", true).put("bulkDisableVerified",true)
              .put("favoriteNativeBridgeVerified", true).put("favoriteJsonExportVerified", true)
              .put("favoriteHeartPaletteVerified", true)
              .put("matrixFavoriteOneSecondTouchVerified", true)
              .put("copiedUsernames", 3)
              .put("folderNamesExcluded", true)
              .put("duplicatesRemoved", true)
              .put("fixture", true);
      try (FileOutputStream out = c.openFileOutput("polish-ui.json", Context.MODE_PRIVATE)) {
        out.write(proof.toString(2).getBytes(StandardCharsets.UTF_8));
      }
      Bundle status = new Bundle();
      status.putString("stream", "POLISH_UI_OK " + proof + "\n");
      instrumentation.sendStatus(0, status);
    } finally {
      for (String user : FavoriteAccounts.list(c)) FavoriteAccounts.set(c, user, false);
      for (String user : favoritesBefore) FavoriteAccounts.set(c, user, true);
      if (before.isEmpty()) store.clearDocument();
      else store.importDocument(before);
      if (activity != null) {
        Activity current = activity;
        instrumentation.runOnMainSync(current::finish);
      }
    }
  }

  private static boolean awaitWebBoolean(
      Instrumentation instrumentation, WebView web, String expression, long timeoutMs)
      throws InterruptedException {
    java.util.concurrent.atomic.AtomicBoolean value = new java.util.concurrent.atomic.AtomicBoolean();
    long deadline = SystemClock.elapsedRealtime() + timeoutMs;
    while (!value.get() && SystemClock.elapsedRealtime() < deadline) {
      instrumentation.runOnMainSync(
          () -> web.evaluateJavascript(expression, result -> value.set("true".equals(result))));
      if (!value.get()) Thread.sleep(50);
    }
    return value.get();
  }

  private UiDeviceChecks() {}
}
