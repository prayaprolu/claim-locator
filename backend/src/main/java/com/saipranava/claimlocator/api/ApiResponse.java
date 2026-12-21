package com.saipranava.claimlocator.api;

import java.util.Map;

/** Transport-neutral HTTP response. */
public record ApiResponse(int status, String body, Map<String, String> headers) {

  /** Headers on every response: JSON only, never cached, never sniffed. */
  public static Map<String, String> baseHeaders(String requestId) {
    return Map.of(
        "Content-Type", "application/json; charset=utf-8",
        "Cache-Control", "no-store",
        "X-Content-Type-Options", "nosniff",
        "X-Request-Id", requestId);
  }
}
