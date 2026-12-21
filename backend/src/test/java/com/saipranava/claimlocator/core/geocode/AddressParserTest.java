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
  }

  @Test
  void keepsRoadSuffixAsFirstInterpretation() {
    List<ParsedAddress> all = AddressParser.parse("10 Queen Street East Hastings");
    assertThat(all).extracting(ParsedAddress::roadKey)
        .startsWith("QUEEN ST EAST", "QUEEN ST");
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
