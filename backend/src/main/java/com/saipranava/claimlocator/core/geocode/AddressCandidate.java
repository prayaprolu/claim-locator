package com.saipranava.claimlocator.core.geocode;

/** An address with the matcher's confidence (0..1). */
public record AddressCandidate(AddressRecord address, double confidence) {}
