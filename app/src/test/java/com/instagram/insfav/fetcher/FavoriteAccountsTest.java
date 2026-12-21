package com.instagram.insfav.fetcher;

import static org.junit.Assert.*;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FavoriteAccountsTest {
  private FetcherStorageTest harness;
  private Context context;
  private File archive;

  @Before
  public void setUp() throws Exception {
    harness = new FetcherStorageTest();
    harness.setup();
    context = harness.context;
    File selected = new File(harness.provider.root, ".thumbnails");
    assertTrue(selected.mkdir());
    archive = new File(selected, "HDarchive");
    SessionState.prefs(context).edit()
        .putString("directoryId", "root/.thumbnails")
        .commit();
    Fetcher.initialize(context, new Fetcher.Host() {
      @Override public java.util.Collection<String> users() { return java.util.Collections.singleton("example"); }
      @Override public String tree() { return harness.tree.toString(); }
      @Override public String directory() { return "root/.thumbnails"; }
      @Override public long revision() { return 0; }
      @Override public boolean hasImage(String user) { return false; }
      @Override public void imageWritten(String user, Uri uri, String tree) {}
    });
  }

  @Test
  public void savesOriginalBytesDeduplicatesAndKeepsHistoryAfterUnfavorite() throws Exception {
    byte[] first = CodecTest.png(640, 480, android.graphics.Color.BLUE);
    FavoriteAccounts.set(context, "example", true);
    FavoriteAccounts.archive(context, "example", first);
    assertTrue(archive.isDirectory());
    File[] initial = archive.listFiles();
    assertNotNull(initial);
    assertEquals(1, initial.length);
    assertTrue(initial[0].getName().startsWith("example_"));
    assertTrue(initial[0].getName().endsWith(".png"));
    assertArrayEquals(first, Files.readAllBytes(initial[0].toPath()));

    FavoriteAccounts.archive(context, "example", first.clone());
    assertEquals(1, archive.listFiles().length);

    byte[] changed = CodecTest.png(900, 900, android.graphics.Color.RED);
    FavoriteAccounts.archive(context, "example", changed);
    File[] history = archive.listFiles();
    assertNotNull(history);
    assertEquals(2, history.length);
    boolean foundFirst = false, foundChanged = false;
    for (File file : history) {
      byte[] saved = Files.readAllBytes(file.toPath());
      foundFirst |= Arrays.equals(first, saved);
      foundChanged |= Arrays.equals(changed, saved);
    }
    assertTrue(foundFirst);
    assertTrue(foundChanged);

    FavoriteAccounts.set(context, "example", false);
    assertEquals(0, FavoriteAccounts.list(context).size());
    assertEquals(2, archive.listFiles().length);
  }

  @Test
  public void doesNotArchiveNonFavoritesAndRecoversIncompleteSidecar() throws Exception {
    byte[] source = CodecTest.png(640, 480);
    FavoriteAccounts.archive(context, "example", source);
    assertFalse(archive.exists());

    FavoriteAccounts.set(context, "example", true);
    String filename = "example_" + digest(source) + ".png";
    assertTrue(archive.mkdir());
    File partial = new File(archive, filename + ".part");
    Files.write(partial.toPath(), new byte[] {1, 2, 3});
    FavoriteAccounts.archive(context, "example", source);
    assertFalse(partial.exists());
    File[] files = archive.listFiles();
    assertNotNull(files);
    assertEquals(1, files.length);
    assertEquals(filename, files[0].getName());
    assertArrayEquals(source, Files.readAllBytes(files[0].toPath()));
  }

  @Test
  public void favoriteUsernamesRoundTripThroughStandardJsonAndSupportFavoriteOnlyBackup() throws Exception {
    FavoriteAccounts.set(context, "Second.User", true);
    FavoriteAccounts.set(context, "example", true);
    String exported = FavoriteAccounts.withExportedFavorites(
        context, "[{\\"favorite\\":\\"example\\",\\"id\\":7}]");
    org.json.JSONObject root = new org.json.JSONObject(exported);
    assertEquals(2, root.getJSONArray("insfav_plus_favorites").length());
    assertEquals(7, root.getJSONArray("favorite_page_pref").getJSONObject(0).getInt("id"));

    FavoriteAccounts.set(context, "example", false);
    FavoriteAccounts.set(context, "third", true);
    FavoriteAccounts.importFavorites(context, exported);
    assertEquals(java.util.Arrays.asList("example", "second.user"), FavoriteAccounts.list(context));

    String favoriteOnly = FavoriteAccounts.withExportedFavorites(context, "");
    org.json.JSONObject onlyRoot = new org.json.JSONObject(favoriteOnly);
    assertTrue(onlyRoot.has("favorite_page_pref"));
    assertEquals(2, onlyRoot.getJSONArray("insfav_plus_favorites").length());
  }

  private static String digest(byte[] source) throws Exception {
    byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(source);
    StringBuilder value = new StringBuilder();
    for (byte item : hash) value.append(String.format(java.util.Locale.ROOT, "%02x", item & 0xff));
    return value.toString();
  }
}
