# Design — Claim Location and Repairer Matching

Author: Sai Pranava Rayaprolu · Prices checked 21 Dec 2026 against the AWS Price List API (ap-southeast-2).

## 1. Architecture

```mermaid
flowchart LR
  U[Customer browser] -->|HTTPS| CF[CloudFront<br/>CSP, HSTS]
  CF -->|OAC| S3[(S3 private<br/>React app + config.json)]
  U -->|HTTPS, CORS: site only| API[API Gateway HTTP API<br/>150 rps stage throttle]
  API --> L[Lambda Java 21 arm64, SnapStart<br/>per-IP limiter · zones+repairers in jar]
  L -->|dynamodb:Query only| DDB[(DynamoDB<br/>LINZ NZ Addresses)]
  L --> CWL[CloudWatch Logs 14 days<br/>no address / IP]
  API --> CWA[Alarms: 5xx, volume] --> SNS[SNS email]
  B[AWS Budget USD 5] --> SNS
  LINZ[LINZ export] -.->|PrepareAddresses| A[(S3 asset)] -.->|import at create| DDB
```

Everything is one CDK stack (`infra/`), so `cdk destroy` removes it. Business logic lives in
`backend/.../core` (plain Java, no AWS imports); `aws/` and `local/` are thin adapters behind the
`AddressStore` port, so the same `ApiHandler` runs in Lambda and on a laptop.

**Region: ap-southeast-2 (Sydney).** The New Zealand region (ap-southeast-6) is opt-in and I could
not confirm HTTP API and SnapStart there. Sydney is the closest region with everything generally
available, and AWS acts as our agent under s11 of the Privacy Act 2020, so this is not a
cross-border *disclosure*. Moving is one flag (`-c region=ap-southeast-6`) and is my first production
change once the services there are confirmed.

## 2. Three most important decisions

**D1. Geocode against LINZ address data held in our own DynamoDB table, not a paid geocoder.**
Amazon Location Geocode (Core) costs $0.50 per 1,000. At 1× load (about 108k calls/month with
follow-ups) that is about **$54/month**, and **$540** at 10×. Its 20k free requests last only 3 months, and
Core results may not be stored, so I can't cache my way under $5. Stored results are $4.00 per 1,000.
*Rejected:* Amazon Location (cost, no caching); NZ Post / Addressfinder (paid after a trial,
contract needed); public Nominatim (usage policy forbids production use). *Chosen:* LINZ NZ Addresses
(authoritative, CC BY 4.0, storage allowed, refreshed weekly), imported into DynamoDB with
`pk = road`, `sk = number#unit#id`. A lookup is one Query of about 0.5 RCU. Geocoding then costs $0 at
any load, **abuse cannot run up a geocoding bill**, and no customer address leaves our account.
*Cost of the choice:* I own matching quality. There is no typo tolerance yet (a misspelt street
returns "not found", never a guess), and I own a refresh step.

**D2. Serverless (HTTP API + Lambda + DynamoDB) over containers or a VM.** Load is about 0.03 rps
on average with short storms, so scale-to-zero fits. Every component sits in an always-free
allowance or costs cents. *Rejected:* App Runner/ECS + ALB (an ALB alone is about $20/month);
EC2 t4g free tier (12 months only, and we'd own patching). Java cold starts are handled by
SnapStart (no extra charge for Java) and by doing all loading at init.

**D3. Fail safe on uncertain data: correct only unambiguous errors, otherwise drop and report.**
Each correction is a documented step in code (`core/data`). The supplied files stay byte-for-byte
as supplied (hashes in `data/README.md`). A geocode is used for routing only when it is
`CONFIRMED` (confidence ≥ 0.75 *and* ≥ 0.10 ahead of the runner-up). Otherwise the customer picks
from candidates. *Rejected:* rejecting a whole file on any issue (blocks the business over one bad
row), hand-cleaning (forbidden, not repeatable), best-effort guessing (silent mis-routing).

**Equal-priority overlap (CEN/WST).** I chose `NEAREST_REPAIRER`: the tied zone whose nearest
eligible repairer is closest wins, and the zone id breaks any remaining tie. The customer gets the
quickest help, and a zone with no available repairer can never win. The response lists
`tiedZoneIds` so a handler can see it happened. It's one setting (`-c tieBreakPolicy=MANUAL_REFERRAL`
or `LOWEST_ZONE_ID`), and all three options are tested.

Other recorded choices: boundary tolerance 1e-7° (about 1 cm, below geocoder accuracy); "today" means
`Pacific/Auckland`; distance ties are compared at the displayed 0.01 km; a zone with no active
repairer returns `MATCHED` with no repairers, and the UI says a handler will call; business outcomes
(not found, ambiguous, outside, referral) return HTTP 200 with explicit status fields; 503 only
when the address store is down.

## 3. Data issues found and how each is handled

| # | Record | Issue | Handling |
|---|---|---|---|
| 1 | STH | Every coordinate is `[lat, lon]` | Swapped in code, because *all* points are swapped and the result is in NZ; warning |
| 2 | EST | Ring not closed | First point appended; warning |
| 3 | EST | Self-intersecting (bowtie) | Repaired with JTS `GeometryFixer` (two lobes kept); warning: claims team to redraw |
| 4 | NS ×2 | Same id, 2024 boundary valid to 2025-06-30 | Treated as history; only the version valid today (NZ) is used; inclusive dates tested |
| 5 | RDN | `active: false` | Never matched. Rodney addresses are `OUTSIDE`; R024 (RDN only) is never offered |
| 6 | CEN | Hole (excluded precinct) | Inside the hole and in no other zone gives `MANUAL_REFERRAL`; hole edge counts as inside |
| 7 | CEN/WST | Overlap with equal priority 1 | Tie-break policy (above) |
| 8 | CEN | Free-text `notes` | Never returned by the API |
| 9 | R003, R010 | Status `Active`, ` active ` | Trimmed and upper-cased; info |
| 10 | R007 ×2 | Duplicate id (different name, capacity, phone) | First row kept, second ignored and reported, so the same repairer is never offered twice |
| 11 | R008 | Latitude positive (+36.85) | Sign corrected *only because* the corrected point is inside its own zone; otherwise dropped |
| 12 | R017 | Lat/lon swapped | Swapped *only because* the swapped point is inside its zone (STH) |
| 13 | R013 | No coordinates | Dropped (can't rank by distance); error |
| 14 | R014 | Name contains `<img onerror>` | Markup stripped at load, HTML-safe JSON output, React escaping, CSP |
| 15 | R025 | Zone `CBD` doesn't exist | Reference dropped; repairer never offered (I don't guess it meant CEN) |
| 16 | R009 | Name with quoted comma | Parsed with a real CSV parser (commons-csv) |
| 17 | R004, R021 | `SUSPENDED` | Excluded, as the rule requires |
| 18 | R007 (2nd) | Phone in national format | Phone validated; shown as supplied |

The full report is printed at start-up (structured log), counted in `/v1/health`, and runs on
demand via `make validate-data` (also in CI). Fixtures cover each case: `SuppliedDataPackTest`.

**Publishing updates (claims team).** Today: the claims team edits the two files with GitHub's
web editor and opens a pull request. CI runs `ValidateData` and the tests, and the report shows
exactly what will be corrected or dropped. A reviewer approves, and the deploy publishes it (the new
`dataVersion` appears in `/v1/health` and every response). Next step: a "data inbox" S3 bucket
that validates on upload and needs one approval before it goes live, with no developer involved.
LINZ addresses are refreshed by re-running `make linz-data` and deploying, which builds a fresh
table from the new import.

## 4. Cost model (USD/month, list prices, Sydney, no credits assumed)

Assumptions: 3,000 lookups/day × 30 = 90k, plus 20% follow-up calls ("did you mean") = **108k API
calls**. Storms: 4 × (20 rps × 10 min) = 48k. Abuse: 2 × (100 rps × 1 h) = **720k**, rejected by the
per-IP limiter before any database work and not logged per request. Lambda 1 GB, about 60 ms per
lookup and about 5 ms per rejected call.

| Item | Unit price | 1× | 10× (1.08M lookups) |
|---|---|---|---|
| API Gateway HTTP API | $1.29 / million | 876k → **$1.13** | 1.85M → **$2.38** |
| Lambda requests | $0.20 / M, 1M always free | $0 | $0.17 |
| Lambda compute (arm64) | $0.0000133334 / GB-s, 400k GB-s free | about 13k GB-s → $0 | about 70k GB-s → $0 |
| DynamoDB | 20 RCU + 1 WCU provisioned, storage < 1 GB | $0 (25/25 RCU/WCU, 25 GB always free) | $0 (storm peak about 10 RCU) |
| DynamoDB import (one-off per refresh) | $0.171 / GB | about $0.06 per LINZ refresh | same |
| CloudWatch Logs | $0.67 / GB, 5 GB free | about 0.3 GB → $0 | about 1.0 GB → $0 |
| Alarms (2), metrics, SNS email | 10 alarms / 1,000 emails free | $0 | $0 |
| CloudFront + S3 | 1 TB + 10M requests always free; S3 < 0.1 GB | about $0.01 | about $0.01 |
| AWS Budgets (1 budget) | first budgets free | $0 | $0 |
| Geocoding (LINZ, CC BY 4.0) | $0 per request | $0 | $0 |
| **Total** | | **≈ $1.15** (about $0.20 without abuse) | **≈ $2.60** |
| *Amazon Location, for comparison* | $0.50 / 1,000 Core | *$54* | *$540* |

On a new AWS account's Free plan, credits cover even these cents for six months. **Where the
ceiling stops holding:** a sustained *distributed* flood at the 150 rps stage cap would cost about $1.29
per million requests. Controls are the volume alarm (≥ 50k requests/hour), the $5 Budget alerts
(20%, 80%, forecast 100%), and the runbook: lower the stage throttle with one CDK change, or
attach WAF rate-based rules. WAF is about $6+/month, so it is my production recommendation, not part
of the demo.

## 5. Threat model (top five)

| Threat | Mitigation | Residual |
|---|---|---|
| **Cost / availability abuse** (scripted flood) | No paid per-request dependency; per-IP limit 30/min per instance (429, not logged); 150 rps stage throttle sized above storm + abuse so genuine users aren't throttled; volume alarm; Budget | Distributed attack: stage cap + runbook / WAF |
| **Stored XSS from partner data** (R014) or injection via the address | Allow-list input validation (≤ 200 chars) on client and server; markup stripped at load; HTML-safe JSON (`< > & '` escaped); React escaping, `dangerouslySetInnerHTML` banned by lint; CSP `script-src 'self'`; `nosniff` | None known |
| **Personal information exposure** (addresses are PI) | No address, coordinates or IP in logs; nothing stored; 14-day retention; no third-party geocoder; HTTPS only + HSTS; CORS limited to the site | Address echoed only to the requester |
| **Mis-routing** from bad data or a weak geocode | Fail closed on unusable files; confidence + margin rule; candidates instead of guesses; data report in CI; `dataVersion` in every response | Typos give "not found", not a match |
| **Over-privilege / leaked secrets / supply chain** | Runtime role = `logs:PutLogEvents` on its log group + `dynamodb:Query` on one table; no API keys anywhere (nothing to leak in repo or bundle); `npm audit` 0 known vulnerabilities; lockfiles; CI with read-only token | CDK's deploy-time helper uses `cloudfront:CreateInvalidation` on `*` (deploy-time only, not runtime) |

**Privacy decisions.** *Logged:* request id, route, HTTP status, geocode status, confidence, zone
id/status, repairer count, latency, enough to debug and alarm. *Not logged:* address text,
coordinates, IP (Privacy Act principles 1 and 9: collect and keep only what the purpose needs).
*Stored:* nothing. The service makes no record of a claim. *Retention:* 14 days for operational
logs. API Gateway access logs and CloudFront logs are off, because they would contain IPs.

## 6. Before production at an insurer

1. Move to ap-southeast-6, or get data-residency sign-off for Sydney. Custom domain with TLS 1.2+ policy.
2. Put the API behind the claims portal's authentication (or a WAF + bot control), not open to the internet.
3. Better matching: typo-tolerant search and type-ahead over LINZ data. Weekly automated LINZ
   refresh via its changeset API, with blue/green table swap and smoke tests.
4. Self-service data publishing with approval and an audit trail; data-quality thresholds that block publishing.
5. Operability: dashboard, X-Ray tracing, synthetic canary, on-call runbook, load test in CI,
   `cdk-nag` policy checks, Dependabot.
6. Accessibility audit with real assistive technology; Te Reo Māori content review.
