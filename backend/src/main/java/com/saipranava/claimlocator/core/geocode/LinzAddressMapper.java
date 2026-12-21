package com.saipranava.claimlocator.core.geocode;

import com.saipranava.claimlocator.core.model.GeoPoint;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Maps one row of the LINZ "NZ Addresses" CSV export to an {@link AddressRecord}.
 *
 * <p>Header-driven so a column re-order in the LINZ export does not matter. If the export has the
 * split number columns ({@code unit_value}, {@code address_number}, ...) they are used; otherwise
 * {@code full_address_number} ("2/15A") is parsed. NZGD2000 coordinates are used as WGS 84: the two
 * datums differ by well under a metre in New Zealand.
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
          "town_city",
          "gd2000_xcoord",
          "gd2000_ycoord");

  private LinzAddressMapper() {}

  /**
   * @param column returns the value of a column, or null if the export has no such column
   * @return the record, or empty if the row has no road (e.g. water addresses) or bad coordinates
   */
  public static Optional<AddressRecord> map(Function<String, String> column) {
    String road = trim(column.apply("full_road_name"));
    String id = trim(column.apply("address_id"));
    if (road.isEmpty() || id.isEmpty()) {
      return Optional.empty();
    }

    String unit;
    String number;
    String splitNumber = trim(column.apply("address_number"));
    if (!splitNumber.isEmpty()) {
      unit = trim(column.apply("unit_value"));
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

    GeoPoint point;
    try {
      point =
          new GeoPoint(
              Double.parseDouble(trim(column.apply("gd2000_ycoord"))),
              Double.parseDouble(trim(column.apply("gd2000_xcoord"))));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
    if (!point.isInNewZealand()) {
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
            point));
  }

  public static Optional<AddressRecord> map(Map<String, String> row) {
    return map(row::get);
  }

  private static String trim(String s) {
    return s == null ? "" : s.strip();
  }
}
