package com.saipranava.claimlocator.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.saipranava.claimlocator.core.geocode.AddressStore;
import com.saipranava.claimlocator.core.geocode.AddressStoreUnavailableException;
import com.saipranava.claimlocator.core.geocode.InMemoryAddressStore;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** End-to-end through the HTTP layer with the supplied data pack and sample addresses. */
class ApiHandlerTest {

  // 2026-12-21 10:00 NZDT
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-20T21:00:00Z"), ZoneOffset.UTC);
  private static ApiHandler api;

  @BeforeAll
  static void setUp() throws Exception {
    api = handler(InMemoryAddressStore.fromFile(Path.of("../data/sample-addresses.csv")), "1000");
  }

  private static ApiHandler handler(AddressStore store, String rateLimit) {
    return AppFactory.create(store, Map.of("RATE_LIMIT_PER_MINUTE", rateLimit)::get, CLOCK);
  }

  private static ApiResponse post(ApiHandler h, String body) {
    return h.handle(new ApiRequest("POST", "/v1/locate", body, "203.0.113.9", "req-1"));
  }

  private static JsonNode locate(String address) throws Exception {
    ApiResponse r = post(api, Json.write(Map.of("address", address)));
    assertThat(r.status()).isEqualTo(200);
    return Json.MAPPER.readTree(r.body());
  }

  @Test
  void matchedAddressReturnsZoneAndThreeRepairers() throws Exception {
    JsonNode r = locate("1 Queen Street, Auckland Central, Auckland 1010");
    assertThat(r.at("/address/status").asText()).isEqualTo("CONFIRMED");
    assertThat(r.at("/address/matched").asText())
        .isEqualTo("1 Queen Street, Auckland Central, Auckland");
    assertThat(r.at("/zone/status").asText()).isEqualTo("MATCHED");
    assertThat(r.at("/zone/id").asText()).isEqualTo("CEN");
    assertThat(r.at("/repairers")).hasSize(3);
    assertThat(r.at("/repairers/0/id").asText()).isEqualTo("R005");
    assertThat(r.at("/requestId").asText()).isEqualTo("req-1");
  }

  @Test
  void ambiguousAddressReturnsCandidatesAndNoLocation() throws Exception {
    JsonNode r = locate("1 Queen Street");
    assertThat(r.at("/address/status").asText()).isEqualTo("AMBIGUOUS");
    assertThat(r.at("/candidates").size()).isGreaterThan(1);
    assertThat(r.get("location").isNull()).isTrue();
    assertThat(r.get("zone").isNull()).isTrue();
    assertThat(r.at("/repairers")).isEmpty();
  }

  @Test
  void notFound() throws Exception {
    assertThat(locate("999 Nowhere Road, Auckland").at("/address/status").asText())
        .isEqualTo("NOT_FOUND");
  }

  @Test
  void outsideAllZones() throws Exception {
    JsonNode r = locate("1 Lambton Quay, Pipitea, Wellington");
    assertThat(r.at("/zone/status").asText()).isEqualTo("OUTSIDE");
    assertThat(r.at("/repairers")).isEmpty();
  }

  @Test
  void excludedPrecinctIsManualReferral() throws Exception {
    JsonNode r = locate("2 Park Road, Grafton, Auckland");
    assertThat(r.at("/zone/status").asText()).isEqualTo("MANUAL_REFERRAL");
    assertThat(r.at("/zone/reason").asText()).isEqualTo("IN_EXCLUDED_AREA");
    assertThat(r.at("/repairers")).isEmpty();
  }

  @Test
  void overlapReportsTheTie() throws Exception {
    JsonNode r = locate("1500 Great North Road, Waterview, Auckland");
    assertThat(r.at("/zone/status").asText()).isEqualTo("MATCHED");
    assertThat(r.at("/zone/tiedZoneIds").toString()).isEqualTo("[\"CEN\",\"WST\"]");
  }

  @Test
  void inactiveRodneyIsOutside() throws Exception {
    assertThat(locate("1 Hibiscus Coast Highway, Orewa").at("/zone/status").asText())
        .isEqualTo("OUTSIDE");
  }

  @Test
  void outputIsHtmlSafe() {
    ApiResponse r =
        post(api, Json.write(Map.of("address", "1500 Great North Road, Waterview, Auckland")));
    // "Grey Lynn Panel, Paint & Glass" is in the top 3 here; & must be escaped.
    assertThat(r.body()).contains("Paint \\u0026 Glass").doesNotContain("&", "<", ">");
  }

  @Test
  void rejectsInvalidInput() throws Exception {
    for (String body :
        new String[] {
          "",
          "not json",
          "{}",
          "{\"address\": 42}",
          "{\"address\":\"<script>1</script>\"}",
          "{\"address\":\"Queen Street\"}",
          "{\"address\":\"" + "1 a".repeat(80) + "\"}"
        }) {
      ApiResponse r = post(api, body);
      assertThat(r.status()).as(body).isEqualTo(400);
      assertThat(Json.MAPPER.readTree(r.body()).at("/error/code").asText())
          .isEqualTo("INVALID_INPUT");
    }
    assertThat(post(api, "{\"address\":\"" + "x".repeat(5000) + "\"}").status()).isEqualTo(413);
  }

  @Test
  void unknownRouteAndWrongMethod() {
    assertThat(api.handle(new ApiRequest("GET", "/nope", null, "1.1.1.1", "r")).status())
        .isEqualTo(404);
    ApiResponse r = api.handle(new ApiRequest("GET", "/v1/locate", null, "1.1.1.1", "r"));
    assertThat(r.status()).isEqualTo(405);
    assertThat(r.headers()).containsEntry("Allow", "POST");
  }

  @Test
  void healthReportsDataVersionAndNzDate() throws Exception {
    ApiResponse r = api.handle(new ApiRequest("GET", "/v1/health", null, "1.1.1.1", "r"));
    JsonNode body = Json.MAPPER.readTree(r.body());
    assertThat(r.status()).isEqualTo(200);
    assertThat(body.get("today").asText()).isEqualTo("2026-12-21");
    assertThat(body.get("dataVersion").asText()).hasSize(12);
    assertThat(r.headers()).containsEntry("Cache-Control", "no-store");
  }

  @Test
  void rateLimitsPerClient() {
    ApiHandler limited = handler(new InMemoryAddressStore(java.util.List.of()), "2");
    String body = "{\"address\":\"1 Queen Street\"}";
    assertThat(post(limited, body).status()).isEqualTo(200);
    assertThat(post(limited, body).status()).isEqualTo(200);
    ApiResponse third = post(limited, body);
    assertThat(third.status()).isEqualTo(429);
    assertThat(third.headers()).containsKey("Retry-After");
    // A different client is unaffected.
    assertThat(
            limited
                .handle(new ApiRequest("POST", "/v1/locate", body, "198.51.100.1", "r"))
                .status())
        .isEqualTo(200);
  }

  @Test
  void storeOutageIsServiceUnavailableNotAGuess() {
    AddressStore broken =
        (road, number) -> {
          throw new AddressStoreUnavailableException("down", new RuntimeException());
        };
    ApiResponse r = post(handler(broken, "100"), "{\"address\":\"1 Queen Street\"}");
    assertThat(r.status()).isEqualTo(503);
    assertThat(r.body()).contains("SERVICE_UNAVAILABLE");
  }
}
