package com.saipranava.claimlocator.core.repairer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.saipranava.claimlocator.core.TestData;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.Repairer;
import com.saipranava.claimlocator.core.model.RepairerStatus;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RepairerRankerTest {

  private static final GeoPoint INCIDENT = new GeoPoint(-36.85, 174.76);

  private static Repairer repairer(
      String id, double lat, double lon, int cap, RepairerStatus s, String... zones) {
    return new Repairer(id, id, Set.of(zones), new GeoPoint(lat, lon), s, cap, null);
  }

  @Test
  void haversineMatchesAKnownDistance() {
    // One degree of latitude along a meridian = 2 * pi * R / 360 = 111.195 km.
    double km = Haversine.distanceKm(new GeoPoint(-36.0, 174.0), new GeoPoint(-37.0, 174.0));
    assertThat(km).isCloseTo(111.195, within(0.001));
    assertThat(Haversine.distanceKm(INCIDENT, INCIDENT)).isZero();
  }

  @Test
  void returnsAtMostThreeActiveRepairersForTheZoneNearestFirst() {
    RepairerRanker ranker =
        new RepairerRanker(
            List.of(
                repairer("FAR", -36.95, 174.76, 10, RepairerStatus.ACTIVE, "Z"),
                repairer("NEAR", -36.851, 174.76, 10, RepairerStatus.ACTIVE, "Z"),
                repairer("MID", -36.90, 174.76, 10, RepairerStatus.ACTIVE, "Z"),
                repairer("MID2", -36.91, 174.76, 10, RepairerStatus.ACTIVE, "Z"),
                repairer("SUSP", -36.85, 174.76, 99, RepairerStatus.SUSPENDED, "Z"),
                repairer("OTHER", -36.85, 174.76, 99, RepairerStatus.ACTIVE, "Y")));
    assertThat(ranker.rank("Z", INCIDENT, 3))
        .extracting(r -> r.repairer().id())
        .containsExactly("NEAR", "MID", "MID2");
  }

  @Test
  void breaksDistanceTiesByHigherCapacityThenId() {
    RepairerRanker ranker =
        new RepairerRanker(
            List.of(
                repairer("B", -36.86, 174.76, 5, RepairerStatus.ACTIVE, "Z"),
                repairer("A", -36.86, 174.76, 5, RepairerStatus.ACTIVE, "Z"),
                repairer(
                    "C", -36.84, 174.76, 9, RepairerStatus.ACTIVE, "Z"))); // same distance, north
    assertThat(ranker.rank("Z", INCIDENT, 3))
        .extracting(r -> r.repairer().id())
        .containsExactly("C", "A", "B");
  }

  @Test
  void suppliedDataQueenStreetRecommendsCentralRepairers() {
    RepairerRanker ranker = new RepairerRanker(TestData.supplied().repairers());
    List<RankedRepairer> top = ranker.rank("CEN", new GeoPoint(-36.8485, 174.7633), 3);
    assertThat(top).extracting(r -> r.repairer().id()).containsExactly("R005", "R008", "R006");
    assertThat(top.get(0).distanceKm()).isCloseTo(0.0, within(0.001));
    // R004 is suspended, R025's only zone (CBD) does not exist.
    assertThat(ranker.rank("CEN", new GeoPoint(-36.8485, 174.7633), 10))
        .extracting(r -> r.repairer().id())
        .doesNotContain("R004", "R025");
  }
}
