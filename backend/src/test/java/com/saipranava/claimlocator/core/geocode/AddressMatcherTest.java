package com.saipranava.claimlocator.core.geocode;

import static org.assertj.core.api.Assertions.assertThat;

import com.saipranava.claimlocator.core.model.GeoPoint;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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

  @Test
  void confirmsAnExactUnitWhenTheBuildingIsAlsoListed() {
    List<AddressRecord> building =
        List.of(
            record("base", "", "Takapuna", "Auckland"),
            record("a512", "A512", "Takapuna", "Auckland"),
            record("a513", "A513", "Takapuna", "Auckland"));
    GeocodeResult r =
        new AddressMatcher((road, number) -> building)
            .geocode("A512/1 Queen Street, Takapuna, Auckland");
    assertThat(r.status()).isEqualTo(GeocodeStatus.CONFIRMED);
    assertThat(r.best().address().id()).isEqualTo("a512");
  }

  @Test
  void confirmsACompleteAddressWhenASimilarOneIsNearby() {
    List<AddressRecord> similar =
        List.of(
            record("kaponga", "", "Kaponga", "Hāwera"), record("hawera", "", "Hāwera", "Hāwera"));
    GeocodeResult r =
        new AddressMatcher((road, number) -> similar).geocode("1 Queen Street, Kaponga, Hawera");
    assertThat(r.status()).isEqualTo(GeocodeStatus.CONFIRMED);
    assertThat(r.best().address().id()).isEqualTo("kaponga");
  }

  @Test
  void sameAddressListedTwiceIsAmbiguous() {
    List<AddressRecord> twice =
        List.of(record("a", "", "Hāwera", "Hāwera"), record("b", "", "Hāwera", "Hāwera"));
    assertThat(
            new AddressMatcher((road, number) -> twice).geocode("1 Queen Street, Hawera").status())
        .isEqualTo(GeocodeStatus.AMBIGUOUS);
  }

  @Test
  void neverConfirmsWhenTheStoreMayHaveCutTheListShort() {
    // The matching address is present, but a full page means others could be missing.
    AddressRecord match = record("1", "", "Auckland Central", "Auckland");
    List<AddressRecord> page = new ArrayList<>(List.of(match));
    for (int i = 1; i < AddressStore.MAX_RESULTS; i++) {
      page.add(record("u" + i, String.valueOf(i), "Petone", "Lower Hutt"));
    }
    String input = "1 Queen Street, Auckland Central, Auckland";
    assertThat(new AddressMatcher((road, number) -> page).geocode(input).status())
        .isEqualTo(GeocodeStatus.AMBIGUOUS);

    List<AddressRecord> complete = page.subList(0, page.size() - 1);
    assertThat(new AddressMatcher((road, number) -> complete).geocode(input).status())
        .isEqualTo(GeocodeStatus.CONFIRMED);
  }

  private static AddressRecord record(String id, String unit, String suburb, String town) {
    return new AddressRecord(
        id, id, unit, "1", "QUEEN ST", suburb, town, new GeoPoint(-36.84, 174.76));
  }
}
