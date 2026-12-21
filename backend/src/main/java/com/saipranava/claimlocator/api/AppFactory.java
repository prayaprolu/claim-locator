package com.saipranava.claimlocator.api;

import com.saipranava.claimlocator.core.LocateService;
import com.saipranava.claimlocator.core.data.ReferenceDataLoader;
import com.saipranava.claimlocator.core.geocode.AddressMatcher;
import com.saipranava.claimlocator.core.geocode.AddressStore;
import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.ratelimit.FixedWindowRateLimiter;
import com.saipranava.claimlocator.core.zone.TieBreakPolicy;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.function.Function;

/**
 * Wires the application from environment-style configuration. Shared by Lambda and local runs so
 * both behave identically.
 *
 * <ul>
 *   <li>{@code TIE_BREAK_POLICY}: NEAREST_REPAIRER (default) | MANUAL_REFERRAL | LOWEST_ZONE_ID
 *   <li>{@code RATE_LIMIT_PER_MINUTE}: per client IP, per instance (default 30)
 * </ul>
 */
public final class AppFactory {

  private AppFactory() {}

  public static ApiHandler create(AddressStore store, Function<String, String> env, Clock clock) {
    ReferenceData data =
        ReferenceDataLoader.fromClasspath(LocalDate.now(clock.withZone(LocateService.NZ)));
    for (DataIssue issue : data.issues()) {
      JsonLog.info(
          "startup",
          "data_issue",
          Map.of(
              "severity", issue.severity().name(),
              "source", issue.source(),
              "record", issue.recordRef(),
              "code", issue.code()));
    }

    TieBreakPolicy policy =
        TieBreakPolicy.valueOf(orDefault(env.apply("TIE_BREAK_POLICY"), "NEAREST_REPAIRER"));
    int perMinute = Integer.parseInt(orDefault(env.apply("RATE_LIMIT_PER_MINUTE"), "30"));

    LocateService service = new LocateService(new AddressMatcher(store), data, policy, clock);
    JsonLog.info(
        "startup",
        "service_ready",
        Map.of(
            "dataVersion",
            data.version(),
            "tieBreakPolicy",
            policy.name(),
            "rateLimitPerMinute",
            perMinute));
    return new ApiHandler(service, data, new FixedWindowRateLimiter(perMinute, 10_000, clock));
  }

  private static String orDefault(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value.strip();
  }
}
