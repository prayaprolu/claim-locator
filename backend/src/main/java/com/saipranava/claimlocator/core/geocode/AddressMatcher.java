package com.saipranava.claimlocator.core.geocode;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Geocodes free text against authoritative LINZ addresses.
 *
 * <p>A candidate must match road and street number exactly (after normalisation). Confidence is
 * then 0.5, plus up to 0.25 each for suburb and town words found in the input, minus penalties for
 * a unit mismatch and for locality words that match neither. A result is CONFIRMED only when the
 * best candidate reaches {@link #CONFIRM_THRESHOLD} <em>and</em> beats the runner-up by {@link
 * #MIN_MARGIN}; otherwise the customer is asked to choose. "1 Queen Street" on its own is therefore
 * never silently routed to Auckland.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class AddressMatcher {

  static final double CONFIRM_THRESHOLD = 0.75;
  static final double MIN_MARGIN = 0.10;
  static final int MAX_CANDIDATES = 5;

  private static final double BASE = 0.5;
  private static final double LOCALITY_WEIGHT = 0.25;
  private static final double UNIT_MISSING_IN_DATA = 0.10;
  private static final double UNIT_NOT_GIVEN = 0.20;
  private static final double UNIT_DIFFERENT = 0.30;
  private static final double PER_UNMATCHED_WORD = 0.05;
  private static final double MAX_UNMATCHED_PENALTY = 0.20;

  private final AddressStore store;

  public AddressMatcher(AddressStore store) {
    this.store = store;
  }

  public GeocodeResult geocode(String input) {
    for (ParsedAddress parsed : AddressParser.parse(input)) {
      List<AddressRecord> records = store.find(parsed.roadKey(), parsed.number());
      if (!records.isEmpty()) {
        return decide(parsed, records);
      }
    }
    return GeocodeResult.notFound();
  }

  private static GeocodeResult decide(ParsedAddress parsed, List<AddressRecord> records) {
    List<AddressCandidate> ranked =
        records.stream()
            .map(r -> new AddressCandidate(r, score(parsed, r)))
            .sorted(
                Comparator.comparingDouble(AddressCandidate::confidence)
                    .reversed()
                    .thenComparing(c -> c.address().fullAddress()))
            .limit(MAX_CANDIDATES)
            .toList();

    AddressCandidate best = ranked.get(0);
    double second = ranked.size() > 1 ? ranked.get(1).confidence() : Double.NEGATIVE_INFINITY;
    // A full page may hide a better or equal match, so it can never be a confirmed location.
    boolean complete = records.size() < AddressStore.MAX_RESULTS;
    // "8 Egmont Street, Kaponga, Hawera" is unmistakable although 8 Egmont Street, Hawera is close.
    boolean onlyExactMatch =
        isExact(parsed, best.address())
            && records.stream().filter(r -> isExact(parsed, r)).count() == 1;
    boolean clearWinner = complete && (onlyExactMatch || beats(best.confidence(), second));

    GeocodeStatus status;
    if (best.confidence() >= CONFIRM_THRESHOLD && clearWinner) {
      status = GeocodeStatus.CONFIRMED;
    } else if (!clearWinner) {
      status = GeocodeStatus.AMBIGUOUS;
    } else {
      status = GeocodeStatus.LOW_CONFIDENCE;
    }
    return new GeocodeResult(status, best, ranked);
  }

  static double score(ParsedAddress parsed, AddressRecord record) {
    Set<String> input = new HashSet<>(parsed.localityTokens());
    List<String> town = AddressNormaliser.words(record.town());
    // Only words that distinguish the suburb from its town count for the suburb: otherwise
    // "Auckland" alone would half-match the suburb "Auckland Central" and beat Northcote.
    List<String> suburb =
        AddressNormaliser.words(record.suburb()).stream().filter(w -> !town.contains(w)).toList();

    double suburbScore = overlap(suburb, input);
    double townScore = overlap(town, input);
    if (suburb.isEmpty()) {
      suburbScore = townScore;
    }
    if (town.isEmpty()) {
      townScore = suburbScore;
    }
    double score = BASE + LOCALITY_WEIGHT * suburbScore + LOCALITY_WEIGHT * townScore;

    String unit = AddressNormaliser.numberKey(record.unit());
    String wanted = AddressNormaliser.numberKey(parsed.unit());
    if (!wanted.isEmpty() && unit.isEmpty()) {
      score -= UNIT_MISSING_IN_DATA;
    } else if (!wanted.isEmpty() && !wanted.equals(unit)) {
      score -= UNIT_DIFFERENT;
    } else if (wanted.isEmpty() && !unit.isEmpty()) {
      score -= UNIT_NOT_GIVEN;
    }

    long unmatched = input.stream().filter(w -> !suburb.contains(w) && !town.contains(w)).count();
    score -= Math.min(MAX_UNMATCHED_PENALTY, unmatched * PER_UNMATCHED_WORD);

    return Math.round(Math.max(0, Math.min(1, score)) * 100) / 100.0;
  }

  /** Same unit, and the customer typed exactly this record's suburb and town words. */
  private static boolean isExact(ParsedAddress parsed, AddressRecord record) {
    Set<String> locality = new HashSet<>(AddressNormaliser.words(record.suburb()));
    locality.addAll(AddressNormaliser.words(record.town()));
    return locality.equals(new HashSet<>(parsed.localityTokens()))
        && AddressNormaliser.numberKey(parsed.unit())
            .equals(AddressNormaliser.numberKey(record.unit()));
  }

  /** Scores have two decimals, so compare in hundredths: 1.0 - 0.9 is just under 0.1 in binary. */
  private static boolean beats(double best, double second) {
    return Math.round((best - second) * 100) >= Math.round(MIN_MARGIN * 100);
  }

  private static double overlap(List<String> words, Set<String> input) {
    if (words.isEmpty()) {
      return 0;
    }
    return (double) words.stream().filter(input::contains).count() / words.size();
  }
}
