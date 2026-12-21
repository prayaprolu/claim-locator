package com.saipranava.claimlocator.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.saipranava.claimlocator.core.AddressInputValidator;
import com.saipranava.claimlocator.core.LocateResult;
import com.saipranava.claimlocator.core.LocateService;
import com.saipranava.claimlocator.core.geocode.AddressStoreUnavailableException;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.model.Severity;
import com.saipranava.claimlocator.core.ratelimit.FixedWindowRateLimiter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP semantics for the API, independent of where it runs (Lambda or the local server).
 *
 * <p>Status codes: 200 for every completed lookup, including "not found", "ambiguous", "outside"
 * and "manual referral" (they are valid answers, distinguished by status fields); 400 invalid
 * input; 404/405 unknown route; 413 body too large; 429 rate limited; 503 address store
 * unavailable; 500 unexpected.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class ApiHandler {

  static final int MAX_BODY_BYTES = 4096;

  private final LocateService service;
  private final ReferenceData data;
  private final FixedWindowRateLimiter limiter;

  public ApiHandler(LocateService service, ReferenceData data, FixedWindowRateLimiter limiter) {
    this.service = service;
    this.data = data;
    this.limiter = limiter;
  }

  public ApiResponse handle(ApiRequest req) {
    long start = System.nanoTime();
    ApiResponse response;
    Map<String, Object> logFields = new LinkedHashMap<>();
    try {
      response = route(req, logFields);
    } catch (AddressStoreUnavailableException e) {
      JsonLog.error(req.requestId(), "address_store_unavailable", e);
      response =
          error(
              req.requestId(),
              503,
              "SERVICE_UNAVAILABLE",
              "The address service is temporarily unavailable. Please try again shortly.",
              List.of(),
              Map.of("Retry-After", "5"));
    } catch (RuntimeException e) {
      JsonLog.error(req.requestId(), "unhandled_error", e);
      response =
          error(
              req.requestId(), 500, "INTERNAL_ERROR", "Something went wrong.", List.of(), Map.of());
    }
    logFields.put("method", req.method());
    logFields.put("path", req.path());
    logFields.put("status", response.status());
    logFields.put("latencyMs", (System.nanoTime() - start) / 1_000_000);
    // Rejected-by-rate-limit requests are not logged one by one: under a flood that would be the
    // main cost an attacker could drive (CloudWatch Logs ingestion). API Gateway 4xx metrics
    // still count them.
    if (response.status() != 429) {
      JsonLog.info(req.requestId(), "request_completed", logFields);
    }
    return response;
  }

  private ApiResponse route(ApiRequest req, Map<String, Object> log) {
    String path = req.path() == null ? "" : req.path();
    String method = req.method() == null ? "" : req.method();
    return switch (path) {
      case "/v1/health" -> method.equals("GET") ? health(req) : methodNotAllowed(req, "GET");
      case "/v1/locate" -> method.equals("POST") ? locate(req, log) : methodNotAllowed(req, "POST");
      default -> error(req.requestId(), 404, "NOT_FOUND", "No such endpoint.", List.of(), Map.of());
    };
  }

  private ApiResponse health(ApiRequest req) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("status", "ok");
    body.put("dataVersion", data.version());
    body.put("today", service.today().toString());
    body.put("zoneVersionsLoaded", data.zones().size());
    body.put("repairersLoaded", data.repairers().size());
    body.put(
        "dataIssues",
        Map.of(
            "warnings",
                data.issues().stream().filter(i -> i.severity() == Severity.WARNING).count(),
            "errors", data.issues().stream().filter(i -> i.severity() == Severity.ERROR).count()));
    return ok(req.requestId(), body);
  }

  private ApiResponse locate(ApiRequest req, Map<String, Object> log) {
    if (req.sourceIp() != null && !limiter.tryAcquire(req.sourceIp())) {
      log.put("rateLimited", true);
      return error(
          req.requestId(),
          429,
          "RATE_LIMITED",
          "Too many requests. Please wait a minute and try again.",
          List.of(),
          Map.of("Retry-After", Long.toString(limiter.retryAfterSeconds())));
    }

    String body = req.body() == null ? "" : req.body();
    if (body.length() > MAX_BODY_BYTES) {
      return error(
          req.requestId(),
          413,
          "PAYLOAD_TOO_LARGE",
          "Request body too large.",
          List.of(),
          Map.of());
    }
    String address;
    try {
      JsonNode json = Json.MAPPER.readTree(body);
      JsonNode node = json == null ? null : json.get("address");
      if (node == null || !node.isTextual()) {
        return badRequest(req, List.of("Body must be JSON: {\"address\": \"...\"}."));
      }
      address = node.asText();
    } catch (Exception e) {
      return badRequest(req, List.of("Body must be JSON: {\"address\": \"...\"}."));
    }

    List<String> problems = AddressInputValidator.validate(address);
    if (!problems.isEmpty()) {
      log.put("validation", "failed");
      return badRequest(req, problems);
    }

    String input = address.strip();
    LocateResult result = service.locate(input);
    log.put("geocodeStatus", result.geocode().status().name());
    if (result.geocode().best() != null) {
      log.put("confidence", result.geocode().best().confidence());
    }
    if (result.zone() != null) {
      log.put("zoneStatus", result.zone().status().name());
      log.put("zoneReason", result.zone().reason());
      if (result.zone().zone() != null) {
        log.put("zoneId", result.zone().zone().id());
      }
    }
    log.put("repairerCount", result.repairers().size());
    return ok(req.requestId(), LocateResponse.from(req.requestId(), data.version(), input, result));
  }

  private ApiResponse methodNotAllowed(ApiRequest req, String allowed) {
    return error(
        req.requestId(),
        405,
        "METHOD_NOT_ALLOWED",
        "Use " + allowed + ".",
        List.of(),
        Map.of("Allow", allowed));
  }

  private ApiResponse badRequest(ApiRequest req, List<String> problems) {
    return error(
        req.requestId(), 400, "INVALID_INPUT", "The request is not valid.", problems, Map.of());
  }

  private static ApiResponse ok(String requestId, Object body) {
    return new ApiResponse(200, Json.write(body), ApiResponse.baseHeaders(requestId));
  }

  private static ApiResponse error(
      String requestId,
      int status,
      String code,
      String message,
      List<String> details,
      Map<String, String> extraHeaders) {
    Map<String, Object> err = new LinkedHashMap<>();
    err.put("code", code);
    err.put("message", message);
    if (!details.isEmpty()) {
      err.put("details", details);
    }
    Map<String, String> headers = new HashMap<>(ApiResponse.baseHeaders(requestId));
    headers.putAll(extraHeaders);
    return new ApiResponse(
        status, Json.write(Map.of("requestId", requestId, "error", err)), headers);
  }
}
