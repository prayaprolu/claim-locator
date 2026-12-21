package com.saipranava.claimlocator.core.geocode;

import java.util.List;

/** Looks up authoritative addresses. Implementations: in-memory (tests, local) and DynamoDB. */
public interface AddressStore {

  /** Max records returned for one road + number (a busy road name across NZ is well below). */
  int MAX_RESULTS = 50;

  /**
   * All addresses on {@code roadKey} with street number {@code number} (any unit).
   *
   * @throws AddressStoreUnavailableException if the store cannot be reached
   */
  List<AddressRecord> find(String roadKey, String number);
}
