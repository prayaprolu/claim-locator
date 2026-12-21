package com.saipranava.claimlocator.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Validates the customer's address text before anything else touches it. Allow-list based: letters
 * in any script (Māori macrons), digits, and the punctuation addresses really use.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class AddressInputValidator {

  public static final int MIN_LENGTH = 5;
  public static final int MAX_LENGTH = 200;
  private static final Pattern ALLOWED = Pattern.compile("[\\p{L}\\p{M}0-9 ,./'#&()\\-]+");
  private static final Pattern HAS_DIGIT = Pattern.compile(".*[0-9].*");

  private AddressInputValidator() {}

  /** Returns human-readable problems; empty means valid. */
  public static List<String> validate(String address) {
    List<String> errors = new ArrayList<>();
    if (address == null || address.isBlank()) {
      errors.add("Enter the street address where the incident happened.");
      return errors;
    }
    String a = address.strip();
    if (a.length() < MIN_LENGTH) {
      errors.add("The address is too short.");
    }
    if (a.length() > MAX_LENGTH) {
      errors.add("The address must be at most " + MAX_LENGTH + " characters.");
    }
    if (!ALLOWED.matcher(a).matches()) {
      errors.add("The address contains characters that are not allowed.");
    }
    if (!HAS_DIGIT.matcher(a).matches()) {
      errors.add("Include the street number, for example '1 Queen Street'.");
    }
    return errors;
  }
}
