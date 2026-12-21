package com.saipranava.claimlocator.core.zone;

import static com.saipranava.claimlocator.core.TestData.collection;
import static com.saipranava.claimlocator.core.TestData.csv;
import static com.saipranava.claimlocator.core.TestData.feature;
import static com.saipranava.claimlocator.core.TestData.load;
import static com.saipranava.claimlocator.core.TestData.squareZone;
import static org.assertj.core.api.Assertions.assertThat;

import com.saipranava.claimlocator.core.TestData;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.repairer.RepairerRanker;
import org.junit.jupiter.api.Test;

/** Rules exercised on small synthetic zones, so each test isolates one rule. */
class ZoneMatcherRulesTest {

  private static ZoneMatch match(ReferenceData d, TieBreakPolicy policy, double lat, double lon) {
    return new ZoneMatcher(d.zones(), policy, new RepairerRanker(d.repairers()))
        .match(new GeoPoint(lat, lon), TestData.TODAY);
  }

  @Test
  void lowestPriorityNumberWins() {
    ReferenceData d =
        load(
            collection(
                squareZone("LOW", 5, 174.0, -37.0, 175.0, -36.0),
                squareZone("HIGH", 2, 174.4, -36.6, 174.6, -36.4)),
            csv());
    assertThat(match(d, TieBreakPolicy.MANUAL_REFERRAL, -36.5, 174.5).zone().id())
        .isEqualTo("HIGH");
  }

  @Test
  void holeInOneZoneButInsideAnotherIsMatchedToTheOther() {
    String donut =
        feature(
            "\"zone_id\":\"D\",\"priority\":1,\"active\":true,\"valid_from\":\"2024-01-01\"",
            "{\"type\":\"Polygon\",\"coordinates\":[[[174.0,-37.0],[175.0,-37.0],[175.0,-36.0],"
                + "[174.0,-36.0],[174.0,-37.0]],[[174.4,-36.6],[174.6,-36.6],[174.6,-36.4],"
                + "[174.4,-36.4],[174.4,-36.6]]]}");
    ReferenceData d =
        load(collection(donut, squareZone("FILL", 9, 174.45, -36.55, 174.55, -36.45)), csv());
    assertThat(match(d, TieBreakPolicy.NEAREST_REPAIRER, -36.5, 174.5).zone().id())
        .isEqualTo("FILL");
    // In the hole but not in FILL -> manual referral, not outside.
    assertThat(match(d, TieBreakPolicy.NEAREST_REPAIRER, -36.42, 174.42).status())
        .isEqualTo(ZoneStatus.MANUAL_REFERRAL);
  }

  @Test
  void nearestRepairerTieBreakPrefersZoneWithCloserRepairer() {
    ReferenceData d =
        load(
            collection(
                squareZone("A", 1, 174.0, -37.0, 175.0, -36.0),
                squareZone("B", 1, 174.0, -37.0, 175.0, -36.0)),
            csv(
                "R1,Far,A,-36.10,174.10,ACTIVE,5,+64 9 000 0001",
                "R2,Near,B,-36.51,174.51,ACTIVE,5,+64 9 000 0002"));
    ZoneMatch m = match(d, TieBreakPolicy.NEAREST_REPAIRER, -36.5, 174.5);
    assertThat(m.zone().id()).isEqualTo("B");
    assertThat(m.reason()).isEqualTo("PRIORITY_TIE_NEAREST_REPAIRER");
  }

  @Test
  void zoneWithNoAvailableRepairerNeverWinsATie() {
    ReferenceData d =
        load(
            collection(
                squareZone("A", 1, 174.0, -37.0, 175.0, -36.0),
                squareZone("B", 1, 174.0, -37.0, 175.0, -36.0)),
            csv(
                "R1,Suspended,A,-36.5,174.5,SUSPENDED,5,+64 9 000 0001",
                "R2,Active,B,-36.9,174.9,ACTIVE,5,+64 9 000 0002"));
    assertThat(match(d, TieBreakPolicy.NEAREST_REPAIRER, -36.5, 174.5).zone().id()).isEqualTo("B");
  }

  @Test
  void inactiveZoneIsIgnoredEvenWithBetterPriority() {
    String inactive =
        feature(
            "\"zone_id\":\"OFF\",\"priority\":0,\"active\":false,\"valid_from\":\"2024-01-01\"",
            "{\"type\":\"Polygon\",\"coordinates\":[[[174.0,-37.0],[175.0,-37.0],[175.0,-36.0],"
                + "[174.0,-36.0],[174.0,-37.0]]]}");
    ReferenceData d =
        load(collection(inactive, squareZone("ON", 3, 174.0, -37.0, 175.0, -36.0)), csv());
    assertThat(match(d, TieBreakPolicy.NEAREST_REPAIRER, -36.5, 174.5).zone().id()).isEqualTo("ON");
  }

  @Test
  void futureZoneIsNotYetEffective() {
    String future =
        feature(
            "\"zone_id\":\"NEW\",\"priority\":1,\"active\":true,\"valid_from\":\"2027-01-01\"",
            "{\"type\":\"Polygon\",\"coordinates\":[[[174.0,-37.0],[175.0,-37.0],[175.0,-36.0],"
                + "[174.0,-36.0],[174.0,-37.0]]]}");
    ReferenceData d = load(collection(future), csv());
    assertThat(match(d, TieBreakPolicy.NEAREST_REPAIRER, -36.5, 174.5).status())
        .isEqualTo(ZoneStatus.OUTSIDE);
  }
}
