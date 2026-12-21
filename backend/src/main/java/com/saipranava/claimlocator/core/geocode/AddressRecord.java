package com.saipranava.claimlocator.core.geocode;

import com.saipranava.claimlocator.core.model.GeoPoint;

/**
 * One authoritative address (from LINZ NZ Addresses).
 *
 * @param unit unit/flat value, empty if none
 * @param number street number key, e.g. "15A"
 * @param roadKey canonical road key, see {@link AddressNormaliser#roadKey(String)}
 */
public record AddressRecord(
    String id,
    String fullAddress,
    String unit,
    String number,
    String roadKey,
    String suburb,
    String town,
    GeoPoint location) {}
