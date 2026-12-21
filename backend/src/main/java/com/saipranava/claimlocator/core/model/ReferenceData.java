package com.saipranava.claimlocator.core.model;

import java.util.List;

/**
 * Validated zones and repairers plus every issue found while loading them.
 *
 * @param version short content hash of the source files, reported by the health check so we always
 *     know which data a response was computed from
 * @author Sai Pranava Rayaprolu
 */
public record ReferenceData(
    List<Zone> zones, List<Repairer> repairers, List<DataIssue> issues, String version) {

  public ReferenceData {
    zones = List.copyOf(zones);
    repairers = List.copyOf(repairers);
    issues = List.copyOf(issues);
  }
}
