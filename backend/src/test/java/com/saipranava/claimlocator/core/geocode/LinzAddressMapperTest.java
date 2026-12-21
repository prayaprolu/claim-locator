package com.saipranava.claimlocator.core.geocode;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LinzAddressMapperTest {

  private static Map<String, String> row() {
    Map<String, String> m = new HashMap<>();
    m.put("address_id", "1");
    m.put("full_address_number", "2/15A");
    m.put("full_road_name", "Queen Street");
    m.put("full_address", "2/15A Queen Street, Auckland Central, Auckland");
    m.put("suburb_locality", "Auckland Central");
    m.put("town_city", "Auckland");
    m.put("gd2000_xcoord", "174.7676");
    m.put("gd2000_ycoord", "-36.8441");
    return m;
  }

  @Test
  void parsesUnitAndNumberFromFullAddressNumber() {
    AddressRecord r = LinzAddressMapper.map(row()).orElseThrow();
    assertThat(r.unit()).isEqualTo("2");
    assertThat(r.number()).isEqualTo("15A");
    assertThat(r.roadKey()).isEqualTo("QUEEN ST");
    assertThat(r.location().lat()).isEqualTo(-36.8441);
  }

  @Test
  void prefersSplitNumberColumnsWhenPresent() {
    Map<String, String> m = row();
    m.put("unit_value", "B");
    m.put("address_number", "17");
    m.put("address_number_suffix", "");
    m.put("address_number_high", "19");
    AddressRecord r = LinzAddressMapper.map(m).orElseThrow();
    assertThat(r.unit()).isEqualTo("B");
    assertThat(r.number()).isEqualTo("17-19");
  }

  @Test
  void skipsRowsWithoutRoadOrWithBadCoordinates() {
    Map<String, String> water = row();
    water.put("full_road_name", "");
    assertThat(LinzAddressMapper.map(water)).isEmpty();
    Map<String, String> bad = row();
    bad.put("gd2000_ycoord", "36.8441");
    assertThat(LinzAddressMapper.map(bad)).isEmpty();
  }

  @Test
  void importFormatRoundTrips() {
    AddressRecord r = LinzAddressMapper.map(row()).orElseThrow();
    var cols = AddressImportFormat.HEADER;
    var values = AddressImportFormat.toRow(r);
    AddressRecord back = AddressImportFormat.fromRow(c -> values.get(cols.indexOf(c)));
    assertThat(back).isEqualTo(r);
  }
}
