package com.saipranava.claimlocator.core.data;

/** The file as a whole is unusable (wrong format, missing columns). The service fails closed. */
public class DataLoadException extends RuntimeException {
  public DataLoadException(String message) {
    super(message);
  }

  public DataLoadException(String message, Throwable cause) {
    super(message, cause);
  }
}
