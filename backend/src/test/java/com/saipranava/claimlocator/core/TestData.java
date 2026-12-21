package com.saipranava.claimlocator.core;

import com.saipranava.claimlocator.core.data.ReferenceDataLoader;
import com.saipranava.claimlocator.core.model.ReferenceData;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Small builders for hand-written GeoJSON / CSV fixtures. */
public final class TestData {
  public static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
  public static final String CSV_HEADER =
      "repairer_id,name,zone_ids,latitude,longitude,status,weekly_capacity,phone\n";

  private TestData() {}

  public static ReferenceData supplied() {
    return ReferenceDataLoader.fromClasspath(TODAY);
  }

  /** A square zone from (lon0, lat0) to (lon1, lat1), optional extra properties JSON. */
  public static String squareZone(
      String id, int priority, double lon0, double lat0, double lon1, double lat1) {
    return feature(
        "\"zone_id\":\""
            + id
            + "\",\"name\":\"Zone "
            + id
            + "\",\"priority\":"
            + priority
            + ",\"active\":true,\"valid_from\":\"2024-01-01\",\"valid_to\":null",
        "{\"type\":\"Polygon\",\"coordinates\":[[["
            + lon0
            + ","
            + lat0
            + "],["
            + lon1
            + ","
            + lat0
            + "],["
            + lon1
            + ","
            + lat1
            + "],["
            + lon0
            + ","
            + lat1
            + "],["
            + lon0
            + ","
            + lat0
            + "]]]}");
  }

  public static String feature(String properties, String geometry) {
    return "{\"type\":\"Feature\",\"properties\":{"
        + properties
        + "},\"geometry\":"
        + geometry
        + "}";
  }

  public static byte[] collection(String... features) {
    return ("{\"type\":\"FeatureCollection\",\"features\":[" + String.join(",", features) + "]}")
        .getBytes(StandardCharsets.UTF_8);
  }

  public static byte[] csv(String... rows) {
    return (CSV_HEADER + String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8);
  }

  public static ReferenceData load(byte[] zones, byte[] repairers) {
    return ReferenceDataLoader.load(zones, repairers, TODAY);
  }
}
