// Author: Sai Pranava Rayaprolu
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, before, test } from "node:test";
import { gunzipSync } from "node:zlib";
import { createHandler, loadSite } from "./index.mjs";

let root;
let handle;

before(() => {
  root = mkdtempSync(join(tmpdir(), "site-"));
  mkdirSync(join(root, "assets"));
  writeFileSync(join(root, "index.html"), "<h1>Māori</h1>");
  writeFileSync(join(root, "config.json"), '{"apiBaseUrl":"http://localhost:8080"}');
  writeFileSync(join(root, "assets", "app-abc123.js"), "console.log(1)");
  handle = createHandler(loadSite(root));
});
after(() => rmSync(root, { recursive: true }));

const get = (rawPath, headers = {}) =>
  handle({ rawPath, headers, requestContext: { domainName: "abc.example.com" } });
const text = (response) => Buffer.from(response.body, "base64").toString("utf8");

test("serves index.html at / with macrons intact and without long caching", async () => {
  const res = await get("/");
  assert.equal(res.statusCode, 200);
  assert.equal(res.headers["content-type"], "text/html; charset=utf-8");
  assert.equal(res.headers["cache-control"], "no-cache");
  assert.equal(text(res), "<h1>Māori</h1>");
});

test("compresses when the browser accepts gzip", async () => {
  const res = await get("/assets/app-abc123.js", { "accept-encoding": "gzip, br" });
  assert.equal(res.headers["content-encoding"], "gzip");
  assert.match(res.headers["cache-control"], /immutable/);
  assert.equal(gunzipSync(Buffer.from(res.body, "base64")).toString(), "console.log(1)");
});

test("config.json points at the host that served it, not the local development file", async () => {
  const res = await get("/config.json");
  assert.deepEqual(JSON.parse(text(res)), { apiBaseUrl: "https://abc.example.com" });
  assert.equal(res.headers["cache-control"], "no-store");
});

test("unknown and traversal paths are 404", async () => {
  for (const path of ["/nope", "/../index.mjs", "/%2e%2e/index.mjs", "/assets/", "/v1/unknown"]) {
    assert.equal((await get(path)).statusCode, 404, path);
  }
});

test("every response, including 404, carries the security headers", async () => {
  for (const path of ["/", "/config.json", "/nope"]) {
    const { headers } = await get(path);
    assert.match(headers["content-security-policy"], /script-src 'self'/);
    assert.match(headers["content-security-policy"], /frame-ancestors 'none'/);
    assert.equal(headers["x-content-type-options"], "nosniff");
    assert.ok(headers["strict-transport-security"]);
  }
});

test("fails at start-up if the site was not built", () => {
  assert.throws(() => loadSite(join(root, "assets")), /index\.html not found/);
});
