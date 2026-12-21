package com.saipranava.claimlocator.core.geocode;

/** Geocoding outcome. Only {@link #CONFIRMED} may be used for routing. */
public enum GeocodeStatus {
  CONFIRMED,
  /** Two or more equally plausible addresses; the customer must choose. */
  AMBIGUOUS,
  /** One plausible address, but not a strong enough match to use without confirmation. */
  LOW_CONFIDENCE,
  NOT_FOUND
}
