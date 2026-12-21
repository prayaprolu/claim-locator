package com.saipranava.claimlocator.core.geocode;

/** The address store could not be reached; the API answers 503, never a guessed location. */
public class AddressStoreUnavailableException extends RuntimeException {
  public AddressStoreUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
