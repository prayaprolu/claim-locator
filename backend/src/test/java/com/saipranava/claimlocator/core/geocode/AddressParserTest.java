package com.saipranava.claimlocator.core.geocode;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class AddressParserTest {

  private static ParsedAddress first(String input) {
    return AddressParser.parse(input).get(0);
  }

  @Test
  void parsesTheBriefExample() {
    ParsedAddress p = first("1 Queen Street, Auckland Central, Auckland 1010");
    assertThat(p.number()).isEqualTo("1");
    assertThat(p.roadKey()).isEqualTo("QUEEN ST");
    assertThat(p.localityTokens()).containsExactly("AUCKLAND", "CENTRAL", "AUCKLAND");
  }

  @Test
  void abbreviationsAndFullTypesGiveTheSameKey() {
    assertThat(first("1 Queen St Auckland").roadKey()).isEqualTo("QUEEN ST");
    assertThat(AddressNormaliser.roadKey("Queen Street")).isEqualTo("QUEEN ST");
  }

  @Test
  void stripsMacronsSoBothSpellingsMatch() {
    assertThat(AddressNormaliser.roadKey("Tī Rākau Drive"))
        .isEqualTo(first("1 Ti Rakau Dr, Botany Downs").roadKey())
        .isEqualTo("TI RAKAU DR");
  }

  @Test
  void parsesUnitForms() {
    assertThat(first("2/15 Ponsonby Road").unit()).isEqualTo("2");
    assertThat(first("Unit 2, 15 Ponsonby Road").unit()).isEqualTo("2");
    assertThat(first("Flat B 15A Ponsonby Rd").unit()).isEqualTo("B");
    assertThat(first("Flat B 15A Ponsonby Rd").number()).isEqualTo("15A");
    assertThat(first("A512/130 Anzac Street").unit()).isEqualTo("A512");
    assertThat(first("4C24/118 Broadway, Newmarket").unit()).isEqualTo("4C24");
    assertThat(first("GA/2 St Martins Lane").unit()).isEqualTo("GA");
  }

  @Test
  void keepsNewInPlaceNamesButDropsNewZealand() {
    assertThat(first("12 Hori Street, New Plymouth, New Zealand").localityTokens())
        .containsExactly("NEW", "PLYMOUTH");
    assertThat(first("1 Great North Road New Lynn NZ").localityTokens())
        .containsExactly("NEW", "LYNN");
  }

  @Test
  void findsRoadNamesThatContainRoadTypeWords() {
    assertThat(first("15 Alpine View Lane, Parklands").roadKey()).isEqualTo("ALPINE VIEW LN");
    assertThat(first("15 Alpine View Lane Parklands").roadKey()).isEqualTo("ALPINE VIEW LN");
    assertThat(first("399 Main Road Stoke, Stoke, Nelson").roadKey()).isEqualTo("MAIN ROAD STOKE");
    assertThat(AddressParser.parse("229 State Highway 1 Moerewa").get(0).roadKey())
        .isEqualTo(AddressNormaliser.roadKey("State Highway 1"));
  }

  @Test
  void keepsRoadSuffixAsFirstInterpretation() {
    List<ParsedAddress> all = AddressParser.parse("10 Queen Street East Hastings");
    assertThat(all).extracting(ParsedAddress::roadKey).startsWith("QUEEN ST EAST", "QUEEN ST");
  }

  @Test
  void noCommaNoTypeFallsBackToWholeSegment() {
    assertThat(first("12 Broadway").roadKey()).isEqualTo("BROADWAY");
  }

  @Test
  void rejectsInputWithoutAStreetNumber() {
    assertThat(AddressParser.parse("Queen Street, Auckland")).isEmpty();
    assertThat(AddressParser.parse("")).isEmpty();
    assertThat(AddressParser.parse("15")).isEmpty();
  }
}
