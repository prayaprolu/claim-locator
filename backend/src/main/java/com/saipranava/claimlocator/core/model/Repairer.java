package com.saipranava.claimlocator.core.model;

import java.util.Set;

/**
 * An approved repairer after validation and cleaning.
 *
 * @param name display name, already stripped of markup and control characters
 * @param phone normalised phone number, or {@code null} if the supplied value was unusable
 * @author Sai Pranava Rayaprolu
 */
public record Repairer(
    String id,
    String name,
    Set<String> zoneIds,
    GeoPoint location,
    RepairerStatus status,
    int weeklyCapacity,
    String phone) {

  public boolean isActive() {
    return status == RepairerStatus.ACTIVE;
  }
}
