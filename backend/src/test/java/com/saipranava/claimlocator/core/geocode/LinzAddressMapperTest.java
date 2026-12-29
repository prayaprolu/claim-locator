package com.saipranava.claimlocator.core.geocode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.saipranava.claimlocator.core.model.GeoPoint;
import java.io.IOException;
import java.io.StringReader;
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
    m.put("unit", "B");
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

  // Column names, byte order mark and geometry format as in the LINZ export (layer 123113).
  private static final String LINZ_EXPORT =
      """
      \uFEFFWKT,address_id,full_address_number,full_road_name,full_address,unit,address_number,\
      address_number_suffix,address_number_high,suburb_locality,town_city,is_land,address_lifecycle
      POINT (174.766421 -36.843387),1,1,Queen Street,"1 Queen Street, Auckland Central, Auckland",\
      ,1,,,Auckland Central,Auckland,T,Current
      POINT (174.77 -36.79),2,A512/130,Anzac Street,"A512/130 Anzac Street, Takapuna, Auckland",\
      A512,130,,,Takapuna,Auckland,T,Current
      POINT (183.485284 -43.912518),3,113,Rapanui Road,"113 Rapanui Road, Chatham Island",\
      ,113,,,Chatham Island,Chatham Islands,T,Current
      POINT (174.7 -36.8),4,5,New Road,"5 New Road, Auckland",,5,,,Auckland,Auckland,T,Proposed
      """;

  @Test
  void readsTheCurrentLinzExportFormat() throws IOException {
    var store = InMemoryAddressStore.fromReader(new StringReader(LINZ_EXPORT));
    assertThat(store.size()).isEqualTo(3);
    assertThat(store.find("QUEEN ST", "1"))
        .singleElement()
        .satisfies(r -> assertThat(r.location()).isEqualTo(new GeoPoint(-36.843387, 174.766421)));
    assertThat(store.find("ANZAC ST", "130"))
        .extracting(AddressRecord::unit)
        .containsExactly("A512");
    assertThat(store.find("RAPANUI RD", "113"))
        .singleElement()
        .satisfies(r -> assertThat(r.location().lon()).isCloseTo(-176.514716, within(1e-6)));
  }

  @Test
  void leavesOutProposedAddresses() throws IOException {
    var store = InMemoryAddressStore.fromReader(new StringReader(LINZ_EXPORT));
    assertThat(store.find("NEW RD", "5")).isEmpty();
  }

  @Test
  void rejectsADifferentLinzLayer() {
    String boundaries = "WKT,source,legal_description,title_no\n";
    assertThatThrownBy(() -> InMemoryAddressStore.fromReader(new StringReader(boundaries)))
        .hasMessageContaining("missing columns");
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
