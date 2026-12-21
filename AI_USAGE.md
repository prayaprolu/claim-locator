# AI usage

> **Sai: edit this file in your own words before submitting, then delete this note.** It records
> what actually happened while building. Fill in the two `TODO` items, and add any prompts you use
> while reviewing and changing the code yourself.

## 1. Tools and models

| Tool | Used for |
|---|---|
| Claude Code (Claude Opus 5.5) in the Claude desktop app | Reading the brief and data pack, design options, most of the code (Java core, API, CDK, React), tests, documentation drafts, running builds/tests/curl/browser checks |
| AWS Price List API (no AI) | Every unit price in the cost model, pulled directly for ap-southeast-2 |
| Me | Decisions in §4, reviewing every file, verifying behaviour, deploying, AWS account and budget setup |

## 2. Prompts that mattered

1. The kick-off (excerpt): *"this is a take-home test… do the needful… use the AI at the level what
   it can be used as per the document… AWS I need you to understand and use only the free plans…
   Ask me if any follow up's"*. Asking it to raise questions first made it surface the geocoding
   cost problem before writing any code.
2. My answer to its geocoding question: *"if there is no limitation in the document about the geo
   location of what to use and how to set up, feel free to use the recommended but if they said
   something only specific use that."* It checked the brief (Appendix B allows "any provider, for
   example LINZ") before committing to LINZ.
3. `TODO(Sai)`: add one or two prompts from your own review or live-change practice, e.g. asking it
   to explain `ZoneMatcher` line by line, or to add a feature, and what you corrected.

## 3. Where the AI output was wrong, too costly or over-engineered

1. **Wrong test expectation.** The first Haversine test asserted a "known" Auckland to Wellington
   distance of 493.6 km. The test failed (492.6 km), and the expected value, not the code, was
   wrong. I replaced it with a value derived from first principles (1° of latitude =
   2πR/360 = 111.195 km), which anyone can check by hand.
2. **A silent mis-routing bug in address scoring.** For `1 Queen Street, Auckland`, the word
   "Auckland" half-matched the *suburb* "Auckland Central", so the matcher confidently
   **confirmed** the CBD over Northcote. The brief forbids treating an ambiguous match as confirmed.
   A test written for exactly this case caught it. Fix: only suburb words that differ from the town
   name count (`AddressMatcher.score`).
3. **Too costly: the default geocoder.** The natural first choice, Amazon Location, costs about
   $54/month at 1× load (prices confirmed from the AWS Price List: $0.50 per 1,000 Geocode Core), its
   free tier lasts only 3 months, and Core results can't be stored for caching. Rejected for LINZ
   data (DESIGN.md D1).
4. **Hidden abuse cost.** The first version logged every request, including the ones rejected by
   the rate limiter. Under the 100 rps abuse profile, CloudWatch Logs ingestion ($0.67/GB in Sydney)
   becomes the main cost an attacker controls. Rejected requests are now not logged one by one;
   gateway metrics still count them.
5. **Over-engineering rejected:** AWS WAF (about $6+/month alone, breaks the ceiling), a DynamoDB-backed
   distributed rate limiter (a write per request, i.e. cost per abusive request), and CloudFront
   flat-rate plans (AWS docs suggest Free Tier accounts can't use them, and they sit outside
   the CDK stack). Each is noted
   as a production option instead.

## 4. What I deliberately did not delegate

- **Business-rule decisions:** the equal-priority tie-break (`NEAREST_REPAIRER`), first-row-wins
  for duplicate repairers, correcting coordinates only when the fix lands in the repairer's own
  zone, and the confidence threshold. AI listed options; I chose and own the trade-offs.
- **Verification:** running the tests and reading the failures, curl checks of every response
  state, keyboard-only use of the UI, and comparing every price against the official price list.
- **Anything touching my AWS account:** creating the account, credentials, deploying, the Budget
  and confirming it works. No credentials were ever given to the AI.
- `TODO(Sai)`: anything else you reviewed or changed by hand.
