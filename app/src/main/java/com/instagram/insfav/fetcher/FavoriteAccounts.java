package com.instagram.insfav.fetcher;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.database.Cursor;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Persistent account favorites and an append-only archive of original HD profile bytes. */
public final class FavoriteAccounts {
  private static final String PREFS = "favorite_accounts";
  private static final String KEY = "usernames";
  private static final String EXPORT_KEY = "insfav_plus_favorites";

  private static SharedPreferences prefs(Context context) {
    return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  public static synchronized List<String> list(Context context) {
    JSONArray values;
    try { values = new JSONArray(prefs(context).getString(KEY, "[]")); }
    catch (Exception ignored) { values = new JSONArray(); }
    List<String> result = new ArrayList<>();
    for (int i = 0; i < values.length(); i++) {
      String user = Identity.normalize(values.optString(i));
      if (Identity.valid(user) && !result.contains(user)) result.add(user);
    }
    Collections.sort(result);
    return result;
  }

  public static synchronized boolean contains(Context context, String username) {
    String user = Identity.normalize(username);
    return Identity.valid(user) && list(context).contains(user);
  }

  public static synchronized boolean set(Context context, String username, boolean favorite) {
    String user = Identity.normalize(username);
    if (!Identity.valid(user)) return false;
    List<String> users = list(context);
    boolean changed = favorite ? users.add(user) : users.remove(user);
    if (changed) {
      JSONArray values = new JSONArray();
      for (String item : users) values.put(item);
      prefs(context).edit().putString(KEY, values.toString()).apply();
    }
    return favorite;
  }

  public static synchronized String withExportedFavorites(Context context, String original)
      throws Exception {
    Object parsed;
    if (original == null || original.trim().isEmpty()) {
      parsed = new JSONObject().put("favorite_page_pref", new JSONArray());
    } else {
      parsed = new org.json.JSONTokener(original).nextValue();
    }
    JSONObject root;
    if (parsed instanceof JSONObject) {
      root = (JSONObject) parsed;
    } else if (parsed instanceof JSONArray) {
      root = new JSONObject().put("favorite_page_pref", parsed);
    } else {
      throw new IOException("BACKUP_FORMAT_INVALID");
    }
    return root.put(EXPORT_KEY, new JSONArray(list(context))).toString(2);
  }

  public static synchronized void importFavorites(Context context, String raw) {
    try {
      Object parsed = new org.json.JSONTokener(raw).nextValue();
      if (!(parsed instanceof JSONObject)) return;
      JSONObject root = (JSONObject) parsed;
      if (!root.has(EXPORT_KEY)) return;
      JSONArray values = root.optJSONArray(EXPORT_KEY);
      if (values == null) return;
      JSONArray clean = new JSONArray();
      java.util.LinkedHashSet<String> unique = new java.util.LinkedHashSet<>();
      for (int i = 0; i < values.length(); i++) {
        String user = Identity.normalize(values.optString(i));
        if (Identity.valid(user)) unique.add(user);
      }
      for (String user : unique) clean.put(user);
      prefs(context).edit().putString(KEY, clean.toString()).apply();
    } catch (Exception ignored) { }
  }

  /** Saves original response bytes captured while the caller confirmed this account was favorite. */
  public static synchronized void archive(Context context, String user, byte[] source) throws Exception {
    if (source == null) return;
    if (source.length > 8 * 1024 * 1024 || !ThumbnailCodec.completeContainer(source))
      throw new IOException("HD_ARCHIVE_IMAGE_INVALID");
    Fetcher.Host host = Fetcher.host();
    Uri tree = Uri.parse(host.tree());
    String directoryId = host.directory();
    ContentResolver resolver = context.getContentResolver();
    Uri selected = DocumentsContract.buildDocumentUriUsingTree(tree, directoryId);
    Uri archive = null;
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
        tree, DocumentsContract.getDocumentId(selected));
    try (Cursor cursor = resolver.query(children,
        new String[] {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
      if (cursor == null) throw new IOException("HD_ARCHIVE_LIST_FAILED");
      while (cursor.moveToNext()) {
        if ("HDarchive".equals(cursor.getString(1))
            && DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2))) {
          archive = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
          break;
        }
      }
    }
    if (archive == null) {
      archive = DocumentsContract.createDocument(resolver, selected,
          DocumentsContract.Document.MIME_TYPE_DIR, "HDarchive");
      if (archive == null) throw new IOException("HD_ARCHIVE_CREATE_FAILED");
    }

    String mime = "image/jpeg";
    String extension = ".jpg";
    if (source.length >= 8 && (source[0] & 255) == 137
        && source[1] == 80 && source[2] == 78 && source[3] == 71) {
      mime = "image/png";
      extension = ".png";
    } else if (source.length >= 12
        && "RIFF".equals(new String(source, 0, 4, java.nio.charset.StandardCharsets.US_ASCII))
        && "WEBP".equals(new String(source, 8, 4, java.nio.charset.StandardCharsets.US_ASCII))) {
      mime = "image/webp";
      extension = ".webp";
    }
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(source);
    StringBuilder hex = new StringBuilder();
    for (byte value : digest) {
      hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
    }
    String filename = Identity.outputFilename(user).replaceFirst("\\.webp$", "")
        + "_" + hex + extension;

    Uri existing = findChild(resolver, tree, archive, filename);
    if (existing != null) {
      if (Arrays.equals(source, readOriginal(resolver, existing)))
        return;
      throw new IOException("HD_ARCHIVE_NAME_COLLISION");
    }

    // Write to a deterministic sidecar first. A retry can discard an incomplete sidecar
    // or finish a complete one after process death; the final archive name is never partial.
    String pendingName = filename + ".part";
    Uri pending = findChild(resolver, tree, archive, pendingName);
    if (pending != null && !Arrays.equals(source, readOriginal(resolver, pending))) {
      if (!DocumentsContract.deleteDocument(resolver, pending))
        throw new IOException("HD_ARCHIVE_PARTIAL_CLEANUP_FAILED");
      pending = null;
    }
    if (pending == null) {
      pending = DocumentsContract.createDocument(
          resolver, archive, "application/octet-stream", pendingName);
      if (pending == null) throw new IOException("HD_ARCHIVE_FILE_CREATE_FAILED");
    }
    try (OutputStream output = resolver.openOutputStream(pending, "wt")) {
      if (output == null) throw new IOException("HD_ARCHIVE_WRITE_FAILED");
      output.write(source);
      output.flush();
    }
    if (!Arrays.equals(source, readOriginal(resolver, pending)))
      throw new IOException("HD_ARCHIVE_VERIFY_FAILED");

    Uri committed = DocumentsContract.renameDocument(resolver, pending, filename);
    if (committed == null) throw new IOException("HD_ARCHIVE_RENAME_FAILED");
    try (Cursor cursor = resolver.query(committed,
        new String[] {DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
      if (cursor == null || !cursor.moveToFirst() || !filename.equals(cursor.getString(0)))
        throw new IOException("HD_ARCHIVE_FILENAME_VERIFY_FAILED");
    }
    if (!Arrays.equals(source, readOriginal(resolver, committed)))
      throw new IOException("HD_ARCHIVE_FINAL_VERIFY_FAILED");
  }

  private static Uri findChild(ContentResolver resolver, Uri tree, Uri parent, String name)
      throws IOException {
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
        tree, DocumentsContract.getDocumentId(parent));
    try (Cursor cursor = resolver.query(children,
        new String[] {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
      if (cursor == null) throw new IOException("HD_ARCHIVE_LIST_FAILED");
      while (cursor.moveToNext()) {
        if (name.equals(cursor.getString(1))) {
          return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
        }
      }
    }
    return null;
  }

  private static byte[] readOriginal(ContentResolver resolver, Uri file) throws IOException {
    try (InputStream input = resolver.openInputStream(file);
         ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      if (input == null) throw new IOException("HD_ARCHIVE_READ_FAILED");
      byte[] buffer = new byte[8192];
      int count;
      while ((count = input.read(buffer)) != -1) {
        if (output.size() + count > 8 * 1024 * 1024)
          throw new IOException("HD_ARCHIVE_SIZE_REJECTED");
        output.write(buffer, 0, count);
      }
      return output.toByteArray();
    }
  }

  private FavoriteAccounts() {}
}
