package com.saipranava.claimlocator.core.ratelimit;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-key request limit in fixed one-minute windows, held in memory.
 *
 * <p>Each Lambda instance keeps its own counts, so a single client can get at most {@code limit ×
 * instances} through; that is acceptable because a request that gets through costs almost nothing
 * (no paid geocoder), and the hard backstop is API Gateway stage throttling. The map is bounded
 * (LRU) so a flood of distinct keys cannot exhaust memory.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class FixedWindowRateLimiter {

  private static final long WINDOW_MILLIS = 60_000;

  private final int limitPerWindow;
  private final Clock clock;
  private final Map<String, long[]> windows; // key -> {windowStart, count}

  public FixedWindowRateLimiter(int limitPerWindow, int maxKeys, Clock clock) {
    this.limitPerWindow = limitPerWindow;
    this.clock = clock;
    this.windows =
        new LinkedHashMap<>(16, 0.75f, true) {
          @Override
          protected boolean removeEldestEntry(Map.Entry<String, long[]> eldest) {
            return size() > maxKeys;
          }
        };
  }

  /** Records a request for {@code key}; returns false if it is over the limit. */
  public synchronized boolean tryAcquire(String key) {
    long now = clock.millis();
    long windowStart = now - (now % WINDOW_MILLIS);
    long[] w = windows.computeIfAbsent(key, k -> new long[] {windowStart, 0});
    if (w[0] != windowStart) {
      w[0] = windowStart;
      w[1] = 0;
    }
    return ++w[1] <= limitPerWindow;
  }

  /** Seconds until the current window ends (for the Retry-After header). */
  public long retryAfterSeconds() {
    return (WINDOW_MILLIS - (clock.millis() % WINDOW_MILLIS)) / 1000 + 1;
  }
}
