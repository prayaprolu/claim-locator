package com.saipranava.claimlocator.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.saipranava.claimlocator.core.TestData;
import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.model.Repairer;
import com.saipranava.claimlocator.core.model.Severity;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Every issue in the supplied data pack is found and handled as documented in DESIGN.md. */
class SuppliedDataPackTest {

  private final ReferenceData data = TestData.supplied();
  private final Map<String, Repairer> repairers =
      data.repairers().stream().collect(Collectors.toMap(Repairer::id, Function.identity()));

  @Test
  void reportsEveryKnownIssue() {
    assertThat(data.issues())
        .extracting(DataIssue::recordRef, DataIssue::code)
        .contains(
            tuple("STH (feature#3)", "AXIS_ORDER_SWAPPED"),
            tuple("EST (feature#4)", "RING_NOT_CLOSED"),
            tuple("EST (feature#4)", "INVALID_GEOMETRY_REPAIRED"),
            tuple("RDN (feature#6)", "ZONE_INACTIVE"),
            tuple("NS", "MULTIPLE_VERSIONS"),
            tuple("CEN/WST", "EQUAL_PRIORITY_OVERLAP"),
            tuple("R003 (line 4)", "STATUS_NORMALISED"),
            tuple("R007 (line 9)", "DUPLICATE_REPAIRER_ID"),
            tuple("R008 (line 10)", "LATITUDE_SIGN_MISSING"),
            tuple("R010 (line 12)", "STATUS_NORMALISED"),
            tuple("R013 (line 15)", "MISSING_COORDINATES"),
            tuple("R014 (line 16)", "NAME_SANITISED"),
            tuple("R017 (line 19)", "COORDINATES_SWAPPED"),
            tuple("R024 (line 26)", "INACTIVE_ZONE"),
            tuple("R025 (line 27)", "UNKNOWN_ZONE"));
  }

  @Test
  void keepsAllEightZoneVersions() {
    assertThat(data.zones())
        .extracting(z -> z.id())
        .containsExactly("NS", "CEN", "WST", "STH", "EST", "GLF", "RDN", "NS");
  }

  @Test
  void dropsOnlyTheUnplaceableAndDuplicateRepairers() {
    assertThat(repairers).doesNotContainKey("R013");
    assertThat(repairers).hasSize(24); // 26 rows - duplicate R007 - R013
    assertThat(repairers.get("R007").name()).isEqualTo("Mt Eden Collision"); // first row wins
  }

  @Test
  void correctsCoordinatesOnlyWhereSafe() {
    assertThat(repairers.get("R008").location().lat()).isEqualTo(-36.853);
    assertThat(repairers.get("R017").location().lat()).isEqualTo(-36.97);
    assertThat(repairers.get("R017").location().lon()).isEqualTo(174.845);
  }

  @Test
  void neverKeepsMarkupInNames() {
    assertThat(repairers.get("R014").name()).isEqualTo("Westgate Collision");
    assertThat(data.repairers()).allSatisfy(r -> assertThat(r.name()).doesNotContain("<", ">"));
  }

  @Test
  void parsesQuotedCommaInName() {
    assertThat(repairers.get("R009").name()).isEqualTo("Grey Lynn Panel, Paint & Glass");
  }

  @Test
  void normalisesStatusCaseAndWhitespace() {
    assertThat(repairers.get("R003").isActive()).isTrue();
    assertThat(repairers.get("R010").isActive()).isTrue();
    assertThat(repairers.get("R004").isActive()).isFalse();
  }

  @Test
  void unknownZoneReferenceIsDroppedNotGuessed() {
    assertThat(repairers.get("R025").zoneIds()).isEmpty();
  }

  @Test
  void hasNoErrorsOtherThanTheUnplaceableRepairer() {
    assertThat(data.issues())
        .filteredOn(i -> i.severity() == Severity.ERROR)
        .extracting(DataIssue::recordRef)
        .containsExactly("R013 (line 15)");
  }
}
