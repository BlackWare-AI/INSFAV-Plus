package com.instagram.insfav;

import android.app.*;
import android.content.*;
import android.os.*;
import android.webkit.WebView;
import com.instagram.insfav.fetcher.FavoriteAccounts;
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

      // Exercise the actual WebView star -> Android bridge -> persistent favorites path.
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
                  "(()=>{const star=document.querySelector('#viewer-favorite svg'),filter=document.querySelector('#favorites-filter svg'),sample=document.createElement('span');document.body.append(sample);sample.style.color='var(--text)';const white=getComputedStyle(sample).color;sample.style.color='var(--danger)';const danger=getComputedStyle(sample).color;sample.remove();const rect=star.getBoundingClientRect(),caption=document.getElementById('viewer-caption').getBoundingClientRect();return [white,danger,getComputedStyle(star).fill,getComputedStyle(star).stroke,getComputedStyle(filter).fill,rect.width,rect.left+rect.width/2,innerWidth/2,caption.top-(rect.top+rect.height/2)]})()",
                  value -> { palette.set(value); paletteReady.countDown(); }));
      if (!paletteReady.await(5, java.util.concurrent.TimeUnit.SECONDS))
        throw new AssertionError("Favorite star palette was not readable");
      JSONArray colors = new JSONArray(palette.get());
      if (!"rgb(255, 255, 255)".equals(colors.getString(0))
          || !colors.getString(1).equals(colors.getString(2))
          || !colors.getString(1).equals(colors.getString(3))
          || !colors.getString(1).equals(colors.getString(4))
          || colors.getDouble(5) != 30.0
          || Math.abs(colors.getDouble(6) - colors.getDouble(7)) > 1.0
          || colors.getDouble(8) < 80.0 || colors.getDouble(8) > 120.0)
        throw new AssertionError("Favorite star does not match the shared Add/Delete palette: " + colors);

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
        throw new AssertionError("Unselected favorite star could not be checked");
      JSONArray whiteOutline = new JSONArray(unselected.get());
      if (!"none".equals(whiteOutline.getString(0))
          || !"rgb(255, 255, 255)".equals(whiteOutline.getString(1)))
        throw new AssertionError("Unselected favorite star is not a white outline");
      instrumentation.runOnMainSync(() -> web.evaluateJavascript("closeViewer()", null));
      if (!awaitWebBoolean(
          instrumentation, web, "document.getElementById('viewer').hidden", 3000))
        throw new AssertionError("HD Viewer did not close after device favorite smoke test");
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
              .put("favoriteStarPaletteVerified", true)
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
