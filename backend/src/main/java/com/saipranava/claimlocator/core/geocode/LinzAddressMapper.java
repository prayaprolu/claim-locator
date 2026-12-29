package com.saipranava.claimlocator.core.geocode;

import com.saipranava.claimlocator.core.model.GeoPoint;
import java.io.IOException;
import java.io.PushbackReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps one row of the LINZ "NZ Addresses" CSV export to an {@link AddressRecord}.
 *
 * <p>Header-driven so a column re-order in the LINZ export does not matter. If the export has the
 * split number columns ({@code unit}, {@code address_number}, ...) they are used; otherwise {@code
 * full_address_number} ("2/15A") is parsed. The location comes from the {@code WKT} column LINZ
 * writes for geometry, or from {@code gd2000_xcoord}/{@code gd2000_ycoord} (sample file). NZGD2000
 * is used as WGS 84: the two differ by a metre or two at most, far below zone precision.
 *
 * <p>Addresses LINZ marks "Proposed" are left out: they are not in official use yet, so confirming
 * one could be wrong. The customer sees "not found" instead.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class LinzAddressMapper {

  public static final List<String> REQUIRED_COLUMNS =
      List.of(
          "address_id",
          "full_address_number",
          "full_road_name",
          "full_address",
          "suburb_locality",
          "town_city");

  private static final String WKT = "WKT";
  private static final String X = "gd2000_xcoord";
  private static final String Y = "gd2000_ycoord";
  private static final Pattern WKT_POINT =
      Pattern.compile("POINT\\s*\\(\\s*(\\S+)\\s+([^\\s)]+)\\s*\\)", Pattern.CASE_INSENSITIVE);

  private LinzAddressMapper() {}

  /** Columns the file needs but does not have; empty if it can be imported. */
  public static List<String> missingColumns(Set<String> header) {
    List<String> missing = new ArrayList<>(REQUIRED_COLUMNS);
    missing.removeAll(header);
    if (!header.contains(WKT) && !(header.contains(X) && header.contains(Y))) {
      missing.add(WKT);
    }
    return missing;
  }

  /** LINZ exports start with a UTF-8 byte order mark, which would corrupt the first header. */
  public static Reader withoutByteOrderMark(Reader reader) throws IOException {
    PushbackReader in = new PushbackReader(reader, 1);
    int first = in.read();
    if (first >= 0 && first != '\uFEFF') {
      in.unread(first);
    }
    return in;
  }

  /**
   * @param column returns the value of a column, or null if the export has no such column
   * @return the record, or empty if the row is only proposed, has no road or has bad coordinates
   */
  public static Optional<AddressRecord> map(Function<String, String> column) {
    String road = trim(column.apply("full_road_name"));
    String id = trim(column.apply("address_id"));
    boolean proposed = trim(column.apply("address_lifecycle")).equalsIgnoreCase("Proposed");
    if (road.isEmpty() || id.isEmpty() || proposed) {
      return Optional.empty();
    }

    String unit;
    String number;
    String splitNumber = trim(column.apply("address_number"));
    if (!splitNumber.isEmpty()) {
      unit = trim(column.apply("unit"));
      number = splitNumber + trim(column.apply("address_number_suffix"));
      String high = trim(column.apply("address_number_high"));
      if (!high.isEmpty()) {
        number = number + "-" + high;
      }
    } else {
      String full = trim(column.apply("full_address_number"));
      int slash = full.lastIndexOf('/');
      unit = slash < 0 ? "" : full.substring(0, slash).strip();
      number = slash < 0 ? full : full.substring(slash + 1).strip();
    }
    if (number.isEmpty()) {
      return Optional.empty();
    }

    Optional<GeoPoint> point = location(column).filter(GeoPoint::isInNewZealand);
    if (point.isEmpty()) {
      return Optional.empty();
    }

    return Optional.of(
        new AddressRecord(
            id,
            trim(column.apply("full_address")),
            AddressNormaliser.numberKey(unit),
            AddressNormaliser.numberKey(number),
            AddressNormaliser.roadKey(road),
            trim(column.apply("suburb_locality")),
            trim(column.apply("town_city")),
            point.get()));
  }

  public static Optional<AddressRecord> map(Map<String, String> row) {
    return map(row::get);
  }

  private static Optional<GeoPoint> location(Function<String, String> column) {
    String x = trim(column.apply(X));
    String y = trim(column.apply(Y));
    Matcher wkt = WKT_POINT.matcher(trim(column.apply(WKT)));
    if (wkt.matches()) {
      x = wkt.group(1);
      y = wkt.group(2);
    }
    try {
      double lon = Double.parseDouble(x);
      // LINZ writes some layers with 0-360 longitudes, so the Chatham Islands can appear as 183.5.
      return Optional.of(new GeoPoint(Double.parseDouble(y), lon > 180 ? lon - 360 : lon));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }

  private static String trim(String s) {
    return s == null ? "" : s.strip();
  }
}
