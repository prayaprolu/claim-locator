package com.saipranava.claimlocator.core.model;

/** How serious a data issue is. */
public enum Severity {
  /** Noted for the claims team; no effect on routing. */
  INFO,
  /** Corrected automatically, or a record was dropped; routing is still safe. */
  WARNING,
  /** A record could not be used at all. */
  ERROR
}
