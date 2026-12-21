package com.saipranava.claimlocator.core.zone;

import com.saipranava.claimlocator.core.model.Zone;
import java.util.List;

/**
 * @param zone the winning zone (MATCHED), the zone whose excluded area contains the point
 *     (MANUAL_REFERRAL / IN_EXCLUDED_AREA), or {@code null}
 * @param tiedZoneIds zones that tied on priority (empty if no tie)
 * @param reason machine-readable reason, e.g. IN_EXCLUDED_AREA, PRIORITY_TIE
 */
public record ZoneMatch(ZoneStatus status, Zone zone, List<String> tiedZoneIds, String reason) {

  static ZoneMatch matched(Zone zone, List<String> tied, String reason) {
    return new ZoneMatch(ZoneStatus.MATCHED, zone, tied, reason);
  }

  static ZoneMatch outside() {
    return new ZoneMatch(ZoneStatus.OUTSIDE, null, List.of(), "NOT_IN_ANY_ZONE");
  }
}
