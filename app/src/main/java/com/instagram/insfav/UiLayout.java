package com.instagram.insfav;

import android.content.Context;
import java.io.IOException;

/** Zero keeps the original list; other values select matrix columns. */
public final class UiLayout {
  public static int choice(Context c) {
    return c.getSharedPreferences("plus-ui", 0).getInt("columns", 0);
  }

  public static void save(Context c, int columns) throws IOException {
    if (columns != 0 && columns != 2 && columns != 3 && columns != 4 && columns != 5)
      throw new IOException("Unsupported view mode");
    if (!c.getSharedPreferences("plus-ui", 0).edit().putInt("columns", columns).commit())
      throw new IOException("View mode could not be saved");
  }

  public static int folderChoice(Context c) {return FolderLayout.choice(c);}
  public static void saveFolder(Context c,int columns)throws IOException {FolderLayout.save(c,columns);}

  /** 0 keeps the current Plus scrollbar; 1 selects the compact INSFAV scrollbar. */
  public static int scrollStyleChoice(Context c) {
    return c.getSharedPreferences("plus-ui", 0).getInt("scrollStyle", 0);
  }

  public static void saveScrollStyle(Context c, int style) throws IOException {
    if (style != 0 && style != 1) throw new IOException("Unsupported scroll bar style");
    if (!c.getSharedPreferences("plus-ui", 0).edit().putInt("scrollStyle", style).commit())
      throw new IOException("Scroll bar style could not be saved");
  }
  private UiLayout() {}
}
