package com.saipranava.claimlocator.api;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal structured logger: one JSON object per line on stdout (CloudWatch Logs picks it up).
 *
 * <p>Privacy rule: callers never pass the address text, coordinates or client IP. We log outcomes
 * (statuses, zone id, confidence, latency) keyed by request id, which is enough to debug and to
 * alarm, without storing personal information in logs.
 */
public final class JsonLog {

  private JsonLog() {}

  public static void info(String requestId, String event, Map<String, ?> fields) {
    write("INFO", requestId, event, fields);
  }

  public static void warn(String requestId, String event, Map<String, ?> fields) {
    write("WARN", requestId, event, fields);
  }

  public static void error(String requestId, String event, Throwable t) {
    write("ERROR", requestId, event, Map.of("errorType", t.getClass().getSimpleName()));
  }

  private static void write(String level, String requestId, String event, Map<String, ?> fields) {
    Map<String, Object> line = new LinkedHashMap<>();
    line.put("timestamp", Instant.now().toString());
    line.put("level", level);
    line.put("requestId", requestId);
    line.put("event", event);
    line.putAll(fields);
    System.out.println(Json.write(line));
  }
}
