package com.saipranava.claimlocator.core.geocode;

import java.util.List;

/** Looks up authoritative addresses. Implementations: in-memory (tests, local) and DynamoDB. */
public interface AddressStore {

  /**
   * Max records returned for one road + number. Every unit in a building is a record: the largest
   * in LINZ data (Dec 2026) is 542, at 8 Nugent Street, so this leaves headroom. If it is ever
   * reached the list may be incomplete, and the matcher refuses to confirm.
   */
  int MAX_RESULTS = 1000;

  /**
   * All addresses on {@code roadKey} with street number {@code number} (any unit).
   *
   * @throws AddressStoreUnavailableException if the store cannot be reached
   */
  List<AddressRecord> find(String roadKey, String number);
}
