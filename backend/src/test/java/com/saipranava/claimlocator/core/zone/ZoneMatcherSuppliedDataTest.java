package com.saipranava.claimlocator.core.zone;

import static org.assertj.core.api.Assertions.assertThat;

import com.saipranava.claimlocator.core.TestData;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.repairer.RepairerRanker;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Business rules exercised against the real (dirty) data pack. */
class ZoneMatcherSuppliedDataTest {

  private static final ReferenceData DATA = TestData.supplied();
  private static final RepairerRanker RANKER = new RepairerRanker(DATA.repairers());

  private static ZoneMatch match(double lat, double lon, LocalDate date, TieBreakPolicy policy) {
    return new ZoneMatcher(DATA.zones(), policy, RANKER).match(new GeoPoint(lat, lon), date);
  }

  private static ZoneMatch match(double lat, double lon) {
    return match(lat, lon, TestData.TODAY, TieBreakPolicy.NEAREST_REPAIRER);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "Queen St (CBD),          -36.8485, 174.7633, CEN",
    "Takapuna (current NS),   -36.7870, 174.7700, NS",
    "Henderson,               -36.8790, 174.6310, WST",
    "Manukau (STH axis-fixed),-36.9930, 174.8800, STH",
    "Botany (EST repaired),   -36.9300, 174.9130, EST",
    "Waiheke (GLF part 1),    -36.8000, 175.0000, GLF",
    "Great Barrier (GLF pt 2),-36.2000, 175.4000, GLF",
  })
  void matchesTheExpectedZone(String label, double lat, double lon, String zone) {
    ZoneMatch m = match(lat, lon);
    assertThat(m.status()).isEqualTo(ZoneStatus.MATCHED);
    assertThat(m.zone().id()).isEqualTo(zone);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "outer vertex,          -36.835, 174.70",
    "outer horizontal edge, -36.835, 174.75",
    "outer diagonal edge,   -36.8525, 174.81",
    "hole edge,             -36.860, 174.77",
    "hole vertex,           -36.855, 174.784",
  })
  void pointOnABoundaryIsInside(String label, double lat, double lon) {
    ZoneMatch m = match(lat, lon);
    assertThat(m.status()).isEqualTo(ZoneStatus.MATCHED);
    assertThat(m.zone().id()).isEqualTo("CEN");
  }

  @Test
  void pointInsideTheHoleIsManualReferral() {
    ZoneMatch m = match(-36.860, 174.777);
    assertThat(m.status()).isEqualTo(ZoneStatus.MANUAL_REFERRAL);
    assertThat(m.reason()).isEqualTo("IN_EXCLUDED_AREA");
    assertThat(m.zone().id()).isEqualTo("CEN");
  }

  @Test
  void wellingtonIsOutside() {
    assertThat(match(-41.2865, 174.7762).status()).isEqualTo(ZoneStatus.OUTSIDE);
  }

  @Test
  void inactiveRodneyZoneIsNeverMatched() {
    assertThat(match(-36.50, 174.60).status()).isEqualTo(ZoneStatus.OUTSIDE);
  }

  @Test
  void expiredNorthShoreBoundaryIsNotUsedToday() {
    // Inside the 2024 NS polygon only.
    assertThat(match(-36.83, 174.705).status()).isEqualTo(ZoneStatus.OUTSIDE);
  }

  @Test
  void validityDatesAreInclusive() {
    TieBreakPolicy p = TieBreakPolicy.NEAREST_REPAIRER;
    assertThat(match(-36.83, 174.705, LocalDate.of(2025, 6, 30), p).zone().id()).isEqualTo("NS");
    assertThat(match(-36.83, 174.705, LocalDate.of(2025, 7, 1), p).status())
        .isEqualTo(ZoneStatus.OUTSIDE);
    // Current NS boundary starts 2025-07-01 inclusive.
    assertThat(match(-36.70, 174.75, LocalDate.of(2025, 7, 1), p).zone().id()).isEqualTo("NS");
    assertThat(match(-36.70, 174.75, LocalDate.of(2025, 6, 30), p).status())
        .isEqualTo(ZoneStatus.OUTSIDE);
  }

  @Test
  void centralWestOverlapIsATieResolvedByPolicy() {
    double lat = -36.86;
    double lon = 174.695;
    ZoneMatch nearest = match(lat, lon, TestData.TODAY, TieBreakPolicy.NEAREST_REPAIRER);
    assertThat(nearest.tiedZoneIds()).containsExactly("CEN", "WST");
    assertThat(nearest.status()).isEqualTo(ZoneStatus.MATCHED);

    ZoneMatch manual = match(lat, lon, TestData.TODAY, TieBreakPolicy.MANUAL_REFERRAL);
    assertThat(manual.status()).isEqualTo(ZoneStatus.MANUAL_REFERRAL);
    assertThat(manual.reason()).isEqualTo("PRIORITY_TIE");

    ZoneMatch lowest = match(lat, lon, TestData.TODAY, TieBreakPolicy.LOWEST_ZONE_ID);
    assertThat(lowest.zone().id()).isEqualTo("CEN");
  }
}
