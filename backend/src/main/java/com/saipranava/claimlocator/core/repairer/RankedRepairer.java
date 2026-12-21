package com.saipranava.claimlocator.core.repairer;

import com.saipranava.claimlocator.core.model.Repairer;

/** A recommended repairer with its distance from the incident. */
public record RankedRepairer(Repairer repairer, double distanceKm) {}
