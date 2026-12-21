package com.saipranava.claimlocator.core.model;

/**
 * A problem found in the supplied reference data and what the loader did about it.
 *
 * @param source file the issue came from
 * @param recordRef the zone id / repairer id / row number concerned
 * @param code stable machine-readable code (used in tests and the data report)
 * @param action what the service did about it
 * @author Sai Pranava Rayaprolu
 */
public record DataIssue(
    Severity severity, String source, String recordRef, String code, String action) {

  @Override
  public String toString() {
    return severity + " " + source + " [" + recordRef + "] " + code + ": " + action;
  }
}
