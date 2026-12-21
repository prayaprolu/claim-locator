# Claim Location and Repairer Matching Service

Given a New Zealand street address, the service finds where the incident happened, which repair
service zone covers it, and the nearest approved repairers. It is a React front end and a JSON API
on AWS, built to run inside the AWS Free Tier.

Author: **Sai Pranava Rayaprolu**

| | |
|---|---|
| Front end | `https://<distribution>.cloudfront.net` *(filled in after deploy)* |
| API | `https://<api-id>.execute-api.ap-southeast-2.amazonaws.com` *(filled in after deploy)* |
| Time spent | *(filled in honestly by the author)* |
| Design, data issues, cost and threat model | [DESIGN.md](DESIGN.md) |
| How AI was used | [AI_USAGE.md](AI_USAGE.md) |

## Stack and why

| Layer | Choice | Why |
|---|---|---|
| Business logic | Java 21, plain (no framework); JTS for geometry; commons-csv | Team language; JTS is the reference implementation for point-in-polygon, holes and boundaries; easy to unit test without AWS |
| API runtime | AWS Lambda (Java 21, arm64, SnapStart) behind API Gateway HTTP API | Scales to zero, costs cents at this load, HTTPS by default; SnapStart removes most Java cold-start time at no charge |
| Geocoding | LINZ NZ Addresses (CC BY 4.0) in DynamoDB | Authoritative NZ data, $0 per lookup, storage allowed, addresses never leave our account (see DESIGN.md D1) |
| Front end | React 19 + TypeScript + Vite, served by CloudFront from a private S3 bucket | Team stack; static hosting is free and fast; strict CSP |
| Infrastructure | AWS CDK (TypeScript), one stack | Deploys into an empty account, and `cdk destroy` removes it |
| Quality | JUnit 5 + AssertJ, Vitest + Testing Library, google-java-format (Spotless), ESLint + Prettier, GitHub Actions | |

```
backend/   Java: core/ (pure logic) · api/ (HTTP semantics) · aws/ (Lambda, DynamoDB) · local/ · tools/
frontend/  React + TypeScript app
infra/     CDK stack
data/      Data pack exactly as supplied + sample addresses
```

## Run and test locally (no AWS account needed)

Prerequisites: JDK 21+, Maven 3.9+, Node 22+.

```bash
make test        # backend (JUnit) + frontend (Vitest)
make lint        # formatting and lint checks for all three parts
```

Run the API and the web app in two terminals:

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
macrons (`1 Ti Rakau Dr, Botany Downs`). To run locally against the full LINZ data, set
`ADDRESS_FILE=/path/to/linz-export.csv` before `make run-api` (needs about 2 GB of heap).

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

**1. One-time setup**

1. Create an AWS account. Choose the **Free plan**, so charges are blocked and credits apply. Turn on MFA for the root user.
2. In IAM Identity Center, create a user with the `AdministratorAccess` permission set (only for
   deploying; the app's runtime role is least-privilege).
3. Install and sign in to the AWS CLI:

```bash
brew install awscli
```

```bash
aws configure sso
```

```bash
export AWS_PROFILE=<the profile name you chose>
```

4. Bootstrap CDK once per account and region:

```bash
cd infra && npm ci && npx cdk bootstrap aws://$(aws sts get-caller-identity --query Account --output text)/ap-southeast-2
```

**2. Prepare address data.** Choose one option.

- *Sample data* (quick, 16 addresses):

```bash
make sample-data
```

- *Full LINZ data* (recommended for the live demo). Sign in at <https://data.linz.govt.nz>, open the
  **NZ Addresses** layer, choose **Export**, then format **CSV** for the whole of New Zealand, and
  download the zip into `data/linz/` (git-ignored). Then:

```bash
make linz-data LINZ=data/linz/<downloaded-file>.zip
```

**3. Deploy** (about 10 minutes, longer with full LINZ data while DynamoDB imports):

```bash
make deploy EMAIL=you@example.com
```

The stack outputs are `SiteUrl`, `ApiUrl` and `AddressTable`. Confirm the SNS subscription email
so alarms and budget alerts reach you. The deploy also creates a USD 5 monthly **AWS Budget**
(alerts at 20% and 80% actual, and 100% forecast). For evidence, see Billing → Budgets →
`claim-locator-5usd`.

Options (pass with `-c` to `cdk deploy`): `region=ap-southeast-6`, `tieBreakPolicy=MANUAL_REFERRAL`
or `LOWEST_ZONE_ID`, `monthlyBudgetUsd=5`, `addressFile=<path>`.

**Destroy everything** (one command):

```bash
make destroy
```

This removes every resource in the stack. The shared `CDKToolkit` bootstrap stack stays. Delete it
from the CloudFormation console if you no longer use CDK in this account.

## Updating zones and repairers

The claims team edits `data/service_zones.geojson` or `data/repairers.csv` in a pull request. CI
prints the data-quality report. After approval, `make deploy` publishes it. See DESIGN.md §3.

## Data attribution

Address data: sourced from the LINZ Data Service and licensed for reuse under the
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) licence. Zone and repairer data in `data/` is fictitious.
