package com.saipranava.claimlocator.core.model;

import java.time.LocalDate;
import org.locationtech.jts.geom.Geometry;

/**
 * One version of a repair service zone.
 *
 * <p>The same {@code id} may appear several times with different validity periods (boundary
 * history); only versions effective on a given date are considered.
 *
 * @param geometry polygon(s) in lon/lat (x = longitude, y = latitude), holes included
 * @param outerShell the same polygon(s) with every hole filled in; a point covered by this but not
 *     by {@code geometry} lies in an excluded area
 * @param validTo inclusive end date, or {@code null} for open-ended
 * @author Sai Pranava Rayaprolu
 */
public record Zone(
    String id,
    String name,
    int priority,
    boolean active,
    LocalDate validFrom,
    LocalDate validTo,
    Geometry geometry,
    Geometry outerShell) {

  /** Active and inside its (inclusive) validity period on {@code date}. */
  public boolean isEffectiveOn(LocalDate date) {
    return active && !date.isBefore(validFrom) && (validTo == null || !date.isAfter(validTo));
  }
}
