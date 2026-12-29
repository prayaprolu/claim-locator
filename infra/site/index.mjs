// Serves the built React app through API Gateway. Author: Sai Pranava Rayaprolu
//
// The files are read into memory once, at start-up, and requests are looked up in that map. A
// request path therefore never reaches the file system, so "../" tricks cannot read other files.
import { readdirSync, readFileSync } from "node:fs";
import { extname, join, relative, sep } from "node:path";
import { gzipSync } from "node:zlib";

const CONTENT_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
};

export const SECURITY_HEADERS = {
  "content-security-policy": [
    "default-src 'self'",
    "connect-src 'self'",
    "img-src 'self' data:",
    "style-src 'self'",
    "script-src 'self'",
    "object-src 'none'",
    "base-uri 'self'",
    "form-action 'self'",
    "frame-ancestors 'none'",
  ].join("; "),
  "strict-transport-security": "max-age=31536000; includeSubDomains",
  "x-content-type-options": "nosniff",
  "x-frame-options": "DENY",
  "referrer-policy": "no-referrer",
};

/** Reads every servable file under root into a map of URL path to content. */
export function loadSite(root) {
  const files = new Map();
  for (const entry of readdirSync(root, { recursive: true, withFileTypes: true })) {
    const type = CONTENT_TYPES[extname(entry.name)];
    if (!entry.isFile() || !type) continue;
    const file = join(entry.parentPath, entry.name);
    const body = readFileSync(file);
    files.set("/" + relative(root, file).split(sep).join("/"), {
      type,
      body,
      gzipped: gzipSync(body),
    });
  }
  if (!files.has("/index.html")) throw new Error(`index.html not found in ${root}`);
  return files;
}

function respond(statusCode, type, cacheControl, body, extraHeaders = {}) {
  return {
    statusCode,
    headers: {
      ...SECURITY_HEADERS,
      "content-type": type,
      "cache-control": cacheControl,
      ...extraHeaders,
    },
    body: body.toString("base64"),
    isBase64Encoded: true,
  };
}

export function createHandler(files) {
  return async (event) => {
    const path = event.rawPath === "/" ? "/index.html" : event.rawPath;

    // The site and the API share one address, so the app calls the host it was loaded from.
    if (path === "/config.json") {
      const config = { apiBaseUrl: `https://${event.requestContext.domainName}` };
      return respond(200, CONTENT_TYPES[".json"], "no-store", Buffer.from(JSON.stringify(config)));
    }

    const file = files.get(path);
    if (!file) {
      return respond(404, "text/plain; charset=utf-8", "no-store", Buffer.from("Not found"));
    }

    // Vite puts a content hash in the names under /assets/, so those files never change.
    const cache = path.startsWith("/assets/") ? "public, max-age=31536000, immutable" : "no-cache";
    const vary = { vary: "accept-encoding" };
    return /\bgzip\b/.test(event.headers?.["accept-encoding"] ?? "")
      ? respond(200, file.type, cache, file.gzipped, { ...vary, "content-encoding": "gzip" })
      : respond(200, file.type, cache, file.body, vary);
  };
}

// SITE_ROOT is set only in Lambda; tests call the functions above directly.
export const handler = process.env.SITE_ROOT
  ? createHandler(loadSite(process.env.SITE_ROOT))
  : undefined;
