package com.saipranava.claimlocator.core.zone;

/**
 * What to do when a point is in two or more zones that share the lowest priority. The business has
 * not decided, so this is a configuration value ({@code TIE_BREAK_POLICY}), not code.
 */
public enum TieBreakPolicy {
  /**
   * Default. Pick the tied zone whose nearest eligible repairer is closest to the incident: the
   * customer gets the quickest help, and a zone with no available repairer never wins a tie.
   * Deterministic (zone id breaks any remaining tie).
   */
  NEAREST_REPAIRER,
  /** Send to a claims handler. Safest, but adds manual work for every overlap address. */
  MANUAL_REFERRAL,
  /** Alphabetically first zone id. Simple and predictable, but arbitrary for the customer. */
  LOWEST_ZONE_ID
}
