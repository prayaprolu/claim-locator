# AI usage

## 1. Tools and models

I used AI heavily: Claude Code wrote almost all of this project. I set the constraints, answered its
questions, ran the app myself and supplied the address data.

| Who / what | Did what |
|---|---|
| Claude Code (Claude Opus 5.5, then Opus 5.6) in the Claude desktop app | Read the brief and data pack; proposed the design; wrote the Java, API, React and CDK code, the tests and the first drafts of all documents; ran the builds, tests, curl and browser checks; looked up AWS prices in the AWS Price List API; made the git commits, under my name, at my request |
| Me (Sai Pranava Rayaprolu) | Chose Java and React/TypeScript; set the no-spend limit; accepted LINZ as the address source; created and signed in to the AWS account; ran the app locally; ran the AWS deployments; questioned its address coverage; downloaded the full LINZ data |

## 2. Prompts that mattered

Excerpts, as I typed them.

1. Kick-off: *"use the AI at the level what it can be used as per the document … AWS I need you to
   understand and use only the free plans that are available for my project. I don't want to spend
   any money since it's only for the work project. Ask me if any follow up's"*. The cost limit
   shaped the design: it ruled out a paid geocoder.
2. Answering its geocoding question: *"if there is no limitation in the document … feel free to use
   the recommended but if they said something only specific use that."* This led to LINZ, which
   Appendix B of the brief names as acceptable.
3. *"before we deploy I want to run in local, tell me the steps"*. I wanted to see it working before
   anything went to AWS.
4. After running it: *"it works, but did they mention it must be across New Zealand and any addresses
   must work or to provide only few sampl addresses?"* This was the most useful one. Until then the
   app had only been run on 16 sample addresses. Loading all 2.4 million LINZ addresses exposed
   items 1 to 3 below.

## 3. Where the AI output was wrong, too costly or over-engineered

| # | What it suggested | How it was noticed | What was done instead |
|---|---|---|---|
| 1 | An importer using guessed LINZ column names, tested only on its own sample file | Checked against the real LINZ download | Rewritten for the real columns; files with missing columns are now rejected |
| 2 | An address parser that dropped "New" from "New Plymouth" and "New Lynn", and a 50-record limit that was too small for large buildings | Running thousands of real addresses | Only the phrase "New Zealand" is dropped; the limit is 1,000, and a full page is never confirmed |
| 3 | Demo addresses, such as `2 Park Road, Grafton`, that do not exist, and a dead LINZ link | Looking them up in the real data; opening the link | Real addresses for every case, and the correct layer (123113) |
| 4 | Scoring that **confirmed** the CBD for the ambiguous `1 Queen Street, Auckland` | A test for that case failed | Only suburb words that differ from the town name count (`AddressMatcher.score`) |
| 5 | A "known" Auckland to Wellington distance of 493.6 km in a test | The test failed; the expected value was wrong, not the code | A value that can be checked by hand: 1° of latitude = 111.195 km |
| 6 | Hosting the site on CloudFront, without checking that a new AWS account could use it | My first real deployment failed: AWS wants to verify the account first | A small Lambda serves the site from the same address as the API |
| 7 | Logging every request, including rate-limited ones | Working through the 100 rps abuse cost | Rejected requests are not logged one by one; gateway metrics still count them |

After the fixes, 60,000 random LINZ addresses, typed in full, gave 59,998 confirmed correctly, 2
ambiguous (listed twice by LINZ) and none wrong. Claude wrote and ran that check. It uses LINZ's own
spelling, so it does not measure how well typos are handled.

Too costly or over-engineered options that were considered and rejected: Amazon Location (about
$54/month), AWS WAF (about $6/month) and a DynamoDB-backed rate limiter. See DESIGN.md.

## 4. What I deliberately did not delegate, and why

- **AWS account creation, card details and sign-in.** These are my identity and my liability. I
  signed in through the browser and never gave Claude a password or access key. It did use the
  resulting temporary session for read-only checks of the account.
- **The spending limit and the decision to deploy.** I would be the one answering for any cost.
- **Trying the app myself before deployment.** I did not want to rely only on the AI's own checks.

## 5. What I reviewed, and what I have not

**Business rules.** The brief sets most of the rules. It leaves some choices open, and Claude proposed
those: the equal-priority tie-break, keeping the first duplicate repairer, correcting coordinates only
when they land in the repairer's own zone, and the confidence thresholds. I reviewed the rules against
the brief, using Claude to check that each one was implemented, and kept them all unchanged. My
priorities in that review were that no private data is exposed and that gaps in the supplied data are
never silently accepted.

**Design.** I worked on it together with Claude. I chose Java and React because they are the platforms
I know best, set the cost limit, and accepted the LINZ licence terms and downloaded the data. Claude
proposed the architecture and wrote the first draft of DESIGN.md.

**Code.** I have read some of the backend code and understand its overall flow: confirm the address,
match the zone, then rank the repairers. I have not read all of it thoroughly yet, and I have not
changed any code by hand. My next step, before the interview, is to finish the backend and then read
the front end (`App.tsx`, `ResultView.tsx`, `api.ts`) and the deployment code
(`claim-locator-stack.ts`, `LambdaHandler.java`, `Makefile`). Until then, my confidence rests on the
automated tests, the checks described above and my own use of the running app.
