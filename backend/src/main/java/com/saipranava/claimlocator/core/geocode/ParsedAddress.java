package com.saipranava.claimlocator.core.geocode;

import java.util.List;

/**
 * One interpretation of the customer's input.
 *
 * @param unit flat/unit, or empty
 * @param number street number key, e.g. "15A" or "15-17"
 * @param roadKey canonical road key, e.g. "QUEEN ST"
 * @param localityTokens remaining words (suburb, town); postcodes removed because LINZ address data
 *     has no postcodes
 */
public record ParsedAddress(
    String unit, String number, String roadKey, List<String> localityTokens) {}
