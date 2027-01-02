# Claim Location and Repairer Matching Service

Given a New Zealand street address, the service finds where the incident happened, which repair
service zone covers it, and the nearest approved repairers. It is a React front end and a JSON API
on AWS, built to run inside the AWS Free Tier.

Author: **Sai Pranava Rayaprolu**

| | |
|---|---|
| Front end | <https://vaxslti2u0.execute-api.ap-southeast-2.amazonaws.com> |
| API | Same address: `POST /v1/locate`, [`GET /v1/health`](https://vaxslti2u0.execute-api.ap-southeast-2.amazonaws.com/v1/health) |
| Time spent | About 10–12 hours, including setup, testing and deployment |
| Design, data issues, cost and threat model | [DESIGN.md](DESIGN.md) |
| How AI was used | [AI_USAGE.md](AI_USAGE.md) |

## Stack and why

| Layer | Choice | Why |
|---|---|---|
| Business logic | Java 21, plain (no framework); JTS for geometry; commons-csv | Team language; JTS is the reference implementation for point-in-polygon, holes and boundaries; easy to unit test without AWS |
| API runtime | AWS Lambda (Java 21, arm64, SnapStart) behind API Gateway HTTP API | Scales to zero, costs cents at this load, HTTPS by default; SnapStart removes most Java cold-start time at no charge |
| Geocoding | LINZ NZ Addresses (CC BY 4.0) in DynamoDB | Authoritative NZ data, $0 per lookup, storage allowed, addresses never leave our account (see DESIGN.md D1) |
| Front end | React 19 + TypeScript + Vite, served by a small Node.js Lambda on the same address as the API | Team stack; one HTTPS address, so no CORS; strict CSP. CloudFront was the first choice (see DESIGN.md D2) |
| Infrastructure | AWS CDK (TypeScript), one stack | Deploys into an empty account, and `cdk destroy` removes it |
| Quality | JUnit 5 + AssertJ, Vitest + Testing Library, google-java-format (Spotless), ESLint + Prettier, GitHub Actions | |

```
backend/   Java: core/ (pure logic) · api/ (HTTP semantics) · aws/ (Lambda, DynamoDB) · local/ · tools/
frontend/  React + TypeScript app
infra/     CDK stack · site/ (Lambda that serves the front end)
data/      Data pack exactly as supplied + sample addresses
```

## Run and test locally (no AWS account needed)

Prerequisites: JDK 21+, Maven 3.9+, Node 22+.

```bash
make test        # backend (JUnit), frontend (Vitest) and site server (node:test)
make lint        # formatting and lint checks for all three parts
```

Both commands install the npm packages they need first.

Install the web app's packages once:

```bash
(cd frontend && npm ci)
```

Then run the API and the web app in two terminals:

```bash
make run-api     # http://localhost:8080, uses data/sample-addresses.csv
make run-web     # http://localhost:5173
```

Try it with curl:

```bash
curl -s localhost:8080/v1/health
curl -s -X POST localhost:8080/v1/locate -H 'content-type: application/json' \
  -d '{"address":"1 Queen Street, Auckland Central, Auckland 1010"}'
```

The sample address file has 16 hand-made addresses with approximate coordinates. Each one
exercises a case: matched, ambiguous (`1 Queen Street`), outside (`1 Lambton Quay, Pipitea,
Wellington`), excluded precinct (`2 Park Road, Grafton, Auckland`), equal-priority overlap
(`1500 Great North Road, Waterview, Auckland`), inactive zone (`1 Hibiscus Coast Highway, Orewa`),
macrons (`1 Ti Rakau Dr, Botany Downs`). Some of these do not exist in real
life, so they only work with the sample file.

To run locally against all of New Zealand, prepare the full LINZ data (see "Prepare address data"
below), then (needs about 2 GB of memory):

```bash
ADDRESS_FILE=../data/addresses-import.csv.gz make run-api
```

Real addresses for each case, checked against the 19 December 2026 LINZ release:

| Case | Address |
|---|---|
| Matched | `1 Queen Street, Auckland Central, Auckland 1010` |
| Ambiguous | `1 Queen Street` |
| Outside all zones | `1 Lambton Quay, Wellington` |
| Excluded precinct, manual referral | `100 Park Road, Grafton, Auckland` |
| Equal priority, CEN wins | `5 Riversdale Road, Avondale, Auckland` |
| Equal priority, WST wins | `23 Portage Road, New Lynn, Auckland` |
| Inactive zone, so outside | `282 Hibiscus Coast Highway, Orewa` |

Check the supplied data and see every issue the loader finds:

```bash
make validate-data
```

## API

`POST /v1/locate` with body `{"address": "..."}` (at most 200 characters).

| Status | Meaning |
|---|---|
| 200 | Lookup completed. Read `address.status`: `CONFIRMED` / `AMBIGUOUS` / `LOW_CONFIDENCE` / `NOT_FOUND`. If confirmed, read `zone.status`: `MATCHED` / `OUTSIDE` / `MANUAL_REFERRAL` |
| 400 | Invalid input (`error.details` lists the problems) |
| 429 | Rate limited (`Retry-After` header) |
| 503 | Address store unavailable. Never a guessed answer |

The response follows the brief's suggested shape, with additions explained in
`backend/.../api/LocateResponse.java`: `address.status`, `candidates` (for "did you mean"),
`zone.reason`, `zone.tiedZoneIds`, `repairers[].phone` and `dataVersion`.

`GET /v1/health` returns status, data version, NZ date, loaded counts and data-issue counts.

## Deploy to AWS

Prerequisites: the local tools above, plus AWS CLI 2.32 or later (`brew install awscli`).

**1. One-time setup**

1. Create an AWS account. Choose the **Free plan**, so credits apply, and turn on MFA.
2. Sign in from the terminal. This opens the browser and gives temporary credentials, so there are
   no access keys to store:

```bash
aws login --profile claim-locator --region ap-southeast-2
```

   If your organisation uses IAM Identity Center, use `aws configure sso` instead. The sign-in needs
   administrator access, for deploying only; the app's runtime role is least-privilege.

3. Use that profile in this terminal, and check that it prints the right account number:

```bash
export AWS_PROFILE=claim-locator
```

```bash
aws sts get-caller-identity
```

4. Bootstrap CDK once per account and region:

```bash
(cd infra && npm ci && npx cdk bootstrap --app "" aws://$(aws sts get-caller-identity --query Account --output text)/ap-southeast-2)
```

**2. Prepare address data.** Choose one option.

- *Sample data* (quick, 16 addresses):

```bash
make sample-data
```

- *Full LINZ data* (about 2.4 million addresses; use this for the live demo). Sign in at LINZ, open
  [NZ Addresses, layer 123113](https://data.linz.govt.nz/layer/123113-nz-addresses/), choose
  **Export**, then format **CSV** for the whole of New Zealand, and download the zip into
  `data/linz/` (git-ignored). Then:

```bash
make linz-data LINZ=data/linz/<downloaded-file>.zip
```

**3. Deploy** (a few minutes with sample data; allow 20 to 30 minutes with full LINZ data, because the
DynamoDB import alone takes about 15):

```bash
make deploy EMAIL=you@example.com
```

`make deploy` rebuilds everything first. It does not ask for confirmation, so check the account in
step 1 before running it.

The stack outputs are `SiteUrl`, `ApiUrl` and `AddressTable`. Confirm the SNS
subscription email so alarms and budget alerts reach you. The deploy also creates a USD 5 monthly
**AWS Budget** (alerts at 20% and 80% actual, and 100% forecast). Evidence, 29 December 2026
(alerts go to the same SNS topic as the alarms; a test alarm email was received that day):

![AWS Budget claim-locator-monthly-5usd, USD 5 monthly, healthy](docs/budget-evidence.png)

Options (pass with `-c` to `cdk deploy`): `region=ap-southeast-6`, `tieBreakPolicy=MANUAL_REFERRAL`
or `LOWEST_ZONE_ID`, `monthlyBudgetUsd=5`, `addressFile=<path>`.

`SiteUrl` and `ApiUrl` are the same address. Check the live API:

```bash
curl -s <ApiUrl>/v1/health
```

Alerts by budget only show spending after credits, so also check the credit balance in Billing.

**Load test, 28 December 2026, live site, one client.** At 100 requests/s for 25 seconds, the per-IP
limiter was rejecting almost everything (429) within 7 seconds. The website loaded in every check during
a separate 10-second run at the same rate. 61 of 2,500 requests (2.4%) got a 503, because this new account
is limited to 10 concurrent Lambda executions (the usual default is 1,000). A storm from many
different addresses has not been tested.

If CloudFormation reports `The security token included in the request is invalid`, or stays on
`creating CloudFormation changeset`, the sign-in is probably too old. Sign out of the AWS console in
the browser, run `aws logout --profile claim-locator`, then sign in again.

**Destroy everything** (one command):

```bash
make destroy
```

This removes every resource in the stack. If a deploy failed or was cancelled during the address
import, also run `aws dynamodb list-tables`: AWS can leave the half-imported table behind, and it must
be deleted by hand. The shared `CDKToolkit` bootstrap stack stays. Delete it
from the CloudFormation console if you no longer use CDK in this account.

## Updating zones and repairers

The claims team edits `data/service_zones.geojson` or `data/repairers.csv` in a pull request. CI
prints the data-quality report. After approval, `make deploy` publishes it. See DESIGN.md §3.

## Data attribution

Address data: sourced from the LINZ Data Service and licensed for reuse under the
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) licence. Zone and repairer data in `data/` is fictitious.
