package com.saipranava.claimlocator.core.geocode;

import java.util.List;

/**
 * @param best the top candidate (only to be used for routing when status is CONFIRMED), or null
 * @param candidates top candidates for the customer to choose from, best first
 */
public record GeocodeResult(
    GeocodeStatus status, AddressCandidate best, List<AddressCandidate> candidates) {

  static GeocodeResult notFound() {
    return new GeocodeResult(GeocodeStatus.NOT_FOUND, null, List.of());
  }
}
