package com.saipranava.claimlocator.core.repairer;

import com.saipranava.claimlocator.core.model.GeoPoint;

/** Great-circle distance on a spherical Earth (IUGG mean radius). */
public final class Haversine {
  static final double EARTH_RADIUS_KM = 6371.0088;

  private Haversine() {}

  public static double distanceKm(GeoPoint a, GeoPoint b) {
    double dLat = Math.toRadians(b.lat() - a.lat());
    double dLon = Math.toRadians(b.lon() - a.lon());
    double h =
        Math.sin(dLat / 2) * Math.sin(dLat / 2)
            + Math.cos(Math.toRadians(a.lat()))
                * Math.cos(Math.toRadians(b.lat()))
                * Math.sin(dLon / 2)
                * Math.sin(dLon / 2);
    return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1, Math.sqrt(h)));
  }
}
