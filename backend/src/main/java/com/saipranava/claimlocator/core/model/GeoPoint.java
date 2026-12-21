package com.saipranava.claimlocator.core.model;

/**
 * A WGS 84 position in decimal degrees.
 *
 * @author Sai Pranava Rayaprolu
 */
public record GeoPoint(double lat, double lon) {

  public boolean isValidWgs84() {
    return Double.isFinite(lat)
        && Double.isFinite(lon)
        && lat >= -90
        && lat <= 90
        && lon >= -180
        && lon <= 180;
  }

  /**
   * Generous bounding box for New Zealand, including the Chatham Islands (which straddle the
   * antimeridian). Used only to detect obviously broken coordinates, never for routing.
   */
  public boolean isInNewZealand() {
    if (!isValidWgs84() || lat < -53 || lat > -29) {
      return false;
    }
    return lon >= 165 || lon <= -175;
  }

  public GeoPoint swapped() {
    return new GeoPoint(lon, lat);
  }

  public GeoPoint withLatitudeSignFlipped() {
    return new GeoPoint(-lat, lon);
  }
}
