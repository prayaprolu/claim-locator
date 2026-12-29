package com.saipranava.claimlocator.core.geocode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits a free-text NZ street address into unit, number, road and locality.
 *
 * <p>Deliberately simple and explainable. Where the road boundary is unclear (no comma, no road
 * type word) it returns up to {@link #MAX_INTERPRETATIONS} interpretations, most likely first; the
 * matcher tries them in order.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class AddressParser {

  static final int MAX_INTERPRETATIONS = 4;
  private static final int MAX_TOKENS_BEFORE_NUMBER = 3;

  private static final Pattern UNIT_SLASH_NUMBER =
      Pattern.compile("([A-Z0-9]{1,6})/([0-9]+[A-Z]?(?:-[0-9]+[A-Z]?)?)");
  private static final Pattern NUMBER = Pattern.compile("[0-9]+[A-Z]?(?:-[0-9]+[A-Z]?)?");
  private static final Pattern POSTCODE = Pattern.compile("[0-9]{4}");
  private static final Set<String> UNIT_WORDS =
      Set.of("UNIT", "FLAT", "APT", "APARTMENT", "SUITE", "SHOP", "U");
  private static final Set<String> IGNORED_WORDS = Set.of("NZ", "AOTEAROA");
  private static final Pattern HIGHWAY_NUMBER = Pattern.compile("[0-9]{1,2}[A-Z]?");

  private AddressParser() {}

  /** Returns interpretations, most likely first; empty if there is no street number + road. */
  public static List<ParsedAddress> parse(String input) {
    List<String> tokens = new ArrayList<>(Arrays.asList(AddressNormaliser.text(input).split(" ")));
    tokens.removeIf(String::isEmpty);

    String unit = "";
    // "Unit 2, 15 Queen St" / "Flat B 15 Queen St"
    if (tokens.size() > 2 && UNIT_WORDS.contains(tokens.get(0)) && !tokens.get(1).equals(",")) {
      unit = tokens.get(1);
      tokens.subList(0, tokens.get(2).equals(",") ? 3 : 2).clear();
    }
    // "Level 3, ..." carries no routing information.
    if (tokens.size() > 2 && tokens.get(0).equals("LEVEL")) {
      tokens.subList(0, tokens.get(2).equals(",") ? 3 : 2).clear();
    }

    int numberAt = -1;
    String number = null;
    for (int i = 0; i < Math.min(tokens.size(), MAX_TOKENS_BEFORE_NUMBER + 1); i++) {
      Matcher slash = UNIT_SLASH_NUMBER.matcher(tokens.get(i));
      if (slash.matches()) {
        unit = slash.group(1);
        number = slash.group(2);
        numberAt = i;
        break;
      }
      if (NUMBER.matcher(tokens.get(i)).matches()) {
        number = tokens.get(i);
        numberAt = i;
        break;
      }
    }
    if (numberAt < 0) {
      return List.of();
    }

    // The road is in the segment after the number, up to the next comma.
    int end = indexOf(tokens, ",", numberAt + 1);
    List<String> segment = tokens.subList(numberAt + 1, end);
    List<String> after = tokens.subList(Math.min(end + 1, tokens.size()), tokens.size());
    if (segment.isEmpty()) {
      return List.of();
    }

    Map<String, List<String>> roads = new LinkedHashMap<>(); // road key -> leftover segment words
    if (!after.isEmpty()) {
      // A comma normally ends the road name, which handles "Main Road Stoke, Stoke, Nelson".
      addRoad(roads, segment, segment.size());
    }
    int typeAt = firstRoadType(segment);
    if (typeAt > 0) {
      // "Alpine View Lane", "Olive View Heights Drive": the last of adjoining type words ends it.
      int lastTypeAt = typeAt;
      while (lastTypeAt + 1 < segment.size()
          && AddressNormaliser.ROAD_TYPES.containsKey(segment.get(lastTypeAt + 1))) {
        lastTypeAt++;
      }
      if (lastTypeAt > typeAt) {
        addRoad(roads, segment, lastTypeAt + 1);
      }
      // "State Highway 1 Moerewa"
      if (segment.get(typeAt).equals("HIGHWAY")
          && typeAt + 1 < segment.size()
          && HIGHWAY_NUMBER.matcher(segment.get(typeAt + 1)).matches()) {
        addRoad(roads, segment, typeAt + 2);
      }
      boolean suffix =
          typeAt + 1 < segment.size()
              && AddressNormaliser.ROAD_SUFFIXES.contains(segment.get(typeAt + 1));
      if (suffix) {
        addRoad(roads, segment, typeAt + 2);
      }
      addRoad(roads, segment, typeAt + 1);
    }
    addRoad(roads, segment, segment.size());

    String finalUnit = unit;
    String finalNumber = AddressNormaliser.numberKey(number);
    return roads.entrySet().stream()
        .limit(MAX_INTERPRETATIONS)
        .map(
            e -> {
              List<String> locality = new ArrayList<>(e.getValue());
              locality.addAll(after);
              locality.removeIf(
                  t -> t.equals(",") || POSTCODE.matcher(t).matches() || IGNORED_WORDS.contains(t));
              removeCountry(locality);
              return new ParsedAddress(finalUnit, finalNumber, e.getKey(), List.copyOf(locality));
            })
        .toList();
  }

  /** Drops "New Zealand" as a phrase, so that "New Plymouth" and "New Lynn" keep their "New". */
  private static void removeCountry(List<String> locality) {
    int at = Collections.indexOfSubList(locality, List.of("NEW", "ZEALAND"));
    if (at >= 0) {
      locality.subList(at, at + 2).clear();
    }
  }

  private static void addRoad(Map<String, List<String>> roads, List<String> segment, int length) {
    roads.putIfAbsent(
        AddressNormaliser.roadKey(segment.subList(0, length)),
        segment.subList(length, segment.size()));
  }

  private static int firstRoadType(List<String> segment) {
    for (int i = 1; i < segment.size(); i++) {
      if (AddressNormaliser.ROAD_TYPES.containsKey(segment.get(i))) {
        return i;
      }
    }
    return -1;
  }

  private static int indexOf(List<String> tokens, String value, int from) {
    for (int i = from; i < tokens.size(); i++) {
      if (tokens.get(i).equals(value)) {
        return i;
      }
    }
    return tokens.size();
  }
}
