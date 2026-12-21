package com.saipranava.claimlocator.core.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class FixedWindowRateLimiterTest {

  private final AtomicLong now =
      new AtomicLong(Instant.parse("2026-12-21T00:00:00Z").toEpochMilli());
  private final Clock clock =
      new Clock() {
        @Override
        public ZoneOffset getZone() {
          return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
          return this;
        }

        @Override
        public Instant instant() {
          return Instant.ofEpochMilli(now.get());
        }
      };

  @Test
  void allowsUpToTheLimitThenResetsNextWindow() {
    FixedWindowRateLimiter l = new FixedWindowRateLimiter(3, 100, clock);
    assertThat(l.tryAcquire("a")).isTrue();
    assertThat(l.tryAcquire("a")).isTrue();
    assertThat(l.tryAcquire("a")).isTrue();
    assertThat(l.tryAcquire("a")).isFalse();
    assertThat(l.tryAcquire("b")).isTrue();
    now.addAndGet(60_000);
    assertThat(l.tryAcquire("a")).isTrue();
  }

  @Test
  void boundedMemoryEvictsOldestKeys() {
    FixedWindowRateLimiter l = new FixedWindowRateLimiter(1, 2, clock);
    l.tryAcquire("a");
    l.tryAcquire("b");
    l.tryAcquire("c"); // evicts "a"
    assertThat(l.tryAcquire("a")).isTrue();
  }
}
