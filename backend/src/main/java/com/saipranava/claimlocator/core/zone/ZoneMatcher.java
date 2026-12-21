package com.saipranava.claimlocator.core.zone;

import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.Zone;
import com.saipranava.claimlocator.core.repairer.RankedRepairer;
import com.saipranava.claimlocator.core.repairer.RepairerRanker;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;

/**
 * Decides which service zone covers a point, applying the business rules in order:
 *
 * <ol>
 *   <li>only zones that are active and valid today (NZ date) count;
 *   <li>a point on a boundary (outer or hole) is inside;
 *   <li>a point in a hole is not in that zone; in a hole and no other zone is MANUAL_REFERRAL;
 *   <li>overlaps: lowest priority number wins; equal priority uses the {@link TieBreakPolicy}.
 * </ol>
 *
 * @author Sai Pranava Rayaprolu
 */
public final class ZoneMatcher {

  /**
   * Distance (degrees, ~1 cm) within which a point is treated as on the boundary. Decimal inputs
   * rarely land exactly on a diagonal edge in binary floating point; this keeps "on the line"
   * meaning what a person would expect, and is far below geocoder accuracy.
   */
  static final double BOUNDARY_TOLERANCE_DEG = 1e-7;

  private final List<Zone> zones;
  private final TieBreakPolicy policy;
  private final RepairerRanker ranker;
  private final GeometryFactory factory = new GeometryFactory();

  public ZoneMatcher(List<Zone> zones, TieBreakPolicy policy, RepairerRanker ranker) {
    this.zones = List.copyOf(zones);
    this.policy = policy;
    this.ranker = ranker;
  }

  public ZoneMatch match(GeoPoint location, LocalDate today) {
    Point point = factory.createPoint(new Coordinate(location.lon(), location.lat()));
    List<Zone> effective = effectiveZones(today);

    List<Zone> containing =
        effective.stream()
            .filter(z -> z.geometry().isWithinDistance(point, BOUNDARY_TOLERANCE_DEG))
            .toList();

    if (containing.isEmpty()) {
      return effective.stream()
          .filter(z -> z.outerShell().covers(point))
          .findFirst()
          .map(z -> new ZoneMatch(ZoneStatus.MANUAL_REFERRAL, z, List.of(), "IN_EXCLUDED_AREA"))
          .orElseGet(ZoneMatch::outside);
    }

    int best = containing.stream().mapToInt(Zone::priority).min().orElseThrow();
    List<Zone> tied =
        containing.stream()
            .filter(z -> z.priority() == best)
            .sorted(Comparator.comparing(Zone::id))
            .toList();
    if (tied.size() == 1) {
      return ZoneMatch.matched(tied.get(0), List.of(), "SINGLE_ZONE");
    }

    List<String> tiedIds = tied.stream().map(Zone::id).toList();
    return switch (policy) {
      case MANUAL_REFERRAL ->
          new ZoneMatch(ZoneStatus.MANUAL_REFERRAL, null, tiedIds, "PRIORITY_TIE");
      case LOWEST_ZONE_ID -> ZoneMatch.matched(tied.get(0), tiedIds, "PRIORITY_TIE_LOWEST_ID");
      case NEAREST_REPAIRER ->
          ZoneMatch.matched(nearest(tied, location), tiedIds, "PRIORITY_TIE_NEAREST_REPAIRER");
    };
  }

  /** Zones effective today; if one zone id has several valid versions, the newest wins. */
  List<Zone> effectiveZones(LocalDate today) {
    Map<String, Zone> byId = new LinkedHashMap<>();
    for (Zone z : zones) {
      if (z.isEffectiveOn(today)) {
        byId.merge(z.id(), z, (a, b) -> b.validFrom().isAfter(a.validFrom()) ? b : a);
      }
    }
    return List.copyOf(byId.values());
  }

  private Zone nearest(List<Zone> tied, GeoPoint location) {
    Zone winner = tied.get(0);
    double bestKm = Double.MAX_VALUE;
    for (Zone z : tied) { // tied is sorted by id, so strict '<' keeps the lowest id on equality
      List<RankedRepairer> top = ranker.rank(z.id(), location, 1);
      double km = top.isEmpty() ? Double.MAX_VALUE : top.get(0).distanceKm();
      if (km < bestKm) {
        bestKm = km;
        winner = z;
      }
    }
    return winner;
  }
}
