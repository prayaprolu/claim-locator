package com.saipranava.claimlocator.core.geocode;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AddressMatcherTest {

  private static AddressMatcher matcher;

  @BeforeAll
  static void load() throws IOException {
    matcher =
        new AddressMatcher(InMemoryAddressStore.fromFile(Path.of("../data/sample-addresses.csv")));
  }

  @Test
  void confirmsAFullyQualifiedAddress() {
    GeocodeResult r = matcher.geocode("1 Queen Street, Auckland Central, Auckland 1010");
    assertThat(r.status()).isEqualTo(GeocodeStatus.CONFIRMED);
    assertThat(r.best().address().id()).isEqualTo("900001");
    assertThat(r.best().confidence()).isEqualTo(1.0);
  }

  @Test
  void neverConfirmsAnAddressThatExistsInSeveralTowns() {
    GeocodeResult r = matcher.geocode("1 Queen Street");
    assertThat(r.status()).isEqualTo(GeocodeStatus.AMBIGUOUS);
    assertThat(r.candidates()).hasSizeGreaterThanOrEqualTo(4);
  }

  @Test
  void townAloneIsEnoughWhenItIsUniqueInThatTown() {
    GeocodeResult r = matcher.geocode("1 Queen St, Masterton");
    assertThat(r.status()).isEqualTo(GeocodeStatus.CONFIRMED);
    assertThat(r.best().address().town()).isEqualTo("Masterton");
  }

  @Test
  void twoAucklandQueenStreetsWithOnlyTheCityAreAmbiguous() {
    // Auckland Central and Northcote both have a 1 Queen Street in Auckland.
    assertThat(matcher.geocode("1 Queen Street, Auckland").status())
        .isEqualTo(GeocodeStatus.AMBIGUOUS);
  }

  @Test
  void wrongTownIsLowConfidenceNotAGuess() {
    GeocodeResult r = matcher.geocode("1 Lambton Quay, Christchurch");
    assertThat(r.status()).isEqualTo(GeocodeStatus.LOW_CONFIDENCE);
    assertThat(r.best().confidence()).isLessThan(AddressMatcher.CONFIRM_THRESHOLD);
  }

  @ParameterizedTest
  @ValueSource(strings = {"999 Queen Street, Auckland", "1 Nowhere Road, Auckland", "hello"})
  void unknownAddressesAreNotFound(String input) {
    assertThat(matcher.geocode(input).status()).isEqualTo(GeocodeStatus.NOT_FOUND);
  }

  @Test
  void matchesWithoutMacronsAndWithAbbreviations() {
    GeocodeResult r = matcher.geocode("1 ti rakau dr, botany downs, auckland");
    assertThat(r.status()).isEqualTo(GeocodeStatus.CONFIRMED);
    assertThat(r.best().address().fullAddress())
        .isEqualTo("1 Tī Rākau Drive, Botany Downs, Auckland");
  }

  @Test
  void prefersTheExactUnit() {
    assertThat(matcher.geocode("2/15 Ponsonby Road, Ponsonby, Auckland").best().address().id())
        .isEqualTo("900015");
    assertThat(matcher.geocode("15 Ponsonby Road, Ponsonby, Auckland").best().address().id())
        .isEqualTo("900014");
  }

  @Test
  void roadSuffixIsHonoured() {
    GeocodeResult r = matcher.geocode("10 Queen Street East, Hastings");
    assertThat(r.status()).isEqualTo(GeocodeStatus.CONFIRMED);
    assertThat(r.best().address().id()).isEqualTo("900016");
  }
}
