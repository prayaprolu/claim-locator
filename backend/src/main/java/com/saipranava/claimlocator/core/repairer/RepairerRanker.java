package com.saipranava.claimlocator.core.repairer;

import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.Repairer;
import java.util.Comparator;
import java.util.List;

/**
 * Picks repairers for a zone: ACTIVE only, servicing the zone, nearest first by great-circle
 * distance, ties broken by higher weekly capacity (then by id, so results are deterministic).
 *
 * <p>Two distances count as a tie when they are equal at the precision we show the customer ({@link
 * #TIE_PRECISION_KM}); comparing raw doubles would make "ties" depend on float noise.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class RepairerRanker {

  public static final int DEFAULT_LIMIT = 3;
  static final double TIE_PRECISION_KM = 0.01;

  private final List<Repairer> repairers;

  public RepairerRanker(List<Repairer> repairers) {
    this.repairers = List.copyOf(repairers);
  }

  public List<RankedRepairer> rank(String zoneId, GeoPoint incident, int limit) {
    Comparator<RankedRepairer> order =
        Comparator.comparingLong(
                (RankedRepairer r) -> Math.round(r.distanceKm() / TIE_PRECISION_KM))
            .thenComparing(r -> r.repairer().weeklyCapacity(), Comparator.reverseOrder())
            .thenComparing(r -> r.repairer().id());
    return repairers.stream()
        .filter(Repairer::isActive)
        .filter(r -> r.zoneIds().contains(zoneId))
        .map(r -> new RankedRepairer(r, Haversine.distanceKm(incident, r.location())))
        .sorted(order)
        .limit(limit)
        .toList();
  }
}
