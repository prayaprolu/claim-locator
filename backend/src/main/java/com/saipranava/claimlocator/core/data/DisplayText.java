package com.saipranava.claimlocator.core.data;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Cleans free text from partner files before we ever show it to a customer.
 *
 * <p>This is defence in depth: the API serialises with HTML-safe JSON escaping and React escapes on
 * render, but we would still rather not store markup we never intend to display.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class DisplayText {

  private static final Pattern TAG = Pattern.compile("<[^>]*>?");
  private static final Pattern ANGLE = Pattern.compile("[<>]");
  private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
  private static final Pattern WHITESPACE = Pattern.compile("\\s+");

  private DisplayText() {}

  /** Returns a safe, single-line display string (possibly empty), at most {@code maxLength}. */
  public static String clean(String raw, int maxLength) {
    if (raw == null) {
      return "";
    }
    String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
    s = TAG.matcher(s).replaceAll(" ");
    s = ANGLE.matcher(s).replaceAll(" ");
    s = CONTROL.matcher(s).replaceAll(" ");
    s = WHITESPACE.matcher(s).replaceAll(" ").strip();
    return s.length() > maxLength ? s.substring(0, maxLength).strip() : s;
  }

  /** Whitespace-normalised form, used to tell a real change from trimming. */
  static String squash(String raw) {
    return raw == null ? "" : WHITESPACE.matcher(raw).replaceAll(" ").strip();
  }
}
