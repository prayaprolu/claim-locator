package com.saipranava.claimlocator.core.data;

import static com.saipranava.claimlocator.core.TestData.collection;
import static com.saipranava.claimlocator.core.TestData.csv;
import static com.saipranava.claimlocator.core.TestData.load;
import static com.saipranava.claimlocator.core.TestData.squareZone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.model.Repairer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class RepairerLoaderTest {

  private static final byte[] ZONES = collection(squareZone("A", 1, 174.7, -36.9, 174.8, -36.8));

  private static ReferenceData repairers(String... rows) {
    return load(ZONES, csv(rows));
  }

  @Test
  void failsClosedWhenColumnsAreMissing() {
    byte[] bad = "repairer_id,name\nR1,x\n".getBytes(StandardCharsets.UTF_8);
    assertThatThrownBy(() -> load(ZONES, bad)).isInstanceOf(DataLoadException.class);
  }

  @Test
  void loadsACleanRow() {
    Repairer r =
        repairers("R1,Good Panel,A,-36.85,174.75,ACTIVE,10,+64 9 000 0001").repairers().get(0);
    assertThat(r.isActive()).isTrue();
    assertThat(r.zoneIds()).containsExactly("A");
    assertThat(r.weeklyCapacity()).isEqualTo(10);
  }

  @Test
  void doesNotCorrectCoordinatesThatLandOutsideTheRepairersZones() {
    // Swapped coordinates that would be in NZ, but not in zone A: we must not guess.
    ReferenceData d = repairers("R1,X,A,172.6,-43.5,ACTIVE,10,+64 3 000 0001");
    assertThat(d.repairers()).isEmpty();
    assertThat(d.issues()).extracting(DataIssue::code).containsExactly("COORDINATES_OUTSIDE_NZ");
  }

  @Test
  void treatsUnknownStatusAsNotActive() {
    ReferenceData d = repairers("R1,X,A,-36.85,174.75,ON HOLD,10,+64 9 000 0001");
    assertThat(d.repairers().get(0).isActive()).isFalse();
    assertThat(d.issues()).extracting(DataIssue::code).containsExactly("UNKNOWN_STATUS");
  }

  @Test
  void treatsBadCapacityAsZeroAndDropsBadPhone() {
    ReferenceData d = repairers("R1,X,A,-36.85,174.75,ACTIVE,lots,call us");
    Repairer r = d.repairers().get(0);
    assertThat(r.weeklyCapacity()).isZero();
    assertThat(r.phone()).isNull();
    assertThat(d.issues())
        .extracting(DataIssue::code)
        .containsExactly("INVALID_CAPACITY", "INVALID_PHONE");
  }

  @Test
  void skipsRowsWithWrongColumnCountOrBadId() {
    ReferenceData d = repairers("R1,X,A,-36.85", ",X,A,-36.85,174.75,ACTIVE,1,+64 9 000 0001");
    assertThat(d.repairers()).isEmpty();
    assertThat(d.issues())
        .extracting(DataIssue::code)
        .containsExactly("WRONG_COLUMN_COUNT", "INVALID_REPAIRER_ID");
  }

  @Test
  void zoneIdsAreTrimmedAndCaseInsensitive() {
    ReferenceData d = repairers("R1,X, a | ,-36.85,174.75,ACTIVE,1,+64 9 000 0001");
    assertThat(d.repairers().get(0).zoneIds()).containsExactly("A");
  }
}
