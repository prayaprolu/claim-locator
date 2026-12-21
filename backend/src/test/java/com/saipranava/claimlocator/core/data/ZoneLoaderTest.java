package com.saipranava.claimlocator.core.data;

import static com.saipranava.claimlocator.core.TestData.collection;
import static com.saipranava.claimlocator.core.TestData.csv;
import static com.saipranava.claimlocator.core.TestData.feature;
import static com.saipranava.claimlocator.core.TestData.load;
import static com.saipranava.claimlocator.core.TestData.squareZone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.ReferenceData;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ZoneLoaderTest {

  private static final String SQUARE =
      "{\"type\":\"Polygon\",\"coordinates\":[[[174.7,-36.9],[174.8,-36.9],[174.8,-36.8],"
          + "[174.7,-36.8],[174.7,-36.9]]]}";

  private static ReferenceData zonesOnly(String... features) {
    return load(collection(features), csv());
  }

  @Test
  void rejectsFileThatIsNotAFeatureCollection() {
    assertThatThrownBy(() -> load("{\"type\":\"Feature\"}".getBytes(StandardCharsets.UTF_8), csv()))
        .isInstanceOf(DataLoadException.class);
    assertThatThrownBy(() -> load("not json".getBytes(StandardCharsets.UTF_8), csv()))
        .isInstanceOf(DataLoadException.class);
  }

  @Test
  void skipsZoneWithMissingOrMalformedId() {
    ReferenceData d =
        zonesOnly(
            feature(
                "\"name\":\"x\",\"priority\":1,\"active\":true,\"valid_from\":\"2024-01-01\"",
                SQUARE),
            feature(
                "\"zone_id\":\"<b>\",\"priority\":1,\"active\":true,\"valid_from\":\"2024-01-01\"",
                SQUARE));
    assertThat(d.zones()).isEmpty();
    assertThat(d.issues()).extracting(DataIssue::code).containsOnly("INVALID_ZONE_ID");
  }

  @Test
  void skipsZoneWithBadPriorityActiveOrDates() {
    ReferenceData d =
        zonesOnly(
            feature(
                "\"zone_id\":\"A\",\"priority\":\"1\",\"active\":true,\"valid_from\":\"2024-01-01\"",
                SQUARE),
            feature(
                "\"zone_id\":\"B\",\"priority\":1,\"active\":\"yes\",\"valid_from\":\"2024-01-01\"",
                SQUARE),
            feature(
                "\"zone_id\":\"C\",\"priority\":1,\"active\":true,\"valid_from\":\"01/01/2024\"",
                SQUARE),
            feature(
                "\"zone_id\":\"D\",\"priority\":1,\"active\":true,\"valid_from\":\"2025-01-01\",\"valid_to\":\"2024-01-01\"",
                SQUARE));
    assertThat(d.zones()).isEmpty();
    assertThat(d.issues())
        .filteredOn(i -> !i.code().equals("MISSING_NAME"))
        .extracting(DataIssue::code)
        .containsExactly(
            "INVALID_PRIORITY", "INVALID_ACTIVE", "INVALID_VALIDITY_DATE", "VALIDITY_REVERSED");
  }

  @Test
  void rejectsUnsupportedOrMalformedGeometry() {
    ReferenceData d =
        zonesOnly(
            feature(
                "\"zone_id\":\"A\",\"priority\":1,\"active\":true,\"valid_from\":\"2024-01-01\"",
                "{\"type\":\"Point\",\"coordinates\":[174.7,-36.9]}"),
            feature(
                "\"zone_id\":\"B\",\"priority\":1,\"active\":true,\"valid_from\":\"2024-01-01\"",
                "{\"type\":\"Polygon\",\"coordinates\":[[[\"174.7\",-36.9]]]}"),
            feature(
                "\"zone_id\":\"C\",\"priority\":1,\"active\":true,\"valid_from\":\"2024-01-01\"",
                "{\"type\":\"Polygon\",\"coordinates\":[[[174.7,-36.9],[174.8,-36.9]]]}"));
    assertThat(d.zones()).isEmpty();
    assertThat(d.issues())
        .filteredOn(i -> !i.code().equals("MISSING_NAME"))
        .extracting(DataIssue::code)
        .containsExactly("UNSUPPORTED_GEOMETRY", "MALFORMED_COORDINATES", "DEGENERATE_RING");
  }

  @Test
  void rejectsZoneOutsideNewZealandThatCannotBeFixedBySwapping() {
    ReferenceData d = zonesOnly(squareZone("SYD", 1, 151.1, -33.9, 151.3, -33.8));
    assertThat(d.zones()).isEmpty();
    assertThat(d.issues()).extracting(DataIssue::code).containsExactly("COORDINATES_OUTSIDE_NZ");
  }

  @Test
  void swapsAxisOnlyWhenEveryCoordinateIsSwapped() {
    ReferenceData d = zonesOnly(squareZone("SW", 1, -36.9, 174.7, -36.8, 174.8));
    assertThat(d.zones()).hasSize(1);
    assertThat(d.zones().get(0).geometry().getEnvelopeInternal().getMinX()).isEqualTo(174.7);
  }

  @Test
  void stripsMarkupFromZoneName() {
    ReferenceData d =
        zonesOnly(
            feature(
                "\"zone_id\":\"A\",\"name\":\"North <script>x</script>\",\"priority\":1,"
                    + "\"active\":true,\"valid_from\":\"2024-01-01\"",
                SQUARE));
    assertThat(d.zones().get(0).name()).isEqualTo("North x");
    assertThat(d.issues()).extracting(DataIssue::code).contains("NAME_SANITISED");
  }
}
