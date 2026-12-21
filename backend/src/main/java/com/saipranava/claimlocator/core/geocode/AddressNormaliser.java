package com.saipranava.claimlocator.core.geocode;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns address text into comparable keys. The same code normalises the LINZ data at import time
 * and the customer's input at request time, so the two always agree.
 *
 * <p>Rules: strip diacritics (Tī Rākau → TI RAKAU), upper-case, drop punctuation except the number
 * separators {@code /} and {@code -}, and canonicalise the road type (Street/St → ST).
 *
 * @author Sai Pranava Rayaprolu
 */
public final class AddressNormaliser {

  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern HYPHEN_IN_WORDS = Pattern.compile("(?<=[A-Z])-|-(?=[A-Z])");
  private static final Pattern NOT_ALLOWED = Pattern.compile("[^A-Z0-9/\\-, ]");
  private static final Pattern SPACES = Pattern.compile("\\s+");

  /** Road type spellings (full and abbreviated) mapped to one canonical abbreviation. */
  static final Map<String, String> ROAD_TYPES =
      Map.ofEntries(
          Map.entry("STREET", "ST"),
          Map.entry("ST", "ST"),
          Map.entry("ROAD", "RD"),
          Map.entry("RD", "RD"),
          Map.entry("AVENUE", "AVE"),
          Map.entry("AVE", "AVE"),
          Map.entry("AV", "AVE"),
          Map.entry("DRIVE", "DR"),
          Map.entry("DR", "DR"),
          Map.entry("PLACE", "PL"),
          Map.entry("PL", "PL"),
          Map.entry("CRESCENT", "CRES"),
          Map.entry("CRES", "CRES"),
          Map.entry("CR", "CRES"),
          Map.entry("TERRACE", "TCE"),
          Map.entry("TCE", "TCE"),
          Map.entry("LANE", "LN"),
          Map.entry("LN", "LN"),
          Map.entry("COURT", "CT"),
          Map.entry("CT", "CT"),
          Map.entry("CLOSE", "CL"),
          Map.entry("CL", "CL"),
          Map.entry("GROVE", "GR"),
          Map.entry("GR", "GR"),
          Map.entry("HIGHWAY", "HWY"),
          Map.entry("HWY", "HWY"),
          Map.entry("PARADE", "PDE"),
          Map.entry("PDE", "PDE"),
          Map.entry("BOULEVARD", "BLVD"),
          Map.entry("BLVD", "BLVD"),
          Map.entry("SQUARE", "SQ"),
          Map.entry("SQ", "SQ"),
          Map.entry("ESPLANADE", "ESP"),
          Map.entry("ESP", "ESP"),
          Map.entry("HEIGHTS", "HTS"),
          Map.entry("HTS", "HTS"),
          Map.entry("PROMENADE", "PROM"),
          Map.entry("PROM", "PROM"),
          Map.entry("TRACK", "TRK"),
          Map.entry("TRK", "TRK"),
          Map.entry("GARDENS", "GDNS"),
          Map.entry("GDNS", "GDNS"),
          Map.entry("CIRCLE", "CIR"),
          Map.entry("CIR", "CIR"),
          Map.entry("GREEN", "GRN"),
          Map.entry("GRN", "GRN"),
          Map.entry("WAY", "WAY"),
          Map.entry("RISE", "RISE"),
          Map.entry("VIEW", "VIEW"),
          Map.entry("WALK", "WALK"),
          Map.entry("QUAY", "QUAY"),
          Map.entry("MEWS", "MEWS"),
          Map.entry("GLEN", "GLEN"),
          Map.entry("LOOP", "LOOP"),
          Map.entry("PATH", "PATH"),
          Map.entry("ROW", "ROW"),
          Map.entry("MALL", "MALL"));

  /** Suffixes that can follow a road type, e.g. "Queen Street East". */
  static final Set<String> ROAD_SUFFIXES =
      Set.of("NORTH", "SOUTH", "EAST", "WEST", "EXTENSION", "UPPER", "LOWER");

  private AddressNormaliser() {}

  /** Upper-case, diacritic-free, punctuation-free text. Commas are kept as separate tokens. */
  public static String text(String raw) {
    if (raw == null) {
      return "";
    }
    String s = Normalizer.normalize(raw, Normalizer.Form.NFD);
    s = MARKS.matcher(s).replaceAll("").toUpperCase(Locale.ROOT);
    s = HYPHEN_IN_WORDS.matcher(s).replaceAll(" ");
    s = NOT_ALLOWED.matcher(s).replaceAll(" ");
    s = s.replace(",", " , ");
    return SPACES.matcher(s).replaceAll(" ").strip();
  }

  /** Text tokens without commas. */
  public static List<String> words(String raw) {
    String t = text(raw).replace(",", " ").strip();
    return t.isEmpty() ? List.of() : Arrays.asList(SPACES.split(t));
  }

  /** Canonical road key, e.g. "Tī Rākau Drive" → "TI RAKAU DR". */
  public static String roadKey(String roadName) {
    return roadKey(words(roadName));
  }

  static String roadKey(List<String> tokens) {
    String[] t = tokens.toArray(String[]::new);
    int typeAt = t.length - 1;
    if (t.length > 2
        && ROAD_SUFFIXES.contains(t[typeAt])
        && ROAD_TYPES.containsKey(t[typeAt - 1])) {
      typeAt--;
    }
    if (typeAt > 0 && ROAD_TYPES.containsKey(t[typeAt])) {
      t[typeAt] = ROAD_TYPES.get(t[typeAt]);
    }
    return String.join(" ", t);
  }

  /** Canonical street number key, e.g. "15a" → "15A". */
  public static String numberKey(String number) {
    return number == null ? "" : number.strip().toUpperCase(Locale.ROOT).replace(" ", "");
  }
}
