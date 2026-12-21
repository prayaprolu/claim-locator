package com.saipranava.claimlocator.core.geocode;

import com.saipranava.claimlocator.core.model.GeoPoint;
import java.util.List;
import java.util.function.Function;

/**
 * The CSV layout loaded into DynamoDB (via S3 import) and into the in-memory store.
 *
 * <p>Key design: partition key = road key, sort key = {@code number#unit#id}, so one Query with
 * {@code begins_with(sk, "15A#")} returns every address at 15A on that road, nationwide.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class AddressImportFormat {

  public static final String PK = "pk";
  public static final String SK = "sk";
  public static final List<String> HEADER =
      List.of(PK, SK, "address", "suburb", "town", "unit", "lat", "lon");

  private AddressImportFormat() {}

  public static String sortKeyPrefix(String number) {
    return number + "#";
  }

  public static List<String> toRow(AddressRecord r) {
    String sk = sortKeyPrefix(r.number()) + (r.unit().isEmpty() ? "-" : r.unit()) + "#" + r.id();
    return List.of(
        r.roadKey(),
        sk,
        r.fullAddress(),
        r.suburb(),
        r.town(),
        r.unit(),
        Double.toString(r.location().lat()),
        Double.toString(r.location().lon()));
  }

  public static AddressRecord fromRow(Function<String, String> column) {
    String pk = column.apply(PK);
    String[] sk = column.apply(SK).split("#", 3);
    String unit = column.apply("unit");
    return new AddressRecord(
        sk.length > 2 ? sk[2] : column.apply(SK),
        column.apply("address"),
        unit == null ? "" : unit,
        sk[0],
        pk,
        column.apply("suburb"),
        column.apply("town"),
        new GeoPoint(
            Double.parseDouble(column.apply("lat")), Double.parseDouble(column.apply("lon"))));
  }
}
