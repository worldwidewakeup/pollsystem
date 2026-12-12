# E2E Traceability Matrix

Maps every use case in [`UML/USE-CASES.plantuml`](UML/USE-CASES.plantuml) to its
current test coverage, and ranks the end-to-end (Playwright) gaps by risk.

**Why coverage ≠ risk here.** The backend has strong Testcontainers integration
coverage (all three poll types' service/responses/results, all three Stripe
webhooks, the creator/admin request + approval chains, super endpoints, purview
scoping). So an "e2e GAP" usually means *the browser + full-stack wiring is
unverified*, not *the logic is untested*. E2E priority therefore tracks
**untested browser/full-stack wiring on critical paths**, not raw coverage.

Legend: ✅ covered · ➖ partial / indirect · ❌ none · **P1** build first →
**P3** low marginal value.

## Matrix

_Refreshed 2026-10-07 against `frontend/e2e/` (13 journey specs) and the backend
suite. Spec names follow `{actor}-{process}`; see `docs/TESTING-E2E.md`._

| Use case | Actor | Backend test | E2E | Prio | Notes |
|---|---|---|---|---|---|
| Sign In via Magic Link | Viewer | ✅ `AuthControllerTest` | ✅ `register-users` + every spec's sign-in | — | Magic link read from Mailpit |
| Send Magic Link | (system) | ✅ `AuthControllerTest` | ✅ via registration / sign-in | — | |
| Complete Poll via Link | Viewer | — **not built** | — | — | Needs the unbuilt respondent link (below); completion today is authenticated |
| View Poll Results | Viewer | ✅ `*ResultsTest` | ✅ `viewer-searches-views-results` | — | Asserts the k-anonymity *withheld* state (≤ 6 seeded responses) |
| Search Polls | Registered | ✅ `PollSearchControllerTest`, `AreaAwareBlocksTest` | ✅ `viewer-searches-views-results`, `user-registers-submits-poll`, `creator-creates-questionnaire` | — | Guest + member search by title |
| Complete Poll | Registered | ✅ `*ResponsesTest` | ✅ `user-registers-submits-poll`, `user-answers-election-and-measure` | — | All three poll types answered via the UI; votes confirmed in results |
| Create Creator Request | Registered | ✅ `CreatorRequestServiceTest` | ✅ `user-submits-creator-request` | — | Whole-state scope |
| Submit Creator Request | Registered | ✅ `CreatorRequestServiceTest` | ✅ `user-submits-creator-request` | — | |
| Stripe Checkout | Viewer/Reg | ➖ session-create | ✅ `stripe/user-pays-with-stripe-test-mode` (opt-in) | — | Real Stripe test mode on the host (`scripts/test-stripe.bash`): pay, decline, portal + cancellation lapse. CI uses the **MockPaymentProvider** (`register-users`, `user-registers-submits-poll`) |
| Webhook: checkout.completed | Stripe | ✅ `StripeWebhookControllerTest` | ➖ | P2 | Mock provider provisions directly; real event needs Stripe CLI |
| Provision Paid User | (system) | ✅ `StripeWebhookControllerTest` | ➖ | P2 | Via the mock provider |
| Create Poll | Creator | ✅ `*ServiceTest`, `CreatorGrantGuardTest` | ✅ `creator-creates-questionnaire`, `creator-creates-election`, `creator-creates-ballot-measure` | — | All three poll types via the wizard |
| Select Poll Type and Domain | Creator | ✅ `PollDraftValidationTest` | ✅ `creator-creates-questionnaire`, `creator-creates-election` | — | Type picker + whole-state purview |
| Questionnaire | Creator | ✅ `Questionnaire*Test` | ✅ create: `creator-creates-questionnaire`; respond: `user-registers-submits-poll` | — | |
| Election | Creator | ✅ `Election*Test` | ✅ create: `creator-creates-election`; respond: `user-answers-election-and-measure` | — | selectOneRadio widget (the local Election template) |
| Ballot Measure | Creator | ✅ `BallotMeasure*Test` | ✅ create: `creator-creates-ballot-measure`; respond: `user-answers-election-and-measure`; results: `viewer-searches-views-results` | — | |
| Referendum | Creator | ✅ `ReferendumTest` | ✅ `creator-creates-referendum` (build, publish, copy onto an election, resident votes, outsider refused) | — | Type 4: own area, residents only |
| Results by place (map) | Viewer | ✅ `RespondentMapTest`, `RespondentMapFoldTest` | ✅ `viewer-reads-results-map` | — | Votes by party per state/county; Number / Percent / Locations; replaced the results Finder |
| Bot check (Turnstile) on sign-in + register | Viewer | ✅ `TurnstileVerifierTest` (stubbed Cloudflare) | ➖ off in e2e (no keys); checked once by hand with Cloudflare's test keys | P3 | Unit: `TurnstileWidget.spec`, `LoginView.spec` |
| Possible bots (billing state ≠ registration state) | Super | ✅ `PossibleBotCheckTest` (incl. the Stripe checkout webhook) | ❌ needs a real Stripe billing zip; the mock provider has none | P3 | Report: `PossibleBotsView.spec` |
| Generate Respondent Link | Creator | — **not built** | — | — | UML-only; see "Unbuilt use case" below |
| Submit Admin Request | Creator | ✅ `AdminRequestServiceTest` | ❌ | P3 | |
| Approve Creator | Admin | ✅ `AdminCreatorRequestsTest` | ✅ `admin-approves-creator` | — | Request → routed admin approves → creator email → wizard opens |
| Manage Creators | Admin | ✅ `AdminCreatorsControllerTest` | ✅ `admin-manages-creators` | — | Stored disable: area-scoped (poll ∩ creator ∩ admin), enforced on creation, survives single-poll re-enables |
| Manage Polls | Admin | ✅ `AdminPollsControllerTest`, `AreaAwareBlocksTest` | ✅ `admin-manages-polls` | — | Zip-only disable via the dialog; row stays put; area-aware search; re-enable |
| Disable All Poll Submissions (kill switch) | Super | ✅ `PollsKillSwitchTest` | ✅ `super-disables-submissions` | — | Not in the UML yet |
| Manage IP allow/deny lists | Super | ✅ `SuperIpRuleControllerTest` | ❌ | P3 | |
| Create/Edit Poll Types (+JSON) | Super | ✅ `SuperPollTypeControllerTest` | ✅ `super-edits-poll-type-template` | — | Edits the Election template (invalid JSON rejected; widget change reaches the voting form); restores it |
| Approve Admin Request | Super | ✅ `AdminRequestServiceTest` | ❌ | P3 | |
| Manage Admins | Super | ✅ `SuperUsersControllerTest` | ❌ | P3 | |
| Webhook: subscription.updated | Stripe | ✅ `StripeWebhookControllerTest` | ➖ | P3 | `paid_until` refresh |
| Webhook: subscription.deleted | Stripe | ✅ `StripeWebhookControllerTest` | ➖ | P3 | Revoke paid access |

`seed-users-debug` is an interactive dev tool (bulk seeding with a Close modal),
not a journey spec.

## Recommended e2e build order (risk-ranked)

**Done since the first version of this doc:** search → complete (questionnaire),
view results with k-anonymity, creator request, the super kill switch, creator
creates and answers each poll type (questionnaire, election, ballot measure),
admin approves a creator, admin manages creators, admin manages polls, and
super edits a poll-type template.

**P1:**

1. ✅ **Real Stripe Checkout → webhook → magic-link login** in Stripe test mode.
   Done 2026-10-14: an opt-in spec (`e2e/stripe/`, `STRIPE_E2E=1`), run on the
   host with `./scripts/test-stripe.bash`.
   - Paying and the declined card passed against real test mode.
   - A third test (billing portal, then subscription ended, then membership
     lapses) passed too: 3 passed.

**P2:** none left.

**P3 — low marginal value** (strongly backend-covered): the remaining
request/approval and super-management flows, and the subscription webhooks.

## Unbuilt use case: Generate Respondent Link

`Generate Respondent Link` (the UML's opaque `/poll/<token>` URL that lets a
respondent submit **without authenticating**) **is not implemented.** There is
no generation endpoint, no `/poll/<token>` route, and no token-based submission
path — poll submission falls under `anyRequest().authenticated()`, so today a
respondent must be a logged-in user. The only token in the system is the
magic-link auth token.

So there is nothing to test yet. This is a **UML-vs-implementation discrepancy**
to resolve deliberately: either build the anonymous-token respondent flow, or
amend `USE-CASES.plantuml` to match how completion actually works (authenticated,
by poll id). Until then it carries no priority here.

_(Backend coverage note: `Search Polls` was the other "no test at any level" gap
and now has `PollSearchControllerTest`.)_

## Also recommended

- **CI runs every spec (fixed 2026-10-07).** The E2E (Playwright) job in
  `ci.yml` used to name `register-colorado-users.spec.ts` and
  `search-complete.spec.ts`, which had been renamed, so it ran nothing. It now
  runs the whole suite on one worker, skipping only the interactive
  `seed-users-debug`; see `docs/TESTING-E2E.md`.
- **Reuse exists.** New specs inherit the hard parts already solved: magic-link
  extraction via Mailpit (`e2e/mailpit.ts`), API seeding (`e2e/seed.ts`, backed by
  the local-only `/api/dev/*` endpoints), per-role isolated browser contexts, and
  `zzz`-prefixed teardown (`playwright/global-teardown.ts`).
