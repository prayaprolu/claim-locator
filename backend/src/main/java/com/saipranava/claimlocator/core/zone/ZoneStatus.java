package com.saipranava.claimlocator.core.zone;

/** Outcome of zone matching. */
public enum ZoneStatus {
  /** Exactly one winning zone. */
  MATCHED,
  /** Not in any effective zone. */
  OUTSIDE,
  /** Needs a human: in an excluded area (hole), or an unresolved priority tie. */
  MANUAL_REFERRAL
}
