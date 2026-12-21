package com.saipranava.claimlocator.core;

import com.saipranava.claimlocator.core.geocode.AddressMatcher;
import com.saipranava.claimlocator.core.geocode.GeocodeResult;
import com.saipranava.claimlocator.core.geocode.GeocodeStatus;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.repairer.RankedRepairer;
import com.saipranava.claimlocator.core.repairer.RepairerRanker;
import com.saipranava.claimlocator.core.zone.TieBreakPolicy;
import com.saipranava.claimlocator.core.zone.ZoneMatch;
import com.saipranava.claimlocator.core.zone.ZoneMatcher;
import com.saipranava.claimlocator.core.zone.ZoneStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * The whole use case, free of any cloud dependency: geocode, then (only if confirmed) zone, then
 * (only if matched) repairers.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class LocateService {

  public static final ZoneId NZ = ZoneId.of("Pacific/Auckland");

  private final AddressMatcher geocoder;
  private final ZoneMatcher zoneMatcher;
  private final RepairerRanker ranker;
  private final Clock clock;

  public LocateService(
      AddressMatcher geocoder, ReferenceData data, TieBreakPolicy policy, Clock clock) {
    this.geocoder = geocoder;
    this.ranker = new RepairerRanker(data.repairers());
    this.zoneMatcher = new ZoneMatcher(data.zones(), policy, ranker);
    this.clock = clock;
  }

  public LocateResult locate(String address) {
    GeocodeResult geocode = geocoder.geocode(address);
    if (geocode.status() != GeocodeStatus.CONFIRMED) {
      return new LocateResult(geocode, null, List.of());
    }
    GeoPoint location = geocode.best().address().location();
    return locateConfirmed(geocode, location);
  }

  private LocateResult locateConfirmed(GeocodeResult geocode, GeoPoint location) {
    ZoneMatch zone = zoneMatcher.match(location, today());
    List<RankedRepairer> repairers =
        zone.status() == ZoneStatus.MATCHED
            ? ranker.rank(zone.zone().id(), location, RepairerRanker.DEFAULT_LIMIT)
            : List.of();
    return new LocateResult(geocode, zone, repairers);
  }

  /** Today's date in New Zealand, whatever the server's time zone. */
  public LocalDate today() {
    return LocalDate.now(clock.withZone(NZ));
  }
}
