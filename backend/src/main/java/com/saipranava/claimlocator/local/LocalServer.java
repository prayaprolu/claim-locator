package com.saipranava.claimlocator.local;

import com.saipranava.claimlocator.api.ApiHandler;
import com.saipranava.claimlocator.api.ApiRequest;
import com.saipranava.claimlocator.api.ApiResponse;
import com.saipranava.claimlocator.api.AppFactory;
import com.saipranava.claimlocator.core.geocode.InMemoryAddressStore;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.UUID;

/**
 * Runs the exact same {@link ApiHandler} as Lambda on http://localhost:8080, with an in-memory
 * address store. No AWS account needed.
 *
 * <p>{@code ADDRESS_FILE} (default {@code ../data/sample-addresses.csv}): a LINZ export or a
 * prepared import file. {@code PORT} (default 8080). CORS allows the Vite dev server only.
 */
public final class LocalServer {

  private static final String DEV_ORIGIN = "http://localhost:5173";

  public static void main(String[] args) throws IOException {
    String file = System.getenv().getOrDefault("ADDRESS_FILE", "../data/sample-addresses.csv");
    int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
    InMemoryAddressStore store = InMemoryAddressStore.fromFile(Path.of(file));
    System.out.println("Loaded " + store.size() + " addresses from " + file);
    ApiHandler api = AppFactory.create(store, System::getenv, Clock.systemUTC());

    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
    server.createContext("/", exchange -> handle(api, exchange));
    server.start();
    System.out.println(
        "Listening on http://localhost:" + port + " (POST /v1/locate, GET /v1/health)");
  }

  private static void handle(ApiHandler api, HttpExchange ex) throws IOException {
    try (ex) {
      ex.getResponseHeaders().add("Access-Control-Allow-Origin", DEV_ORIGIN);
      if (ex.getRequestMethod().equals("OPTIONS")) {
        ex.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST");
        ex.getResponseHeaders().add("Access-Control-Allow-Headers", "content-type");
        ex.sendResponseHeaders(204, -1);
        return;
      }
      String body;
      try (InputStream in = ex.getRequestBody()) {
        body = new String(in.readNBytes(64 * 1024), StandardCharsets.UTF_8);
      }
      ApiResponse r =
          api.handle(
              new ApiRequest(
                  ex.getRequestMethod(),
                  ex.getRequestURI().getPath(),
                  body,
                  ex.getRemoteAddress().getAddress().getHostAddress(),
                  UUID.randomUUID().toString()));
      r.headers().forEach((k, v) -> ex.getResponseHeaders().add(k, v));
      byte[] bytes = r.body().getBytes(StandardCharsets.UTF_8);
      ex.sendResponseHeaders(r.status(), bytes.length);
      try (OutputStream out = ex.getResponseBody()) {
        out.write(bytes);
      }
    }
  }

  private LocalServer() {}
}
