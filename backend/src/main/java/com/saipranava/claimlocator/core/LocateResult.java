package com.saipranava.claimlocator.core;

import com.saipranava.claimlocator.core.geocode.GeocodeResult;
import com.saipranava.claimlocator.core.repairer.RankedRepairer;
import com.saipranava.claimlocator.core.zone.ZoneMatch;
import java.util.List;

/**
 * Outcome of one locate request.
 *
 * @param zone null unless the address was CONFIRMED
 * @param repairers empty unless the zone was MATCHED
 */
public record LocateResult(GeocodeResult geocode, ZoneMatch zone, List<RankedRepairer> repairers) {}
