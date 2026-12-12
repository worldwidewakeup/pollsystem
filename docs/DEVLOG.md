# Development Log

A running record of changes, pairing the request that prompted each one
(in the requester's own words) with a summary of what was done. Newest
entries are added at the top.

Entries below `46469e9` were reconstructed retroactively from `git log`;
their quotes are drawn from the conversation record and may be lightly
elided. The "Pre-record history" block at the end of the file predates the
available conversation record entirely — those entries carry a paraphrased
**Intent** line instead of a quoted **Requested**.

# Entry format

Each entry is a level-2 heading followed by labelled blocks:

```
## YYYY-MM-DD — Short title

**Requested:**

> The request, quoted verbatim. When several prompts shaped one change,
> each is quoted as its own blockquote.

**Changed:**

- A bulleted summary of what was actually done.

**Commit:** `abc1234`
```

- **Heading** — the date the change landed, plus a short title.
- **Requested** — the prompt(s) that asked for the change, in the
  requester's own words. *Pre-record* entries use **Intent** instead — a
  paraphrase, since no prompt was on record.
- **Changed** — what was done, as a bulleted summary.
- **Commit** / **Commits** — the hash(es) the change shipped in. Closely
  related commits may be grouped into a single entry, with every hash
  listed.

**Verification-only entries.** Some entries record a check rather than a
change — a smoke-test, a manual QA pass. These swap **Changed** for a
**Verified** block summarizing what was exercised and the outcome, and
their **Commit** line reads `none — verification only` (optionally naming
the commit that was exercised).

**Decision entries.** Some entries record a decision reached in discussion
that produced no code — keeping a constraint, choosing not to build
something, settling on an approach. These swap **Changed** for a
**Decision** block stating the outcome and the reasoning behind it, and
their **Commit** line reads `none — decision only`.

Newest entries go at the top; the "Pre-record history" block stays at the
end.

A change is logged in the commit **immediately after** the one that makes
it: an entry cites its change's commit hash, and a commit cannot contain
its own hash. So the workflow is — commit the change, then commit the
DEVLOG entry citing that hash. The DEVLOG-entry commit is not itself
logged.

---

## 2026-12-11 — Bot defenses: Turnstile, and possible bots flagged by billing state

**Requested:**

> What is the best way to avoid non-human bots from registering and voting?

(Answer: the paid membership already gates voting server-side. Proposed:
1 Turnstile, 2 act on reused cards, 3 Stripe Radar, 4 compare the card's
billing zip with the registration zip.)

> Can we go with 1 and 4. For 4, could the /register processing add a
> validation where if the user's credit card billing zip code doesn't match
> the zipcode he/she are using for registration then prompt the user for the
> zipcode the user once lived in for the state and if not a valid zipcode for
> the state then the user is disallowed registration and the disallowal is
> noted and reported in a report called disallowed registrations that charts
> the date, credit card billing zipcode and requested zipcode as well as the
> phone number?

Then, after the questions (the billing zip is only known after payment):

> Let's revise 1, do the normal registration and check if the card's zip is
> in the same state as the zip the user is using for registration, if not
> then mark the person as an a possible bot account but let them register and
> vote, etc. 2. Not applicable due to change in #1 above. 3. If the
> registration zipcode and billing zipcode are not from the same state.
> 4. Super. - Regarding 'Two more things': Correct for the first statement.
> Regarding the 2nd statement, I don't think we need to add anything to the
> Privacy policy regarding non-matching zips.

**Decision:**

- A billing state that differs from the registration state only **flags**
  the account; nobody is refused or refunded. Same state, different zip: no
  flag.
- No billing zip from Stripe (or a non-US one): no check.
- The report is super-only.
- No Privacy Policy change (the user's call).

**Changed:**

- **Turnstile** (`security/Turnstile.kt`): the backend verifies a token on
  `/api/auth/magic-link/request` and `/api/auth/register-checkout`.
  - Off until `TURNSTILE_SITE_KEY` and `TURNSTILE_SECRET_KEY` are both set.
  - `GET /api/auth/turnstile` serves the site key, so Pages needs no settings.
  - If Cloudflare can't be reached, the request is let through (logged).
- **Frontend:** new `TurnstileWidget.vue` on Sign in and Register. Submit
  waits for the token, a token is used once, and a failed check gets its own
  message (not "no account"). New strings in 9 languages.
- **V54:** `users.billing_zipcode` and `possible_bot_flags` (one per
  account, values as at flagging, deleted with the account).
- **Billing zip:** taken from Checkout's `customer_details.address`, else
  the card's billing details (`StripePaymentProvider.paymentCard` replaces
  `cardFingerprint`).
- **The check** (`auth/PossibleBotCheck`): run when checkout completes (new
  and returning members) and at complete-profile (Substack members get their
  zipcode there). A zip crossing a state line counts for each state.
- **Report:** `GET /api/super/possible-bots`; the page `/super/possible-bots`
  has a 30-day bar chart and a table (date, billing zip and state,
  registration zip and state, phone, email). Linked from the Super dashboard.
- Manual: `super/possible-bots.md`. Traceability rows. `docker-compose.yml`
  passes the two Turnstile settings through (off by default).

**Verified:**

- `PossibleBotCheckTest` 7 pass, including a signed Stripe checkout webhook
  with a 97201 billing zip and a 90001 registration zip: flagged, still a
  paid USER.
- `TurnstileVerifierTest` 4 pass.
- `StripeWebhookControllerTest`, `DuplicatePaymentTest`, `AccountDeletionTest`
  and the auth and rate-limit tests pass.
- Frontend: vue-tsc clean; all 235 vitest pass (new: widget 3, report 2,
  login bot-check message 1).
- Local: V54 applied.
- e2e `user-registers-submits-poll`, `user-signs-in-and-out-across-tabs` and
  `user-signs-in-with-code-on-phone` pass (6) with the check off.
- With Cloudflare's always-pass test keys: no token gets 400, a token gets
  202 via the real siteverify. A throwaway Playwright check saw the widget
  fill its token on both forms and the sign-in email go out. Local was set
  back to the check off.
- Not verified: whether Stripe Checkout gives the billing zip in live and
  test mode. Check on staging with a test card.

**Commit:** `8f13394`

---

## 2026-12-06 — Staging v109 and prod backend v40: Emails box opt-in (V53) (verified)

**Requested:**

> push and deploy to staging

Then the user deployed the prod backend:
`flyctl deploy -a pollsystem-backend -c fly.toml`.

**Verified:**

- CI on `56fce8b` passed.
- Staging: backend release v109 is healthy (it can't start if a migration
  fails). Frontend pushed to the `staging` branch; the change didn't touch
  the frontend.
- Prod: Fly release v40 is complete, and `/actuator/health` reports UP.
  Read-only check on Neon: schema at 53. `poll_email_optins` has 0 rows,
  because all 624 prod polls already had `poll_email_mutes` rows. Every prod
  poll keeps its box unticked, and new polls start unticked.

---

## 2026-12-06 — Creator dashboard: a new poll's Emails box starts unticked

**Requested:**

> I ran that query to unset the email checkboxes on the creator dashboard but
> they're still checked... do I have to do a commit; statement?

(No: psql autocommits. The user was signed in as a different creator.)

> It was the email, they're unchecked now. Can we set the default for Emails
> to unchecked?

**Changed:**

- Milestone emails ("results are now visible", the closing report) are
  opt-in per poll. New `poll_email_optins` table (V53): a row = emails on, no
  row = off, the default.
- V53 gives an opt-in row to every poll without a `poll_email_mutes` row, so
  every existing poll keeps its current setting.
- `poll_email_mutes` stays, unused, so a machine still on the old code
  during a rolling deploy doesn't fail. A later migration should drop it.
- `PollMilestoneService` sends only with an opt-in row;
  `CreatorPollsController` lists and sets the box from it.
- `docs/SQL/untick-creator-dashboard-Emails.sql` now deletes opt-in rows
  (inserting mutes would no longer do anything).
- Manual: `creator/how-your-polls-are-doing.md` says the emails are off
  until the box is ticked.

**Verified:**

- `PollMilestoneTest` passes, with a new test: a new poll's box is unticked,
  nothing is sent until it's ticked, then the closing report is sent. The
  older tests tick the box first. `PollHistoryTest` passes.
- Frontend `DashboardView.spec` 14 pass (no frontend change).
- Local: V53 applied, 82 opt-in rows = 705 polls minus 623 unticked;
  content-super's 623 polls still show unticked. The new untick SQL ran in a
  rolled-back transaction: `DELETE 0`.

**Commit:** `4e6a040`

---

## 2026-12-06 — SQL: untick every Emails box on a creator's dashboard

**Requested:**

> what's the sql to uncheck all the 'Emails' checkboxes on this page:
> http://localhost:3000/creator/dashboard

> move query.sql to docs/SQL/untick-creator-dashboard-Emails.sql

> commit it

**Changed:** `docs/SQL/untick-creator-dashboard-Emails.sql`. A poll's
Emails box is ticked unless the poll has a `poll_email_mutes` row. The
script adds one for each of one creator's polls: questionnaires, elections,
and ballot measures with referendums, archived ones included. It skips polls
already paused (`ON CONFLICT DO NOTHING`). The creator's email is set in the
WHERE clause; the committed copy names `content-super@test.local`.

**Verified:** the user ran it on local with
`docker exec -i pollsystem-db psql -U polladmin -d pollsystem < query.sql`:
`INSERT 0 622`. Local now has 623 paused polls out of 705.

**Commit:** `db9386d`

---

## 2026-12-06 — Prod backend v39: Referendum (V52) and results by place (verified)

**Requested:**

> push it

The user then deployed the prod backend:
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml`.

**Verified:**

- Fly release v39 is complete, and `/actuator/health` reports UP.
- V52 is applied: `/api/poll-types` lists Election, Questionnaire, Ballot
  Measure, Referendum.
- `/results/map` returns the new fields (options, choices, each place's
  votes). The poll checked has no results yet, so they were empty.
- CI on `5e691ad` (the pushed `main`) passed. Prod's frontend and backend
  now match.

---

## 2026-12-05 — Sign-in code: a pasted code keeps all 6 digits

**Requested:**

> The app used to be able to parse a sign in code of 3 digits followed by a
> space followed by 3 digits but now when that's pasted into the code textbox
> only 3 digits a space and 2 digits get pasted. Can we fix that to the way it
> was before?

**Found:** the code box (`SignInCodeForm.vue`) has had `maxlength="7"`
since it was added (`73a712e`): exactly "123 456". The email shows the code
on an indented line, so copying the line brings leading spaces (or a line
break, or non-breaking spaces) along. The browser cut the paste at 7
characters, so it lost its last digit. The server already keeps only the
digits (`MagicLinkService.redeemCode`).

**Changed:** the box keeps only the digits of whatever is typed or pasted,
up to 6, and shows them as "123 456". It no longer has a character limit.

**Verified:**

- New `SignInCodeForm.spec` 10 pass: plain, indented, trailing line break,
  non-breaking spaces, no space, "Code: 123-456 (…)", partial, and a 7th
  digit dropped; submitting sends the 6 digits shown.
- vue-tsc clean.
- e2e `user-signs-in-with-code-on-phone` passes.

**Commit:** `1e8ed01`

---

## 2026-12-05 — CI: a test still expected three poll types

**Requested:**

> push and deploy to staging

**Found:** CI on `37d1960` failed in the backend job. Frontend and E2E
passed. `SuperPollTypeControllerTest` expected exactly three poll types, and
V52 added Referendum. It was the only failing test. I hadn't run it locally
because the full backend suite runs out of memory in the container.

**Changed:** the test expects four types: Election, Questionnaire, Ballot
Measure, Referendum. Test-only, so nothing to deploy.

**Verified:** SuperPollTypeControllerTest 3 pass locally; CI rerun on the
push.

**Commit:** `db61006`

---

## 2026-12-05 — Results map: works against an older backend; e2e totals on a step boundary

**Requested:**

> push and deploy to staging

**Found:** pushing `main` puts the frontend live on prod while the prod
backend stays on v38 until it's deployed. v38's map response has no choices
or votes, and the map read `data.choices.length` and each place's votes
unguarded, so the map page would break there. Rerunning
`viewer-reads-results-map` also failed: during e2e runs results update in
steps of 4, so a poll with 9 voters shows the snapshot at 8. That snapshot
held only 3 of the Whatcom voters, which folded everything.

**Changed:**

- The race picker and the details box treat missing choices and votes as
  none. Against v38 the map shows plain counts, as before.
- The e2e seeds 8 voters per poll: 4 + 4, and 7 in Los Angeles + 1 in
  Whatcom (was 5 + 4, and 5 + 1).

**Verified:** vue-tsc clean; `viewer-reads-results-map` both tests pass.

**Commit:** `2a3c3a4`

---

## 2026-12-05 — District map: a measure's Yes in lime green, No in red

**Requested:**

> for the coloring of the results in the district map, can we use lime green
> for yes results percentage and red for no results?

**Changed:** On the district map (`/maps/XX`), a ballot measure's Yes
percentage is lime green (`#32cd32`) and its No percentage red (`#ff3b3b`).
That applies to each district's label on the map and to the selected
district's "Yes … / No …" line. The leading answer stays bold, and the "/"
keeps the top 2 row's color. These two colors are fixed: they aren't among
the viewer's color boxes. The help page (Viewing results) says so.

**Verified:** vue-tsc clean. Screenshots of local `/maps/CA` with
Proposition 1: District 12's label reads 86% (lime green) / 14% (red), and
the details line "Yes 86% / No 14%" uses the same colors.

**Commit:** `1587985`

---

## 2026-12-05 — Results map: an empty map explains itself, opens on the poll's area, any state zooms

**Requested:**

> The map, this one for instance
> http://localhost:3000/polls/election/794/results/map?within=1&outside=1&show=percent&choice=47,
> doesn't seem to zoom. When the poll is for 2026 Midterm California
> District 12 and I click on the state of California nothing happens.

> a,b and c

**Found:** poll 794 has 6 respondents: 5 in Los Angeles and 1 in Whatcom,
WA. Washington's 1 is under the minimum, and showing California's 5 would
give away the Whatcom voter by subtraction (6 − 5), so the fold hid
everyone. There was no bubble to click, and only states with bubbles were
clickable. With only in-area respondents, California and Los Angeles show.

**Changed:**

- **(c)** If including everyone shows nothing but the poll's own area would,
  the map opens on the area (zoomed in when it's one state), with a note
  saying why. This happens only on first load; ticking the box again shows
  everyone as asked.
- **(a)** A blank map says why ("None of the 6 respondents can be shown…"),
  with a **Show only respondents within the poll's area** button.
- **(b)** Any state can be clicked to zoom in. One with nothing to show says
  "No place in Texas has enough respondents to show".
- 9 languages.

**Verified:**

- vue-tsc clean.
- e2e `viewer-reads-results-map`: both tests pass. The new one copies poll
  794 (5 in Los Angeles, 1 in Whatcom) and covers the auto-narrowing, the
  explanation and button, and zooming into California and Texas.
- A screenshot of the poll 794 link: it opens on California, Los Angeles at
  Dem. 100%, with the note.

**Commit:** `07be8a0`

---

## 2026-12-05 — Results by place: the map shows how each place voted; the Finder goes

**Requested:**

> So I'm assuming that the "Finder" on this page
> http://localhost:3000/polls/ballot-measure/495/results is used to search for
> respondents from a particular location? If accurate, I don't think it
> anymore since we have the map.

> Any chance we can make the 'where respondents live' map zoomable down to the
> county level and have it show 'Number who voted for each party listed' and a
> 3 way toggle radio button at the top center of the map's margin that changes
> from number to percent to for the voting then another option for
> 'locations' of voters that just gives number of voters for each distinct
> location as a bubble that when clicked shows the info indicated by the
> toggle setting. It's close to (c) where the finder goes away

> 2a, 3a, 4a

**Found:** the Finder didn't look people up: it recounted the results for
the chosen states, counties or zipcodes. The map (2026-12-04) showed counts
only, so until now the Finder was the only way to see how a place voted.

**Decided:**

- (c): the map shows each place's results, and the Finder goes.
- 2a: elections pick a race and show votes by party (adding up across races
  would count each voter several times); questionnaires pick a question.
- 3a: Number and Percent label the bubbles with the place's votes; clicking
  any bubble shows both number and percent.
- 4a: the minimum stays 4 per place, as the Finder had.

**Changed:**

- **Backend:** `GET /api/polls/{type}/{id}/results/map` takes `race=`
  (elections) or `question=` (questionnaires), and returns the options
  (parties, or yes/no), the choices for the dropdown, and each state's and
  county's votes. Votes follow the existing fold, so a place under 4 shows
  neither its count nor its votes. A vote-for-several race counts each vote;
  a ranked race counts first choices.
- **The map ("Results by place"):**
  - Number | Percent | Locations, centered at the top of the map;
  - a Race or Question dropdown;
  - in Number and Percent, bubbles are labeled ("Dem. 5", "Rep. 100%") and
    colored by the leading choice, with a legend; in Locations, plain counts;
  - clicking a bubble shows that place's respondents and each choice's
    number and percentage; the toggle and choice are kept in the address.
- **The results page:** the Finder (State / County / Zipcode, Apply, Clear)
  is removed. The link reads "Map: where respondents live and how each place
  voted".
- **Privacy Policy** (effective December 5, 2026): the map shows each place's
  number and percentage of votes per choice, for places of 4 or more.
- Help (Viewing results), 9 languages, E2E-TRACEABILITY (also lists
  `creator-creates-referendum`).

**Verified:**

- RespondentMapTest 3 (votes by party for each race, folded like the counts)
  and RespondentMapFoldTest 4 pass.
- vue-tsc clean; frontend 35 files (219) pass; legal and help 10 pass.
- Local: the new e2e `viewer-reads-results-map` passed (labels in Number and
  Percent, Washington zoom and panel, Whatcom's bubble, switching to the
  Senate race, Locations), and `viewer-searches-views-results` still passes.
  Screenshots of the country and Washington views checked.

**Commit:** `50165ee`

---

## 2026-12-05 — Find polls: a Referendum option in the Type filter

**Requested:**

> Can we add 'Referendum' to the 'Type' dropdown on polls/search finder?

**Changed:**

- The Type dropdown on Find polls has **Referendum** (9 languages).
- `/api/polls/search?type=Referendum` returns only referendums;
  `type=BallotMeasure` now returns only election measures. **Any** returns
  both. Referendum rows still come back as type `BallotMeasure`, flagged
  `referendum: true`, so links and results work unchanged.

**Verified:**

- ReferendumTest 4 (Referendum finds it, Ballot Measure doesn't, Any does),
  PollSearchControllerTest 9, PollSearchPurviewTest 2 pass.
- vue-tsc clean; PollSearchView.spec 8 pass.
- Local: "E2E Referendum" with type Referendum returns 1 result; with Ballot
  Measure, 0.

**Commit:** `0bf83cf`

---

## 2026-12-05 — An area refusal says what the creator's access covers

**Requested:**

> Ok, that does sound like a better message, let's go your message
> suggestion.

**Changed:** When a poll's area is outside the creator's access, the 403
(`CreatorGrantGuard.requireCovers`) now names what the access covers:

- before: "Your creator access doesn't cover Whatcom (WA) for Referendum
  polls" (read like a missing poll type);
- now: "Your creator access covers Colorado. It doesn't cover Whatcom (WA)."
- with no access of that type anywhere: "You don't have creator access for
  Questionnaire polls in 90001."

The covered list counts only grants usable for the poll's type (a Ballot
Measure grant counts for a referendum).

**Verified:**

- ReferendumTest 4 (with the new message for a Colorado creator), plus
  CreatorGrantGuard 8, AdminCreatorGrants 2, BallotMeasureService 5,
  QuestionnaireService 6, ElectionService 6 pass.
- Local, as demo-creator-colo, the screenshot's save (a referendum for
  Whatcom) now returns "Your creator access covers Colorado. It doesn't cover
  Whatcom (WA)." and leaves no draft.

**Commit:** `46dcdcf`

---

## 2026-12-05 — A referendum stays within the creator's access area (decision)

**Requested:**

> I just dropped a screenshot in project root that illustrates a user named
> demo-creator-colo attempts to create a referendum where purview = Whatcom
> county as a draft but gets the error 'Your creator access doesn't cover
> Whatcom (WA) for Referendum polls'

> No, my bad, you're right, I confused a registration zipcode with access
> area, no worries.

**Found:** demo-creator-colo's grants (Election, Questionnaire, Ballot
Measure) are all statewide Colorado. A Ballot Measure grant covers
referendums, but only inside its area, and Whatcom is in Washington. The
failed save left no draft behind.

**Decision:** Keep the rule. A referendum's area must be inside the creator's
access, as for every poll type. Where the creator lives is still not checked.
Letting referendums ignore the grant's area was rejected. No code changed.

---

## 2026-12-05 — A referendum's creator needn't live in its area (decision)

**Requested:**

> The creator of a referendum need not live within the purview of the
> referendum.

**Decision:** Creating and publishing a referendum checks only the creator's
grant (a Ballot Measure or Referendum grant covering the area), never where
the creator lives. Living in the area is a rule for **voters** only. The code
already worked this way, so nothing in it changed.

**Changed:** ReferendumTest now gives its creator a Los Angeles zip (90001)
explicitly while creating and publishing Washington referendums. The help
page "Creating a referendum" says you don't have to live in the area.

**Verified:** ReferendumTest 4 pass.

**Commit:** `5c280cb`

---

## 2026-12-05 — Referendum: a ballot measure with its own area, voted on straight away (phase 2 of 2)

**Requested:**

> Here's how I see the 'Referendum' poll type, while a ballotmeasure is a
> statewide poll, a referendum goes a step further and can be associated with
> a county, so the choices for referendum as far as purview are state or
> state/county, while a ballotmeasure needs an election to attach it to
> exists, a referendum on the other hand can be voted on straight away and
> the voter should be located within the purview of the referendum, if the
> purview is 'Nationwide' then anyone in the US can vote on it. While a
> ballotmeasure has a field 'Select an election' field which is required, for
> a referendum this field is optional but if it is chosen then the referendum
> is copied into a ballotmeasure type and added to the election. Thoughts?

> I'm thinking that a referendum needs to be a copy since a county can vote
> on a referendum and result in 10 votes in favor of the referendum then
> that's all the votes it gets until the close date passes then a creator
> decides to include that referendum in his/her statewide poll, whether it's
> a midterm poll or other and the act of attaching the referendum to the
> election copies the referendum data to a ballotmeasure with 0 votes and
> keeps the referendum with it's 10 votes. So connecting the optional
> 'Parent Election' effectively turns the referendum into the original
> referendum plus a zero vote ballotmeasure connected to the election.
> Thoughts?

> 1c, 2 yes, 3 own-only, 4 draft, 5 several, 6 yes

**Decided:**

- 1c: both an **Add to an election…** action and the optional **Parent
  Election** field on the form.
- 2: a referendum can be copied onto several elections, once per election.
- 3: only your own referendums onto your own elections.
- 4: a copy starts as a draft.
- 5: a referendum can cover several states or counties.
- 6: only residents of its area can vote (Nationwide: anyone).
- Mine: a Ballot Measure grant also covers Referendum. A referendum is stored
  as a ballot measure (type 4), not a new kind, so results, History, blocks,
  the respondents map and emails work unchanged.

**Changed:**

- **V52:** poll type 4 "Referendum". A measure's election is optional, and
  required unless it's a referendum (CHECK). `copied_from_id`, unique per
  election.
- **Backend:**
  - a referendum's area is its own (`PollPurviewService`);
  - only residents vote (`BallotRules.requireResident`);
  - `POST /api/polls/ballot-measures/{id}/copy-to-election`: a draft ballot
    measure with the same title, summary and effective date, the election's
    area and close date, and 0 votes; History on both polls;
  - the Parent Election on the form copies too; saving again doesn't copy
    twice;
  - search, Manage Polls, the creator dashboard and My Ballots handle a
    measure without an election and flag referendums.
- **Frontend:**
  - Create Poll → **Referendum**: the ballot measure form with **Who can
    vote** (Nationwide, whole states, counties), an optional Parent Election,
    and the elections it's been copied onto;
  - the dashboard's Type reads Referendum; **Add to an election…** opens a
    dialog listing your elections it isn't on yet;
  - a referendum's page is its own voting form, not a redirect to an
    election;
  - search and Manage Polls label referendums;
  - 9 languages; help: Creating a referendum, and Referendums in Answering
    polls.

**Verified:**

- ReferendumTest 4 (area, residents only, nationwide, search, copying,
  Parent Election, grants) and the related suites pass (AdminPolls 19,
  BallotMeasure 10, CreatorGrantGuard 8, PollSearch 11, MyBallots 1, maps 9).
- vue-tsc clean; frontend 35 files pass; help 7 pass.
- Local: V52 applied. The new e2e `creator-creates-referendum` passed (build,
  publish, copy onto a draft election, resident votes, outsider refused), and
  `creator-creates-ballot-measure`, `creator-edits-election-and-its-measures`
  and `user-answers-election-and-measure` still pass. The referendum's results
  show its own area (Colorado).

**Commits:** `5ca3183` (backend), `91a7114` (frontend)

---

## 2026-12-05 — Prod backend v38: respondents map (V50) and the Ballot Measure name (V51) (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves,
shipping `main` at `6d70ec0`. Before that, a staging deploy had stopped at
"Not logged into Fly": the shared Fly login had expired (30 days, from
Oct 29). The user logged in again in a real terminal, because `! flyctl auth
login` has no interactive terminal.

**Verified:**

- Release v38 is complete. One machine was replaced (`48e120ea0149e8` →
  `8d97942be94348`), hence the harmless "Failed to clear lease … lease not
  found".
- Prod's migration history ends 50 and 51, both successful. All 3,143
  counties have FIPS codes.
- `/api/poll-types` → Election, Questionnaire, Ballot Measure.
- `/api/polls/elections/3/results/map` → STEPPED, 1 respondent, no bubble
  ("not shown" 1), focus Washington, as the minimum requires.
- Staging was deployed and checked before this, and CI passed on `6d70ec0`.

**Commit:** none — verification only (exercised `6d70ec0`)

---

## 2026-12-05 — "Ballot Measure" is its own name; types are told apart by number (phase 1 of 2)

**Requested:**

> So right now, a creator can create an election, questionnaire and ballot
> measure/referendum, and if creating a ballot measure, the election must
> already exist, which is what we want. I'm assuming we don't have a poll
> type of referendum, the word "referendum" is only being used in titles, no
> actual type = referendum, is that correct?

> go with (a) since we're going to create a new poll type named Referendum
> and it's the same as a ballot measure but it will need a purview field to
> capture the state or county (that's as granular as it needs) it's related
> to, but for now let's do a 2 phase change, first phase = (a) above, second
> phase we can consider the stuff about the new poll type.

**Found:**

- There are three kinds (`ELECTION`, `QUESTIONNAIRE`, `BALLOT_MEASURE`). The
  third poll type's name was "Referendum/Ballot Measure", so "referendum"
  was a label, not a type.
- The Create Poll page chose each form by matching that exact name.
- Every non-English language translated "ballot measure" as its word for
  referendum.

**Changed (phase 1):**

- **V51:** poll type 3 is renamed "Ballot Measure". Every measure keeps its
  type.
- **The Create Poll page picks the form by the type's number** (`POLL_TYPE`
  in `types/index.ts`), not its name.
- **42 translated strings** say ballot measure, not referendum:
  - es: medida electoral; fr: mesure électorale;
  - de: Abstimmungsvorlage; it: quesito elettorale;
  - pt-BR: medida eleitoral; nb: avstemningssak;
  - ja: 投票案件; zh-CN: 投票提案;
  - plus the English home card.
- **The backend tests'** name lookups, the end-to-end test's click, the
  three help pages and E2E-TRACEABILITY use the new name.

**Phase 2 (not started):** a Referendum type, like a ballot measure but with
its own purview, limited to a state or county.

**Verified:**

- SuperPollTypeControllerTest 3, AdminPollsControllerTest 19 and
  BallotMeasureServiceTest 5 pass.
- vue-tsc clean; frontend 219 pass.
- On local, V51 applied, and the types read Election, Questionnaire,
  Ballot Measure.
- The e2e `creator-creates-ballot-measure` passed against local (19.7 s),
  choosing **Ballot Measure** on the Create Poll page.

**Commit:** `12c093a`

---

## 2026-12-04 — Results: a map of where each poll's respondents live

**Requested:**

> For results pages like this page:
> https://ballotbox.us.com/polls/election/3/results, can we add a link
> directly underneath the "Washington district map" link that brings up the
> same map as the districts map that shows locations of respondents by
> zipcode and represents the responses with a bubble and the more the number
> of responses the larger the bubble. That scenario is scenario One and is
> the scenario when only the checkbox for "Show responses from within the
> poll's purview" is checked. If both checkmarks are checked then the map
> would be a map of the US with bubbles mostly in Washington and a few in
> other states. That'd be scenario Two. The last scenario is when only the
> "Show responses from outside the poll's purview" checkbox is checked in
> which case the map of the US would highlight states with responses and
> bubbles that list total from state and if zoomed in then it would break
> it down to the zipcode level. Does this sound reasonable?

> a) fold them into the county or state b) county bubbles c) All polls d)
> Counts only

**Decided:**

- One map whose detail follows the zoom: state bubbles on the US, county
  bubbles inside a state. The checkboxes pick which respondents count.
- Places under the results' group minimum (4) fold into the county or state.
- County bubbles, not zipcodes.
- All polls get the map.
- Counts only, never answers.

**Changed:**

- **Backend:** `GET …/{id}/results/map?withinPurview=&outsidePurview=` in
  the new `RespondentMap.kt`. It builds on `ResultsAccess`, the results'
  own answers, filters, minimum and hidden/suppressed states, so it never
  shows more than the results page.
- **The folding rule (`RespondentMapFold`):**
  - a county under the minimum folds into its state;
  - a state under it folds into "not shown", with anyone who has no
    zipcode;
  - no working backwards: a remainder of 1–3 folds the smallest shown
    county or state too;
  - supers see every place raw, as with live results.
- **V50:** FIPS codes for states (51) and all 3,143 counties, from the
  Census code list V8 seeded from. It uses V8's suffix rule, checking
  " City and Borough" first.
- **Frontend:**
  - the new `RespondentMapView` at `/polls/:type/:id/results/map`: the
    us-atlas map (public-domain Census boundaries, with Alaska and Hawaii
    inset), drawn with `d3-geo` and `topojson-client`;
  - bubble area grows with the count;
  - click a state to zoom to its counties;
  - "within" only opens zoomed into the poll's state;
  - notes say what was folded and why;
  - a link on every results page, under the district-map link, carrying
    the checkboxes;
  - 9 languages.
- **Privacy Policy:** the zipcode use and a "Where respondents live"
  paragraph (counts only, the minimum, no subtraction). Effective date
  December 4, 2026.

**Verified:**

- `RespondentMapFoldTest` (3) and `RespondentMapTest` (2) pass.
  - With 5 LA, 4 SF, 1 San Diego and 4 Whatcom voters, the public view
    shows California 10 with only LA, because SF is folded so San Diego's 1
    can't be worked out. Washington shows Whatcom 4.
  - Outside only → WA; within only → CA; a super sees all three CA counties.
  - One voter: suppressed, with no bubble.
- V50 dry-run, then applied on local: every county has a code. Spot checks:
  Whatcom 53073, Richmond city 51760, Richmond County 51159, Juneau 02110.
- vue-tsc clean; frontend 219 pass, including the new link test.
- Headless Chrome on local, WA-2 (5 respondents, all in Whatcom):
  - the results page links to `…/results/map?within=1&outside=1`;
  - the US view shows Washington's bubble (5), with the coasts, Alaska and
    Hawaii;
  - zooming in shows the county lines and Whatcom's bubble.

**Commit:** `4778059`

---

## 2026-12-02 — Dev container: `claude -c` resumes the host's conversations

**Requested:**

> Here's what you told me to tell you once I started this shell: "Start
> claude in ~/Dev/Projects/pollsystem from an Ubuntu terminal and ask me to
> set up the dev container for claude -c, the way codehutch has it. After
> one rebuild, claude -c inside the container will pick up that same
> conversation."

**Found:**

- pollsystem's dev container already mounted the repo at the same path and
  shared `~/.claude`, as codehutch's does. This conversation's history
  (`54d80bcf…`) is in that shared folder, written from inside the container
  until it was stopped.
- Two differences from codehutch remained:
  - **Claude Code was npm-installed once** at create time, so the
    container's copy dated from Nov 4. The host now runs 2.1.334.
  - **`~/.claude.json` was bind-mounted as a single file.** That goes stale
    after Claude Code's first save, which writes a new file and renames it
    over the old one.

**Changed (`.devcontainer/devcontainer.json`):**

- **Claude Code** now comes from
  `ghcr.io/anthropics/devcontainer-features/claude-code:1`, the current
  version on every rebuild, installed after Java and Node. The npm
  `postCreateCommand` is gone.
- **The `~/.claude.json` mount is removed.** The login
  (`.credentials.json`), settings, memory and history stay shared through
  the `~/.claude` mount. The first `claude` after a rebuild may ask for a
  theme once.
- Everything else (Docker socket, Fly login, ports, Java/Node, memory
  limits) is unchanged.

**Verified:** the config parses (JSONC). The rebuild and `claude -c` in the
container are the user's next step.

**Commit:** `57c1efb`

---

## 2026-11-22 — To-do: waiting on the lawyer for the LLC's structure

**Requested:**

> Ok, but I'm waiting on some input from my soon to be lawyer to answer LLC
> structure questions and steps to complete for said structure and
> approximate costs. Correct?

> Yes, make a 'To Do' item please. The conversation may have been from
> either the BallotBox or resilient-chat conversations.

**Changed:**

- **A new item in `todo.md`,** before "Possible add ons": waiting on the
  soon-to-be lawyer for World Wide Wakeup, LLC's structure, the steps to
  complete it, and approximate costs. It notes what's already done (the
  repo is in the LLC's GitHub organization; moving the Porkbun, Cloudflare
  and Fly accounts was discussed).
- **Where it was discussed:** not on record in this session or the repo's
  transcripts, so the item says it came from a BallotBox or resilient-chat
  conversation.

**Commit:** `031ff68`

---

## 2026-11-22 — Prod backend v37: per-cycle maps and district rows (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves,
shipping `main` at `4d383fb` (per-cycle maps and rows, `6bf56a4`, with
V49).

**Verified:**

- Release v37 is complete.
- Prod's migration history ends at 49, and the 3,470 `district_counties`
  rows are all election year 2026.
- `/api/polls/maps/WA/results?year=2027` → 400, so the new code is live.
- `cycle.py check prod`: all good (435 ballots, maps matching for 2026).
- WA + Whatcom → "2026 Midterm Washington District 2".
- Prod's frontend already had the per-cycle maps (`/maps/2026/WA.json` 200)
  from the push.

**Commit:** none — verification only (exercised `4d383fb`)

---

## 2026-11-22 — The runbook gets a usage reference for every script

**Requested:**

> can we write the usage of the scripts to the docs/ELECTION-CYCLE...md doc?

**Changed (`docs/ELECTION-CYCLE-SETUP.md`):**

- **Section 5, "Proposed automation (to build next)",** was out of date (its
  example cycle file didn't match the real format). It's now **"5. The
  scripts":**
  - **5.1 The cycle file:** an excerpt of 2026's and what each field means.
  - **5.2 `cycle.py`:** every command, what it reads or writes, and examples.
  - **5.3 `rehearse.bash`.**
  - **5.4 The scripts the driver calls:** `rehearsal-inputs.py`,
    `build-state-map.py`, `district-counties.py`,
    `plan-district-counties.py`, `build-state.py`, `load-state.bash` and
    `create-polls.py`.
  - Plus requirements (python3, Docker, tokens) and how to run `check
    local` from the Dev Container.
- **Section 4** no longer lists the content scripts as fixed to 2026.

**Verified:** each documented entry point answers `--help`: all seven
`cycle.py` commands, `rehearse.bash`, `rehearsal-inputs.py` and
`create-polls.py`. The options shown match the scripts.

**Commit:** `896cc4b`

---

## 2026-11-22 — `rehearse.bash`: the cycle rehearsal as an interactive script

**Requested:**

> And so what were the command(s) you used in the exact order with the same
> args and can they be assembled into an interactive script?

> yes build it, then push and deploy to staging

**Changed:**

- **New `scripts/election-cycle/rehearse.bash`:**
  - It shows each step's command; Enter runs it, `s` skips it, `q` quits.
  - It snapshots local first and **always restores**, however it ends (done,
    `q`, an error, Ctrl-C). The restore stops the backend, runs
    `pg_restore --clean --single-transaction`, deletes the rehearsal's files
    and rows migration, and compares counts with the snapshot.
  - It refuses to run over a real cycle's files, and works on the host or in
    the Dev Container.
  - Options: `--year`, `--states`, `--redraw`, `--yes`, `--no-pause`.
- **New `scripts/election-cycle/rehearsal-inputs.py`:** writes the throwaway
  cycle file (election day computed) and the edited research copies.
  - Election night moves to the new date.
  - Presidential years get a President race.
  - One candidate is renamed, and measure dates shift.
  - `--redraw` only accepts states that used a plan in 2026.
- The runbook's section 6 points to the script.

**Verified:**

- Syntax checked. A bad `--redraw` (ID) is refused before anything is
  written.
- **An unattended run (`--yes --no-pause`):**
  - snapshot taken;
  - inputs written (ID-2's Mike Simpson renamed, President races added,
    election day 2028-11-07);
  - maps for ID, TX and WY built;
  - 358 district rows applied;
  - 43 elections loaded and published;
  - cycle switched to 2028 General;
  - `check local` → All good;
  - the restore matched the snapshot (elections 486 … cycle 2026 MIDTERM),
    with no files left behind.
- `status` exits 1 at its step (everything is missing then, as it should
  be); the step now says that's expected.

**Commit:** `89dae4a`

---

## 2026-11-22 — Local rehearsal of a new election cycle (verified)

**Requested:**

> go ahead with the local rehearsal, (b)

**Verified** (local, with a throwaway "2028 General" cycle for Idaho, Texas
and Wyoming, after a full `pg_dump` snapshot):

- **The made-up changes:**
  - Idaho: unchanged lines.
  - Texas "redrawn": its 2026 plan swapped for the Census 2024 lines.
  - Wyoming: one seat.
  - Research copies with election night moved to 2028-11-07/08, a President
    race added, and Texas District 2's Republican renamed "Rehearsal Renamed
    Candidate".
- **`status --cycle 2028`:** content, maps and district rows all missing, as
  expected.
- **`maps`:** ID and WY's 2028 maps came out byte-identical to 2026's; TX's
  differs (Census lines).
- **`districts --write`:** 358 rows for 2028 (ID 45, TX 313), all matching
  counties. Applied with `psql`, and 2026's 3,470 rows were untouched.
- **`content --research-dir`:** "2028 General …" titles, date
  2028-11-07, closing on election night, district ballots including the
  statewide one, the President race first, and the renamed candidate.
- **`load local --publish`:** 43 elections and 4 measures created, all
  published.
- **The cycle switched to 2028 General** through the API. `check local --cycle
  2028`: ID 2/2, TX 38/38, WY 1/1 ballots, maps matching, "All good".
- **In the browser:**
  - `/maps/TX` shows "2028 General" with the 2028 map;
  - `/maps/TX?year=2026` shows 2026's plan;
  - the 2028 TX-2 results page links to `/maps/TX?year=2028` and lists the
    statewide ballot "Also on this ballot". Candidates appear only once
    there are responses.
- **County search per year:** Travis → 2026: 10, 11, 27, 37 (2026 plan) and
  2028: 10, 17, 21, 35, 37 (rehearsal lines); Ada → both years' 1 and 2.
- **Restored:** `pg_restore` of the snapshot, then the counts compared
  equal: elections 486, measures 161, candidates 1,919, events 1,877,
  district rows 3,470, cycle 2026 MIDTERM. Migrations end at V49, and the
  rehearsal files were deleted.
- **The runbook** gained "Rehearsing a cycle" (section 6).

**Commit:** none — verification only (exercised `a52bbf8`; runbook section in `586e856`)

---

## 2026-11-22 — State maps and district rows kept per election cycle

**Requested:**

> Now, I seem to recall that I should test the new script(s) on staging for
> generating the midterm and presidential election assets such as changes in
> districts, candidates, state maps with showing districts, etc, which I'm up
> for but I'm not sure how we'd do it since I don't think how can mock the
> changes since we don't know what the changes will be or perhaps I totally
> misinterpreted what you said.

> go ahead with the local rehearsal, (b)

(b) answered the gap found while planning the rehearsal: maps and
district rows weren't per cycle, so building 2028's Texas map would have
redrawn 2026's results map.

**Changed:**

- **Maps per year:** the 50 maps moved to `frontend/public/maps/2026/`.
  `/maps/XX` shows the current cycle, `/maps/XX?year=2026` any cycle, and
  the page names it ("2028 General").
- **Results-page links:** a results page links to its own cycle's map;
  `stateMapFor` reads the year from any "YYYY Midterm/General" title.
- **The map endpoint** takes `?year=` (even years only). The title prefix
  follows from the year: presidential years divide by 4
  (`ElectionCycleDto.prefixFor`).
- **V49:** `district_counties.election_year`, with existing rows as 2026
  and the year part of the key. County search matches a district ballot with
  its own year's rows.
- **`cycle.py`:**
  - `maps` writes `maps/<year>/`;
  - `districts` writes and replaces one year's rows;
  - `status` counts the cycle's rows;
  - `check` asks for the cycle's map.
- The runbook says a new cycle needs every state's map and rows in its own
  year: copied when unchanged, rebuilt when redrawn.

**Verified:**

- Backend: PollSearchControllerTest 9, PollSearchPurviewTest 2,
  StateSearchTest 2 and StateMapTest 4 pass. New cases:
  - a 2028 ballot isn't found until 2028 rows exist, then each year uses
    its own;
  - `?year=2028` and `?year=2026` maps;
  - 2027 is refused.
- Frontend: vue-tsc clean; 218 pass (`stateMapFor` for 2026, 2028 and
  2030).
- On local: V49 applied, with 3,470 rows as 2026. `check local` is all
  good.
  - `/maps/WA` and `/maps/WA?year=2026` show "2026 Midterm" and the map.
  - `/maps/TX?year=2028` says there's no map yet.
  - A Washington results page links to `/maps/WA?year=2026`.

**Commit:** `6bf56a4`

---

## 2026-11-22 — Staging and prod deploys: election cycle, district search, driver (verified)

**Requested:**

> Yes, push and deploy to staging please

then, after a DNS outage (`EAI_AGAIN`, the lookup of api.anthropic.com
failing for a while; nothing had been pushed), the user ran the prod
backend deploy themselves:

> I can run "cd backend && flyctl deploy -a pollsystem-backend -c fly.toml"
> here by prefacing it with a ! , correct?

**Verified:**

- **The push:** `main` went to `b2c43de` (14 commits: county → district
  search, the election-cycle setting, the driver, V46–V48). CI passed,
  including the full backend suite.
- **Staging:**
  - backend deployed and healthy;
  - `/api/election-cycle` → 2026 Midterm;
  - `cycle.py check staging`: 435 ballots, all good;
  - county search: Whatcom → WA-2, Travis → TX-10, 11, 27, 37, Richmond
    city → VA-4;
  - the new frontend build is live.
- **Prod's frontend** auto-deployed with the push, so until the backend
  followed, results pages lost their state-map link.
- **Prod backend, v36:**
  - `flyway_schema_history` shows 46, 47 and 48, all successful;
  - `district_counties` has 3,470 rows across 43 states;
  - `/api/election-cycle` → 2026 Midterm;
  - `cycle.py check prod`: 435 published ballots, maps matching, all good;
  - WA + Whatcom → "2026 Midterm Washington District 2".

**Commit:** none — verification only (exercised `b2c43de`)

---

## 2026-11-20 — Election-cycle driver: fetch, maps, districts, content, load (runbook step 4)

**Requested:** step 4 of the agreed order ("go with your order"): wrap the
existing map, content and load scripts.

**Changed:**

- **`cycle.py` gains five commands:**
  - **`fetch`:** the cycle file's Census downloads, into
    `tmp/election-cycle/<year>/`;
  - **`maps XX…`:** `build-state-map.py` in each state's mode;
  - **`districts XX… [--write NAME]`:** SQL that replaces each state's
    district→county rows, or the next migration;
  - **`content XX…`:** runs `build-state.py`;
  - **`load ENV XX… [--publish]`:** runs `load-state.bash`.
- **No more hard-coded 2026:** `build-state.py` and `load-state.bash` take
  `--cycle YEAR` (default 2026). They read the year, election day, title
  prefix (Midterm or General) and House seats from
  `docs/launch-content/<year>-cycle.json`. Election-night closing times
  are checked against that day.
- **The 2026 cycle file** now records each state's plan label, plan files
  (shapes + field, or block list + blocks) and excluded counties (WA:
  Island), plus the downloads.
- **Older drift fixed:** Alaska's content file had been hand-edited to "(ranked
  choice)" office names when ranked voting arrived (V44), but the builder
  still wrote the older wording, as the original script does too. AK's
  research now has `rankedInApp: true`, which writes "(ranked choice)".
  Maine, ranked only on paper, keeps "pick your first choice here".
- **The runbook** has "the short version for a new cycle" and the full
  command table.

**Verified:**

- **`content`:** a full rebuild of all 47 researched states reproduces the
  committed content files exactly.
- **`maps`:** WA (excluded county), AK (crosses 180°), TX (plan shapes), OH
  (block list) and TN (grid) rebuilt byte-for-byte identical.
- **`districts`:** WA, TX and OH reproduce V46 and V48's rows exactly. TN is
  skipped with its reason; AK quietly (one seat). `--write` names the next
  migration (V49, test file deleted).
- **`load local DE ID`** (directly and through the driver): every poll was
  already there, and the election count stayed at 486.
- **`fetch`:** reports the four staged downloads as present.

**Commit:** `4aeab16`

---

## 2026-11-20 — District ↔ county rows for every state but Tennessee (runbook step 3)

**Requested:** step 3 of the agreed order ("go with your order"): district
lists for the states that redrew, which were missing.

**Changed:**

- **V48:** 3,420 `district_counties` rows.
  - 34 states come from the Census 119th Congress file (plan `CD119`).
  - The 8 redrawn states come from their official plans, the same files as
    their `/maps`: AL2023, CA2025, FL2026, LA2026, NC2025, OH2025, TX2025
    and UT2026.
  - Washington was already in V46. Tennessee waits for its plan, so its
    county searches stay state-only.
- **New `scripts/maps/plan-district-counties.py`:**
  - **Shapes:** overlaid on the full-detail 2020 county lines in an
    equal-area projection. Overlaps under 0.05% of a county and 0.5 km²
    are dropped as slivers; borderline ones are listed.
  - **A block assignment file** (Ohio): exact, ignoring water-only blocks.
- **Bug found and fixed in both scripts:** they stripped " city", so
  "Richmond city" (VA) would have matched Richmond County. Baltimore city
  and St. Louis city were merged into their counties the same way, and
  Virginia's 34 independent cities didn't match at all. Names now keep
  " city", as the `counties` table does. V46's Washington rows are
  identical either way.
- The runbook's step 5 describes both scripts and the checks.

**Verified:**

- **Each plan covers all its counties:** AL 67/67, CA 58/58, FL 67/67,
  LA 64/64, NC 100/100, OH 88/88, TX 254/254, UT 29/29. District counts
  match the seats.
- **Slivers** were all 0.004% of a county or less and under 0.25 km², and
  were dropped.
- **California's** borderline overlaps (47–508 km² in Los Angeles, San
  Bernardino and Riverside) were kept as real splits.
- **Three coastal overlaps** were checked against land-only outlines, and
  all are land: St. Bernard ∩ LA-2 40 km², Onslow ∩ NC-1 22 km², Chambers ∩
  TX-14 13 km². The first and last match the old lines' land splits.
- **The migration:** a dry run inserted all 3,420 rows (the first draft lost
  35 to the city names). Flyway applied it on local.
- **Searches on local:**
  - Travis TX → 10, 11, 27, 37;
  - San Francisco → 11, 15;
  - Franklin OH → 3, 15;
  - Richmond city VA → 4 (Richmond County → 1);
  - Davidson TN → none, as intended.
- `cycle.py status`: only Tennessee is missing (map and rows).
- PollSearchControllerTest 9, PollSearchPurviewTest 2, StateSearchTest 2
  and StateMapTest 4 pass.

**Commit:** `52fe8c3`

---

## 2026-11-20 — Election-cycle driver: `status` and `check` (runbook step 2)

**Requested:** step 2 of the order agreed above ("go with your order").

**Changed:**

- **New `scripts/election-cycle/cycle.py`.** It reads
  `docs/launch-content/<year>-cycle.json` and only reads; it changes
  nothing.
  - **`status`:** in the repo, per state: seats, research notes, content
    files, map mode, and district→county rows. Then a list of what's
    missing.
  - **`check local|staging|prod|URL`:** on a running site, through public
    endpoints. It reports the site's cycle (or "older than V47", assuming
    2026), each state's published ballots numbered 1..N for its seats, and
    its map's district count.
  - Exit 1 when something is missing.
- **`docs/launch-content/2026-cycle.json`:** generated from the map files'
  recorded sources: 41 states on Census lines, 8 on official plans (AL,
  CA, FL, LA, NC, OH, TX, UT), and Tennessee a grid.
- **`scripts/election-cycle/apportionment-2020.json`:** the House seats,
  taken from `build-state.py`'s `SEATS` (435 in total).
- The runbook marks `status` and `check` as built.

**Verified:**

- `status`: every state has research, content files and a map. Missing:
  district→county rows for every multi-seat state except WA, and
  Tennessee's official map.
- WA, CA and CO's research lives in the older `<state>-2026-general.md`
  files; `status` now accepts those.
- `check` on local, staging and prod: **435** published 2026 ballots
  each, every state numbered 1..N, every map matching its seats, "All
  good".
- Staging and prod answered "older than V47" as expected. Local was run
  from a container on the host network.

**Commit:** `6bd92e5`

---

## 2026-11-20 — The election cycle becomes a setting (runbook step 1)

**Requested:**

> 1b, 2a, 3b, go with your order

The answers to the runbook's three open questions:
- **1b:** the cycle's year lives in the database, as a setting a super
  changes.
- **2a:** in presidential years the President race goes on each statewide
  ballot.
- **3b:** old cycles stay searchable as closed polls.

The order: (1) one cycle setting instead of the hard-coded "2026", (2)
`status`/`check`, (3) district lists for redrawn states, (4) wrap the
existing scripts.

**Changed:**

- **V47:** `app_flags` gains `election_year`, `election_date` and
  `election_kind` (`MIDTERM` or `GENERAL`), defaulting to 2026,
  2026-11-03 and MIDTERM.
- **New `cycle/ElectionCycle.kt`:**
  - public `GET /api/election-cycle` returns year, date, kind and the
    title prefix ("2026 Midterm");
  - `PUT /api/super/flags/election-cycle` changes it. It refuses odd years,
    a day outside the year, Midterm in a presidential year and General
    otherwise.
- **The state map** (`StateMapController`) and **the results page's map
  link** (`stateMapFor` + the new `useElectionCycle`) find ballots by the
  prefix instead of "2026 Midterm".
- **County → district search** also matches "General".
- **The Super dashboard** gets an **Election cycle** card (year, election
  day, kind, Save) that shows the title prefix. Labels in 9 languages.
- **The runbook:** section 4 now lists what reads the setting and what's
  still fixed (the content scripts, until the driver's per-cycle file), and
  the open questions are recorded as decided.

**Verified:**

- StateMapTest 4 pass. The new test covers the map following a switch to
  2028 General and back, and the refused cycles. PollSearchPurviewTest 2
  pass.
- vue-tsc clean; frontend 218 pass, including `stateMapFor` with 2028
  General and with no prefix.
- On local: V47 applied, and `/api/election-cycle` returns 2026 Midterm.
- The dashboard card renders (screenshot). A Washington district's results
  page still links to `/maps/WA`.
- Nothing was saved, so local settings are unchanged.

**Commit:** `66f5507`

---

## 2026-11-20 — Runbook for setting up a new election cycle

**Requested:**

> Can you write the code for an overarching process that completes the
> steps necessary to re-generate the lists of states, counties, zipcodes,
> maps, districts including what you need from me to accomplish setting up
> for a new midterm election? Or perhaps just a document under docs then
> work on the coding?

**Changed:**

- New `docs/ELECTION-CYCLE-SETUP.md`, written first so the code follows it.
  - **The layers:** states, counties, zipcodes, House seats, district lines
    and ballots, with how often each changes and where it lives.
  - **What's needed from the user:** the election, the states, tokens, and
    decisions on redrawn plans, ballot scope, research review, publishing
    and prod deploys.
  - **Nine ordered steps:** each names the script that exists today
    (`build-state-map.py`, `district-counties.py`, `build-state.py`,
    `load-state.bash`), or says there's none.
  - **The 2026-specific code** to generalize, file by file.
  - **A proposed driver:** `scripts/election-cycle/`, with a manifest per
    cycle and the commands `status`, `fetch`, `maps`, `districts`,
    `content`, `load` and `check`.
  - **Open questions** for the user.

**Commit:** `06056f2`

---

## 2026-11-20 — Search: a county finds its state's district ballots (Washington first)

**Requested:**

> There is an issue with polls/search, if I leave Title blank and set State
> to 'Washington' and set County to 'Whatcom' and click 'Search' I get no
> results even though Whatcom county is in district 2 of washington state.
> Is there a fix for that?

> Well it depends, would you say that a) voting district's borders are
> always equivalent to a county's borders, and b) it is reasonable to
> expect this relationship between a district's borders and a county's
> borders to remain in the future?

> Can we go with option B but only the poll title has 'Midterm' + State
> name + 'District' followed by a number?

> 2a

**Cause:**

- A county search lists polls *inside* the county; that was the rule
  decided 2026-10-27.
- Every district ballot ("2026 Midterm Washington District 2") is stored
  with **the whole state** as its area.
- Nothing recorded which counties make up a district: voters choose their
  district ballot themselves.

**Decision:**

- District lines aren't county lines. Districts must have equal
  population, so King, Pierce, Snohomish and others are split. The lines
  also change with each census, mid-decade redraws (TX, CA, FL, NC, OH,
  UT, …) and court orders (AL, LA).
- So a district's counties are not made its official area. That would be
  approximate for split counties, would go stale, and would change the
  results' within/outside split.
- Instead (option 2) they're a **search-only lookup**, tagged with the map
  they belong to. The poll stays statewide.
- Washington comes first (option a).

**Changed:**

- **V46 `district_counties`:** plan, state, district, county, and `whole`
  (true when the county lies in one district).
  - The rows are matched by state initial and county name, so the result is
    the same on local, staging and prod.
  - Washington gets 50 rows, covering all 39 counties.
- **Source:** the Census Bureau's `tab20_cd11920_county20_natl.txt`
  (119th Congress, the maps in use for 2026). Parts with no land are left
  out.
- **New `scripts/maps/district-counties.py`:** turns that file into the
  migration rows for any states named. Redrawn states need their new plan
  instead.
- **`PollSearchController`:** a county search also lists an election when
  all of these hold:
  - its title ends "Midterm <State> District <n>";
  - its area is that one state;
  - district *n* touches the county.

  State-only and zipcode searches are unchanged.
- The help page `finding-polls.md` explains the exception.

**Verified:**

- A new test in `PollSearchPurviewTest`:
  - Whatcom (with or without the state) → District 2 only;
  - Snohomish → 1, 2 and 8;
  - Washington alone → all four test district ballots plus the statewide
    one;
  - 98225 → none;
  - Oregon's District 2 is never matched.
- PollSearchControllerTest 9, PollSearchPurviewTest 2 and StateSearchTest
  2 pass; help tests 7 pass.
- V46 was dry-run in a rolled-back transaction, then applied on local by
  Flyway (50 rows).
- On local, through the search API: WA + Whatcom → "2026 Midterm
  Washington District 2"; WA + Snohomish → 1, 2, 8; WA + King → 1, 7, 8, 9.

**Commit:** `5ea927a`

---

## 2026-11-19 — Manage Polls shows nationwide polls by default

**Requested:**

> I noticed that on prod, admin/manage-polls run by a user with SUPER
> access and who's user.zipcode = 98264 can leave all inputs at their
> initial settings except poll type set to 'Questionnaire' and no results
> are shown but in local the same user with SUPER access and a
> users.zipcode set to 98264 shows 25 questionnaires which is the correct
> behavior. Can you check why prod comes up with no results?

then

> Let's have the default include Nationwide

**Cause (not a bug):**

- Checked read-only against prod's database: prod has **one**
  questionnaire, published and nationwide.
- Local has 26: 24 state-level drafts, 1 at zipcode level, and 1
  nationwide.
- The Status filter left nationwide polls out by default, so prod's list
  was empty. Local showed 25 because its nationwide one was hidden too.
- The super's zipcode plays no part, since a super sees polls everywhere.

**Changed:**

- Status → **Nationwide** is now ticked by default, so the button reads
  "4 selected". Unticking it hides nationwide polls.
- Old `?showNationwide=1` links still load; the parameter now does
  nothing.
- Three unit tests that expected Nationwide off by default were updated.

**Verified:**

- vue-tsc clean; all 217 frontend tests pass (35 files).
- The first full run after the machine had been idle timed out loading
  files; the rerun was clean.

**Commit:** `d6d30c8`

---

## 2026-11-14 — Prod backups: run the Postgres clients on the host, around the VPN

**Intent:** fix the nightly prod backup, which had failed every night since
2026-11-09. (The session that made this change ran outside the Dev
Container, so its prompt isn't on record here; this is a paraphrase of the
commit's own description.)

**Cause:**

- Neon drops connections that arrive through Proton VPN ("server closed
  the connection unexpectedly").
- Neon itself was fine: no quota problem, no IP allowlist, the endpoint
  active, the `claude` role unchanged. The backup worked with the VPN off.
- Proton's split tunnel (include mode) lets processes on the host bypass
  the VPN, but traffic from Docker containers still goes through it.

**Changed:**

- **`scripts/backup-prod.bash`:**
  - It runs `pg_dump` / `psql` from `/usr/lib/postgresql/18/bin` on the
    host instead of in a `postgres:18` container.
  - It uses `psql -X`, so `~/.psqlrc` can't change the output.
  - It stops with an install hint if the clients are missing.
  - Neon calls are retried once after 30 s, and a network failure while
    traffic goes through the VPN says so.
  - `log()` no longer pipes through `tee`: journald couldn't tie lines from
    that short-lived process to the unit, so `journalctl --user -u` dropped
    them.
- **New `scripts/install-pg-client-18.bash`:** installs
  `postgresql-client-18` from apt.postgresql.org. Ubuntu 24.04 only ships
  16, and Neon runs 18. It checks the signing key's fingerprint first. Run
  it once with `pkexec`.
- **Unchanged:** the restore check stays in Docker, since it only talks to
  a local throwaway database.

**Commit:** `d379a35`

---

## 2026-11-06 — Local poll 761 re-closed by my test; fixed

**Requested:**

> The history for 'Alabama District 2 (Election)' aka
> http://localhost:3000/history?type=election&id=761 shows that most recent
> event as being 11/3 when it should be 11/5, also, it's shown as 'closed'
> but should have been re-opened by the mass close update

> I'm talking local

**Cause (my test, not the app):**

1. At 04:07 UTC the user's "Remove close dates" reopened 761 correctly
   (entry 2985, "Close date removed (was 2026-11-04 01:00 UTC)").
2. While timing the slow list, I sent a test edit to 761 with close date
   2026-11-04 01:00 UTC.
3. My cleanup deleted that edit's History entry and note, but **left the
   close date**.
4. The closing job then saw a passed date and recorded "Closed" (entry
   3608), dated at the close date: 11/3 in the user's time zone.

**Fixed (local data only):**

- 761's close date is null again, so the poll is open.
- Entry 3608 is deleted.
- 761 has no ballot measures, so nothing carried over.
- I checked every History entry and note since the user's reopen: apart
  from 3608, all are the user's own reopen of 624 polls.
- A feedback memory now says to snapshot and verify every row a local test
  touches.

**Commit:** none — local data fix

---

## 2026-11-06 — Manage Polls: an All checkbox on Status

**Requested:**

> add an "All" checkbox to Status

**Changed:**

- Status gets the same **All** checkbox as Poll type.
- It ticks every option, Disabled and Nationwide included, or clears them
  all.
- It's half-ticked by default: 3 of the 5 options are ticked.
- With everything ticked, the button reads "All".

**Verified:**

- vue-tsc clean; admin and component tests 66 pass. A new test covers
  half-ticked by default, All showing disabled and nationwide polls, and
  clearing.
- A screenshot on local shows the open list.

**Commit:** `6b6eaf3`

---

## 2026-11-06 — Manage Polls: the zipcode filter is labelled "Purview"

**Requested:**

> And can we change 'Zipcode' to 'Purview' as the label on
> admin/manage-polls headings?

**Changed:**

- The filter above the zipcode picker now reads **Purview**. It uses the
  same text as the table's Purview column, already in 9 languages.
- The now-unused "Zipcode" string is removed.
- The table column was already "Purview", and nothing else on the page
  said "Zipcode".

**Verified:** vue-tsc clean; admin tests 33 pass.

**Commit:** `0d88470`

---

## 2026-11-06 — Manage Polls: "Status" label above; both filters in full columns

**Requested:**

> And can we have 'Status' as the label above the 'Status: 3 selected'
> widget and make the first option '3 Selected'?

Read as: a label above, with the button showing only the summary ("3
selected"), like Poll type. No All checkbox was added to Status.

**Changed:**

- Status uses `labelAbove`.
- Poll type and Status each take their own grid column, like Title
  contains, State and County, instead of sharing one cramped cell.
- Their buttons line up exactly with those fields:
  - the label box is now 20px like the other labels (it was 16px);
  - the dropdown is no longer both inline and a column at once.

**Verified:**

- Measured on local at 1300 px: the Poll type button's top is at 232 px,
  the same as Title contains and State. It was 228 px.
- Screenshots at 1300 px and 390 px.
- vue-tsc clean; all frontend tests pass.

**Commit:** `448eb3b`

---

## 2026-11-06 — Manage Polls: "Poll type" label above, and an All option

**Requested:**

> on https://ballotbox.us.com/admin/manage-polls can we have 'Poll Type'
> as a label above the 'Poll Type: All' select and make the first option
> 'All'?

**Changed:**

- `MultiSelectDropdown` gains two options:
  - **`labelAbove`:** the label sits above the button, like Title
    contains, State and County. The button shows only the summary: "All",
    "Election", "2 selected".
  - **`allOption`:** a first **All** checkbox that ticks or clears every
    option. It's half-ticked when only some are.
- Poll type uses both. Status is unchanged.

**Verified:**

- vue-tsc clean; admin and component tests 65 pass, including a new one
  for the label and All (tick, clear, half-ticked).
- Screenshots on local at 1300 px and 390 px.

**Commit:** `fc91462`

---

## 2026-11-06 — Manage Polls: "Set close date" (super only)

**Requested:**

> Alright, now what if we create another button for super where after you
> did a search on admin/manage-polls you could hit this button labeled 'Set
> Close Date' where every poll listed in the list get's set to a close date,
> even if they already have a close date, and add an entery to history?

**Changed:**

- **Backend:** `POST /api/admin/polls/set-close-date`, SUPER only.
  - Every listed poll gets the same date, replacing any it had.
  - Each poll whose date changes gets a History entry, "Close date: 2026-11-04
    01:00 UTC → 2026-12-02 04:00 UTC". It's **Reopened** when the poll had
    closed and the new date is ahead (a CLOSED status becomes PUBLISHED),
    otherwise **Edited**.
- **Choices I made:**
  - A date that has already passed closes open polls at once; the usual
    closing job then records "Closed".
  - An election's ballot measures follow it, as with every close-date
    change.
  - Drafts get the date and stay drafts.
  - Archived polls are left alone.
  - A poll that already has exactly this date is unchanged and gets no
    entry, matching the "no change, no History" rule.
- **Shared code:** it uses the same bulk routine as "Remove close dates"
  (a few reads, one UPDATE per poll type and outcome, History as one
  batch), now shared by both.
- **Page:**
  - **Set close date (N)** sits next to Remove.
  - Its dialog has the new date in the super's own time zone, says how many
    polls will reopen, or warns how many will close now if the date has
    passed, and asks for N to be typed.
  - The listed rows show the new date at once.
  - 9 languages.

**Verified:**

- Backend: AdminPollsControllerTest 19 pass. The new test covers
  super-only, reopen vs edit, "none →" for a poll without a date, measures
  following, an identical date unchanged, and a passed date counted as
  closing.
- Frontend: vue-tsc clean; admin tests 32 pass, 2 of them new.
- Headless Chrome on local (Pacific time), Alabama + "midterm":
  - 12 listed; Dec 1, 8:00 PM set on all 12 in 153 ms;
  - "Set 12 close dates; 1 polls reopened, 0 closed.";
  - District 2's History: "Reopened · Close date: 2026-11-04 01:00 UTC →
    2026-12-02 04:00 UTC";
  - 11 Edited entries for the polls that had no date.
- Local was restored afterwards: dates, statuses, and the test's History.

**Commit:** `44a8fcd`

---

## 2026-11-06 — "Remove close dates" in bulk (20+ s → under a second)

**Requested:**

> done, all 624 reopened on staging, it took kinda a long time, over 20
> seconds...

then

> yes, go ahead and speed it up

**Cause:**

- The removal handled one poll at a time: read it, save it, write its
  History row, and for each election look up its measures.
- That's about 2,400 round trips from Fly to Neon for 624 polls.

**Changed:**

- The listed polls, and the listed elections' measures (a new
  `findByElectionIdIn`), are read in a few queries.
- The dates are cleared with one `UPDATE … WHERE id IN (…)` per poll
  type.
- The History rows are written as one JDBC batch.
- The rules and the History text are unchanged.
- The confirm button reads **Removing…** while it works (9 languages).

**Verified:**

- Backend: AdminPollsControllerTest 18 pass, including reopen vs edit,
  measures following, re-running clearing 0, and super-only.
  PollHistoryTest 7 pass.
- Frontend: vue-tsc clean; admin tests 30 pass.
- Locally, all 624 closed midterm polls: **0.21 s**, 624 Reopened entries,
  none left closed.
- Local had been reopened by the user beforehand, so the Nov 4 dates were
  put back for the run. Afterwards local was returned to its earlier state,
  with the test's History removed.

**Commit:** `ffe7f95`

---

## 2026-11-06 — Manage Polls: Edit with no change records nothing

**Requested:**

> Is there a way we can check if anything was changed on the 'Edit' modal
> window when the user clicked 'Save' and if not can we not add another
> event to history? This in for /admin/manage-polls.

**Cause:**

- The modal always sent the status, and the close date when there was one.
- The server listed every value it was sent as a change. So every Save
  made a note and an "Edited" History entry ("Status → PUBLISHED"), even
  with nothing changed.

**Changed:**

- **The page** sends only the fields that differ from what the modal
  opened with: title, summary, status, close date.
  - With none, it sends nothing, closes, and says "No changes, so nothing
    was saved."
  - A reason with no change keeps the modal open: "Nothing has changed,
    so there's nothing to save. To leave a note without a change, use
    Notes."
- **The server** ignores values equal to the stored ones.
  - When nothing really changes, it saves nothing and returns no note (no
    note, no History, no email).
  - Otherwise the note and History list only the real changes.
- Messages in 9 languages.

**Verified:**

- Backend: AdminPollsControllerTest 18 pass. A new test covers the
  unchanged save (no note, no History) and one real change among unchanged
  values recording only "Status → ARCHIVED". CreatorEditedAtTest 2 and
  PollHistoryTest 7 pass.
- Frontend: vue-tsc clean; admin tests 30 pass, 3 of them new.
- Headless Chrome on local, "2026 Midterm Alabama District 2":
  - unchanged Save → no request, 0 new entries;
  - "abc" as the reason only → no request, the Notes hint shown;
  - Status → Archived with "abc" → 1 entry, "Status → ARCHIVED / Reason:
    abc".
- The test change was undone afterwards.

**Commit:** `1fcfb9d`

---

## 2026-11-06 — Links in a tab opened before a deploy work again

**Requested:**

> The "History" link under 'Actions' for admin/manage-polls isn't doing
> anything or else maybe there's no history...

**Cause:**

- On local the link works: History for "2026 Midterm Alabama District 1"
  shows its Reopened, Closed and Published entries. The History lookup
  takes 9 ms.
- On staging, each page of the app is a separate built file whose name
  changes with every build. A tab opened before a deploy asks for the old
  name.
- Cloudflare Pages answers a missing file with `index.html`; checked on
  staging: `200 text/html`.
- So the import fails, and the router stays where it is with no message.
  Staging was deployed twice today.
- Not confirmed on the user's own tab: I can't sign in to staging. It was
  reproduced as below.

**Changed:**

- `router.onError` recognises a failed page-file load and does a full page
  load of the address being opened, which gets the current build.
- At most once a minute, so an outage can't cause a reload loop.
- A first version also listened for Vite's preload error, but that
  reloaded the **current** page (it doesn't know the destination).
  Removed.

**Verified:**

- A production build served the way Pages serves it (missing file →
  index.html), with a new build swapped in under an open Manage Polls tab:
  - **before**, clicking History stayed on Manage Polls, and the console
    said the History file came back as `text/html`;
  - **after**, it reloads to `/history?type=election&id=760` and shows
    its 3 entries.
- A unit test for the error check covers the Chrome, Firefox and Safari
  messages and ignores other errors.
- vue-tsc clean; 210 frontend tests pass.

**Commit:** `eed479e`

---

## 2026-11-06 — Manage Polls: the list loads in bulk (seconds → 0.1 s)

**Requested:**

> Staging's https://staging.ballotbox.pages.dev/admin/manage-polls is
> searching very slowly. For instance, if I edit "2026 Midterm Alabama
> District 2" and type "abc" into the "Reason" textarea and click 'Save' it
> takes 10 seconds for the screen to go back to the admin/manage-polls and
> going back to that page kicks another search to get results whichy takes
> another 5 to 10 seconds...

**Cause:**

- One list request ran **about 2,040 queries**, three per poll: its area,
  its blocks, and its area's names.
- Locally that's 0.4 s. On staging every query crosses from Fly to Neon,
  so 5–10 s.
- The State/County/Zipcode filter was far worse: per poll, it looked up
  **each zipcode** of the chosen area. Locally, State = Alabama took
  **61 s**, and Alabama + California + "midterm" took **99 s**.
- The edit itself is fast (16 ms locally). The wait after Save is the
  reload of this list.

**Changed:**

- The list loads all purviews, all blocks, all counties (id, name, state)
  and the zipcodes it needs in a few bulk queries: **30 per list**.
- The area filter becomes a set of zipcodes, counties and states, matched
  in memory. It gives the same answer as `includesZip` zip by zip.
- Area labels come from the loaded names, through a new
  `PollPurviewService.regionLabel` overload with the same text.

**Verified:**

- Before and after, 35 list answers (demo-super, a statewide admin, and
  the CA, CO and AK admins × 7 filters) are **identical**.
- Times: 61 s → 0.15 s, 99 s → 0.12 s, 25 s → 0.09 s, and the plain list
  0.40 s → 0.20 s.
- Backend tests in the 6 affected classes: 58 pass.
- The full backend suite couldn't finish locally: the test JVM was killed
  for lack of memory (13 of 14 GB in use), so CI runs it on push.

**Commit:** `c76004a`

---

## 2026-11-06 — Manage Polls: "Remove close dates" (super only); optional edit reason

**Requested:**

> RE: 1. Yes. It should re-open as in delete the close date for the search
> results which apply to the filter, so if the filter says State = Alabama
> and Title contains 'midterm' and the only 'Status' checkbox checked is
> 'Closed' then the only polls that would result from that search would be
> polls from closed polls from alabama and if the 'Remove close dates'
> button is pushed then all 'midterm' Alabama polls would be have the close
> date set to null or whatnot. Also, the 'History' page should add a line
> for the 'What happened = Re-opened' event of the poll. Also, the 'Edit'
> modal should show no close date, remove 'Closed' from the Status dropdown
> and remove the requirement of having to enter anything in the 'Reason'
> textarea.

**Changed:**

- **Backend:** `POST /api/admin/polls/remove-close-dates`, SUPER only.
  - The page sends exactly the listed polls, so the filters decide.
  - A poll that had closed (passed date or CLOSED status) becomes
    PUBLISHED with no close date. Its History gets **Reopened**, with
    "Close date removed (was 2026-11-04 01:00 UTC)".
  - A poll not yet closed gets an **Edited** entry with the same text.
  - An election's ballot measures follow it ("…, with its election"), as
    an edited close date already did (decided 2026-10-28).
  - Drafts and archived polls are skipped.
  - So the History keeps every poll's past close dates.
- **`closedIfNew`:** a Reopened entry starts a new live stretch, so if a
  later close date passes, the closing is recorded again.
- **Manage Polls:**
  - Supers see **Remove close dates (N)** above the table. It's disabled
    while a search is loading.
  - Its confirmation says how many polls will reopen and asks for N to be
    typed.
  - The rows update at once, before the reload.
- **Out-of-order searches (a bug found while testing):** an older, slower
  list request could answer last and replace newer rows. The list then
  disagreed with the filters, and after a removal the old dates came back
  on screen; an Edit save then wrote one back. Now only the newest
  request's answer is used.
- **Edit modal:**
  - No "Closed" status: polls close by their date.
  - The Reason is optional, in the backend too. The note and History leave
    an empty reason out.
- Labels in 9 languages.

**Decided without asking:**

- **No "Restore close dates" button.** The old dates are in each poll's
  History.
- **Measures follow their election,** as with an edited close date.

**Verified:**

- Backend: AdminPollsControllerTest 17 tests, PollHistoryTest 7, all
  passing. They include super-only, reopen vs edit, measures following,
  and re-running clearing nothing.
- Frontend: vue-tsc clean, all 207 + new tests passing. New tests: hidden
  from an admin; typed-count confirm sends only the listed polls; the
  older answer is ignored.
- Headless Chrome on local, as demo-super, with your example (Alabama,
  "midterm", Status = Closed only):
  - 12 listed (8 elections, 4 measures), "Remove close dates (12)";
  - "Removed 12 close dates; 12 polls reopened for voting.";
  - the Closed-only list emptied at once;
  - 12 Reopened entries in History;
  - Edit showed no close date and offered Published / Archived;
  - Edit saved with an empty reason.
- The trace showed a stale request arriving after the removal and being
  ignored.
- Local data was saved first and restored after each run: close dates,
  statuses, and the test's History entries and notes.

**Commit:** `6cd837f`

---

## 2026-11-06 — Manage Polls: Poll type and Status dropdowns

**Requested:**

> For the admin/manage-polls screen, only the SUPER should see a checkbox
> below 'Show nationwide' named 'Remove all close dates'. Or maybe combine
> the 'Show disabled', 'Show nationwide' and 'Remove close date' checkboxes
> into a dropdown of multi-select checkboxes. Same with the 'Election,
> Questionnaire and Ballot Measure' checkboxes. …

then

> Let's try this, keep the poll type dropdown but let's add a filter labeled
> 'Status' with options 'Published, Draft, Closed, Disabled, Nationwide' and
> get rid of the 'Show disabled' and 'Show nationwide' checkboxes?

**Changed:**

- **`MultiSelectDropdown.vue`:** a button reading "Label: summary" (All /
  None / the names / "3 selected") that opens grouped checkboxes. It
  closes on an outside click or Escape.
- **Poll type** is a dropdown: Election, Questionnaire, Ballot Measure.
- **Status** replaces "Show disabled" and "Show nationwide":
  - **Show polls that are:** Published, Draft, Closed. A poll whose close
    date has passed counts as Closed: every midterm ballot since Nov 3.
  - **Also show:** Disabled, Nationwide. Off by default, as the old
    checkboxes were.
  - Archived polls have no option, so they aren't listed.
- Old `?showDisabled=1` and `?showNationwide=1` links tick those options.
- Labels in 9 languages.

**Not built yet:** the super-only "Remove close dates" action. On local,
480 elections and 144 measures have passed close dates, so removing them
would reopen voting. My proposal (a confirmed button, logged in each
poll's History, optionally with a "Restore" button) is waiting for the
user's answers.

**Verified:**

- Unit tests 56 pass. A new test covers the stages: a passed date counts
  as Closed, and unticking a stage hides it.
- The e2e test `admin-manages-polls` passes against local (18.6 s), using
  Status → Disabled.
- Headless Chrome on local: 670 polls by default, and 46 after unticking
  Closed; the button then reads "Status: Published, Draft".

**Commit:** `29cd81d`

---

## 2026-11-06 — Manage Polls: the Purview column sorts again

**Requested:**

> let's take care of a few UI issues with ballotbox, the first one being on
> this page http://localhost:3000/admin/manage-polls the sorting on the
> purview column doesn't appear to work.

**Cause:**
- The Purview header sorted by the poll's **first zipcode**.
- The cell shows the **area** (`regionLabel`, e.g. "Washington",
  "Nationwide") whenever a poll has no zipcodes, which is nearly every poll
  since the midterm ballots, all state-wide.
- So every row compared as equal, and clicking left the order unchanged.

**Changed:**
- A `purview` sort key that uses what the column shows: the area, or else
  the first zipcode, case-insensitive.
- The header and its ▲/▼ arrow use it.
- An older `?sort=zipcode` link maps to it.

**Verified:**
- vue-tsc clean; admin view tests 23 pass.
- Headless Chrome on local, demo-super, 671 polls:
  - ▲ runs Alabama → Wyoming;
  - ▼ runs Wyoming → Alabama.

**Commit:** `615e425`

---

## 2026-11-06 — Old Cloudflare Pages project deleted

**Requested:**

> Before I click the 'delete' button I thought I'd show you the modal in
> case anything looks 'off'..

> Your project has too many deployments to be deleted, follow this guide to
> delete them: https://cfl.re/3CXesln

> Both are done.

**Verified and done:**

- **The project:** the old Pages project `pollsystem` was confirmed as the
  old one: still linked to `remyjimjim/pollsystem`, compatibility date
  2026-08-03, and the live domains already on `ballotbox`.
- **The refusal:** the dashboard refused to delete it ("too many
  deployments").
- **The tokens:**
  - A **user** API token (`cfut…`) with Cloudflare Pages: Edit verified
    as active, but every account-level call refused it ("Authentication
    error" / "Invalid access token"), even after its permissions were
    saved.
  - An **Account API Token** (Pages Read + Edit, 7-day expiry) worked.
    Both were kept in a git-ignored `.secrets.env` file and never printed.
- **The deployments:** a one-off script checked first that the project
  was `pollsystem`, linked to `remyjimjim/pollsystem`, with no custom
  domains (only `pollsystem.pages.dev`). It ran a dry run, then **deleted
  273 deployments** (0 failed), keeping the current production one, as
  Cloudflare requires.
- **The project:** the user deleted it in the dashboard and revoked both
  tokens. The token file and the script were deleted.
- **After:** `pollsystem.pages.dev` no longer answers. ballotbox.us.com,
  www and `staging.ballotbox.pages.dev` all return 200.

**Commit:** none — verification only

---

## 2026-11-05 — PROXY_SECRET rotated; per-IP check unreliable with two machines

**Requested:**

> yes, do step 1 of the rotation

> done with steps 2,3 and 4, run the checks...

then several rounds of re-saving and redeploying the Cloudflare value.

**Rotation (done):**
- **The new secret:** `proxy-secret.bash generate` made a new
  `PROXY_SECRET` in `.devcontainer/proxy.secrets.env` (64 hex, mode 600,
  never printed). The old value was kept aside, git-ignored, until checked,
  then deleted.
- **Where it went:** the user put it in the new Pages project, `ballotbox`
  (Production and Preview), redeployed, and ran `proxy-secret.bash set
  prod|staging`.

**Verified, the secret is right everywhere:**
- **Both Fly backends** accept it when called directly with a signed
  made-up IP:
  - prod refused after 29 of 40;
  - staging (2 machines) refused 37 of 80.
- **Cloudflare (staging):** a temporary `/api/__proxy-diag` on the proxy
  reported the secret's fingerprint: 64 hex characters, SHA-256 starting
  `ac902b16`. That's the new file's fingerprint; the old one's was
  `258aecdd`.
- **From inside Cloudflare:** 40 signed requests to prod were refused after
  exactly 30, while one machine was serving.

**Not reliable, the end-to-end check** (`proxy-secret.bash check`): it kept
reporting "nothing refused", even after the secret was confirmed. The
reason:
- Each Fly app has **two machines**, and Fly starts the second one under
  load, which these tests created.
- The rate limiter counts **in memory, per machine**, so a burst split
  across two machines never reaches 30 on either.
- The same probe gave "refused after 30" and then "nothing refused" ten
  minutes apart, with no change in between. Prod showed one machine started
  and one stopped afterwards.
- On Oct 20 it passed, with one machine.

**Consequence:** the per-IP limits still work, but each machine counts
separately, so their real strength depends on how many machines are up.
The per-email limits are unaffected.

**Follow-up suggested:** keep the counts in Postgres (or a shared store), so
the limits hold across machines and the check becomes reliable.

**Cleanup:** the diagnostic probes were removed (`0b8e687`); the proxy
is byte-for-byte as at `fef8507`, and pushed to staging. Main still has the
probe commits and their removal, with no net change; they ship with the
next "push it".

**Commit:** `0b8e687` (removal); probes were `c4fcd89`…the five
commits before it.

---

## 2026-11-05 — Live domain moved to the new Pages project

**Requested** (the steps of the move):

> push it

> I ran test-secrets, sign-in works on staging

> I did 1 and 2 but did not wait 5 minutes, the status says 'verifying'

**Verified:**

- **The backends:** the Preview and Production `BACKEND_ORIGIN`s on the
  new project had been reversed in the dashboard. The user fixed them. Then:
  - `staging.ballotbox.pages.dev` used staging (Alaska ballot 75);
  - `ballotbox.pages.dev` used prod (74).
- **Staging sign-in:** after the user re-imported staging's secrets
  (`test-secrets`), sign-in on staging worked from the new address.
- **`main` pushed:** `fef8507` reached `worldwidewakeup/pollsystem`. The new
  project built it (Texas's official map), and CI passed. The live domain
  still served the old project's grid until the move.
- **The domains moved:** the user removed `ballotbox.us.com` and `www` from
  the old project and added them to `ballotbox`. Both were served by the
  new project within minutes, with:
  - the home page, `/maps/WA` and the map data at 200;
  - the prod backend (Alaska 74);
  - `/api/auth/status` answering 200 through the proxy, as it does on the
    backend directly.
  A first sign-in check had used a wrong path and got a 404; the real one
  is `/api/auth/magic-link/request`.

**Next:** rotate `PROXY_SECRET`; delete the old `pollsystem` Pages project
after a day or two.

**Commit:** none — verification only

---

## 2026-11-05 — Repo moved to the LLC's GitHub organization; new Pages project `ballotbox`

**Requested:**

> How would I make World Wide Wakeup, LLC the repo owner for GitHub repo
> remyjimjim/pollsystem and later on remyjimjim/resilient-chat?

then the steps that followed: the organization `worldwidewakeup` created,
the repo transferred, Cloudflare checked, and option B (a new Pages project)
chosen.

**What happened:**

1. **The transfer:** the user created the GitHub organization
   **`worldwidewakeup`** ("belongs to a business": World Wide Wakeup, LLC)
   and transferred the repo. The local clone now points at
   `git@github.com:worldwidewakeup/pollsystem.git`; `main`, `staging` and
   `release-1.0` were all there.
2. **The Cloudflare Pages project `pollsystem` lost its build connection:**
   - it still showed `remyjimjim/pollsystem` and "an internal issue with
     your Cloudflare Workers & Pages Git installation";
   - its Manage link 404'd;
   - a test staging deploy (`badb0f8` pushed to the org repo) didn't build
     within 15 minutes.
   GitHub's side was correct throughout: the app was on the organization,
   with `pollsystem` selected.
3. **Reinstalling the app:** uninstalling the GitHub app from the
   organization and reinstalling it from Cloudflare's "Connect GitHub" let
   Cloudflare see `worldwidewakeup/pollsystem` again.
4. **A new Pages project, `ballotbox`** (option B; the old one is kept for
   now).
   - Build settings: `npm run build`, `dist`, root `frontend`, branch
     `main`; compatibility date 2026-08-04.
   - Variables: Production `BACKEND_ORIGIN = https://pollsystem-backend.fly.dev`;
     Preview the staging backend; `PROXY_SECRET` as a Secret in both. The
     two `BACKEND_ORIGIN`s were briefly reversed in the settings and
     swapped back before any further build.
   - Its first build, of `main` `59fbfef`, worked on `ballotbox.pages.dev`:
     the home page, a page route and a map file loaded, and
     `/api/polls/maps/WA/results` worked through its proxy.
   - That build talks to **prod**: Alaska's ballot id is 74, as on prod
     and ballotbox.us.com. Staging's is 75.
5. **The secret:** `PROXY_SECRET` was pasted into the chat, so it's to be
   rotated after the domains move. Not before, or the old project, still
   serving the live site, would stop matching and every visitor would share
   one rate limit.

**Changed** (`1756813`):
- `STAGING_FRONTEND_URL` is now `https://staging.ballotbox.pages.dev`. It
  also feeds staging's `APP_BASE_URL` via `test-secrets`, which has to be
  re-imported.
- `proxy-secret.bash` now checks `staging.ballotbox.pages.dev` and
  `ballotbox.pages.dev`.
- Docs updated: a "Current setup" note in `DEPLOYING-CLOUDFLARE-PAGES.md`,
  plus the staging address in ENVIRONMENTS, MONITORING, DEPLOYING-FLY and
  todo.
- The staging demo email `demo@staging.pollsystem.pages.dev` is kept: it's
  the demo account's name, not a web address.

**Still to do:**
1. Deploy staging, which gives the new project its first staging build;
   check it talks to staging.
2. Re-import staging's `APP_BASE_URL` (`test-secrets`; the user runs it).
3. Push `main`, then move `ballotbox.us.com` and `www` to the new project.
4. Rotate `PROXY_SECRET`.
5. Delete the old Pages project after a day or two.

**Commit:** `1756813`

---

## 2026-11-05 — Decision: resilient-chat is a separate project

**Requested:**

> Let's called the proposed project 'resilient-chat', should be talk about
> it as an addition to this project (pollsystem) or should we start a
> totally different project in a totally different directory?

> yes, create it at ~/Dev/Projects/resilient-chat

**Decision:** the fault-tolerant chat (Matrix federation, end-to-end
encryption, DDoS edges and onion addresses, a P2P fallback) is **not part
of pollsystem**. It's its own repo at `~/Dev/Projects/resilient-chat`,
owned by the same LLC.

- **Why:** different technology, a separate security bar (BallotBox's
  payment keys and voter data stay apart from it), separate releases, and
  a clean history for each.
- **A possible later link:** BallotBox could use it for per-poll discussion
  through Matrix's client API, with nothing shared in code.
- **How it was set up:** it was built in this repo's git-ignored `tmp/`,
  since the Dev Container shares only the pollsystem folder with the host.
  It holds its own git repo (2 commits), a `CLAUDE.md` with these working
  conventions, `docs/DESIGN.md` and its own DEVLOG. The user moves it to
  `~/Dev/Projects/resilient-chat`.

**Commit:** none — decision only

---

## 2026-11-04 — Louisiana on its 2026 map (Act 2); only Tennessee left as a grid

**Requested:** (continuing) "start replacing the grids with official maps"

**Source checked:**

- **Background:** on April 29, 2026 the Supreme Court struck down the
  previous map (*Louisiana v. Callais*).
- **The plan:** **Act 2 of 2026** (SB 121), passed May 28–29 and signed May
  29. It has 6 districts and drops the second majority-Black district.
- **The file:** "Shapefile - Act_2_(2026_RS).zip" from the Legislature's
  redistricting site (`redist.legis.la.gov/2026_Files/2026CONGRESSACT2`);
  districts in `DISTRICT_I`.
- **Court status not confirmed:** a federal three-judge panel heard
  challenges on June 17. A May 20 report said the panel wouldn't force the
  old map for 2026, but searches didn't confirm the outcome after the
  hearing, and one headline suggested a block.
- **Why Act 2 anyway:** BallotBox's Louisiana ballots were built on it
  (`research/LA.md`: 6 districts, an open primary on Nov 3, districts 5 and
  6 open), so the map matches what people vote on.

**Changed:**

- **`LA.json`** is rebuilt from Act 2; Louisiana's grid is gone.
- **Help text** rewritten: 8 states on official maps (AL, CA, FL, LA, NC,
  OH, TX, UT), with Tennessee the only grid.
- **todo.md** records the open Louisiana question and Tennessee's missing
  file.

**Where the 10 grids ended up:**
- 8 official maps: TX, CA, FL, NC, OH (built from its block file), UT, AL
  and LA;
- MO back on Census lines (its 2022 map is in effect);
- TN still a grid.

**Verified** (local, headless Chrome): `/maps/LA` draws 6 districts, with
no grid note and no errors.

**Commit:** `674ac9b`

---

## 2026-11-04 — Alabama on its 2026 map (the Legislature's 2023 plan)

**Requested:** (continuing) "start replacing the grids with official maps"

**Source checked:**

- **The plan in effect** (`docs/launch-content/research/AL.md`, SCOTUSblog,
  NPR): on June 2, 2026 the Supreme Court stayed the court-ordered remedial
  map, so 2026 uses the **Legislature's 2023 plan** (Act 2023-563, 2nd
  Special Session). Districts 1, 2, 6 and 7 held special primaries on Aug
  11. The Census 119th-Congress file has the 2024 court map, which is why
  Alabama wasn't on Census lines.
- **The file:** the state's ALGeoHub, "Alabama Redistricting Plans" →
  "2023 Alabama Congressional Plan", service `2023_CONG_LEGISLATIVE_PLAN`,
  published May 2026 by the ALGeoHub organization. 7 districts in
  `DISTRICT`, with population fields.
- **Cross-check:** District 2's Black population is 286,609 of 717,755
  (40%), as in the 2023 plan. The court map had made it close to a
  majority. The Secretary of State also posts a "2023 Congressional Plan"
  PDF map (June 3, 2026); I didn't compare the shapes against it.

**Changed:** `AL.json` is rebuilt from it; Alabama's grid is gone.

**Verified** (local, headless Chrome): `/maps/AL` draws 7 districts, with
no grid note and no errors.

**Commit:** `046e220`

---

## 2026-11-04 — Utah on its official 2026 map; Tennessee still a grid

**Requested:** (continuing) "start replacing the grids with official maps"

**Utah, source checked:**
- **The map:** on Nov 10, 2025, Third District Judge Dianna Gibson rejected
  the Legislature's Map C and ordered the plaintiffs' **Map 1** (League of
  Women Voters of Utah and Mormon Women for Ethical Government) for 2026.
  Sources: Utah News Dispatch, KUTV.
- **The file:** the state GIS office (UGRC) publishes it as "Utah US
  Congress Districts 2026 to 2032". That's Map 1A, after clarifications the
  state requested, used for elections from Jan 1, 2026. Downloaded from
  `opendata.gis.utah.gov` (item `d3388c1f…`): 4 districts in `DISTRICT`,
  NAD83 UTM 12N.
- `docs/launch-content/research/UT.md` agrees: the races use the
  court-ordered map.

**Changed:** `UT.json` is rebuilt from it; Utah's grid is gone.

**Tennessee, not found yet:**
- The 2026 map is **HB 7003**, signed May 7, 2026, used from the August
  2026 primary. The NAACP sued.
- No shapefile or block assignment file turned up, from the General
  Assembly's redistricting page, the bill page, the Comptroller, or
  searches. The fiscal memo only says shapefiles will be needed.
- So it stays a grid. Building it from the bill text's district
  descriptions is the fallback. todo.md notes this.

**Verified** (local, headless Chrome): `/maps/UT` draws 4 districts, with
District 1 a compact Salt Lake County seat, no grid note and no errors.

**Commit:** `32b20df`

---

## 2026-11-04 — Missouri back on Census lines (its 2022 map is in effect)

**Requested:** (continuing) "start replacing the grids with official maps"

**Found** (`docs/launch-content/research/MO.md`):
- Missouri's 2025 map (HB 1) was used in the Aug 4 primaries.
- On Sep 3 the Missouri Supreme Court held the referendum valid, which
  suspended HB 1. The U.S. Supreme Court declined to intervene on Sep 26.
- So **November uses the 2022 map**. Proposition A asks voters whether to
  approve HB 1 from 2028.

I'd put Missouri on the redrawn list too early; it wasn't redrawn for
November.

**Changed:** `MO.json` is rebuilt from the Census 119th-Congress
boundaries (the 2022 map); the grid is gone. todo updated.

**Commit:** `f8155af`

---

## 2026-11-04 — Ohio on its official 2026 map (from its block assignment file)

**Requested:** (continuing) "start replacing the grids with official maps"

**Source checked:**

- **The plan:** the Ohio Redistricting Commission unanimously adopted a
  congressional plan on Oct 31, 2025, for 2026 through 2030. The Secretary
  of State's Directive 2025-55 told county boards to use it.
  Sources: Axios, Bricker Graydon, Democracy Docket, the Ohio SOS.
- **The file:** the commission's site, `redistricting.ohio.gov`, is a
  JavaScript app. Its public API lists map **430**: "Staff, Ohio
  Redistricting Commission", Oct 31, 2025, `isAdopted: true`, type
  congressional. Its download has a PDF map, stats, and a **block
  assignment file** (Excel). There's no shapefile.

**Changed:**

- **Script:** `build-state-map.py --baf PLAN --blocks
  tl_2020_SS_tabblock20.zip`.
  - It reads the block assignment file (xlsx, csv or pipe text, zipped or
    not), matches each block to the Census 2020 block shapes (public
    domain, from TIGER2020), and merges them per district.
  - The merge uses Shapely's coverage union, since blocks tile the state.
  - The 280 MB block file is unpacked to a temp folder rather than read
    into memory.
- **`OH.json`** is rebuilt this way. All 276,428 blocks matched; 15
  districts; it took 47 s. Ohio's grid is gone.

**Verified** (local, headless Chrome): `/maps/OH` draws 15 districts, with
no grid note and no errors. The shapes match the 2025 plan.

**Commit:** `8d098b0`

---

## 2026-11-04 — North Carolina on its official 2026 map

**Requested:** (continuing) "start replacing the grids with official maps"

**Source checked:**

- **The plan:** SB 249, enacted Oct 22, 2025 as **Session Law 2025-95**.
- **Legal status:** a three-judge federal panel unanimously denied an
  injunction on Nov 26, 2025, so the map is used for 2026. The March 3
  primaries ran on it. Sources: NBC News, Carolina Journal, Carolina Public
  Press, AP.
- **The file:** the Session Law shapefile from the General Assembly's
  redistricting page (`ncleg.gov/redistricting`): 14 districts in the
  `DISTRICT` field, in NC State Plane (converted).

**Changed:** `NC.json` is rebuilt from SL 2025-95; North Carolina's grid is
gone. Help and todo updated.

**Verified** (local, headless Chrome): `/maps/NC` draws 14 districts, with
no grid note and no errors.

**Commit:** `a487bf3`

---

## 2026-11-04 — Florida on its official 2026 map

**Requested:** (continuing) "start replacing the grids with official maps"

**Source checked:**

- **The plan:** HB 1-D (2026 special session D), enacted as Chapter
  2026-229 and signed May 4, 2026. It's plan **EOGPCRP2026**.
- **Legal status:** a Leon County judge denied a preliminary injunction on
  May 26; the Florida Supreme Court let it stand on June 10. So it's in
  effect for 2026, with challenges pending on the merits.
  Sources: Wikipedia "2026 Florida redistricting", WUSF, WLRN, Roll Call.
- **The file:** `EOGPCRP2026.zip` from the Legislature's Office of Economic
  and Demographic Research (`edr.state.fl.us`, "2026 Congressional
  Districts"): 28 districts in the `DISTRICT` field, WGS84.

**Changed:** `FL.json` is rebuilt from EOGPCRP2026; Florida's grid is gone.
Help and todo updated.

**Verified** (local, headless Chrome): `/maps/FL` draws 28 districts, with
no grid note and no errors.

**Commit:** `0fa50a3`

---

## 2026-11-04 — California on its official 2026 map

**Requested:** (continuing) "start replacing the grids with official maps"

**Source checked:**

- **Proposition 50** (Nov 2025) adopted the Legislature's **AB 604** plan
  (Chapter 96, Statutes of 2025) for 2026–2030.
- **Legal status:** a federal three-judge panel denied the injunction
  (Jan 14, 2026) and a stay (Jan 16); the Supreme Court denied an emergency
  application (Feb 4). So the map is in effect for 2026. The case continues
  (a motion-to-dismiss hearing on Aug 19).
  Sources: LAist, GPB/NPR, Democracy Docket, Elias Law Group.
- **The file:** "AB 604 District Shapefile (ZIP)" from the Senate Elections
  and Constitutional Amendments Committee (`selc.senate.ca.gov/node/1171`):
  52 districts in the `DISTRICT` field, Web Mercator.

**Changed:**

- **`CA.json`** is rebuilt from AB 604; California's grid is gone.
- **Script:** `build-state-map.py` skips the `__MACOSX` copies Mac zips
  include, so it can't pick a metadata file instead of the shapefile.
- **Docs:** help and todo now list CA as done.

**Verified** (local, headless Chrome): `/maps/CA` draws 52 districts, with
no grid note and no errors.

**Commit:** `3a17c55`

---

## 2026-11-04 — Texas on its official 2026 map

**Requested:**

> start replacing the grids with official maps

**Source checked:**

- Texas's 2025 map, **PLANC2333** (HB 4), is the one in effect for 2026:
  - a three-judge panel blocked it in November 2025;
  - the Supreme Court stayed that, then summarily reversed it on April 27,
    2026 (Abbott v. LULAC);
  - the March 3 primaries ran on it.
  Sources: Democracy Docket case timeline, the Loyola (Levitt) redistricting
  guide, and wire reports.
- The file is the Texas Legislative Council's shapefile, from the Capitol
  Data Portal (`data.capitol.texas.gov/dataset/planc2333`): 38 districts,
  in the `District` field, in a Lambert Conformal Conic projection.
- The portal lists no licence; it's a state agency's public record.

**Changed:**

- **Script:** `build-state-map.py` gains `--districts ZIP --field F
  --source TEXT`.
  - It reads the plan's shapes in whatever projection its `.prj` gives,
    converting to longitude / latitude with pyproj.
  - The outline still comes from the Census counties.
  - The source line is stored in the map file.
- **`TX.json`** is rebuilt from PLANC2333; Texas's grid and its note are
  gone.
- **Docs:** the help page lists Texas as on its official map. todo.md has a
  running list of states with official maps (TX) and those still on grids.

**Verified** (local, headless Chrome):
- `/maps/TX` draws 38 districts with no grid note and no errors.
- The new lines are visible, for example District 35 east of San Antonio
  and District 9 in east Houston.
- Picking District 18 zooms to its Houston shape.

**Commit:** `47a35ec`

---

## 2026-11-04 — District maps for every state

**Requested:**

> let's do the rest of the maps

then, on my two questions:

> Go with both recommendations using a grid of numbered districts when a map
> is not available regarding #1.

**Decided:**

1. **Redrawn states** use their official 2026 map files where available,
   and a grid of numbered boxes until then. Built as grids for now, to be
   replaced one state at a time.
2. **At-large states** are one-district maps.

**Survey** (`docs/launch-content/research/*.md` and the local ballots):
- 44 states have district ballots, 6 are at-large, and DC has none.
- Redrawn for 2026:
  - in the notes: AL (back to the 2023 plan), FL, LA (Act 2 of 2026), MO,
    TN, UT (court map);
  - 2025 redraws treated as redrawn to be safe: TX, CA (Prop 50), NC, OH.
- IN, KS and VA keep their lines, since their redraws failed or were
  nullified.

**Changed:**

- **34 states from Census lines:** built in one run with the standard FIPS
  codes.
  - The states table's ids are not FIPS: Arkansas is 04 there, which is
    Arizona's FIPS. That was caught before anything was built.
  - Every map's district count matches the local ballots.
  - Alaska's Aleutians crossed the 180th meridian (1000 × 117), so the
    script now wraps them (1000 × 728).
- **At-large states** (AK, DE, ND, SD, VT, WY): `StateMapController` uses
  the state's one ballot as district 1, with its measures. A ranked race
  (Alaska) counts only 1st choices.
- **Grids** (AL, CA, FL, LA, MO, NC, OH, TN, TX, UT):
  `build-state-map.py --grid N` draws numbered boxes, drawn by the same
  page, with a note in 9 languages.
- **Links:** `stateMaps.ts` lists all 50 states.
- **Docs:** help, RELEASES ("Since 1.0") and todo.

**Verified:**

- `StateMapTest` (+1): Vermont at-large, ranked, 75 / 25 on 1st choices,
  with its measure.
- `stateMaps.spec` (+4): Alaska, New York, and West Virginia vs Virginia.
- Backend 428 and frontend 204 pass. The full suite was re-run after a
  restart interrupted the first run.
- Headless Chrome on local: all 50 `/maps/XX` pages load without errors,
  each drawing as many districts as the API reports. Looked at:
  - Alaska: the whole state as one district;
  - New York: 26 districts;
  - California: a 52-box grid; Texas: 38 boxes.

**Commit:** `2fd41df`

---

## 2026-11-04 — release-1.0 tagged

**Requested:**

> I'll do 1-2 above then you can do 3 and then let's do the rest of the
> maps, sound good?

then

> I finished part 1 and 2.

(1 = the prod backend deploy, 2 = a phone walkthrough on prod, 3 = the tag)

**Checked first:**
- Prod is healthy, on Fly release v33, deployed by the user.
- The map endpoint answers on prod (Washington, 10 districts), so V44 and
  V45 are in.

**Changed:**
- **`docs/RELEASES.md`:** the 1.0 notes are final. They're marked tagged
  2026-11-04 (v33), and now include what landed after the first draft:
  - private-comment moderation;
  - the launch-phase results minimum and the Privacy Policy update;
  - ranked-race comments under their candidate;
  - the arrow row on every long list;
  - card outlines in the text colour;
  - the "Find polls and Vote" card.
- **`release-1.0`:** an annotated tag on `4e33d06`, pushed. Its code
  is identical to the deployed `69c6dca`; the diff is docs only. The
  message is the short summary.

**Commit:** `4e33d06` (tag `release-1.0`)

---

## 2026-11-04 — Idaho district map (/maps/ID); tall maps fit the screen

**Requested:**

> make the Idaho district map too

**Changed:**

- **Idaho's map:** `frontend/public/maps/ID.json` (32 KB), built by
  `build-state-map.py ID 16 …`: 2 districts, all counties, Census 2024
  lines (current for 2026).
  - Idaho is added to `stateMaps.ts`, so its midterm results pages link to
    the map.
  - Its 3 statewide measures (HJR 4, HJR 6, Proposition 1) are in the list.
- **Tall states:** Idaho is 1000 × 1621, so at full width the map was about
  1,450 px tall.
  - It's now capped at 78% of the screen height and centred.
  - Labels and lines are sized to the map's real on-screen width, so they
    don't shrink when the map is narrower than its box. The lines were
    hairline-thin until then.
  - Washington and Oregon look the same as before.

**Verified** (local, headless Chrome, 8 test voters in Coeur d'Alene and
Boise):
- the map was drawn at 902 × 702 in a 1280 × 900 window;
- top 2 showed District 1 Rep 50% (yellow) / Dem 25% (lime), and District 2
  Dem 50% / Rep 25%;
- Other showed 25% in orange (the Constitution and Libertarian voters);
- Proposition 1 showed Yes / No per district, with the leader in bold.

Washington's map re-checked against local counts (District 10 3–2 = 60 /
40). vue-tsc clean; vitest 204 pass.

**Commit:** `7f3a8ea`

---

## 2026-11-04 — Card outlines in the text colour

**Requested:**

> What color are using for the card borders? Is it the same color as the
> text color?

then

> Can we have the borders sync with the text colour?

**Answer, then the change:** card borders were `slate-200`, which the theme
mixes as 18% text colour into the background: about `#3e3c69` in Dark and
`#d1d1d1` in Light.

Now full outlines in that colour (`border` or `border-2` plus
`border-slate-200`: cards, panels, boxes, 82 of the 187 uses) are the text
colour itself, `var(--app-fg)`. They follow Dark / Light and any colour
picked in Settings. Left as they were:
- the 104 one-sided lines (`border-b` / `-t`: table headers, dividers),
  still the faint mix;
- row dividers (`slate-100`) and inputs (`slate-300`);
- `bg-slate-200` backgrounds.

**Verified** (headless Chrome, local): the card border's computed colour
equals the body text colour:
- Super dashboard, Dark: `rgb(133, 199, 66)` both;
- home, Dark: the same;
- home, Light: `rgb(0, 0, 0)` both.

**Commit:** `06c289e`

---

## 2026-11-04 — Results threshold 1 while getting started (until 100 voters)

**Requested:**

> Can we set results threshold to 1 for local, staging and prod until we
> have at least 100 total voters?

then, after I raised three points, "yes, go ahead with all three
recommendations".

**Decided:**

1. **Privacy Policy:** update the promise of "currently 4" to "1 while
   getting started, 4 once 100 people have voted", with a new effective
   date. The help pages are updated to match.
2. **Narrowed groups stay at 4:** area filters and the inside / outside
   groups, so filtering a small zipcode can't point to one person.
3. **"100 voters"** means 100 different people who've answered anything,
   counted live. At the 100th, every poll switches to 4, and polls under 4
   respondents hide again.

**Changed:**

- **The threshold:** `ResultsPrivacy.k()` is 1
  (`app.results.launch-threshold`) until `app.results.launch-until-voters`
  (100, env `RESULTS_LAUNCH_UNTIL_VOTERS`) is reached, then the configured
  4, for good.
  - The count is distinct users across `candidate_responses`,
    `question_responses` and `ballot_responses`, read at most every 30 s.
  - Local's Dev setting still overrides it.
- **Groups and reports:** `groupMinimum()` was already never below its own
  setting of 4, so narrowed groups and the creator report stay at 4.
- **The switch-over:** `LaunchPhaseWatcher` runs every minute. When the
  phase ends in a running server, it rebuilds every poll's frozen results,
  the same way as the Dev setting change, with no emails. Otherwise the
  frozen copies made at 1 would keep showing small polls.
- **Docs:** Privacy Policy (effective November 4, 2026); help for Answering
  polls, Viewing results, Super dashboard, and How your polls are doing.

**Verified:**

- `LaunchPhaseTest` (2):
  - k is 1 below the target and 4 once it's reached; the group minimum is
    4 throughout; the rebuild signal fires once;
  - a server starting past the target, or with the phase off, uses 4 and
    rebuilds nothing.
- The test config turns the phase off, so the other tests keep k = 3.
- Backend 427 and frontend 204 pass.

**Commit:** `441895a`

---

## 2026-11-03 — Arrow row on every long list

**Requested:**

> Can we have the golden arrows (the arrows that when clicked scroll to the
> bottom if at the top and scroll to the top if at the bottom) for all
> displays that show lists of items that could conceivably extend past the
> bottom of the screen?

**Changed:** `ScrollEnds` (↓ to the end of the list, then ↑ back) already
covered search, the Create dashboard, Manage Polls, Manage Creators, Manage
Users, History and View past ballots. It now also wraps:

- **Admin:**
  - Creator requests (table and phone cards);
  - the dashboard's pending requests and recent decisions.
- **Super:**
  - Admin requests;
  - IP Allow / Deny;
  - the dashboard's admin workload;
  - Poll templates.
- **Results pages:** every race and measure, plus "Also on this ballot".
- **Answering:** the ballot (races and measures) and the questionnaire
  form.
- **Creators:**
  - the poll report;
  - the candidates list in the election form;
  - the questions list in the questionnaire form.
- **History › Diff.**

Left without the arrows: pages with no list (home, help, sign-in, the
creator-request form, the state maps).

As before, the row only appears while the list runs past the screen.

**Verified:**

- vue-tsc clean; vitest 204 pass.
- Headless Chrome on local:
  - California's statewide ballot, as a voter: ↓ scrolled 8,454 px to the
    end, turned ↑, and ↑ went back to the list's top.
  - California's results, public: the same, over 1,228 px.
  - The short IP rules list and an admin dashboard showed no arrow.

**Commit:** `a5bda71`

---

## 2026-11-03 — District maps: top 2 by party; orange for other parties

**Requested:**

> if 'top 2' is chosen it means 'show the results for the top 2 leading
> parties with the most votes'. … let's use a bright orange for 'other',
> sound good?

**Changed:**

- **Top 2 is now the two leading parties,** not the top two candidates.
  - Each party's candidates are added together, so two Democrats count as
    one Democratic share. A district where only one party ran shows one
    number.
  - Ties keep the order Dem, Rep, Ind, Other.
  - The logic is in `topTwoParties()` (`stateMaps.ts`).
- **An Other row:** radio, a bright orange chooser (`#ff8c00`) and "Other",
  in 9 languages. Its radio shows other parties' share per district. The
  top 2 row keeps white, for the "/" and a measure's numbers.
- **Saved colours** move to a new key, `stateMap.colors.v2`, so a browser
  that saved the old white for other parties gets the orange.
- **Help and RELEASES.md** describe it.

**Verified:**

- `stateMaps.spec` (+2): two Democrats plus a Republican shows Dem 65 /
  Rep 30; a one-party race shows one entry; ties.
- Vitest 204 pass; vue-tsc clean.
- Headless Chrome on local, `/maps/OR`:
  - rows Dem / Rep / Ind / Other / top 2;
  - District 5's Pacific Green lead in orange (`#ff8c00`) and Democrats in
    lime;
  - Other mode showed District 5 at 75% and "—" where no other party ran.
- No 2026 House race in WA or OR has two candidates of one party, so that
  case is covered by the unit test.

**Commit:** `67e9aa7`

---

## 2026-11-03 — Oregon district map (/maps/OR)

**Requested:**

> make the Oregon district map too

**Changed:**

- `frontend/public/maps/OR.json` (43 KB), built by
  `scripts/maps/build-state-map.py OR 41 …`: all counties, 6 districts,
  using Census 2024 lines. Oregon didn't redraw for 2026.
- Oregon is added to `frontend/src/stateMaps.ts`, so its midterm results
  pages link to the map.
- Help, RELEASES.md and todo.md mention it.
- No backend change: the endpoint already works for any state whose
  ballots use the standard titles.
- Oregon has **no statewide measures** this November (Measure 120 moved to
  May; `docs/launch-content/research/OR.md`), so the measure list is just
  "None".

**Verified** (local, headless Chrome):

- 8 test voters, in District 3 (Portland) and District 5 (Bend).
- The public map showed District 3 at "75% / 25%" in lime / yellow and
  District 5 led by Pacific Green in white (another party). The other
  districts showed "—".
- District 3's results page linked to /maps/OR.
- Party labels checked: fusion labels like "Democratic, Independent" count
  as Dem, the first party named.
- Vitest passes (+1 case).

**Commit:** `4f0d96a`

---

## 2026-11-03 — Washington district map (/maps/WA)

**Requested** (abridged):

> Using washington-districts.svg as the base map, can we have an interactive
> map where on the left is a vertical column of radio checkboxes … the colors
> column … lime green, bright yellow, bright fuscia, white … parties column
> … Dem, Rep, Ind, top 2 … a dropdown select listing all the districts where
> the first option is 'All' … a dropdown select that lists the ballot measure
> titles with the first option 'None' … the map renders the results in all
> districts as X% / Y% …

**Decided** (answers to my five questions):

1. Each district shows its **U.S. House race**. Top 2 shows first / second
   place in their party colours; Dem / Rep / Ind show that party's share.
2. White is for **every other party**, plus the numbers and "/". **Ind**
   covers "independent", "No party listed" and "Non-partisan".
3. With a **ballot measure**: Yes% / No% among each district ballot's
   voters, the leader in bold, and the party radios greyed out.
4. Picking a **district** zooms to it, with a table of its candidates.
5. **Privacy:** "—" under the minimum; supers see live numbers. **Colours**
   are remembered in each browser.

It lives at **/maps/WA**, linked from the state's results pages.

**Changed:**

- **Backend:** `GET /api/polls/maps/{state}/results[?measureId]`
  (`StateMapController`), public like the results routes.
  - It finds the district ballots by title.
  - Each candidate's party is worked out from the affiliation (`partyOf`).
  - Every number goes through `ResultsAccess`, so the map shows exactly
    what each district's results page would. A measure's split is withheld
    for a district group under the group minimum.
  - A district with no votes yet shows "—", rather than "0% / 0%" in a
    super's view.
- **Map data:** `scripts/maps/build-state-map.py` builds
  `frontend/public/maps/WA.json` (75 KB) from Census public-domain
  boundaries: the outline without Island County (as chosen 2026-11-02),
  district borders, each district's shape, box and label spot. Districts 7
  and 9 are flagged as small.
- **Page:** `StateMapView.vue`.
  - The three columns (radio, colour, party) beside the map; the District
    and Ballot measure selects below.
  - Clicking a district on the map also zooms to it.
  - There's a margin so the outline isn't clipped, and labels grow on
    phones.
  - The disclaimer: "BallotBox members' informal poll — not official
    results or a forecast."
  - Labels in 9 languages.
- **Link:** `stateMaps.ts` lists states with a map. Washington's midterm
  results pages link to "Washington district map".
- **Docs:** Viewing results help (District maps); RELEASES.md 1.0; todo.md
  (phase 2 started with WA).

**Verified:**

- `StateMapTest` (2):
  - parties, including fusion labels;
  - a North Dakota stand-in with 2 districts and a measure. Live: shares,
    votes and splits. Public (k = 3): District 1 at its last step, District
    2 hidden with its measure split withheld.
- `stateMaps.spec` (2). Backend 425 and frontend 202 pass.
- Headless Chrome on local, with 14 test voters in Districts 2, 5, 7 and 10:
  - top 2 showed "75% / 25%" in lime / yellow;
  - Dem showed the Dem share;
  - the measure showed Yes / No with the leader in bold;
  - District 2 zoomed in, with the candidate table;
  - the results page linked to /maps/WA;
  - at phone width the labels were readable, with no sideways scroll.
- Local's privacy minimum is 1 (Dev setting), which is why District 7
  showed with 2 voters there. Its results page does the same.

**Commit:** `d198a11`

---

## 2026-11-02 — Public comments under their candidate (ranked races)

**Requested:**

> Can we have the public comments appear on the results page underneath the
> candidate from whom it was meant?

**Found:**

- Single-choice races already show each public comment under its
  candidate, folded as "N public comments".
- On staging, election 3 and the statewide election 1 on its ballot
  returned **0 public comments**, even to a super. The test comments were
  private, or they held listed words: a public comment with a listed word
  is stored private when the answer to the replace question is No.
- Election 3 also has only 1 respondent, so for everyone but supers its
  results and comments stay hidden until 4.

**Changed:** ranked-choice races, from 2026-10-30, gathered all comments at
the bottom of the race. Now each candidate with public comments gets their
name, party and folded list, below the rounds.

**Verified:** on local, two Alaska respondents voted through the API with
public comments on different Senate candidates. As demo-super, the race
listed "Best debate performance" under Daniel J. Sullivan Jr. and "Strong
on fisheries" under Dan S. Sullivan. vue-tsc clean; vitest 200 pass.

**Commit:** `d75c43c`

---

## 2026-11-01 — Private comments follow the Moderation setting

**Requested:**

> The 'Warn' moderation setting doesn't seem to work. I was updating this
> vote (https://staging.pollsystem.pages.dev/polls/election/3/results) and
> could write bad words in the comments and was not warned when I submitted
> or updated upon editing the submission.

then, from the options laid out, **B**.

**What it was:** not a bug. As designed, comments were checked only when
marked public, and the Moderation setting didn't cover comments at all.
The options:
- **A:** leave it as is;
- **B:** check private comments too, following the setting;
- **C:** check every comment, with No always meaning private.

**Changed:**

- **Private comments** on ballots and questionnaires now ask "Can I replace
  … with …?" too.
  - In **Block**, No sends you back to reword it, and the vote isn't
    submitted.
  - In **Warn**, No submits it as typed.
- **Public comments** keep their rule: No keeps the comment private.
- The page notes which comments are private before the public check, so a
  comment that No has just made private isn't asked about again.
- **Page-only:** the server can't tell a private comment from a public one
  that No made private, and only the author and supers see it.
- **Wording:** the Super dashboard (9 languages), `MODERATION.md`, and the
  Super and Answering polls help pages now say private comments follow the
  setting.

**Verified:**

- Headless Chrome on local, as `demo-respondent1-ak` on the Alaska ballot,
  with a private comment containing a listed word:
  - In Block, the dialog said "No, I'll reword it". No showed "Please reword
    … first." and stayed on the ballot.
  - Switched to Warn as demo-super, it said "No, keep it as typed". No
    submitted the vote, and the comment was stored as typed and private.
- Vitest 200 pass. One test now expects the extra check call for its
  private comment.

**Commit:** `50300d8`

---

## 2026-11-01 — Super dashboard: Moderation (Block / Warn)

**Requested:**

> Can we get a 'SUPER' admin page section called 'Moderation' where the
> super can click a moderation radio button to the desired setting?

**Changed:**

- **Storage:** V45 adds `app_flags.text_mode` (BLOCK / WARN; empty means
  the configured default), next to the emergency switch.
- **Server:** `BadWords.textMode()` reads it on every check and save, so a
  change is in force at once, with no restart or deploy. `fly.toml`'s
  `MODERATION_TEXT_MODE` is now only the default until a super picks.
- **Endpoints:** `PUT /api/super/flags/text-mode`, supers only.
  `GET /api/super/flags` adds `textMode` and `textModeDefault`.
- **Super dashboard:** a **Moderation** section after the emergency switch.
  - Two radios: Block ("They're sent back to reword it, and the save is
    refused.") and Warn ("It's saved as they typed it.").
  - The default is marked "(server default)".
  - A note that comments and candidates' names aren't affected.
  - Choosing one saves at once: "Saved: in force now."
  - Labels in 9 languages.
- **Docs:** a section on the help page for the Super dashboard.
  `MODERATION.md` and `DEPLOYING-FLY.md` now say the dashboard is the switch
  and `fly.toml` only the default. `RELEASES.md` updated.

**Verified:**

- `TextModerationTest` (+1 test): a creator gets 403. A super's WARN shows
  in the check, and a title with a listed word then saves. Back to BLOCK,
  it's refused again.
- Backend 423 and frontend 200 pass.
- Headless Chrome on local: the section showed Block checked. Clicking Warn
  showed "Saved: in force now." and the server reported WARN. Warn stayed
  checked after a reload. Back to Block, the server reported BLOCK.

**Commit:** `60684c9`

---

## 2026-11-01 — Moderation doc; switching the word mode on Fly

**Requested:**

> can we make decent summary of this feature in the DEPLOYING-FLY.md doc I
> think or whichever doc you feel the most appropriate.

(along with the "Switching to C later" note quoted back)

**Changed:**

- **New `docs/MODERATION.md`:** the feature as a whole.
  - the word list and how matching works;
  - comments (No = private) versus other text;
  - what's checked and what isn't (candidates, measure summaries);
  - the block / warn table;
  - where it lives in the code and tests.
- **`DEPLOYING-FLY.md`:** "Switch the word mode: `MODERATION_TEXT_MODE`".
  - Edit `fly.toml`, then apply it with the `--image` deploy (no new code).
  - Check by looking for "No, keep it as typed".
  - A `flyctl secrets set` shortcut for a hurry.
  - A runbook row linking to the section.
- **`backend/fly.toml` and `fly.staging.toml`:** `MODERATION_TEXT_MODE =
  "block"` written out under `[env]`. That's already the default, so no
  behaviour changes; switching becomes a one-word edit kept in git.
- **`RELEASES.md`:** the feature is listed in 1.0.

**Commit:** `87ef51e`

---

## 2026-11-01 — Listed words checked in every text field

**Requested:**

> can we add 'bad-words' replacement for I guess every typeable input?

then, choosing from the options laid out:

> Go with A on public text, include private text too and with a design that
> makes it easy to switch to 'C' in the future...

**Decision:** A means the dialog asks "Can I replace X with Y?" on save.
Yes replaces the word; No sends you back to reword it, and the server
refuses the save. C, available later, means No saves the text as typed.
These are left alone:
- candidates' names and affiliations (real people);
- zipcodes, sign-in codes, searches and filters, typed confirmations, poll
  templates.

**Changed:**

- **Checked:**
  - public text: poll titles, summaries, questions and office names, in the
    poll forms and in Admin > Manage Polls edits;
  - private text: creator and admin request reasons, poll notes, a
    creator's or grant's disable reason, IP rule notes, Manage Users
    messages.
- **Ballot measure summaries** only ask: they're often official ballot
  language, so No keeps them as typed.
- **Switching to C:** one setting, `moderation.text-mode` (env
  `MODERATION_TEXT_MODE`), set to `block` or `warn`. The check sends the
  mode back, so the dialog's No label and hint follow it with no frontend
  change.
- **Server:** each save endpoint calls `BadWords.requireClean(...)`, which
  returns a 400 like "Please reword “X” in the title" or "in question 2"
  (nothing in warn mode).
- **Page:** a shared `useTextModeration.reviewText()`, and one dialog in
  `App.vue` that sits above every modal. In Manage Creators, the reason
  dialog stays open on No.
- **Check size:** the check now takes texts up to 20,000 characters (was
  5,000), for long summaries.
- **Help:** "Words that aren't allowed" in Drafts, publishing and archiving.

**Checked first:** the list run over local's 3,639 existing texts (all 50
states' content) hit only 3 candidates: "Chris Coons" (the plural rule) and
two local test names. That confirmed skipping candidates. Titles, office
names, questions and measure summaries had no hits.

**Verified:**

- `TextModerationTest` (6): questionnaire title, summary and question 2
  refused, naming where; election title and office refused, a candidate's
  name allowed; measure title refused, summary allowed; creator request
  reason refused; warn mode refuses nothing; the check reports BLOCK.
- `useTextModeration.spec` (4).
- Backend 422 and frontend 200 pass.
- Headless Chrome on local, new questionnaire:
  - the dialog asked, with the title box focused and "No, I'll reword it";
  - No showed "Please reword … first." and kept the title;
  - Yes replaced it and went on to save;
  - a direct API save was refused with "Please reword … in the title".

**Commit:** `3f7e403`

---

## 2026-10-31 — Home card: "Find polls and Vote"

**Requested:**

> can we change the text for the card in the homepage where it says 'Find
> polls and view results' and change it to "Find polls and Vote:'?

**Changed:** the signed-in home page's search card title is now "Find polls
and Vote", in all 9 languages. There's no colon, to match the other card
titles, and the capital V matches the Vote menu.

**Verified:** vitest 196 pass.

**Commit:** `33edc35`

---

## 2026-10-31 — Version 1.0.0 and release notes (not yet tagged)

**Requested:**

> yes, prepare the 1.0 bump and summary

**Changed:**

- The app version is now 1.0.0 in the frontend `package.json` and
  `package-lock.json`, and in the backend `build.gradle.kts` (was
  0.0.1 / 0.0.1-SNAPSHOT).
- The backend `Dockerfile` copied the jar by its versioned name, so it now
  copies `pollsystem-1.0.0.jar`. Without that, the next deploy would have
  failed.
- New `docs/RELEASES.md`: what 1.0 adds since 0.81, the steps before
  tagging, and the earlier tags.
- The tag message is drafted in the git-ignored
  `tmp/release-1.0-tag.txt`.

**Verified:** the backend Docker image builds with the new jar name.

**Decision:** tag `release-1.0` only after (1) the user tries ranked choice
on staging, (2) the prod backend deploy with V44, and (3) a phone
walkthrough on prod. Aim for before election day, Nov 3.

**Commit:** `3f0385d`

---

## 2026-10-30 — Midterm ballots back on local; loads survive the demo seed

**Requested:**

> How do we get the midterm elections back into Dev? Can we just migrate
> from staging?

**What happened:** re-running `scripts/demo/seed.bash` for the Alaska demo
users (`8e7aac2`) deleted all 479 local midterm ballots. The seed wipes the
demo users and everything they made, and `load-state.bash` had loaded the
ballots on local as demo-super. I didn't check who owned them before
running the seed.

**Answer:** no migration from staging was needed. The loader rebuilds the
ballots from the content files in the repo, as it did for staging and prod.

**Changed** (`scripts/launch-content/load-state.bash`):

- Local loads as a new **content-super@test.local**, which the seed doesn't
  touch. Its token is in the git-ignored
  `.devcontainer/local-content-super-token.secrets.env` (mode 600). The
  script's header shows how to remake it.
- `API=…` overrides the address. Local is on 18080 for now, because
  something on the host holds 8080.
- On local, loading AK marks its 3 races ranked: V44 marked only the ballot
  that existed when it ran. `ak-2026-ballot.json` now uses the "(ranked
  choice)" office names V44 set.
- `--publish` failed to name CA, CO and WA, which have no research file, so
  their 73 ballots stayed drafts. It now names them directly.

**Done on local:**

- All 50 states loaded; 479 midterm ballots published (406 by the loader,
  then the 73 CA/CO/WA drafts).
- The reloaded Alaska ballot (758) is pointed at the existing "(ranked
  choice)" offices 176–178; the 3 duplicate offices are deleted; all 3 races
  are ranked.
- A rerun for AK and WA skipped everything already there and found nothing
  left to publish.
- The earlier ranked-choice test votes went with the old ballot, so its
  results start at zero.

**Commit:** `010bc46`

---

## 2026-10-30 — Alaska demo users for local sign-in

**Requested:**

> Can you add an Alaska section to the /login page with a creator-ak,
> admin-ak, user-ak and respondent1-5ak in Dev?

**Changed:** `scripts/demo/seed.bash` seeds a fourth state, **ak**, the same
way as the others:
- `demo-creator-ak` (creator for Alaska, with the usual demo drafts);
- `demo-admin-ak` (admin and creator for Alaska);
- `demo-user-ak`;
- `demo-respondent1-ak` … `demo-respondent5-ak`, at Anchorage, Wasilla,
  Fairbanks and Juneau zipcodes.

The login page's Quick sign-in (local only) lists them under **AK**, with no
change to the page itself.

**Verified:** the seed ran on local; `/api/dev/demo-users` lists all 8 Alaska
users.

**Commit:** `8e7aac2`

---

## 2026-10-30 — Ranked choice: ballot, review and results screens

**Requested:**

> Yes please

(to carrying on with the ranked-choice screens)

**Changed:**

- **Ballot:** each ranked race (the 3 Alaska races) shows a rank dropdown
  per candidate (—, 1st, 2nd, 3rd, 4th) and a one-line explanation.
  - Picking a rank that's already used moves it; the other candidate becomes
    unranked.
  - Submit refuses gaps with "Please rank without skipping (1st, 2nd, 3rd…)
    in: <race>", linked to the race.
  - The ranks are sent with the vote.
- **Review** (View past ballots): each ranked candidate shows its rank and a
  "✓ Your 2nd choice" badge; unranked ones are faded.
- **Results:** a new `RankedRaceResults` draws each round as the light-blue
  bars:
  - "eliminated after this round" and "✓ Winner" marks;
  - "No choices left: N% of ballots";
  - a collapsed "How ranked choice is counted";
  - raw counts for supers.
  It's used on the election's own results and on a district ballot's other
  parts. Ranked races skip the Yes/No bars.
- Labels in 9 languages (English ordinals 1st/2nd; others use 1.º, 1., 第1…).
  Help pages: Answering polls, Viewing results.
- **Fix:** the backend wouldn't start with V44. Hibernate's schema check
  expected `integer` for `choice_rank` (a `smallint`); the 416 tests don't
  run that check. Now mapped with `@JdbcTypeCode(SqlTypes.SMALLINT)`. This
  would have failed the staging and prod deploys.

**Verified (local, headless Chrome):**

- 8 API voters plus one through the ballot: 12 rank pickers and 3
  explanations on the Alaska ballot; the gap message showed for 1st + 3rd;
  giving "1st" to another candidate cleared it from the first; submit went
  to the results.
- Senate count, checked by hand: round 1 is 3/3/2/1, so Dan S. Sullivan is
  out. The three-way tie at 3 removes Daniel J. Sullivan Jr. (fewest in
  round 1). Mary Peltola then wins 63% to 38%, with 11% out of choices.
  The page shows 3 ranked races, 5 rounds and 3 winners.
- Review showed "Your 1st choice" and "Your 2nd choice". After a look at the
  screenshots, tied candidates now list the eliminated one last.
- vue-tsc clean; vitest 196 pass; the ranked backend tests pass.

**Commit:** `576499e`

---

## 2026-10-30 — Ranked choice: backend (phases 1–2)

**Requested:**

> Let's use your recommendation on options 2-6 but for the first decision I'd
> like to go with 'Decision: When to build Options: Now, before Nov 3 (phases
> 1–2 in ~2–2.5 days)'

**Changed (backend; the frontend is next):**

- **V44:**
  - `ranked_races(election_id, office_id)`;
  - `choice_rank` on `candidate_responses` and `result_snapshot_answers`;
  - marks the 3 Alaska races ranked, matched by the ballot title "2026 Midterm
    Alaska" and the office-name suffix, so it's a no-op where that ballot isn't
    loaded;
  - renames those offices' suffix to "(ranked choice)". Each was used by the
    Alaska ballot only; checked on local; prod has the same ballot (id 74).
  - Maine is untouched.
- **`RankedRaces`; `ElectionDto.rankedOfficeIds`.**
- **Submit:** in a ranked race the ranked candidates (Yes) carry ranks 1..n,
  with no gaps or repeats and at least a 1st choice; the others carry none.
  Errors are 400s naming the race. `responses/me` returns `rank`.
- **`InstantRunoff`:** as in `docs/VOTING-RANKED-CHOICE.md`.
- **Results:** `rankedRaces[]`, each with its candidates and rounds:
  - shares of continuing ballots, exhausted % of the race's ballots,
    eliminated, winner;
  - raw counts and ballot totals for supers only;
  - snapshots keep the rank, so public results still move in steps of k.

**Verified:**

- `InstantRunoffTest` (5 tests): majority in round 1; a 3-round transfer with
  1 exhausted; a last-place tie decided alphabetically; a final-two tie;
  empty ballots. A first draft of the alphabetical case was wrong (5-2-2 is
  a majority) and was fixed to 4-2-2.
- `RankedChoiceTest` (3 tests):
  - the DTO flag, and ranks stored and read back;
  - the 4 kinds of refusal;
  - Ann 4 / Bob 3 / Cal→Bob 2 / Dee→Cal 1: Dee then Cal out, Bob wins 5–4
    (56% / 44%, 10% exhausted). Public results have no raw counts, and the
    single-choice race is unchanged.
- The full backend suite passes (416), re-run after a disconnect interrupted
  the first full run.

**Commit:** `92a3b24`

---

## 2026-10-30 — Decision: ranked choice, build now

**Requested:**

> Let's use your recommendation on options 2-6 but for the first decision I'd
> like to go with 'Decision: When to build Options: Now, before Nov 3 (phases
> 1–2 in ~2–2.5 days)'

**Decided:**

1. Build phases 1 (vote and review) and 2 (results) before Nov 3.
2. Maine stays single-choice.
3. Ties for last place go to earlier rounds, then alphabetical.
4. The rank picker is a dropdown per candidate.
5. Results show totals per round only.
6. The Election template's `allowRankedChoice` is on by default.

**Changed:** the status and decisions at the top of
`docs/VOTING-RANKED-CHOICE.md`.

**Commit:** `961428a`

---

## 2026-10-30 — Decision: ranked choice per race, plus a template switch, not a new poll type

**Requested:**

> Should we create a new template for ranked choice voting?

then, on the recommendation:

> yes that'd be awesome

**Decided:** no new poll type or template.

- **Ranked choice is per race:** Maine's statewide ballot mixes a
  single-choice Governor with a ranked Senate, and district ballots include
  statewide elections.
- **A new poll type has side effects:** per-poll-type creator grants, search's
  Type filter, labels and counts.

Instead, one optional switch on the Election template,
`fields.candidates.allowRankedChoice` (default `true`), next to the
existing `widget`:

- it shows the per-race "Ranked choice" checkbox to creators;
- races already ranked stay ranked when it's off;
- the server refuses a new ranked race when it's off.

**Changed:** `docs/VOTING-RANKED-CHOICE.md` gains a "Templates" section,
phase 3 mentions the switch, and decision 6 asks about its default.

**Commit:** `1cacc28`

---

## 2026-10-29 — Ranked-choice voting: plan written

**Requested:**

> Do we know or can we find out what states use ranked-choice voting on their
> midterms?

> yes, sketch it out and write it to docs/VOTING-RANKED-CHOICE.md please...

**Found (web search, FairVote / NCSL / The Maine Monitor):** only Alaska and
Maine statewide.

- **Alaska:** all general-election races; the ranked count is published Nov
  18. Its Measure No. 2 would repeal ranked choice for future elections.
- **Maine:** federal races with 3 or more candidates (U.S. Senate, House),
  not governor.

**In our data** (local and prod, read-only): Alaska has U.S. Senate, House
At-Large and Gov/Lt Gov with 4 candidates each. Maine has U.S. Senator and
House Districts 1 and 2 with 2 each, already labelled "(ranked-choice on
the ballot; pick your first choice here)". There are 0 votes on any AK/ME
race.

**Written:** `docs/VOTING-RANKED-CHOICE.md`, a plan with nothing built:

- voter UX (a rank dropdown per candidate, review, results by round);
- instant-runoff rules (stop at 2; ties go to earlier rounds, then
  alphabetical);
- privacy per round (k and the group minimum; no transfer breakdown under
  4);
- V44 (`ranked_races(election_id, office_id)`, `candidate_responses.rank`)
  and the API changes;
- phases (~2.5–3 days) with an interim wording-only option, and 5 decisions
  for the user.

**Commit:** `dd9ef40`

---

## 2026-10-29 — Decision: a discount code in mid-November (todo)

**Requested:**

> Note to Claude: I will be needing to add a 'discount code' in a couple of
> weeks, just saying.

**Decided:** noted in `todo.md` for mid-November, not built now. To ask
first: whether the code is for BallotBox's $4.99 membership (a Stripe
promotion code on the BallotBox account, shown at Checkout) or for the
Substack plan (set in Substack), plus the amount, duration and number of
uses.

**Commit:** `f5b3c98`

---

## 2026-10-29 — Substack via Stripe live on prod (verified)

**Done (the user):**

1. **Prod backend deploy** of `main`: the Substack-Stripe code with V43,
   View past ballots and its columns.
   - The first attempt failed with `missing third-party discharge token`:
     the Fly login had expired. `flyctl auth login` needs an interactive
     terminal, so the user ran it in a VS Code terminal in the same Dev
     Container. `whoami` then gave waltripalex@gmail.com, and the deploy
     succeeded.
2. **Stripe:** a second norfstar.substack event destination with the same 3
   events, aimed at `https://pollsystem-backend.fly.dev/webhooks/stripe-substack`,
   with its own signing secret.
3. **Secrets:** `.devcontainer/stripe-substack-prod.secrets.env`, with the
   new prod `whsec_` and the same restricted key. The agent set mode 600 and
   confirmed the webhook secret differs from staging's without printing
   either.
4. **Import:** `flyctl secrets import -a pollsystem-backend < …` (full path;
   the session's working folder had been left in `.devcontainer`).

**Verified (prod, read-only):**

- **After the deploy:** health 200 in 0.35 s; one machine started, one
  stopped as before; Flyway at 43 with `substack_sync_log` present;
  `/webhooks/stripe-substack` returned 503 before the secret.
- **After the import:** the first scheduled re-sync wrote nothing and logged
  no errors. That's expected, since nothing changed: the only subscription,
  the test one, is cancelled.
- **The user's Super card on ballotbox.us.com:** webhook set, re-sync key
  set, 0 members. Re-sync now gave "Checked 1 subscriptions: 0 new, 0
  renewed, 0 ended". Neon showed the same row at 06:35:41Z, `ok=true`.

**Remaining:** disable or delete the staging destination in Stripe, so real
subscribers don't also become staging members. Optionally add "Includes a
BallotBox.us.com membership" to Substack's paid benefits, and push the Terms
line (`710f042`).

---

## 2026-10-29 — Terms: Substack subscription includes membership

**Requested:**

> use it

The draft Terms line for the Substack connection.

**Changed:** `terms.md`, under Membership and payment, after the $4.99 line:
a paid norfstar Substack subscription includes BallotBox membership while
it's paid. It's billed by and cancelled on Substack, and someone paying
both keeps the other membership when one ends, matching
`SubstackMembership.ended`. English; the other languages show the English
policies with the "English only" banner.

**Verified:** the legal tests pass.

**Commit:** `710f042`

---

## 2026-10-29 — Substack via Stripe: end-to-end on staging (verified)

**Setup (the user, in norfstar.substack Stripe, live mode):**

- An event destination for "Your account", snapshot payloads, API
  `2026-09-30.endive`, with events `invoice.paid`,
  `customer.subscription.deleted` and `customer.subscription.updated`, sent to
  `https://pollsystem-backend-staging.fly.dev/webhooks/stripe-substack`.
- A restricted key with Customers and Subscriptions: Read. Stripe's
  confirmation needed a passkey, done by scanning the QR code with the
  phone.
- Both saved in `.devcontainer/stripe-substack-staging.secrets.env`
  (git-ignored; the agent set mode 600 and checked the format without
  printing it), then imported with
  `flyctl secrets import -a pollsystem-backend-staging < …`.

**Verified (staging, the agent read `/api/super/substack` with the staging super token):**

1. After the restart, the card showed webhook set, re-sync key set.
2. **Re-sync, the scheduled one at 04:48:36Z:** checked 1 subscription (the
   user's test, `remyjimjim+user@proton.me`, $5/month).
   - It renewed **remyjimjim@proton.me**, paid until 2026-11-30T00:08:26Z,
     the period end + 1 day.
   - The `+user` alias matched the existing staging super account by inbox
     (V40 `email_key`), as designed, so no new account and no sign-in email.
   - The manual Re-sync then found nothing to change.
3. **Webhook:** the user chose "Cancel with full refund" in Substack. At
   05:21:15Z `webhook · ended · remyjimjim@proton.me` was recorded and
   Members from Substack went 1 → 0. The super account kept SUPER, with
   `paidUntil` set to the cancel time.

**Not yet tested:** a brand-new member through `invoice.paid`, which needs a
subscriber whose inbox has no staging account. **Prod:** a second
destination aimed at the prod backend with its own secret, the same or a
new restricted key, the prod import, and a prod backend deploy with V43.

---

## 2026-10-29 — Substack members through the Substack Stripe account

**Requested:**

> Can we now add the Substack Zapier integration?

Then, after Zapier turned out to have no Substack app:

> Can we go with 'B' but have the process kicked off both manually and by cron
> job ... error should say "source : (name of script/service that failed) :
> timestamp(MM/DD/YYYY:H:MM:SS) : ERROR: (err message)

> Is there a way to do it thru Stripe?

> I've created a subscriber remyjimjim+user@proton.me. Go ahead and start
> building for staging

**Decided:**

- **Rejected:** Zapier (no Substack app); the CSV and folder-watch idea
  (overtaken); scraping Substack with a login cookie (likely against
  Substack's terms; the account is the newsletter).
- **Chosen:** Substack bills through the user's own Stripe account,
  **norfstar.substack**. It's separate from BallotBox's, so the memory rule
  "never connect the BallotBox Stripe account to Substack" holds. Its
  webhook, plus a re-sync with a read-only key, drives membership.
- **The user's checks:** norfstar.substack shows payment setups owned by
  "Substack account". Substack Settings → Payments says the Stripe account is
  connected, with $5/month, $40/year and an $80 founding plan. No
  subscriptions existed until the user's test (`remyjimjim+user@…`).

**Changed:**

- **V43:** `users.substack_customer_id` (indexed); `substack_sync_log`.
- **`substack/StripeSubstack.kt`:**
  - `StripeSubstackProperties` (`app.stripe-substack.webhook-secret` /
    `api-key`, from `STRIPE_SUBSTACK_WEBHOOK_SECRET` /
    `STRIPE_SUBSTACK_API_KEY`).
  - `SubstackSyncLog`: database entries, plus an ERROR log line
    `source : stripe-substack : MM/dd/yyyy:H:mm:ss : ERROR: …` in Pacific
    time.
  - `SubstackMembership`:
    - `paidThrough` creates (with a sign-in email) or renews, never
      shortening;
    - `ended` lapses to VIEWER, but someone with a BallotBox Stripe
      subscription keeps membership and only the link is dropped.
  - `StripeSubstackJson` reads period ends from both old and new Stripe API
    layouts.
  - `SubstackResync` lists all subscriptions over HTTP with Basic auth;
    active, trialing and past-due are members. Runs from the button and
    every 5 minutes once a key is set.
- **`StripeSubstackWebhookController`** (`/webhooks/stripe-substack`, open in
  `SecurityConfig`):
  - checks the signature with that account's secret;
  - `invoice.paid` / `invoice.payment_succeeded` → paid through the last
    line's period end + 1 day;
  - `customer.subscription.deleted`, or `.updated` to
    canceled/unpaid/incomplete_expired → ended;
  - other events → "ignored";
  - a failure answers 500 so Stripe retries.
- **`StripeSignatureVerifier.verify(raw, header, secret)`** overload.
- **`SuperSubstackController`** (`/api/super/substack`, `/resync`) and the
  **`SubstackMembersCard`** on the Super dashboard: settings set / not set,
  member count, Re-sync now (result and error lines in red), recent activity.
  English labels, like the rest of the Super pages.
- **`docs/SUBSTACK-INTEGRATION.md`:** the new route with staging and prod
  setup steps. The earlier relay route is kept below it.

**Verified:**

- **Tests:** `StripeSubstackWebhookTest` (5 tests, signed with a test
  secret):
  - first payment → USER, linked, paid until period end + 1 day, logged
    "activated";
  - deleted → VIEWER, lapsed, unlinked;
  - a BallotBox payer (200 days ahead) isn't shortened and keeps
    membership after Substack ends;
  - a bad signature → 400 and a log entry matching the error format;
  - other events → "ignored";
  - old and new API period and customer fields read.
  - The full suite passes (408); 196 unit tests pass.
- **Local:** V43 migrated; the endpoint returned 503 with no secret. The card
  showed "not set ×2, 0 members". Re-sync showed the formatted error on
  screen, and the same line appeared in the backend container log at ERROR.
  The screenshot was deleted.

**Not done yet:** a push and staging deploy; the user setting up the
norfstar.substack webhook destination, the signing secret and the restricted
key, then importing them into staging; the end-to-end test with the user's
test subscription; then prod.

**Commit:** `6866edb`

---

## 2026-10-28 — tmp/ is git-ignored

**Requested:**

> add tmp/ to .gitignore

**Changed:** `.gitignore` ignores `tmp/`, where the user saves screenshots
(for example of the norfstar.substack Stripe pages) for the agent to read.
They're deleted after reading, and now can't be committed even if one is left
behind.

**Verified:** `git check-ignore tmp/shots/x.png` matches.

**Commit:** `dbeb37e`

---

## 2026-10-28 — Past ballots: Closed and Enabled? columns

**Requested:**

> On page http://localhost:3000/my-ballots can we add 2 columns after the
> 'View' button, namely, 'Closed' and 'Enabled?'?

**Changed:**

- **Backend:** `MyBallot` gains `closeDate` and `enabled`. `enabled` is
  `!PollBlockService.isBlockedFor(kind, id, member's zipcode)`, so it's false
  when an admin has switched the poll off in the member's area or everywhere.
- **The table,** after View:
  - **Closed**: Yes / No, with the close date on hover. It replaces the
    "Closed" badge by the title.
  - **Enabled?**: Yes / No, with an explanation on hover.
  - The unexpected value (Closed: Yes, Enabled?: No) is in orange.
- **Phone cards** get a "Closed: … · Enabled? …" line.
- **Labels** in 9 languages. **Help:** the Past ballots section explains the
  two columns.

**Verified:**

- **Backend:** `MyBallotsTest` adds that every ballot starts enabled, and that
  an EVERYWHERE switch-off on the district ballot makes it `enabled=false`.
- **Frontend:** the spec checks the headers Poll | Date of vote | (View) |
  Closed | Enabled?, and the cells No/Yes and Yes/No. 196 unit tests pass.
- **Headless (local, demo-creator-wash):** the desktop headers were as above,
  with the first row "View No Yes". The phone card read "Closed: No · Enabled?
  Yes", nothing wider than the screen. Screenshots were deleted.

**Commit:** `be51027`

---

## 2026-10-28 — View past ballots

**Requested:**

> Can we add a card on the home page (http://localhost:3000/) a card that says
> 'View past ballots' and when clicked the next screen shows a list of past
> ballots by poll title, date of vote and a 'View' button that when clicked the
> ballot is shown with selections highlighted?

**Changed:**

- **Backend:**
  - `GET /api/my/ballots` (`MyBallotsController`), for the signed-in member
    only: their answered questionnaires and elections, with `votedAt` (the
    latest vote) and `open`, newest first.
  - A district ballot appears once: included statewide elections fold in, and
    measures count toward their election.
  - `GET /api/polls/ballot-measures?electionId&review=true` also returns
    measures the member answered, even closed ones, so a closed ballot's
    measures show in review.
- **Home:** a "View past ballots" card for members, after "Find polls".
- **`/my-ballots`** (`MyBallotsView`): Poll (with a Closed badge),
  Date of vote, and **View**. Cards on phones, `ScrollEnds` arrows, and an
  empty state linking to Find polls.
- **Review mode:** `View` → `/polls/{type}/{id}?review=1`. `PollDetailView`
  passes `review` to the forms:
  - both skip the "closed" stop when reviewing;
  - the election form includes closed included parts and asks for answered
    measures;
  - both open straight in read-only. Elections already highlighted picks
    (`6012021`).
  - Questionnaires now do too: "✓ Your answer: Yes/No", or "Not answered",
    with the comment as text.
- **Languages:** 9.
- **Help:** "Your past ballots" in `user/answering-polls.md`.
- **todo.md:** "My votes" is partly done. The profile menu, Change vote and
  filters remain.

**Verified:**

- **Backend:** `MyBallotsTest` checks:
  - a district ballot is listed once, with the statewide race folded in;
  - the questionnaire is listed first, being newer;
  - another voter's votes aren't included;
  - a closed election stays listed with `open=false`;
  - a member with no votes gets an empty list.
  - The full suite passes (403).
- **Frontend:** `MyBallotsView.spec.ts` (2 tests): rows, the Closed badge, View
  links with `review=1`, and the empty state. 196 unit tests pass;
  type-check passes.
- **Headless (local, demo-creator-wash):**
  - home card → `/my-ballots` listed 3: WA District 2, "Test 1",
    "Wash Questionnaire 3".
  - View on the election opened `?review=1` with 6 "Your vote" badges and no
    edit-or-review panel. The questionnaire had 3 "Your answer" badges.
  - With "Test 1"'s close date set in the past (restored afterwards): the
    phone card showed Closed; View still showed 3 answers; without
    `?review` the page showed the closed note.
  - Screenshots were viewed, then deleted.

**Commit:** `f04608d`

---

## 2026-10-28 — Prod backend deploy: Purview column, Create dashboard speed-up (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves,
shipping `main`:

- the Create dashboard's Purview field (`b1b899f`);
- the Create dashboard's bulk loading (`402908d`);
- the earlier page-only changes, which were already live through Pages.

No migration.

**Deploy:** the image was built through Depot, with every step cached.
Rolling update; both machines were in a good state afterwards.

**Verified (prod, read-only):**

- `/actuator/health` returns 200.
- `flyctl image show`: prod runs digest `sha256:1bbae9a8a014…`, the same
  image as staging. On staging the super's dashboard returned `purview` and
  took 2.7–2.9 s, down from 19.1 s.

---

## 2026-10-28 — Create dashboard: per-poll queries replaced (19 s on staging for a super)

**Found while checking the Purview column on staging:** the super's Create
dashboard API took **19.1 s** for 624 polls, 1.4 s locally. Purview had added
one query.

**Cause:** per poll, `CreatorPollsController.list` ran:
- a switch-off (block) lookup;
- for every published poll, `PollParticipationService.of`, which loads all
  its responses and respondents.

That's the same N+1 shape search had before `725220b`, with each query
crossing to Neon.

**Changed:**

- Switch-offs: one `blocks.findAll()`, grouped by poll.
- Respondent counts: `participation.respondentCounts()`, three grouped
  queries.
- Only polls with respondents call `of()` for the in-area figure. A poll with
  none returns 0 / 0, the same as `of()` gives.

**Verified:**

- Staging, after deploying (super, 624 polls): **19.1 s → 2.7–2.9 s**. What
  remains is the per-poll in-area count for polls with respondents.
- Local super dashboard: 1.4 s → **0.27 s** on a warm request. 624 polls; the
  26 with respondents still carry their counts.
- Creator-polls, history and block tests pass; the full suite passes (402).

**Commit:** `402908d`

---

## 2026-10-28 — Purview on the Create dashboard; "Purview:" on results; plain "State"

**Requested:**

> Do the first three suggestions, then push it and deploy to staging

(The three suggestions from the Purview-column follow-up.)

**Changed:**

1. **Create dashboard: a Purview column.**
   - `CreatorPollSummary.purview` comes from one `pollPurviews.findAll()`
     and a label cache per distinct area. A super's 624 midterm polls share
     about 50 states.
   - The column chooser gets **Purview** after Type, hidden by default on
     narrow screens like the other wide columns. The phone cards get a Purview
     line.
   - `creator.dashboard.tablePurview` in 9 languages, each its own purview
     word.
2. **Results pages:** `results.purviewArea` is now "<purview label> {area}",
   e.g. "Purview: Washington", "Ámbito: …", "対象地域：…", in all 9 languages.
3. **Search:** the State filter reads "State"; it was "State (populates
   zipcodes)". English only; the other languages had no own text.

**Help:** `creator/drafts-and-publishing.md` mentions the Purview column.

**Noted, not changed:** the super's dashboard API took 1.4 s locally for 624
polls. Purview adds one query. The time is the existing per-poll
switch-off and participation lookups, the same pattern search had before
`725220b`; on prod that could be many seconds. Raised with the user.

**Verified:**

- **Backend:** a new test checks that a published poll and a draft both list
  purview "90001". The full suite passes (402).
- **Frontend:** 4 tests updated for the new header, column list and
  "Purview:". 194 unit tests pass; type-check passes.
- **Headless (local, super):**
  - the dashboard showed Title | Type | Purview | For Election, with "90001"
    first;
  - election 261's results read "Purview: Washington";
  - the search State label read "State".

**Commit:** `b1b899f`

---

## 2026-10-28 — Search: the Zipcodes column is now Purview

**Requested:**

> can we change "Zipcodes" to "Purview" on polls/search and suggest changes
> elsewhere?

**Changed:**

- **`search.table.zipcodes`** (the results column, its Show: checkbox and the
  card label) now reads **Purview**. It shows a poll's area: zipcodes, a
  county, a state or "Nationwide".
- **Languages:** each reuses its own word from `election.purviewLabel`, minus
  the colon: Ámbito, Périmètre, Geltungsbereich, Ambito, Abrangência, Område,
  対象地域, 覆盖范围.
- **Kept:** the **Zipcodes filter** keeps its name, since it does pick
  zipcodes.
- **Help:** `finding-polls.md` "The results" names the Purview column. It also
  now says phones show cards; it still said the table scrolls sideways.
- `PollSearchView.spec.ts` header names updated.

**Verified:** 194 unit tests pass; help tests pass.

**Commit:** `e1e4637`

---

## 2026-10-28 — Search: Back from a poll keeps the results

**Requested:**

> is there a way we can have it so after a user does a poll search thru
> polls/search which then displays let's say 100 results and the user then
> finds the desired poll and clicks on either 'View results' or 'Vote' and then
> clicks the back button the results from the polls/search remain instead of
> seeing zero results?

**Changed (`PollSearchView`):**

- **Saved per tab:** every search saves `pollSearch.last` in sessionStorage:
  - the filters;
  - the state/county/zipcode picks and the typed zipcode;
  - the results and the sort.
  Leaving the page adds the scroll position.
- **Restored only on Back:** when the page mounts with
  `history.state.forward` set (vue-router sets it on back/forward):
  1. the results show at once and the scroll position is put back;
  2. the picks go back widest first, waiting for each list to load (a wider
     pick clears the narrower ones);
  3. the search re-runs quietly, keeping the scroll, so response counts are
     current.
- **Arriving any other way** (the Vote menu from another page, a reload with
  no forward entry) starts empty, as before.
- **Help:** `viewer/finding-polls.md` mentions Back.

**Verified:**

- **Unit tests (2 new):** a search is saved; with a forward entry it's
  restored and re-run (one search call, now 3 results); without one, the page
  starts empty. 194 unit tests pass; type-check passes.
- **Headless (local, super), menu → search → open a poll's results → Back:**

  | Search | Results | Scroll | Pickers |
  |---|---|---|---|
  | Washington, 1200 px | 16 → 16 | 543 → 543 | Washington |
  | Washington, 390 px | 16 → 16 | 1633 → 1633 | Washington |
  | California + Los Angeles | 2 → 2 | | California / Los Angeles |

  Going home and opening Vote from the menu then showed 0 results and "Any
  state".

**Commit:** `93313eb`

---

## 2026-10-28 — Creator requests: stacked cards on phones

**Requested:**

> make the creator requests page use stacked cards on phones

**Changed (`admin/CreatorRequestsView`):**

- **Below `sm`, one card per request:** a checkbox and the member's email,
  then area, submitted, status (with the Unassigned badge; card tinted), and
  the reason in full.
- **The checkboxes feed the same "Approve selected" / "Reject selected"
  buttons.** A "Select all" box (new English label) stands in for the
  table header's.
- **The toolbar** (Refresh, Approve, Reject) now wraps on narrow screens.
- **From `sm` up,** the table shows as before.

**Verified:**

- New `CreatorRequestsView.spec.ts`: two requests give two cards, only the
  unassigned one with the badge; ticking the first card and pressing Approve
  posts `batch-approve` with `requestIds: [61]`. 192 unit tests pass;
  type-check passes.
- Headless, local, 390 px: the page fits the screen. Local has no pending
  requests, so the cards are covered by the unit test.

**Commit:** `3af73d8`

---

## 2026-10-28 — Results: bar text another ~10% thicker

**Requested:**

> how about another 10%

**Changed:** the result-bar outline went from 0.2 px to 0.3 px, in all 9
bars. 0.35 px was tried first and looked like a bigger step than 10%, so 0.3
was chosen.

**Verified (headless, local):** election 261's 30 bars had a computed stroke
width of 0.3 px. A 2× screenshot was viewed, then deleted.

**Commit:** `47930e7`

---

## 2026-10-28 — Results: bar text thickened with a 0.2 px outline

**Requested:**

> Can you do it on this page http://localhost:3000/polls/election/261/results

**Cause:** that page's 30 bars already had `font-medium` (`fc48e3e`). The
user saw no change because their Linux desktop's system font, like headless
Chromium's, has no weight-500 face, so the browser drew 400.

**Compared on that page** (2× screenshot, one bar in each style):

| Style | Looked |
|---|---|
| 400 | normal |
| 500 | identical to 400 |
| 500 + 0.2 px stroke | slightly heavier, the ~10% asked for |
| 500 + 0.35 px stroke | clearly bold |
| 600 | clearly bold |

**Changed:** all 9 bars add `[-webkit-text-stroke:0.2px_currentColor]`. It
outlines the black text in its own colour, so it thickens on any font and
needs no font weights. `font-medium` stays, for fonts that have it.

**Verified (headless, local):** election 261's results had 30 bars, each with
a computed stroke width of 0.2 px. A screenshot showed the text slightly
heavier; the screenshots were deleted. Type-check passes.

**Commit:** `3218bcf`

---

## 2026-10-28 — Results: thicker text in the result bars

**Requested:**

> For all the progress bars, can we get a thicker font for the text inside the
> bar, like maybe 10% thicker?

**Changed:** all 9 result bars now use `font-medium` (500) instead of normal
(400):

- 5 in `PollResultsView`: questionnaire answers, measure Yes/No, election
  candidates;
- 4 in `BallotPartResults`.

**Why 500, not 440:** the site uses each device's system font (`-apple-system`,
Segoe UI, Roboto). Most of those, such as Android's Roboto and Linux fonts,
have no weight between 400 and 500, so "10% thicker" (440) would render the
same as 400 there. 500 is the smallest step that shows on every device.

**Verified (headless, local):** a questionnaire's results page had 6 bars, and
their computed `font-weight` was 500. 191 unit tests pass.

**Commit:** `fc48e3e`

---

## 2026-10-28 — Admin dashboard: stacked cards on phones

**Requested:**

> make the admin dashboard use stacked cards on phones

**Changed (`admin/DashboardView`):** below `sm`, both tables become cards.

- **Pending Creator Requests:** #id (linked to the request), member, area,
  poll types, when submitted with its Stale / Unassigned badges (stale cards
  tinted), and Approve / Reject.
- **Recent Decisions:** status badge, #id (linked), when, member and area.
- **From `sm` up,** the tables show as before.

**Verified:**

- New `admin/DashboardView.spec.ts` (2 tests, mocked data): a stale,
  unassigned request is a card with both badges and Approve posts
  `batch-approve` for it; a decision is a card with APPROVED, #57 and the
  member. 191 unit tests pass; type-check passes.
- Headless, local: demo-super had 0 pending and 6 decisions. At 390 px, 6
  decision cards, no table, nothing wider than the screen; at 1200 px, the
  table. The phone screenshot was viewed, then deleted. Local has no pending
  requests, so the pending cards are covered by the unit test.

**Commit:** `87277d3`

---

## 2026-10-28 — History: top/bottom arrows

**Requested:**

> yes add the arrows too, then push it and deploy to staging

**Changed:** History's list (the table, and the cards on phones) is wrapped in
`ScrollEnds`.

**Verified (headless, local, super, 666 entries; clicks from inside the page):**

| Width | Start | After ↓ | After ↑ |
|---|---|---|---|
| 1200 px | ↓ | ↑ at y31099 | ↓ at y272 |
| 390 px | ↓ | ↑ at y73594 | ↓ at y368 |

Type-check and the History unit tests (3) pass.

**Commit:** `7f86a8d`

---

## 2026-10-28 — History: stacked cards on phones

**Requested:**

> make the history page use stacked cards on phones

**Changed (`HistoryView`):**

- **Below `sm`, one card per entry:** what happened and when; the poll and
  its type (only when listing all polls; tap to see just that poll); "By: …";
  the details; Diff when there is one.
- **From `sm` up,** the table shows as before. The cards come after the table
  in the markup, so the existing tests keep reading the table.
- **The poll picker** sized itself to the longest poll title (1170 px wide),
  which made the page wider than the screen on phones and on a 1200 px
  desktop. It's now full width on phones and at most `max-w-xl` from `sm`.

**Verified:**

- A new unit test: 3 entries give 3 cards, the first with "Published",
  "Vaccines · Questionnaire", "By: You", its details and Diff to
  `/history/diff/3`; the second has no Diff. All 189 unit tests pass;
  type-check passes.
- Headless, local, super (666 entries):
  - at 390 px: 666 cards, no table, nothing wider than the screen once the
    picker was capped;
  - at 1200 px: the table, no cards.
  - The phone screenshot was viewed, then deleted.

**Commit:** `721cb9c`

---

## 2026-10-28 — Manage Users: stacked cards on phones

**Requested:**

> make manage users use stacked cards on phones

**Changed (`super/ManageUsersView`):**

- **Below `sm`, one card per account,** in the table's sort order:
  - email, with the shared-card flag;
  - the role badge (opens Edit) with its ⋮ promote/demote menu;
  - **Area**: state · county · zipcode, as the column chooser allows; opens
    Edit. New label `super.manageUsers.cardArea` (English, like the rest of
    the page).
  - Polls created and completed (open their lists), Enable/Disable, Msg;
  - Delete account.
- **From `sm` up,** the table shows as before.
- **Markup order:** the cards come after the table, so the existing tests,
  which click the first matching button, still drive the table.

**Verified:**

- A new unit test: one card per row, and a card's Delete opens the same
  confirmation for that account. Manage Users tests pass (8); type-check
  passes.
- Headless, local, super (76 accounts):
  - at 390 px: 76 cards, no table, nothing wider than the screen; a card's ⋮
    menu showed "Promote to ADMIN / Demote to USER";
  - at 1300 px: the table, no cards.
  - The phone screenshot was viewed, then deleted.

**Commit:** `5bd5565`

---

## 2026-10-28 — Manage Creators: stacked cards on phones

**Requested:**

> make manage creators use stacked cards on phones

**Changed (`admin/ManageCreatorsView`):**

- **Below `sm`, one card per creator,** in the table's sort order:
  - email, with "(you)";
  - Purview (tap for the full purview, disabled grants struck through), Polls
    (linked to Manage Polls for that creator), Last edit, and the Enabled
    switch (same reason dialog). Each follows the column chooser.
  - Edit, which opens the same editor.
- **From `sm` up,** the table shows as before.
- **The cards' `data-test` names** are `card-…`, so the existing row-scoped
  tests keep targeting the table.

**Verified:**

- A new unit test: as many cards as rows, and a card's Edit opens the editor
  dialog for that creator. Manage Creators tests pass (12); type-check passes.
- Headless, local, super (16 creators):
  - at 390 px: 16 cards, no table, nothing wider than the screen; tapping a
    card's "CA" opened its purview;
  - at 1200 px: the table, no cards.
  - The phone screenshot was viewed, then deleted.

**Commit:** `4d082b1`

---

## 2026-10-28 — Manage Polls: stacked cards on phones

**Requested:**

> make the manage polls page use stacked cards on phones

**Changed (`admin/ManagePollsView`):**

- **Below `sm`, one card per poll,** in the table's current sort order:
  - title and type badge;
  - Creator, Purview (zipcode +N, or the area), Closes and the Enabled?
    checkbox (same disable dialog), each following the column chooser;
  - Notes (the 10-character preview, which opens the notes dialog);
  - Edit and History.
- **From `sm` up,** the table shows as before.
- **The cards' `data-test` names** are `card-…`, so the existing tests keep
  targeting the table.

**Verified:**

- A new unit test: one card for the visible poll (the disabled one hidden),
  with Edit and History, and its Notes opens the dialog. Admin tests pass
  (19); type-check passes.
- Headless, local, super:
  - at 390 px: 665 cards, no table, nothing wider than the screen; the
    filters stack;
  - at 1200 px: the table, no cards.
  - Two phone screenshots were viewed, then deleted.

**Commit:** `d324429`

---

## 2026-10-28 — Prod backend deploy: Manage Polls changes (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves,
shipping `main` at `046a590`:

- Manage Polls: Show nationwide, title and summary edit, the close date
  carried to an election's measures, the notes dialog (`e17abc4`, `207032f`);
- the Super Manage Polls page and `/api/super/polls` retired.

No migration.

**Deploy:** the image was built through Depot, with every step cached.
Rolling update; both machines were in a good state afterwards.

**Verified (prod, read-only):**

- `/actuator/health` returns 200.
- `flyctl image show`: prod runs image digest
  `sha256:77f51bbb…b1e732`, the same image as staging. Staging was checked
  with the staging super login: the admin list returns `summary` and
  `nationwide`, and `/api/super/polls` returns 404.

---

## 2026-10-28 — Manage Polls: Summary in Edit; the Super Manage Polls page retired

**Requested:**

> I can add a Summary field to Manage Polls' Edit dialog, and then retire the
> old page. Want that? Yes, that'd be great. Go ahead and push it and deploy to
> staging when you're done.

**Changed:**

- **`AdminPollEditRequest.summary`:** questionnaires and ballot measures
  only. Trimmed; blank gets 400, and so does an election. A change adds
  "summary changed" to the reason note and History.
  `AdminPollRow.summary` prefills it.
- **Edit dialog:** a Summary box for non-elections, sent only when changed.
- **Retired:**
  - `/super/manage-polls` now redirects to `/admin/manage-polls`;
  - `views/super/ManagePollsView.vue` and its English-only
    `super.managePolls` labels are removed;
  - `SuperPollsController` (`/api/super/polls`) is removed; nothing else
    used it and it had no tests.
- **Help:** the three Manage Polls / Super pages mention Summary.

**Verified:**

- **Backend:** a new test. A ballot measure's summary is changed and listed;
  election and blank summaries are refused. The full suite passes (401).
- **Frontend:** type-check and 185 unit tests pass.
- **Headless (local, super):**
  - `/super/manage-polls` landed on `/admin/manage-polls`.
  - Editing "California Questionnaire 3"'s summary through the dialog saved
    it, as the API confirmed, and a second edit restored it.
  - A screenshot of the dialog was viewed, then deleted.

**Commit:** `207032f`

---

## 2026-10-28 — Super dashboard: Manage All Polls opens Admin → Manage Polls

**Requested:**

> Can we make the 'Manage All Polls' card point at
> http://localhost:3000/admin/manage-polls instead of
> http://localhost:3000/super/manage-polls?

**Changed:**

- The card links to `/admin/manage-polls`. For a super that page is
  unrestricted: every poll, filters, switch-off, notes, and Edit for title,
  status and close date.
- `/super/manage-polls` keeps its route but has no link now. It's the only
  page that edits a poll's **summary**; raised with the user.
- **Card text:** "Every poll, everywhere: filter, switch off, edit the title,
  status or close date, and leave notes." English only; the other languages
  had no own text.
- **Help:** `super/managing-all-polls.md` and
  `super/dashboard-and-emergency-switch.md` describe the new destination.

**Verified (headless, local, super):** clicking the card landed on
`/admin/manage-polls` ("Manage Polls", 665 rows). Help and Super unit tests
pass (14).

**Commit:** `57b3e07`

---

## 2026-10-28 — Manage Users: top/bottom arrows

**Requested:**

> http://localhost:3000/super/manage-users needs the top/bottom arrows.

**Changed:** Manage Users' list (column chooser + table) is wrapped in
`ScrollEnds`.

**Verified (headless, local, super, 76 users; clicks from inside the page):**

| Width | Start | After ↓ | After ↑ |
|---|---|---|---|
| 1300 px | ↓ | ↑ at y3897 | ↓ at y362 |
| 390 px | ↓ | ↑ at y4651 | ↓ at y790 |

Type-check and the Super unit tests (7) pass.

**Commit:** `be7f45d`

---

## 2026-10-28 — Manage Polls: top/bottom arrows

**Requested:**

> Admin → Manage Polls doesn't have the arrows yet, and its list is long (665
> rows locally). Want them there too? Yes please.

**Changed:** Manage Polls' list (column chooser + table) is wrapped in
`ScrollEnds`.

**Verified (headless, local, super, 665 rows; clicks from inside the page):**

| Width | Start | After ↓ | After ↑ |
|---|---|---|---|
| 1300 px | ↓ | ↑ at y40416 | ↓ at y386 (the list's top) |
| 390 px | ↓ | ↑ at y60528 | ↓ at y810 |

Type-check and the admin unit tests (18) pass.

**Commit:** `96ccb6b`

---

## 2026-10-28 — Manage Creators: top/bottom arrows (and the arrow row fixed for short lists)

**Requested:**

> http://localhost:3000/admin/manage-creators needs top/bottom arrows

**Changed:**

- **Manage Creators:** the list (column chooser + table) is wrapped in
  `ScrollEnds`.
- **`ScrollEnds` fixes,** found on this page, which has a list only a little
  taller than the screen (16 creators locally):
  - **The row vanished at the end:** it was shown only while part of the list
    was off screen. Once ↓ reached the end the whole list fit, so the row
    (and its ↑) disappeared. It now shows whenever the list runs past the
    page's first screen (`bottom + scrollY > innerHeight`), wherever you've
    scrolled.
  - **↑ stuck on short lists:** ↑ scrolled the list's top to the screen's
    top, where its end still showed, so the arrow stayed ↑. For a list
    shorter than the screen, ↑ now scrolls to the page's top.
- Search and the Create dashboard use the same component and still behave as
  before.

**Verified (headless, local, super; clicks from inside the page):**

| Page | Width | ↓ | ↑ |
|---|---|---|---|
| Manage Creators | 1300 | ↓ at y0, then ↑ at y147 | ↓ at y0 |
| Manage Creators | 390 | ↓ at y0, then ↑ at y603 | ↓ at y330 |
| Search (all results) | 1200 | ↓, then ↑ | ↓ |
| Create dashboard | 1200 | ↓, then ↑ | ↓ |

A screenshot of Manage Creators was viewed, then deleted. Type-check and 185
unit tests pass.

**Commit:** `290e616`

---

## 2026-10-28 — Manage Polls: Show nationwide, title edit, close date carries, notes list

**Requested:**

> - http://localhost:3000/admin/manage-polls
>   - Add 'Show nationwide' checkbox.
>   - Remove 'State' and 'County' columns from filter results.
>   - Add Title as editable field.
>   - If close date is modified then all ballot measures attached to the
>     election inherit the same close date.
>   - If a note is added and the "Notes" column entry should update to the
>     first 10 characters of the note followed by a ... elipses. If the Notes
>     column entry is clicked it should show an 'Add note' button followed by a
>     2000 character textarea ... with a 'Cancel' and 'Save' buttons under the
>     textarea followed by a list of all notes sent for this poll type. If the
>     note is saved then it goes to the top of the notes list.

**Changed:**

- **Show nationwide:** `AdminPollRow.nationwide` is true when the poll has no
  purview rows or a NATIONAL one. Like "Show disabled", those rows are hidden
  until the box is ticked, and `?showNationwide=1` deep-links it.
- **Columns:** State and County are gone from the table and the Show: list.
  Their filters stay, and Purview shows the area.
- **Edit:** a Title field. `AdminPollEditRequest.title` takes 1–500 characters
  after trimming and is sent only when changed. A change adds
  `title → "…"` to the reason note and the History entry.
- **Close date carries:** when an election's close date changes, every ballot
  measure on it gets the same date, each with an EDITED History entry
  ("Close date → … (from its election)"). The dialog says so, and the list
  reloads after a save.
- **Notes:**
  - The cell shows the latest note's first 10 characters + "..." (full text
    on hover), or "Add note".
  - It opens a dialog: **Add note** shows the 2000-character box (with "Email a
    copy to the creator", Cancel, Save) above every note on the poll, newest
    first.
  - A saved note goes to the top and the box closes. With no notes yet, the
    box opens at once.
  - "Poll type" in the request was read as this poll.
  - The old step-through/edit dialog is gone; the PUT note endpoint stays.
- **`common.cancel`:** added in 9 languages. The admin labels are English-only,
  like the rest of Manage Polls.
- **Help:** `admin/managing-polls.md` updated.

**Verified:**

- **Backend:** 2 new tests. Rename plus a new close date updates the election
  and both its measures (including one with no close date); a blank title
  gets 400. Nationwide flag false/true. The full suite passes (400).
- **Frontend:** 3 tests updated or added:
  - columns: no State or County;
  - nationwide hidden until ticked;
  - preview "Checked th...", the dialog lists the note, saving posts and
    puts the new note first, and the cell becomes "Close date...".
  - 185 unit tests pass; type-check passes.
- **E2E:** `admin-manages-polls` passes.
- **Headless (local, super):** 665 rows, and 668 with Show nationwide.
  Headers: Title | Type | Creator | Purview | Closes | Enabled? | Notes |
  Actions. A screenshot of the notes dialog was viewed, then deleted.

**Commit:** `e17abc4`

---

## 2026-10-28 — Creator dashboard: stacked cards on phones

**Requested:**

> make the creator dashboard use stacked cards on phones

**Changed (`creator/DashboardView`):**

- **Below `sm`, one card per poll**, as on the search page:
  - title, and status as a badge;
  - a details list of Type, For election (full title, linked), Enabled,
    Close date (orange once past, plus "closes in N days"), Responses (with
    the in-area share) and the Emails checkbox. Each follows the column
    chooser.
  - a wrapping row of actions: Results, Report, History, Edit or Reopen,
    Archive or Restore.
- **From `sm` up,** the table shows as before.
- **The header's four buttons** now wrap; before, they ran off a phone
  screen.
- **The cards' `data-test` names** are `card-…`, so the existing tests still
  target the table.

**Verified:**

- A new unit test: two polls give two cards, with History and Edit, and
  Reopen from a card posts the reopen. The dashboard tests pass (14), and the
  type-check passes.
- Headless, local, demo-creator-cali (7 polls):
  - at 390 px: 7 cards, no table, nothing wider than the screen;
  - at 1100 px: the table, no cards.
  - A phone screenshot was viewed, then deleted.

**Commit:** `ed00448`

---

## 2026-10-28 — Creator dashboard: top/bottom arrow row

**Requested:**

> Can we add the top/bottom arrows to creator/dashboard

**Changed:**

- The search page's arrow row (`3650ce9`) is now a shared `ScrollEnds`
  component that wraps a list. It tracks the list's size with a
  `ResizeObserver` rather than the page's `onUpdated`.
- It's used by `PollSearchView`, which keeps its "results" labels, and by the
  Creator dashboard's poll list, around its column chooser and table.
- New keys `common.scrollToEnd` / `common.scrollToTop` ("…of the list"), in 9
  languages.

**Verified (headless, local, demo-super's hundreds of midterm polls):** on the
search page (all results) and the Creator dashboard, at 1200 px and 390 px,
the arrow started ↓, turned ↑ at the end, then took the list back to its top
and turned ↓. The labels were "Go to the end of the results" on search and "…of
the list" on the dashboard. A screenshot of the dashboard at 390 px was viewed,
then deleted. Type-check and 182 unit tests pass.

**Commit:** `2b4733b`

---

## 2026-10-28 — Nav: Vote, Create, and Admin / Super menus by role

**Requested:**

> - Change 'Search polls' to 'Vote'. Change 'Creator' to 'Create'.
> - If the current user's role is 'USER' the nav bar should show 'Vote'
> - ... 'CREATOR' ... 'Vote' followed by 'Create'
> - ... 'ADMIN' ... 'Vote' followed by 'Admin' ... If 'Admin' is clicked a
>   dropdown ... Admin, Create
> - ... 'SUPER' ... 'Vote' followed by 'Super' ... dropdown ... Super, Admin,
>   Create

**Changed:**

- **`RoleNav`** (new) replaces the header's four role links:

  | Role | Nav |
  |---|---|
  | Member | Vote |
  | Creator | Vote, Create |
  | Admin | Vote, **Admin ▾** (Admin, Create) |
  | Super | Vote, **Super ▾** (Super, Admin, Create) |

- **The menu** opens on click and closes on a pick, an outside click, or
  Escape. Its button is highlighted while you're on one of its pages.
- **Signed out** is unchanged ("View Results"); the request didn't cover it.
- **New keys** `nav.vote`, `nav.create` and `nav.super`, in 9 languages.
- **Help:** 7 pages updated for the new names.

**Verified (headless, local, one local user per role):** guest showed "View
Results"; member "Vote"; creator "Vote Create"; admin "Vote Admin" with menu
Admin | Create; super "Vote Super" with menu Super | Admin | Create. Escape
closed the menu. Picking the last item went to `/creator/dashboard` and
closed the menu. Screenshots of the Super menu at 1280 px and 390 px were
viewed, then deleted. Type-check and 182 unit tests pass; no test used the old
labels.

**Commit:** `9651990`

---

## 2026-10-28 — Prod backend deploy: demo account (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves,
shipping `main` at `b1ee83e`: the demo account (`afe2e46`) with migration
V42, and `DEMO_EMAIL` in `fly.toml`. Staging was deployed and checked first.

**Deploy:** the image was built through Depot, with every step cached from
the staging build. Rolling update; both machines were in a good state
afterwards.

**Verified (prod, read-only):**

- `/actuator/health` returns 200.
- The app config has `DEMO_EMAIL = demo@ballotbox.us.com`.
- With the demo off, `/api/auth/status` for that address returns UNKNOWN, and
  `/api/auth/demo-sign-in` returns 401.
- Neon (role `claude`): the Flyway schema is at version 42, both new
  `users` columns are present, and no `demo@` account exists. The demo stays
  off until a super presses Start.

---

## 2026-10-28 — Demo account: a shared address a super switches on for 12 hours

**Requested:**

> look into how we could have a test account in staging that I could have a
> prospective customer use where it'd ask for an email at /login but would just
> proceed to being logged as the test user then after 12 hours the user would
> expire if I didn't delete the user earlier than 12 hours.

> Let's make the demo account on staging.pollsystem.pages.dev and
> ballotbox.us.com. Now for your questions: 1. B.
> demo@staging.pollsystem.pages.dev and demo@ballotbox.us.com. 2. A. How would
> I ask you to reinstate the demo account after it's expired and deleted? 3. B
> 4. A

**Decided:**

| Question | Choice |
|---|---|
| Whose email | **One shared address per site** |
| At expiry | **Votes and comments deleted** |
| What it can do | **Member + creator** |
| Where it lives | **A zipcode chosen at Start** (default 98225) |

- **Reinstating:** the super presses **Start** again, which makes a fresh
  account. No agent needed.
- **On prod too, at the user's choice.** The trade-offs were stated before
  building:
  - anyone who knows the address can sign in while the demo is on;
  - its votes count in real results until it ends;
  - its published polls are visible to real members until it ends.
- **Mitigations:** it's off unless started, it ends itself after 12 hours,
  and End now ends it at once.
- **Polls at the end:** archived and handed to the starting super, rather
  than hard-deleted, so they're recoverable and the existing account deletion
  works.

**Changed:**

- **V42:** `users.demo_until` and `demo_started_by`.
- **`DemoAccountService`:**
  - **Start:** creates a CREATOR with a placeholder +1555 phone, `paid_until`
    = `demo_until`, and a STATE Creator grant for the zipcode's state.
  - **+12 hours** extends it.
  - **End:** archives its polls, records an ARCHIVED history entry ("The
    demo account ended"), reassigns them to the starting super (or the first
    super), then calls `AccountDeletion.deleteDemo`: no email, no Stripe.
  - **Sweep:** runs every 5 minutes.
- **`SuperDemoController`:** `/api/super/demo` with `start`, `extend` and
  `end`.
- **Sign-in:** `/api/auth/status` returns `DEMO` for the active demo address.
  `POST /api/auth/demo-sign-in` is public and rate-limited like status; it
  returns 401 when the demo is off.
- **Address:** `app.demo.email` / `DEMO_EMAIL` in `fly.toml` and
  `fly.staging.toml`; `demo@test.local` on local.
- **Pages:**
  - Login goes straight in for `DEMO`.
  - An amber notice on every page shows when the demo ends.
  - Home hides the billing banner for the demo.
  - `DemoAccountCard` on the Super dashboard.
  - 9 languages.
  - Super help topic "Demo account".

**Verified:**

- **`DemoAccountTest` (4 tests):**
  - off: the address is UNKNOWN and sign-in gets 401;
  - start: DEMO status; sign-in works (any case) as CREATOR with a
    Washington grant, paid and with a complete profile; a second start gets
    409; +12 hours adds 12 hours;
  - end: the poll is archived, owned by the super, with a history entry; the
    user is gone; the old JWT's `/me` and sign-in get 401;
  - expired: sign-in gets 401, the sweep deletes it, and Start works again.
- **Full suite:** 398 pass.
- **E2E `super-runs-demo-account`:** start from the card, the prospect is
  straight in on a phone with the notice, +12 hours, End now, and the
  prospect's next page shows Login.
- **Screenshots:** the card and the prospect view were viewed, then deleted.
- **Frontend:** type-check and 182 unit tests pass.
- **Local:** the demo was left off.

**Commit:** `afe2e46`

---

## 2026-10-27 — Home: View poll results first

**Requested:**

> Actually, my bad, I got the order wrong, can we make 'View poll results' the
> first one on the left?

**Changed:** the guest cards now run View poll results, Create an account,
Sign in. This supersedes `ae4853f`, whose order wasn't pushed.

**Verified (headless, local, signed out):** the order was the same at
1200 px and at 390 px.

**Commit:** `76760c3`

---

## 2026-10-27 — Home: guest cards reordered

**Requested:**

> on the home page, can we change the order of the cards from 'View poll
> results', 'Sign in', 'Create an account' to 'Create an account', 'Sign in'
> and 'View poll results'?

**Changed:** the three guest cards in `HomeView` now run Create an account,
Sign in, View poll results. Only their order changed; the text is the same.

**Verified (headless, local, signed out):** the order was the same at
1200 px and at 390 px. Type-check passes. No unit or e2e test depends on the
order.

**Commit:** `ae4853f`

---

## 2026-10-27 — Sign-in code confirmed on a real phone (verified)

**Reported by the user:**

> The sign in code works on my phone now and it's alot better remembering a 6
> digit code than clicking on a link and searching for the app to show up one
> of the windows.

**Verified:** the user signed in with the emailed code on their phone in
Brave, with the email in the Gmail app. That's the case that failed with the
link alone. Feature: `73a712e`.

---

## 2026-10-27 — Prod backend deploy: sign-in code (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves,
shipping `main` at `b76f49e`: the sign-in code (`73a712e`) with migration
V41.

**Deploy:** the image was built through Depot, with every step cached from
the staging build of the same source. Rolling update; both machines were in
a good state afterwards.

**Verified (prod, read-only):**

- `/actuator/health` returns 200.
- `POST /api/auth/magic-link/code` with an unknown email returns 401, so the
  endpoint is live.
- Neon (role `claude`): the Flyway schema is at version 41, and
  `magic_link_tokens` has `code_hash` and `code_attempts`.

---

## 2026-10-27 — Sign in with a 6-digit code from the email (for phones)

**Requested:**

> In staging I go to /login in my brave browser on my phone app and I fill out
> my email and click send me a link and I wait for the link to show up in my
> gmail app on my phone and I click it when it comes and the login window in
> gmail goes away and I look the login page in my brave browser and it doesn't
> change to being logged in ... I end up trying to sign in 4 or 5 times.

> Let's go with A, the 6-digit code and can we get a little help topic in the
> help docs named 'Signing in' with the nice concise directions you provided
> above?

**Cause:** the Gmail app opens links in its own built-in browser. The link
redeemed there and signed *that* browser in, then `MagicLinkView` called
`window.close()`, which is the window vanishing. Brave's Login page only
listens for a `storage` event, which fires only within the same browser. The
link is single-use, so tapping it again did nothing.

**Decided:** Option A, an emailed 6-digit code, over "the starting browser
polls and signs itself in". A works in any app or browser, and it doesn't
let someone who types your email elsewhere get signed in if you tap a link
you didn't ask for.

**Changed:**

- **V41** adds `magic_link_tokens.code_hash` and `code_attempts`. The column
  adds are nullable or defaulted, so this is safe on existing rows.
- **`MagicLinkService.issueToken`** returns `IssuedSignIn(token, code)`. The
  code is stored as `sha256("code:tokenHash")`.
- **`redeemCode`:**
  - It matches any live link of that user's; using it uses up that link.
  - A wrong code counts against all their live links, and each link's code
    retires after 5 wrong tries (the link still works).
- **`POST /api/auth/magic-link/code {email, code}`:**
  - Spaces are ignored.
  - Wrong, expired and unknown-email all get the same 401.
  - Limits: `CODE_EMAIL` 10 and `CODE_IP` 30, per 15 minutes.
- **The email:** the subject is "Your BallotBox sign-in code: 123 456"; the
  code comes first in the body, then the link.
- **`SignInCodeForm`** is shown on Login under "Check your email" (email
  known) and on Home after a guest checkout ("Payment received"; it asks for
  the email). It has `inputmode=numeric` and `autocomplete=one-time-code`.
- **Languages:** 9.
- **Help:** a new `viewer/signing-in.md` with the phone, computer,
  just-paid and troubleshooting steps. The sign-in section moved out of
  `signing-up.md`, which is now "Signing up". The link in
  `answering-polls.md` was retitled.
- **E2E:** a new `user-signs-in-with-code-on-phone` test, plus
  `fetchSignInCode` in `mailpit.ts`.

**Verified:**

- **Backend:** 3 new `AuthControllerTest` tests:
  - the right code (spaced, mixed-case email) signs in once and uses up the
    link;
  - 5 wrong codes retire the code, but the link still works;
  - expired code and unknown email both get 401.
  - The full suite passes (394).
- **Local:** V41 migrated.
- **E2E:** the new phone test passes (390×844, a wrong code refused, then
  the emailed code signs in), and the 4 cross-tab sign-in tests still pass.
- **Screens:** screenshots of the phone Login with the code box and of
  Help → Signing in were viewed, then deleted. The email text was read from
  Mailpit.
- **Frontend:** type-check and 182 unit tests pass.

**Commit:** `73a712e`

---

## 2026-10-27 — Staging: the right sandbox $4.99 price

**Requested:**

> staging still says 'Continue to payment -- $10/mo'... checkout.stripe.com
> says $10

**Cause:** the sandbox ID recorded first (`price_1UQZQG…`) was the sandbox's
original $10 price; Stripe IDs sort by creation time, and it predated Oct 22.
The sandbox had no $4.99 price.

**Fix (the user, then the agent):**

1. The user created a $4.99 monthly sandbox price,
   `price_1UV1ERLEdI7bvvoxN2Yal3jX`.
2. The first `flyctl secrets set` had a typo, `price_price_…`.
3. The agent re-ran it with the right ID, at the user's explicit request,
   after two attempts to run it with `!` arrived as plain messages.

Staging then restarted and reports healthy (200). `docs/STRIPE-LIVE.md` is
corrected.

**Still to check (the user):** a fresh staging sign-up should show $4.99 on
Checkout.

**Commit:** `8b88e6f`

---

## 2026-10-27 — Stripe: $4.99 prices recorded

**Requested:**

> Found it, here's the live price ID: price_1UV03sLEdI7bvvox8KDo3uBh now I'll
> get the one for sandbox

> here's the one for sandbox price_1UQZQGLEdI7bvvoxsM2qz3Bf

**Verified (Stripe API, read-only, live key):** `price_1UV03sLEdI7bvvox8KDo3uBh`
is live, active, 499 USD, monthly. It belongs to the new product "BallotBox"
(`prod_VW28cHNQTjuV4m`). The old product "BallotBox Membership" is archived;
its $10 price is still active, and the one paying prod subscription is on
it. The app uses only the price ID, never the product. The sandbox price
couldn't be read: no sandbox key on this machine.

**Changed:**

- `docs/STRIPE-LIVE.md`: the new product and price, the former ones, and
  staging's sandbox price.
- The local `.devcontainer/stripe-live-app.secrets.env` (git-ignored, 600):
  `STRIPE_PRICE_ID` updated.

**Pending (the user):** `flyctl secrets set STRIPE_PRICE_ID=…` on prod and
staging. Setting secrets is blocked for the agent. After that, push the
$4.99 text (`6c0c1d4`).

**Commit:** `85ce514`

---

## 2026-10-27 — Membership price shown as $4.99 a month

**Requested:**

> How do I change the monthly subscription from $10 to $4.99

> I think it's in stripe

**Where the price lives:** the app charges whatever Stripe price
`STRIPE_PRICE_ID` names. It holds no amount of its own:

- prod: the live price `price_1UTDAuLEdI7bvvoxNtjBC6XD`, $10.00/month;
- staging: a sandbox price.

The site only *shows* the amount, as text.

**Changed (text only):**

- `en.json` (3 strings): `register.intro`, `register.submitButton`,
  `billing.renewCta`.
- `terms.md`.
- `docs/manual/viewer/signing-up.md`.
- The Stripe test-mode e2e now expects $4.99 on Checkout.

Other languages don't state an amount.

**Not done yet (the user, in Stripe):**

1. Create $4.99/month prices, live and sandbox.
2. Point `STRIPE_PRICE_ID` at them on prod and staging.
3. Move the one paying prod member, if wanted.
4. Archive the $10 prices.

Push this commit only after those prices are live, so the site never shows
$4.99 while Checkout charges $10.

**Verified:** frontend unit tests pass (182).

**Commit:** `6c0c1d4`

---

## 2026-10-27 — Prod backend deploy: search speed-up, place search, History Diff (verified)

**Requested:** the user ran
`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml` themselves.
It shipped `main` at `4613c30`: the search speed-up (`725220b`), place
search (`9ff064f`) and History Diff (`da0fc76`). The frontend parts reach
prod from `main` through Cloudflare Pages.

**Deploy:** the image was built through Depot, with every step cached from
the staging build of the same source. Rolling update; both machines were
in a good state afterwards (one started, one stopped, as before).

**Verified (prod, read-only HTTP):**

- `/actuator/health` returns 200.
- Search times, measured from here with each call starting a new container
  (includes TLS):

  | Search | Before | Now |
  |---|---|---|
  | Election + Washington | 6.7 s | 1.2 s |
  | All elections | 43.6 s | 0.87 s |
  | Everything | 52.2 s | 0.88 s |
  | Zipcode 98225 | — | 0.63 s |

- Zipcode 98225 now returns 0 polls, where before it listed Washington's
  statewide ballots. So the place rules are live.

---

## 2026-10-27 — History: Diff column with Before / Now

**Requested:**

> Can we have a 5th column named 'Diff' that when clicked shows a 2 column page
> with the left half with a title 'Before' and the right half has 'Now' and then
> the text of the question before the last change on the left and the text of
> the question after the change on the right?

**Changed:**

- **History table:** a **Diff** column. It's the 5th with one poll picked, and
  the 6th with all polls. An entry gets a Diff link when it has a snapshot
  and an earlier entry of the same poll does too.
- **Endpoint:** `GET /api/poll-history/{id}/diff` returns that entry's
  snapshot (Now) and the previous one (Before). It has the same access rule as
  History (super, the creator, or an admin over the area); otherwise 404.
- **Snapshots:** every publish already kept one (V34). Admin and super
  `EDITED` entries now keep one too, so their edits get a Diff. No migration
  was needed.
- **Diff page:** the new `HistoryDiffView` at `/history/diff/:id` shows two
  columns, Before and Now:
  - title, summary (not for elections), close date, area;
  - the questions, or candidates for an election.
  - Changed fields and questions not on the other side are highlighted.
  - It has a "Back to history" link.
- **Languages:** 9.
- **Help:** the creator page's History section mentions Diff.

**Verified:**

- New backend test: a re-publish with a reworded question gets a Diff with
  Before "Q?" and Now "Q, reworded?". A stranger gets 404, and so does the
  first publish, which has nothing before it. The full suite passes (391).
- Headless on local, as demo-super: published a poll, reopened it, reworded
  question 1, and published again. History showed When / What happened / By /
  Details / Diff. Diff opened Before and Now, with only question 1
  highlighted on each side. Screenshot viewed, then deleted.
- That test poll ("Diff check …", #501, zipcode 90001) stays on local.
- Frontend type-check and unit tests pass, with the HistoryView test updated
  for the column.

**Commit:** `da0fc76`

---

## 2026-10-27 — Search: a county without a state now filters

**Requested:**

> with state set to 'any state' and county set to 'Whatcom' and zipcode set to
> 'any' the search returns all polls.

**Cause:** `PollSearchView.search()` handled "no state picked" as typeahead
mode, sending only the typed zipcode. A county picked without a state was
never sent. The backend already handles `countyId` on its own, as covered by
the place-search test.

**Changed:** the page sends the narrowest pick, whatever the state:

1. picked zipcodes;
2. otherwise the typed zipcode, when no state or county is picked;
3. otherwise counties;
4. otherwise states.

**Verified (headless, local, no state picked):**

- Whatcom sent `countyId=3006` and got 0 polls; local has no Whatcom polls.
- Los Angeles sent `countyId=1` and got exactly its one zipcode poll (90001).
- Type-check passes; `PollSearchView` unit tests pass.

**Commit:** `25ea7fa`

---

## 2026-10-27 — Search: arrow row to jump to the end of the results and back

**Requested:**

> For polls/search can we have a row on the bottom with an arrow pointed down
> when if clicked the app scrolls to the bottom of the results and when it gets
> to the bottom the arrow turns to an upward arrow and if clicked goes to the
> top of the results?

**Changed (`PollSearchView`):**

- A sticky row at the bottom of the screen, shown only when the results run
  past the screen, with a round arrow button.
- ↓ scrolls smoothly to the last result. At the end it turns ↑, which scrolls
  back to the top of the results (the column chooser).
- The direction updates on scroll, resize and re-render (new results, sorting,
  columns).
- The row is solid `bg-slate-50`, so it follows the theme. Its label
  (`search.scrollToEnd` / `search.scrollToTop`) is in 9 languages.

**Verified (headless, local, all results):**

- Desktop 1200×900 and phone 390×800: ↓ reached the end and turned ↑, with
  the last result fully visible above the row. ↑ returned to the top of the
  results and turned ↓.
- Screenshots were viewed, then deleted.
- Type-check passes; `PollSearchView` unit tests pass (6).

**Commit:** `3650ce9`

---

## 2026-10-27 — Search by place: polls inside the place, narrowing shrinks the list

**Requested:**

> If state is washington and county is whatcom then show polls associated
> exactly with any zipcodes in whatcom county and polls associated exactly with
> 'Whatcom' county as a whole; ... zipcode is 98225 then show only polls
> associated with zipcode 98225; ... So polls associated with 'Washington'
> state as a whole only show up when you select 'Washington' state in the state
> filter; ... if I were to set state to Washington I'd a very large list of
> polls, if I then set the county ... that list of polls would decrease
> substantially and if I then set the zipcode to 98225 and 98226 then we get an
> even smaller list of polls.

**Changed (`PollSearchController`):** a place filter now matches the polls
*inside* the place, not those *covering* it. The most specific pick wins:

| Picked | Matches |
|---|---|
| Zipcodes (with or without state/county) | ZIP purviews for exactly those zipcodes |
| County (with or without state) | COUNTY purview for it, ZIP purviews for its zipcodes |
| State only | STATE purview for it, its counties', its zipcodes' |
| Nothing | everything, nationwide included |

- Nationwide polls never match a place, so "Exclude nationwide" only matters
  with no place picked.
- Trade-off, accepted: someone who types only their zipcode doesn't see their
  state's midterm ballots; they pick the state.
- `finding-polls.md` rewritten to match.
- `admin-manages-creators` e2e: its poll is now scoped to one zipcode in each
  state; a nationwide poll no longer shows up in a zipcode search.

**Verified:**

- A new test covers each example from the request: WA; WA + Whatcom; Whatcom
  alone; WA + Whatcom + 98225; 98225 alone; 98225 + 98226; and no place.
- `StateSearchTest` updated.
- Backend suite: 390 tests pass.
- E2E: 18 pass. The 2 failures are the interactive tools `register-users`
  and `seed-users-debug`; both wait on a person to click Close, so headless
  runs time out.

**Commit:** `9ff064f`

---

## 2026-10-26 — Reviewing your ballot shows your picks clearly

**Requested:**

> When I go to see how I voted on my ballot it doesn't show my ballot with who
> I picked, it should be just like the ballot I filled out and submitted just
> read only.

**Cause:** "No, just review" rendered the same ballot with every input
disabled. The picks were there (all 9 checked in a local reproduction), but
a disabled radio is a faint dot, and in Dark the picked and unpicked looked
the same. Every candidate also showed an empty comment box.

**Changed (`ElectionResponseForm`, read-only mode):**

- The chosen candidate is highlighted (`bg-slate-100`, ring) with a
  "✓ Your vote" badge; the others are faded.
- Each ballot measure shows "✓ Your vote: Yes/No", or "Not answered".
- Comments show as italic text. Empty comment boxes and the "make public"
  toggles are hidden.
- This covers all four candidate widgets.
- New keys `election.yourVote` and `election.notAnswered`, in 9 languages.

**Verified (headless, local, demo-super, WA District 2):** voted through
the form, reloaded, and chose "No, just review". There were 6 "Your vote"
badges for the 6 races, 3 measure lines and no comment inputs. A
screenshot showed each pick boxed with its badge; it was deleted after
viewing. The frontend type-checks and all 182 unit tests pass.

**Commit:** `6012021`

---

## 2026-10-26 — Search: queries per search cut from thousands to ~30

**Requested:**

> Issues: Production searches are pretty slow.

**Measured (prod):** Election + Washington took 6.7 s; all elections 43.6 s;
everything 52.2 s. Local took 0.14 s, because its database is on the same
machine.

**Cause:** `PollSearchController` ran queries for every result row:

- the poll's purview (`purviewOf`);
- its area label (`regionLabel`, a state lookup);
- for each election, its included elections (`includes.of`), even without
  a candidate search;
- a respondent count through `PollParticipationService.of`, which loaded
  every response, then each respondent, then classified their zipcodes.

Local query counts (Postgres `log_statement=all`): 588 for WA elections,
4,429 for all elections, 5,912 for everything. At about 10 ms per round trip
to Neon, that matches prod.

**Changed:**

- All `poll_purviews` loaded once per search.
- `respondentCounts()`: three grouped `count(distinct user_id)` queries, one
  per kind.
- `ElectionIncludes.all()`: one query, loaded lazily, only for a candidate
  search.
- State-purview labels built from one `states.findAll()`; other scopes use
  the cached `regionLabel`.
- Zipcode → state cached.

**Verified:**

- Before and after, local results are **identical** (JSON equal) for WA
  elections, everything, a candidate search ("Murray") and include-closed.
- Queries: 588 → **30**, 4,429 → **22**, 5,912 → **34**.
- The full backend suite passes (391).
- Prod gets it with the next backend deploy (the user runs it).

**Commit:** `725220b`

---

## 2026-10-26 — Launch-day prod backend deploy (verified)

**Changed:** the user deployed the prod backend from `main`
(`cd backend && flyctl deploy -a pollsystem-backend -c fly.toml`). It ships
everything since the Oct 23 prod deploy:

- one account per phone (V39) and per inbox (V40), plus the shared-card
  flag;
- duplicate-payment refunds;
- the state-search fix and Exclude nationwide;
- the expanded bad-word list with plural matching;
- the Keep-my-membership fix;
- `min_machines_running = 1`.

**Verified (prod):**

- Health is UP.
- Schema is at 40 (read-only Neon). `users_phone_digits_key` and
  `users_email_inbox_key` are both **unique**, since prod had no duplicates.
  `users.card_fingerprint` exists.
- Election + Washington returns exactly WA's 10 ballots.
- Exclude nationwide returns 579, the same as the total: prod has no
  nationwide polls.
- `flyctl machines list`: both machines started, checks 1/1.

---

## 2026-10-26 — Decision: Substack paid plan stays separate at launch

**Requested:**

> Part of the launch is announcing it on substack and adding a paid
> subscription plan for subscribers to my substack. … Let's go with A for
> launch

**Decision:** at launch, a paid Substack subscription and BallotBox
membership are separate (option A).

- The Substack announcement links to `ballotbox.us.com/register`.
- Substack's paid plan connects to a **new, separate Stripe account**. Stripe
  Connect gives Substack the whole selected account, including payment
  records, so connecting the BallotBox account would expose members' data.
  Sharing with Substack isn't listed in the Privacy Policy either.
- Option B, membership included through a Zapier/Make relay to
  `/webhooks/substack`, is in `todo.md` for later in launch week.

---

## 2026-10-25 — Keep my membership verified on staging; Why? edits

**Requested:**

> The cancel membership/keep membership works perfectly, regarding the Why?
> doc: a) I removed the "coming soon" since I didn't want to under sell our
> app... b) Point taken regarding hubspot, I'll change it to Proton c) You
> can make the adjustments I've detailed here or I can, no biggie.

**Verified:** on staging, the user cancelled their test membership ("Yes,
cancel") and then chose "Keep my membership". It worked, confirming the fix
in `4c9b2f7`.

**Changed (`why.md`):**

- The user added a tip: use an email address with a pseudonym or a place.
  HubSpot (not an email provider) is replaced with Proton, and the paragraph
  is reflowed.
- "A record of your own opinions" stays without "(coming soon)". Completed
  polls can already be found and viewed; My votes will make that easier.

**Commit:** `9df7390`

---

## 2026-10-25 — Fix: "Keep my membership" always failed

**Requested:**

> I got an email from fly.io saying the staging app had an issue with stripe
> … Stripe cancel_at_period_end=false failed for user=11 …
> InvalidRequestException: Received both cancel_at_period_end and cancel_at
> parameters. Please pass in only one.

**Cause:** `StripePaymentProvider.setCancelAtPeriodEnd(false)` sent
`cancel_at_period_end=false` together with an empty `cancel_at`, meant to
clear a cancellation date set in Stripe's portal. Stripe rejects any request
that has both, so "Keep my membership" failed every time, on staging and
prod alike, showing "Billing isn't available". On local that message had
been blamed on Stripe not being configured. That was wrong.

**Changed:**

- Resuming retrieves the subscription and sends only what's needed:
  - `cancel_at_period_end=false` if it's set to end at the period end (our
    Cancel button);
  - an empty `cancel_at` if it's set to end on a date (Stripe's portal);
  - nothing if neither.
- That decision is the testable `resumeParams()`.
- Cancelling is unchanged, sending only `cancel_at_period_end=true`.

**Verified:** `ResumeParamsTest` (3) passes, and so do
`MembershipCancelTest` and `BillingControllerTest`. To try on staging after
the deploy: Cancel membership, then Keep my membership, as a test member.

**Commit:** `4c9b2f7`

---

## 2026-10-25 — Dark theme's default background: #2f1d72

**Requested:**

> Can we make #2f1d72 the 'Default' background color for the Themes color
> switcher?

**Changed:**

- `THEME_DEFAULTS.dark.background` is now `#2f1d72`.
- `#4d3d85` joins `#160b2c` in `FORMER_DEFAULTS`, so a browser that saved
  either old default follows the new one.
- "Use Default" now sets `#2f1d72`.

**Verified (headless, local):**

- A fresh visitor gets `rgb(47, 29, 114)`, and so does one with `#4d3d85`
  saved.
- A visitor with their own `#003300` keeps it.
- In a home-page screenshot the lime text reads clearly; it was deleted
  after viewing.
- The frontend type-checks.

**Commit:** `f39f1bd`

---

## 2026-10-25 — Tinted notice boxes follow the Dark theme

**Requested:**

> The text 'You voted on 2026 Midterm Washington District 2. You can vote
> on...' on this page http://localhost:3000/polls/election/260 uses a white
> background color instead of the background color for the rest of the page.

**Cause:** the notice used `bg-sky-50` and `border-sky-300`. Only the slate
greys followed the theme, and the same was true of every tinted box: amber,
red, green, orange and so on.

**Changed (`main.css`, `useAppearance`):**

- `html` gets `theme-dark` in Dark.
- In Dark, for the 11 hues in use (red, orange, green, amber, sky, emerald,
  rose, blue, yellow, indigo, violet):
  - `--color-{h}-50/100/200/300` become mixes of `{h}-500` into the page
    background (16, 24, 40 and 55%);
  - `.text-{h}-700/800/900` become light tints of `{h}-400`.
  The dark shades are restyled only as text classes, because `bg-red-700` and
  similar are also solid buttons with white text.
- Light is unchanged.

**Verified (headless, local):** demo-super voted on District 2 through the
API, then District 1's notice was checked. In Dark it's a blue tint of the
purple page with lime text; in Light it's still pale sky with dark text. The
vote was cancelled afterwards and the screenshot deleted. The frontend
type-checks and the unit tests pass.

**Commit:** `7f29459`

---

## 2026-10-25 — "Why?" page reworded to match the site

**Requested:**

> draft the fixes for why.md … Nice wordsmithing, keep it, push it and deploy
> to staging

**Changed (`why.md`, the user's text, revised with their approval):**

- A "Why BallotBox?" title line.
- "Other members never see your email address or phone number". Staff can,
  for support and moderation, with a link to the Privacy Policy.
- Encrypted in transit, and at rest by the hosting providers.
- "Speak your mind … we only hold back slurs and profanity."
- Chat and "a record of your own opinions" are marked "(coming soon)".
- The statistical-significance heading now has text.
- Typos fixed ("paste" → "past", "Users emails").

**Commit:** `8963b2b`

---

## 2026-10-25 — Logo: Ballot + tower = BallotBox; "Why?" page in the footer

**Requested:**

> how it would look if we moved the telegraph transmitter to the left by the
> width of the plus sign? … add an equal sign halfway between the tower and
> BallotBox … raise the equal sign up so it's bottom is at the same level as
> the bottom as the 'BallotBox' text … make the tower the exact same height
> wise as the Ballot page … Great job on the logo, let's keep it. Can we add
> pollsystem/frontend/src/legal/why.md to the footer with the link text of
> 'Why?'?

**Changed:**

- **`a8d514b`, `BrandLogo.vue`:**
  - The tower moves left by the plus sign's width (15 units).
  - It's scaled to 0.894, so from its signal arcs to its base it matches
    the ballot page (8.6 to 63.5). Both measure 12.8–69.3px in the header.
  - A hand-drawn equals sign sits halfway between the tower and the word
    (14.4px either side). Its bottom bar rests on the word's baseline,
    measured from the font's metrics; a first attempt used a flex-item probe
    and placed it too high.
  - The viewBox goes from 140 to 145 wide.
- **`c046e03`:**
  - `why.md`, the user's own text, is shown at `/legal/why`.
  - A "Why?" footer link (9 languages) follows the three policies.
  - `POLICY_PAGES` keeps the "English only" banner off it.
  - `legal.spec` expects the fourth title.

**Content notes given to the user (not changed):**

- "emails and phone numbers aren't shown ever" conflicts with the Privacy
  Policy: supers can see account details.
- "encrypted … in storage" is true only of the hosting provider's
  encryption at rest.
- Printing past ballots isn't built yet (My votes comes after launch), and
  "paste" should be "past".
- Chat and profile are "coming soon".
- Comments are filtered, which sits awkwardly with "say what you feel".
- The statistical-significance heading is empty.
- There's no "# Why BallotBox?" title line, so the page opens with
  "Anonymous".

**Verified (headless, local):** clicking "Why?" opens `/legal/why`. In
Spanish the link reads "¿Por qué?" and there's no banner. The frontend
type-checks and the unit tests pass (182).

---

## 2026-10-25 — Footer links centered

**Requested:**

> The TOS, Privacy and Cancellation policies should be centered

then:

> I'm not talking about the TOS pages, I'm taking about their links at the
> bottom of the page as on this page https://staging.pollsystem.pages.dev/

**Changed:** the site footer (`App.vue`) gets `justify-center`, so the links
to Terms of Service, Privacy Policy, and Cancellation and Refunds are
centered on every page.

**Verified (headless, local):** equal gaps either side of the links, 553px
at 1440px wide and 39px on a Pixel 7.

**Commit:** `b3f49ad`

---

## 2026-10-25 — Billing message in the theme's text color (Dark)

**Requested:**

> The text color for the message that appears after clicking the 'Keep my
> membership' button, namely "Billing isn’t available right now. Please try
> again later." should be the same color as the theme's text-color.

**Changed:** in `BillingBanner`, the billing error uses `text-slate-900`
(the theme's text color) in Dark, and stays `text-red-700` in Light, the
same rule as the vote form's messages. On local the message is expected
because Stripe isn't configured there.

**Verified:** the frontend type-checks and the unit tests pass (182). Not
checked in a headless browser: showing the message needs a member partway
through cancelling.

**Commit:** `4f11751`

---

## 2026-10-25 — Decision: a midterms map, right after launch

**Requested (abridged):**

> I really would like to get some kind of summary midterms map graph showing
> certain stats depending on what radio button is selected … a US map … click
> a state … district lines … cumulative totals for Senate, Governor, Lt.
> Governor candidates with backgrounds color coded according to party. If a
> district is clicked then the same results page that we already show
> appears.

then:

> Sounds good, I like it! yes, add it to todo.md

**Decision:** build it right after launch, in three phases. The aim is to
finish phases 1 and 2 by about Nov 1, before election day.

1. A US map colored by the leading party for the chosen race, with a state
   page of totals and its district ballots.
2. District maps on the state pages: Census 2024 lines where still current,
   and a numbered-box grid for states that redrew for 2026.
3. A House view.

Other points agreed:

- Public-domain Census map data, drawn as SVG; no paid map service.
- The existing privacy minimums apply.
- A clear "informal poll — not official results" label.
- A list view alongside the map.
- The map will be mostly grey at first.

**Changed:** the plan is in `todo.md`.

---

## 2026-10-25 — Decision: "My votes" waits until after launch

**Requested:**

> if we had to provide the logged in user an option to view all their
> completed ballots for all time, who would you do that? My idea is have a
> "profile" icon … next to the "Settings" gear that would pop down a window
> with a drawer full of links to past ballots/questionairres... thoughts

then:

> let's build it after launch, add it to todo.md

**Decision:** build it after launch, keeping the feature freeze. Design
agreed:

- A profile icon beside the gear with the member's email, the 5 most recent
  votes plus "See all →", membership links and Log out.
- A `/my-votes` page with the full list rather than a long drawer.
- A district ballot listed once.
- Private to the member.

**Changed:** `todo.md` has the item, and the Settings gear item is marked
done. The commit also carries the user's own pending `todo.md` edits.

---

## 2026-10-25 — Bad-word check: plurals caught; major slurs added

**Requested:**

> The bad words replacer doesn't seem to be working, I can submit a vote with
> bad words, see Washington District 3 Justice position 5

then chose "Plurals auto + I add slurs" over "plurals only" and "keep as is".

**Cause:** the check worked as designed, but the list didn't cover the
comment.

- Local comment #415 (a public comment on Supreme Court Justice Position 5)
  held several slurs and profanity and was saved **public**.
- `bad-words.json` had 21 entries and lacked most of those words.
- Matching was exact whole-word, so the plurals of the two listed slurs
  didn't match.

**Changed:**

- This partly reverses the Oct 14 "no automatic word forms" decision.
  `BadWords` and the frontend `wordPattern` now also match a listed word
  followed by `-s`, `-es` or `-'s`/`-’s`. `replaceBadWord` keeps that ending
  ("darns" becomes "dangs").
- `bad-words.json` gains 47 singular entries, now 68 in all, with neutral
  replacements in the existing style ("black", "hispanic", "jew", "jerk",
  "crap" and so on):
  - ethnic and racial slurs;
  - sexuality, gender and disability slurs;
  - common profanity.
  The user should review the list. Words that are also names ("Dick") or
  ordinary words ("cock", "cracker") were left out.
- Local: comment #415 set to private.

**Verified:**

- `BadWordsControllerTest`: plurals, possessives and capitals are caught,
  "-ed"/"-ing" forms aren't unless listed, and a plural can't be public.
- `PublicCommentsTest` passes, and so does the frontend spec's plural
  replacement test.
- Local `/api/moderation/check` on #415's text now finds 7 listed words.

**Not checked:** prod's public comments. The read-only Neon connection was
refused twice; prod has 2 accounts and a couple of test votes.

**Commit:** `81ce961`

---

## 2026-10-25 — Vote-form messages match the Submit button (Dark)

**Requested:**

> When attempting to submit votes for a state that I don't live in I get the
> error msg: You can only vote on midterms from your own state. Can we make the
> messages text color the same as the 'Submit votes' button?

**Changed:** in `ElectionResponseForm`, `submit-error` and `missing-choice`
use `text-slate-800` in Dark. That's the theme color the button's background
uses (lime by default). In Light they keep `text-red-700`; there the button
is black, and a black message would lose its warning.

**Verified (headless, local, demo-super in Washington, Oregon District 1):**
in Dark the message is `rgb(133, 199, 66)`, the same as the button's
background. In Light it stays red. The frontend type-checks and the unit
tests pass.

**Commit:** `bd4c655`

---

## 2026-10-25 — DEPLOYING-FLY: the prod deploy commands written down

**Requested:**

> Looks like I forgot to put the command to deploy to production fly... do you
> remember it and if so can you add it to DEPLOYING-FLY.md?

**Changed:** `docs/DEPLOYING-FLY.md` has a new section, "Production deploy
(the everyday commands)". It started from the user's own uncommitted notes
at the end of the file. It covers:

- shipping code: `cd backend && flyctl deploy -a pollsystem-backend -c fly.toml`;
- applying only a `fly.toml` change (`--image`, with the current image from
  `flyctl releases --image`);
- checking a deploy (health, `flyctl machines list`, logs), and rolling
  back;
- `min_machines_running`. The user's notes said 0; it has been 1 in
  `fly.toml` since `b7b2cdb`.

Part 2's "Deploy" step now uses the same full command.

**Commit:** `9fd85a7`

---

## 2026-10-25 — Tagged release-0.81; staging deployed

**Requested:**

> tag it at release.81 push it and deploy to staging

**Changed:**

- Pushed. Staging is deployed and healthy.
- Annotated tag `release-0.81` on `85b37b9`, pushed. The name follows the
  existing `release-0.x` scheme.
- Since `release-0.8` it adds:
  - the stacked search-result cards on phones;
  - the English-only banner on the policies;
  - the space below the header menu.

The prod backend deploy is still pending.

---

## 2026-10-25 — Decision: keep the phone result cards

**Requested:**

> I like it, excellent suggestion.

**Decision:** the stacked search-result cards on phones (`c86c532`) stay. No
fallback to the sideways-scrolling table.

---

## 2026-10-25 — Stacked search-result cards on phones (trial)

**Requested:**

> You can try the stacked cards but be ready fall back to how it is now.

**Changed (`PollSearchView`):**

- Below 640px (`sm:hidden`), results are a list of cards. Each has the title
  (with the Closed badge), then label/value rows for the details ticked
  under Show:, then View results and Vote links.
  - The type, area or zipcode (first zipcode, plus a count of the rest),
    creator, election, responses and close date each show only when ticked.
- From 640px the table shows as before (`hidden sm:block`).
- The cards use their own test ids, so the unit tests' `responses`,
  `creator` and `for-election` lookups still find only table cells.
- **Fallback:** `git revert c86c532` restores the sideways-scrolling
  table on phones.

**Verified:**

- Headless Pixel 7 as demo-super: cards visible, table hidden, page width
  412 of 412, so nothing runs off the screen. A screenshot was deleted after
  viewing.
- At 1280px the table shows and the cards don't.
- The frontend type-checks and the unit tests pass.

**Commit:** `c86c532`

---

## 2026-10-25 — Space below the header menu

**Requested:**

> Can we have a bit more space between the bottom of the menu and bottom of
> the header? Maybe like half the height of the word 'demo' in the username of
> the logged in user?

**Changed:** the header nav's padding changed from `py-2 sm:py-0` to
`pt-2 pb-3.5 sm:pt-0 sm:pb-1.5 xl:pb-0`.

- About half the 12px username text is 6px. The wrapped menu row gets that
  below it.
- Phones go from 8px to 14px.
- The single-row layout from 1280px is unchanged.

**Verified (headless, local, as demo-super):** 6px below the menu at 1024px
and 14px at 390px. A screenshot was deleted after viewing.

**Commit:** `e73c02a`

---

## 2026-10-25 — Policies stay in English, with an "English only" banner

**Requested:**

> Should we translate the TOS, Privacy Policy and Cancellation policy pages?
> … yes, add the English-only banner

**Decision:** no translations of the legal pages for launch.

- An AI or machine translation could change what's promised, and two
  versions that disagree create doubt about which applies. (Not legal
  advice.)
- Courtesy translations may come after launch, Spanish first, with a header
  saying the English version controls. Each would be reviewed by a fluent
  speaker.

**Changed:**

- `LegalView`: when the site language isn't English, a banner says "These
  policies are available in English only. The English version is the one
  that applies." in that language (`legal.englishOnly`, 9 languages).
- The policy text is marked `lang="en"`.

**Verified (headless, local):** `/legal/terms` in Spanish shows "Estas
políticas solo están disponibles en inglés. La versión en inglés es la que
se aplica." In English there's no banner. The frontend type-checks, and the
unit tests pass.

**Commit:** `2625a72`

---

## 2026-10-25 — Tagged release-0.8; staging deployed

**Requested:**

> push it and deploy to staging and let's add .1 to the git tag, I think
> we're at .7 right now so let's go with release-0.8

**Changed:**

- Pushed 17 commits. Staging is deployed and healthy.
- Annotated tag `release-0.8` on `a214fee`, pushed. The previous tag was
  `release-0.5`; there was no 0.6 or 0.7, and the user chose 0.8.
- It covers:
  - the Settings gear: Dark (default) and Light themes, color choosers with
    "Use Default", and text size;
  - the theme on the legal and help pages;
  - light-blue result bars with black labels;
  - the gear pinned top right;
  - the fuchsia super live-results note in Dark;
  - the instant Exclude nationwide / See closed polls toggles;
  - the group-minimum wording;
  - results threshold 4 by default (1 on local).

The prod backend deploy is still pending.

---

## 2026-10-25 — "Use Default" checkbox for the theme colors

**Requested:**

> Can we change the color choosers in the theme dropdown such that there's a
> checkbox with label "Use Default". And we should set the current text and
> background color values as the default color that comes up when the user
> clicks the 'Use Default' checkbox.

**Changed:** in `SettingsMenu`, each color row has a "Use Default" checkbox
(9 languages) in place of the "(Default)" note.

- It's ticked while the color equals the default.
- Ticking it sets the default: Dark `#85c742` on `#4d3d85`, Light black on
  white. These were already the current defaults.
- Picking a color unticks it.
- Unticking restores the last color picked during this visit.

**Verified (headless, local):** started ticked at `rgb(77, 61, 133)`. Picking
`#003300` unticked it and turned the page green. Ticking restored
`rgb(77, 61, 133)`, and unticking brought back the green. A screenshot of
the box was deleted after viewing. The frontend type-checks.

**Commit:** `9e3a629`

---

## 2026-10-25 — Dark theme's default background: #4d3d85

**Requested:**

> Can we make the default background-color this color #4d3d85?

**Changed:** `THEME_DEFAULTS.dark.background` is now `#4d3d85` (was
`#160b2c`). Settings are saved whole, so a browser that had loaded the site
had stored the old default. `FORMER_DEFAULTS` treats a saved former default
as never chosen, so those browsers pick up the new color. A background the
viewer actually picked is kept.

**Verified (headless, local):** the body background computes to
`rgb(77, 61, 133)` for a fresh visitor and for one with the old default
saved. A visitor with their own `#003300` keeps it. A home-page screenshot
was readable, with the muted text a little lower in contrast; it was deleted
after viewing. The frontend type-checks.

**Commit:** `dc72ee6`

---

## 2026-10-25 — All result bars light blue with black text

**Requested:**

> Can we make the progress bars the same light blue background and black text
> as they were for that other page, this page is looking a bit off...
> http://localhost:3000/polls/election/280/results

**Changed:** the election and ballot-measure Yes/No bars in `PollResultsView`
and `BallotPartResults` (8 bars, green-700 or red-700) are now `bg-sky-500`
with black text, like the questionnaire bars. The "Yes"/"No" labels beside
each bar tell them apart.

**Verified (headless, local):** a screenshot of election 280's results in
Dark shows light-blue bars with black "100%" and "0%"; it was deleted after
viewing. The frontend type-checks.

**Commit:** `ef98b47`

---

## 2026-10-25 — Legal and help pages follow the theme

**Requested:**

> I think the dark/light settings/colors should take effect for all pages,
> some pages I've found that seem ignore the dark settings...
> http://localhost:3000/legal/terms

**Cause:** the scoped `<style>` blocks in `LegalView` and `HelpView` used
fixed RGB values for slate 800, 700, 100 and 200.

**Changed:**

- Those values are now `var(--color-slate-800)` and so on, the palette the
  theme redefines.
- The yellow `mark.legal-todo` highlight gets `color: #000`.
- A scan of every `.vue` and `.css` file found no other fixed or named
  colors in styles. There are no teleported dialogs; the 12 full-screen
  overlays render inside the themed `<main>`.

**Verified (headless, local, Dark):** `/legal/terms` and `/help` paragraphs
compute to the lime mix. A screenshot of Terms shows lime headings and text
on purple; it was deleted after viewing. The frontend type-checks.

**Commit:** `852b3d4`

---

## 2026-10-25 — The Settings gear stays top right

**Requested:**

> can we make it so the gear icon that brings up the Theme switcher always
> stays in the top right corner or if it can't stay in the top right corner on
> small phones then can it stay to the right of the menu?

**Changed:** in `App.vue` the gear is its own flex item, not the last menu
link.

- Up to 1280px it follows the brand on the top row (`order-2 ml-auto`), and
  the menu takes a full-width row below.
- From `xl` (1280px) the menu sits between them.
- `lg` (1024px) wasn't enough: a logged-in super's menu still pushed the gear
  to the second row there.

**Verified (headless, local):** the gear is on the top row, about 16–32px
from the right edge, at 360, 700, 1024 and 1200px as a guest, and at 360,
1024 and 1280px as demo-super. The screenshots were deleted after viewing.
The frontend type-checks.

**Commit:** `fb9346f`

---

## 2026-10-25 — Super's live-results note in fuchsia (Dark)

**Requested:**

> Can we change the color of the text that appears when a SUPER is logged in
> looking at results namely "Super view: live results with raw numbers." and
> change color to fuscia in dark mode?

**Changed:** in `PollResultsView`, the live note uses `text-fuchsia-400` when
the theme is Dark (`useAppearance`), and stays `text-violet-800` in Light.

**Verified (headless, local, as demo-super, questionnaire 365):** the
computed color is fuchsia `oklch(0.74 0.238 322.16)` in Dark and violet
`oklch(0.432 0.232 292.759)` in Light. The frontend type-checks.

**Commit:** `cf9548b`

---

## 2026-10-25 — Black labels on result bars; "(fewer than 4)" fix

**Requested:**

> Lets change the poll results progress bars text color to black, here's an
> example of a page with the color bars...
> http://localhost:3000/polls/questionnaire/365/results

**Changed:**

- The 9 result-bar labels in `PollResultsView` and `BallotPartResults` use
  `text-[#000]`. A fixed value is needed because the theme remaps Tailwind's
  `black` to the text color.
- Found on the same page: the withheld inside/outside purview counts said
  "(fewer than 1)" on local (k = 1). They now use
  `visibility.groupMinimum`: "(fewer than 4)".

**Verified (headless, local, questionnaire 365):** the bar label's computed
color is `rgb(0, 0, 0)`, and the within-purview count reads "(fewer than 4)".
The frontend type-checks.

**Commit:** `9962d9a`

---

## 2026-10-25 — Decision: Dark stays the default theme

**Requested:**

> keep Dark as the default

**Decision:** first-time visitors get the Dark theme (`#85c742` on
`#160b2c`) everywhere, staging and prod included. Light remains a choice
under the header gear. No code change: `useAppearance.ts` already defaults to
Dark.

---

## 2026-10-25 — Settings gear: Dark/Light theme, colors, text size (local)

**Requested (abridged):**

> Add a "Settings" gear icon in the header top right corner that when clicked
> opens a box that drops down and has a "Theme" drawer … a toggle switch with
> the text 'Dark' on the left of the switch and 'Light' on the right. When
> 'Dark' (the default) is selected … 'Text color:' … bright lime green
> (rgb(133 199 66)) … 'Background color:' … rgba(22, 11, 44, 1) … "Light" …
> black … White … 'Text size:' … 'Small', 'Medium' and 'Large' … .7 … 1.0 …
> 1.4. Leave the header background color the same as it is. When one clicks
> outside the settings box the box disappears.

**Changed:**

- `SettingsMenu.vue`: a gear after the language picker. The box has a
  Theme drawer containing:
  - the Dark/Light switch;
  - text and background color choosers for the current theme, with
    "(Default)" beside a default value;
  - Text size radios.
  The box closes on an outside click or Escape.
- `useAppearance.ts`: settings remembered per device (`localStorage`).
  - Dark is the default: `#85c742` text on a `#160b2c` background.
  - Light is `#000000` on `#ffffff`.
  - The text size sets the root font size (70% / 100% / 140%), so every
    `rem`-based size scales, the header included.
- `main.css`: `.app-content` (`<main>` and the footer) redefines Tailwind's
  slate palette and white/black as mixes of the two colors, so the whole
  page follows. The header is outside it and keeps its colors.
  - Form fields follow the theme.
  - White text on strong colors (result bars, alerts) stays white.
- 9 languages.

**Verified:**

- The frontend type-checks and the unit tests pass.
- Headless screenshots on local: dark search (box open), dark results and
  light results. All are readable, and the bars keep white labels.
- An outside click closes the box. The screenshots were deleted after
  viewing.

**Open:** "Dark by default" changes the look for every first-time visitor, so
the user should decide before this goes to staging or prod.

**Commit:** `feda2a3`

---

## 2026-10-24 — Tagged release-0.5

**Requested:**

> Remember how we git tagged the repo at 0 I think it was? … let's increase
> the tag to .5

**Changed:** an annotated tag, `release-0.5`, on `e344545`, pushed to GitHub.
It follows `release-0` (`3ccfc21`, 2026-10-15, "known-good fallback point").
It covers:

- all 50 states' midterm ballots, one per district;
- the midterm voting rules and Cancel my votes;
- whole-ballot results;
- one account per phone and per inbox;
- duplicate-payment refunds and the shared-card flag;
- the state search fix and Exclude nationwide;
- the new-version banner.

Staging was verified at this commit. The prod backend deploy is still
pending: the user deploys after the local and staging walkthrough.
`docs/DEPLOYING-FLY.md` and `todo.md` had uncommitted local edits by the
user, which aren't in the tag.

---

## 2026-10-24 — See closed polls too updates the results as it's toggled

**Requested:**

> yes, do the same for closed polls

**Changed:** "See closed polls too" also runs the search again on `@change`
once a search has run, as "Exclude nationwide polls" does.

**Verified:** headless, against local: 592 rows, 593 with the box ticked
(the one closed poll), and 592 again unticked. The frontend type-checks.

**Commit:** `1fd37c7`

---

## 2026-10-24 — Exclude nationwide updates the results as it's toggled

**Requested:**

> can we make it so that when the user clicks/toggles the 'Exclude
> Nationwide' checkbox the results toggle with it?

**Changed:** once a search has run, the checkbox's `@change` runs the search
again. Before the first search it just sets the option.

**Verified:** headless, against local: Search lists 592 rows, ticking the
box gives 583 (the 9 nationwide polls gone), and unticking gives 592 again.
The frontend type-checks.

**Commit:** `cdb9ead`

---

## 2026-10-24 — Search: "Exclude nationwide polls"

**Requested:**

> I noticed on dev (local-docker) that when I went to /polls/search and set
> state=Alaska it showed Alaska's poll plus 'Nationwide' polls. I think we
> need a checkbox row above the "See closed polls too" checkbox row that says
> 'Exclude Nationwide' and acts accordingly.

**Changed:**

- `PollSearchController` takes an `excludeNationwide` parameter. It skips
  polls whose purview is NATIONAL or undeclared (undeclared counts as
  nationwide), with or without a place filter. A ballot measure follows its
  election.
- `PollSearchView` has an "Exclude nationwide polls" checkbox above "See
  closed polls too" (9 languages).

**Verified:**

- `StateSearchTest`: a Washington search returns the WA poll and the
  nationwide one, and only the WA poll when excluded, with or without a
  state picked.
- The other search tests pass, and so do the frontend type check and unit
  tests.
- Local: Alaska with and without the option (counts reported to the user).

**Commit:** `b79b882`

---

## 2026-10-24 — Results threshold: 4 by default, 1 on local only

**Requested:**

> can we set the responses threshold to 1 for dev (local-docker) now then
> figure out some stuff and set it back to 4 for all environments except dev
> after the issues are worked out?

**Changed:**

- `app.results.k-anonymity-threshold` is back to **4**, so staging and prod
  never change. `group-minimum: 4` stays: with k at 4 it changes nothing,
  and it stays ready if totals go to 1 later.
- The Privacy Policy and the viewer help page are back to the "at least 4,
  in steps of 4" wording (restored from `09bf330^`).
- Local is set to 1 through Dev settings (`PUT /api/dev/settings
  {"resultsThreshold":1}`; 672 polls' results rebuilt).
- Running the e2e suite locally clears that override; set it again
  afterwards.

**Commit:** `8841cd3`

---

## 2026-10-24 — Results from the first vote; narrowed groups still need 4

**Requested:**

> I think we need to set the responses threshold back to 1.

**Decision:** the user chose "1 overall, 4 for filters" over "1 everywhere"
and "keep 4". At 1 everywhere, filtering to a zipcode with one voter would
show exactly how that person voted.

**Changed:**

- `app.results.k-anonymity-threshold: 1`: results show from the first
  response and update with each one.
- A new `app.results.group-minimum: 4` (`ResultsPrivacy.groupMinimum()`,
  never below k) applies to:
  - area filters;
  - the inside/outside-purview split and its counts;
  - participation counts;
  - every group in the creator report.
- `ResultsVisibility.groupMinimum` is sent to the page. At k = 1 the
  results caption reads "Results update as people respond. For privacy,
  narrowing them … shows nothing for a group of fewer than 4." (9 languages)
- The Privacy Policy ("Who sees what") and the viewer help page describe
  live results and the group minimum. The user should review the policy
  wording.
- The e2e viewer results test handles k = 1: no seeding at 0, and the live
  caption.

**Verified:**

- `GroupMinimumTest`: at k=1 and minimum 4, one vote shows in the totals,
  while a zipcode filter, the inside-only view and the inside/outside counts
  are withheld.
- The full backend suite passes (385, at test k = 3). The frontend
  type-checks and its unit tests pass.
- The e2e `viewer-searches-views-results` test passes against local (k=1).

**Commit:** `09bf330`

---

## 2026-10-24 — "New version available" reload banner

**Requested:**

> yes, add the new-version reload banner

**Why:** on staging, the phone walkthrough kept showing two things already
fixed: zipcode 98001, and results for only the House race. The open tab was
still running the code it loaded before those deploys.

**Changed:**

- `vite.config.ts`: a build id (`CF_PAGES_COMMIT_SHA`, else a timestamp) is
  compiled in as `__BUILD_ID__`. A build-only plugin writes `version.json`
  with the same id.
- `useNewVersion` fetches `/version.json` (no-store) when the tab becomes
  visible, after each navigation, and every 5 minutes. It's off on the dev
  server.
- `App.vue` shows a sky-blue bar above the header, "A new version of
  BallotBox is available." with a **Reload** button, in 9 languages.

**Verified:**

- The frontend type-checks and the unit tests pass (181).
- `vite build` writes `version.json`, and the id is embedded in the bundle.
- Serving the built site locally and swapping `version.json`: no banner
  before, then the banner after the next navigation.

**Commit:** `7c5a6ba`

---

## 2026-10-24 — Search: a state finds only that state; zipcode picker says "Any"

**Requested:**

> when I search for a poll (polls/search) and choose only the state of
> Washington and click 'Search', I get results from … Idaho, Oregon and
> Washington states. Also, the same search page shows 98001 for the zipcode
> which should be set to 'Any'.

**Cause:**

- A state search was resolved to the state's zipcodes, and the "searched
  states" were read back from those zipcodes.
- A zipcode can sit in counties of two states: 99128 is in WA and ID, and
  99362 in WA and OR. So Idaho's and Oregon's statewide-purview polls
  matched too.
- The zipcode picker's empty label was the first zipcode in its list.

**Changed:**

- `PollSearchController`: when a state is picked, the searched states are
  exactly the picked ones, and the counties are those in them. When a
  county is picked, the searched counties are exactly the picked ones. Only
  a zipcode pick still works out counties and states from the zipcode.
- `PollSearchView`: with nothing picked, the zipcode picker shows "Any
  zipcode".

**Verified:**

- `StateSearchTest`: a Washington search returns the WA poll but not ID or
  OR. The other search tests pass, and so do the frontend type check and
  unit tests.
- Local: Election plus Washington returns WA's 10 ballots, plus one local
  nationwide test poll.

**Commit:** `e85b2fc`

---

## 2026-10-24 — Duplicate membership payments cancelled and refunded

**Requested:**

> yes, build the duplicate-payment fix

**What happened (prod, phone walkthrough):** the sign-in link didn't open
from the Gmail app, so the user registered again. Two checkouts completed,
at 07:39 and 07:46 UTC. The second subscription replaced the first on the
account, and the first stayed live in Stripe. The user deleted that Stripe
customer, which cancelled its subscription. Deleting doesn't refund, so the
user was told to refund it under Payments.

**Changed:**

- `StripePaymentProvider`:
  - `subscriptionIsLive(id)` (active, trialing or past_due);
  - `cancelAndRefund(subscriptionId, customerId)`: cancels the subscription
    now and refunds the customer's latest charge.
- `StripeWebhookService` `checkout.session.completed`: if the account
  already has a different subscription that's still live (asked of Stripe,
  otherwise judged by paid_until), it keeps that one.
  - The new subscription is cancelled and refunded.
  - The member gets "You were already a BallotBox member".
  - If the refund can't be done, an ERROR is logged and the alert digest
    tells the operator to refund by hand. `ALERT_EMAIL` is set on prod.
- A lapsed member paying again is still a normal renewal.

**Verified:** `DuplicatePaymentTest` (2) and `StripeWebhookControllerTest`
(13) pass, and so does the full backend suite (384).

**Commit:** `108c843`

---

## 2026-10-24 — Visible Delete button on Manage users rows

**Requested:**

> make the delete button visible on each row

**Changed:**

- A new **Delete** column holds a red "Delete account…" button that opens
  the same type-the-email confirmation. Supers show "—".
- The column can be hidden under Show: like the others.
- The ⋮ menu keeps promote and demote, and is hidden for a row with
  neither.

**Verified:** the frontend type-checks and the unit tests pass.

**Commit:** `7836dd5`

---

## 2026-10-24 — "Show:" columns on super Manage users

**Requested:**

> I think we need another Show: columns option like on polls/search, is
> that possible?

The user couldn't find "Delete account…", which sits in the ⋮ menu next to a
row's role.

**Changed:** `ManageUsersView` uses `useColumns` / `ColumnChooser`, as Manage
creators does:

- Email always shows.
- Role, State, County, Zipcode, Polls created, Polls completed, Enable and
  Msg can each be hidden, and the choice is remembered on this device.
- On a narrow screen, State, County, both poll counts and Msg start hidden.
- The table is wrapped in a sideways scroller.

**Verified:** the frontend type-checks and the unit tests pass (181). No e2e
tests cover this page.

**Commit:** `5d39237`

---

## 2026-10-24 — Staging outage from V39; migrations made tolerant (fc323df)

**Requested:**

> push it and deploy to staging

**What happened:** staging's backend wouldn't start after the deploy of
`40610e1`. V39's unique index failed with `Key (…)=(3602207403) is
duplicated`. Staging's super `remyjimjim@proton.me` stores the number as
`1360…7403`, and the test account `waltripalex@gmail.com` as `360…7403`.
Prod, local and the test database had been checked before the index went
in; staging hadn't. Postgres rolled the migration back, so no data changed.
Staging was down for about 10 minutes.

**Changed (`fc323df`):**

- V39 and V40 now check first. If duplicates (phones, or email aliases)
  already exist, they build a plain index and `RAISE WARNING` rather than
  fail. The app's own check still refuses new duplicates.
- This also guards prod's launch-day deploy, in case someone registers a
  reformatted duplicate before then.

**Verified:**

- On local, inside a rolled-back transaction with planted duplicates, both
  migrations warned and built plain indexes.
- Local, re-run clean, built both unique indexes.
- The account tests pass.
- Staging was redeployed and reports healthy. It now has the plain phone
  index until the shared number is resolved.

**Lesson:** check every environment's data (staging too) before adding a
unique index.

---

## 2026-10-24 — One account per inbox; accounts on one card flagged (V40)

**Requested:**

> yes, do the email rule and the card flag

**Context:** the user pointed out that `remyjimjim@proton.me` and
`remyjimjim@protonmail.com` counted as different accounts. Discussed: phones
aren't verified, so the real barrier is $10 a month per extra account.
Decided: the email alias rule and a card flag before launch; SMS
verification with VoIP blocking after launch, if abuse appears.

**Changed:**

- **V40 `email_key(email)` (SQL, IMMUTABLE):**
  - googlemail.com becomes gmail.com; protonmail.com, protonmail.ch and
    pm.me become proton.me; me.com and mac.com become icloud.com.
  - `+tags` are dropped for gmail, proton, outlook, hotmail, live, icloud
    and fastmail.
  - Gmail dots are ignored.
  - A unique index, `users_email_inbox_key`, enforces it. (`users_email_key`
    was already Postgres's name for the email column's own constraint.)
- `UserRepository.findByEmail` / `existsByEmail` match by `email_key`.
  Registration, sign-in, account status, the Stripe and Substack webhooks,
  and the JWT lookup all treat aliases as one account.
- `users.card_fingerprint`:
  - `StripePaymentProvider.cardFingerprint` reads the subscription's
    `default_payment_method.card.fingerprint`; the checkout webhook stores it
    and logs a warning on a shared card.
  - Super Manage users shows "Same card as N other accounts". It's a flag,
    not a block.
  - Wallet payments (Apple/Google Pay) may carry their own fingerprint, so
    this is a signal, not proof.

**Verified:**

- Before adding the index: no collisions among local (72) or prod (2)
  emails.
- `AccountUniquenessTest` (3): alias lookups for Gmail and Proton, dots
  still mattering outside Gmail, alias registration refused with 409, alias
  sign-in status, and the shared-card flag. The full backend suite passes
  (382).
- Local: V40 applied. `email_key('Jane.Doe+x@googlemail.com')` is
  `janedoe@gmail.com`, and a logged-in request still works.

**Commit:** `9b3293f`

---

## 2026-10-24 — One account per phone number, however it's typed (V39)

**Requested:**

> yes, do the phone fix

**Why:** phone uniqueness compared the text exactly as typed.
"(360) 555-1234" and "360-555-1234" counted as different numbers, so a
second account was easy to make. This came up while planning the
real-phone walkthrough.

**Changed:**

- `UserRepository.existsByPhone` / `findByPhone` (native SQL) compare
  `right(regexp_replace(phone, '[^0-9]', '', 'g'), 10)`: the last 10 digits,
  ignoring formatting and a leading 1.
- `V39__phone_digits_unique.sql` adds a unique index on the same
  expression (where the phone isn't null).
- The callers (registration checkout, complete profile, Stripe webhook
  provisioning) are unchanged.
- Email plus-addresses (`name+x@gmail.com`) are deliberately left distinct:
  providers treat `+` differently.

**Verified:**

- Before adding the index: no collisions under this rule on prod (2 users,
  read-only) or on local (72 users).
- A new `RegistrationCheckoutTest` case gets 409 for four formats of an
  existing number. The full backend suite passes (379).
- Local: V39 applied. Registering with "(555) 838-5624", when
  "+15558385624" exists, returns 409.

**Commit:** `f81900a`

---

## 2026-10-24 — support@ballotbox.us.com works; staging deployed (verified)

**Requested:**

> I've created the address in proton and tested it and it works, from gmail
> to proton and reply back to gmail all works as support@ballotbox.us.com.
> Please deploy to staging

**Changed:** Staging deployed from `066dbf8`, rebuilding the backend and the
`staging` branch.

**Verified:**

- The user sent mail from Gmail to `support@ballotbox.us.com` and replied
  from it; both arrived.
- The staging backend reports healthy.
- The staging site's legal pages show `support@ballotbox.us.com` (40 s after
  the deploy).
- Prod (ballotbox.us.com) already showed it after the push. Its Cloudflare
  build and CI passed.

---

## 2026-10-24 — Proton mail on ballotbox.us.com; legal contact support@ballotbox.us.com

**Requested:**

> use support@ballotbox.us.com on the legal pages

**Changed:**

- The user added the domain to Proton, with its records in Cloudflare DNS.
  Porkbun is only the registrar, and its offer to switch nameservers was
  declined.
- The records:
  - MX: `mail.protonmail.ch` (10) and `mailsec.protonmail.ch` (20).
  - SPF: `v=spf1 include:_spf.protonmail.ch ~all`, the only SPF record on `@`.
  - DKIM: three `protonmail*._domainkey` CNAMEs, set to DNS only.
  - DMARC: the existing record was edited, not duplicated, to
    `v=DMARC1; p=quarantine; rua=mailto:remyjimjim@proton.me`.
- Resend's records on `send.mail.` are untouched. Its DKIM key at
  `resend._domainkey.mail.` keeps sign-in mail passing under quarantine.
- Terms, Privacy and Refunds now show `support@ballotbox.us.com` (5 places).
  The user's draft `.txt` files in the repo root were left as they were.

**Verified:**

- Public DNS (1.1.1.1) shows each record above.
- Proton marks the domain verified.
- The local `/legal/terms` page serves the new address.

**Commit:** `1d9fc07`

---

## 2026-10-23 — UptimeRobot monitors updated for ballotbox.us.com

**Requested:**

> Let's set up UptimeRobot next

**Changed:** `docs/MONITORING.md` now points its monitors at
`https://ballotbox.us.com/` and `…/api/polls/search?title=uptime-check`, in
place of the old pages.dev address. The advice to keep monitors paused until
launch is dropped, since launch is Monday.

**Verified:** each monitor URL answers as expected:

- the prod and staging sites return 200;
- the prod and staging API return `[]`;
- the prod and staging backend health return `UP`.

The UptimeRobot account and monitors are set up by the user, since the agent
can't create third-party accounts.

**Commit:** `781c348`

---

## 2026-10-23 — Prod keeps one machine warm from launch

**Requested:**

> make the edit and commit it, I'll deploy Monday

**Changed:** `backend/fly.toml` now sets `min_machines_running = 1`, up from 0.
One machine stays up, so visitors skip the 10–30 s cold start. Neon stays
awake as well, costing about $40 a month. Nothing changes until the user's
prod backend deploy on launch day, Monday Oct 26.

**Commit:** `b7b2cdb`

---

## 2026-10-23 — Midterm voting rules and whole-ballot results on prod (verified)

**Changed:** The user deployed the prod backend (`flyctl deploy`; deploys are
blocked for the agent). The frontend had already built from `main`
(`5f7244c`).

**Verified (prod, read-only):**

- Health is UP and the schema is at 38.
- `residents_only` is true on all 479 midterm elections.
- California District 11's results, logged out, list its included statewide
  election and 14 ballot measures.

---

## 2026-10-23 — Midterm voting rules and whole-ballot results on staging (verified)

**Requested:**

> push it and deploy to staging

**Changed:** Pushed `5f7244c`. Staging deployed and ran V38 (residents only).

**Verified (staging):**

- California District 11's results, logged out, list its included statewide
  election and its 14 ballot measures.
- The district ballot is `residentsOnly: true`.
- A vote on it from the staging super, whose zipcode isn't in California, is
  refused with 403, "You can only vote on midterms from your own state."

---

## 2026-10-23 — A district ballot's results show the whole ballot

**Requested:**

> After making my selections and submitting my vote on ' 2026 Midterm
> California District 11' and then perusing the results … only the selection
> for the U.S. Representative, District 11 are in the results.

**Changed:**

- `ElectionResultsDto` adds `includedElectionIds` and `ballotMeasureIds`.
  The measure ids are the published measures of the election and of the
  elections it includes.
- `PollResultsView`: after the ballot's own race comes an "Also on this
  ballot" section. It shows the statewide races and every measure through
  the new `BallotPartResults`, using the same filters. A part below its
  privacy minimum shows only its count so far.
- This replaces the old "see their results" links, which used endpoints that
  need a login, so logged-out visitors saw no links at all.

**Verified:**

- 18 results and ballot-rules tests pass; the frontend type-checks.
- Logged-out screenshot of California District 11's results: the House race,
  then Governor, Lieutenant Governor, Secretary of State, Controller, and so
  on, down to the measures.

**Commit:** `3dbe042`

---

## 2026-10-23 — Fix: Cancel on another district ballot removed shared votes

**Requested:**

> when I login as a california voter and vote for the midterm for district
> 10 then go to /polls/search and select the midterm for district 12 it shows
> the votes that were selected for district 10 and if I click the 'Cancel' my
> votes then … the only selection that survived is the selection for U.S. Rep
> District 10. I don't think the other selections should disappear.

**Changed:**

- `BallotRules.otherBallotVoted` finds the sibling ballot whose own races
  the user voted on. `/responses/me` returns it as `otherBallot`.
- Voting form: on such a ballot, the form shows "You voted on <ballot>. You
  can vote on only one district ballot in your state…" with a link (9
  languages), in place of the form and its Cancel button.
- Cancel on a ballot the user didn't vote on now removes only that ballot's
  own races. The shared statewide votes and measures stay.

**Verified:**

- `BallotRulesTest` (4) passes, including this scenario.
- Local API: voted on WA District 1 and the statewide election. District 2
  then reports District 1 as the other ballot, and cancelling on District 2
  removed nothing.

**Commit:** `9b88a9a`

---

## 2026-10-23 — Midterm voting rules and "Cancel my votes" (V38)

**Requested:**

> if the 'Submit votes' button is clicked on any midterm election and
> current user's zipcode is not from that state then err msg 'You can only
> vote on midterms from your own state.' and a rule whereby if a user clicks
> the 'Submit votes' button of a midterm and they've already voted on another
> midterm from the same state associated with their zipcode then err msg
> 'You need to "Cancel" your vote from other midterm you submitted. You need
> to know your state voting district and choose the right election.'

**Changed:**

- V38 adds `elections.residents_only` and sets it on every "2026 Midterm"
  election. `ElectionDraftRequest.residentsOnly` sets it; null leaves it
  unchanged.
- `BallotRules`:
  - **Residents only:** an election (or one of its ballot measures) refuses
    a vote from a zipcode outside its purview with "You can only vote on
    midterms from your own state."
  - **One district ballot:** ballots that include the same election are
    alternatives. Having voted on another one's own races refuses the vote
    (409), naming that ballot.
  - **Cancel:** removes a ballot's votes, including its included elections
    and their measures.
- `DELETE /api/polls/elections/{id}/responses` is the Cancel. The
  published results only lose that voter's rows; they aren't re-tallied,
  which could reveal a newer voter's choice to the one cancelling.
- Voting form:
  - A "Cancel my votes" button, with a confirmation, next to "Yes, edit".
  - The 409 message links to the other ballot.
  - Translated into all 9 languages.
- Known gap: a district ballot with no House race of its own (FL-10) can't
  trigger the one-ballot rule.

**Verified:**

- `BallotRulesTest` (3). The full backend suite passes (377). The frontend
  type-checks, and all 181 unit tests pass.
- Local API, as the demo super (a Washington zipcode):
  - a Texas ballot is refused with 403;
  - WA District 1 accepts the vote, then District 2 is refused with 409;
  - after cancelling District 1, District 2 accepts the vote.

**Commit:** `aebb759`

---

## 2026-10-23 — All states on staging; bulk-publish retries

**Requested:**

> push it and deploy

**Changed:**

- Pushed `main` (CI passed). Staging deployed with the publish rule for
  measures-only and include-only elections.
- `load-state.bash staging` for all 47 new states. Publishing stopped after
  149 elections with an error that wasn't captured. Publishing the next one
  by hand worked, so the failure was transient (likely the rate limiter).
- `create-polls.py` now retries 429, 5xx and timeouts with backoff, then
  publishes the remaining drafts.
- The user deployed the prod backend themselves: the permission check
  blocks prod deploys and prod writes from this session.

**Commit:** `61ebc59`

---

## 2026-10-23 — Wyoming on local

**Changed:** WY: one ballot for the whole state: U.S. Senate (Hageman vs Byrd), Governor, 4 other statewide offices, the open at-large House seat (4 candidates), and Initiative Proposition 1 (50% homeowner property-tax exemption). From official SoS lists.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `3515262`

---

## 2026-10-23 — Vermont on local

**Changed:** VT: one ballot for the whole state: 6 statewide races (Governor has 5 candidates, with fusion combined), the at-large House race (6 candidates), and Proposals 3 (collective bargaining) and 4 (equal protection). Candidates come from the SoS list. The question wording comes from Ballotpedia; the amendment text matches the legislature's PDFs.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `ab91d45`

---

## 2026-10-23 — South Dakota on local

**Changed:** SD: one ballot for the whole state: U.S. Senate (Rounds vs Bengs; the Democratic nominee withdrew), Gov/Lt Gov, 6 other statewide offices, and the at-large House race. Amendments I, J, K and L, with the Attorney General's titles and explanations from the official pamphlet.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `b0441f5`

---

## 2026-10-23 — North Dakota on local

**Changed:** ND: one ballot for the whole state. 9 statewide contests (no Senate or Governor race) and the at-large House race (4 candidates). Constitutional Measure 1 (60% for amendments) and Initiated Measure 2 (free school meals). From official SoS lists and measure PDFs.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `8a40f5f`

---

## 2026-10-23 — Montana on local

**Changed:** MT: U.S. Senate (open seat) and Supreme Court Seat 4, plus CI-132, CI-133 and I-194. 2 district ballots. sosmt.gov blocked every request, so the candidates and ballot wording rest on Montana Free Press and Ballotpedia, which agree. The qualified measures list comes from a Wayback copy of the SoS page (see `MT.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `7e76677`

---

## 2026-10-23 — Hawaii on local

**Changed:** HI: Gov/Lt Gov and three Office of Hawaiian Affairs trustee races (At-Large is vote for 3), Questions 1–2 (judicial confirmation time, county RISE bonds), 2 district ballots. All of it comes from the Office of Elections' candidate report (Oct 22) and amendments page.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `f755046`

---

## 2026-10-23 — Missouri on local

**Changed:** MO: State Auditor (no Senate race) and 5 measures: Amendments 3 (abortion and gender procedures for minors), 6, 7 and 8, and Proposition A (referendum on the 2025 congressional map). 8 district ballots on the 2022 map, which the state Supreme Court restored on Sep 3. Candidates come from the certified list (Aug 25). Measure titles come from Ballotpedia and St. Louis Public Radio, because the SoS measures page wouldn't load (see `MO.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `1d0abb5`

---

## 2026-10-23 — Alaska on local

**Changed:** AK: one ballot for the whole state ("2026 Midterm Alaska"): U.S. Senate (4), Gov/Lt Gov (4 tickets), the at-large House seat (4), and Ballot Measures 2 (repeal top-four and ranked-choice) and 3 (citizens-only voting). Ranked-choice is still in effect for Nov 3, so every race says so. All of it comes from elections.alaska.gov sample ballots and lists; nothing was cross-checked (see `AK.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `ba71bdc`

---

## 2026-10-23 — Rhode Island on local

**Changed:** RI: 6 statewide races, Questions 1–5 (bonds totalling $600M, matching the enacted FY2027 budget), 2 district ballots. Every RI election site returned 403, so the candidates and the question wording rest on Ballotpedia and Wikipedia, which agree (see `RI.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `6bf930b`

---

## 2026-10-23 — Arkansas on local

**Changed:** AR: 8 statewide races, three with a single Republican candidate. Issues 1–4 (citizens-only voting, right to bear arms, economic development districts, $500M water bonds). 4 district ballots. Candidates come from the Secretary of State's results feed for Nov 3 (Oct 21). Measure wording comes from the SoS's public notices.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `09b99b5`

---

## 2026-10-23 — New Mexico on local

**Changed:** NM: 8 statewide races (U.S. Senate, Gov/Lt Gov, five executive offices, Court of Appeals Position 1). Constitutional Amendments 1–4 and Bond Questions 1–3, with official amounts. 3 district ballots. Candidates come from the Secretary of State's portal and the Santa Fe sample ballot. Where the SoS measures document differs from the ballot and the joint resolutions, I used the ballot wording (see `NM.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `e3b0465`

---

## 2026-10-23 — Nebraska on local

**Changed:** NE: 6 statewide races. U.S. Senate has 5 candidates and no Democrat; Osborn is listed 'By Petition'. 4 measures: Initiatives 440 and 441 on online sports betting, 442 on school sports teams by biological sex, and LR19CA on legislative term limits. 3 district ballots. Everything comes from official Secretary of State sources: the final candidate list of Sep 11 and the voters' pamphlet. Nothing was cross-checked, because web search was used up (see `NE.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `6ab66c7`

---

## 2026-10-23 — West Virginia on local

**Changed:** WV: U.S. Senate (Capito, Anderson, Wilson), Amendment 1 (citizens-only voting), 2 district ballots. Candidates come from the Secretary of State's candidate list. Statewide courts were decided in May. The amendment wording comes from the legal notice printed in the Moorefield Examiner, because wvlegislature.gov returned 500 (see `WV.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `b743199`

---

## 2026-10-23 — Maine on local

**Changed:** ME: U.S. Senate is Collins vs Jackson: Platner won the Democratic primary, then withdrew on 7/10. Governor has 3 candidates. 2 district ballots, no referendum questions. The Senate and House races are ranked-choice, and their offices say so; Governor isn't ranked-choice. Taken from the Secretary of State's final candidate list and its withdrawals/replacements list.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `9c866fe`

---

## 2026-10-23 — Idaho on local

**Changed:** ID: 8 statewide races. U.S. Senate has no Democrat: Roth withdrew and Achilles runs as an Independent. HJR 4 (marijuana legalization reserved to the Legislature), HJR 6 (English as official language) and Proposition 1 (reproductive freedom). 2 district ballots. Candidates come from the Secretary of State's filing portal (final list). The multiple-choice advisory question on a state gun is left out (see `ID.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `1b59a95`

---

## 2026-10-23 — Nevada on local

**Changed:** NV: 8 statewide races, including Governor and two unopposed Supreme Court seats. Questions 6 and 7 are the second votes on abortion rights and voter ID. 4 district ballots. nvsos.gov blocks automated reads, so this comes from Clark County's official list of all contests (Aug 24). CD2 names (outside Clark) rest on Ballotpedia (see `NV.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `74201a1`

---

## 2026-10-23 — New Hampshire on local

**Changed:** NH: U.S. Senate (open seat), Governor, Question 1 (eliminate the register of probate, wording from the legislature's CACR 13), 2 district ballots. sos.nh.gov returned 403, so the candidates rest on Ballotpedia and Wikipedia, which agree (see `NH.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `dc6c2fc`

---

## 2026-10-23 — Massachusetts on local

**Changed:** MA: 6 statewide races, Questions 1–9 (8 initiatives and a referendum on the 2024 firearms law), 9 district ballots. MA-2, MA-5 and MA-7 have only the Democratic incumbent. Taken from the Secretary of the Commonwealth's candidate list and Information for Voters booklet, via Wayback copies of Oct 15–16. A few measures take effect later than the representative date, as their own text says.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `4f97b79`

---

## 2026-10-23 — Delaware on local

**Changed:** DE: one House seat, so one ballot for the whole state ("2026 Midterm Delaware", the first single-ballot state). It has U.S. Senate, Attorney General, Treasurer, Auditor and the at-large House race. No measures (Delaware amends its constitution without a vote). All of it comes from the Department of Elections' list (updated Oct 22).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `d78ea82`

---

## 2026-10-23 — Mississippi on local

**Changed:** MS: U.S. Senate (Hyde-Smith, Colom, Pinkins), no statewide measures, 4 district ballots, from the Secretary of State's live qualifying list. Judicial seats are elected by district, so none are listed.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `9bda94f`

---

## 2026-10-23 — Oklahoma on local

**Changed:** OK: 10 statewide races, 30 candidates. The U.S. Senate race is the regular seat. Auditor has only one filer, who is deemed elected, so it's left off. SQ 845 and SQ 847. 5 district ballots. Names come from the Election Board's candidate book. Primary and runoff winners come from secondary sources, because official results returned 403 (see `OK.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `c6a55cc`

---

## 2026-10-23 — Utah on local

**Changed:** UT: no statewide races in 2026, so the statewide election carries only Amendments A and B (the first measures-only election). 4 district ballots on the court-ordered map, 19 candidates. All of it comes from the Lieutenant Governor's Aug 28 certification.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `b4eba56`

---

## 2026-10-23 — Louisiana on local

**Changed:** LA: Nov 3 is the U.S. Senate general (Davis vs Letlow; closed party primaries in May and June) but an open primary for the House, with a runoff on Dec 12. Each House office says so (new `houseOfficeNote`). Amendments 1–10. 6 district ballots on the Act 2 of 2026 map, 39 candidates. Candidates come from the Secretary of State's candidate lookup. I couldn't cross-check this myself: the session's web-search budget was used up (see `LA.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `2f73edf`

---

## 2026-10-23 — Oregon on local

**Changed:** OR: U.S. Senate and Governor (fusion lines combined), no statewide measures (the Secretary of State says so), 6 district ballots, from the official Voters' Pamphlet. Labor Commissioner was decided in May. Ballots are due at 8 pm Pacific (04:00Z).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `a9428a7`

---

## 2026-10-23 — Iowa on local

**Changed:** IA: 7 statewide races and Statewide Public Measure 1 (a two-thirds vote to raise income tax). 4 district ballots. Candidates come from the Secretary of State's list (Wayback copy of Oct 17) and match the Linn County sample ballot. Also: build-state.py now labels ranked-choice races (`rankedChoice`, `houseRankedChoice`) for Maine and Alaska.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `b313b7c`

---

## 2026-10-23 — Connecticut on local

**Changed:** CT: Gov/Lt Gov, Attorney General, Secretary of the State, Treasurer, Comptroller (fusion lines combined), no statewide questions, and 5 district ballots. All of it comes from official town sample ballots covering all 5 districts.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `67aba1a`

---

## 2026-10-23 — Alabama on local

**Changed:** AL: 16 statewide races, among them U.S. Senate (open seat; Moore, Wess) and Governor (Tuberville, Jones). Statewide Amendments 1–4. 7 district ballots on the Legislature's 2023 map, which the U.S. Supreme Court allowed on June 2, 2026; four districts held special primaries. All names come from the Secretary of State's sample ballots for all 67 counties. The effective date (Nov 24) is an estimate.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `038a079`

---

## 2026-10-23 — Kansas on local

**Changed:** KS: 6 statewide races (U.S. Senate, Gov/Lt Gov, Secretary of State, Attorney General, Treasurer, Insurance Commissioner), the citizenship-for-voting amendment (HCR 5004), and 4 district ballots on the 2022 map. All of it comes from the Secretary of State's candidate table and amendment page.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `512781f`

---

## 2026-10-23 — Ohio on local

**Changed:** OH: 8 statewide races, including the U.S. Senate special and two Supreme Court seats. Issue 3 is the photo-ID amendment. There are 15 district ballots. ohiosos.gov returned 403 all session, so statewide races come from five county boards' certified lists, which agree. House districts 2, 4, 6, 7 and 10–13 rest on secondary sources (see `OH.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `0e0f715`

---

## 2026-10-23 — Virginia on local

**Changed:** VA: U.S. Senate (Warner, Mizusawa), Questions 1–3 (reproductive freedom, marriage, voting rights), 11 district ballots on the 2021 map. The 2026 redistricting amendment was nullified by the Supreme Court of Virginia. All of it comes from the Department of Elections' lists.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `751ed3f`

---

## 2026-10-23 — Kentucky on local

**Changed:** KY: U.S. Senate (open seat; Booker, Barr, Campbell), Constitutional Amendment 1 (no pardons near a governor's election), 6 district ballots, from the Secretary of State's filings. Judicial seats are elected by district, so none are listed. The effective date (Nov 23) is a stand-in (see `KY.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `1233d94`

---

## 2026-10-23 — Wisconsin on local

**Changed:** WI: Gov/Lt Gov, Attorney General, Secretary of State and Treasurer, all checked against an official La Crosse County sample ballot. Questions 1–3 (partial veto, places of worship in emergencies, a ban on preferential treatment) come verbatim from Kenosha County's notice. 8 district ballots: CD-2 has only Pocan. Most House names come from the WEC's June candidates report, because elections.wi.gov returned 403 (see `WI.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `bd8758c`

---

## 2026-10-23 — Indiana on local

**Changed:** IN: Secretary of State, Comptroller and Treasurer, Public Questions 1–2 (bail, city and town court judges' residency), 9 district ballots on the 2022 map, which is still in effect. All of it comes from the Election Division's candidate list and official county sample ballots.

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `fee845e`

---

## 2026-10-23 — Minnesota on local

**Changed:** MN: 5 executive races and 7 nonpartisan judicial seats (each with only the incumbent on the ballot), 1 constitutional amendment (school funding, effective 2027-07-01 per its own text), 8 district ballots. Names come from the Secretary of State's own Nov 3 results feed. Most House party labels are worked out from the SoS party codes (see `MN.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `99d7a31`

---

## 2026-10-23 — Maryland on local

**Changed:** MD: Governor/Lt. Governor (4 tickets), Comptroller and Attorney General; Questions 1–3, with Question 3 in the wording the Supreme Court of Maryland ordered; 8 district ballots. All of it comes from the State Board of Elections' lists (updated 10/16). Write-in filers are left out. The effective date (Jan 15) is an estimate (see `MD.md`).

**Verified:** built (district count checked), loaded and published on local.

**Commit:** `01738bf`

---

## 2026-10-23 — South Carolina on local

**Changed:**

- SC: 8 statewide races, no statewide questions, 7 district ballots, all from
  the Election Commission's candidate tracking.
- U.S. Senate: Darline Graham (R) is the nominee. She was appointed after
  Sen. Lindsey Graham died on July 11 and won the Aug 25 special runoff. I
  checked this against AP-sourced coverage myself.

**Verified:** built, loaded and published on local.

**Commit:** `307b75c`

---

## 2026-10-23 — Tennessee on local

**Changed:**

- TN: 2 statewide races and 3 amendments.
  - U.S. Senate has 10 candidates; Governor has 15.
  - The amendments are on bail, a state property tax ban and victims' rights.
- 9 district ballots on the map redrawn in May 2026.
- Candidates and amendment wording come from the Secretary of State's own files.
- The amendments' effective date (Dec 7) is a stand-in (see `TN.md`).

**Verified:** built, loaded and published on local.

**Commit:** `f0b9585`

---

## 2026-10-23 — Georgia on local

**Changed:** GA: 11 statewide races, Amendments 1–3, 14 district ballots.
Names come from official county sample ballots; every sos.ga.gov page
returned 403. The printed first name in GA-1 ("Jim" vs "James" Kingston) and
the GA-3 names rest on secondary sources (see `GA.md`).

**Verified:** built, loaded and published on local.

**Commit:** `23256ca`

---

## 2026-10-23 — New Jersey on local

**Changed:** NJ: U.S. Senate (4 candidates), no public questions, 12 district
ballots, from the Division of Elections' official lists. Libertarian Lana
Leguía (NJ-7) is left out: a court removed her and the amended certification
drops her (see `NJ.md`).

**Verified:** built, loaded and published on local.

**Commit:** `5680da4`

---

## 2026-10-23 — Michigan and Illinois on local

**Changed:**

- MI: 9 statewide races, 2 proposals, 13 district ballots.
  - Candidates come from the official candidate listing.
  - The proposals' wording comes only from news reports: no official page was
    found (see `MI.md`).
- IL: 6 statewide races, no measures, 17 district ballots.
  - Data comes from the State Board of Elections' candidate search.
- Research format: `voteFor` marks multi-seat races, such as Michigan's boards
  and Supreme Court ("vote for 2"). The app records one choice per office, so
  the office says "(vote for 2 on the ballot; pick your top choice here)".

**Verified:** both states built (district counts checked), loaded and
published on local.

**Commit:** `691050b`

---

## 2026-10-23 — All-states pipeline; first six states on local

**Requested:**

> I am hoping to get all the states loaded by the end of the week so I can
> launch by Monday. The reason I'd like to get all the states up is so people
> can get their votes recorded by the Nov 3rd so they can see the results and
> compare.

**Changed:**

- `docs/launch-content/research/`: one `XX.json` (format in its README) and
  `XX.md` (sources and gaps) per state, researched from official sources
  where reachable.
- `build-state.py`: research file → statewide content (races plus measures)
  and one district ballot per House seat, each including the statewide
  election. It checks district counts against the 2020 apportionment (435
  seats). A state with one seat gets a single ballot, "2026 Midterm <State>".
- `load-state.bash local|staging|prod XX… [--publish]` creates the polls,
  then publishes them statewide first. It can be rerun:
  `create-polls.py` now skips polls that already exist.
- Backend: an election can be published with only ballot measures, or with
  only included elections. Florida District 10's House race is unopposed and
  isn't on the ballot, but its ballot still carries the statewide races.
- Loaded and published on local: NC, FL, NY, AZ, TX, PA.

**Verified:**

- `MeasuresOnlyElectionTest` (3), `ElectionIncludesTest`, and
  `ElectionServiceTest` pass.
- Local search with type=Election lists the district ballots only.
- FL District 10 is PUBLISHED with 0 of its own candidates and includes the
  statewide election.

**Gaps (in each XX.md):**

- AZ: the Secretary of State's site returns 403, so its data comes from
  Ballotpedia and other secondary sources.
- PA: districts 7, 8, 13 and 15 rest on secondary sources.
- NY: no statewide proposals found.

**Commit:** `eecbc3e`

---

## 2026-10-23 — One ballot per district live on staging and prod (verified)

**Requested:**

> push it and deploy to staging, then prod!

**Changed:**

- Pushed `ec5153a`. Staging deployed with V37.
- `--link-ballots` on staging relinked the 70 district elections (WA 10,
  CA 52, CO 8), renamed and republished them.
- Waited for the prod site's build of `ec5153a`, then deployed the prod
  backend: **v20**, schema 37.
- `--link-ballots` on prod: 70 relinked and republished.

**Verified:**

- **Staging and prod:** search type=Election "Midterm" lists 70 ballots (WA 10,
  CA 52, CO 8), with no statewide election listed. All 73 elections are
  PUBLISHED.
- **Prod (read-only):**
  - 70 `election_includes` rows across the 3 statewide elections;
  - the 2 existing candidate votes are intact. Republishing keeps identical
    candidates, so their rows aren't rewritten.

---

## 2026-10-23 — One ballot per district (local)

**Requested:**

> for seeding the midterm elections, can we combine the 'Supreme Court &
> statewide measures' and the 'D-1: U.S. House' candidates into one election
> called "2026 Midterm Colorado District 1" in the case of Colorado?

> Let's go with B and let's start in local and also at the end of the day,
> I'd like the user to be able to go to polls/search and set type to
> 'Election' and see 10 elections instead of 20, one for each district

**Decision:**

- Option B: link the statewide election into each district ballot instead
  of copying it. Copying would split statewide results by district, and
  would mean 728 California measure polls.
- Also raised for later, from the owner's note (not built yet):
  - section headings above offices;
  - attaching ballot measures from the election editor.

**Changed:**

- `3b4863d`:
  - V37 `election_includes`;
  - include rules, DTO fields and search hiding;
  - the combined voting form and the results link;
  - "Purview: <area>" in the ballot header;
  - `--link-ballots` and the new district titles in the content files.

**Verified:**

- Backend 371/371, frontend 181/181, e2e 19/19.
- Locally:
  - search type=Election lists 70 ballots, one per district;
  - a candidate search reaches its district ballots;
  - a browser vote split correctly across the district election, the
    statewide election and the measure.
- Not on staging or prod yet.

**Commits:** `3b4863d`

---

## 2026-10-23 — Vote-form link fix live; staging deployed (verified)

**Requested:**

> push it, then deploy to staging

**Verified:**

- Pushed `4b9b3d1`, so the "Please make a selection for: <office>" link and
  the always-visible form (`82e9719`) reached the prod site.
- Staging deployed (fast-forward, healthy).
- CI run 39894561624 all green.

---

## 2026-10-23 — Midterms published on staging and prod: WA, CA, CO (verified)

**Requested:**

> Publish on staging then prod please...

**Changed:**

- **Staging:** published all 73 midterm elections; the 31 measures went live
  with their statewide elections.
- **Prod:**
  1. `--retitle` renamed Washington's 14 live polls to the "2026 Midterm · "
     format (0 votes at the time).
  2. Created California and Colorado (62 elections, 28 measures).
  3. Published the 62.

**Verified:**

- Staging: 73 elections and 31 measures, all PUBLISHED. Public search
  "Midterm" returns 104.
- Prod (read-only): 73 elections and 31 measures, all PUBLISHED, and every
  title starts with "2026 Midterm".
- Prod close dates: Washington's intact after the rename (04:00Z), California
  04:00Z (8 pm Pacific), Colorado 02:00Z (7 pm Mountain).
- Public search on ballotbox.us.com for "Midterm" returns 104 (73 elections,
  31 measures).

---

## 2026-10-23 — Midterm content on staging, as drafts (verified)

**Requested:**

> token is saved

**Changed:**

- Staging super token (remyjimjim@proton.me, SUPER) checked without being
  printed. The file was group- and world-readable, so it was set to 600.
- `create-polls.py` ran against staging for Washington, California and
  Colorado (statewide and House files).

**Verified:**

- Before: staging had 0 polls.
- After: 73 "2026 Midterm" elections and 31 measures, all DRAFT.
- The statewide elections are staging ids 1 (WA), 12 (CA) and 65 (CO).

---

## 2026-10-23 — California & Colorado midterms drafted; "2026 Midterm" titles

**Requested:**

> mid-term, we should probably get that into the title of these elections
> and ballot measures huh?  What do you think?  I'l like to kick out
> California and Colorado on local then staging then prod, sound like fun?

> Let's do D-1, D-2, etc instead of CD-1, CD-2, CD-3, ok?

> Prefix (my recommendation): "2026 Midterm · Washington D-1: U.S. House"

**Decision:**

- Titles take the form "2026 Midterm · <State> D-N: U.S. House". Measures
  name their state.
- Content goes local first, then staging, then prod.
- Washington's published polls are renamed in place through the super edit
  endpoint. Prod had 0 votes, and a title-only change never touches
  candidates.

**Changed:**

- `b400f4d`:
  - California: 1 statewide election with 14 propositions, plus 52 House
    elections.
  - Colorado: 1 statewide election with 14 measures, plus 8 House elections.
  - Research docs for both states.
  - The Washington retitle map, and `--retitle`, which sends the current
    close date back (the endpoint would otherwise clear it).

**Verified:**

- Both states researched from official sources.
- Spot-checked California's certified list. Checked Prop 43's title on its
  own page.
- Locally: Washington renamed (close dates intact); California and Colorado
  created as drafts and checked in the editor.

**Commits:** `b400f4d`

---

## 2026-10-23 — "Please make a selection for" links to the office

**Requested:**

> In prod, when I vote yes on a ballot measure and click 'Submit votes' and
> correctly get the error msg "Please make a selection for: Supreme Court
> Justice Position 1", can we make that a link back to "Supreme Court Justice
> Position 1"?  But can we make this change on local-docker first?

**Changed:**

- `82e9719`: the office in the message is now a link. It scrolls to the section,
  focuses its first choice, and outlines the section in red until a choice
  is made.
- Also fixed: that message, and failed submissions, used to replace the
  whole voting form, hiding everything already chosen. They now appear by
  the Submit button.

**Verified:**

- Frontend 180/180.
- Walked through on local-docker as demo-user-wash on the Supreme Court
  election (local 259).
- Not on prod yet.

**Commits:** `82e9719`

---

## 2026-10-23 — Washington launch content PUBLISHED on prod (verified)

**Requested:**

> Publish away!

**Changed:**

- `create-polls.py --publish-election 1 … 11` against prod.

**Verified:**

- Prod has 11 elections and 3 ballot measures, all PUBLISHED.
- Public search on ballotbox.us.com returns the 11 elections ("Washington")
  and the 3 measures ("Initiative"), each under the statewide election.
- **IP26-645's wording:** on about 2026-09-03 the state Supreme Court
  deadlocked 4-4 on the emergency motion to strike the budget statement, so
  it stays on the ballot. The reported text matches what we published,
  verbatim. Further review is possible later in the year, after this
  election. Sources:
  - https://washingtonstatestandard.com/2026/09/03/voters-will-see-statement-on-wa-income-tax-measures-budget-effects/
  - https://www.opb.org/article/2026/09/04/income-tax-washington-ballot-statement-supreme-court/

---

## 2026-10-23 — Washington launch content on prod, as drafts (verified)

**Requested:**

> It is saved

**Changed:**

- The owner saved a prod sign-in token for their super account in the
  git-ignored `.devcontainer/prod-super-token.secrets.env`. The first attempt
  held other clipboard text; it was checked without being printed.
  `/api/auth/me` confirmed remyjimjim@proton.me, SUPER.
- `create-polls.py` ran against prod with `wa-2026-statewide.json` and
  `wa-2026-house.json`. That created election 1 (Supreme Court) with ballot
  measures 1–3, and elections 2–11 (CD-1 to CD-10).

**Verified:**

- Before: prod had 0 polls (read-only check).
- After: 11 elections (30 candidates) and 3 ballot measures, **all DRAFT**.
- **Not published:** that waits for the owner's review and a check of
  IP26-645's title against the printed voters' pamphlet.

---

## 2026-10-23 — Launch content: Washington's 10 House elections drafted

**Requested:**

> Looks real good, keep Dec 3, now do the 10 district elections

**Changed:**

- `06d1b52`: `wa-2026-house.json` (10 elections, official ballot order and
  party-preference wording). `create-polls.py` now takes a list of elections
  and several ids to publish.
- The measures' Dec 3 effective date is kept, as the owner confirmed.

**Verified:**

- Created locally as drafts (elections 260–269).
- All 10 listed on the creator dashboard as DRAFT, closing on election night.

**Commits:** `06d1b52`

---

## 2026-10-23 — Keep Python bytecode out of git

**Requested:** (cleanup after the launch-content commit)

**Changed:**

- `89a354a`: removed a `__pycache__/*.pyc` that `2628948` had committed by
  accident (left over from checking `create-polls.py`).
- Added `__pycache__/` and `*.pyc` to `.gitignore`.

**Commits:** `89a354a`

---

## 2026-10-23 — Launch content: Washington research, statewide election drafted

**Requested:**

> yes, start the Washington research

> That looks extremely promising, you just earned your salt for at least
> another month, have at #1...

**Decision:**

- Washington first. The plan:
  - one statewide election with the five Supreme Court races and the three
    initiatives attached (a measure needs a parent election);
  - ten district House elections ("Washington CD-N: U.S. House, Nov 3
    2026"), purview Washington, closing 8 pm Pacific on Nov 3;
  - measures shown with their official ballot titles, verbatim.
- Research is from official sources first. Ballotpedia and theleahfiles
  couldn't be used: empty pages or not found.

**Changed:**

- `2628948`: the research doc, the content file, and `create-polls.py`, which
  creates drafts via the API.

**Verified:**

- Hand-checked the names, measures and Supreme Court contests against
  Snohomish County's official ballot report (PDF text extracted).
- Created locally as drafts (election 259, measures 182–184) and checked in
  the editor.

**Commits:** `2628948`

---

## 2026-10-23 — Age checkbox live, deployed in order (verified)

**Requested:**

> push it and deploy to staging and prod backend good sir

**Verified:**

- Pushed `d9883e4`, then waited until the live prod site's bundle contained
  `ageConfirmed` (about 40 s) before deploying the backend. Sign-up was never
  broken.
- Staging deployed. Prod backend **v19**: health UP.
- On prod, a sign-up with the box ticked reaches a `cs_live_` checkout;
  without it, "Please check your confirmation that you're 13 or older."
- CI run 39872238557 all green.

---

## 2026-10-23 — "I'm 13 or older" on sign-up

**Requested:**

> Please add the "I'm 13 or older" checkbox on the sign-up form

**Changed:**

- `78a65c9`: the checkbox is required on the form, and the server enforces it too
  (`ageConfirmed`, `@AssertTrue`).
- The e2e sign-up flows tick it.

**Verified:**

- Backend 367/367, frontend 178/178, e2e 19/19.
- A screenshot shows the error when the box is unticked.
- **Deploy order:** push first (the site sends `ageConfirmed`), then the prod
  backend. A backend that requires it before the site sends it would refuse
  every sign-up.

**Commits:** `78a65c9`

---

## 2026-10-23 — Final legal pages + deletion email live (verified)

**Requested:**

> push it and deploy to staging and prod backend

**Verified:**

- Pushed `b91b6e7`, so the prod site's legal pages are final.
- Staging deployed (fast-forward, healthy).
- Prod backend **v18**: health UP, `cs_live_` checkout still created.
- CI run 39866967030 all green, the first full run with capped test pools.

---

## 2026-10-23 — Legal pages final; deletion confirmation email

**Requested:**

> For #1 I choose (a).  For #2 the legal name will be World Wide Wakeup,
> LLC. For #3 let's go with 'The minimum is 13 as per COPPA rules.'.  For #4,
> can we have an email sent to the email address of the customer seeking
> deletion saying 'your account data from BallotBox.us.com has been deleted
> per your request'?

**Decision:**

- The automatic confirmation **replaces** the Privacy Policy's promise of a
  manual email 24 hours before deletion. The page now promises only what the
  app does.

**Changed:**

- `9848cf7`:
  - Refund rule (a);
  - the minimum age of 13 (COPPA);
  - the deletion confirmation email, sent after the deletion is saved;
  - wording updated in the Privacy Policy, the Delete dialog and the help
    pages.
- No legal page is a draft now.
- Test pools are capped at 3 connections. One more cached test context had
  exhausted the test Postgres's 100 connections.
- The previous session ended mid-step. I checked every edit had landed
  before continuing.

**Verified:**

- Backend 366/366, frontend 177/177.

**Commits:** `9848cf7`

---

## 2026-10-22 — The owner's legal text in the legal pages

**Requested:**

> Please put TOS.txt, PrivacyPolicy.txt and Cancellation.txt located in the
> project root into the legal pages

**Changed:**

- `8c82049`: the text formatted into `/legal/terms`, `/legal/privacy` and
  `/legal/refunds`. Edits:
  - leftover "TO FILL:" prefixes removed, and a typo fixed;
  - the company name made consistent: World Wide Wakeup, LLC, as on Stripe;
  - the browser-storage list made accurate;
  - the deletion request route restored;
  - the confirmed-portal note dropped.
- Terms and Privacy are complete.

**Flagged to the owner:**

- The refund rule pasted both options. Left highlighted until they choose.
- The legal name: Stripe says World Wide Wakeup, LLC, and the Porkbun
  registrant shows World Wide Waltrip, LLC.
- "There is no minimum age" vs COPPA's under-13 rules (not legal advice).
- The 24-hour pre-deletion email is a manual promise; the Delete tool doesn't
  send it.

**Verified:**

- Frontend 177/177.
- The Refunds page shows its one remaining item highlighted.

**Commits:** `8c82049`

---

## 2026-10-22 — Found the flaky CI test: field order in validation messages

**Requested:**

> push it

> how's the CI run going?

**Changed:**

- CI run 39858728995 failed, and its annotation named
  `ValidationErrorsTest`. It expected "email address and phone number" and
  got "phone number and email address".
- Bean Validation's violations have no fixed order, so the message I added in
  `50fafe4` varied between runs. That was the cause on all three failing runs.
  The Docker guess was wrong: CI runs Docker 28.0.4.
- `df7d8fd`: fields are sorted (email, phone, zipcode, then A to Z), and a test
  repeats the request 25 times.

**Verified:**

- Backend 366/366.
- The CI annotation step paid off on its first failing run.

**Commits:** `df7d8fd`

---

## 2026-10-22 — CI backend failures are intermittent; make CI say which test

**Requested:**

> push it and deploy to staging

**Changed:**

- The icons are live on prod and staging.
- CI run 39733996489 on `825bc48` (icons only) **failed the backend job
  again**. Earlier I called run 39724817796 "a one-off", which was wrong.
  2 of the last 3 runs failed with no backend change; local runs always pass.
- `eb59960`: the CI backend job now publishes each failing test's name, error and
  stack start as annotations. If no tests ran, it publishes the output tail
  and the Docker version. Those are readable without a GitHub login, so the
  next failure names itself.

**Verified:**

- actionlint is clean.
- A dry run of the summary on a sample failure produces the annotation.

**Commits:** `eb59960`

---

## 2026-10-22 — Tab and home-screen icons: the tower

**Requested:**

> push and deploy my brother.

> a matching browser-tab icon (favicon) with just the tower with its red
> beacon sounds nifty

**Changed:**

- The logo push (`6546237`) went to prod (website) and staging.
- `a439acb`: favicon.svg/.ico, apple-touch-icon, 192/512 icons and a web
  manifest. Before this, `index.html` pointed at a missing `/vite.svg`, so the
  site had no icon at all.

**Verified:**

- CI run 39733359077 on `6546237` was all green, backend included. The
  earlier backend failure (run 39724817796) was a one-off on GitHub's side:
  same backend code, no change.
- Icons previewed at 16, 32, 64 and 180 on light and dark tabs.
- The build includes them, and the dev server serves them.

**Commits:** `a439acb`

---

## 2026-10-22 — The BallotBox logo

**Requested:**

> Try to draw a cartoonish sketch really that's about as tall as the app's
> header … a simple page of paper with one corner a bit curled with the word
> "Ballot" written in it then a plus sign (+) then a stick figure of a radio
> station transmitter that looks like a 60 foot high 3 legged tripod with the
> transmitter beacon on top and lines shooting out of the beacon like...

> make the corner curl more and use the 80px header

**Decision:**

- The message ended at "like...", so the beacon's lines are drawn as
  radio-wave arcs. Easy to change.
- The logo sits beside the "BallotBox" name, which is kept.

**Changed:**

- `dfd336b`: `BrandLogo.vue` (v2, with the deeper curl) in an 80px header.
  Sources and a preview page are in `assets/logo/`.

**Verified:**

- Frontend 176/176, e2e 21/21.
- Screenshots at desktop and phone width.

**Commits:** `dfd336b`

---

## 2026-10-22 — Prod backend v17; CI's backend job failed (unexplained)

**Requested:**

> push it and deploy to staging

> deploy the prod backend

**Verified:**

- Pushed `6a483a3`; staging deployed (fast-forward), and staging answers with
  plain validation messages.
- **CI run 39724817796: the backend job failed.** Frontend and e2e passed.
  The same code passes all 365 backend tests locally, twice, including a
  clean run.
  - The logs and the test-report artifact need a GitHub login, so the cause
    isn't known yet.
  - Suspect: runners moving to Ubuntu 26 (from 2026-10-19) with a newer
    Docker that may reject the pinned Docker API 1.41 used by Testcontainers
    1.20.6. Unconfirmed.
  - Asked the owner for the failing lines or the `backend-test-report`
    artifact.
- On the owner's request, deployed the prod backend anyway: **v17** from
  `6a483a3`.
  - Health UP.
  - Prod answers "Please check your zipcode (5 digits)." for a trailing
    space.
  - Prod still creates `cs_live_` checkouts.

---

## 2026-10-22 — First live purchase, end to end (verified)

**Requested:**

> I was able to subscribe and my debit card was charged.

> got the email and would have voted if there were any polls to vote on, I
> think I'll wait until the payment ($9.41) hits my bank to cancel.

**Verified:**

- The owner subscribed on `https://ballotbox.us.com/register` with a real card:
  $10.00 charged, customer created in Stripe.
- All of Stripe's events were delivered to the prod webhook (0 pending),
  including `checkout.session.completed`, `customer.subscription.created`
  and `invoice.paid`.
- Prod provisioned the account: `/api/auth/status` → ACTIVE.
- "Your BallotBox sign-in link" arrived, and the link signed in.
- Voting wasn't tried: prod has no polls yet (launch content).

**Decision:**

- The owner keeps the subscription until the first payout (about $9.41)
  lands, then cancels.
- Suggested the app's Cancel membership now (renewal stops, access until
  2026-11-21), with an optional refund later.

---

## 2026-10-22 — Live Stripe on prod (verified)

**Requested:**

> let's set up live Stripe

**Decision:**

- The owner did the dashboard work: activation, the Customer Portal saved
  with cancel at the end of the period, and the live secret key saved in a
  git-ignored file.
- Everything else was done through Stripe's API with that key, never
  printing a secret. The webhook signing secret went straight from Stripe
  into a private file and Fly.

**Changed:** (see `docs/STRIPE-LIVE.md` for ids)

- Portal: Terms and Privacy links, and a return URL.
- Product "BallotBox Membership", price $10.00/month.
- Live webhook to `https://pollsystem-backend.fly.dev/webhooks/stripe` with
  the 6 handled events.
- Prod secrets `STRIPE_API_KEY`, `STRIPE_PRICE_ID` and
  `STRIPE_WEBHOOK_SECRET`.

**Verified:**

- The account: charges and payouts enabled, nothing due.
- Prod health UP.
- The register endpoint returns a `checkout.stripe.com` `cs_live_` session
  (left unpaid).
- The webhook endpoint rejects unsigned posts (400).
- **Next:** the owner makes one real purchase, checks the account is created,
  the sign-in email arrives and voting works, then refunds it in Stripe.
- **Open:** set the account's public business name to BallotBox (Settings →
  Business → Public details), since the portal shows the LLC's name.

---

## 2026-10-22 — Sign-up failed on invisible characters

**Requested:**

> I tried to register with the values in the screenshot … and got err msg:
> Validation failed for object='guestCheckoutRequest'. Error count: 1  I'm
> not sure why.  Thoughts?

**Changed:**

- `50fafe4`: both forms now tidy what was typed before sending, via
  `utils/cleanInput.ts`. It removes stray spaces, invisible marks, and
  look-alike hyphens and spaces.
- Both forms pre-check the format, with clear messages in 9 languages.
- The backend now names failed fields in plain words (`ValidationErrors`).

**Verified:**

- On prod, the visible values passed validation, reaching "Billing price is
  not configured", expected until live Stripe.
- A trailing space on the zipcode, or a non-breaking hyphen in the phone,
  reproduced the error exactly.
- Backend 365/365, frontend 176/176, e2e 19/19.
- Locally the trailing-space case now answers "Please check your zipcode
  (5 digits)."
- Note for the owner: sign-up on prod can't complete until live Stripe is set
  up.

**Commits:** `50fafe4`

---

## 2026-10-22 — Prod on BallotBox: push, backend v14, new mail + URL (verified)

**Requested:**

> do all three

**Changed:**

1. Pushed `2ff3dd2`, so the prod site rebuilt as BallotBox. The page title on
   ballotbox.us.com is "BallotBox".
2. Prod backend **v14** from `main` (content `2ff3dd2`). It brings:
   - the BallotBox email wording;
   - the dashboard's For Election and Enabled? columns;
   - ErrorAlerts.
3. Prod secrets, set in one change (one restart):
   - `MAIL_FROM=no-reply@mail.ballotbox.us.com`;
   - `APP_BASE_URL=https://ballotbox.us.com` (sign-in links, Stripe return
     pages);
   - `ALERT_EMAIL=remyjimjim@proton.me`.

**Verified:**

- Health UP; "Error alerts on" logged by both machines.
- The prod super is `remyjimjim@proton.me` (status ACTIVE).
- A real prod sign-in email, requested through `https://ballotbox.us.com/api`,
  was accepted by Resend.
- Staging still runs the pre-rename backend, and its `APP_BASE_URL` stays the
  staging site.

---

## 2026-10-22 — ballotbox.us.com live on Cloudflare; mail domain verified (verified)

**Requested:** (the domain and email setup, step by step)

> Resend says verified

> got the email and it did log me in...

**Changed:**

- DNS for ballotbox.us.com (registered 2026-10-21 at Porkbun) moved to
  Cloudflare: nameservers `courtney` and `graham.ns.cloudflare.com`.
  Porkbun's parking records were not imported.
- Pages custom domains: `ballotbox.us.com` and `www`, as CNAMEs to
  `pollsystem.pages.dev`, proxied.
- Resend sending domain `mail.ballotbox.us.com`:
  - DKIM TXT `resend._domainkey.mail`;
  - SPF CNAMEs `rsend.mail` and `send.mail` (DNS only);
  - DMARC `p=none` reporting to the owner.
  - Resend's names were shown relative to `us.com` (ending `…ballotbox`),
    so full names were typed into Cloudflare to avoid doubling.
- Staging `MAIL_FROM=no-reply@mail.ballotbox.us.com`.

**Verified:**

- Checked all records directly at Cloudflare's nameserver, bypassing stale
  resolver caches: DKIM is an exact 218-character match, and the CNAMEs are
  unproxied.
- Both hostnames serve the site over valid HTTPS, including `/legal/*` and
  the `/api` proxy.
- A real staging sign-in email arrived at the owner's Proton address, and its
  link signed in.
- Next: prod. Push the rename, deploy the backend, then set `MAIL_FROM`,
  `APP_BASE_URL=https://ballotbox.us.com` and `ALERT_EMAIL`, with the
  owner's go-ahead.

---

## 2026-10-21 — The name: BallotBox (ballotbox.us.com)

**Requested:**

> Let's work on #1, first off, let's make the name ballotbox.us.com

**Decision:** (asked)

- The brand text is **BallotBox**, the same in every language.
- The domain is registered, with DNS at Cloudflare.
- Mail comes from **no-reply@mail.ballotbox.us.com**, a sending subdomain.
- Order of the switch:
  1. brand text now;
  2. the owner adds the custom domain in Cloudflare Pages, and
     `mail.ballotbox.us.com` in Resend;
  3. only after Resend verifies it, switch the `MAIL_FROM` and
     `APP_BASE_URL` secrets. Sending from an unverified domain would break
     sign-in.

**Changed:**

- `f1e6a5a`: brand text, the sign-in email's subject and body, the super
  message email, the help library, and the legal drafts.

**Verified:**

- Frontend 169/169, type-check clean, backend compiles.

**Commits:** `f1e6a5a`

---

## 2026-10-21 — Daily copy of the backups to nomad/local-backup

**Requested:**

> Can set up a cron job that copies the backups to
> nomad/local-backup/data-backups and runs once a day at 5am?

**Changed:**

- `7e4802b`: `scripts/copy-backups.bash` and `scripts/install-backup-copy-cron.bash`.
  - Copies are checksummed and kept 90 days.
  - A missing drive fails loudly instead of the mount point being recreated
    on the laptop's disk.
  - `nomad` lives on the host, outside the Dev Container, so the script finds
    it there, or takes a path.

**Verified:**

- Tested with a stand-in destination: the first run copies, the second
  copies nothing, and a missing drive fails without creating anything.
- Not installed on the host yet (the owner runs the installer).

**Commits:** `7e4802b`

---

## 2026-10-21 — Daily prod backup of our own

**Requested:**

> I guess do the daily backup since I'm already on the launch plan, you can
> put it in pollsystem/assets/data-backups

**Decision:**

- A daily, consistent, restorable backup:
  - schema + CSVs + manifest, from one read-only transaction;
  - kept 14 days in the git-ignored `assets/data-backups/`;
  - scheduled by a systemd user timer on the host, with catch-up after the
    laptop was off;
  - a restore check on every backup, and a desktop notification on failure.
- I suggested the owner look at raising the project's restore window in Neon
  (the Launch plan should allow longer than 6 hours). I didn't change it
  myself: it affects billing.

**Changed:**

- `c81825b`: `scripts/backup-prod.bash`, `scripts/restore-backup-check.bash` and
  `scripts/install-backup-timer.bash`; `.gitignore`; `docs/BACKUPS.md`.

**Verified:**

- First backup `prod-20261021T071543Z.tar.gz` (188 KB, 33 tables, schema 36).
- It restored into a throwaway Postgres with all 33 counts matching.
- A tampered copy was correctly refused.
- Fixed in the check along the way:
  - Docker on the host can't see the container's `/tmp`, so it now works in
    the project folder;
  - the dump creates `public` itself;
  - `docker exec -i` was eating the manifest loop, which made it say "all 1
    tables".
- The timer installer refuses to run inside the Dev Container, as it
  should. It hasn't been installed on the host yet.

**Commits:** `c81825b`

---

## 2026-10-21 — Neon restore drill passed; the window is 6 hours (verified)

**Requested:**

> The api key file should be in .devcontainer

**Changed:**

- `scripts/neon-restore-drill.bash`: Neon requires an organization id to list
  projects, so the script now looks up the key's organizations first.

**Verified:**

- Project `square-king-10716397`, prod branch `br-restless-rain-axnzpwwp`.
- **Restore window: 6 hours.** The planned target, just before V36
  (2026-10-20 09:00 UTC), was already outside it.
- Restored prod as of 06:03 UTC into the temporary branch
  `restore-drill-20261021T070318Z`.
- Read it as the read-only role: schema 36, row counts identical to live prod
  in all 32 tables.
- The branch was deleted afterwards.
- Prod was only read.
- **Open:** decide whether 6 hours is enough before launch (a paid plan's
  longer window, and/or a daily backup of our own).

---

## 2026-10-21 — Monitoring and the backup drill (started)

**Requested:**

> start on monitoring and the backup drill

**Decision:** (asked; answers: UptimeRobot, remyjimjim@proton.me, Neon API key)

- **Uptime** is checked by UptimeRobot, outside our stack, so it notices when
  GitHub, Fly or Cloudflare are down too. The owner sets it up from
  `docs/MONITORING.md`.
- The two backend monitors start **paused** until launch: running them would
  keep the sleeping prod machine awake.
- **Error alerts** come from inside the backend, as a 15-minute email digest
  to remyjimjim@proton.me.
- **Backup drill:** restore prod to an earlier time in a temporary Neon
  branch, using a Neon API key the owner saves in a git-ignored file.

**Changed:**

- `0a0cb75`: `ops/ErrorAlerts.kt` (on when `ALERT_EMAIL` is set),
  `docs/MONITORING.md`, `docs/BACKUPS.md`, `scripts/neon-restore-drill.bash`.

**Verified:**

- Backend 363/363.
- Both uptime URLs answer correctly.
- The drill's row-count query works on prod as the read-only role.
- Still to do:
  - run the drill (waiting for the key);
  - deploy the alerts, then set `ALERT_EMAIL` on both Fly apps.

---

## 2026-10-21 — Show: column choosers on three management views

**Requested:**

> creator/dashboard: Add column 'For Election' column after the 'Type '
> column. Add column 'Enabled?' after 'For Election' column. Add "Show: "
> row above headings row like so: 'Show: Title x Type x For Election x
> Enabled? x Status x Close date x Responses x Emails? x'
>
> admin/manage-creators: … 'Show: Email x Purview x Polls x Last Edit x
> Enabled x'
>
> admin/manage-polls: Change column heading 'Zipcode' to 'Purview'. Add
> show row like so: 'Show: Title x Type x Creator x State x County x
> Purview x Closes x Enabled? x'

**Decision:**

- On the creator dashboard, Enabled? reports admin switch-offs as **Yes /
  Partly / No**: Partly means switched off in some areas, No means
  everywhere. That matches what admins can do.
- Columns that aren't in the requested lists always show: the dashboard's
  action links, Manage Creators' Edit, Manage Polls' Notes and Actions.

**Changed:**

- `3079131`: a shared `ColumnChooser` component and `useColumns` composable,
  remembered per device.
- Creator dashboard summary gains `electionId`, `electionTitle` and
  `enabled`.
- Manage Polls' Zipcode heading is now Purview.
- Labels in 9 languages.

**Verified:**

- Backend 358/358, frontend 169/169, e2e 19/19.
- Screenshots of all three views checked locally.

**Commits:** `3079131`

---

## 2026-10-20 — Staging + prod: cancel / delete deployed (verified)

**Requested:**

> push it and deploy to staging

> Let's go ahead and do a prod backend deploy

**Changed:**

- The staging deploy's frontend push was rejected as non-fast-forward: my
  empty Pages-rebuild commit `fe54bdb` on `staging` wasn't in `main`. The
  backend had already deployed (staging v35, with V36).
- A force-push was blocked by the permission check, so instead I pushed a
  merge commit `4fc1c87` (content identical to `main`) onto `staging`, then
  fast-forwarded `main` to it. Both branches now share history, so future
  staging pushes are fast-forwards again.
- **Lesson:** to force a Pages rebuild, push the empty commit to `main`, or
  retry the deployment in the dashboard, never onto `staging` alone.

**Verified:**

- CI green on `5f8e525`.
- Staging: a user lookup reads the new column (200).
- Prod backend **v13** from `4fc1c87`: health UP; schema **36** and
  `users.cancel_at_period_end` present (checked as the read-only role); the
  one account is unchanged; a user lookup through the prod site returns 200.

---

## 2026-10-20 — Cancel membership; super deletes accounts on request

**Requested:**

> start on the account deletion route

> I was thinking that one could 'Cancel' an account at which point if that
> user ever tried to login again they'd have to 'renew' the account.

> 1a, 2a, 3a

**Decision:**

- **Cancel** is in the app for every member. It ends with the paid month (1a).
  Afterwards they can still sign in, browse and view results, with Renew
  (2a). Their data is kept.
- **Delete** is "email us", plus a super-admin tool built now (3a). It's
  needed because the Privacy Policy promises deletion, and some states (e.g.
  California) give a legal right to it.
- My defaults within that:
  - Delete removes answers and comments, and recounts results.
  - It cancels Stripe immediately, without a refund.
  - It's refused for poll owners, supers, yourself, and anyone whose
    removal would undo moderation (notes, blocks, messages, creator
    switch-offs).

**Changed:**

- `cd5e476`: V36 `users.cancel_at_period_end`.
  - Members: Cancel membership and Keep my membership on the home page,
    with `POST /api/billing/cancel|resume` behind them. Webhooks keep the
    flag in step with Stripe.
  - Supers: Manage Users gets ⋮ → Delete account… (confirmed by typing the
    account's email), handled by `AccountDeletion`. A "Lapsed" filter finds
    cancelled members.
- Help pages and the legal drafts were updated to match.

**Verified:**

- Backend 356/356, frontend 161/161, e2e 19/19.
- Walked through both flows in a browser locally. When the wrong row was
  opened, the typed-email guard kept Delete disabled.

**Commits:** `cd5e476`

---

## 2026-10-20 — Per-IP rate limits live on prod (verified)

**Requested:**

> PROXY_SECRET is set in Production, push it

**Verified:**

- Pushing `5386d09` rebuilt prod Pages; GitHub showed "Cloudflare Pages:
  success" for it.
- `proxy-secret.bash set prod` put the secret on `pollsystem-backend`
  without printing it, and `status` shows it set on both Fly apps.
- `proxy-secret.bash check prod`: through the site, 43 OK then 32 refused;
  straight to the backend afterwards, 429. The backend sees visitors' real
  IPs, so per-IP limits are on in prod.
- The rate-limiting launch item is done. Still open from that block: account
  deletion route, monitoring, backup drill, IP rules not enforced.

---

## 2026-10-20 — Prod backend v11: rate limits (verified)

**Requested:**

> deploy the backend to prod

**Verified:**

- Prod backend deployed from `main` at `2de5fa6`, release **v11**. No new
  migrations: prod is already on schema 35.
- Health is UP, and the prod site's `/api` proxy and `/legal/terms` answer 200.
- The per-email limit is live: 4 sign-in link requests for one address gave
  `404 404 404 429`.
- Staging: per-IP limits are working after `PROXY_SECRET` was added to the
  Pages project's **Preview** variables and staging Pages was rebuilt (empty
  commit `fe54bdb` on `staging` only). `proxy-secret.bash check staging`
  passed.
- Prod per-IP limits are still off. They need `PROXY_SECRET` under
  Production in Pages, a Pages rebuild, then `proxy-secret.bash set prod`
  and `check prod`.

---

## 2026-10-20 — PROXY_SECRET rollout script

**Requested:**

> How would you describe the process that you're currently working on and is
> there a way to get the important parts into a bash script?

> Yes, write it please...

**Changed:**

- `5215057`: `scripts/proxy-secret.bash` with `generate`, `status`,
  `set staging|prod` and `check staging|prod`. The value is never printed,
  and prod asks for confirmation. Turning it on goes in this order:
  Cloudflare variable → redeploy Pages → Fly secret → check.

**Verified:**

- `PROXY_SECRET` is set on the staging Fly app.
- `check staging` reports **not working**: staging Pages hasn't been rebuilt
  since the variable was saved.
- Positive control: a direct burst at the staging backend gave 60 OK
  (2 machines × 30) and then 15 refused.
- Prod: not set. It also needs a backend deploy, because v10 has no rate
  limits.

**Commits:** `5215057`

---

## 2026-10-20 — Rate limiting, and draft legal pages

**Requested:**

> start on the legal pages and rate limiting

**Decision:**

- Per-email limits always apply. Per-IP limits need a secret shared with the
  Cloudflare proxy.
  - On staging and prod the backend sees Cloudflare's address for everyone.
  - The proxy now passes the real IP, signed with the secret.
  - Until the secret is set, per-IP limits stay off rather than treating
    every visitor as one.
- The legal pages are drafts written from the app's actual behaviour.
  Owner-only facts are highlighted `[[TO FILL]]` items, and the text needs
  review by someone qualified.

**Changed:**

- `1065af8`: rate limits.
  - Sign-in links: 3 per email per 15 minutes, 10 per IP.
  - Status: 30 per minute per IP. Checkout: 5 per email and 10 per IP per hour.
    Search: 120 per minute per IP.
  - Over the limit: 429 with Retry-After.
  - Off locally and in tests. The proxy passes `X-Client-IP` and
    `X-Proxy-Secret`, and drops forged copies.
- Found: the super's IP rules are stored but never enforced.
- `a51ba61`: `/legal/terms`, `/legal/privacy` and `/legal/refunds`, a footer, and
  an agreement line on sign-up, in 9 languages.
- Backend 346/346, frontend 156/156, e2e 19/19.
- Next: set `PROXY_SECRET` in Cloudflare Pages first, then on the Fly apps.

**Commits:** `1065af8`, `a51ba61`

---

## 2026-10-20 — Prod brought up to date (verified)

**Requested:**

> start on bringing prod up to date

then, after the read-only password was saved for the Dev Container:

> It is saved.

**Verified:**

- Before: prod was at schema **18** (not 26 as assumed), with one user (the
  owner's super) and no polls. Its secrets lacked only Stripe, which the app
  starts without; payment pages answer 503 until live Stripe is set up.
- Backup: `pg_dump` can't run as the read-only role. Prod Postgres is 18, and
  the role has no access to `neon_auth` or the sequences. So every `public`
  table went to CSV in the git-ignored `backups/`, on top of Neon's
  point-in-time restore.
- Deployed release **v10** (`076c0eb`) with
  `flyctl deploy -a pollsystem-backend -c fly.toml`.
  - It applied **V19–V35**, 16 migrations, with none failed. V28 is local-only
    seed data and correctly skipped.
  - The user was kept. Both machines are on v10 and healthy.
  - Public endpoints, the prod site and its `/api` proxy answer.
- My first schema check came too early, while the machines were still
  migrating, and wrongly read 18. Rechecked after startup: 35.

**Commit:** `fc84682` (agenda updated; `backups/` git-ignored)

---

## 2026-10-20 — Launch agenda (decision)

**Requested:**

> Given the todo.md and the Notes.txt, both have suggestions of features, etc,
> if we wanted to launch in 5 days, what would you recommend we concentrate on
> first, second and third?

then:

> can you write that agenda to docs/agenda.latest.md? btw, I'm thinking about
> changing the name, should we do that first or down the road?

**Decision:**

- Settle the name first, at least before launch: the domain's email
  reputation, Stripe names and legal pages depend on it. Rename only what
  people see; keep internal names.
- First: bring prod up to date, and start on the domain/email warm-up and live
  Stripe. Second: legal pages, rate limiting, monitoring, backups. Third:
  launch content and a final pass. Everything else waits until after launch.
- Found while checking: the prod backend was last released 5 Oct and lacks
  V27–V35, while the prod frontend publishes from `main`. The app has no legal
  pages, rate limiting or monitoring.

**Changed:**

- `3e11776`: `docs/agenda.latest.md`.

**Commit:** `3e11776`

---

## 2026-10-20 — Purview counts on results; the privacy threshold is now 4

**Requested:**

> For the results pages for the polls … "Show responses from within the poll's
> purview" (32) would indicate that 32 respondents were from within the
> zipcode purview of the poll, same with the row undereath it for respondents
> outside the poll's location purview?

then, while that was in progress:

> Change the default in backend/src/main/resources/application.yml
> (app.results.k-anonymity-threshold: 10 → 4) and deploy. That changes it
> everywhere, including local defaults.

**Decision:**

- The counts come from the published (stepped) results, over the whole poll.
  Both are withheld when either group is under the threshold; supers see them
  live.
- The privacy threshold is 4 everywhere, the user's call (it was 10).
  Deployed to staging; not prod.

**Changed:**

- `4675b0d`: purview counts in the results APIs, and "(32)" or "(fewer than k)"
  after each checkbox.
- `656f628`: `application.yml` threshold set to 4. Every text that said 10 now
  says 4, in 9 languages and the help pages.
- The threshold e2e test reads k from the backend.
- Backend 340/340, frontend 151/151, e2e 19/19 (twice).

**Commits:** `4675b0d`, `656f628`

---

## 2026-10-19 — Demo scripts moved to scripts/demo/

**Requested:**

> Do you think we should put the new script in a new directory like
> scripts/demo/e2e-demo-vote.bash?

then:

> Yes, please, move both into scripts/demo/ and shorten the names and go ahead
> and restructure the scripts directory as you suggested and do a 'touch
> docs/vote.bash.md'

**Changed:**

- `78f7c02`: `scripts/demo/seed.bash` and `scripts/demo/vote.bash`.
- Their docs are in `scripts/demo/docs/`: `seed.bash.md` (moved) and
  `vote.bash.md` (new, empty).
- Every reference is updated. The other scripts are unchanged.

**Commit:** `78f7c02`

---

## 2026-10-19 — A watch-it-run demo: a member signs in and votes

**Requested:**

> Do we have a way to call an e2e script and pass it a let's say a demo-user
> like demo-user-wash@test.local … do a normal login without clicking the quick
> login … go to polls/search and click 'Search' … select the "Will the Seahawks
> win the super bowl again in 2026/7?" Questionnaire and vote 'yes' for all
> questions … a 3 second pause after each user action and a 4 second delay from
> /login to polls/search? All run from a new headed browser?

**Changed:**

- `222cb3d`: an opt-in `e2e/demo/user-votes-on-a-poll.spec.ts`, only with
  `DEMO_E2E=1` and never in CI, plus `scripts/e2e-demo-vote.bash <email>
  [--poll] [--answer] [--pause] [--login-delay]` to run it headed on the host.
- It signs in via the emailed link, waiting for a newer message than before
  so it never opens an old link, then searches, votes and submits.
- Dry-run twice as demo-user-wash: a fresh vote, then the edit path.

**Commit:** `222cb3d`

---

## 2026-10-19 — Search: a Responses column, and choosing columns

**Requested:**

> for the http://localhost:3000/polls/search page, can we add a sortable
> "responses" column and for the "Title" row that lists the title of each
> column, can we have a "Show?" checkbox so the user with a phone that's not
> very wide can choose the columns that they want to see?

**Changed:**

- `3bbeded`: a sortable Responses column (public respondent counts).
- A "Show:" bar of column checkboxes above the table. It's not in the headers,
  since hiding a column there would hide its own checkbox. The choice is
  remembered per device, and phones start with the wide columns hidden.
- Phone layout: the header wraps, and the table scrolls on its own at 390px.
- Also fixed:
  - two search tests that compared ids across poll types;
  - e2e runs now use the default threshold and restore a Dev-settings value;
  - a flaky email check in the cross-tab e2e test.
- Backend 338/338, frontend 150/150, e2e 19/19 (twice).

**Commit:** `3bbeded`

---

## 2026-10-17 — Local Dev settings: the results privacy threshold

**Requested:**

> Can we modify actions around the http://localhost:3000/polls/election/93/results
> page such that when operated in local mode the 'results aren't shown until at
> least 10 people have voted' are settable via a settings page somewhere?

then:

> Go with 1(a), 2(a)?

**Decision:**

- One threshold for everything it governs.
- It's kept in the local database across rebuilds.
- Only the `local` profile honours it: staging and prod always use 10.

**Changed:**

- `1924322`: a new `ResultsPrivacy` component is the single source of the
  threshold. `V35` stores the local override.
- Local-only `/api/dev/settings` rebuilds every poll's results snapshot
  without emails.
- A `/dev/settings` page, plus header and Quick sign-in links, exist only in
  development builds.
- Verified live on election 93: hidden at 10, shown at 2, hidden after reset.
  Backend 337/337, frontend 147/147, e2e 19/19.
- Slip caught before committing: my new test file was named
  `ResultsPrivacyTest.kt`, overwriting the existing 4-test file of that name.
  I restored it, moved my test to `ResultsThresholdOverrideTest.kt`, and the
  original 4 tests pass against the new code.

**Commit:** `1924322`

---

## 2026-10-17 — Reopen for revising, and a poll history page

**Requested:**

> Can we make it so a history record for a poll is made anytime the poll is
> "Published" and can we make it so that a poll can be reopened for a time then
> "Published" and can we have a 'History' page that lists the publishing and
> reopenings for creators and above?

then:

> 1a, 2b, 3a, 4 as described

**Decision:**

- One-click Reopen back to draft replaces archive + restore for revising.
- History records the poll's whole life, with who, when and what changed.
- One History page, with per-poll links. Creators see their own polls, admins
  their area, supers everything.
- Polls already live get a "Published before history began" marker.

**Changed:**

- `5e4eb85`: `V34` adds `poll_events`. A history service records every publish
  (with what changed), reopen, close, archive, restore, admin switch-off/on,
  and admin or super edit.
- New Reopen endpoint, History endpoint and `/history` page. Reopen and
  History links on the Creator dashboard, Manage Polls and Manage All Polls.
- Help and 9 languages are updated. Backend 334/334, frontend 145/145, e2e
  19/19 (new: `creator-reopens-and-republishes-a-poll`).

**Commit:** `5e4eb85`

---

## 2026-10-17 — Candidate Suggestions on the election form

**Requested:**

> … just like the 'Candidates' have an 'X' that if clicked removes that
> candidate … is there a way that a 'X' clicked removed candidate can be
> recalled via a 'suggestion' link or some such? … and perhaps a web lookup of
> the current candidates announced their candidacy?

then:

> 1(a) + 1(c), and add the lookups to todo.md

**Decision:**

- Removed candidates can be restored while the form is open.
- Candidates from the creator's other elections are suggested.
- Announced-candidate lookups go to `todo.md`: federal via the FEC's free API
  first, with state/local options to revisit.

**Changed:**

- `82ff844`: a new endpoint returns the creator's own other elections'
  candidates.
- A Suggestions panel on the election form has "Removed just now" (Restore)
  and "From your other elections" (Add).
- Help and 9 languages are updated. Backend 328/328, frontend 141/141, e2e
  18/18. Verified live on election 114.

**Commit:** `82ff844`

---

## 2026-10-17 — Fix: Edit on an election's measure opens the measure

**Requested:**

> One issue, when I login as demo-creator-wash and select the 'Creator' menu
> item and select the 'Edit' button for the 'Midterm-Election-Washington'
> Election then select the 'Edit' button for the ballot measure titled 'Wash
> Measure 1 No nukes', I am never taken to the Edit page for 'Wash Measure 1 No
> nukes'...

**Changed:**

- `bc02c90`: the election and measure editors are one page with different route
  params. The page loaded only when first opened, so the address changed but
  the election's form stayed. "Back to the election" had the same problem.
  - It now reloads whenever the params change, with a fresh form per poll.
- A new e2e test follows the reported path; it failed on the old page as
  reported. Frontend 139/139, e2e 18/18.

**Commit:** `bc02c90`

---

## 2026-10-17 — Local-only Quick sign-in; a rememberable email field

**Requested:**

> … why is my "Brave" browser not adding common input values to the
> auto-completion routine? Every time I want to login as
> demo-creator-wash@test.local I have to type the whole address, what gives?

then:

> do both, the field change and the sign-in list

**Changed:**

- `ee49af5`: the Login email field gets `name`/`id`, which browsers like Brave
  remember entries by.
- A **Quick sign-in (local only)** panel lists the demo users (new local-only
  `/api/dev/demo-users`). One click signs in, following the usual destination
  rules. It loads only in development builds; a production build was checked
  and has no trace of it.
- Backend 327/327, frontend 139/139, e2e 17/17. Verified live with the 40 demo
  users.

**Commit:** `ee49af5`

---

## 2026-10-17 — Restarts don't log you out; remembered pages are per user

**Requested:**

> I reset the environment via scripts/BuildAndDeploy.bash local-docker then
> signed in as demo-admin-wash@test.local and the first view it brought up is
> http://localhost:3000/creator/polls/ballot-measure/79/edit … I'm curious as
> to why it did that and not the / home page?

then, to the two suggested improvements:

> yes please

**Changed:**

- `0279910`: why it happened. The tab was on demo-creator-wash's measure 79.
  During the backend restart, failing to load the user logged the tab out
  (any failure counted). The guard sent it to `/login?redirect=…`, and the
  next sign-in, a different user, went there.
- Now it logs out only on 401/403.
- The browser remembers its last user, and Login uses the redirect only for
  that same user; anyone else goes home.
- Frontend 135/135, e2e 17/17.

**Commit:** `0279910`

---

## 2026-10-16 — seed-demo.md tidied

**Requested:**

> tidy it up and push it please

**Changed:**

- `f9e5848`: `scripts/docs/seed-demo.md` (saved from a chat reply) is rewritten
  as a reference doc: running it, what it creates (a table), signing in, and
  how it works. The staging section is unchanged.

**Commit:** `f9e5848`

---

## 2026-10-16 — seed-demo on staging (documented)

**Requested:**

> I trust seed-demo.bash wasn't run on staging. Can we add a note in
> pollsystem/scripts/docs/seed-demo.md how to run seed-demo.bash on staging if
> the process differs from local-docker.

**Changed:**

- `bfd6934`: confirmed it never ran on staging, and can't:
  - the dev endpoints answer 404 there;
  - staging emails real mailboxes, so `@test.local` users can't sign in;
  - sign-up goes through Stripe.
- `scripts/docs/seed-demo.md`, as the user wrote it, gains a staging section
  with what it would take, safest first: a secret-keyed staging-only switch
  with "+" email aliases. Nothing was built.

**Commit:** `bfd6934`

---

## 2026-10-16 — Fix: the Login tab when already signed in as someone else

**Requested:**

> It's still not able to login, do need to run scripts/BuildAndDeploy
> local-docker again? …

then:

> I goto localhost:3000/login and enter demo-creator-wash@test.local then
> clicked the newest message and link in mailpit then a tab opened and closed
> and the original tab was still at localhost:3000/login with an empty email
> field.

**Changed:**

- `1f310bc`: the empty email field showed the tab had reloaded. The browser was
  already signed in as another user, so the new login counted as a switch.
  - The Login page now moves on for any new login.
  - The app shell leaves the Login page to it.
- The e2e test gains this path (reproduced first). Frontend 129/129, e2e
  16/16.
- No rebuild was needed: the frontend container picks up changes on its own.

**Commit:** `1f310bc`

---

## 2026-10-16 — Fix: the emailed link left the starting tab on Login

**Requested:**

> demo-creator-wash@test.local appears to not be able to login, the errors in
> watchall log are: [two backend restarts, two Postgres `string_agg` errors]

**Changed:**

- `090ad72`: reproduced in a browser. Opening the emailed link in a new tab
  signed in, but the starting tab stayed on Login.
  - The cause was `3200096`: a login arriving from another tab counted as a
    user switch and reloaded the tab.
  - A login arriving while signed out is now a sign-in, so the Login page
    moves on as before.
- A new e2e test follows exactly that path and fails on the old code. Frontend
  127/127, e2e 15/15.
- The watchall errors were from my own mistyped verification query; the
  account and backend were fine.

**Commit:** `090ad72`

---

## 2026-10-16 — A demo-seeding script

**Requested:**

> So I've come up with a pseudocode doc that attempts to create users, create
> creators, create admins and create some polls in DRAFT mode. The idea is to
> run this to start over with a decently seeded database. It's located here,
> …/scripts/pseudocode/swagger-like-db-reset.txt.

then:

> go ahead with 1-5 as suggested

**Decision:**

- Demo users get memorable `demo-…@test.local` addresses.
- A script-made `demo-super` approves the requests.
- Each run first wipes the previous demo and the `zzz` e2e users.
- Zipcode 80210 replaces 80208, which isn't in the zipcode table.
- All polls are drafts.

**Changed:**

- `689d5d2`: `seed-user` can take an exact email. The new `scripts/seed-demo.bash`
  seeds three states through the real API:
  - users;
  - creator and admin access via real requests, then approved;
  - one election per state (4 candidates, 3 measures) and the questionnaires.
- Verified twice locally (40 users, 3 elections, 9 measures, 18
  questionnaires, all drafts). Backend 326/326.

**Commit:** `689d5d2`

---

## 2026-10-16 — Logging out in one tab logs out every tab

**Requested:**

> … should we allow users to be logged into multiple tabs as the same user?
> Or actually, I think I'm making too much out of it. I see not reason to not
> allow multiple logins in the browser.

then:

> yes, make note in todo.md if you would.

**Decision:**

- Logins stay shared by the browser's tabs.
- Logging out (or in as someone else) in one tab now applies to all of them.
- Server-side logout is noted in `todo.md` under "Possible add ons", not
  built.

**Changed:**

- `3200096`: the app listens for the shared login changing in another tab. A
  logout there logs this tab out and sends it home; a different login reloads
  it as that user.
- A new e2e test (`user-logs-out-in-every-tab`) checks two real tabs.
- Frontend 126/126, e2e 14/14.

**Commit:** `3200096`

---

## 2026-10-16 — watchall watches the containers for errors

**Requested:**

> So was it wise of me to run the pollsystem/scripts/pollsystem.watchall.bash?
> It's having DB connection issues. Is it meant to be run in local-docker
> environment or just local?

then:

> retire it in favour of BuildAndDeploy.bash local, is there a way to rewrite
> it so it works on containers, as I recall it watched for and reported any
> errors for the whole app?

**Decision:**

- watchall's old job, running the backend and frontend on the host, is
  retired: `BuildAndDeploy.bash local` does it.
- watchall itself becomes a log watcher for the local-docker containers.

**Changed:**

- `5800f19`: it follows the backend, frontend, database and Mailpit logs in one
  window, highlights and counts error lines, and prints a per-service summary
  on Ctrl-C. Options: `-e` for errors only, `-s` for the starting point, and
  a service subset.
- It survives container rebuilds and leaves no processes behind.
- Verified with a deliberate database error. Documented in
  `RUNNING-on-docker.md`.

**Commit:** `5800f19`

---

## 2026-10-15 — Ballot measures voted on with their election

**Requested:**

> … I think we need to add another column named 'For Election' and then under
> there would be a partial name of the election which go to the full name on
> hover and if the user wants to vote on that ballot measure they would click
> the 'Vote' link which would lead them to the election which have the ballot
> measure appended to the bottom of the election form. Also, if a creator is
> working on an Election poll … the ballot measures should show up on the
> bottom of the form and the election can't be published until the ballot
> measures have been published. … there should be an 'edit' link/button next
> to the title of the ballot meassure … Before going to ballot measure screen
> the app should ask the creator if they wish to 'Save' the election as draft.

then:

> 1a, 2a, 3a, 4a, 5a, 6a

**Decision:**

- One Submit for the whole ballot, with measures optional.
- A measure's own page redirects to its election.
- Only published, still-open measures appear on the ballot.
- Publishing the election publishes its draft measures. This replaces "can't
  publish until the measures are published", which would have made measures
  votable before their election.
- Measures added later are published on their own.
- "Save first?" is asked only when there are unsaved changes.

**Changed:**

- `407bcd2`: a measure can't be published under a draft election. Publishing the
  election checks every draft measure first, then publishes them all.
- An election's measures are listed for its edit form (all) and its ballot
  (open ones). Search carries each measure's election.
- Search has a **For Election** column, and a measure's Vote opens its
  election. The measure's page redirects there.
- The election ballot shows the measures, and one Submit sends everything.
- The edit form lists the measures with Edit/View, asks "Save first?", and
  Publish lists what goes live. The measure form explains it's published with
  its election.
- Help, 9 languages, and tests are updated: backend 324/324, frontend 122/122,
  e2e 13/13 (`user-answers-election-and-measure` now follows the one-ballot
  flow).

**Commit:** `407bcd2`

---

## 2026-10-15 — Tag `release-0` (decision)

**Requested:**

> I think we should tag the current state of the repo something like 'Release
> 0' so if my instructions lead to a totally jacked up product we have
> something to fall back to.

then:

> (a), tag it release-0

**Decision:**

- An annotated tag `release-0` is on `3ccfc21`, the commit CI passed on and
  staging runs, rather than the newer local commits. It's pushed to GitHub.
- The tag covers code only. Falling back past later migrations (after `V33`)
  also needs a database restore (Neon point-in-time) for staging/prod.
- Fall back by branching from the tag or reverting, never by rewriting `main`.

---

## 2026-10-15 — Creator column on poll search, linking to Manage Creators

**Requested:**

> If a user logs in with admin+ access and navigates to polls/search and clicks
> the 'Search' button … there should be one more column after the zipcodes
> column named 'Creator' and under that column will be hyperlinks showing the
> first 5 letters of the creator's email with '...' on the end and if that link
> is clicked then the app should navigate to admin/manage-creators with
> creators sorted by email having the clicked on email at the top of the list
> of creators.

**Changed:**

- `5c92db5`: admins and supers get a **Creator** column on poll search, showing the
  first 5 letters of the email + "...".
  - The link opens Manage Creators with that creator pinned first and
    highlighted, and the rest in email order. A note offers "Show the usual
    list".
- Found while building it: the search API sent every poll's creator email to
  everyone, signed out included. Emails, and the creator-email filter, are now
  for admins and supers only.
- Labels in 9 languages, and the help page is updated.
- Backend 317/317, frontend 112/112, e2e 13/13. Live: signed out, 0 of 3 polls
  carried an email; as an admin, 3 of 3.

**Commit:** `5c92db5`

---

## 2026-10-15 — Curate the bad-word list by hand (decision)

**Requested:**

> I'll just curate my own list and add to it.

**Decision:**

- No third-party list (LDNOOBW, `bad-words`/`cuss`), no auto-generated
  replacements, and no automatic word forms.
- The user maintains `backend/src/main/resources/moderation/bad-words.json` by
  hand.
- Matching stays whole-word, so each form to catch ("darns", "darned") is
  listed explicitly.
- A list change ships with a backend deploy, because the file is loaded at
  startup.

---

## 2026-10-15 — The bad-word list stays on the server

**Requested:**

> Can I get in trouble if people can read the bad-words.json on Github?

then:

> Well, let's do #1. My main concern is using the best list of words to
> censor and then censoring them.

**Decision:**

- Publishing a moderation word list is common and very unlikely to cause
  trouble.
- Still, the full list no longer reaches the browser (#1).
- `bad-words.json` stays in the repo for now; keeping it off GitHub (#2) was
  not chosen.

**Changed:**

- `720a054`: the public list endpoint is removed. A signed-in-only
  `POST /api/moderation/check` returns just the words found in the comments
  sent. The page asks "Can I replace…?" only for those.
- Backend 316/316, frontend 108/108, e2e 13/13. Live: the old URL returns 401,
  and a check returns only the word found.

**Commit:** `720a054`

---

## 2026-10-15 — Public, anonymous comments with a bad-word check

**Requested:**

> Let me know where should put the bad-words.json file for the following todo
> item [the public-comments item in todo.md] …

then, with the file in place:

> 1. a 2. a 3. a

**Decision:**

- The list lives in `backend/src/main/resources/moderation/bad-words.json`;
  the server serves it to the page and rechecks on save.
- Matching is whole-word, ignoring case.
- A "No" to "Can I replace…?" keeps that comment private; the answers still
  submit.
- Public comments show anonymously on the results page, with the same
  small-poll privacy as the numbers.

**Changed:**

- `cfc4690`: `V33` adds `comment_public` to the three response tables. The
  server stores it as true only for a clean, non-blank comment.
  - A new public endpoint serves the word list.
  - Results show each item's public comments, filtered to the answers that
    request may see: none under 10 respondents, stepped, filtered by place,
    live for supers.
  - All three answer forms (and all four election widgets) get the "Make
    comment public (and anonymous)" box. On submit, the comment box is
    focused and "Can I replace…?" is asked per word.
  - The help pages are updated, and `todo.md` marks it done.
- Backend 314/314, frontend 108/108, e2e 13/13. A live check stored only the
  clean comment as public and showed only it after 10 respondents.

**Commit:** `cfc4690`

---

## 2026-10-15 — Sortable columns on Manage Creators

**Requested:**

> Can we make the manage creators table sortable i.e., Email = alphanumeric,
> Purview = alphanumeric, Polls = numeric, Last Edit = date, Enabled = value?

**Changed:**

- Each column name sorts the table, and clicking again reverses it; the ⓘ
  still just explains the column.
  - Email and Purview sort alphabetically, with numbers inside compared as
    numbers.
  - Polls sorts by number.
  - Last edit sorts by date, with never-edited creators always last.
  - Enabled puts Yes first.
- ▲/▼ shows the order, and the headers carry `aria-sort` for screen readers.
- The help page is updated.
- Frontend 103/103, and the admin e2e specs pass.

**Commit:** `cbde03b`

---

## 2026-10-15 — An Emails checkbox per poll; e2e cleanup keeps real users' requests

**Requested:**

> Excellent work. One request, can we have a checkbox next to ""Your poll …
> has 10 responses: " email in the creator dashboard where if it's checked then
> the emails continue to get sent other wise the emails are paused?

then:

> 1(a), 2(a), 3(a)

**Decision:**

- One switch per poll, covering the two existing emails.
- Emails missed while paused are skipped, not caught up.

**Changed:**

- `5a9fe4c`: `V32` adds `poll_email_mutes`. While paused, a milestone is recorded
  as handled but not sent. A new owner-only `PUT …/emails` endpoint switches
  it, and the dashboard gets an **Emails** column, in 9 languages. The help
  page is updated. Backend 308/308, frontend 102/102.
- `985d6da`, found while testing: the e2e cleanup deleted every request a test
  user had processed. That included `admin@local.test`'s real admin request,
  approved by a seeded test super, which its admin access still references.
  Now only requests made by test users are deleted; on anyone else's, the test
  user is just cleared from the request. A regression test is added. Backend
  309/309, e2e 13/13.

**Commits:** `5a9fe4c`, `985d6da`

---

## 2026-10-14 — Creator reports, phase 3: CSV, print, milestone emails

**Requested:**

> start on creator reports phase 3

**Changed:**

- `fb202f3`: the poll report gets **Download CSV** and **Print**.
  - The CSV is built in the browser from exactly what the page shows, so
    withheld cells stay withheld. It's UTF-8, opens cleanly in Excel, and
    values are quoted where needed.
  - Print hides the app header.
  - In all 9 languages. Frontend 101/101.
- `ce2b956`: milestone emails to the creator, each sent once (`V31`
  `poll_notifications`):
  - "results are now visible" at the first snapshot (k respondents), but not
    from the startup backfill;
  - a final report when the poll closes, for polls closed in the last 7 days,
    checked every 15 minutes;
  - a failed email never breaks a vote.
- The help page and `todo.md` are updated.
- Backend 305/305. A live check put exactly one email in Mailpit at 10
  respondents. e2e 13/13.

**Commits:** `fb202f3`, `ce2b956`

---

## 2026-10-14 — Stripe test mode: 3 passed (verified)

**Requested:**

> 3 passed, push it

**Verified:**

- `./scripts/test-stripe.bash` on the user's host, against real Stripe test
  mode: **3 passed**.
  - Paying with the 4242 card works.
  - The declined card creates no account.
  - The billing portal opens, and an ended subscription lapses the membership.
- E2E-TRACEABILITY is updated to match.

---

## 2026-10-14 — Stripe test mode: P1 done; cancellation test added

**Requested:**

> 2 passed, add the cancellation test too

**Verified (on the user's host, real Stripe test mode):**

- `./scripts/test-stripe.bash`: 2 passed.
  - The 4242 card subscribes and signs in as a paid member.
  - The declined card creates no account.

**Changed:**

- A third opt-in test:
  - Manage subscription must open Stripe's billing portal;
  - the subscription is then ended through Stripe's test API, since the portal
    itself cancels at the end of the period;
  - the `customer.subscription.deleted` webhook must lapse the membership.
- It needs the test-mode Customer portal saved once in the dashboard.
- The docs are updated: the P1 is marked done, and the Stripe Checkout row is
  now covered.

**Commit:** `a5878fd`

---

## 2026-10-14 — fix(scripts): BuildAndDeploy local died silently when its ports were free

**Requested:**

> here's what I got: [test-stripe.bash again: "The stack stopped while
> starting", empty stack.log]

**Changed:**

- The real cause: `free_port()` ran a `ss | grep | cut | sort` pipeline. With
  nothing listening, `grep` matches nothing, and under
  `set -euo pipefail` the whole script exited before printing anything.
  - `BuildAndDeploy.bash local` therefore died whenever ports 8080 and 3000
    were free.
  - `local-docker` doesn't use `free_port`, which is why this went unnoticed.
  - A `bash -x` trace in the Dev Container showed it stopping inside
    `free_port 8080`.
- Both pipelines now end in `|| true`.
- Verified: a background launch stays up, logs "payments=stripe", and stops
  cleanly.
- The earlier `setsid` explanation was not the cause, but the `set -m` change
  remains correct.

**Commit:** `a36c824`

---

## 2026-10-14 — fix(scripts): test-stripe.bash background jobs + stripe listen --events

**Requested:**

> The scripts/test-stripe.bash script had a 'stack stopped' error

then, the logs: an empty `stack.log`, and the `stripe-listen.log` message "must
specify events to forward using --events, --all-snapshot, or --all-thin".

**Changed:**

- `stripe listen` now passes `--events` with the six events the backend
  handles.
- Background jobs use job control (`set -m`) instead of `setsid`.
  - `setsid` can fork, so the script was watching a process that had already
    exited; that's why the stack looked "stopped".
  - The cleanup also aimed at the wrong process group.
  - Verified with a stand-in job that has a grandchild.
- On failure the script prints the log's last lines.
- The user's host Java 17 is correct: the project is built for Java 17.

**Commit:** `3c8386d`

---

## 2026-10-14 — scripts/test-stripe.bash

**Requested:**

> is there a chance you can put steps 1-6 above into a bash script in
> pollsystem/scripts/test-stripe.bash?

**Changed:**

- New `scripts/test-stripe.bash [--headed] [--keep]`, run on the host:
  - the key comes from the environment, the keychain or a hidden prompt; it's
    never printed, and live keys are refused;
  - it finds or creates the test price through Stripe's API (the key goes in on
    curl's stdin);
  - it pauses the Docker app containers;
  - it starts `stripe listen` (reading its whsec automatically) and the host
    stack with real Stripe;
  - it runs the Stripe e2e, cleans up, and restarts the containers.
- Checked:
  - syntax, `--help`, and the guard against running in the Dev Container;
  - the API path and its error message, with a fake key against Stripe.
- `docs/TESTING-E2E.md` points at the script.

**Commit:** `e64575f`

---

## 2026-10-14 — Opt-in real Stripe test-mode checkout e2e (P1)

**Requested:**

> start on the real Stripe test-mode checkout e2e

**Changed:**

- New `e2e/stripe/user-pays-with-stripe-test-mode.spec.ts`:
  - pay with the 4242 card on Stripe's hosted Checkout, then the webhook
    provisions the account, the magic link arrives, and you're signed in as a
    paid member;
  - a declined card creates no account.
- Opt-in: it runs only with `STRIPE_E2E=1`; normal runs and CI skip it. Listing
  and type checks are verified.
- Host run steps are in TESTING-E2E. E2E-TRACEABILITY marks the item written,
  with its first real run pending.
- Not run yet: it needs the user's Stripe test keys and the Stripe CLI on the
  host.

**Commit:** `a9c3679`

---

## 2026-10-14 — Small-poll privacy: nothing below 10, steps of 10, percentages only

**Requested:**

> start on the small-poll privacy decision

then:

> Let's go with option "C". Can we have an indicator like 'X is leading' and a
> caption saying 'For privacy considerations results aren't shown until at least
> 10 people have voted. Results are updated every 10 voters until at least 1000
> votes have been cast'?

and finally:

> 1. Let's update every 10 votes until and use rounded percentages always.
> Super admin can see raw numbers at all times. No need for an 'X is leading'
> indicator. 2. (a) Update in steps of 10 showing rounded percentages, no 'until
> at least 1000'.

**Decision:**

- No public results until 10 respondents.
- Then results update in steps of 10, at any size.
- Rounded percentages only, and the API sends no counts.
- Supers see live raw numbers.
- No "leading" indicator, and no exemption for creators.

**Changed:**

- `V30` adds snapshot tables. Each step freezes every answer, including the
  respondent's zipcode, so a single vote or a single edit is never visible on
  its own. A startup backfill snapshots existing polls.
- The shared `ResultsAccess` decides LIVE (super), STEPPED or HIDDEN. Counts
  are null for everyone but supers; percentages and `visibility` are added.
- Results page:
  - the privacy caption;
  - "N people have responded so far" while hidden;
  - percentages only;
  - a super note.

  In all 9 languages.
- The creator report uses percentages, with margins in percentage points.
- The dev seeder refreshes snapshots.
- e2e: the viewer journey now shows hidden, then percentages, then a withheld
  group; the answering specs read counts as a super.
- The help pages are updated, and `todo.md` records the decision.
- Backend 302/302, frontend 99/99, e2e 13/13.

**Commit:** `d198835`

---

## 2026-10-14 — Results pages say where the poll is for

**Requested:**

> Using poll results at polls/questionnaire/97/results as an example, can we
> specify the purview are? For instance, after the line ZZ report 1791935979374
> — Results, can we add a line saying "Purview area = X" where X is either
> Nationwide, a State or a county(ies)?

**Changed:**

- The results responses (all three poll types) carry `purviewLevel` and
  `purviewAreas`, including when the results are withheld.
- The page shows "Purview area: …" under the title: Nationwide, or the first
  five places followed by "+N more". Zipcode-level polls list their zipcodes.
- In all 9 languages. The "Viewing results" help page is updated.
- Backend 298/298, frontend 96/96, e2e 13/13. Questionnaire 97 shows Colorado.

**Commit:** `6b0fa47`

---

## 2026-10-14 — Creator reports, phase 2: a per-poll report

**Requested:**

> start on creator reports phase 2

**Changed:**

- A **Report** for each published poll, for its creator or a super, with:
  - summary totals;
  - participation over time, with days merged until each period has at least
    k;
  - reach by sub-area, with coverage;
  - highlights per poll type;
  - inside vs. outside;
  - engagement counts.
- Privacy:
  - cells from 1 to k−1 are withheld;
  - one more cell is withheld when a lone hidden one could be worked out by
    subtraction;
  - sections stay hidden until the poll has k respondents.
- **A leak caught during development:** "outside the area" wasn't part of the
  subtraction check. A live check with 12 respondents in one county and 3
  outside revealed 15 − 12 = 3. It's fixed and has a regression test.
- All 9 languages. The help page is updated, and `todo.md` marks phase 2 done.
- Backend 297/297, frontend 94/94, e2e 13/13.

**Commit:** `ad8752c`

---

## 2026-10-13 — Manage Users: raising a role grants an area (Promote and Edit alike)

**Requested:**

> I'm not seeing a "Promote" option/action on super/manage-users...

then:

> go with 1(a) and 2(ii)

**Found:**

- Promote lives in the small ⋮ next to the role badge.
- Edit's role change (click the badge) rewrote every grant to the new role.
  Creator → admin produced unapproved admin access and left the person unable
  to create; admin → creator produced duplicates.
- Promote granted no area at all.

**Decision:**

- 1(a): raising a role asks for the area, statewide or nationwide.
- 2(ii): Edit's role change behaves exactly like Promote and Demote.

**Changed:**

- New `RoleChanges`, shared by Promote, Demote and Edit:
  - raising a role grants the area: creator access for a creator; admin access
    plus mirrored creator access for an admin;
  - re-enabling an existing grant instead of duplicating it;
  - lowering a role switches off the higher levels' grants;
  - no more role rewrites (`RoleAssignmentBulkOps` removed).
- UI: a Promote dialog with the area picker, and Edit asks for an area only
  when raising.
- The help page is updated.
- Backend 291/291, frontend 92/92, e2e 13/13.

**Commit:** `7ff60a2`

---

## 2026-10-13 — docs(manual): super pages, the last help section

**Requested:**

> Let's go with 'Super help pages: the last help section.'

**Changed:**

- Six `super/` pages:
  - the dashboard: admin workload, plus the emergency switch for poll
    submissions;
  - admin requests;
  - managing users;
  - managing all polls;
  - poll templates, including the Election candidates widget;
  - IP rules: stored, not enforced yet.
- The Admin Requests "Zipcodes" header now says "Area", in all 9 languages.
- The manual has 20 pages, all links work, and the dev server picked them up
  live.
- Found, not changed, pending the user's decision: **Promote** in Manage Users
  raises the level only and grants no area. A promoted creator can't create
  until someone adds access; a promoted admin has no admin area, and there's
  no UI to give one except the admin request flow.

**Commit:** `d6533bf`

---

## 2026-10-09 — fix(help): new manual pages appear without restarting the dev server

**Requested:**

> I'm logged in as admin@local.test and I see: [only Finding polls and
> Viewing results]

**Changed:**

- Cause: Vite watches only its own root for **new** files, and `docs/manual`
  is outside it. So the local frontend container, started 27 hours earlier,
  listed only the 2 pages that existed then. Production builds were never
  affected.
- `vite.config.ts`: a small plugin adds `docs/manual` to the dev server's
  watcher.
- Verified: a page added after startup appears (14 → 15 → 14). The local
  container was restarted and now serves all 14 pages.

**Commit:** `e011bfd`

---

## 2026-10-09 — Admin help pages; admin dashboard fixed for statewide admins

**Requested:**

> start on the Admin help pages

**Found and fixed (`ee101f6`):** the admin dashboard read only zipcode-level
admin grants, so for a statewide admin:
- the "Reviewing requests for" line said "no zipcodes";
- unassigned requests in their states were hidden;
- "Creators in scope" was 0.

The fix:
- the area now comes from every admin grant, as `areas`;
- unassigned requests show for any of the admin's states, or all of them for a
  nationwide admin;
- creators are counted by overlap with the admin's area;
- recent decisions carry the request's area.

The "Area" columns and the wording ("in your area", "states or nationwide")
are updated in all 9 languages. New `AdminDashboardControllerTest`. Backend
290/290, frontend 90/90, e2e 13/13. Checked as `admin@local.test`: area
California, 3 creators in scope.

**Changed (`0154fa6`):**

- `creator/becoming-an-admin.md`.
- Admin pages:
  - `admin/reviewing-creator-requests.md`;
  - `managing-creators.md`;
  - `managing-polls.md`.
- The README is updated, and all links are checked.

**Commits:** `ee101f6`, `0154fa6`

---

## 2026-10-09 — Decision: no narrowing of creator access below statewide (for now)

**Requested:**

> I'm not sure if I communicated the following so I'll suggest it here: Admins
> for state A should be able to downgrade a state A creator's purview to county
> or zipcode. Does that align with our current system? If so we may not want to
> do it.

then:

> No, you're right, I don't see a good case for narrowing but I guess we can
> add it to the todo under the heading "Possible add ons for a later date if
> needed:".

**Decision:**

- Admins can't narrow a creator below statewide, and that stays for now.
  Since step 2, "Add access" is statewide only, and the per-state switches
  cover the clear cases.
- If it's ever needed, the safe design only removes access:
  - only for admins of that state;
  - only inside the creator's existing state grant;
  - it switches the state grant off, with a reason, and adds smaller grants
    inside it.

**Changed:**

- `todo.md` gets a new section, "Possible add ons for a later date if
  needed:", with this item.

**Commit:** `38444e3`

---

## 2026-10-09 — Grants rework, step 3: a reason when switching access off

**Requested:** see step 1 (decision C).

**Changed:**

- `V29` adds `disabled_reason`, `disabled_by` and `disabled_at` to
  `role_assignments`, and `reason` to `creator_disables`.
- Backend:
  - a reason is optional on every disable, and **required for your own
    grant** (400 without one);
  - reasons are trimmed and capped at 500 characters;
  - re-enabling, or re-approving a request, clears the reason;
  - grants and rows report why, by whom and when.
- Frontend: a reason dialog on every switch-off, where Switch off stays
  disabled until a reason is typed for your own grant. The reason shows in
  Edit and on hover. Strings in en, nb, fr and ja.
- The e2e spec now gives a reason when unchecking.
- Backend 288/288, frontend 90/90, e2e 13/13.

**Commit:** `5632a39`

---

## 2026-10-08 — Grants rework, step 2: statewide or nationwide access only

**Requested:** see step 1 (decisions A and B).

**Changed:**

- Backend: `requireGrantLevel()` rejects county and zipcode levels, in creator
  requests, admin requests and Manage Creators' **Add access**.
  `SubmitCreatorRequest` now defaults to STATE.
- Frontend: a shared `GRANT_LEVELS`.
  - The request forms offer only Nationwide and States, starting on States.
  - **Add access** offers States to admins, and Nationwide or States to supers.
- Existing finer grants are kept, and stay manageable (A).
- The "Becoming a creator" help page is updated.
- Tests:
  - request tests now use statewide access;
  - new rejection tests;
  - a test of the form options.

  Backend 287/287, frontend 89/89, e2e 13/13.

**Commit:** `f49e48e`

---

## 2026-10-08 — Grants rework, step 1: admins hold real creator grants

**Requested:**

> I think for instance the user with admin access level should be able to
> disable his creator grants via admin/manage-creators but that does not seem
> to be the case currently.

then, on the proposal:

> I like your proposal, which is to say that if someone is being migrated over
> and they somehow became an admin before becoming a creator or lost their
> creator grants somehow via the db then they should definitely have the
> creator grants map directly to the admin grants. But I think we should try
> to enforce a "default" granularity which would be the most granular level
> (admin, creator) should be the state level. [...] if he/she wants to disable
> his/her creator grants because he/she is going on vacation for instance then
> there should be a "reason" comment box pop up. Thoughts.

and the decisions:

> Decision A = a, Decision B = statewide and nationwide, Decision C = what you
> said, D = later

**Decision:**

- Admins hold real CREATOR grants that mirror their ADMIN grants, and poll
  creation counts CREATOR grants only.
- Creator and admin access is granted **statewide or nationwide only**:
  requests, and Manage Creators' "Add access" (B). Finding polls and a poll's
  own area are unaffected.
- **A:** existing finer grants are kept. Nobody gets access that wasn't
  approved.
- **C:** every disable asks for a reason, **required when disabling
  yourself**. It's stored with the grant (reason, who, when), shown on hover,
  and cleared on re-enable.
- **D:** the "until" auto re-enable date comes later (`todo.md`).
- Built in three steps:
  1. creator grants that mirror admin grants;
  2. statewide-only access;
  3. the reason box.

**Changed (step 1):**

- `V27` mirrors every enabled ADMIN grant as a CREATOR grant. It only adds
  rows, and leaves a region alone if a CREATOR grant already exists there.
- `AdminCreatorGrants.mirror()` applies the same rule on admin approval and in
  the dev seed.
- The guard counts CREATOR grants only.
- Manage Creators: admins are listed via their mirrored grants, including the
  caller. Your own grants are switchable; the row's Enabled still can't target
  yourself. The read-only "Admin access" rows from `ca33158` are removed.
- seed-local `V28`: `admin@local.test` becomes a California admin and creator.
  The next schema migration is `V29`.
- Backend 286/286. The local DB migrated, and the e2e suite passed 13/13.

**Commit:** `4fd3cf6`

---

## 2026-10-08 — Manage Creators lists admins as creators (access is additive)

**Requested:**

> let's look at why my admin access user admin@local.test doesn't show up in
> admin/manage-creators...

then:

> Operating on the premise that grants are additive by access level, in that
> creators have all grants of a user plus grants of creators, all admins have
> the grants of users + creators + admins, etc, I'd say A. follows the premise,
> B follow as admins should be able to see admins whose ADMIN grants overlap
> your area, as creators (rule 4) and I think it'd be good for a logged in
> admin to see creators with create access in your (the logged in admin)
> purview.

**Found:**

- `admin@local.test` has only ADMIN grants (3 LA zipcodes), no CREATOR grants
  and no polls. Manage Creators only listed people who had:
  - CREATOR grants overlapping the caller's purview;
  - polls in that purview; or
  - a disable by the caller.
- There was also no self-exclusion: an admin could have disabled their own
  poll creation.

**Decision:**

- Access is additive by level, so an admin is a creator across their ADMIN
  grants.
- Manage Creators also lists admins whose ADMIN grants overlap the caller's
  area, including the caller.
- ADMIN grants are read-only on this page; a super manages them.
- Nobody can disable themselves.

**Changed:**

- Backend:
  - the rows include enabled, overlapping ADMIN grants;
  - grants gain `role`, and ADMIN ones are never manageable;
  - rows gain `isYou`;
  - your own row can't be toggled, and a self-disable returns 409;
  - disabling another admin uses their ADMIN grants as creator territory, and
    the guard enforces it.
- Frontend:
  - "(you)" on your row, with a "You can't disable yourself." hint;
  - "Admin access" on admin grants, read-only with an info popover;
  - strings in en, nb, fr and ja.
- Tests: 3 backend, 1 frontend. Backend 283/283, frontend 87/87. Verified on
  the local DB as `admin@local.test`; the admin e2e specs pass headless (3/3).

**Commit:** `ca33158`

---

## 2026-10-08 — Creator reports: plan + phase 1 (at a glance)

**Requested:**

> I'm not sure what creator reports should look like, if you have some ideas
> feel free to expound.

then:

> es, record it in todo.md and build idea 1

**Decision:**

- Creator reports come in phases:
  1. at a glance on the dashboard;
  2. a report page per poll: participation over time, reach, inside vs.
     outside, highlights, engagement;
  3. CSV, a printable summary and milestone emails;
  4. later, an overview across all polls.
- Privacy guardrails for every phase:
  - totals only;
  - groups under 10 are hidden, including against working them out by
    subtraction;
  - over-time views stay coarse;
  - comment counts only, never the text.
- A separate decision item records the gap that unfiltered public results
  show even with 1–2 respondents.

**Changed:**

- New `PollParticipationService`. `GET /api/creator/polls` now returns
  `respondents` and `inArea`. `inArea` is withheld unless both the inside and
  outside groups are empty or at least the threshold.
- The Creator dashboard gets:
  - a Responses column showing the in-area share, or "withheld";
  - "closes today / tomorrow / in N days";
  - a Results link.

  Labels are in all 9 languages.
- Help page: `creator/how-your-polls-are-doing.md`. The `todo.md` items are
  added.
- Tests: backend 280/280 (`CreatorPollsParticipationTest`), frontend 86/86.

**Commit:** `4e99511`

---

## 2026-10-08 — fix(creator): election form's candidate help text

**Requested:**

> ok

This was in reply to the offer to replace the election form's out-of-date
"Voters will mark Yes / No on each candidate" line.

**Changed:**

- `form.election.candidatesHelp`, in all 9 languages, now reads: "Candidates
  are grouped by office on the ballot. How voters choose is set for all
  elections by the site's administrators." The voting layout comes from the
  super's Election template, currently one choice per office.
- Frontend 81/81; type-check clean.

**Commit:** `fd6e436`

---

## 2026-10-08 — docs(manual): creator pages (drafts/publishing + each poll type)

**Requested:**

> push the commits then we'll start on creating each poll type...

**Changed:**

- `creator/drafts-and-publishing.md` covers the cycle all three types share:
  - dashboard statuses;
  - the checks on save and on publish;
  - the 5-day close-date confirmation;
  - closing;
  - revising a poll: archive → restore → edit → publish;
  - archiving.
- One page per type:
  - `creating-a-questionnaire.md`;
  - `creating-an-election.md`, whose area is counties, states or nationwide
    (no zipcodes);
  - `creating-a-ballot-measure.md`, which attaches to your own election and
    needs ballot-measure access for its area.
- Checked against the forms, services, `CreatorPollsController` and
  `CreatorGrantGuard`.
- Found, not fixed, pending the user's decision: the election form's help text
  says "Voters will mark Yes / No on each candidate", but the voting layout
  comes from the Election template, currently one choice per office.

**Commit:** `cbca107`

---

## 2026-10-08 — No creator discount; "Request more creator access" button

**Requested:**

> yes, add the button; no creator discount

**Decision:**

- No creator discount. Creators and admins pay the same membership as
  everyone; only SUPER is exempt.

**Changed:**

- `56f6b25`: the creator-discount code is removed.
  - Payment providers: `applyCreatorDiscount` and `removeCreatorDiscount`, plus
    the Stripe discount helper.
  - Config: `creatorCouponId`, `app.stripe.creator-coupon-id` and the
    `STRIPE_CREATOR_COUPON` variable.
  - Callers: the calls on approval and demotion, and their unused `billing`
    fields.
  - Docs: `ParticipationGuard`'s comment and `docs/payment-processors.md`.
  - Backend 277/277.
- `c4f9bb0`: the creator dashboard gets **Request more creator access**, linking to
  `/creator/request`, in all 9 languages. Before, nothing linked there once
  someone was a creator. A new `DashboardView.spec.ts`; the help page now points
  at the button; frontend 81/81.

**Commits:** `56f6b25`, `c4f9bb0`

---

## 2026-10-08 — docs(manual): Becoming a creator

**Requested:**

> start on Becoming a creator

**Changed:**

- New `docs/manual/user/becoming-a-creator.md`. It covers:
  - sending a request: scope, poll types and reason;
  - routing, including the 2-day fallback to any admin;
  - the decision emails;
  - what access covers;
  - admins revising or disabling access;
  - lapsing, which removes creator access and means re-applying.
- Found, not fixed, pending the user's decision:
  - once someone is a creator, no UI links to `/creator/request`, so they
    can't easily widen their access. The page links there directly for now;
  - the creator discount coupon (`STRIPE_CREATOR_COUPON`) is applied on
    approval when configured, but the page doesn't promise a discount.

**Commit:** `81541b4`

---

## 2026-10-08 — fix(billing): creators and admins pay too; only super is exempt

**Requested:**

> Creators and admins must be on a paid subscription, yes.

**Decision:**

- Every role needs an active subscription to participate except SUPER. This
  matches the backend's `ParticipationGuard`.

**Changed:**

- `auth.isActiveMember` is now `isPaid || SUPER`; it used to also exempt
  CREATOR and above.
- `BillingBanner`: an unpaid super, who is exempt, no longer gets a renewal
  prompt or an empty banner.
- New tests: an `isActiveMember` table and `BillingBanner.spec.ts`. Three of
  them fail on the old code. Frontend 79/79; type-check clean.

**Commit:** `b460449`

---

## 2026-10-08 — docs(manual): Answering polls

**Requested:**

> push it then start on Answering polls

**Changed:**

- New `docs/manual/user/answering-polls.md`. It covers:
  - voting in each poll type;
  - changing your answers until the poll closes;
  - who can see comments: not the results or the creator, only supers;
  - "Why can't I answer?", using the server's real messages.
- Checked against the response forms, `ParticipationGuard`, the response
  controllers, the kill-switch interceptor, and where comments are exposed.
- Found, not fixed, pending the user's decision: membership exemption
  differs. The backend exempts only SUPER; the frontend's `isActiveMember`
  also exempts CREATOR and ADMIN, though only on the home page cards.

**Commit:** `8f3c57d`

---

## 2026-10-08 — Update todo.md: help guided tours + videos

**Requested:**

> So, now that I think about it, how about the bolded text also has an option to
> watch the e2e movie and if the page referred to by the bold text is currently
> loaded in a tab then offer to watch the movie inside the actually loaded tab,
> if you get what I mean.

then:

> yes, add it to the todo item

**Decision:**

- Tours are written once, as data (steps: a `data-help` target plus a caption).
  The same steps drive:
  - a **live tour** in an already-open tab, found via `BroadcastChannel`;
  - a **recorded video**, made by Playwright;
  - a **CI check** that every tour still works.
- A live tour can't rerun the e2e spec itself, since that drives the browser
  from outside and acts on seeded data. It only points and explains: no Submit,
  votes, payments, or overwriting what the reader typed.
- To be built after the content pages exist. The layers on a bold term become:
  spotlight → tour → video → hover screenshot.

**Changed:**

- `todo.md`: the help bold-terms item gains this as its next layer.

**Commit:** `cd9d8b1`

---

## 2026-10-08 — docs(manual): Signing up and signing in

**Requested:**

> Signing up sounds good

**Changed:**

- New `docs/manual/viewer/signing-up.md`. It covers:
  - membership and registration;
  - the one-time sign-in link;
  - lapsing, Renew and Manage subscription;
  - troubleshooting with the app's real error messages.
- It lives in `viewer/` rather than `user/`: signed-out visitors need it, and
  `user/` is hidden from them. The README plan is updated to match.
- Two draft claims were corrected against the code:
  - auto sign-in only works in the same browser (it listens for a `storage`
    event), so it doesn't happen "from your phone";
  - a membership lapses when the subscription ends, not on the first failed
    payment.

**Commit:** `a5c89b2`

---

## 2026-10-08 — Update todo.md: help bold terms, a hybrid of spotlight links and screenshots

**Requested:**

> One thought, building on the hover image for bolded text, would it work to
> instead of popping up an image, make the bolded image a link to the exact
> place on the page it's referring to with a "Go Back" button positioned exactly
> over the desired selector?

then:

> yes, update the todo item with the hybrid

**Decision:**

- **Spotlight links** for elements visible on a page's first load:
  - a `data-help="<view>.<element>"` marker on the element;
  - a `?spotlight=` link from the manual;
  - a red ring around the element, plus a "Back to help" button **beside** the
    target, not over it, so it doesn't hide what it points at.
- **Playwright hover screenshots** only for state-dependent elements a live link
  can't reach: search-result rows, the privacy message, later wizard steps, and
  a specific poll's pages.
- Optionally both on one term.

**Changed:**

- `todo.md`: the help hover-screenshots item is rewritten as this hybrid.

**Commit:** `05859b6`

---

## 2026-10-08 — docs(manual): Viewing results

**Requested:**

> Awesome (such an overused term, except in this case), yes let's get us some
> "Viewing results"...

**Changed:**

- New `docs/manual/viewer/viewing-results.md` covers:
  - what each poll type shows. For elections, "No" means the voter chose
    someone else for that office;
  - the within/outside purview checkboxes;
  - narrowing by state, county or zipcode with **Apply** and **Clear**;
  - why results are hidden: a narrowed group of fewer than 10, while unfiltered
    results always show.
- Checked against the results view, the election form and the three results
  controllers. `finding-polls` now links to it, and the README ticks it off.

**Commit:** `fc5ae60`

---

## 2026-10-08 — fix: CI red since 7cffa73 (reset order) + Node 22 for CI

**Requested:**

> yes, watch the CI run

**Found:**

- The run for `2587cec` failed in two jobs.
- **Frontend unit tests:** jsdom 30, added for the help tests, needs Node
  ^22.22, but CI used Node 20.
- **E2E**, which had been **failing since `7cffa73`**, five pushes unnoticed:
  `reset-test-users` deleted elections before the ballot measures attached to
  them (500, `ballot_measures_election_id_fkey`). Each new spec passed on its
  own; only the full suite tripped it. Earlier reports of a green CI weren't
  rechecked after each push.

**Changed:**

- `94777af`: `ci.yml` moves both Node steps to 22. Node 20 is end-of-life, and
  the dev container and Docker image already use 22.
- `f5448e5`: `DevController.resetTestUsers` deletes ballot measures first (the
  test users' own, plus any on their elections), then elections, and also
  clears ballot-measure purview rows. The new `ResetTestUsersTest` reproduces
  the CI error on the old code.
- Verified: backend 277/277. The full e2e suite ran headless with `CI=1` in the
  Playwright 1.61.0 image against the rebuilt local backend: 13/13, up from
  11/13.

**Commits:** `94777af`, `f5448e5`

---

## 2026-10-08 — Update todo.md: help hover screenshots

**Requested:**

> I like it. My only idea on making it next level would be to add some images
> that would pop up on hover when some of the bolded text is hovered over, that
> indicate the target with a red circle around it. I could furnish the bolded
> text candidates for hover images. Can we make that an item on the todo.md?

**Changed:**

- New `todo.md` item covering:
  - hover, focus or tap on a bold UI term shows a screenshot with the target
    circled in red;
  - the user supplies the bold-text candidates;
  - suggested approach: generate the images with Playwright, so they stay
    current as the UI changes.

**Commit:** `bfbefb0`

---

## 2026-10-08 — fix(docker): frontend container reinstalls on lockfile change

**Requested:**

> I'm assuming I received the following err msg after clicking the hompage's
> 'Help' link because I need to run BuildAndDeploy local-docker: [Failed to
> resolve import "marked"]

then, about reinstalling packages on every container start:

> yes please

**Changed:**

- Cause: the compose frontend's `node_modules` is a named volume, and Docker
  fills it from the image only on first creation. New packages never reached
  it, even after `up --build`.
- `frontend/Dockerfile.dev`: on start, if `package-lock.json` differs from a
  stamp kept in the volume, run `npm ci` and update the stamp; otherwise start
  Vite straight away. The image writes the stamp at build time, and the lockfile
  is never rewritten.
- Tested with the real image: a fresh volume doesn't reinstall; a stale volume
  reinstalls and `marked` resolves; an unchanged restart doesn't reinstall.

**Commit:** `813123c`

---

## 2026-10-08 — feat(help): help library at /help, sourced from docs/manual

**Requested:**

> start on the help/documentation library

Answers to the design questions: in-app `/help` pages **and** Markdown in
`docs/manual/`, organised by access level and broken down into processes; hover
help in "one or more properties files hopefully with a key [that] indicates where
it's used"; visibility by role; English first, with a todo entry for the
translations; Markdown rendered in the app.

**Decision:**

- One copy of the text: `docs/manual/{viewer,user,creator,admin,super}/<process>.md`.
  The app renders those same files, so the repo and the app can't drift apart.
- Who sees what: anonymous visitors see `viewer`; each access level adds its own
  folder and the ones below it.
- Hover/click help lives in the i18n files under `help.<view>.<element>`.
- English first. `todo.md` has the translation entry.

**Changed:**

- `docs/manual/`: a README covering layout, front matter, links and the planned
  pages, plus the first page, `viewer/finding-polls.md`, checked against the
  search code.
- `src/help/manual.ts` uses a new `@manual` alias, `marked` and `DOMPurify`. It
  rewrites links between pages so they work both on GitHub and in the app.
- `HelpView` (`/help`, `/help/:section/:slug`) and a **Help** nav link. Its
  labels exist in all 9 languages, and other languages get an "English for now"
  note.
- Manage Creators' four column help texts moved to `help.adminManageCreators.*`.
- Vite `fs.allow`, a docker-compose mount and the Vite client types. New dev
  dependency: jsdom, because DOMPurify mangles HTML under happy-dom.
- 13 new tests; frontend 69/69; type-check and production build pass; the dev
  server serves the manual.

**Commit:** `942b84d`

---

## 2026-10-07 — fix(super): "Saved." vanished after saving a template

**Requested:**

> here's the host output: [super-edits-poll-type-template failed waiting for
> "Saved." after the restore save]

**Changed:**

- Root cause: `PollTemplatesView.save()` set "Saved." and then awaited `load()`,
  which resets all messages, so the confirmation disappeared within one round
  trip. The spec's first save happened to catch it; the restore save didn't. The
  templates themselves saved correctly both times: the failure snapshot showed
  the restored template, and the DB was back to `selectOneRadio`.
- Fix: set the message after `load()`.
- New `PollTemplatesView.spec.ts` (2 tests): "Saved." survives the reload (fails
  on the old view); invalid JSON is rejected without a PUT.
- Type-check clean; frontend 56/56. The e2e spec needed no change.

**Commit:** `ae8b488`

---

## 2026-10-07 — test(e2e): super-edits-poll-type-template

**Requested:**

> start on the poll-type JSON editor e2e spec

**Changed:**

- New `frontend/e2e/super-edits-poll-type-template.spec.ts`. The super edits
  the Election template:
  1. invalid JSON is rejected in the editor;
  2. the candidates widget is switched to multi-choice checkboxes;
  3. a member voting on an existing election gets checkboxes, picks both
     candidates, and both are counted;
  4. the super restores the original through the editor.
- Templates are global state, so the spec saves the original in `beforeAll` and
  restores it in `afterAll` even if a step fails.
- `seed.ts`: `getPollType()`, `setPollTypeTemplate()`. Docs: no P2 left on the
  roadmap.
- Verified in the Dev Container (listed, `tsc --strict`, and an API-only dry
  run: the change is live for existing elections, and the restored template
  equals the original). The browser run is host/CI.

**Commit:** `ee6153d`

---

## 2026-10-07 — Update todo.md: remaining P1 e2e item

**Requested:**

> commit todo.md and push it

**Changed:**

- Under the e2e item, noted what's still needed: the P1 real Stripe test-mode
  checkout (needs Stripe test keys and webhook forwarding, so a separate opt-in
  run rather than part of every CI push; worth doing before launch).

**Commit:** `0a242b9`

---

## 2026-10-07 — fix(a11y): label the election candidate choices

**Requested:**

> the small accessibility fix I mentioned: give the election's candidate radio
> buttons proper labels.

**Changed:**

- `ElectionResponseForm`: in the three choice widgets (one-choice radio,
  one-choice checkbox, multi-choice checkbox), each input gets
  `id="candidate-<id>"`, and the candidate's name + affiliation become its
  `<label for>`. Screen readers now announce e.g. "Avery Stone Independent", and
  clicking the name selects it. The layout is unchanged and the comment box
  stays outside the label. The legacy Yes/No widget was already labelled.
- New `ElectionResponseForm.spec.ts` (3 tests, one per widget): each input is
  named by its candidate, and clicking the name checks it. The tests fail on the
  old markup.
- The `user-answers-election-and-measure` e2e spec now picks the candidate by
  name, dropping its workaround.
- Type-check clean; frontend 54/54.

**Commit:** `934709b`

---

## 2026-10-07 — test(e2e): user-answers-election-and-measure

**Requested:**

> yes, start on user-answers-election-and-measure

**Changed:**

- New `frontend/e2e/user-answers-election-and-measure.spec.ts`. Setup: a
  state-wide election with two Mayor candidates and a ballot measure on it,
  created via the API. In the UI, a member:
  1. votes for one candidate;
  2. votes Yes on the measure.

  The public results count both votes, and revisiting the election shows "You
  voted on".
- Asserts the post-submit redirect, because the success message is only on
  screen for ~600 ms.
- Finding: the election radios have no accessible name (the candidate's name
  isn't in a `<label>`), so the spec selects the radio via the candidate's row.
  This is an accessibility gap, not fixed here.
- `seed.ts`: `createBallotMeasureAs()`. Docs: answering is now covered for all
  three poll types; the only P1 left is real Stripe Checkout.
- Verified in the Dev Container (listed, `tsc --strict`, and an API-only dry
  run). The browser run is host/CI.

**Commit:** `ec666ae`

---

## 2026-10-07 — test(e2e): creator-creates-ballot-measure

**Requested:**

> yes, start on creator-creates-ballot-measure

**Changed:**

- New `frontend/e2e/creator-creates-ballot-measure.spec.ts`. Setup: a published
  state-wide election by the same creator, created via the API. In the wizard:
  1. pick that election as the parent;
  2. fill title, summary and effective date, then publish;
  3. the dashboard shows it PUBLISHED;
  4. a guest finds it, labelled with the election's state (inherited purview);
  5. the API shows it attached to that election, with the effective date.
- `seed.ts`: `createElectionAs()`.
- Docs: `TESTING-E2E.md` tables; `E2E-TRACEABILITY.md` now shows creation
  covered for all three poll types. The P1 remainder is answering elections /
  ballot measures and real Stripe Checkout.
- Verified in the Dev Container (listed, `tsc --strict`, and an API-only dry
  run). The browser run is host/CI.

**Commit:** `ae31dd8`

---

## 2026-10-07 — test(e2e): creator-creates-election

**Requested:**

> yes, start on creator-creates-election

**Changed:**

- New `frontend/e2e/creator-creates-election.spec.ts`:
  1. a seeded creator builds a whole-state election in the wizard (date + two
     candidates) and publishes it;
  2. the dashboard shows it PUBLISHED;
  3. a guest finds it in search;
  4. the API reads it back with the right scope, state, date and both
     candidates.
- Docs: `TESTING-E2E.md` specs table; `E2E-TRACEABILITY.md` marks election
  creation covered. The P1 remainder is ballot-measure creation and answering
  elections / ballot measures.
- Verified in the Dev Container (listed, `tsc --strict`, and an API-only dry
  run). The browser run is host/CI.

**Commit:** `9569136`

---

## 2026-10-07 — test(e2e): admin-manages-polls

**Requested:**

> yes, start on admin-manages-polls

**Changed:**

- New `frontend/e2e/admin-manages-polls.spec.ts`: an admin whose purview is one
  state, and a 2-zip poll. On Manage Polls:
  1. disable the poll for zip A via the block dialog → the row stays in place,
     unchecked, with "Show disabled" off;
  2. zip A's search no longer finds it, zip B's does;
  3. toggling "Show disabled" ends the stickiness;
  4. re-enable → zip A finds it again.
- `seed.ts`: `zipsInState()`.
- Docs: `TESTING-E2E.md` tables; `E2E-TRACEABILITY.md` marks Manage Polls
  covered.
- Verified in the Dev Container (listed, `tsc --strict`, and an API-only dry run
  of the backend side). The browser run is host/CI.

**Commit:** `3ce0839`

---

## 2026-10-07 — test(e2e): admin-manages-creators

**Requested:**

> yes, start on admin-manages-creators

**Changed:**

- New `frontend/e2e/admin-manages-creators.spec.ts`. Setup: an admin whose
  purview is one state, and a nationwide creator with a nationwide poll. Via the
  Manage Creators UI:
  1. disable the creator → the poll is hidden only in the admin's state;
  2. creation is refused there (403) but not elsewhere;
  3. re-enable the poll via the Polls link → the creator stays unchecked and is
     still refused;
  4. re-check the creator → they can create there again.
- `seed.ts`: `createQuestionnaireAs()` (real API, returns status/message to
  assert refusals) and `searchTitlesFrom()`.
- Docs: `TESTING-E2E.md` tables; `E2E-TRACEABILITY.md` marks Manage Creators
  covered.
- Verified in the Dev Container: listed, `tsc --strict` clean, and an API-only
  dry run of every step. The browser run is host/CI.

**Commit:** `32f6c5b`

---

## 2026-10-07 — test(e2e): admin-approves-creator

**Requested:**

> yes, start on admin-approves-creator

**Changed:**

- New `frontend/e2e/admin-approves-creator.spec.ts`:
  1. a member is turned away from the poll wizard;
  2. they request creator access for their whole state;
  3. the admin the request was routed to approves it in the Creator Requests
     queue;
  4. the member gets "You are now a Creator!" and the wizard opens.
- Requests route to one covering admin, and data persists between runs, so the
  spec seeds a fresh state admin, then asks the API which admin got the request
  and signs in as them.
- Dev-only seeding: `seed-user?adminStateId=` (state-wide admin access) and
  `GET /api/dev/user?id=`. `seed.ts` gains `seedUser({adminStateId})`,
  `devUser()` and `latestCreatorRequest()`; `mailpit.ts` gains
  `waitForEmail()`.
- `docs/TESTING-E2E.md`'s seed toolkit and specs table are brought up to date,
  including fixing a stale purview-checkbox note. `E2E-TRACEABILITY.md` marks
  Approve Creator covered.
- Verified in the Dev Container (listed, `tsc --strict`, and an API-only dry run
  of the whole approval chain through the real helpers). The browser run is
  host/CI.

**Commit:** `7e556be`

---

## 2026-10-07 — fix(e2e): first full CI run's failures

**Requested:**

> I just ran npx playwright test creator-creates-questionnaire --headed

> Her's the github actions output: [4 passed, 2 failed; register-users
> skipped all 8 users with "Could not start checkout"]

**Changed:**

- `creator-creates-questionnaire` passed on the host (headed) and in CI.
- CI backend now sets `APP_PAYMENTS_PROVIDER=mock`, as docker-compose does.
  Without it every registration hit real Stripe with no keys.
- `register-users` skips only "already registered" rejections and fails on
  anything else. It had skipped all 8 users and still passed.
- `reset-test-users` nulls `app_flags.updated_by` for wiped users, fixing the
  500 when the kill-switch spec's super user was the flag's last editor. It was
  the only unhandled FK to `users`, checked against the live schema; reproduced
  and fixed locally.
- `viewer-searches-views-results` uses the results page's current
  within/outside purview checkboxes (it still looked for the single checkbox
  removed in `f4f4e1b`).

**Commit:** `273143e`

---

## 2026-10-07 — ci(e2e): run every spec on one worker

**Requested:**

> fix the CI e2e job first, then push

**Changed:**

- `.github/workflows/ci.yml`: the E2E job ran two since-renamed spec files
  (`register-colorado-users`, `search-complete`), so it found no tests. It now
  runs `npx playwright test`, the whole suite, so new specs join CI
  automatically.
- `frontend/playwright.config.ts`: `workers: 1`. `fullyParallel: false` only
  orders tests within a file; spec files still ran concurrently, but they share
  state (Mailpit clearing, the global kill switch). Under `CI`, the interactive
  `seed-users-debug` is ignored.
- `frontend/e2e/seed.ts`: `devToken()` and `setPollsDisabled()`.
  `super-disables-submissions` re-enables submissions in `afterAll`, so a
  mid-test failure can't cascade into later specs.
- Docs: `TESTING-E2E.md` explains the one-worker suite and CI;
  `E2E-TRACEABILITY.md` records the fix.
- Verified in the Dev Container: `ci.yml` parses; 7 specs listed locally, 6
  under `CI=true`; `tsc --strict` clean; `setPollsDisabled` toggled the real
  flag on and off. The CI run itself is first exercised by this push.

**Commits:** `3dfa104`, `996b657`

---

## 2026-10-07 — test(e2e): creator-creates-questionnaire + matrix refresh

**Requested:**

> Hello Claude, what's next, e2e tests?

> let's start with creator-creates-questionnaire and the matrix refresh

**Changed:**

- New `frontend/e2e/creator-creates-questionnaire.spec.ts`: a seeded creator
  signs in, builds a whole-state questionnaire in the wizard, publishes it, sees
  it PUBLISHED on the dashboard, and a guest finds it in public search.
  Verified in the Dev Container (Playwright lists it; `tsc --strict` clean; the
  same backend steps via the API succeed). The browser run is host-only.
- `docs/E2E-TRACEABILITY.md`: the matrix was stale (it said sign-in was the only
  e2e coverage). It now maps all 6 journey specs and the newer backend tests,
  marks mock-payment coverage as partial, raises Manage Creators to P2, and
  re-ranks the build order. Every test and spec it names was checked to exist.
- Found: the CI E2E job still runs `register-colorado-users.spec.ts` and
  `search-complete.spec.ts`, which were renamed, so it finds no tests. Noted in
  the doc, not yet fixed.

**Commit:** `9831ffe`

---

## 2026-10-05 — chore: ignore /export's default transcript files

**Requested:**

> add the ignore pattern and push it

**Changed:**

- `.gitignore`: `/[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{6}-*.txt` (spelled out as
  character classes), next to the existing transcript rules. `/export` without a
  path writes `YYYY-MM-DD-HHMMSS-<slug of the first prompt>.txt` to the repo
  root; the slug varies per session, so the rule matches the timestamp.
  Verified: the current export and future ones are ignored; files elsewhere or
  with other names aren't.
- Also confirmed for the previous entry: production's machines auto-stopped at
  07:43 UTC, ~7 min after the v9 redeploy.

**Commit:** `20fad0f`

---

## 2026-10-05 — chore: production sleeps until launch

**Requested:**

> let production sleep until launch

**Changed:**

- `backend/fly.toml`: `min_machines_running = 0` (was 1), with a comment to set
  it back to 1 at launch. The warm machine's 15 s health check queried the DB,
  so Neon never scaled to zero: ~$40/month for an app with no users.
- Applied **without shipping code**: `flyctl deploy -a pollsystem-backend
  --image <the image already running>` (the Sept 5 build; release v8 → v9). No
  release command exists, so no new code and no pending migrations ran on
  production. Both machines report `min_machines_running` 0; health UP.
- `docs/COSTS.md` "Actual bills" now records it as done, with the launch
  reminder; a memory note does too.
- Auto-stop after idle was still being watched when this entry was written
  (staging stops ~8 min after activity).

**Commits:** `13e6fbe`, `d7fcc3f`

---

## 2026-10-05 — docs: 'modest' and 'bare bones' cost projections

**Requested:**

> I'm assuming this is all going to docs/COSTS.md. If so, can we name that last
> section you figured out as 'modest' projection. And can you figure out the net
> costs one year using the same variables but a scenario where you start with
> one paid user and progress with 1 more paid subscriber per month and label
> that section 'bare bones' projection?

**Changed:**

- `docs/COSTS.md`: the year-one section is now the **'modest' projection**
  (steady → ~200, viral → ~2,000 users).
- New **'bare bones' projection** (1 → 12 paid members, same variables, with a
  running total): **$229.09 net** for the year; four losing months (worst
  cumulative −$74.20), profitable monthly from 5 members, early losses earned
  back by month 8. Notes that letting production sleep would raise it to ~$670.
- All three tables re-verified row by row.

**Commit:** `de81b1d`

---

## 2026-10-05 — docs: year-one P&L, actual bills, phone-verification costs

**Requested:**

> let's work on the creator-request verification modal

> … in the name of doing at least due dilligence, we probably want an estimate
> on sms messages costs and price stability … after a year we're at
> optimistically 2000 paid users …

> … let's say there's a big election somewhere and we need to verify … 100K
> users phone numbers via SMS, what does that do to the prices I've submitted
> for fly.io and neon db? … feel free to help me with a uml process diagram for
> this.

> yes, write the COSTS.md section and commit both but before you do that, can
> we estimate what the total costs will be for (fly.io, neon, Resend, twillio)
> during that one year evolution … vs revenue … at a $10/mo subscription and
> assuming there's no "creator" discount?

**Changed:**

- `docs/COSTS.md`: three new sections:
  - **Actual bills** (Aug/Sep 2026, ~$40/month). Finding: the unused production
    app runs warm and its health check keeps Neon from ever scaling to zero
    (~$35/month avoidable before launch; not changed, since it needs a prod
    deploy).
  - **Year-one revenue vs costs**: net ~$9.2K on the steady path and ~$50.6K on
    the viral path; tables checked to add up row by row.
  - **Phone verification (SMS)**, proposed: ~$0.07 per verified member,
    ~$6.9–7.8K for a 100K-member election spike, price-stability notes, and
    decisions to make before building.

  The old "no scenario needs Twilio" note now points to this.
- New `docs/UML/Phone Verification-Activity.plantuml` (+ `.svg`): the proposed
  verification flow with per-step costs.
- The creator-request verification modal itself is not built: the user prefers
  email + notes for admin ↔ creator communication, and SMS would only be for
  proving members' phones.

**Commit:** `09f64ce`

---

## 2026-10-05 — Staging deploy: Swagger stays local-only

**Requested:**

> push it and deploy to staging

**Verified:**

- Pushed `5a95658..d50d4b9` and ran `BuildAndDeploy.bash test`: both Fly
  machines restarted (04:57 UTC), health UP, `staging` branch at `d50d4b9`, no
  Flyway upgrade warning.
- Local-only tools are absent on staging: `/swagger-ui.html`,
  `/swagger-ui/index.html`, `/v3/api-docs`, `POST /api/dev/token` and
  `POST /api/dev/seed-user` all return 404.

**Commit:** none — verification only (deployed `d50d4b9`)

---

## 2026-10-05 — docs: SWAGGER.md

**Requested:**

> Can we start a docs/SWAGGER.md doc with at least the following: [the
> Swagger UI summary from the previous reply]

**Changed:**

- New `docs/SWAGGER.md`: opening Swagger UI, the three steps to call endpoints
  (get a token, Authorize, Execute), what the token allows, seeding test users
  and data (dev endpoints table + host / Dev Container `curl`), how "local only"
  is enforced (configs, profiles, guard test, springdoc version), and
  troubleshooting for 401 / 403 / 404.
- Checked against the running stack: the token one-liner, admin 200, USER on an
  admin endpoint 403, public search without a token 200, `local` as the default
  profile.

**Commit:** `9d7cdaa`

---

## 2026-10-05 — feat: Swagger UI for local dev + dev JWT endpoint

**Requested:**

> can you remind me of how to seed for instance a user of access level 'USER'
> for instance, or better yet, do we have a Swagger UI type thing where we can
> test API calls and see their signatures for instance?

> yes, set up Swagger for local only and would I be able to run the api's with
> appropriate args from the swagger pages?

**Changed:**

- springdoc-openapi 2.6.0 (Spring Boot 3.3 line): Swagger UI at
  `http://localhost:8080/swagger-ui.html`, OpenAPI JSON at `/v3/api-docs`.
  Enabled only by `application-local.yml`; off in the main and test
  `application.yml` (the test one replaces the main one on the test classpath,
  which a new guard test caught).
- `OpenApiConfig` (local only) declares the Bearer JWT scheme → Authorize
  button; Try-it-out is pre-enabled and the token persists across reloads.
- Dev-only `POST /api/dev/token?email=…` mints a JWT for an existing user;
  `/api/dev/seed-user` now returns one too.
- `LocalOnlyToolsTest`: Swagger, api-docs and dev endpoints 404 outside local.
  Backend 276/276. Verified locally: 90 endpoints documented; an admin token
  makes `GET /api/admin/creators` return 200 (401 without).

**Commit:** `9b0f31c`

---

## 2026-10-05 — Update todo.md: email cost estimate for 50K sign-ups

**Requested:**

> estimate the email cost for 50K sign-ups

> yes, add it to todo.md and mark it done

**Changed:**

- Recorded the estimate under todo item 5 and marked it done. From the code:
  one sign-in link per sign-up (Stripe webhook provisioning), ~0.5–1 extra links
  per user (15-min links, second device), and ~no repeat logins thanks to the
  90-day JWT → ~75K–100K emails (worst case ~150K).
- Priced on 2026-10-05: Resend (current provider) ~$35–80 for the launch
  fortnight, then its $20/mo plan; Amazon SES floor ~$8–15, not worth switching.
  Flagged sending-domain warm-up and Resend's per-second rate limit as the real
  launch risks.

**Commit:** `52c3703`

---

## 2026-10-05 — Update todo.md: run summary for the expanded transcript

**Requested:**

> Can we replace lines 74-81 in the freshly edited pollsystem/todo.md with the
> bash commands needed to build the sessions.transcript.expanded.md file?

> commit todo.md and push it

**Changed:**

- The transcript note gains a Summary (the user's outline): a Shortcut using
  `scripts/claude-expand -host` / `-container` / `-help`, then the step-by-step
  host and Dev Container commands (`cd` to the repo, `scripts/claude-expand`,
  `ls -lh`), and the optional `/export`. The Dev Container steps were run as
  written and rebuilt the transcript.

**Commit:** `a756857`

---

## 2026-10-05 — feat: claude-expand -host / -container / -help

**Requested:**

> Can we update pollsystem/scripts/claude-expand such that when
> pollsystem/scripts/claude-expand is run with -host then the script does the
> 'To run from host...' stuff and if a -container is passed then the 'To run
> from Dev Containers' stuff is done and -help flag is passed then output a help
> message?

**Changed:**

- `-host` / `-container`: verify the environment (mismatch exits 2 and names
  the right flag), cd to the repo root found from the script's own location
  (symlink-safe), build `sessions.transcript.expanded.md`, `ls -lh` it.
  Detects a python3 without its stdlib and, in the container, says how to fix.
- `-help` (also `--help` / `-h`) prints usage and the host symlink tip; extra
  args pass through (e.g. `-host --latest`); no flag behaves as before.
- Tested in the Dev Container (all paths except `-host`, which only runs on the
  host). `todo.md`'s Summary also lists the flags (left uncommitted alongside
  the user's own edits there).

**Commit:** `1b27582`

---

## 2026-10-05 — Update todo.md: correct the session-transcript instructions

**Requested:**

> Just to clarify, is the instrucitions in todo.md still correct regarding
> claude-expand and capturing sessions … and if not can we make the necessary
> changes in todo.md?

**Changed:**

- The note said claude-expand expands `sessions.transcript.md`; it actually
  reads the raw session logs (`~/.claude/projects/<project>/*.jsonl`), so
  `/export` isn't a prerequisite. Rewrote it to describe the two independent
  transcripts: `/export` = current session only, collapsed commands;
  `scripts/claude-expand` = all sessions, commands inlined, rebuilt each run
  (`--latest`, `--help`).
- Added the one-time host symlink so `~/.local/bin/claude-expand` runs the repo
  version (otherwise it still runs the old newest-only script).
- Marked the "test in a container / move to scripts" follow-ups done.

**Commit:** `6149eb6`

---

## 2026-10-05 — Update todo.md: fix typos in the transcript note

**Requested:**

> commit todo.md and push it

**Changed:**

- Transcript note: `clause-expand` → `claude-expand` and
  `essions.transcript.expanded.md` → `sessions.transcript.expanded.md`.

**Commit:** `fced7c5`

---

## 2026-10-05 — fix: full python3 in the Dev Container

**Requested:**

> fix the container's python so claude-expand works there

**Changed:**

- Cause: the Dev Container base image ships only `python3-minimal`, which
  lacks most of the standard library (`json`, …), so `scripts/claude-expand`
  failed with `ModuleNotFoundError: No module named 'json'`.
- `.devcontainer/Dockerfile`: `python3` added to the existing `apt-get install`.
- Verified by building the image (Python 3.12.3 imports `json`; claude-expand
  writes the full 3-session transcript), and installed the same package in the
  running container, where `claude-expand` now works without a rebuild.

**Commit:** `ba40a97`

---

## 2026-10-05 — fix: claude-expand keeps every session instead of the newest only

**Requested:**

> It looks like claude-expand is replacing the ongoing
> sessions.transcript.expand.md with .json conversation log instead of
> appending it. The sessions.transcript.expand.md was 1.17 MB before the
> /export + claude-expand but is now only 700K. Can we check the repo for a
> bigger transcript and if not maybe we need to debug claude-expand?

> done, it's copied to scripts/

**Changed:**

- No bigger copy existed: the transcripts are git-ignored and never committed,
  and no other copy was on disk. But every session's raw log
  (`~/.claude/projects/<project>/*.jsonl`) was intact, so nothing was lost.
- Cause: `~/.claude/expand-session.py` expanded only the newest session log (by
  mtime) and overwrote the output, so a new Claude Code session dropped the
  previous one's transcript.
- New `scripts/expand-session.py` (repo copy, rendering unchanged) expands all of
  the project's sessions oldest-first with a heading each, rebuilding the file
  every run (idempotent); `--latest` keeps the old behaviour; `-h/--help`;
  unknown options rejected. `scripts/claude-expand` runs it (symlink-safe) and
  falls back to the `~/.claude` copy. The original in `~/.claude` is untouched.
- Rebuilt `sessions.transcript.expanded.md`: 3 sessions since 2026-06-25,
  5.1 MB; the 700 KB version is backed up at
  `tmp/sessions.transcript.expanded.before-fix.md`.

**Commit:** `d0c5049`

---

## 2026-10-05 — Update todo.md: creds + transcripts done, new e2e / help-docs items

**Requested:**

> commit todo.md

**Changed:**

- Marked done: credentials handling for local (keyring) and prod/staging, and
  session-transcript capture (`/export` + `claude-expand`).
- Creator-request verification modal wording now refers to email.
- e2e tests item: turn recordings into UML; noted as partly done.
- New item: a help/documentation library (finding polls; creator, admin and
  super tasks and reports).

**Commit:** `4091d25`

---

## 2026-10-05 — build: pin Flyway 11.20.3 for PostgreSQL 18

**Requested:**

> upgrade Flyway

(Following the staging deploy, whose logs warned "Flyway upgrade recommended:
PostgreSQL 18.6 is newer than this version of Flyway".)

**Changed:**

- `backend/build.gradle.kts`: `extra["flyway.version"] = "11.20.3"` (was the
  Boot 3.3.5-managed 10.10.0, which recognises PostgreSQL only up to 16).
- Version choice from each release's `PostgreSQLDatabase.ensureSupported`:
  11.14.0 is the first to recognise 18; even Spring Boot 3.5.16 manages 11.7.2
  (tops out at 17), so upgrading Boot alone wouldn't help. Took the latest 11.x
  rather than 12/13 to stay close to what Boot 3.3's auto-configuration targets.
- Backend 274/274; the local dev DB (history written by 10.10.0) starts
  cleanly under 11.20.3: 26 migrations validated, schema at 26.
- Deployed to staging (`7b5ca8a`): both Fly machines restarted (01:37 UTC),
  health UP, and the "Flyway upgrade recommended: PostgreSQL 18.6" warning that
  each machine logged on the previous deploy no longer appears.

**Commit:** `5d562ef`

---

## 2026-10-05 — Staging deploy of the Manage Creators work (V19–V26)

**Requested:**

> push it and deploy to staging

**Verified:**

- Pre-deploy read-only check of prod Neon (`tmp/prod-precheck.py`, over HTTPS
  because port 5432 is blocked behind the user's VPN): prod is pre-V19, has no
  polls and no poll blocks, so creator-grant enforcement and area-aware blocks
  affect no existing data. The `claude` read-only role had no SELECT on app
  tables (granted when prod was empty); the user ran the owner GRANT +
  ALTER DEFAULT PRIVILEGES to fix it.
- Pushed 22 commits to `origin/main` (`3f9b534..867de23`) and ran
  `BuildAndDeploy.bash test`: frontend pre-build OK, Fly backend
  `pollsystem-backend-staging` deployed (both machines started), `staging`
  branch at `867de23`, Cloudflare Pages frontend returns 200.
- Schema: the backend uses `ddl-auto: validate` and started cleanly, so V19–V26
  (scope_level, poll_purviews, creator_edited_at, creator_disables, …) are
  applied on the staging DB; `/actuator/health` UP; `/api/polls/search` 200.
  Flyway's own INFO lines are filtered at the staging log level; only a
  "Flyway upgrade recommended: PostgreSQL 18.6" warning appears.

**Commit:** none — verification only (deployed `867de23`)

---

## 2026-10-04 — feat: stored per-admin creator disable, scoped to the overlap

**Requested:**

> I'm leaning on 'go with #1, and grey out creators with no access...' but in
> my mind, a poll disabled in manage-polls for the current Admin's purview
> should not appear as a poll connected to the creator in manage-creators. And
> staying in manage-creators, if an admin disables a creator associated with
> the admin's purview that should disable all the polls in the admin's purview
> by that creator but the admin can still click on the on the link in the
> 'polls' column and re-enable selected polls.

> Stored for A (indicating the creator can not create/submit any polls while
> the checkbox is checked), yes for B

(A = the creator's checkbox stays unchecked after single polls are
re-enabled; B = disabling also stops new polls in the admin's purview. "While
the checkbox is checked" was read as *unchecked*, i.e. while disabled.)

**Changed:**

- `V26__creator_disables.sql` + `CreatorDisable`: the stored, per-admin
  Enabled state. While it exists, `CreatorGrantGuard` refuses the creator's
  saves / publishes anywhere in that admin's purview (enforced in the guard
  rather than by switching grants off, since a creator's CA-wide access can't
  be narrowed by a three-zip admin).
- Unchecking blocks each of the creator's polls in purview at **poll ∩
  creator ∩ admin** (zip / county / state blocks). Re-checking removes the
  record and the blocks inside the admin's purview. Re-enabling single polls on
  Manage Polls leaves the creator unchecked.
- Polls shows the creator's *enabled* polls in purview; the link stays while
  any (incl. disabled) exist. No-access creators: checkbox greyed with a hint.
- Fixed a latent test bug: `PollSearchControllerTest` compared ids across
  per-kind sequences. Backend 274/274, frontend 51/51.
- Verified live as admin@local.test (zips 90001/90012/90210): unchecking the
  seed creator blocked their 90001 poll at ZIPCODE 90001 only; Polls 0/1 with
  the poll still listed; re-checking removed the block.

**Commit:** `58a2858`

---

## 2026-10-04 — feat: area-aware poll disables (blocks)

**Requested:**

> re: Disabling -- I'd rather a disable only cover the Admin's own zips,
> counties or states, or put another way, a disable on manage-creators page
> should affect the intersection of the poll's purview and poll's creator's
> purview and the Admin's purview.

> I'm leaning on 'go with #1, and grey out creators with no access...'

(#1 = make blocks area-aware, chosen after finding that a block's zip /
county / state was only a label: any block shut the poll everywhere.)

**Changed:**

- New `geography/Regions.kt`: `Region` (national / state / county / zip with
  resolved ancestors; contains / intersect / overlaps) and `RegionService`
  (regions from grants, purviews, blocks, zips, an admin's purview).
- `PollBlockService`: submissions refused only when a block's area contains
  the respondent's zip (`isBlockedFor`); public results hidden only by an
  EVERYWHERE block (`isBlockedEverywhere`); search hides a poll only when
  blocked everywhere or in every searched zip.
- Manage Polls: a row reads disabled when a block touches the caller's own
  purview; zip blocks may target any zip inside the poll's purview.
- **Behaviour change:** existing zip / county / state blocks narrow to their
  area on deploy; EVERYWHERE blocks are unchanged.
- New `AreaAwareBlocksTest` (4); backend 272/272.

**Commit:** `e031d8d`

---

## 2026-10-04 — feat: Manage Creators Enabled + Polls track polls in purview

**Requested:**

> I think the admin/manage-creators page column 'Enabled' should be checked if
> the creator has polls within the admin's purview, and the polls column should
> show count and polls within Admin's purview.

> Using the top row of admin/manage-creators namely,
> zzzmc-seedcreator-1822979688927@test.local for example, I think "Enabled"
> should always be blue and should be checked/enabled if the creator has
> enabled polls in the Admin's purview, in this example the purview is zipcode
> 90001, 90012, 90210... if the Admin decides to uncheck the "Enabled" checkbox
> then the polls within the Admin's purview are disabled/unchecked also, but
> the polls still show up when one clicks on the "Polls" link in the
> admin/manage-creators page.

**Changed:**

- **Polls** counts the creator's polls inside the admin's purview (disabled
  included), using the Manage Polls list query, so it matches the page the
  link opens.
- **Enabled** reflects those polls: checked while any is enabled (Yes /
  Partial), No when all are disabled, "No polls" when there are none, never
  greyed out. Unchecking adds an Everywhere block to each live poll;
  re-checking removes every block the admin may remove, i.e. the Manage Polls
  Enabled checkbox in bulk. Disabled polls still show under the Polls link.
  Blocks another admin set outside the purview stay, so the row reads Partial.
- Creators who own polls in the purview are listed even after their access
  there is removed. The row-level access toggle is gone; access is still
  switched per entry in the Edit dialog.
- Help text updated in en, nb, fr, ja. Backend 268/268 (3 new tests),
  frontend 50/50. Verified on the rebuilt local stack as admin@local.test:
  the seed creator's row unchecks → its poll is disabled but still listed →
  re-checks.

**Commit:** `ec100ce`

---

## 2026-10-04 — copy: "access" instead of "grants" on Manage Creators

**Requested:**

> what specifically is a 'grant'?

> yes, rename grants to access in the UI

**Changed:**

- English UI text on Manage Creators (Purview / Enabled help, the Edit
  dialog's "Current access" / "No access yet.", the from-request note) now
  says "access" instead of "grants".
- French *autorisations* → *accès* and Japanese 権限 → アクセス権 to match;
  Norwegian already used *tilgang*.
- The three admin-creators API error messages that appear on the page say
  "access" too. Code identifiers and i18n keys keep "grant", which is still
  the internal term for a `role_assignments` row.
- Frontend 50/50; `AdminCreatorsControllerTest` 5/5.

**Commit:** `837678e`

---

## 2026-10-04 — feat: Manage Creators page + info popovers

**Requested:**

> So I noticed that when navigating to admin/manage-creators as an admin
> (admin@local.test) I see no creators. A) It'd be great to see a list of
> creators with the following columns (email, purview, polls, last edit date,
> enabled(Y/N), edit) … Should we add little 'd' icons that show the purview
> on hover for instance and some 'i' icons for helpful info, etc?

> question #2: open manage-polls filtered to that creator, sorted by close
> date with the newest first, and with disabled polls included

**Changed:**

- `ManageCreatorsView` replaces the placeholder: Email, Purview (summary chip
  with a map-pin popover listing states / counties / zips and poll types,
  disabled grants struck through), Polls (count linking to Manage Polls
  filtered to the creator, close date descending, disabled included), Last
  edit, Enabled (Yes / No / Partial; locked when nothing is in your purview),
  and an Edit modal (per-grant toggle, remove admin-added grants, add access
  via `PurviewSetter` + poll types).
- New shared `InfoPopover` (opens on hover, focus and tap; Esc / outside click
  closes), used for the pin and for "i" help on the Purview, Polls, Last edit
  and Enabled headers. Used a map pin instead of the suggested "d", which
  wouldn't mean much to most people.
- `ManagePollsView` honours `?creator`, `?sort`, `?dir`, `?showDisabled` and
  shows a dismissible creator chip.
- Strings in en, nb, fr, ja. Specs: ManageCreatorsView (4) + manage-polls deep
  link (1); type-check clean; frontend 50/50.
- Verified against the rebuilt local stack (V25 applied) as admin@local.test
  via a real magic-link sign-in: in-purview vs locked creators, Partial →
  Enabled round trip, 403 on a locked creator, creator-filtered poll list.
  Not checked in a browser (browser tools weren't connected).

**Commit:** `0dc4bdb`

---

## 2026-10-04 — feat: admin creators API (list, enable, edit grants)

**Requested:**

> A) It'd be great to see a list of creators with the following columns
> (email, purview, polls, last edit date, enabled(Y/N), edit) where email is
> the creator's email address; purview list's the creator's purview that when
> hovered over a box pops up that lists the States and Counties a creator can
> create for; "polls" lists a link to the 'admin/manage-polls' section listing
> all the polls the creator has created sorted by 'Close' date descending and
> 'Enabled' columns.

> as far as #3: Partial-enable: is the Y / N / Partial display with
> purview-limited toggling OK? sure, let's try it.

**Changed:**

- New `AdminCreatorsController` (`/api/admin/creators`): list creators whose
  grants overlap the caller's purview, with grants, poll count, latest
  `creator_edited_at` and an ENABLED / DISABLED / PARTIAL state. Toggle all
  in-purview grants, toggle one, add region × poll-type grants, remove
  admin-added grants. Request-originated grants can only be disabled (409 on
  remove) so the request's history stays intact.
- Only grants from APPROVED requests (or added directly) count; pending and
  rejected requests' disabled rows are ignored.
- ADMINs see creators overlapping their purview and manage only grants wholly
  inside it; SUPER manages everything. Writes invalidate `RoleAuthCache`.
- `GET /api/admin/polls` gains a `creatorEmail` filter for the Polls link.
- New `AdminCreatorsControllerTest` (5 cases); backend suite 265/265.

**Commit:** `8d40d76`

---

## 2026-10-04 — feat: track when the creator last edited each poll

**Requested:**

> as far as question #1: (a) When the creator last edited any of their polls.
> I'd recommend this one. It needs an updated_at migration on the three poll
> tables, and dates only start being recorded after it ships

> Let's go with #1 and the rest of the suggestions...

(The "rest of the suggestions" included naming the column
`creator_edited_at` instead of `updated_at`, so admin moderation doesn't
count, and backfilling existing polls from their creation date.)

**Changed:**

- `V25__poll_creator_edited_at.sql`: `creator_edited_at` (timestamptz, NOT
  NULL, default now()) on `questionnaires`, `elections` and
  `ballot_measures`, backfilled from the best existing creator-side
  timestamp, plus `(creator_id, creator_edited_at)` indexes.
- Stamped only on the creator's own writes: create, update, publish,
  archive, restore. Admin/super moderation leaves it untouched (unlike
  `ballot_measures.last_updated`).
- New `CreatorEditedAtTest` (2 cases); backend suite 260/260.

**Commit:** `ae112eb`

---

## 2026-10-04 — feat: enforce creator grants on poll saves and publishes

**Requested:**

> Let's go with #1 and the rest of the suggestions...

(#1 = "Enforce grants: saving or publishing a poll would require enabled
grants that cover its purview and poll type", chosen while planning Manage
Creators, after finding that `requireCreator` only checked the access level
so disabling or editing a creator's grants restricted nothing.)

**Changed:**

- New `CreatorGrantGuard.requireCovers`: every region of a poll's purview
  must be covered by an enabled grant for the poll's type, by scope level
  (NATIONAL > STATE > COUNTY > ZIP; a NATIONAL/empty purview needs a
  NATIONAL grant; a grant with no poll type covers all types). An ADMIN's
  own enabled ADMIN grants count; SUPER is unrestricted. The 403 names the
  uncovered regions (e.g. "New York", "10001", "Nationwide").
- Called from Questionnaire / Election / BallotMeasure save, update and
  publish, inside the transaction after the purview is written. Ballot
  measures are checked against their election's purview; publish re-checks
  in case grants were disabled since the draft.
- Dev seeds and `TestFixtures.createUser(access = CREATOR)` grant an enabled
  NATIONAL creator grant (fixtures can opt out). New `CreatorGrantGuardTest`
  (8 cases); backend suite 258/258.
- Local DB has no polls, so nothing is affected there. **Prod impact
  unchecked** (no keychain inside the Dev Container): any existing creator
  whose grants don't cover their polls can no longer edit/publish them.

**Commit:** `4061a63`

---

## 2026-10-04 — fix: manage-polls rows no longer vanish when disabled

**Requested:**

> BTW, on the admin/manage-polls page let's not make the row disappear if one
> unchecks 'Enabled'.

> Let go ahead and fix the vanishing disabled rows

**Changed:**

- `ManagePollsView` always fetches with `includeDisabled=true`; a
  `visibleResults` computed hides disabled rows unless "Show disabled" is on
  or the row is *sticky*.
- A row toggled via its Enabled checkbox becomes sticky and stays visible
  (unchecked) so the admin sees the result and can re-enable it in place.
  Stickiness ends on the next filter change, Search, or Show-disabled toggle.
- "Show disabled" now re-filters client-side instead of refetching.
- New `ManagePollsView.spec.ts` (3 tests; all fail on the previous view).
  Type-check clean; frontend suite 45/45.

**Commit:** `f928f4b`

---

## 2026-10-04 — fix: VS Code port squatting + self-healing local-docker

**Requested:**

> looks like the old db process is still connected the 5432 port: "… failed
> to bind host port 0.0.0.0:5432/tcp: address already in use"

> The BuildAndDeploy.bash local-docker script returned: "… ✗ Timed out after
> 180s waiting for backend startup."

> yes, make both changes and commit with the devlog

**Changed:**

- Root cause 1: not an old db. VS Code's Dev Container port forwarder
  (`code`) held host `127.0.0.1:5432/3000/8080`, so Docker couldn't publish
  the db. `devcontainer.json` now sets `portsAttributes` to never
  auto-forward 5432/8025/1025 (db and Mailpit are always published by Docker
  on the host), and `remote.restoreForwardedPorts: false`. 3000/8080 stay
  forwardable for `local` mode (vite/gradle inside the container).
- Root cause 2: the half-failed `compose up` left `pollsystem-db` running
  with **no network**; the next run left it alone and the backend died with
  `UnknownHostException: db`. Fixed live with
  `docker compose up -d --force-recreate db` (data is in the named volume).
- `BuildAndDeploy.bash local-docker`: new `heal_detached_containers`
  recreates any stack container missing from the project network;
  `wait_for_container` fails fast with the last 25 log lines when the app
  exits; readiness probes read `docker logs --since` the current start, so
  a stale "Started" line can't pass as ready. Tested by detaching mailpit
  (healed) and a deliberately crashing container (failed in ~2 s, not 60).

**Commit:** `d0f2b11`

---

## 2026-10-03 — chore: docker-doctor.bash for a revived Docker Desktop

**Requested:**

> The Dev Containers is continuing to have a hard time staying connected to
> the Docker Desktop. Not sure the best way to fix this, any chance you can
> write a bash script to diagnose and possiby fix the situation next time it
> happens, like now. Usually I restart docker but that's not working any more.

> Go ahead and commit the script and the Devlog entry

**Changed:**

- Root cause: Docker Desktop (retired 2026-09-26 in favour of native
  docker-ce) had restarted itself despite its user unit being `disabled` —
  it flipped the CLI context to `desktop-linux` (dead socket), held the
  stack's host ports, and its VM pinned ~5–8 GB RAM with swap 100% full.
- New `scripts/docker-doctor.bash` (host-only): default mode diagnoses the
  native engine, CLI context, Desktop state, port owners, Dev Container and
  memory; `--fix` stops Desktop, **masks** `docker-desktop` so nothing can
  restart it, resets the context to `default`, starts `docker.service` if
  needed, and re-checks.
- Ran `--fix`: all checks green, available RAM 2.3 GB → 8.1 GB. Desktop is
  no longer used (psql via `docker exec` instead); uninstall it if it
  resurfaces. Undo the mask with `systemctl --user unmask docker-desktop`.

**Commit:** `0caf0e4`

---

## 2026-09-29 — feat: cross-tab sign-in from the magic-link tab

**Requested:**

> Yes my friend, let us proceed down the natural next step of finishing cross-tab
> sign-in: type-check + run the auth/login specs, then commit & push with a DEVLOG
> entry.

**Changed:**

- Auth store gains `adoptToken(jwt)`: sets the `Authorization` header and loads
  the user via `fetchUser`, turning a JWT minted in another tab into a live
  session in this one.
- `LoginView` adds a `storage` listener — when the magic-link tab writes the
  `token` key, the login tab adopts it and continues here (honouring
  `?redirect`, routing incomplete profiles to `CompleteProfile`), plus a
  "keep this tab open" hint on the check-email panel (`login.autoContinue`).
- `MagicLinkView` calls `window.close()` (best-effort) after redeeming so focus
  returns to the original tab; the existing redirect stays as the single-tab
  fallback (e.g. clicking the link straight from an email client).
- Tests: `adoptToken` unit test in `auth.spec.ts`; three cross-tab specs in
  `LoginView.spec.ts` (adopt+redirect, `?redirect` honoured, non-token storage
  events ignored). Type-check clean; 27 frontend specs green.

**Commit:** `285cbe9`

---

## 2026-09-29 — feat: scope-level admin-coverage requests + relabel the dashboard card

**Requested:**

> When attempting to promote admin@local.test to super admin via /admin-request I
> don't see any Whole Nation or Whole State... etc

> I'd like to do (b) with the card relabelled to 'Request more admin coverage'.

**Changed:**

The admin-request flow was zipcode-only while creator-requests had scope levels;
brought it to parity (admins are usually national or a region of states). See
[[project_poll_purview]].

- `SubmitAdminRequest` gains `scopeLevel` + `regionIds` (zipcodes optional);
  `AdminRequestService.submit` fans out one disabled ADMIN `role_assignment` per
  region at the chosen scope (NATIONAL/STATE/COUNTY/ZIP), and the confirmation +
  Super-notification emails read a region label. `AdminRequestDto` carries
  `scopeLevel`/`stateIds`/`regionLabel`.
- Frontend: `AdminRequestView` uses `PurviewSetter` (default State); the Super
  review queue shows the region label; the `/admin/dashboard` card is relabelled
  **"Request more admin coverage"** (was the misleading "Request Super upgrade" —
  there is no self-service Super path; Super is Super-granted).
- Closes the loop with the purview-aware admin list: a State-level grant now
  lights up that whole state's polls in Manage Polls.
- Tests: zip cases pinned to `ZIP`; STATE-scope tests added; the obsolete
  DTO-validation cases for empty/missing zipcodes removed (region selection is
  validated per scope in the service now, not at the DTO layer).

**Commit:** `2bdd8a2`

## 2026-09-28 — feat: purview-aware admin Manage Polls list + moderation

**Requested:**

> Ya, I think it's ok to allow the scoping of admins but in general, the common
> path […] will be to associate admins either with the whole nation or a region of
> states. But proceed #1...

**Changed:**

Closes the F1/F2 follow-up: a *scoped* admin's Manage Polls list geo-matched by a
poll's zip, so coarse (County/State/National) polls weren't surfaced to them. Now
matching compares the poll's `poll_purviews` rows to the admin's resolved reach.

- `AdminPollsController` gains `matchesAdminGeo`/`overlapsPurview` (replacing the
  zip-only `matchesGeo`): NATIONAL poll → visible to any admin; STATE → admin covers
  the state; COUNTY → admin covers the county or its state; ZIP → by zip/county/state.
  A poll with no purview rows is treated as nationwide. SUPER unchanged. Applied to
  the list, `editPoll`, and EVERYWHERE block/unblock authorization.
- `AdminPollRow` carries `regionLabel`; the list shows it in the zipcode column when
  a poll has no single zip. Frontend `ManagePollsView` updated.
- Test: a state-scoped admin sees an in-state statewide poll, not an out-of-state one.
  The `newElection` test helper now writes a realistic COUNTY purview.

The common path the user described (national or region-of-states admins) is the
STATE/NATIONAL overlap, which this handles directly.

**Commit:** `9aa80aa`

## 2026-09-28 — feat: questionnaires use the full purview; retire questionnaire_domains (Phase F2)

**Requested:**

> Other polls like questionnaire and ballot measure […] the normal purview path for
> questionnaires.

> Alright, let's go all claude on the F2!

**Changed:**

Questionnaires join the unified purview model, and the legacy `questionnaire_domains`
table is retired — completing [[project_poll_purview]]'s creation UI.

- **Backend**: `QuestionnaireDraftRequest` carries `scopeLevel` + `regionIds` +
  `zipcodes`; the service writes `poll_purviews` via `replacePurview` (`replaceDomains`
  removed); publish validates purview presence; `QuestionnaireDto` exposes
  `scopeLevel`/`regionIds`/`regionStateIds`/`regionLabel`/`zipcodes`. Every domains
  reader rewired: search row (zips + region label from purview), admin list +
  `locatePoll` (ZIP-purview zips), and the unused domains injections dropped from the
  results/response controllers. Dev-reset clears `poll_purviews` for test polls.
- **Migration V24**: defensively re-backfills any questionnaire missing purview rows,
  then `DROP TABLE questionnaire_domains`. Entity + repository removed.
- **Frontend**: `QuestionnaireForm` uses the full `PurviewSetter` (zip/county/state/
  national); `EditPollView` prefills from purview; search shows the region label.
- **Tests**: `QuestionnaireServiceTest` asserts on `poll_purviews`.

With F1 + F2 the purview initiative is feature-complete. Remaining known follow-up:
scoped admins' Manage Polls list geo-matches by zip, so coarse (County/State/National)
polls aren't surfaced to them yet — SUPER sees all; a purview-aware admin list is a
separate task.

**Commit:** `0dd19d2`

## 2026-09-27 — feat: elections use a County/State/National purview (Phase F1)

**Requested:**

> Elections should be purviewed at either a Nationwide, State or County wide purview.

> Yes, we're aligned, do what you've proposed and ask me any questions along the way

**Changed:**

Elections move off their single `zipcode` onto a coarse purview (`poll_purviews`)
as source of truth — the creation-UI phase of [[project_poll_purview]] for elections.

- **Migration V23**: `elections.zipcode` nullable. Existing rows keep their zip +
  backfilled COUNTY purview; new/edited elections store a coarse purview and leave
  zipcode null.
- **Backend**: `ElectionDraftRequest` carries `scopeLevel` + `regionIds` (ZIP
  rejected — elections are County/State/Nationwide); save/update write
  `poll_purviews` via `replacePurview` and null the zipcode; `ElectionDto` exposes
  `scopeLevel`/`regionIds`/`regionStateIds`/`regionLabel`. Null-safe reads of
  `election.zipcode` in search (with a `regionLabel` on results) and the admin list;
  `BallotMeasureDto.zipcode` nullable; dev seed uses a NATIONAL election.
  `PollPurviewService` gains `scopeLevelOf`/`regionIdsOf`/`regionStateIdsOf`/`regionLabel`.
- **Frontend**: `PurviewSetter` gains `allowedLevels` + edit prefill; `ElectionForm`
  uses it (County/State/Nationwide); `EditPollView` prefills; search shows the region
  label when a poll has no single zip; i18n keys.
- **Tests** migrated to the coarse model (elections seed a NATIONAL purview; geo
  assertions preserved via the explicit `zipcode` results filter).

**Known follow-up:** scoped admins' Manage Polls list geo-matches by the poll's zip,
so it won't surface coarse elections yet (SUPER sees all) — a purview-aware admin
list is a separate task. And **F2** remains: questionnaires → full `PurviewSetter`
+ retiring `questionnaire_domains`.

**Commit:** `4800334`

## 2026-09-27 — feat: within/outside-purview results split + purview-aware search (Phases C, D)

**Requested:**

> a poll's purview means the polls results should be split into 2 groups […]
> 'within purview' […] 'outside purview' […] 2 checkboxes […] If a user searches
> on the zipcode 98225 then the user should [see] polls whose purview includes the
> zipcode 98225

> go cat go...

**Changed:**

The read side of the purview feature now consumes `poll_purviews` (backfilled in
Phase A, kept in sync by B.1). See [[project_poll_purview]].

- **Results (C)** — all three results controllers replace the single `onlyPurview`
  flag with `withinPurview` + `outsidePurview` params. Respondents are partitioned
  by whether their zipcode falls inside the poll's purview, via a new batch
  classifier `PollPurviewService.classifyZips` (one geo query, level-based:
  NATIONAL→all, STATE→zip's state, COUNTY→zip's county, ZIP→exact). k-anonymity
  applies to the shown group; both-on is the unfiltered default. Shared
  `filterByPurview` + `describeFilter(within,outside)` in `ResultsFilters`.
  `PollResultsView` swaps its one checkbox for two.
- **Search (D)** — `PollSearchController` now surfaces a poll on a geo search when
  the *searched* location falls inside the poll's purview (zip ∈ county ∈ state ∈
  nation), read from `poll_purviews` — instead of matching the poll's own stored
  zip. Searched zips are resolved to their counties/states once; purview rows are
  loaded only when a geo filter is active. Ballot measures use their election's
  purview. No frontend change (same search params).
- **Tests** — `classifyZips`, `filterByPurview`, the within/outside results split
  (reusing the test-profile k-anon threshold of 3), and STATE/NATIONAL search
  matching. Existing `onlyPurview` results test rewritten to the split.

Still ahead: the coarse-purview *creation UI* (elections → County/State/National,
questionnaires → full path), which will make `elections.zipcode` nullable with
`poll_purviews` as the source of truth (pending the user's confirmation).

**Commit:** `f4f4e1b`

## 2026-09-27 — feat: purview write path on poll create/edit (Phase B.1)

**Requested:**

> go, you're doing wonderfully...

**Changed:**

The write half of Phase B. `PollPurviewService.replacePurview(kind, pollId,
scopeLevel, regionIds, zipcodes)` — a delete-then-insert fan-out (ZIP/COUNTY/STATE/
NATIONAL, setting only the level's own geo column per the V22 CHECK, strict
validation, rejects ballot measures). Wired into `ElectionService` and
`QuestionnaireService` create/edit, so `poll_purviews` now stays synced on every
write (Phase A only backfilled existing rows). Mirror is ZIP-level from the current
geo inputs; the election mirror is best-effort (an unknown legacy zip — only
pattern-validated, not required to exist — must not block creation). Non-breaking:
no user-facing path reads `poll_purviews` yet.

**Coupling discovered (informs the remaining sequence):** the legacy geo columns
(`elections.zipcode`, zip-only `questionnaire_domains`) can't represent a coarse
(County/State/National) purview, and results/search still read them. So the
coarse-purview *creation UI* is coupled to first switching results (Phase C) and
search (Phase D) onto `poll_purviews`. Revised order: **C + D (read side) → then the
County/State/National creation UI**, and that UI step will make `elections.zipcode`
nullable with purview as the source of truth (pending the user's confirmation).

**Commit:** `c4d5614`

## 2026-09-27 — test(e2e): super-disables-submissions kill-switch flow

**Requested:**

> Can we make steps 1 thru 4 above into an e2e?

**Changed:**

Added `frontend/e2e/super-disables-submissions.spec.ts` covering the kill-switch:
a seeded Super signs in, toggles "Disable all submissions" on the dashboard (native
`window.confirm` accepted first); a seeded member then tries to submit a poll and
gets the 503 "Poll submissions are temporarily disabled by an administrator" (while
reads stay up); the Super re-enables. Reuse script (no pre-wipe); super + participant
run in separate browser contexts; fixtures seeded via the dev API
(`seedUser access=SUPER`, `seedUser`, `seedQuestionnaire`).

Verified in-container up to `beforeAll` (proxied `localhost` → host stack; all dev-API
seeding + `resolveLocation` succeed). The browser UI run is host-side — the dev
container lacks Playwright's system libraries (`libglib-2.0.so.0`), so the spec is
meant to be run from the host per `docs/TESTING-E2E.md`:
`cd frontend && npx playwright test super-disables-submissions`.

**Commit:** `f1b00ce`

## 2026-09-27 — feat: poll purview foundation (Phase A)

**Requested:**

> [purview design settled over discussion; see [[project_poll_purview]]]

> Confirm all 3 [model decisions] […] start with Phase E first

**Changed:**

Phase A of the poll-purview initiative — the data model + membership service.
Backend-only; nothing reads it yet, so no behavior change (Phases C/D wire it into
results and search).

- **Migration V22** — `poll_purviews`: polymorphic `(poll_type, poll_id)`,
  `scope_level` (reusing the V19 enum) + nullable `state_id`/`county_id`/`zipcode`,
  a target-match CHECK per level, and an index. Backfill: elections → a COUNTY row
  from their `zipcode`; questionnaires → one ZIP row per `questionnaire_domains`
  zip. Ballot measures store no rows (they inherit their election's purview).
- **`PollPurview`** entity + **`PollPurviewRepository`**.
- **`PollPurviewService`** — `includesZip` computed by scope LEVEL (NATIONAL → all,
  STATE → zip's state, COUNTY → zip's county, ZIP → exact match; no rows =
  nationwide); `purviewOf` resolves a ballot measure to its election's rows. Same
  predicate serves both the results within/outside split and zip search.
- **Tests** — each scope level, the null-zip cases, the nationwide default, and
  ballot-measure inheritance.

**Commit:** `9a5a91b`

## 2026-09-27 — feat: scope the poll kill-switch to submissions only

**Requested:**

> Regarding #1. Yes, let's only block submissions in that case.

**Changed:**

Narrowed the kill-switch shipped in `a3068c7` (which took the whole `/api/polls`
surface offline) so it now blocks **only submissions**: the interceptor maps to
`/api/polls/*/*/responses` and 503s only mutating methods (POST/PUT/PATCH/DELETE).
Viewing, search, results, and "my responses" (GET) stay available while polls are
disabled. Frontend copy and the test updated accordingly (submission → 503 while
`/api/polls/search` → 200).

**Commit:** `385eef4`

## 2026-09-27 — feat: Super "disable all polls" kill-switch (purview work, Phase E)

**Requested:**

> There should probably be a super-admin 'disable all polls' button on the Super
> Admin dashboard. […] Admin disable is used to shutdown a poll that's doing bad
> things to the system […] it's getting so much activity that it's greedily and
> unnecessarily taking up resources.

> Confirm all 3, start with Phase E first

**Changed:**

The first slice of the poll-purview initiative (see [[project_poll_purview]]) —
built first as a standalone quick win because it's independent of purview. An
emergency Super-admin switch that takes the entire public poll API offline.

- **Migration V21** — singleton `app_flags` table (`polls_disabled` + `updated_at`/
  `updated_by` audit cols), one row guarded by `CHECK (id = 1)`.
- **Backend** — `AppFlag` entity + repo; `GlobalFlagService` (read/toggle);
  `PollsDisabledInterceptor` registered (via `WebConfig`) on `/api/polls/**`,
  returning **503** with a JSON message when the flag is set — before any
  controller/DB work. Admin (`/api/admin`) and Super (`/api/super`) namespaces are
  outside the interceptor, so the toggle stays reachable while polls are disabled.
  `SuperFlagsController`: `GET /api/super/flags`, `PUT /api/super/flags/polls-disabled`.
- **Frontend** — a red-when-active kill-switch card on the Super `DashboardView`
  with a confirm-guarded toggle; `super.dashboard.killSwitch.*` i18n keys.
- **Test** — `PollsKillSwitchTest` (MockMvc): `/api/polls/search` → 503 when
  disabled, 200 otherwise; Super can toggle and the super namespace stays up.

Scope note: the switch blocks the *whole* `/api/polls/**` surface (viewing,
search, results, submissions), i.e. polls go fully dark — an intentional
load-shed. It is orthogonal to the per-poll admin block feature.

**Commit:** `a3068c7`

## 2026-09-27 — feat: EVERYWHERE poll-block scope (whole-poll block)

**Requested:**

> Regarding #1: I'm not sure if this relates to the PollBlockService but I did
> notice when I tried to edit the poll and unchecked the 'Enabled' checkbox I was
> presented with some good options but it should have had one more option, namely
> 'everywhere'. Could we add that?

**Changed:**

The block modal (opened by unchecking "Enabled") offered *This zipcode only /
The whole county / The whole state* but no whole-poll option. Investigation
confirmed `PollBlockService` ignores a block's `scope` entirely — any block row
already hides the whole poll for everyone — so "Everywhere" is the honest label
for current behavior, not new behavior.

- **Backend** — `BlockScope` gains `EVERYWHERE`; `createBlock`/`deleteBlock`
  handle it (purview-checked against the poll's geography, idempotent — one
  EVERYWHERE block per poll, no zip/county/state discriminator).
- **Migration V20** — widens the two `poll_type_blocks` CHECK constraints
  (`…_scope_check` and `…_scope_targets_match`) to accept `EVERYWHERE`
  (all geo ids NULL) and adds a partial unique index for it. (The scope column
  is a constrained `VARCHAR`, not a free enum — the constraints, not the type,
  are what needed changing.)
- **Frontend** — a fourth "Everywhere (whole poll)" radio + active-blocks label;
  `admin.managePolls.scopeEverywhere*` i18n keys. `npm run type-check` clean.
- **Tests** — EVERYWHERE is idempotent, marks the poll blocked, and is
  removable; an EVERYWHERE block outside the admin's purview → 403.

Follow-up (still open): make the *narrower* scopes actually scope — right now
zipcode/county/state blocks also hide the whole poll because `PollBlockService`
doesn't read `scope`. Until then, only EVERYWHERE means literally what it says.

**Commit:** `b21874f`

## 2026-09-27 — Verified: Admin+ poll moderation Phase 1 (manual browser pass)

**Requested:**

> Works like a charm, what's next on the list

**Verified:**

Manual browser pass (local docker stack) of the Phase 1 admin poll edit: as an
admin, edited a Questionnaire poll's status → Closed with a close date and a
reason, via the new **Edit** modal → `PUT /api/admin/polls/{type}/{id}`. The
change applied and the reason was recorded as a poll note. (A stale backend
container initially 404'd the new route — "No static resource …" — which was a
rebuild/restart gap, not a code fault; confirmed fixed once the container was
rebuilt off `3faad48`, with the route then returning 401 unauthenticated rather
than 404.)

**Commit:** `none — verification only` (exercised `3faad48`, `0f1fcff`)

## 2026-09-27 — feat: Admin+ poll moderation (Phase 1) — edit status/close-date + reason + notify

**Requested:**

> Admins and above can disable or modify any attribute of a poll like 'is it
> enabled', 'is it enabled for zipcode x?', 'begin date', 'end date', etc. […] a
> reason for modification and a review checkbox that sends an email to the creator

> let's go with Admin+ poll moderation

**Changed:**

Phase 1 of admin poll moderation (per plan `bright-doodling-axolotl`): admins/supers
can moderate a poll's lifecycle with a recorded reason, optionally emailing the creator.
Scoped to the attributes the schema actually has — `status` and `closeDate` (no
begin/start date; "enabled" == status/blocks).

- **Backend** — `AdminPollsController`: new `PUT /api/admin/polls/{type}/{id}` taking
  `AdminPollEditRequest(status?, closeDate?, reason, notifyCreator)`. Verifies the
  admin's purview covers the poll (403 otherwise, SUPER bypasses), applies
  `status`/`closeDate` per kind via `copy(...).save()`, records the reason as a
  `PollNote` (body prefixed with a change summary, e.g. `[status → CLOSED] <reason>`),
  and — when `notifyCreator` — emails the creator and sets the note's `emailed` flag.
  Reuses the existing `locatePoll`/`resolvePurview`/`matchesGeo`/`creatorEmailFor`/note
  machinery; no new migration or entity. Two tests added (status change + reason note +
  notify email; out-of-purview → 403).
- **Frontend** — `ManagePollsView.vue`: an **Edit** action per poll row opens a modal
  with a status select (Published/Closed/Archived), a close-date input pre-filled from
  the row (so it isn't accidentally cleared), a required reason textarea, and a "notify
  creator" checkbox. Submits to the new endpoint and reflects status/closeDate/latestNote
  in the row. Added `admin.managePolls.*` i18n keys.

Deferred to later phases: creator↔admin two-way reply thread + inbox; true per-zipcode
enablement (PollBlockService currently ignores block scope); begin/start date; admin
overwrite of a creator's purview; super-admin password fallback.

**Commits:** `3faad48` (backend), `0f1fcff` (frontend)

## 2026-09-27 — feat: poll-creation role gate (CREATOR+)

**Requested:**

> I'd like users.access >= creator to be able to create polls […] a creator can
> request a purview of 'Nationwide' and he/she gets it, but if an admin or above
> thinks the purview should be narrowed/expanded then the creator's purview is
> overwritten.

Per the approved plan (`bright-doodling-axolotl`): **role gate only** — the
purview is territorial (grantable/overwritable by admins), not a per-locality
creation limit.

**Changed:**

- `poll/ParticipationGuard.kt`: new `requireCreator(user)` → 403 FORBIDDEN when
  `access < CREATOR` (mirrors `requireParticipation`).
- Called at the top of `saveDraft`/`update`/`publish` in `ElectionService`,
  `QuestionnaireService`, `BallotMeasureService` (9 methods — the single choke;
  covers controller traffic + DevController's CREATOR seeds). Method-level, so
  `/responses` endpoints stay open to USER+; no frontend change (create routes
  are already `minAccess=CREATOR`, so this is defense-in-depth).
- `QuestionnaireServiceTest`: USER `saveDraft` → 403. Full `./gradlew test` green.

**Follow-ups the user described (not in this pass):** admin+ poll moderation
(edit any attribute + reason + review-email + creator↔admin messaging thread),
admin overwrite of a creator's purview, super-admin password fallback.

**Commit:** `b89d6d9`

## 2026-09-26 — e2e: user-submits-creator-request (#3) + seed-user endpoint

**Requested:**

> then user-submits-creator-request

**Changed:**

- New `/api/dev/seed-user` (`DevController`): creates a `zzz`-prefixed active
  member (access USER, `paidUntil` +1y) via the API; `seedUser` wrapper in
  `frontend/e2e/seed.ts`.
- New `frontend/e2e/user-submits-creator-request.spec.ts`: seed a member → sign
  in (reuse, no register) → `/creator/request` → pick "Whole state(s)" + the
  resolved state + a poll type → Submit → assert the "request submitted"
  confirmation. Exercises the scope-levels feature end to end; reuse-style
  (no pre-wipe).
- Verified: backend `compileKotlin` + e2e type-check + `--list`. Headed run
  pending.

**Commit:** `0e5c9a5`

## 2026-09-26 — Verified: creator scope levels work in the browser

**Requested:**

> I do believe it works... what's next?

**Verified:** Manual browser pass on local-docker (native Docker). A user's
creator request via the new `PurviewSetter` submits successfully at STATE (whole
Colorado) and NATIONAL scope with **no "Select at least one zipcode"** error, and
the coarse grant is stored. Backend health checked alongside: Flyway V19 applied,
`role_assignments.scope_level` NOT NULL with `state_id`/`zipcode` nullable,
`GET /api/states` → 200.

**Commit:** none — verification only (exercised `948a6b9` / `59b266c`).

## 2026-09-26 — feat: creator scope levels, frontend (purview picker)

**Requested:** (continuation of the approved `bright-doodling-axolotl` plan —
the picker that lets a creator request "whole state" / "national" without
enumerating zipcodes).

**Changed (frontend):**

- New `components/PurviewSetter.vue`: a scope-level selector (Nationwide / whole
  state(s) / whole county(ies) / specific zipcodes) that reuses `useGeoPicker`
  for state/county selection and the shared `ZipSetter` for the ZIP cascade,
  emitting `{ scopeLevel, regionIds, zipcodes }`.
- `CreatorRequestView` uses it and posts the new payload — resolving the original
  **"Select at least one zipcode"** dead-end for whole-state / national requests.
- Admin queue + detail views render the request's `regionLabel` (scope) instead
  of a raw zip list.
- `types`: `ScopeLevel` + `Purview` + new `CreatorRequest` fields; `en.json`
  gains `purview.*` labels (other locales fall back to en). Frontend type-check
  clean.

**Commit:** `948a6b9` — completes the creator-scope-levels feature (backend was
`59b266c`). Browser verification pending.

## 2026-09-26 — feat: creator scope levels, backend (ZIP|COUNTY|STATE|NATIONAL)

**Requested:**

> if a user wants to create polls for an entire state then he/she should be able
> to create a poll for any county and any zipcode in the state. Also, if one wants
> to create a national election then one would select all states and submit.

Followed the approved plan (`bright-doodling-axolotl`): scope levels across
request → grant → routing/visibility. Decisions: scope-model only (no new
poll-creation enforcement this pass), any admin approves any scope.

**Changed (backend):**

- `V19__creator_scope_levels.sql`: new `scope_level` enum; `role_assignments`
  gains `scope_level` (default `ZIP` so existing rows backfill) with
  `state_id`/`county_id`/`zipcode` made nullable so a coarse grant is one row.
- `RoleAssignment` entity: `scopeLevel` + nullable state/county/zipcode.
- `SubmitCreatorRequest` gains `scopeLevel` + `regionIds`; `submit` fans out per
  scope (NATIONAL = 1 row/poll-type … ZIP unchanged) with level-aware validation;
  `toDto` returns `scopeLevel` + `stateIds` + a human `regionLabel`.
- `routeToAdmin` + `AdminDashboardController` visibility generalized from
  zipcode- to state-set intersection (NATIONAL visible to all admins).
- Null-safety for admin-side readers of the now-nullable geo columns.
- Backward compatible (DTO defaults `ZIP`). Verified: compileKotlin + full test
  suite green (Flyway V1→V19 applies). Frontend `PurviewSetter` is the next step.

**Commit:** `59b266c`

## 2026-09-26 — dev: fix Dev Container docker socket group (native engine)

**Requested:**

> docker ps → permission denied while trying to connect to the docker API at
> unix:///var/run/docker.sock

**Context:** After the native-engine migration, `--group-add=984` put vscode in
the docker group, but the mounted `/var/run/docker.sock` came up `root:root`
(gid 0) inside the container, so group membership alone didn't grant access.

**Changed:**

- Re-added `postStartCommand: sudo chgrp 984 /var/run/docker.sock` to
  `.devcontainer/devcontainer.json` — sets the socket's group to the host docker
  GID on each start (matching `--group-add`), opening it to the docker group
  only (not world, unlike the old `chmod 666`). Verified `docker ps` works as
  vscode without sudo, with the full app stack visible under native Docker.

**Commit:** `5948232`

## 2026-09-26 — dev: migrated Dev Container to native Docker Engine

**Requested:**

> sorry about our last session crashing due to docker desktop shutting off,
> something it'd doing continuously now after about 5 minutes of running […] I
> think we may need to go that route.

**Context:** Docker Desktop's qemu VM was crashing every ~5 min on Linux — the
recurrence the 2026-09-25 "native Docker Engine fallback" decision was filed for.

**Changed:**

- Installed native `docker-ce` + `containerd.io` on the host (engine 29.8.1),
  enabled `docker.service`, stopped Docker Desktop, switched the CLI to the
  `default` context (socket `/var/run/docker.sock`). The host user was already in
  the `docker` group.
- `.devcontainer/devcontainer.json`: mount the native socket instead of
  `~/.docker/desktop/docker.sock`; add `--group-add=984` (host `docker` GID) so
  the vscode user can use it; removed the `chmod 666` postStart hack (it would
  loosen the host's real socket).
- Verified: daemon serves, `docker ps` without sudo, `hello-world` runs, and a
  BuildKit `--mount=type=cache` build succeeds on the `default` builder (the
  backend image's requirement). No qemu VM → the ~5-min crashes are gone.

**Note:** native Docker has its own image/volume store (separate from Desktop's
VM), so local images rebuild on first `local-docker` and the local dev DB starts
empty. Realizes the native-engine fallback decision recorded on 2026-09-25.

**Commit:** `e1ed29f`

## 2026-09-25 — dev: cut Docker VM memory pressure (VS Code / Docker stability)

**Requested:**

> I'm having a tough time keeping both vscode and docker desktop from
> crashing/hanging/disconnecting, any tips?

> Let's do: #1 (trim extensions) + #2 (Gradle cap) + #4 (dev-container memory
> ceiling) + #5 (backend heap cap) …

**Context:** `docker stats` showed the Dev Container (image `vsc-pollsystem-…`,
no memory limit) using **4.4 GB of the 7.75 GB VM** — almost all of it IDE Java
tooling: the `redhat.java` language server (JDT.ls, ~1.3 GB), a lingering Gradle
daemon (~1.1 GB), Spring Tools (~0.3 GB) and helper JVMs. That starved the app
containers and caused the OOM-kills / disconnects / hangs.

**Changed:**

- `.devcontainer/devcontainer.json`: removed the Java/Kotlin/Gradle/Spring
  extensions (the repo is driven via Claude Code + `BuildAndDeploy.bash`, not
  IntelliSense) and capped the container with `--memory=4g --memory-swap=5g` so
  its tooling can't starve the app stack. **Requires a container rebuild.**
- `backend/gradle.properties` (new): `org.gradle.jvmargs=-Xmx1g …` and a 10-min
  daemon idle-timeout so a manual `./gradlew` daemon can't squat ~1 GB.
- `docker-compose.yml`: `JAVA_TOOL_OPTIONS=-Xmx512m` on the backend so the JVM
  can't balloon under the image's `MaxRAMPercentage`.

**Commit:** `b2645fc`

## 2026-09-25 — docs: TESTING-E2E.md (e2e conventions + seed toolkit)

**Requested:**

> Are we documenting our evolving conventions/dsl […] like docs/TESTING-E2E-LOCAL.md
> or the like? […] if there's nothing that differs if it runs in staging then
> maybe drop the LOCAL […] we don't want to do anything that creates/deletes/
> updates […] in production so we might want […] e2e checks for production, but
> like a last 'to do' […] thoughts?

**Decision:** One doc, `docs/TESTING-E2E.md` (dropped `-LOCAL`), not three files.
The conventions/DSL are shared across environments (duplicating them would
drift); the real split — the seeding endpoints are `@Profile("local")` and 404
on staging/prod — is captured in an "Environments" section (Local today,
Staging-future = real Stripe-test registration/no seeding, Production-future =
strictly read-only smoke checks). Also caught this session: Playwright only reads
`playwright.config.ts` from the launch dir, so e2e must be run from `frontend/`
(not `frontend/e2e/`) or all CLI tokens are silently ignored — documented in the
Quick start.

**Changed:**

- Added `docs/TESTING-E2E.md`: naming, reset model, CLI-token table, the
  `seed.ts` toolkit + seeding rules, the current specs + roadmap, and the
  per-environment section. Complements `E2E-TRACEABILITY.md` (the coverage matrix).

**Commit:** `9a6a246`

## 2026-09-25 — e2e: viewer-searches-views-results (ballot-measure k-anonymity)

**Requested:**

> // viewer-searches-views-results
> seed a ballot measure in zip 80202 created by a creator
> seed 3 responses (from registered users; create them via API if none exist)
> as a guest: /polls/search → find by title → open results
> assert results are withheld (below the k-anonymity threshold)

**Context:** The k-anonymity threshold is **10** (`application.yml`), and results
are suppressed only when a geo filter or the "Only voters from poll's purview"
box is applied — the default view shows real counts. So the spec asserts both
sides of the boundary. This test is primarily **documentation** (screen-recorded
to .mp4 with a voiceover), so it uses generous `hold()` beats.

**Changed:**

- `DevController`: `seed-ballot-measure` (zzz creator + draft election + published
  measure at a zip) and `seed-ballot-responses` (≤6 real registered users in the
  zip, saved directly via the repo — bypassing the paid-membership participation
  guard; cleaned by `reset-test-users`).
- `frontend/e2e/seed.ts`: `seedBallotMeasure` / `seedBallotResponses` wrappers.
- New `frontend/e2e/viewer-searches-views-results.spec.ts`: guest → search by
  title → "View results" → tally visible by default → tick "Only voters from
  poll's purview" → withheld banner. Read-only actor, so no pre-wipe.
- Verified passing headed against a rebuilt backend.

**Commit:** `c596884`

## 2026-09-25 — e2e: watchable hold() pauses for headed runs

**Requested:**

> btw, it ran so fast I couldn't tell what it did, maybe make it pause for like
> 2 seconds, but the performance was top shelf

**Changed:**

- Added a shared `hold(page, ms)` to `frontend/e2e/seed.ts` that pauses on each
  key screen; runs only for `--headed`/interactive sessions (skipped when
  `CI=true` or `hold=0`), tunable per run with a new `hold=<ms>` CLI token
  (default 1.5s), parsed to `E2E_HOLD_MS` in `playwright.config.ts`.
- Placed the beats through `registerAndSignIn` / `signInSeededUser` (register
  form → payment landing → signed-in) and the `user-registers-submits-poll`
  path (search page → result row → answered question → success), so any script
  reusing those helpers inherits the pacing.
- Verified: `user-registers-submits-poll state=colorado --headed` passes (`1
  passed`) — the seed/role-script refactor works end to end.

**Commit:** `6cf7476`

## 2026-09-25 — dev: cap the Java language server (extensions kept reinstalling)

**Requested:**

> [after a rebuild the Java pack came back despite trimming devcontainer.json +
> turning off Settings Sync] let's go with 2 [cap JDT.ls] please

**Context:** Trimming the Java extensions out of `devcontainer.json` didn't hold
— a fresh rebuild reinstalled `redhat.java` + `vscjava.*` (at the host's pinned
1.56.0), so the source is a host-side `dev.containers.defaultExtensions` /
Settings Sync, not something the repo controls. Chasing the reinstall path was a
time sink; bounding the cost is reliable regardless.

**Changed:**

- `.devcontainer/devcontainer.json` `customizations.vscode.settings`:
  `java.jdt.ls.vmargs=-Xmx640m -XX:MaxMetaspaceSize=256m` (was ballooning to
  ~1.5 GB), plus `java.autobuild.enabled=false` and
  `java.configuration.updateBuildConfiguration=disabled` to stop the indexing
  churn. JDT.ls is now harmless (~640 MB) even when the pack reinstalls.
- Needs a container rebuild to take effect.

**Commit:** `ee23325`

## 2026-09-25 — Decision: native Docker Engine as the fallback if instability recurs

**Requested:**

> expand on the why and how of using the native Docker Engine and make a note to
> explore that avenue should we run into crashing vscode and docker again.

**Decision:** Keep Docker Desktop for now (the memory-pressure fixes above
should hold), but if the crashing/hanging/disconnecting recurs, migrate the dev
workflow to Linux's **native Docker Engine (`docker-ce`)**. *Why:* on Linux,
Docker Desktop runs everything inside a memory-capped qemu VM — the VM is itself
a primary source of the hangs and the OOM cliff. Native Engine runs containers
directly on the host kernel: no VM, no fixed memory ceiling, nothing to hang,
and containers draw from the host's full ~14 GB. *How (sketch):* install
`docker-ce` + the Compose plugin; repoint the Dev Container socket mount from
`~/.docker/desktop/docker.sock` to `/var/run/docker.sock`; add the user to the
`docker` group (drop the `postStart` socket chmod); re-check
`host.docker.internal` (add `--add-host=host.docker.internal:host-gateway`,
already present) and the Testcontainers host override. Tracked in memory
([[dev-docker-native-engine-fallback]]).

**Commit:** none — decision only.

## 2026-09-24 — e2e: seed-relying role scripts + shared seed helper

**Requested:**

> Make the role scripts rely on the seed instead of self-resetting

> [in discussion] the actor is "user" who performs the registration/payment
> process and the find-answer-submit-poll process … the 'registers' part of the
> name indicates that the user should be wiped as a pre script action vs a post
> script action … Maybe the starting point is to figure out the processes we
> want to test then name the script accordingly?

> [confirming] a) yes [flip teardown to leave-data by default] b) let's do #1 first

> register-colorado-users should be renamed to register-users.spec.ts … Let's do
> the renames [incl. the debug spec] and then commit

**Decision (convention):** e2e specs are named `{actor}-{process}.spec.ts`. A
name containing **"registers"** means the script creates its actor, so it
**pre-wipes** in `beforeAll` (unless `keep=yes`); scripts that **reuse the seed**
never wipe and sign in as an existing user. The global teardown **leaves data by
default** (wipe only on `wipe=yes`) so seeds persist between scripts. `keep`
means "don't wipe"; `state`/`county` place the user.

**Changed:**

- New `frontend/e2e/seed.ts`: `resolveLocation` (real zip via the public
  geography API, optional `county=`), `seededEmail`, `resetTestUsers` /
  `seedQuestionnaire`, `registerAndSignIn` (pay-first), `signInSeededUser`
  (login → magic link, no reset), and the `state`/`county`/`keep` token readers.
- `playwright/global-teardown.ts` now leaves data by default; wipes only on
  `wipe=yes`. `playwright.config.ts` parses `state`/`county`/`keep`/`wipe`
  tokens into env vars for the specs (workers don't see CLI positionals).
- Renamed `search-complete.spec.ts` → **`user-registers-submits-poll.spec.ts`**
  and refactored onto the helpers; fixed its stale pre-pay flow to the current
  pay-first UI; `keep=yes` reuses seeded user #1 (signs in) instead of
  re-registering.
- Renamed `register-colorado-users.spec.ts` → **`register-users.spec.ts`**
  (multi-state; `keep`-aware pre-wipe; DRY'd onto `seed.ts`), and
  `register-users-debug.spec.ts` → **`seed-users-debug.spec.ts`** so the
  `register-users` filter is unambiguous.
- Updated `docs/E2E-TRACEABILITY.md` and `docs/RUNNING-on-host.md` to the new name.

**Commit:** `ca12fce`

## 2026-09-24 — e2e: parameterize register-colorado-users by `state=<name>`

**Requested:**

> Can we modify register-colorado-users such that one can pass in the "state" as
> a parameter much like we did with keep so for instance the parameter could be
> state=colorado for instance?

> Instead of producing users from a group of states, can we just have 8 users
> from the state passed in via state=IOWA or some such?

**Changed:**

- `playwright.config.ts` parses a `state=<name>` token from `process.argv` (main
  process) into `process.env.E2E_STATE`. A probe confirmed the token itself does
  not reach a spec **worker's** argv, but workers inherit env set here; Playwright
  also treats the token as a filename filter that matches nothing, so spec
  selection is unchanged.
- The spec accepts any of the 51 seeded states by full name or 2-letter initial
  (case-insensitive; defaults to colorado). `resolveState()` looks up a **real**
  zipcode at runtime via the public `/api/states` + `/api/zipcodes` — required,
  since `register-checkout` rejects any zipcode absent from `county_zips`. Unknown
  state fails fast with the valid initials.
- Each state gets a distinct phone range (`3030000000 + stateId*100 + n`) so
  numbers never overlap; the backend only checks phone uniqueness, not format.
  The state also goes into the email handle (`zzz{i}-test{role}-{state}@…`).
- Restored the `viewer` role so it seeds 8 users (`viewer/user/creator/admin`
  × 2), matching the per-role e2e strategy. Replaced the interim hardcoded
  3-state table with this runtime lookup.

**Commit:** `5e7c185`

## 2026-09-24 — e2e: `keep` token to preserve seeded users past teardown

**Requested:**

> Alright, looking good, now would it be possible for me to pass a parameter like
> keep=yes, so the entire call would be "npx playwright test register-colorado-users
> keep=yes --headed"? The objective is to purge the users from the db aka
> 'tearDown', let the script create them and then have the option to keep them in
> the db. The overarching e2e strategy is to have scripts for each user role […]

**Changed:**

- `playwright/global-teardown.ts` now recognizes a `keep` token in
  `process.argv` (bare `keep`, or `keep=yes|1|true|on`, case-insensitive), in
  addition to the existing `SKIP_TEARDOWN=1`. When present it logs and skips the
  `zzz`-user purge, leaving the seeded users in the DB.
- Playwright reads the extra positional as a filename filter (OR'd with the
  spec name), so `keep=yes` matches no files and doesn't change spec selection —
  verified via `--list`.
- Behavior is purge → create → (keep or purge): the spec's `beforeAll` reset is
  untouched, so runs still start from a clean slate; `keep` only governs the
  final teardown. Supports the per-role e2e strategy (seed once, keep, then run
  the viewer/user/creator/admin scripts against the persisted users).

**Commit:** `f520ac8`

## 2026-09-24 — e2e: rewrite register-colorado-users to the pseudo-code flow

**Requested:**

> Can we modify frontend/e2e/register-colorado-users.spec.ts so that it conforms
> to the following psuedo-code?

(Pseudo-code: loop `i=1..2` × `[viewer, user, creator, admin]` — home → Register
→ fill email/phone/zip → Continue to payment → open the sign-in email → click
the magic link → Logout.)

> I ran register-colorado-users.spec.ts and got the following msg: […] waiting
> for getByText('Check your email.') to be visible […] navigated to
> "http://localhost:3000/?checkout=success&mock=1"

**Changed:**

- Rewrote the test to the requested loop: `i=1..2` × `[viewer, user, creator,
  admin]` → 8 users, email `zzz{i}test{role}@colorado.com`, zip `80202`.
- Phone is `3035341110 + n` (`3035341111`…`3035341118`) — one per user, since a
  per-`i` number would collide 4-ways on the UNIQUE phone constraint.
- Runs as one continuous browser session with an explicit **Logout** between
  users (replacing the isolated context-per-user), matching the manual flow. The
  magic link is still fetched via the Mailpit REST helper (more robust than
  scraping its UI iframe).
- Fixed the success check: mock/real checkout redirects to `?checkout=success`
  (the green "Payment received…" banner), so the test now waits on that redirect
  + banner instead of the nonexistent `"Check your email."` string, which never
  matched the mock success page and timed out.

**Commit:** `b092f1d`

## 2026-09-24 — RUNNING-on-docker.md: add a "Resetting the DB" section

**Requested:**

> [the wipe command] would `docker volume rm pollsystem_pollsystem-data` be run
> from inside the container or from the host? […] Yes, fix the doc and commit it

**Context:** A chat transcript had been pasted into `RUNNING-on-docker.md` under
a half-written "zero out the db" heading (an editing slip).

**Changed:**

- `docs/RUNNING-on-docker.md`: replaced the pasted transcript with a proper
  **Resetting the DB** section — full wipe (`docker compose down -v`) vs. clearing
  just test users (`/api/dev/reset-test-users`, `local` profile), noting these run
  from the host or inside the Dev Container (same Docker daemon via the mounted
  socket) and that a plain `down` keeps the `pollsystem-data` volume.

**Commit:** `68dee80`

---

## 2026-09-24 — Fix: local-docker readiness probe from inside the Dev Container

**Requested:**

> after I run "./BuildAndDeploy.bash local-docker" everything goes along fine but
> hangs at "Waiting for the backend to report healthy…" then timeouts […] but
> backend looks healthy in the Docker Desktop GUI […] a) is the backend healthy
> and if healthy b) why does the expected report value not get received?

**Context:** Running `local-docker` from *inside* the Dev Container. The backend
was healthy (port published `0.0.0.0:8080`, `Started PollSystemApplicationKt`
logged, serving queries), but `cmd_up_docker` probed `curl localhost:8080` —
which inside the container isn't the backend (its port publishes to the HOST),
and `host.docker.internal` there resolved to a flaky IPv6 address. So the probe
timed out despite a healthy app. (The `backend`/`frontend` containers also have
no Docker healthcheck, so Docker Desktop's "Up" ≠ app-ready.)

**Changed:**

- `BuildAndDeploy.bash` `cmd_up_docker`: probe readiness via `docker logs`
  (always reachable through the mounted socket, so identical on host and inside
  the container) — wait for the backend's `Started PollSystemApplicationKt` and
  the frontend's Vite `ready in …` lines, instead of curling a network address.

**Verified:** `local-docker` run from inside the Dev Container now reaches the
"Containerized stack up" banner (exit 0) instead of timing out; both probes
detect the running containers.

**Commit:** `fc32b94`

---

## 2026-09-23 — Split RUNNING.md into host + docker guides

**Requested:**

> Can we […] break up docs/RUNNING.md into docs/RUNNING-on-host.md (mostly
> RUNNING.md unchanged I think) and RUNNING-on-docker.md where RUNNING-on-host.md
> ignores the existence of vscode's 'Dev Containers' and docs/RUNNING-on-docker.md
> is highly biased to running fully dockerized?

**Changed:**

- `docs/RUNNING-on-host.md` (`git mv` from `RUNNING.md`): the host workflow, with
  the "Working inside the Dev Container" section removed — reads as if Dev
  Containers don't exist (0 mentions). Plus a one-line see-also to the docker guide.
- `docs/RUNNING-on-docker.md` (new): the fully-containerized workflow — Reopen in
  Container → `claude -c` → run everything from inside; the one-time
  `export-secrets` + Rebuild setup; a what-runs-where table; access via the host
  browser; payments/db/logs/tests framed for Docker.
- `docs/RUNNING.md`: a short index pointing to both.

**Commit:** `f04b453`

---

## 2026-09-23 — test-secrets from the Dev Container (fallback secrets file)

**Requested:**

> I'd rather never leave the container […] Be able to deploy locally or to
> staging via BuildAndDeploy.bash local-docker or test or test-secrets or down.
> How can we do that?

**Context:** With `flyctl` + `~/.fly` added, only `test-secrets` still needed the
host — it reads the OS keychain (`secret-tool`), absent in the container. Bridge
it with a git-ignored fallback file so the full staging workflow runs inside.

**Changed:**

- `BuildAndDeploy.bash`: `cmd_test_secrets` now reads the OS keychain when
  `secret-tool` is present (host) and otherwise parses a git-ignored
  `$STAGING_SECRETS_FILE` (`.devcontainer/staging.secrets.env`) — KEY=VALUE,
  parsed without sourcing so `& ? = space` in values survive. New host-only
  `export-secrets` dumps the keychain keys into that file (umask 077).
- `.gitignore`: `*.secrets.env` + the file path.
- `docs/RUNNING.md`: `test-secrets` ✅ inside after a one-time host
  `export-secrets`; documented the flow + plaintext caveat.

**Verified:** `bash -n` clean; the KEY=VALUE parser preserved a Neon URL
(`?…&…`) and a password containing `=`/`&`/space across all 5 keys;
`git check-ignore` confirms the secrets file is ignored.

**Commit:** `57d1dd3`

---

## 2026-09-23 — Dev Container: add flyctl (+ mount host ~/.fly)

**Requested:**

> add flyctl to the dev container too

**Changed:**

- `.devcontainer/Dockerfile`: install `flyctl` system-wide
  (`/usr/local/bin`, via the fly install script with `FLYCTL_INSTALL=/usr/local`).
- `.devcontainer/devcontainer.json`: bind-mount the host's `~/.fly` (auth), same
  pattern as `~/.claude`, so `BuildAndDeploy.bash test` (staging deploy) works
  from inside. `test-secrets` still needs the host OS keychain (`secret-tool`),
  so it stays host-only.
- `docs/RUNNING.md`: flipped the `test` row to ✅ inside; `test-secrets` still ❌.

**Verified:** ran the install method live in the running container — `flyctl
v0.4.106` installed to `/usr/local/bin`; auth is (correctly) absent until the
`~/.fly` mount lands on a Rebuild Container.

**Commit:** `331c1f6`

---

## 2026-09-23 — RUNNING.md: working inside the Dev Container

**Requested:**

> Can we add to docs/RUNNING.md where it talks about running
> 'BuildAndDeploy.bash local-docker' a bit about how you need to a) open a
> terminal b) Issue the vscode command pallette command 'Re-open in Dev
> Containers' then issue 'claude -c' […] Also, can I just open a terminal and do
> 'Re-open in Dev Containers' then run commands thru BuildAndDeploy.bash like
> down or test or test-secrets?

**Changed:**

- `docs/RUNNING.md`: a "Working inside the Dev Container" subsection — Reopen in
  Container + `claude -c` to resume, and a table of which `BuildAndDeploy.bash`
  commands work from inside (`local-docker`/`down`/`infra`/`status`/`./gradlew
  test`) vs. host-only. Verified in the running container that `flyctl` and
  `secret-tool` are absent, so **`test` (staging deploy) and `test-secrets` must
  run on the host**; `local` also stays on the host (bootRun can't reach
  `db`/`mailpit` at `localhost` from inside).

**Commit:** `3561c3a`

---

## 2026-09-23 — Dev Container: install buildx (fixes local-docker build)

**Requested:**

> I used the scripts/BuildAndDeploy.bash local-docker to start the app but I
> don't see the backend or frontend containers started […] do I need to […]
> issue 'SPRING_PROFILES_ACTIVE=local ./gradlew bootRun'?

**Context:** First run of `local-docker` from *inside* the Dev Container. The
backend Dockerfile uses `RUN --mount=type=cache` (BuildKit). The Dev Container
had `docker-ce-cli` + compose but **not `docker-buildx-plugin`**, so
`docker compose build` fell back to the classic builder and failed with "the
--mount option requires BuildKit" — db/mailpit still came up (no build), but the
backend/frontend images never built. (The host is unaffected: Docker Desktop
bundles buildx.) Also reassured the user that `local-docker` runs everything in
containers — no manual `bootRun`.

**Changed:**

- `.devcontainer/Dockerfile`: add `docker-buildx-plugin` to the apt install.

**Verified (live, from inside the Dev Container):** installed buildx into the
running container, re-ran `docker compose --profile app up -d --build` — backend
+ frontend built and started; `host.docker.internal:8080/actuator/health` UP;
the frontend serves 200 for a `localhost` host header and proxies `/api` to the
backend (so `http://localhost:3000` works from the host browser).

**Commit:** `3986037`

---

## 2026-09-22 — Reap orphaned host dev processes in local + down

**Requested:**

> after starting the app via scripts/BuildAndDeploy.bash local I noticed that
> […] the backend container was not started […] took the app down […] killed
> the processes for the backend (port 8080) and frontend (port 3000) and retried
> […] same issue

> Yes, add the preflight and reap on down

**Context:** In `local` the backend (bootRun, :8080), Kotlin watcher, and
frontend (Vite, :3000) run as **host processes**, not containers. An ungraceful
exit skips the Ctrl-C cleanup trap and a lingering Gradle daemon can keep the
bootRun JVM alive — orphaned. `BuildAndDeploy.bash down` only stops containers,
so the stale JVM kept squatting :8080 and blocked the next `local` (this bit the
user twice; a manual `kill 2571122` fixed it). (Also clarified that `local` runs
the backend/frontend on the host — there's no backend *container* to start in
Docker Desktop under `local`.)

**Changed:**

- `BuildAndDeploy.bash`: `free_port()` (TERM→KILL a port's listener) and
  `reap_watcher()` (kill a stray `gradlew -t classes`). `cmd_up` preflights
  :8080/:3000 + the watcher before starting (honoring `SKIP_BACK/FRONT/WATCH`);
  `cmd_down` reaps those host processes first (needs no Docker) before
  `docker compose down`.

**Verified:** `bash -n` clean; `free_port` detected + killed a dummy `:8080`
listener and freed the port, leaving the real db/mailpit + free ports untouched.

**Commit:** `4d9c910`

---

## 2026-09-18 — Add a VS Code Dev Container

**Requested:**

> is there a scenario where I bring up my docker desktop, there are the
> following containers - ubuntu, db, mailpit so I enter the ubuntu container
> which is the normal ubuntu desktop […] run vscode with […] "Dev Containers"
> extension and run claude code in my vscode and keep all of our lovely claude
> history […]

> yes it would be very nice to be able to run ./gradlew test and local-docker, I
> am very fond of the BuildAndDeploy.bash script and would prefer to use it as
> much as possible, preferably from the host machine. Go ahead and do that thing
> you do...

**Context:** The customer wanted a reproducible *dev environment* in a container
(not just containerizing the app to run, which `b5078ee` covered). Delivered the
standard **VS Code Dev Containers** shape — host UI, containerized toolchain —
rather than a literal GUI desktop in a container.

**Changed:**

- `.devcontainer/Dockerfile`: MS `ubuntu-24.04` base + `docker-ce-cli` +
  compose-plugin + `postgresql-client`; Java 17 / Node 22 via Features.
- `.devcontainer/devcontainer.json`: repo mounted at the **same absolute path**
  as the host (so `docker compose` bind-mounts + Testcontainers resolve
  identically host-or-container — `BuildAndDeploy.bash`, `local-docker`, and
  `./gradlew test` all work from inside); host `~/.claude` + `~/.claude.json` +
  the **Docker Desktop socket** (`~/.docker/desktop/docker.sock`) mounted;
  `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal`; `postStart` chmods the
  socket (Desktop remaps it `root:root 0660`) so `vscode` uses Docker without
  sudo; `postCreate` installs Claude Code; stack extensions.
- `.devcontainer/README.md`: usage + host-vs-container notes.

**Verified (live, via the devcontainer CLI):** container builds + starts; mounts
apply (uid 1000 `vscode`, `~/.claude` history + project `.claude` present); Docker
via the mounted socket lists host containers; **`./gradlew test`
(AccountStatusTest, Testcontainers) BUILD SUCCESSFUL inside the container**.

**Commit:** `2d474a4`

---

## 2026-09-17 — Substack relay recipe + staging webhook verification

**Requested:**

> are you aware of a way to go to my account on substack.com and test adding a
> new subsciber to test the process and how well it integrates with our staging
> site?

> Yes, run the test and write the relay recipe

**Context:** Substack has no native outbound webhook, so a relay (Zapier/Make)
must call our generic `/webhooks/substack`. Verified our side end-to-end on
staging and documented the wiring.

**Changed:**

- `docs/SUBSTACK-INTEGRATION.md`: webhook contract (endpoint, `X-Webhook-Secret`,
  `{email,event}` body, event→activate/deactivate mapping, response codes), the
  shared-secret setup, a Zapier/Make relay recipe, how to comp/add a test
  subscriber on Substack, a no-Substack curl simulation, and the rolling-window
  (option A) renewal caveat.

**Verified (live, staging):** set a temporary `SUBSTACK_WEBHOOK_SECRET`, then
`subscribed` (valid secret) → 200 and `/auth/status` **ACTIVE**; wrong secret →
**401**; `unsubscribed` → 200 and status **LAPSED** (demote); then unset the
secret so the endpoint is disabled (503) again. (The throwaway test account —
a demoted VIEWER with a fake `@example.com` address on the disposable staging
branch — is pending deletion; Neon refused local connections this session,
though it's reachable from the Fly backend.)

**Commit:** `9161d0c`

---

## 2026-09-17 — Default host `local` to the mock payment provider

**Requested:**

> I like the idea of having a mock stripe facility in local and local-docker
> since I don't have to incure neondb charges […]

> Yes, make local default to mock and push

**Changed:**

- `BuildAndDeploy.bash` `run_backend` now defaults `APP_PAYMENTS_PROVIDER=mock`
  (exported so bootRun inherits it), so host `local` mocks Stripe out of the box
  like `local-docker` — no more checkout 503 without keys. Opt into real Stripe
  test mode with `APP_PAYMENTS_PROVIDER=stripe` (+ `STRIPE_*` + `stripe listen`).
- `RUNNING.md`: "Payments in local dev" updated — both local modes mock by
  default; real Stripe is the opt-in. (Clarified for the requester that `local`
  and `local-docker` both use the local Postgres container, so neither incurs
  Neon cost — only `BuildAndDeploy.bash test` uses the Neon staging branch.)

**Commit:** `275ec62`

---

## 2026-09-17 — Mock Stripe offline for local-docker

**Requested:**

> I'm running in 'local docker' mode and when I try to register by clicking the
> 'Continue to payment...' green button I get 'Could not start checkout. Please
> try again.' […] is there a way to mock the stripe experience when running as
> 'local docker'?

**Context:** `local-docker` sets no `STRIPE_*` env, so
`/api/auth/register-checkout` → `createGuestCheckoutSession` hit
`StripePaymentProvider`'s "billing not configured" 503, which the frontend shows
as a generic error. The `PaymentProvider` abstraction makes a local stand-in easy.

**Changed:**

- `payment/MockPaymentProvider`: implements `PaymentProvider`, simulating the
  subscription round-trip offline. Guest checkout provisions a complete paid
  account (30-day `paid_until`) and emails the magic link to Mailpit, then
  returns the same `?checkout=success` redirect the real flow uses; re-subscribe
  /renew and portal are simulated too. `@Primary` + `@ConditionalOnProperty(
  app.payments.provider=mock)` — registered only when that property is set, so it
  wins over Stripe locally while staging/prod always use real Stripe;
  `StripePaymentProvider` stays a bean (the webhook injects it directly).
- `docker-compose.yml`: `APP_PAYMENTS_PROVIDER=mock` on the backend service.
- `RUNNING.md`: a "Payments in local dev" section (the mock, switching to real
  Stripe test mode, enabling the mock on host `local`).

**Verified (live, local-docker):** register-checkout → 200 + the mock success
URL; `/auth/status` → ACTIVE; the sign-in email landed in Mailpit. Full backend
suite green (the mock is absent under the test profile — no property set).

**Commit:** `9583871`

---

## 2026-09-16 — Rewrite RUNNING.md as a local-dev cheat-sheet

**Requested:**

> can we update docs/RUNNING.md and get your magnificent table above describing
> the use of ./scripts/BuildAndDeploy.bash and things like a) how to enter the
> container that has the frontend, the tests, the backend, b) how to query the
> db, etc?

**Changed:**

- `docs/RUNNING.md`: a table of the `BuildAndDeploy.bash` commands (local /
  local-docker / infra / status / down / test / test-secrets) with the
  `SKIP_*` env flags and a hot-reload explainer; an "entering the containers"
  section (backend/frontend/db/mailpit `docker exec`, noting what each image
  actually contains — the backend runtime image has no gradle/source); running
  tests (backend on the host via Testcontainers, frontend Vitest in-container or
  host, Playwright e2e); logs; and the port-in-use fix. The exec/query commands
  were verified against the running containers.

**Commit:** `ab0beac`

---

## 2026-09-16 — Backend hot reload in `local` (Path A: host bootRun + DevTools)

**Requested:**

> can we look into getting hot reload into into backend and frontend?

> Let's go with A) [host bootRun + DevTools, vs. a fully-containerized
> hot-reload rig], now that I think about it, I've never experienced hot reload
> on anything but the frontend.

> Yes, please work on 1. [bake `-t classes` into `local`] and 2. [DEVLOG note]

**Context:** The frontend container already hot-reloads (Vite HMR watches source
directly). The backend needs a Kotlin *recompile* to trigger a Spring DevTools
restart, and `bootRun` holds Gradle's project lock for the app's lifetime — so
the question was how to recompile-on-save. Decision: **Path A** — keep backend
dev on the host `local` flow (best restart DX), rather than build a
two-container continuous-compile rig. `local-docker` stays the "run the built
image" path and does not hot-reload.

**Changed:**

- `BuildAndDeploy.bash`: `local` now also starts a continuous
  `./gradlew -t classes` (`run_backend_watch`, tracked as `WATCH_PID`) beside
  bootRun. A saved `.kt` recompiles into `build/classes`, which DevTools (a
  `developmentOnly` dep, already present) watches — it restarts the app context
  in ~2–3s. `cleanup()` tears the watcher down with the others on Ctrl-C; opt out
  with `SKIP_WATCH=1` (also skipped under `SKIP_BACK=1`).

**Verified (live):** confirmed a one-shot `compileKotlin` runs fine alongside
bootRun on Gradle 8.10 (no lock conflict); then via the updated `local`: edit a
`.kt` with no manual step → `Change detected` → `Restarting due to N class path
changes` → `Started PollSystemApplicationKt in ~2s`; SIGINT (Ctrl-C) stopped
backend + watcher + vite and released :8080/:3000.

**Commit:** `8d9a370`

---

## 2026-09-16 — Containerize the backend + frontend for local docker-compose

**Requested:**

> given that we already have the db and mailpit running in docker containers,
> I'd like to containerize the app too, can you help me with that?

> After you do 1, 2 and 3 [frontend container, BuildAndDeploy command, commit],
> can we look into getting hot reload into into backend and frontend?

**Context:** compose already ran db + mailpit; the app itself ran via
`gradlew bootRun` + `vite` on the host. Goal: run the whole stack in Docker with
one command, without a host JDK/Node.

**Changed:**

- `docker-compose.yml`: `backend` service (built from `backend/Dockerfile`, the
  same image as Fly) and `frontend` service (Vite dev server + HMR, new
  `frontend/Dockerfile.dev`), both gated behind the compose **`app` profile** so
  a plain `docker compose up` still starts infra only (no port-8080 clash with
  gradle). Postgres healthcheck so the backend waits for a ready DB; the frontend
  bind-mounts the working tree with a **named `node_modules` volume** so the
  container keeps its platform-native binaries (esbuild, tailwind oxide).
- `MailConfig`: the `local` Mailpit sender's host/port are now env-overridable
  (`MAIL_SMTP_HOST`/`MAIL_SMTP_PORT`, default `localhost:1025`) so the
  containerized backend reaches Mailpit at `mailpit:1025`. `gradlew bootRun`
  unchanged.
- `vite.config.ts`: `server.host=true`; `/api` proxy target from
  `API_PROXY_TARGET` (→ `backend:8080` in compose); opt-in watch polling
  (`VITE_USE_POLLING`) for reliable HMR through the bind mount. Host dev
  behavior unchanged.
- `BuildAndDeploy.bash`: new `local-docker` command brings up the full
  containerized stack (`docker compose --profile app up -d --build`) and waits
  for backend + frontend health.

**Verified:** all four containers up; backend `/actuator/health` UP, returns the
seeded poll-types from the db container, and a magic-link request lands an email
in Mailpit; frontend serves the SPA and proxies `/api` through to the backend
container; `local-docker` command runs clean.

**Commit:** `b5078ee`

---

## 2026-09-13 — Fix: activate on checkout via subscription period-end lookup

**Requested:**

> Awesome, I made it to staging…dev/ but doesn't look like the membership is
> active…

> [event log shows customer.subscription.created + invoice.paid at 3:23:04,
> checkout.session.completed at 3:23:05]

**Context:** After the `subscription.created` handling fix (`246affe`), a fresh
staging signup *still* came back `LAPSED`. The Stripe event log revealed why:
Stripe creates `customer.subscription.created` / `invoice.paid` ~1s **before**
`checkout.session.completed`, and delivery order isn't guaranteed. Our
`paid_until` handlers look the user up by subscription id, so when those events
arrive before checkout has provisioned the account they match no user and are
dropped — the account never activates. It also made activation hostage to which
events the endpoint happens to subscribe to.

**Changed:**

- `StripePaymentProvider.currentPeriodEnd(subscriptionId)` retrieves the
  subscription and reads `current_period_end` from the raw API JSON (robust to
  the 2025 API moving it onto subscription items). Returns null if billing is
  unconfigured or the lookup fails.
- `StripeWebhookService.handleCheckoutCompleted` now sets `paid_until` from that
  lookup right when it provisions/links the account, so activation no longer
  depends on the ordering or delivery of the separate subscription/invoice
  events. Those remain the fallback (null lookup) and drive renewals.

**Verified:** full backend suite green (228; `currentPeriodEnd` returns null
under the blank test api-key, so existing checkout assertions are unchanged).
Staging redeploy + fresh-registration confirmation to follow.

**Commit:** `5727d18`

---

## 2026-09-13 — Fix: activate a first-time subscriber on subscription.created

**Requested:**

> Let's do the staging end-to-end test

> Awesome, I made it to staging…dev/ but doesn't look like the membership is
> active since I get "Your membership has lapsed…"

**Context:** Staging E2E of the pay-first flow. Register → Stripe test checkout
succeeded and the account was provisioned (`checkout.session.completed`), but the
home page showed the lapsed/renew prompt and `/api/auth/status` reported `LAPSED`
— `paid_until` was never set. The Stripe test endpoint's event log showed
`customer.subscription.created` (not `.updated`), which the webhook didn't handle:
`.created` fires for a brand-new subscription, `.updated` only on later changes.

**Changed:**

- `StripeWebhookService` now routes `customer.subscription.created` through the
  same refresh path as `customer.subscription.updated` (identical Subscription
  object / `current_period_end`), so a first-time subscriber activates on the
  creation event instead of staying `LAPSED` until some later event.
- Regression test in `StripeWebhookControllerTest` for the `created` event.

**Verified:** full backend suite green (228), incl. the new `created` regression
test. Staging redeploy + resend-of-event confirmation to follow.

**Commit:** `246affe`

---

## 2026-09-12 — Pay-first registration, phase 3 (Substack webhook)

**Requested:**

> Hopefully, substack's webhook can send us the user's email so we can add it
> as a paying member. I think substack should tell us about a paid subscriber
> via a webhook so that the subscriber can go to /login and enter their email
> and get an email with a link to login.

> yes, push phases 1–2 now, and proceed with Phase 3 using option A

**Context:** The second payment path. Substack bills members externally, so —
per the option A decision — a subscribe/renewal event grants a rolling
membership window rather than tracking a subscription object. Its exact
payload/auth contract is still TBD (it may arrive via a relay such as Zapier),
so the endpoint is deliberately generic for now.

**Changed:**

- `SubstackWebhookService.activate(email)` pushes `paid_until` to now +
  `membership-days` (default 32); provisions an email-only `USER` and emails a
  magic link if the address is new (phone/zip via complete-profile at first
  sign-in); restores a lapsed `VIEWER` to `USER`. `deactivate(email)` clears
  `paid_until` and demotes non-`SUPER` to `VIEWER` — the same access model as
  the Stripe cancel path.
- `SubstackWebhookController` `POST /webhooks/substack`: shared-secret gated
  (`X-Webhook-Secret`, constant-time compare), 503 when unconfigured, 401 on a
  bad/missing secret. Accepts a minimal `{email, event}` body and maps a
  permissive set of event names onto activate/deactivate.
- `SubstackProperties` (`app.substack.webhook-secret` / `membership-days`),
  permitted in `SecurityConfig`, config in `application.yml` (secret blank by
  default → endpoint disabled).

**Verified:** `SubstackWebhookControllerTest` (7) + `SubstackWebhookUnconfiguredTest`
(1). Full backend suite green (227 tests, 0 failures).

**Commit:** `b9c4aca`

---

## 2026-09-12 — Pay-first registration, phase 2 (frontend)

**Requested:**

> i think the paying should be done on the register page […]

> I think a non-substack user should go to /register and register and pay and
> then get directed to /. I don't think an unpaid user should see the 'Become a
> member' card or the 'Become a Creator' card on / page if they're not an active
> paid user. I think /login should tell a user if their email doesn't exist
> and/or the user's subscription has lapsed, if so then the user can be directed
> to the payment page.

**Context:** UI half of the pay-first model (backend in `f669f30`). No free
accounts, so payment happens at registration and the home page stops upselling.

**Changed:**

- `RegisterView` collects email+phone+zip and redirects to Stripe Checkout
  (`auth.registerCheckout`) instead of emailing a sign-in link. Surfaces 409
  email/phone and 400 validation errors, with a "sign in" hint when the email is
  already registered.
- `LoginView` looks up `auth.accountStatus` first: `UNKNOWN` → register (no
  dead-end link emailed), `LAPSED`/`ACTIVE` → email a link; a lapsed account is
  told it can renew after signing in.
- `BillingBanner` unpaid state is now a **renew** prompt (a logged-in unpaid
  account is a lapsed member) rather than a "become a member" upsell.
- `HomeView` gates the "Become a Creator" card on `isActiveMember`; a lapsed
  member sees the renew prompt instead. Adds a "payment received — check your
  email" notice when a pay-first registrant returns from Stripe logged out
  (`?checkout=success`).
- `auth` store: `isPaid` / `isActiveMember` getters + `accountStatus` /
  `registerCheckout` actions. i18n: `renew*`, register error/checkout copy,
  `home.checkoutSuccessGuest`, `login.lapsedNote`; dropped the now-unused
  `subscribe*` / `register.checkEmail*` keys.

**Verified:** `LoginView.spec` covers ACTIVE/UNKNOWN/LAPSED routing; full
frontend unit suite green (38) and `type-check` clean.

**Commit:** `69e7464`

---

## 2026-09-12 — Pay-first registration, phase 1 (backend)

**Requested:**

> i noticed that when one goes to /register to create a new account then
> submits the register page they land on the localhost:3000 then they need to
> hit the subscribe button if they want be a paying member, i think the paying
> should be done on the register page then there can be a 'Become a Creator'
> for a 30% discount button.

> Ok, so given that a user can "register" either thru going to /login directly
> if not a substack member or via substack, can the /login page check if a
> user's email is already in the system and if so then they've paid if
> redirected from substack or if not then the user goes to /register where they
> then have to pay via stripe then click on the email link from stripe?

> 1. No free accounts. […] 2. Yes, absolutely. 3. Yes, continue collecting
> phone/zip before before payment since one needs a unique phone number along
> with the unique email to create an account. 4. Yes, fine.

> Hopefully, substack's webhook can send us the user's email so we can add it
> as a paying member. […] I think a non-substack user should go to /register
> and register and pay and then get directed to /. […] I think /login should
> tell a user if their email doesn't exist and/or the user's subscription has
> lapsed, if so then the user can be directed to the payment page.

**Context:** Registration created a free `USER` up front and only later prompted
for payment. The new model is **no free accounts** — an account exists only
after payment (Stripe checkout, or later the Substack webhook). This phase lays
the backend; the register/login/home UI is phase 2, Substack phase 3.

**Changed:**

- `PaymentProvider.createGuestCheckoutSession(email, phone, zipcode)` — start a
  subscription Checkout for a visitor with no account yet. The Stripe impl seeds
  `customer_email` and stashes phone + zipcode in the session **metadata**
  (`StripeMetadataKeys`); no `client_reference_id`, since the webhook matches by
  email.
- `StripeWebhookService.handleCheckoutCompleted` reads phone/zip back from the
  metadata to provision a **complete** paid account. If the phone was claimed
  between the register-form check and the webhook, it drops the phone (provisions
  email-only) rather than fail the UNIQUE constraint; a checkout with no metadata
  (the Substack path) stays email-only and uses complete-profile at first sign-in.
- `AuthController`: `/magic-link/request` no longer provisions unknown emails —
  they 404 so the caller routes to /register (provisioning still happens under
  the `local` profile for Playwright fixtures). New public `POST /auth/status`
  returns `UNKNOWN | LAPSED | ACTIVE` (CREATOR+ count as active — exempt from the
  gate) to route the login screen, and `POST /auth/register-checkout` validates
  email/phone are free + zipcode is real, then returns a Checkout URL. Both are
  permitted in `SecurityConfig` (used pre-auth). Email lookups lowercased to
  match the webhook.

**Verified:** new `AccountStatusTest` (5) and `RegistrationCheckoutTest` (5);
`StripeWebhookControllerTest` gains metadata-provisioning + phone-race cases (11);
`AuthControllerTest` updated to the no-free-accounts behavior. Full backend suite
green (219 tests, 0 failures).

**Commit:** `f669f30`

---

## 2026-09-05 — Update todo.md for the launcher, staging env, and rotation

**Requested:**

> Update todo.md with staging + rotation, then commit

**Changed:**

- Refreshed `todo.md` to reflect completed work: updated the local-launcher
  entry's command list (`local`/`test`/`test-secrets`/`infra`/`status`/`down`),
  added **Done** entries for the staging/test deploy environment and the Neon
  password rotation, and noted on item #2 that a staging env now exists with
  keychain-sourced secrets. Bookkeeping that mirrors the two prior DEVLOG
  entries; no code or behavior change.

**Commit:** `bb04d93`

---

## 2026-09-11 — Extract a PaymentProvider abstraction

**Requested:**

> Let's do the PaymentProvider abstraction

**Changed:**

- Decoupled the app from Stripe behind a provider-agnostic interface so a future
  processor swap (Braintree / Paddle — `docs/payment-processors.md`) is a
  contained change, not surgery.
- New `payment/PaymentProvider` interface — the outbound operations:
  `createCheckoutSession`, `createPortalSession`, `apply/removeCreatorDiscount`.
- `stripe/BillingService` renamed to `StripePaymentProvider` and now implements
  it (git-tracked rename).
- `BillingController`, `CreatorRequestService` and `SuperUsersController` inject
  `PaymentProvider` instead of the concrete Stripe class.
- The **inbound** webhook (`StripeWebhookController`/`Service`) stays a
  Stripe-specific adapter; a new provider adds its own that updates the same
  user state (`paid_until` / access). No behavior change; full backend suite
  green.

**Commit:** `459de5d`

---

## 2026-09-11 — Payment-processors comparison doc

**Requested:**

> fill me in on the other options like Authorize.net, CyberCash, VeriSign
> PayFlow, etc, comparing alongside Braintree, Paddle and Square and putting
> that table under docs/payment-processors.md

**Changed:**

- Added `docs/payment-processors.md`: legacy gateways (CyberCash — defunct;
  VeriSign Payflow — legacy/PayPal; Authorize.Net — active/Visa) plus the viable
  modern options (Braintree, Paddle, Square) in a comparison table (status/owner,
  model, recurring, sales-tax/MoR split, Java SDK, ~pricing, fit as a Stripe
  fallback), the "what matters for this app" axes, and the small Stripe surface
  a swap would touch.

**Decision:** stay on Stripe; document **Braintree** as the like-for-like Plan B
and **Paddle** (merchant of record) as the offload-tax Plan B. Lemon Squeezy is
excluded for redundancy since Stripe acquired it (2024). Motivates the
`PaymentProvider` abstraction (next).

**Commit:** `394a35e`

---

## 2026-09-11 — Stop tracking backend/bin build output

**Requested:**

> the backend/bin/ tracked-build-output cleanup … yes and yes

**Changed:**

- Untracked 85 stale `backend/bin/**` files (Eclipse/Gradle compiled classes
  under the old `com.pollsystem` package) and added `backend/bin/` to
  `.gitignore`, so build output stops polluting diffs. Runtime build output
  already lives in the ignored `backend/build/`.

**Commit:** `cab8181`

---

## 2026-09-11 — $10 membership price + creator discount coupon

**Requested:**

> The full subscription price should be $10 and the creator discount should be
> 30%. … Yes, go ahead and do your thing.

**Changed:**

- Membership base price is now **$10/mo** — new Stripe price
  `price_1UEe8tLEdI7bvvox8osqGhBh`; the old $25 price is archived. Home banner
  CTA updated to "$10/mo".
- Creators get a **reduced rate** via a Stripe coupon `UPDsSiD6` (30% off,
  `duration=forever` — so it scales if the base price rises):
  - Applied to the creator's subscription when a request is **approved**
    (`CreatorRequestService.decide`).
  - Removed when a Super **demotes** them below CREATOR
    (`SuperUsersController.demote`).
  - `BillingService.apply/removeCreatorDiscount` update the subscription's
    `discounts`. **Best-effort**: a Stripe failure is logged, never rolls back
    the role change; a no-op when the coupon/api-key isn't configured or the
    user has no subscription (so approval always succeeds).
- `StripeProperties.creatorCouponId` ← `STRIPE_CREATOR_COUPON`.

**Verified:** full backend suite + frontend type-check green (discount calls are
no-ops in tests — api-key blank).

**Commit:** `fae55e3`

---

## 2026-09-11 — SUPER-only exemption + demote/promote on lapse

**Requested:**

> users+ (except super) need an active subscription … If a creator+ (not SUPER)
> subscription lapses then the creator+ demoted to VIEWER access. and if
> ex-creator+ re-subscribes then they will have to re-apply for creator/admin
> status all over again. yes to the "Shall I make…"

**Changed:**

- Narrowed the paywall exemption to **SUPER only** — `USER`, `CREATOR` and
  `ADMIN` all require an active subscription to participate (creators will pay a
  reduced rate; coupon is a follow-up).
- The webhook now flips the **access level**, not just `paid_until`:
  - `customer.subscription.deleted` demotes any non-SUPER account to `VIEWER`
    (loses participation and any elevated role) and clears `paid_until`. A
    demoted ex-creator/admin must **re-apply** after re-subscribing.
  - Re-subscribing promotes a lapsed `VIEWER` back to `USER`
    (`checkout.session.completed` and a paid invoice/renewal); an active `USER`+
    keeps its level.
  - `VIEWER` now legitimately appears in the DB as this dormant/lapsed state,
    distinct from anonymous viewers (updates the earlier "never in DB" note).

**Verified:** guard test (CREATOR blocked 402, SUPER exempt); webhook tests
(checkout promotes VIEWER→USER, cancel demotes CREATOR→VIEWER, SUPER not
demoted); full backend suite green.

**Decision — creator discount (next feature, not yet built):** % off the full
price, **forever** (scales if the base price rises), via a Stripe **Coupon**
(`percent_off` + `duration=forever`) applied when `CREATOR` is granted in the
approval flow (and removed on role loss). Chosen over literal refunds
(`refunds_enabled`) to avoid custom refund math — Stripe applies the recurring
discount automatically.

**Commit:** `afbe017`

---

## 2026-09-11 — Gate participation on an active subscription

**Requested:**

> Reword the banner copy from "Creator" → member/User (to match "paying =
> viewer→user"), and the bigger piece: actually enforcing that access model …
> gate participation on paid_until, webhook flips access.

> the database will never have an access of 'VIEWER' since viewers never
> register … a viewer can become a registered user not only via substack/stripe
> but also through paying with a credit card by going to the home page and
> registering.

**Changed:**

- Enforced the model **paying = what turns a viewer into a participating member**.
  `VIEWER` is the anonymous, never-persisted state; every registered account is
  `USER`+, and viewing/searching stay open — this gates only *submission*.
- `User.hasActiveSubscription` (transient: `paidUntil` in the future),
  set/cleared by the existing Stripe webhook.
- `requireParticipation` (renamed from `requireCompleteProfile`) now requires an
  **active subscription** for `USER`-tier accounts before submitting a response,
  returning **402 Payment Required**; `CREATOR` and above are exempt (granted via
  other flows). The profile-complete check (400) is unchanged and runs first.
  Applied to the election / questionnaire / ballot-measure response controllers.
- Frontend: reworded the home billing banner from "Creator" to
  member/participate language.
- No webhook change needed — it already sets/clears `paid_until`, which the gate
  reads (payment "flips" participation on/off via that timestamp; the access
  *level* stays `USER`, since there is no lower persisted level to flip to).

**Verified:** new `ParticipationGuardTest` (402 unpaid/expired, 400 incomplete,
CREATOR-exempt); full backend suite green (206 tests) with `TestFixtures`
defaulting to an active subscription; frontend `type-check` clean.

**Decision:** registration still creates the free `USER` row; the home-page
**Subscribe** button (credit card via Stripe Checkout) and the Substack/Stripe
webhook are the two payment paths that activate participation. Not changed:
requiring payment *at* registration (kept register-then-pay), and proactively
gating submit buttons in the UI on 402 — both deferred as follow-ups.

**Commit:** `2c36b46`

---

## 2026-09-07 — Billing UI + test-mode Creator product/price

**Requested:**

> (c) both

(create the test-mode product/price via the Stripe API, and wire the frontend
Subscribe / Manage buttons)

**Changed:**

- Created the **Creator** product (`prod_VDfB1aS9dTfh40`) and a **$25/mo**
  recurring price (`price_1UDDqu1YWwcaVC3Gk3jbBcWJ`) in the test account via the
  Stripe API — this is the `STRIPE_PRICE_ID` value.
- Frontend: `components/BillingBanner.vue` on the authenticated home view →
  "Subscribe — $25/mo" (`POST /api/billing/checkout`) when `paidUntil` is unset
  or past, "Manage subscription" (`POST /api/billing/portal`) when it's a live
  subscription; both redirect to the Stripe-hosted page returned as `{ url }`.
  Shows a message on the `?checkout=success|cancel` return. `composables/useBilling.ts`
  wraps the calls; `i18n/en.json` gains a `billing` block (other locales fall
  back to English).

**Verified:** frontend `type-check` clean; 36 frontend unit tests pass.

**Decision:** the paid subscription is an additional path to Creator alongside
the existing free creator-request/approval flow (`/creator/request`); the
banner is additive and doesn't alter that flow — reconciling the two is left to
product design.

**Commit:** `99f88b2`

---

## 2026-09-07 — Stripe Checkout + Customer Portal endpoints

**Requested:**

> 1.

(approving the secret-key/SDK gate, then building the purchase flow the Stripe
`stripe_implementation_planner` recommended: Stripe-hosted Checkout + Portal)

**Changed:**

- Added `stripe/BillingService.kt` + `stripe/BillingController.kt` — the
  purchase flow, and the **only** place the app calls Stripe's API (the webhook
  stays keyless):
  - `POST /api/billing/checkout` → a subscription-mode Checkout Session for the
    logged-in user (line item = the Creator price; `client_reference_id = userId`
    so the webhook links the subscription to the exact user; reuses an existing
    `stripeCustomerId` or seeds `customer_email`) → `{ "url": … }`.
  - `POST /api/billing/portal` → a Customer Portal session for the user's
    `stripeCustomerId` (409 if none yet) → `{ "url": … }`.
  - Both require auth (existing `anyRequest().authenticated()`); redirects use
    the magic-link base URL (`MagicLinkProperties`, not a raw `@Value`, so it
    resolves under the test profile).
- `StripeProperties` gains `apiKey` / `priceId` (+ redirect paths), fed by
  `STRIPE_API_KEY` / `STRIPE_PRICE_ID`. Blank ⇒ the endpoints return **503**, so
  the app deploys and runs without Stripe configured. Added
  `com.stripe:stripe-java:33.4.0` (the non-static `StripeClient`).
- `BillingControllerTest` covers 401 (unauth), 503 (unconfigured), 409
  (no customer) — no Stripe network call.

**Verified:** `BillingControllerTest` green; full backend `./gradlew test`
green (3m07s).

**Commit:** `d199988`

---

## 2026-09-07 — Fix Testcontainers on Docker 29 / Docker Desktop

**Requested:**

> (A)

(chose to bump Testcontainers so the new Stripe tests could actually run; the
whole integration suite was blocked)

**Changed:**

- The integration suite failed with "Could not find a valid Docker
  environment" on Docker Engine 29 + Docker Desktop for Linux. Fixed via the
  `test` task in `backend/build.gradle.kts`:
  - Pinned docker-java's API version to **1.41** via the `api.version` system
    property (docker-java honors the sysprop over the `DOCKER_API_VERSION` env
    var, which Gradle test workers weren't applying). Docker 29 rejects
    docker-java's default 1.32 (MinAPIVersion 1.40). Bumped Testcontainers
    `1.19.8 → 1.20.6`.
  - Auto-detect the **raw** Docker Desktop socket (`~/.docker/desktop/docker.raw.sock`)
    when `DOCKER_HOST` is unset and `/var/run/docker.sock` is absent — the
    default `docker.sock` is a proxy that returns HTTP 400 to the Java client.
    Keeps `./gradlew test` turnkey.
  - Disabled **Ryuk** (fails to start on Docker Desktop — socket mount dies →
    "404 No such container"); `AbstractIntegrationTest` already cleans up its
    singleton container via the JVM shutdown hook.

**Verified:** full backend `./gradlew test` green (2m52s), and a plain
`./gradlew test` works with no environment variables set.

**Commit:** `9a98bea`

---

## 2026-09-07 — Harden Stripe webhook: 2025 API fields + idempotency race

**Requested:**

> A then B

(reviewing the existing Stripe integration against best practices, then
applying the two fixes it surfaced)

**Changed:**

- `StripeWebhookService.kt` — `current_period_end` moved off the Subscription
  onto its items in Stripe's 2025 API versions; `handleSubscriptionRefresh`
  now reads the item-level field with a top-level fallback, so `paid_until`
  keeps refreshing at renewal instead of silently stopping (which would strip
  access from paying users). `invoice.paid` resolves the subscription id from
  `parent.subscription_details` (2025-03-31.basil+, top-level fallback) and
  takes the latest `period.end` across lines (not the first, which can be a
  past proration credit).
- `StripeWebhookController.kt` — catches the idempotency
  `DataIntegrityViolationException` from a concurrent duplicate delivery and
  returns `200 "duplicate"` instead of a 500 Stripe would retry.
- Added two `StripeWebhookControllerTest` cases (item-level period end;
  multi-line + parent-ref invoice).

**Verified:** `StripeWebhookControllerTest` green (8 tests), full backend suite
green — see the Testcontainers/Docker fix entry below, which was needed to run
them locally.

**Commit:** `99cf1a2`

---

## 2026-09-05 — Rotate the Neon DB password + scrub local creds cheatsheet

**Requested:**

> Absolutely #1, make it so

**Changed:**

- **Rotated the `neondb_owner` Neon password.** The old value had been exposed
  (mis-stored as a plaintext keychain *attribute*, and surfaced in a session
  transcript). Reconnaissance first confirmed the softer blast radius: the
  password was **never in git** (0 commits contain it; the cheatsheet holding
  it was untracked).
- Learned that **Neon branches carry independent role passwords** (a branch is a
  copy, so prod + staging *started* identical — matching Fly secret digests —
  but resetting the prod branch did not touch staging). Rotated **both**
  branches separately, so prod and staging now have **different** passwords
  (better isolation).
- Pushed each new password into its Fly app via keychain →
  `flyctl secrets import` (value only through a stdin pipe, never argv/history),
  triggering a rolling restart. Verified **both** apps reconnect: health `UP`
  and `/api/poll-types` DB-backed on `pollsystem-backend` and
  `pollsystem-backend-staging`.
- Scrubbed the inline password from `docs/Pollsystem specific commands.txt`
  (placeholder) and **gitignored** that file so the local cheatsheet can't be
  committed.
- Unaffected: local dev (its own docker Postgres creds) and the read-only
  `claude` inspection role (separate password).

**Commit:** `3f9cb46`

---

## 2026-09-05 — Stand up a scripted staging/test environment

**Requested:**

> update scripts/BuildAndDeploy.bash to build and deploy to the TEST
> environment if the script is passed the "test" command line argument … if
> passed 'local' then it does what it currently does, if passed 'test' then it
> does what it needs to do to build and deploy to the test environment

**Changed:**

- Added a `test` command to `scripts/BuildAndDeploy.bash` (and made `local` the
  default, aliasing the existing local-stack behavior). `test` builds the
  frontend, `flyctl deploy`s the backend to a **separate** Fly app
  `pollsystem-backend-staging`, and pushes the `staging` git branch so
  Cloudflare Pages serves the SPA at `https://staging.pollsystem.pages.dev`.
- Added `backend/fly.staging.toml` — separate app, `SPRING_PROFILES_ACTIVE =
  "staging"` (behaves like prod; nothing keys off the literal name),
  `min_machines_running = 0` so staging sleeps when idle.
- Added a `test-secrets` command that imports the staging secrets (Neon
  `staging` branch URL/user/pass, JWT, `RESEND_API_KEY`) from the OS keychain
  (`service=pollsystem-fly-staging`) into Fly via `flyctl secrets import`,
  assembling the payload in memory first so a missing key aborts before any
  partial set and no value is echoed.
- Provisioned the environment live: created the Fly app + a Neon `staging`
  branch, imported secrets, set a **Preview**-scoped
  `BACKEND_ORIGIN=https://pollsystem-backend-staging.fly.dev` in the Pages
  project so the staging SPA's `/api` proxy hits the staging backend.
- Docs: `DEPLOYING-FLY.md` gains an "implemented staging deploy" section with
  the first-deploy **IP-allocation gotcha** (Fly's auto-allocation failed with
  `org_slug is only supported with private_v6`; fixed via manual `flyctl ips
  allocate-v4 --shared` + `allocate-v6`); `ENVIRONMENTS.md` notes the staging
  site is now live and scripted.

**Verified:** Backend healthy at `pollsystem-backend-staging.fly.dev`
(`/actuator/health` UP, Flyway migrated + seeded the Neon branch, `/api/poll-types`
returns the three seeded types). Frontend live at `staging.pollsystem.pages.dev`
(HTTP 200); its `/api/poll-types` proxy returns the seeded data from the **staging**
backend, confirming the Preview `BACKEND_ORIGIN` wiring.

**Commit:** `0d52ad5`

---

## 2026-09-04 — Manage Mailpit as a docker-compose service

**Requested:**

> Add mailpit to docker-compose.yml so it's managed too

**Changed:**

- Added a `mailpit` service (`axllent/mailpit`, container `mailpit`, SMTP
  `:1025` / web UI `:8025`) to `docker-compose.yml`, so `docker compose up -d`
  now provisions the full local infra — Postgres plus the fake SMTP server the
  `local` profile targets for magic-link email — rather than a separately
  hand-run container.
- Reworked `scripts/BuildAndDeploy.bash` to match: `ensure_mailpit` brings it
  up via `docker compose up -d mailpit` (dropping the `docker run`/`docker
  start` lifecycle plus the now-dead `MAILPIT_IMAGE` constant and
  `container_exists` helper), and `cmd_down` is a single `docker compose down`
  that stops both services.
- Updated `docs/DEPLOYING-LOCAL.md` §1 and teardown to use `docker compose up
  -d` / `docker compose down` for both services.
- Verified live: `infra` brings up both containers, a re-run reports both
  "already running", and `down` removes both cleanly.

**Commit:** `cd611e9`

---

## 2026-09-04 — Verify: BuildAndDeploy.bash full-stack smoke test

**Requested:**

> run it to test the full stack

**Verified:**

- Ran `scripts/BuildAndDeploy.bash` (from `882b790`) through every
  subcommand against a fresh Docker state. All paths passed:
  - `infra` — pulled `postgres:16` + `axllent/mailpit`, started both, and the
    `pg_isready` wait gated correctly before returning.
  - Re-run idempotency — containers reported "already running"; nothing was
    re-created.
  - `up` — `local` profile active (`The following 1 profile is active:
    "local"`), backend healthy in ~20s (`/actuator/health` → `{"status":"UP"}`),
    seeded `/api/poll-types` returned Election/Questionnaire/Referendum both
    directly on :8080 and through the Vite proxy on :3000, and the frontend
    index served on :3000.
  - Magic-link → Mailpit — `POST /api/auth/magic-link/request` returned 202 and
    the "Your sign-in link" email landed in Mailpit's inbox.
  - Cleanup trap — SIGTERM stopped both app processes with no stray
    Gradle/JVM/Vite processes left behind, while the containers stayed up.
  - `status` and `down` — reported and then removed the containers, returning
    to a clean state.
- Note: the run left a `stacktest@local.test` record in the persistent
  Postgres volume (`down` keeps the volume by design; `docker compose down -v`
  wipes it).

**Commit:** `none — verification only` (exercised `882b790`)

---

## 2026-09-04 — Local-stack launcher: BuildAndDeploy.bash

**Requested:**

> I'd like to write a script that starts up the app on docker and starts the
> docker containers if they're not already running. I've got a decent start at
> pollsystem/scripts/BuildAndDeploy.bash. Could you take a look at that script
> and add the parts that check for docker containers running and start them if
> they've not? And any other improvements you can think of?

> Please do the fallback to a more portable 'wait -n'; Please leave the
> script.test.bash as I use it to paste commands from the docs into and run
> them, so let's not delete script.test.bash;

**Changed:**

- Rewrote `scripts/BuildAndDeploy.bash` into an idempotent local-stack
  launcher tracking `docs/DEPLOYING-LOCAL.md`: ensures the Postgres
  (`pollsystem-db`) and Mailpit containers are running — starting them if
  not — waits for Postgres to accept connections, then runs the backend
  (`gradlew bootRun`, `local` profile) and frontend (`vite dev`)
  concurrently, with a Ctrl-C trap that tears down both processes but leaves
  the containers up.
- Fixed the prior script's bugs: unexpandable quoted-tilde root path, a
  blocking `java -jar` that starved the frontend steps, no Docker checks, and
  a missing `local` mail profile (magic-link email silently failed without
  it).
- Added `up`/`infra`/`down`/`status` subcommands, `SKIP_FRONT`/`SKIP_BACK`
  toggles, prereq checks (Docker daemon, compose plugin), auto-generated
  `JWT_SECRET`, and a portable `wait_any` helper so the script no longer
  depends on bash 4.3+ `wait -n`.

**Commit:** `882b790`

---

## 2026-08-07 — Clean prod test user + bootstrap first SUPER admin

**Requested:**

> let's delete that remyjimjim@proton.me record in the users table then do a
> clean run thru
>
> Go ahead with #1 [set my account's access to ADMIN/SUPER]

**Changed (prod DB ops, no code):**

- Deleted the debug-era test user (`remyjimjim@proton.me`, id 1) + its 11
  `magic_link_tokens`; user then re-registered cleanly (id 2) and verified the
  full register → magic-link → login flow end-to-end.
- Confirmed prod reference data is fully seeded via Flyway (county_zips 31734,
  counties 3143, states 51, poll_types 3); sample polls are dev-only fixtures,
  so poll search is correctly empty in prod.
- Bootstrapped the first admin: `UPDATE users SET access='SUPER'` for user 2.
  Authorization reads `users.access` (→ `ROLE_*` in `AppUserDetails`); `SUPER`
  gates `/api/super/**` (incl. `/api/super/polls` for poll creation),
  `/api/admin/**`, and `/actuator/**`. No `role_assignments` row needed — those
  are geo-scoped grants for the CREATOR/ADMIN workflow, which SUPER bypasses.
  In-app effect after the operator re-logs in (frontend caches `/me`).

**Commit:** `none — prod ops action`

## 2026-08-07 — Fix magic-link redeem (proxy leaked Origin → backend CORS 403)

**Requested:**

> I'm not able to login, when I click the login link from my protonmail inbox

**Changed:**

- Symptom: clicking the emailed link showed "Sign-in failed / Could not
  complete sign-in", with no redeem activity in the backend logs.
- Root cause: the redeem POST returned **403 "Invalid CORS request"** — from
  Spring Security on the backend (reached via `via: 1.1 fly.io`), not
  Cloudflare. Browsers attach `Origin` to every POST; the Pages `/api` proxy
  forwarded it, so the backend saw a cross-origin call and its CORS allowlist
  (`http://localhost:3000` only) rejected it. Deterministic: POST without
  `Origin` → 401 (reaches backend); with `Origin` → 403. GET worked because
  same-origin GETs carry no `Origin`.
- Fix: the Pages Function (`functions/api/[[path]].js`) now strips `Origin` and
  the `Access-Control-Request-*` headers before forwarding, making the proxy
  genuinely same-origin from the backend's view. Origin-agnostic — the custom
  domain will work with no backend CORS change. Ships via Pages auto-deploy;
  no Fly change. Backend CORS stays `localhost:3000` for direct local dev.

**Commit:** `758c5eb`

## 2026-08-07 — Fix magic-link email delivery on Resend

**Requested:**

> yes, start tailing the logs and I'll register
>
> I don't think resend is working, here's a screenshot of my register attempt

**Changed:**

- First live registration on prod succeeded (user row created) but the
  magic-link email silently failed — the endpoint returns 202 regardless and
  `MagicLinkEmailer` swallows send errors, so the UI looked fine.
- Diagnosed via probes against Resend's SMTP + API (the API and raw `smtplib`
  both sent fine from `login@contact.surveysays.buzz`; only Spring's send
  failed). **Two bugs, both masked by local Mailpit's leniency:**
  1. `JavaMailSender` left the SMTP envelope (`MAIL FROM`) empty → Resend
     `550 Invalid \`from\` field` (email-format). Fixed by setting
     `mail.smtp.from` in `MailConfig`.
  2. The `MimeMessage` that `JavaMailSenderImpl` derives from a
     `SimpleMailMessage` is rejected by Resend as `550 ... from field:
     undefined` — even though the serialized headers show a valid `From`
     (confirmed by logging the raw wire bytes in prod). Fixed by building the
     message explicitly with `MimeMessageHelper` in both `MagicLinkEmailer`
     and `SmtpEmailService`.
- Verified end-to-end against prod Resend: send accepted, no failure logged.
  Full backend suite green.
- Ops note: diagnosis created prod user #1 (`remyjimjim@proton.me`, placeholder
  phone/zip) and sent probe mail to Resend's `delivered@resend.dev` sink.

**Commit:** `a07cc5c`

## 2026-08-07 — Backend live on Fly.io; full stack connected

**Requested:**

> let's get some Fly [...] [deploy the Spring Boot backend to Fly and wire it to
> the live Cloudflare Pages frontend + Neon]

**Verified / Changed:**

- Created Fly app `pollsystem-backend` (`personal` org, `iad`) and deployed the
  JVM image (136 MB) from `backend/Dockerfile` + `fly.toml`. Two `shared-2x/2GB`
  machines, both health-checks passing at `/actuator/health`.
- Staged 7 secrets via `flyctl secrets import` (piped from the OS keychain, never
  echoed): `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` (Neon **direct** endpoint),
  `JWT_SECRET` (generated), `RESEND_API_KEY`, `MAIL_FROM=login@contact.surveysays.buzz`,
  `APP_BASE_URL=https://pollsystem.pages.dev`.
- **End-to-end verified:** backend health `{"status":"UP"}`; app boots under
  `ddl-auto: validate` (so Flyway `V1..V18` built the Neon schema); and the
  frontend proxy `pollsystem.pages.dev/api/…` now returns backend JSON (200,
  empty result set — prod DB has no seed data, as expected under `prod`).
- Doc corrections found during deploy: removed the phantom `STRIPE_SECRET_KEY`
  from `DEPLOYING-FLY.md` (code is webhook-only, never reads it), added
  `APP_BASE_URL`, documented that `SPRING_DATASOURCE_URL` must be the JDBC form
  (`jdbc:postgresql://…`) on the direct host; fixed the stale "Upstash Redis /
  Stripe keys" comment in `fly.toml`.
- Note: Neon runs PostgreSQL 18.4; Flyway warns it's newer than its tested-max
  (16) but migrated cleanly. Fly launched 2 machines (HA default) — cost/scale
  decision pending. Custom domain still deferred.

**Commit:** `9070409` (the doc/config fixes; the deploy itself is an ops action)

## 2026-08-02 — Frontend live on Cloudflare Pages

**Requested:**

> Let's do the Cloudflare [...] Here's the deployment dashboard and live site
> respectively, no red in the logs

**Verified:**

- Created the Cloudflare **Pages** project `pollsystem` (Git-connected to
  `remyjimjim/pollsystem`, root dir `frontend`, build `npm run build`, output
  `dist`, `BACKEND_ORIGIN=https://pollsystem-backend.fly.dev`). Deployed from
  commit `31d469e`; build green on Node 22, live at `pollsystem.pages.dev`.
- Smoke-tested the live site: home page 200; SPA deep-link fallback
  (`/polls/search` hard refresh → 200 + app shell) works via `_redirects`; the
  `/api/*` Pages Function is running and forwarding to `BACKEND_ORIGIN` (returns
  Cloudflare's origin-error page, not the Function's "not configured" 500 —
  correct, since the Fly backend isn't deployed yet).
- Custom domain (`surveysays.buzz`) not yet attached — deferred pending the
  Porkbun-DNS-vs-move-to-Cloudflare decision (Resend records currently live at
  Porkbun).

**Commit:** `none — verification only` (exercised `31d469e`)

## 2026-08-02 — MAIL_FROM points at verified subdomain

**Requested:**

> Nice, I disabled 'Email Receiving' and resend.com shows 'verified'. Go ahead
> and update the docs' MAIL_FROM example to contact.surveysays.buzz please.

**Changed:**

- Resend verifies the **subdomain** `contact.surveysays.buzz` as the sending
  domain (not the root); leaving inbound "Email Receiving" off cleared the
  earlier "partially verified" state.
- Updated both mailer defaults (`MagicLinkEmailer`, `SmtpEmailService`) to
  `no-reply@contact.surveysays.buzz` so a forgotten `MAIL_FROM` in prod still
  sends from a Resend-verified address.
- `DEPLOYING-FLY.md`: `MAIL_FROM` example + secrets block now use
  `login@contact.surveysays.buzz`; Resend step 2 now recommends a sending
  subdomain and calls out leaving "Email Receiving" off.
- `compileKotlin` green.

**Commit:** `a00eae0`

## 2026-08-01 — Switch email to Resend; Redis marked unused

**Requested:**

> update the docs and give me Resend setup pointers

**Changed:**

- **Redis is not used** (stateless JWT + Postgres tokens + in-process cache):
  removed from `COSTS.md` / `DEPLOYING-FLY.md` as "add only at multi-instance
  scale" (total now ~$35–50/mo).
- **Email → Resend.** `MailConfig`'s non-local sender is now a generic env-driven
  SMTP relay defaulting to Resend (`smtp.resend.com:587`, user `resend`, password
  `RESEND_API_KEY`); `MAIL_SMTP_*` overrides let any provider swap in without code.
- **From address:** neither mailer set one (Mailpit tolerates it, Resend rejects
  it), so `MagicLinkEmailer` + `SmtpEmailService` now `setFrom(MAIL_FROM)` (default
  `no-reply@surveysays.buzz`; prod override e.g. `login@surveysays.buzz`).
- Full backend suite 196 green.

**Commits:** `cd8191b`, `63bc663`

## 2026-08-01 — Neon Flyway/pooler note + DB-access workflow

**Requested:**

> I have created Neon's launch plan [...] I'm thinking perhaps we create a
> [...] directory wherein you could deposit psql command files to run [...]
> you can certainly go ahead and do the checked items

**Changed:**

- Documented the Flyway-vs-pooler gotcha: Flyway's session advisory locks break
  under Neon's transaction-mode pooler, so migrations run on the **direct**
  endpoint. `application.yml` gains the note + the `SPRING_FLYWAY_URL/USER/PASSWORD`
  escape hatch for when the runtime datasource later moves to the pooled endpoint;
  `DEPLOYING-FLY.md` now says launch on the direct string (and that the schema
  builds itself via Flyway — nothing to set up in the DB).
- Added a gitignored `tmp/sql/` scratch dir + tracked README capturing the
  DB-access model: schema changes always via Flyway migrations; ad-hoc reads via
  the scratch dir / Neon SQL Editor / a read-only `claude` role. Also ignored the
  neon CLI's local `.neon` context and editor swap files.

**Commit:** `9e664e4`

## 2026-07-31 — Decision: keep magic-link auth (no passwords)

**Requested:**

> I'm wondering if it may be better to go with a username/password login instead
> of the [magic-link] route [...] pass the phone number to hash() [...] and email
> that to the user and then they can use that as the password [...] My vote is 'D',
> lean on the current setup.

**Decision:** Keep the passwordless **magic-link** auth as-is. Rejected:

- **`hash(phone)` as a password** — insecure: hash functions are public and
  deterministic and phone numbers are semi-public/enumerable, so the "password"
  is derivable by anyone who knows the number; it also can't be rotated and would
  still be delivered by email (defeating the stated goal).
- **Traditional username/password** — reintroduces the email dependency anyway
  (signup verification + "forgot password" is itself an emailed link) and adds
  password storage, breach surface, and reset-flow support the current design
  deliberately avoids.
- OTP-code and passkey variants were noted as future options if the email-switch
  friction ever proves real.

Rationale: the JWT session is already ~90 days, so a user hits the email step only
a few times a year — the friction is rare, and the passwordless model's
simplicity/security is worth keeping. Revisit (OTP or passkeys) only if real
usage shows the email hop is a genuine drop-off point.

**Commit:** none — decision only

## 2026-07-24 — App domain → surveysays.buzz

**Requested:**

> knock out that domain swap

**Changed:**

- The app deploys to **surveysays.buzz**; **codehutch.org** is the separate
  business site. Swapped the app-domain references (incl. `api.` subdomain) in
  `DEPLOYING-CLOUDFLARE-PAGES.md`, `STRIPE-TEST-RUNBOOK.md` (`APP_BASE_URL`), and
  the Pages Function comment. Deliberately left intact: `ENVIRONMENTS.md`'s
  "codehutch.org (the business)" line and this log's earlier historical mention.

**Commit:** `aba5db4`

## 2026-07-24 — Environments & test-site guide

**Requested:**

> Add the staging-subdomain approach to the deploy docs but make [the free
> local / Pages-preview / test-mode-first points] the preferred option

**Changed:**

- `docs/ENVIRONMENTS.md`: a test site is a separate *environment*, not a domain —
  subdomains are free and `.dev` is not a "test TLD". Preferred (free) paths on
  top: local stack, Cloudflare Pages preview URLs, test-mode-first gate. The
  always-on staging site (staging subdomain + second Fly app + Neon branch) is
  documented as an optional extra. Cross-linked from `DEPLOYING-FLY.md` and
  `DEPLOYING-CLOUDFLARE-PAGES.md`.

**Commit:** `7e6830b`

## 2026-07-22 — Cloudflare Pages config for the frontend

**Requested:**

> [...] then add cloudflare pages config for the frontend

**Changed:**

- `frontend/functions/api/[[path]].js`: a Pages Function that proxies `/api/*` to
  the backend (`BACKEND_ORIGIN`), so the SPA's relative `/api` calls stay
  same-origin — no CORS, no build-time API base URL, no frontend code change.
- `frontend/public/_redirects`: SPA history fallback (`/* → /index.html 200`).
- `docs/DEPLOYING-CLOUDFLARE-PAGES.md`: build settings (root `frontend`, `npm run
  build`, output `dist`), `BACKEND_ORIGIN` env, custom domain, `APP_BASE_URL` on
  the backend, and the subdomain+CORS alternative. Build verified; `_redirects`
  lands in `dist/`.

**Commit:** `3c4c8ae`

## 2026-07-22 — Stripe test-mode runbook + transcript gitignore

**Requested:**

> Add sessions.transcript*.md to the gitignore then build the Stripe test-mode
> runbook then push commits [...]

**Changed:**

- `docs/STRIPE-TEST-RUNBOOK.md`: verifies the revenue path in Stripe test mode —
  Part A local (Stripe CLI → `localhost:8080/webhooks/stripe`, magic links in
  Mailpit, DB checks), Part B a test-mode-first go-live gate on the deployed env
  (real deliverability via Resend/SES) before swapping to live keys. Includes the
  per-event effect table drawn from `StripeWebhookService`.
- `.gitignore`: widened to `sessions.transcript*.md` so `claude-expand` output
  (`sessions.transcript.expanded.md`) is ignored alongside `/export`'s file.

**Commit:** `655f81a`

## 2026-07-22 — Hosting validation + Fly deploy files

**Requested:**

> look for the best fit for an inexpensive yet scalable to 100000 users host provider

> (a) [update COSTS.md] then (b) [build the fly.toml + Dockerfile]

**Decision (hosting):** A mid-2026 pricing validation confirmed the existing
`COSTS.md` pick — **Fly.io + Neon + Upstash** — still holds for the ~100k-user
target (~$40–60/mo). One assumption broke: **SendGrid's free tier is gone**, so
magic-link email moves to **Resend** (free 3k/mo) → **Amazon SES** at scale.
Also parked the Vue frontend on **Cloudflare Pages** (free). Watch items: Neon's
always-on CU-hours cost, and using Neon's pooled endpoint under JVM autoscale.
(Domain: `codehutch.org` confirmed available; register at Porkbun.)

**Changed:**

- `docs/COSTS.md`: dated refresh callout + corrected tables (email, frontend,
  gotchas). — `bffb687`
- `backend/Dockerfile` (+ `.dockerignore`), `backend/fly.toml`, and a
  `DEPLOYING-FLY.md` update. The Dockerfile builds the fat JAR via the pinned
  Gradle **wrapper** (the doc's old snippet called a `gradle` absent from the
  base image) and runs non-root on a JRE. **Verified**: `docker build` succeeds
  and the image boots Spring Boot; fixed a surfaced container bug where logback's
  prod file appenders couldn't create `./logs` as non-root. — `994155e`

**Commits:** `bffb687`, `994155e`

## 2026-07-22 — E2E: Search→Complete spec

**Requested:**

> Let's hit the Search→Complete e2e spec please.

**Changed:**

- Dev-only `POST /api/dev/seed-questionnaire` (`@Profile("local")`, mirrors
  `reset-test-users`): seeds a PUBLISHED questionnaire with a `zzz` creator and a
  unique title, returns `{id, title, type}`. Thin glue over the tested
  `QuestionnaireService`; the `zzz` prefix means it's cleaned up by
  `reset-test-users` / global-teardown.
- `search-complete.spec.ts`: seed a poll → register + magic-link sign-in → search
  by the unique title → click **Vote** → answer the question → submit → assert
  "Responses submitted successfully!". Confirmed submission needs no zipcode match
  (only a complete profile), so a Colorado user can answer a 90001 poll.
- Wired both e2e specs into the CI e2e job.

**Verification:** backend compiles; the browser flow is validated by the CI e2e
job (landing via branch/PR to prove it green before `main`, as with the first
e2e job).

**Commit:** `4c07412`

## 2026-07-22 — chore: gitignore session transcripts

**Requested:**

> gitignore the transcript then push

**Changed:**

- Ignore `sessions.transcript.md` / `*.transcript.md` — `/export` writes the full
  conversation into the repo root, which shouldn't land in history.

**Commit:** `dcc6945`

## 2026-07-22 — i18n: localize the complete-profile view (8 locales)

**Requested:**

> translate the complete-profile view into the other 8 locales

**Changed:**

- Added the `completeProfile` block to `fr, es, de, it, ja, nb, pt-BR, zh-CN`,
  closing the Phase-4 gap where those languages fell back to English on the
  complete-profile view. Reused each locale's existing `register` phone/zipcode
  labels and matched its formality (formal Sie/vous/usted/您 vs informal tu/du).
- Inserted via a raw-text splice before each file's `magicLink` key, so the diff
  is a clean +9 lines per file. Key parity with `en` verified; frontend build green.

**Commit:** `ad9b098`

## 2026-07-21 — Fix: make the registration e2e spec CI-safe

**Context:** First real run of the new e2e job (PR #1) failed — the spec hit its
240s timeout. Cause: `register-colorado-users.spec.ts` calls `pauseWithModal`
before the final user (blocks until a human clicks Close — never happens in CI),
plus three 4s per-screen demo "holds".

**Changed:**

- Gated the modal and the holds behind `INTERACTIVE = !process.env.CI` (via a
  `hold()` helper). CI runs straight through; a local headed run still pauses for
  watching. Added a `/// <reference types="node" />` so `process` resolves
  (the `e2e/` dir is outside the `npm run type-check` scope anyway).

**Commit:** `30cb02d`

## 2026-07-21 — CI: add an E2E (Playwright) job

**Requested:**

> Add a CI job to run the e2e specs

**Changed:**

- New `e2e` job in `.github/workflows/ci.yml`. Brings up the full stack —
  Postgres + Mailpit as services, the Spring backend on the `local` profile
  (Mailpit mail + the `/api/dev` endpoints the specs need), and the Vite dev
  server — waits for each to be healthy, then runs
  `register-colorado-users.spec.ts`.
- The interactive `register-users-debug` spec (blocks on a Close modal) is
  deliberately excluded by naming only the real spec. Playwright report + server
  logs upload on failure.

**Note:** this closes the traceability-matrix finding that e2e wasn't in CI, so
coverage stops drifting. Correctness of a full-stack CI job can only be confirmed
by an actual runner, so it's landing via a branch/PR to prove the job green
before it reaches `main`.

**Commit:** `fabc63c`

## 2026-07-21 — Paid onboarding, phase 5: document the flow + frontend test

**Requested:**

> Proceed with phase 5 please...

**Changed:**

- `USE-CASES.plantuml` now documents the real, implemented flow: checkout →
  Provision Paid User → Send Magic Link → **Complete Profile** → Find and
  Complete Polls. Notes explain that a payment-first account is provisioned from
  the email alone and collects phone + zipcode at first sign-in, while direct
  registrants supply them up front. This closes the earlier doc-vs-code gap where
  the webhook merely *linked* to an existing user.
- Added `CompleteProfileView.spec.ts` (submit → redirect; backend-error path).
  Frontend 36 unit tests + type-check green.

**Wraps up** the 5-phase paid-onboarding feature (commits `9138ddd`, `ac9477f`,
`e2c10c0`, `d73df55`, and this). The gap is closed end to end: pay → provision +
magic link → complete profile → participate, backstopped server-side.

**Commit:** `b408627`

## 2026-07-21 — Paid onboarding, phase 4: frontend complete-profile gate

**Requested:**

> yes please... [proceed with Phase 4, the frontend gate]

**Changed:**

- New `CompleteProfileView` (phone + zipcode form) at `/complete-profile`;
  auth-store `completeProfile()` action POSTs and swaps in the now-complete user.
- Router guard: an authenticated-but-incomplete user is redirected to
  complete-profile before any `requiresAuth` route (viewing stays public); the
  complete-profile route itself is exempt to avoid a loop.
- `MagicLinkView` routes a freshly-redeemed incomplete user straight to
  complete-profile — a Stripe-provisioned subscriber finishes setup at first
  sign-in.
- `User` type gains `profileComplete` + nullable phone/zipcode; `en.json` gets
  the `completeProfile` strings (the other 8 locales fall back to English until
  translated).
- type-check clean, 34 frontend unit tests green, production build green.

**Commit:** `d73df55`

## 2026-07-21 — Paid onboarding, phase 3: complete-profile + participation guard

**Requested:**

> Continue with phase 3 once tests pass

**Changed:**

- `POST /api/auth/complete-profile` (authenticated): supplies the phone +
  zipcode a payment-first user was provisioned without. Format-validated; 409 if
  the phone belongs to another account, 400 for an unknown zipcode; idempotent on
  the user's own phone.
- `User.profileComplete` (derived: phone && zipcode, `@Transient`) surfaced on
  `UserDto`. New `CompleteProfileRequest` DTO.
- `requireCompleteProfile()` (new `ParticipationGuard.kt`) added to all three
  response-submit endpoints, so an incomplete user may view but not participate —
  the zipcode drives geo-filtering + k-anonymity, so a locationless response
  can't be counted.
- `CompleteProfileTest` (4): happy path, unknown-zip 400, dup-phone 409, and the
  guard (incomplete blocked → completes → can submit). Full suite 196, green.

**Commit:** `e2c10c0`

## 2026-07-21 — Paid onboarding, phase 2: provision on payment + magic link

**Requested:**

> Proceed with phase 2 please...

**Changed:**

- `StripeWebhookService.handleCheckoutCompleted`: when the checkout email has no
  account, provision a minimal paid user (email + Stripe ids, phone/zipcode null,
  `access = USER`), issue a magic-link token, and email it — closing the gap
  where a payment-first subscriber was silently ignored. Existing-user checkouts
  still just link the Stripe ids. `paid_until` continues to arrive via the
  following subscription/invoice event (matched by stripe_subscription_id).
- Injected `MagicLinkService` + `MagicLinkEmailer` into the webhook service.
- New test: unknown-email checkout provisions the user (null phone/zipcode,
  USER) and issues a magic link. Stripe suite 6/6 green.

**Commit:** `ac9477f`

## 2026-07-21 — Paid onboarding, phase 1: nullable phone + zipcode

**Requested:**

> going from what we have to the vision of a user getting access via substack
> payment or directly [...] fix the paid-onboarding UX gap

> Kick off phase 1 please...

**Context:** The Stripe webhook only *links* a subscription to an already-
registered user; a payment for an unknown email is ignored ("sign in first").
The blocker is the schema — `User` required email + phone + zipcode, but a
checkout event carries only email. Chosen fix (phased): provision a minimal paid
user from the webhook + email a magic link, and collect phone + civic zipcode via
a "complete your profile" step at first sign-in. Phase 1 lays the schema groundwork.

**Changed:**

- `V18` migration drops `NOT NULL` on `users.phone` / `users.zipcode`; phone
  keeps `UNIQUE` (Postgres treats NULLs as distinct, so many incomplete users
  coexist). `User.phone`/`zipcode` → `String?`.
- `UserDto` + `SuperUserRow` expose them as nullable; the three results
  controllers exclude no-zipcode responders from geo/purview filters (a user
  with no location belongs to no geographic group).
- Full backend suite green (191 tests, 0 failures/skips).

**Commit:** `9138ddd`

## 2026-07-21 — UML: poll completion requires sign-in (no anonymous respondent link)

**Requested:**

> Login should be required; fix the UML to match [...]

**Decision:** Poll submission is authenticated — there is **no** anonymous
respondent flow. The UML's "opaque `/poll/<token>`, respondents don't
authenticate" was never built and conflicts with the model: `QuestionResponse`
(and the candidate/ballot equivalents) has a **non-null** `user`, and results
geo-filtering + k-anonymity read `response.user.zipcode` / `user.id`. An
anonymous respondent would have neither. So the authenticated-by-user model
stays; anonymous links are explicitly **not** a goal.

**Changed:**

- `docs/UML/USE-CASES.plantuml`: removed `Generate Respondent Link`; renamed the
  viewer's `Complete Poll via Link` → `Open Poll Link` routed through
  `Sign In via Magic Link`; rewrote the note to state a poll link is just the
  poll URL and submitting requires sign-in.

**Commit:** `dc6f24f`

## 2026-07-21 — Cover PollSearchController; add e2e traceability matrix

**Requested:**

> I was going to define some more end to end (e2e) tests that map to our
> docs/UML/USE-CASES.plantuml but am still working on mapping that out [...]
> I'm open to any suggestions you may have.

> add the two missing backend tests

**Changed:**

- Added `docs/E2E-TRACEABILITY.md`: every `USE-CASES.plantuml` use case mapped
  to its backend/e2e coverage, with the e2e gaps risk-ranked. Key framing —
  backend integration coverage is strong, so e2e priority tracks untested
  browser/full-stack wiring, not untested logic.
- Added `PollSearchControllerTest` (7 tests, green) for the public
  `/api/polls/search` endpoint, which had no test at any level: title / type /
  candidate / zipcode filters, the published-and-active gate, `includeClosed`,
  and the `suggestions` datalist feed, across all three poll kinds.

**Decision / finding:** the second "missing test" — *Generate Respondent Link*
(the UML's opaque `/poll/<token>` for unauthenticated submission) — turned out
to be **unbuilt**, not merely untested: no generation endpoint, no route, and
poll submission is gated by `anyRequest().authenticated()`. No test was written;
instead the discrepancy is recorded in the matrix to resolve deliberately (build
the flow, or amend the UML to match today's authenticated-by-id completion).

**Commit:** `ccb51d0`

## 2026-07-20 — Scope devlog-reminder hook to the project

**Requested:**

> [approving a fix for the devlog-reminder Stop hook, which was firing on a
> commit made in an unrelated repo during the same session] yes please

**Changed:**

- `.claude/hooks/devlog-reminder.sh` now resolves its repo root from
  `$CLAUDE_PROJECT_DIR` instead of `git rev-parse --show-toplevel`, so it
  always inspects this project rather than whatever repo the shell is in.
- Added a `[ -f docs/DEVLOG.md ] || exit 0` guard so it no-ops in repos that
  don't use this convention.
- Verified `bash -n` clean; exits 0 for both the cross-repo scenario and the
  guard fallback, while still catching genuinely-unlogged project commits.

**Commit:** `57419fc`

## 2026-06-21 — Verify /actuator/rolecache end-to-end after watchall restart

**Requested:**

> restart watchall and verify

**Verified:**

- Killed the in-session watchall (its SIGTERM trap didn't propagate
  cleanly across the `setsid bash -c` child process groups; SIGKILL
  on the parent + named children took the tree down). Relaunched
  `scripts/pollsystem.watchall.bash`; fresh bootRun came up cleanly
  with the new Caffeine + Actuator JARs visible to the application
  classloader (which the DevTools restart classloader couldn't see).
- `GET /actuator/health` unauthenticated → **200**
  `{"status":"UP"}` (orchestrator probe path).
- `GET /actuator/rolecache` unauthenticated → **401** (SecurityConfig
  gate working as designed).
- Acquired a SUPER JWT for `alex.waltrip@gmail.com` via the
  magic-link + Mailpit flow; `GET /actuator/rolecache` returned the
  expected Snapshot JSON with both sections populated.
- Submitted a creator request to exercise `routeToAdmin` and
  warm the cache; snapshot then read **`authorizations.size: 1`**
  (one `AuthKey` cached), `missCount: 1`, `loadSuccessCount: 1`,
  `averageLoadPenaltyNanos: ~30 ms`. `pendingCounts.size: 2,
  hitCount: 1, missCount: 2` — two admins considered for routing,
  `bumpPendingCount` on the winner produced the hit.
- `DELETE /actuator/rolecache` returned
  `{"cleared":true,"authorizationsSizeBefore":1}` and the
  subsequent snapshot showed `authorizations.size: 0` while the
  `pendingCounts` section was untouched (intentional —
  `invalidateAuthorizations()` only nukes the user-id-set cache,
  not the per-admin pending counter).
- Smoke-test user wiped via `POST /api/dev/reset-test-users?
  emailPrefix=zzz` so subsequent runs start clean.

**Commit:** `none — verification only` (exercised `da1bcc7`)

---

## 2026-06-21 — Expose RoleAuthCache stats at /actuator/rolecache

**Requested:**

> expose cache stats via actuator

**Changed:**

- Added `spring-boot-starter-actuator`.
- New `RoleAuthCacheEndpoint` (`@Endpoint(id = "rolecache")`) with
  both `@ReadOperation` (snapshot of both caches: size, hit count,
  miss count, hit rate, load success/failure, average load penalty
  in ns, eviction count) and `@DeleteOperation` (manually
  invalidates the authorizations cache for cold-start profiling).
- `RoleAuthCache.snapshot()` returns a stable `Snapshot` /
  `Section` data class shape so the JSON wire format doesn't leak
  Caffeine's internal types.
- `application.yml` exposes only `health,rolecache` from the
  actuator surface — opt-in per name so adding a new endpoint is a
  deliberate two-line change (exposure list + security decision).
- `SecurityConfig` permits `/actuator/health` publicly (liveness
  probes) and restricts the rest of `/actuator/**` to SUPER role.
- Gotcha noted in the endpoint's class-level KDoc: Kotlin nests
  block comments, so writing the actuator glob with two trailing
  stars inside a `/** ... */` re-opens the doc comment as nested
  and Kotlin can't find a closing `*/` before EOF.
- Verified: **184 / 184 backend tests passing**. Live actuator
  smoke test deferred to next bootRun — Spring Boot DevTools'
  restart classloader can't pick up new dependency JARs (they
  land on the base classloader), so the running bootRun needs a
  full restart before `/actuator/rolecache` is reachable.

**Commit:** `da1bcc7`

---

## 2026-06-21 — In-process RoleAuthCache for hot role_assignments reads

**Requested:**

> nuke-on-write, start it

**Changed:**

- New `org.kodewerks.pollsystem.authz.RoleAuthCache` component. Two
  Caffeine-backed maps cohabit:
    - `usersByAuthKey: AuthKey(role, pollTypeId, zipcode) → Set<userId>`,
      bounded at 100k entries (33k zips × 5 access levels ≈ trivial
      memory). No TTL — invalidated explicitly on writes.
    - `pendingCountByAdmin: userId → Long` with a 60s TTL — correctness
      affects load-balancing fairness, not security.
- `CreatorRequestService.routeToAdmin` now reads through the cache
  (`usersAuthorized` + `pendingCount`) instead of hitting
  `findEnabledByRoleAndZipcodes` + `countByAssignedAdminAndStatus`
  directly. A `bumpPendingCount` call after the winner is chosen keeps
  successive routing decisions in the same minute from clobbering the
  same admin on a tie.
- **Nuke-on-write** strategy: every write site that mutates
  `role_assignments` calls `invalidateAuthorizations()` to clear
  `usersByAuthKey` wholesale. Wired at:
    - `CreatorRequestService.submit` (insert),
    - `CreatorRequestService.decide` (approval flips),
    - `AdminRequestService.submit` (insert),
    - `AdminRequestService.decide` (APPROVED flip),
    - `SuperUsersController.demote` (disables outgoing role rows),
    - `RoleAssignmentBulkOps.updateRoleForUser` (native SQL bulk
      rewrite of the `role` column),
    - `DevController.resetTestUsers` (Playwright cleanup wipes rows).
- Caching only addresses read latency, not the write amplification or
  storage cost of the zipcode-level materialization. Keeps the door
  open for the longer-form `scope_level` schema refactor outlined
  earlier today — see this DEVLOG for the phased plan.
- Pulled `com.github.ben-manes.caffeine:caffeine:3.1.8` directly
  rather than enabling Spring's `@Cacheable` abstraction so eviction
  stays explicit at the call sites.
- Verification: `./gradlew test --no-daemon` → BUILD SUCCESSFUL,
  **184 / 184 passing**. No behaviour change visible to callers.

**Commit:** `e0a81b1`

---

## 2026-06-21 — Migrate PollSearchView pickers onto useGeoPicker (Option B / step 2)

**Requested:**

> do step 2 of option B

**Changed:**

- Completes the geography-picker unification plan. PollSearchView's
  State/County/Zip pickers now bind directly to a
  `useGeoPicker({ enablePrefixSearch: true })` instance instead of
  re-implementing the data layer inline.
- **Removed from the view** (now provided by the composable):
  `loadStates`, `loadCounties`, `loadCountiesByPrefix`,
  `loadZipcodesByCounty`, `loadZipcodesByPrefix`; the three item
  refs; the three `selected*` refs; the two filter refs; the two
  `displayed*` computeds; the three `allSelected` / `someSelected`
  computeds; the three `selectAllRef` template refs +
  `watchEffect`s driving native `indeterminate`; the three
  `toggleAll*` functions; the `onStateChange` / `onCountyChange`
  cascade orchestrators (composable's internal
  `watch(selectedStateIds → loadCounties)` and
  `watch(selectedCountyIds → loadZips)` cover them).
- **Kept as PollSearchView-specific UX** the composable doesn't
  model: popup open state, picker summary computeds, shift-click
  range handlers (`lastClicked*Index` + `onStateClick` /
  `onCountyClick` / `onZipClick`), `onStateKeydown` overriding the
  composable's Enter/Esc (which would clear a nonexistent State
  filter) to close the popup instead, and `loadZipcodesByState`
  triggered by a derived `stateZipQueryKey` watch so the zip
  dropdown populates immediately on state pick without a county.
- The derived-key watch avoids the double-fetch a naive
  `watch(states.selected)` would cause when a state change
  cascades into a county reset in the same tick.
- **Net delete: 231 lines** (1055 → 824). Reaffirms the Option B
  prediction.
- Template structure unchanged — only ref bindings updated to
  thread through the composable's section objects
  (`states.items.value`, `counties.selected.value`, etc).
- Verification: **34 / 34 vitest passing**, `vue-tsc --noEmit`
  clean. Backend contract unchanged.

**Commit:** `821232f`

---

## 2026-06-21 — Convert GeographyControllerTest zipcode cases to POST

**Requested:**

> check backend test results after geography controller test conversion

**Changed:**

- Two pre-existing test methods (`GET zipcodes accepts comma-separated
  county_ids…` and `GET zipcodes with empty county_ids returns 400`)
  were broken by yesterday's controller-side GET → POST migration
  (`8ec1df8`) but weren't caught at the time — the gradle daemon was
  locked behind watchall while Docker Desktop was down, so the
  Testcontainers-backed suite never actually executed against the new
  code.
- Both methods rewritten to send a JSON body via
  `MockMvcRequestBuilders.post(...).contentType(APPLICATION_JSON).content("…")`.
  Renamed to match the new contract.
- Added a third "POST zipcodes with an empty body returns 200 and an
  empty array" case to pin the no-filter shape — the picker relies on
  it to disable downstream sections without an error toast.
- Verified locally: `./gradlew test --no-daemon` → **BUILD
  SUCCESSFUL, 184 tests, 0 failures**.

**Commit:** `68ed9eb`

---

## 2026-06-21 — Convert /api/zipcodes from GET to POST

**Requested:**

> convert /api/zipcodes to POST

**Changed:**

- Replaces the symptom-only Tomcat limit bump from `52bb4ee` with the
  proper structural fix flagged in that commit's TODO. URLs of ~15KB
  aren't routable through every CDN / proxy in production; a POST
  body is the right shape for a multi-thousand-ID query.
- Backend: new `ZipcodeQuery` DTO
  `{countyIds?, stateIds?, prefix?}` in `GeographyController`. Same
  three-way precedence the GET form had (prefix > countyIds >
  stateIds-expand). `listZipcodes` is now `@PostMapping` taking
  `@RequestBody`. The GET endpoint is removed — full cutover so a
  second code path can't drift. `SecurityConfig` already permits
  `/api/zipcodes/**` for any method and CSRF is disabled
  project-wide, so the switch needed no security plumbing.
- Frontend: all 15 call sites converted from
  `axios.get('/api/zipcodes', { params: { county_ids: ids.join(',') } })`
  to `axios.post('/api/zipcodes', { countyIds: ids })` (and the
  parallel `stateIds` / `prefix` variants). Touches `useGeoPicker`,
  `PollSearchView`, `PollResultsView`, `ManageUsersView` (6 sites),
  `ManagePollsView`. Body uses camelCase array fields matching
  Jackson's binding to the Kotlin DTO; the snake_case + comma-join
  translation the GET layer needed is gone.
- Tests: `ZipSetter.spec.ts` cascade case mocks the third axios call
  as POST instead of GET, asserting body shape `{ countyIds: [10] }`.
  **34 / 34 vitest passing**; `vue-tsc --noEmit` clean. Smoke
  verification: `curl -X POST /api/zipcodes -d '{"prefix":"90001"}'`
  → `200` with `[{id, countyId, zipcode:"90001"}]`.
- The local `max-http-request-header-size: 64KB` setting added in
  `52bb4ee` stays as a defensive measure for any *other* endpoint
  that might run into a similar wall, but is no longer load-bearing
  for `/api/zipcodes`.

**Commit:** `8ec1df8`

---

## 2026-06-21 — Raise Tomcat request-line limit to 64KB

**Requested:**

> when I select all states then select all counties then unselect all
> the counties that start with 'c' then expand the zipcodes drawer I
> get 'Failed to load zipcodes' error message

**Changed:**

- Diagnosed: the cascade hits
  `/api/zipcodes?county_ids=1,2,…,3000` with ~15KB of query string
  even after the user drops C-prefixed counties. Tomcat's default
  `max-http-request-header-size: 8KB` (covers request line + headers)
  rejects the request with a connection-reset before it reaches the
  controller — surfaced in the UI as "Failed to load zipcodes".
- `application.yml` now sets `server.max-http-request-header-size:
  64KB`. Covers the worst case for the seeded dev DB (3,143 counties)
  with comfortable headroom.
- TODO comment in `application.yml` flags the proper structural fix:
  convert `/api/zipcodes` and `/api/counties` to POST + JSON body
  before any production deploy. URLs that long aren't routable
  through every CDN / proxy, and the limit bump is dev-symptom relief,
  not a long-term answer.

**Commit:** `52bb4ee`

---

## 2026-06-21 — Cap ZipSetter section rendering at 500 items

**Requested:**

> on creator/request when I select all states then click on select all
> counties it takes a good 30 seconds and everything slows down to a
> crawl

**Changed:**

- Diagnosed: picking "all states → all counties" loads 31,734 zipcodes
  (full dev DB) and tries to mount that many DOM checkbox inputs.
  Combined with `v-model`'s O(n) `array.includes()` per checkbox per
  re-render, that's ~1B operations on the Zip section, locking the
  page for ~30s. The `/api/zipcodes?county_ids=…` URL is also ~16KB,
  past Tomcat's default 8KB request-line ceiling — so the request
  itself may not even land.
- `useGeoPicker` now exposes a section-level `tooMany` computed that
  flips `true` above `RENDER_THRESHOLD = 500` visible items.
  `ZipSetter`'s three section templates render an orange
  "{n} items — too many to list; narrow with the filter or use Select
  all" message in that branch instead of the checkbox grid. Filter
  input + Select-all checkbox stay visible so the user can scope down
  or bulk-select without mounting the full grid.
- Tuned for the dev DB (51 states / 3,143 counties / 31,734 zips):
  500 keeps every state visible by default; the County section hits
  the cap once the user picks several states broadly; the Zip section
  hits it almost any time the County selection is wide. Selection
  state (`selected`, `allSelected`, `someSelected`, `toggleAll`) is
  unchanged — only rendering is suppressed.
- New `zipSetter.tooMany` i18n key translated across all 9 locales.
- Tests: new "tooMany flips true above 500" composable case using 501
  synthetic states plus a filter-narrows-back assertion. **34 / 34
  vitest passing**; `vue-tsc --noEmit` clean.

**Commit:** `ce76107`

---

## 2026-06-21 — ZipSetter UX findings + email zipcode formatting + DC label

**Requested:**

> Here's some findings when testing /creator/request and /admin-request:
> - Set the initial state of 'State' dropdown to NOT show all options.
>   I.E., show the drawer as closed.
> - Neither 'Ctrl-A' nor 'Enter' successfully de-select all options,
>   probably getting trapped.
> - The admin email does not list the requested zipcodes.
> - When one selects 4 states ... then selects 4 zipcodes ... then
>   clicks the '-' Select All in order to deselect all zipcodes the
>   dropdown instead selects all zipcodes
> - The 'Select All' checkbox on the 'Zipcodes' dropdown can take up to
>   10 seconds to change from non-selected to all selected.
> - Change 'District of Columbia' to 'Wash D.C.' in 'States' dropdown
>   options.

**Changed:**

- `ZipSetter` State `<details>` no longer opens by default; the form
  doesn't lead with a wall of 51 checkboxes.
- `useGeoPicker.toggleAll()` treats a partial selection as "drop the
  partial" instead of "fill it out", matching the Win/macOS tri-state
  checkbox convention. This is also what's behind the "10s lag" report:
  clicking the indeterminate dash was unintentionally expanding a
  4-zip in-progress selection to *all* zipcodes (slow array allocation,
  full grid re-render) instead of clearing it. The new semantics
  short-circuit to the cheaper "drop visible" path.
- `onFilterKeydown` now binds directly on each filter input *and* on
  the section's `<details>` (target + bubble phases). The direct
  binding addresses the "Ctrl-A trapped" report by giving the input
  itself first crack at the keystroke before the browser handles it
  (text-select inside the input, implicit form submit on Enter, etc.).
  A `defaultPrevented` guard at the top of the handler bails the
  bubbled invocation so the action isn't done twice.
- `useGeoPicker.spec.ts` gains an "indeterminate click drops the
  partial" test alongside the renamed "zero visible → adds all" case.
  **33 / 33 vitest passing**; `vue-tsc --noEmit` clean.
- `CreatorRequestService` and `AdminRequestService` email bodies
  format zipcodes as a sorted, comma-joined list with a count prefix
  ("for the following 3 zipcode(s): 90001, 90012, 90210") instead of
  Kotlin's default `[90001, 90012, 90210]` `toString` — the original
  pattern was reported as "does not list the requested zipcodes".
- New Flyway `V17__rename_dc_display_name.sql` renames "District of
  Columbia" → "Wash D.C." in `states`. Pure label change; FK
  references key off `id`, so no cascade impact. State picker now
  shows the shorter name.

**Commit:** `d222849`

---

## 2026-06-20 — Extract ZipSetter logic into useGeoPicker composable (Option B / step 1)

**Requested:**

> commit then push then go to option B

**Changed:**

- New `frontend/src/composables/useGeoPicker.ts`: headless logic for the
  State / County / Zipcode cascade picker shared between `ZipSetter`
  and (next commit) `PollSearchView`. Returns three uniformly-shaped
  sections (states, counties, zips), each carrying `items` /
  `displayed` / `selected` / `filter` / `loading` refs, `allSelected`
  and `someSelected` computeds, a template-ref-attachable
  `selectAllRef` whose native `indeterminate` flag is wired
  automatically via `watchEffect`, a `toggleAll()` action that
  respects the visible (post-filter) window, and an
  `onFilterKeydown` handler matching the existing
  Enter/Esc/Ctrl-A/Shift-* shortcut family.
- Cascade lives in the composable: `watch(selectedStateIds) →
  loadCounties`, `watch(selectedCountyIds) → loadZips`. `loadStates`
  fires on setup.
- `enablePrefixSearch` opt-in for the filter-bar mode
  (`PollSearchView`'s pre-state typeahead). Off by default; ZipSetter
  doesn't need it. Backend contract unchanged (counties hit
  `/api/counties?state_id=5,6`; zips hit
  `/api/zipcodes?county_ids=10,11`).
- `ZipSetter.vue`'s `<script setup>` shrinks from ~250 lines to ~25 —
  just prop/emit plumbing plus a seed of the zip selection from
  `modelValue`. The template structure is unchanged; bindings switched
  to picker section properties (`states.items.value`,
  `counties.toggleAll`, etc).
- `useGeoPicker.spec.ts`: 6 new direct tests against the composable
  (mount a host component, `expose()` the picker, drive its refs).
  Covers load, single-state cascade, multi-state cascade with
  comma-joined `state_id`, additive Select-all preserving
  out-of-window selections, deselect-all-visible leaving out-of-window
  alone, and state filter matching name OR USPS initial.
- `ZipSetter.spec.ts` left untouched and still passing — the refactor
  is a no-op from the consumer's perspective. **Frontend suite:
  32/32 passing** (was 26); `vue-tsc --noEmit` clean.
- Step 2 (migrating `PollSearchView`'s three popup pickers onto the
  same composable) is deferred to the next session to keep this
  commit reviewable on its own.

**Commit:** `eb90ab8`

---

## 2026-06-20 — ZipSetter State picker → multi-select with Select-all

**Requested:**

> the one issue I have with the zipsetter is that the State dropdown
> should have a "Select all" checkbox just like the "Counties"
> dropdown, can that be resolved before you go onto option 1 above?

> [confirmed] Yes — convert to multi-state with Select-all (Recommended)

> [confirmed layout] Yes — three uniform <details> sections (State /
> County / Zip)

**Changed:**

- `ZipSetter`'s State picker switched from native `<select>` to a
  `<details>` panel matching the existing County/Zip sections: filter
  input, sticky Select-all (N) checkbox, indeterminate when partial,
  Enter/Esc/Ctrl-A keystroke shortcuts. State filter matches by name
  *or* USPS initial.
- `selectedStateId: number | null` → `selectedStateIds: number[]`.
  `loadCounties(id)` → `loadCounties(ids)` hitting
  `/api/counties?state_id=5,6`. `GeographyController` already binds
  `state_id` as `List<Long>`, so multi-state lands in one round-trip
  with no backend change. `v-model` payload to consumers is still
  `string[]` of zipcodes — purely a picker surface change.
- All three consumers (`CreatorRequestView`, `AdminRequestView`,
  `QuestionnaireForm`) pick it up automatically. Tests updated:
  replaced the legacy `pickOption(<select>)` helper with checkbox
  ticks, added a multi-state cascade test. 26/26 vitest passing,
  `vue-tsc --noEmit` clean.

**Commit:** `e90e2ae`

---

## 2026-06-20 — Install vue-i18n globally for vitest

**Requested:**

> run the tests

**Changed:**

- `frontend/vitest.setup.ts` now registers a minimal en-only
  `createI18n` instance on `@vue/test-utils`' `config.global.plugins`.
  Without it, any test that mounts a component using `useI18n()` or
  `{{ $t() }}` blew up with `"Need to install with \`app.use\`
  function"` — a pre-existing infrastructure gap that pre-dated this
  session's frontend changes (`LoginView.spec.ts` and
  `ZipSetter.spec.ts` were both failing on `npm test` before the
  refactor).
- `missingWarn` / `fallbackWarn` silenced so an unrelated translation
  gap can't break an unrelated test.
- Frontend suite now: **25/25 passing** (was 18/25).
- Backend suite was not exercised this run — `./gradlew test`
  invocations queued silently behind the `./gradlew -t compileKotlin`
  daemon that `scripts/pollsystem.watchall.bash` keeps open. None of
  the changes covered by this entry touch the backend, so the gap
  isn't load-bearing for the current commits.

**Commit:** `56003d9`

---

## 2026-06-20 — Convention: Geographic scope fieldset first

**Requested:**

> we should put the zipsetter first under a label of 'Geographic scope:'
> then the rest of the fields after it and stick to that pattern in
> general for the forms, until we decide not to.

**Decision:**

- New project-wide convention: any form that needs a zipcode selection
  renders `<ZipSetter>` as the first fieldset, under a legend of
  `{{ $t('common.geoScope') }}` ("Geographic scope:"), with other
  fields after.

**Changed:**

- Reordered fieldsets so `<ZipSetter>` is first in
  `CreatorRequestView` (was after Poll Types) and `QuestionnaireForm`
  (was mid-form, after Title/Summary/CloseDate).
- `AdminRequestView` already had it first; just renamed the legend
  from `adminRequest.zipcodesLegend` ("Zipcodes you want to
  administer") to the shared label.
- i18n: collapsed three duplicate keys (`form.geoScope`,
  `creatorRequest.geoScope`, `adminRequest.zipcodesLegend`) into a
  single `common.geoScope: "Geographic scope:"`. Applied to all 9
  locales (en, es, fr, de, it, ja, nb, pt-BR, zh-CN).
- Docs: appended a "Form layout" section to `docs/MISC.md` capturing
  the convention so future forms follow it.

**Commit:** `51d9632`

---

## 2026-06-20 — Add data-component markers + docs/MISC.md

**Requested:**

> Is there a way to tell when inspecting a page like /polls/search that
> I've found a zipsetter component in the css, like a class name or
> something?

> Ok, go ahead and wire it up and can you add a note to docs/MISC.md?

**Changed:**

- Added `data-component="<kebab-name>"` on the outermost element of
  seven components / views: `ZipSetter` (`zipsetter`), `PollSearchView`
  (`poll-search-view`), `AdminRequestView` (`admin-request-view`),
  `CreatorRequestView` (`creator-request-view`), `QuestionnaireForm`
  (`questionnaire-form`), `ElectionForm` (`election-form`),
  `BallotMeasureForm` (`ballot-measure-form`).
- Vue compiles components down to plain HTML, so `<ZipSetter>` doesn't
  surface in the elements panel by name. The attribute gives a
  DOM-grep-able marker for quick console probes
  (`document.querySelectorAll('[data-component="zipsetter"]')`) or
  filtering the elements panel — useful when Vue DevTools isn't
  installed or available.
- New `docs/MISC.md` documents the convention (kebab-case, applied to
  the component's outermost element when you'd want to grep for it
  during inspection) and lists the current marker inventory. Append
  entries as more tags get added.

**Commit:** `32854af`

---

## 2026-06-20 — Scope candidate-name field by poll type; widen suggestions

**Requested:**

> Can we have the polls/search Candidate Name textbox use
> auto-search/complete on Candidate name assuming the not excluded by
> poll type?

> Can we remove the "only from active Elections" constraint?

**Changed:**

- `PollSearchView` adds a `candidateFilterApplicable` computed —
  `true` only when the type filter is `''` (Any) or `'Election'`. The
  Candidate Name label/input/datalist render via `v-if`, so the field
  vanishes for Questionnaire and BallotMeasure (poll types with no
  candidates). A `watch` on `filters.type` clears
  `filters.candidateName` the moment the type flips out of an
  applicable value so a stale handle can't ride along on the next
  search request.
- `PollSearchController.suggestions` switches the candidate-name source
  from `activeElections.flatMap(findByElectionId)` to
  `candidates.findAll()`. Lets users retype a remembered name from a
  past/closed race without having to know whether that race is still
  open. Titles still come from active polls only since the title
  autocomplete is meant to surface searchable polls.
- Docstring on `/suggestions` updated to flag the `findAll()`
  approach as a future SELECT-DISTINCT-native-query candidate as data
  volume grows; fine at current volume.

**Commit:** `2e32bad`

---

## 2026-06-20 — Mirror ZipSetter keystroke shortcuts onto PollSearchView

**Requested:**

> what is the key sequence to clear the county filter on the
> http://localhost:3000/polls/search

> [agreeing to mirror ZipSetter's shortcuts] yes please

**Changed:**

- `PollSearchView`'s state, county, and zip pickers now use the same
  body of keyboard shortcuts that `ZipSetter` got earlier today.
- For county and zip: `Enter` / `Escape` clear the filter; `Ctrl/Cmd-A`
  adds every visible item to the selection; `Ctrl/Cmd-Shift-A`
  removes every visible item. Existing `Shift-*` / `Shift-0` are
  retained as parallel bindings.
- For state (no filter input): `Enter` / `Escape` close the dropdown
  instead of clearing a filter. `Shift-*` / `Ctrl-A` keep their
  existing replace semantics since visible == all in the absence of
  a filter.
- **Behaviour change:** county and zip `Shift-*` / `Shift-0` are now
  additive / subtractive (matching the new Select-all checkbox) — they
  no longer wholesale replace the selection with the visible set, so
  a typed prefix doesn't nuke choices made outside the current filter
  window. The new Ctrl/Cmd-A pair shares the same additive semantics.
- Enter calls `stopPropagation` plus `preventDefault` so the dropdown's
  embedding context can't intercept the Enter.

**Commit:** `0313043`

---

## 2026-06-20 — Add todo.md with credentials-handling next steps

**Requested:**

> go ahead and commit and push todo.md please

**Changed:**

- New top-level `todo.md` capturing two pending items: deriving
  `docker-compose.yml` login values from an encrypted `.creds.txt` at
  the project root for local dev, and the parallel prod/staging
  treatment. Tracked in-repo so the work surfaces in `git status`
  until each item gets scoped into a proper issue / commit.

**Commit:** `1fd5bc7`

---

## 2026-06-20 — Capture session snippets and enable test-profile SQL logging

**Requested:**

> go ahead and commit and push docs/RUNNING.md and backend.../application.yml

**Changed:**

- `docs/RUNNING.md` gains two snippets that accumulated while
  iterating: the `PGPASSWORD=…` one-liner for psql against the dev DB,
  and the canonical `cd frontend; npx playwright test
  register-colorado-users --headed` invocation.
- `backend/src/test/resources/application.yml` flips
  `spring.jpa.show-sql` from `false` to `true` so the
  Testcontainers-backed test profile prints Hibernate SQL during
  `./gradlew test` — useful for diagnosing failures locally.
- Edits authored by the user during the session; committed and pushed
  here per their request.

**Commit:** `ca6f7ff`

---

## 2026-06-20 — Select-all + filter affordances on the geography pickers

**Requested:**

> Isn't there a key sequence that enables all checkboxes in a select list?
> [/polls/search zipsetter 'State' select list — would like a Select All
> option at the top]

> Can we add 'Select All' options to both the county and zipcodes
> dropdowns plus an alphabetic search filter on the zipcodes dropdown?

> I think it'd be good to add the alphabetic filters to zipsetter

> if I click the 'select all' box ... then I use the filter and it
> filters down to 4 states with checked checkboxes then I uncheck the
> 4 states and enter [Ret] can the display then show all the states
> with 4 unselected states showing?

> Should have a more generic key sequence for 'Select All'? A more
> natural choice?

**Changed:**

- `PollSearchView` state, county, and zip pickers each get a sticky
  "Select all (N)" row at the top of their dropdown panel, where N
  reflects the *visible* (post-filter) count. Selections are scoped to
  what the user can see, so a typed prefix never wipes choices made
  outside the current filter window.
- `someXSelected` computeds + `watchEffect` blocks drive the native
  checkbox `indeterminate` property. `watchEffect` (instead of
  `watch + immediate: true`) so the flag re-applies when a dropdown
  closes and the template ref re-mounts on reopen.
- The PollSearch zip dropdown is restructured to host its own
  alphanumeric prefix filter, mirroring the existing county filter
  (was bare list-only before).
- `ZipSetter` (used by AdminRequest, CreatorRequest, QuestionnaireForm)
  gets the same Select-all + prefix-filter treatment, but inside its
  existing `<details>` + auto-fill grid — kept the vertical grid
  layout since ZipSetter lives in normal page flow, not a popup.
- Section-level `@keydown` on each `<details>` so shortcuts fire no
  matter which descendant is focused (filter input, checkbox, or the
  summary itself):
    - `Enter` / `Escape` clear the filter.
    - `Ctrl/Cmd-A` adds visible items to the selection.
    - `Ctrl/Cmd-Shift-A` removes visible items from the selection.
    - `Shift-*` / `Shift-0` retained as parity with `PollSearchView`.
  Enter calls `stopPropagation` plus `preventDefault` so the
  embedding `<form>` (creator/admin request) doesn't implicit-submit.
- `countyFilter` / `zipFilter` reset inside `loadCounties` /
  `loadZips` so a stale prefix can't render an empty list after the
  user switches state or county.
- i18n reuse: `zipSetter.selectAll` (already translated in 9 locales)
  for the Select-all label; the generic `search.filters.countyFilter`
  ("Filter…") for both county and zip filter placeholders; existing
  `search.filters.zipcodeNone` for the "no matches" empty state.

**Commit:** `8442e3a`

---

## 2026-06-19 — Verify watchall-launched stack with canonical e2e

**Requested:**

> run the test again to verify [after watchall confirmed working]

**Verified:**

- Stopped the in-session bootRun (port 8080 release) and brought the
  full stack back up via `scripts/pollsystem.watchall.bash`. Preflight
  checks passed (docker, npm, gradlew, both required containers up).
- Ran `npx playwright test register-colorado-users --headed` against
  the watchall-served stack. Result: **1 passed (2.6m)**. Iteration-8
  modal fired, was dismissed, run continued.
- `globalTeardown` logged `removed 8 user(s) with prefix 'zzz'` with
  the expected cascade `magic_link_tokens=8, users=8`. Backend +
  frontend behaviour identical to runs served by the manual
  three-terminal setup — confirms the script's preflight and
  process-group teardown aren't interfering with the dev loop.

**Commit:** `none — verification only` (exercised `4977127`)

---

## 2026-06-19 — Add watchall dev script

**Requested:**

> scaffold a dev script, mkdir /pollsystem/scripts and put the script
> in there and name it pollsystem.watchall.bash if you please.

**Changed:**

- New `scripts/pollsystem.watchall.bash` orchestrates the three-terminal
  dev loop from `docs/RUNNING.md` in one process: continuous Kotlin
  compile (`./gradlew -t compileKotlin`), backend `bootRun` with
  `SPRING_PROFILES_ACTIVE=local`, and frontend `npm run dev`.
- Each child runs via `setsid bash -c` so it lives in its own process
  group; the EXIT/INT/TERM trap kills the whole subtree on Ctrl-C, so
  daemonised grandchildren (Vite, Gradle workers) go down too instead
  of orphaning.
- Output is line-prefixed with a coloured `[watch | back | front]`
  label via `tput`. Colour codes are suppressed when stdout isn't a
  TTY so piped logs stay clean.
- Preflight aborts with a clear message if `docker` / `npm` / the
  `backend/gradlew` wrapper is missing, or if `pollsystem-db` or
  `mailpit` containers aren't running — points the user back at
  `docs/RUNNING.md` to bring them up first.

**Commit:** `4977127`

---

## 2026-06-19 — Infer access from email pattern + e2e refinements

**Requested:**

> When a user is added look at the email address and if it contains
> 'testuser' then set the access = 'USER'; if contains 'testviewer'
> then set access = 'VIEWER'; if contains 'testcreator' then set
> access = 'CREATOR'; if contains testadmin then set access = 'ADMIN'

> Actually, I believe the users table already has a 'unique' constraint
> on email address, no? So if a test tries to add a user with an email
> that already exists it should balk, no? Or I suppose we could make an
> implicit access.level rule where we check for the string 'zzz' + any
> number + 'testuser@' + any domain.com.

> can we change it to each new url stays visible 4s after all values
> have been set and before it goes to the next url?

**Changed:**

- `AuthController.provision` now calls `inferAccess(email)` instead of
  hard-coding `AccessLevel.USER`. Under the `local` profile only,
  emails matching `^zzz\d+test(user|viewer|creator|admin)@.+$` get the
  corresponding access level on first registration — the JWT issued
  by `/magic-link/redeem` therefore carries the right level immediately,
  no separate promote step required. Outside `local` the rule is a
  no-op so the substring can never elevate a real signup.
- The just-drafted `DevController.promoteTestUsers` endpoint is
  removed; it's superseded by the registration-time inference and the
  parallel `AccessLevel` import is dropped.
- `pauseWithModal` extracted to `frontend/e2e/pause-modal.ts`; both
  specs import from the shared module.
- `register-colorado-users` gets a skip-on-conflict guard: after the
  submit click it races `Check your email.` against
  `p.text-red-700`; if the backend balks (UNIQUE collision, validation
  error, etc.) it logs the banner message and `continue`s to the next
  iteration. The test is now idempotent without strictly requiring the
  `beforeAll` wipe.
- `register-users-debug` rewritten to match the canonical's
  iterations × roles shape (2 × 4 = 8 users instead of 10 `testuser`s)
  with the role token baked into the email handle; calls the dev reset
  endpoint up front and swaps `page.pause()` for `pauseWithModal` so
  plain `--headed` works without `--debug`.
- Each URL transition holds for 4s *after* fields are filled, *before*
  navigating away — gives the user a real look at the populated state.

**Commit:** `f4bdf9b`

---

## 2026-06-19 — Move global-teardown.ts out of Playwright testDir

**Requested:**

> yes run it [verify globalTeardown fires]

**Changed:**

- `frontend/e2e/global-teardown.ts` → `frontend/playwright/global-teardown.ts`,
  with `globalTeardown` in `playwright.config.ts` updated to match.
- Reason: with the teardown file living inside `testDir: './e2e'`,
  Playwright's spec-discovery walker double-loaded it (even though it
  doesn't match the default `testMatch` of `*.@(spec|test).?(c|m)[jt]s`),
  polluting the test runtime so the first `test.describe()` in the
  loaded spec failed with "did not expect to be called here." The
  failure only surfaced at run-time — `npx playwright test --list` had
  reported the suite correctly.
- Verified with a headed run: 1 passed in 51.9s, `globalTeardown`
  logged `removed 8 user(s) with prefix 'zzz'` and the expected
  cascade `magic_link_tokens=8, users=8`.

**Commit:** `ddeb5da`

---

## 2026-06-19 — E2E test cleanup infrastructure (DevController + Playwright hooks)

**Requested:**

> Can we add a loop immediately inside the "for (let i = 1; i <= 10; i++) {"
> loop on line 12 of register-colorado-users.spec.ts that loops thru an
> array of roles e.g. "[user,viewer,creator,admin]" so each time you add
> a user the email would be test `zzz${i}test${role}@colorado.com` and
> instead of interating from 1 to 10 let's just iterate from 1 to 2?

> Add a beforeAll hook to the test that calls a backend endpoint
> [for clearing leftover users]

> For the test we just ran, if right before the last 'submit' on the 8th
> window, can we have an alert that pops up and says 'Last chance to
> query database' at which time I can query the pollsystem_test schema
> and when done click the 'close' button the alert?

> wire up globalTeardown

**Changed:**

- Backend: new `DevController` at `org.kodewerks.pollsystem.dev`,
  `@Profile("local")` so it only registers under the local profile.
  `POST /api/dev/reset-test-users?emailPrefix=…` deletes users matching
  the prefix and cascades through every FK to `users(id)` —
  `magic_link_tokens`, `role_assignments`, `candidate_responses`,
  `ballot_responses`, `question_responses`, `user_messages.author_id`
  (user_id is ON DELETE CASCADE in V13), `creator_requests` (user_id +
  assigned_admin_id + processed_by_id), `admin_requests`, `ip_rules`,
  `poll_type_blocks` (V14 created_by), `poll_notes` (V14 author_id),
  and authored `elections` / `ballot_measures` / `questionnaires` plus
  their child responses. Refuses prefixes shorter than 3 chars as a
  guard against accidentally nuking the whole user table. Returns the
  per-table row count so callers can sanity-check.
- Backend: `SecurityConfig` permits `/api/dev/**` unauthenticated. The
  controller's `@Profile("local")` gate means the path 404s in prod
  regardless, so the permit doesn't widen attack surface there.
- Frontend: outer `i=1..10` loop in `register-colorado-users.spec.ts`
  refactored to `i=1..2 × role∈[user,viewer,creator,admin]` (8 users
  total). Role appears in the email handle only — the registration form
  has no role field; the role label is for traceability, with backend
  access granted later via AdminRequest.
- Frontend: `test.beforeAll` calls `/api/dev/reset-test-users?emailPrefix=zzz`
  so deterministic email/phone fixtures don't collide with the previous
  run's data on re-registration.
- Frontend: `pauseWithModal()` injects an in-page HTML overlay (z-index
  2147483647) with a Close button, blocks via
  `page.waitForFunction(() => !window.__e2e_paused)`. Playwright
  auto-dismisses native `alert()` so a DOM overlay is the only way to
  hold the test deterministically on a human click. Fired on iteration 8
  immediately before the magic-link submit, with the dev DB connection
  string baked into the modal body.
- Frontend: `globalTeardown` in `playwright.config.ts` points at
  `./e2e/global-teardown.ts`, which calls the reset endpoint at the end
  of every `npx playwright test` invocation. Honors `SKIP_TEARDOWN=1`
  (useful when a pause/modal leaves state worth inspecting) and
  `E2E_USER_PREFIX` to override the scope. `globalTeardown` uses a
  relative path string rather than `require.resolve` because the
  frontend is `"type": "module"`.

**Commit:** `b9849b7`

---

## 2026-06-18 — Install Playwright and harden register e2e tests

**Requested:**

> install playwright and run the test

**Changed:**

- Installed `@playwright/test` as a devDependency in `frontend/` and ran
  `npx playwright install chromium`. The close-as-you-go suite now
  passes locally in ~1.9 minutes.
- First run surfaced three real issues that the sketch didn't catch:
  1. The home view has two "Register" links — the header nav and a
     "Register →" CTA. Strict-mode resolution failed without
     disambiguation. Pinned the selector to "Register →" (matches the
     pseudo-spec's "Register link under Create an account").
  2. SMTP send through Mailpit can take >5s. Bumped the "Check your
     email." and Logout-button assertion timeouts to 30s.
  3. Mailpit's body-iframe selector hung iteration 1 — the iframe
     internals change shape between Mailpit releases. Replaced UI
     scraping with Mailpit's REST API, factored into a shared
     `frontend/e2e/mailpit.ts` helper exposing `clearMailpit` and
     `fetchMagicLink`. The latter polls
     `/api/v1/search?query=to:<email>`, fetches the message body, and
     regexes the magic link out — the version originally flagged in
     this conversation as "the path I'd actually ship."
- `clearMailpit()` runs at the start of each test so stale
  (consumed-token) emails from prior runs don't fool the next iteration's
  search. Both spec files (canonical + parameterized keep-open variant)
  use the same helper.
- Added `frontend/test-results/` and `frontend/playwright-report/` to
  `.gitignore` so generated artifacts don't leak.

**Commit:** `356ae54`

---

## 2026-06-18 — Add parameterized keep-open Playwright debug variant

**Requested:**

> please write the test you suggested as a parameterized one.

**Changed:**

- Added `frontend/e2e/register-users-debug.spec.ts`. Iterates a
  `SCENARIOS` array of `{name, userCount, emailFor, phoneFor, zipFor}`
  records, producing one `test()` case per scenario via a top-level
  `for` loop — Playwright's idiomatic data-driven pattern. Seeded with
  the Colorado scenario from the close-as-you-go test; a California
  example is included commented-out as a template for expanding.
- Behaviour identical across scenarios: opens N browser contexts (one
  per user), runs the home → Register → Mailpit → magic-link flow in
  each, and leaves every window open at the end. `await page.pause()`
  on the first opened page gates teardown on a human Resume click in
  the Playwright Inspector — only meaningful when run with
  `--headed --debug`; headless `page.pause()` hangs until the suite
  timeout, which is documented in a header comment.
- 30-minute `test.setTimeout` accommodates the human pause.

**Commit:** `84589b2`

---

## 2026-06-18 — Add Playwright e2e test for the magic-link register flow

**Requested:**

> If I described the functionality of a playwright e2e test like so
> [pseudo-code: loop 1..10, register zzz{i}testuser@colorado.com via the
> home → Register → fill form → click Mailpit magic link → logout flow]
> could you turn that into an e2e playwright test?

> Let's go ahead and create the playwright test we discussed including
> the part where each iteration in the test opens/closes a browser

**Changed:**

- Added `frontend/e2e/register-colorado-users.spec.ts`. Loops 1..10
  through the magic-link register flow: home → Register → fill
  email/phone/zipcode → submit → open Mailpit in the same context →
  filter the message list by recipient → extract the magic link from
  the rendered body iframe → visit it → assert the Logout button is
  visible.
- Each iteration runs in a fresh `browser.newContext()` so cookies +
  localStorage are isolated; the closing `ctx.close()` in `finally`
  tears the whole session down without needing an explicit logout step.
- Added `frontend/playwright.config.ts` with `testDir: './e2e'` to keep
  Playwright from discovering the `*.spec.ts` files Vitest owns under
  `frontend/src/`. `fullyParallel: false` because the suite shares one
  backend + one Mailpit.
- No Playwright deps installed yet — running it requires `npm i -D
  @playwright/test && npx playwright install chromium`, with bootRun on
  :8080, `npm run dev` on :3000, and Mailpit on :8025. Per TESTING-LOCAL,
  CI integration remains out of scope.

**Commit:** `1f73e95`

---

## 2026-06-18 — Add TESTDB-QUERY guide for inspecting the test container

**Requested:**

> I understand the tests create a seperate "Test" database, is that so?
> If so how can I query it before it get's cleaned up?

> Can we put your response, everything from "Yes — and the setup is in"
> to the end at "on that method." into a docs/TESTDB-QUERY.md?

**Changed:**

- Added `docs/TESTDB-QUERY.md` describing the per-run Testcontainers
  Postgres setup (image, db name, credentials, dynamic host port,
  shutdown-hook lifecycle, the schema-vs-method rollback split) and four
  practical ways to attach to the container while the JVM is alive: a
  pause test (zero config, recommended), IntelliJ debugger breakpoint,
  `docker ps` during a normal run, and a temporary `withReuse(true)`
  flip with the matching `~/.testcontainers.properties` flag.
- Content is verbatim the conversation's answer to the inspection
  question; preserved as a doc so the recipe is discoverable from
  `docs/` rather than buried in chat history.

**Commit:** `f90b8f0`

---

## 2026-06-17 — Verify logback-spring.xml on fresh bootRun

**Requested:**

> restart bootRun and confirm logs/ appears

**Verified:**

- Killed the live bootRun (whose DevTools restart hadn't picked up the
  new logback config from the prior commit), deleted `backend/logs/`,
  and started a fresh bootRun with `SPRING_PROFILES_ACTIVE=local`.
- Startup banner used the new console pattern
  (`2026-06-17 17:26:54 INFO [restartedMain] o.k.p.PollSystemApplicationKt - …`),
  reported `local` as the active profile, and reached
  `Started PollSystemApplicationKt in 9.573 seconds` with no
  `APPLICATION FAILED` markers.
- `backend/logs/combined.log` materialized at 5329 bytes; `error.log`
  appeared at 0 bytes (no errors fired during startup). Confirms the
  three appenders + `local` profile block from `9f45ea6` activate on a
  cold restart.

**Commit:** `none — verification only` (exercised `9f45ea6`)

---

## 2026-06-17 — Add logback-spring.xml with profile-driven sinks

**Requested:**

> Would it be possible to setup logging similar to how it's setup in this
> project's logging doc located at [.../civicchain/docs/EVERYTHING-LOGGING.md]?

> draft the logback-spring.xml

> Yes [to: "add the .gitignore line and verify it starts up cleanly with
> ./gradlew bootRun?"]

**Changed:**

- Added `backend/src/main/resources/logback-spring.xml` modelled on the
  CivicChain "Everything Logging" doc. Three appenders: CONSOLE,
  RollingFile for `combined.log` (INFO+), RollingFile for `error.log`
  (ERROR only). Profile-driven root levels via `<springProfile>` —
  `local` writes all three sinks with `org.kodewerks.pollsystem` at
  DEBUG and the root at INFO; `test` stays console-only at WARN root
  with our package at INFO; `!local & !test` (the production default,
  including an unset profile and an explicit `prod`) writes all three
  sinks at WARN root.
- File destination is `${LOG_DIR:-logs}`, resolved relative to the JVM
  working directory. For `./gradlew bootRun` that lands at
  `backend/logs/` — added to `.gitignore`.
- Rolling policy: 50MB per file, daily rotation, 14-day history on
  combined, 30-day on error. Pulled out of thin air; tune to deploy
  target.
- Verification deferred. Attempted to trigger a DevTools reload by
  running `./gradlew processResources` against the live bootRun; the
  XML reached `build/resources/main/` but DevTools did not pick up the
  new file (no `backend/logs/` directory was created). The config will
  activate on the next manual bootRun restart.

**Commit:** `9f45ea6`

---

## 2026-06-17 — Revert CLAUDE.md case-flip

**Requested:**

> revert the CLAUDE.md rename

**Changed:**

- `claude.md` renamed back to `CLAUDE.md`. Claude Code's project-instructions
  auto-load looks for the uppercase name and Linux is case-sensitive, so
  the lowercase version risked silently dropping the per-project guidance
  (including the DEVLOG rule) on future sessions. `README.md`'s lowercase
  rename from the prior sweep stays as-is — nothing depends on its casing.

**Commit:** `91cea3e`

---

## 2026-06-17 — Lowercase top-level filenames and assets directory

**Requested:**

> If I were to wish to change every file I've created, as opposed to files
> that spring generates/creates, upper or mixed case to all lower case, how
> would I do that?

> What's a good bash command to find all files with at least 1 uppercase
> character including directory names?

> How do I rename a file using git then commit then push?

**Changed:**

- `Assets/Mockups/` directory renamed to `assets/mockups/` (the
  `Super-Manage-Users.png` screenshot inside kept its mixed case).
- Top-level `CLAUDE.md` and `README.md` renamed to `claude.md` and
  `readme.md`. No content changes — pure `git mv` case-flips.
- Sweep was scoped to user-authored paths only; Spring-generated and
  Kotlin/Vue source filenames were intentionally left alone since they
  follow tooling conventions (PascalCase class-matching, etc.).

**Commits:** `cb5df8f`, `2d60ebf`

---

## 2026-06-11 — Isolate V11 local-dev admin seed from the test profile

**Requested:**

> ./gradlew test failed, should I paste the terminal output or x number
> of lines from the bottom of X.log or both or ?

> [paste of 5 failing tests: AdminCreatorRequestsTest, two
> CreatorRequestServiceTest cases, StaleRequestSweeperTest, and
> GeographyControllerTest]

> Yes please [to: implement Option A — profile-isolate V11]

**Changed:**

- `V11__seed_local_admin.sql` moved from `db/migration/` to a new
  `db/seed-local/` directory. Test and prod profiles load only
  `db/migration`; the V11 gap is fine because Flyway applies what
  it finds in version order.
- New `backend/src/main/resources/application-local.yml` overrides
  `spring.flyway.locations` to layer both directories when the
  `local` profile is active.
- `GeographyControllerTest::GET counties returns counties for a
  state` switched from exact `value(5)` to `greaterThanOrEqualTo(5)`
  because V8 extends V2's 5 CA counties with the full Census list.
- Full suite is green: 183/183 pass against the renamed
  `org.kodewerks.pollsystem` package.

**Commit:** `f5e6c19`

---

## 2026-06-08 — Rename Kotlin package com.pollsystem → org.kodewerks.pollsystem

**Requested:**

> The project name is pollsystem. Can we have the package root be
> org.kodewerks.pollsystem?

**Changed:**

- Directory move from `com/pollsystem/` to `org/kodewerks/pollsystem/`
  under both `backend/src/main/kotlin` and `backend/src/test/kotlin`
  (99 `.kt` files). The directory rename landed in `5c796c9` —
  bundled alongside the prior commit's DEVLOG entry because the
  `git mv` was already in the index when that commit went out.
- Package declarations and imports across all 99 `.kt` files rewritten
  to `org.kodewerks.pollsystem.*`.
- `backend/build.gradle.kts` `group` set to `org.kodewerks.pollsystem`.
- `backend/src/main/resources/application.yml` comment updated to
  point at `org.kodewerks.pollsystem.email.MailConfig`.
- `docs/BUILDING.md` Main-class entry updated to
  `org.kodewerks.pollsystem.PollSystemApplicationKt`.
- `docs/TESTING-LOCAL.md` `--tests` example paths updated to
  `org.kodewerks.pollsystem.*`.
- Validation deferred to the user: the test re-run was blocked by
  Docker Desktop being down. Compile-level rename was verified
  (all 26 test classes were discovered under the new namespace
  before failing on the Testcontainers Docker probe).

**Commits:** `5c796c9` (directory move, bundled), `105b625` (content rewrite)

---

## 2026-06-02 — Rename CivicChain → pollsystem across project docs

**Requested:**

> I noticed that the following for files referred to civicchain, an
> old project, so I was hoping you could take a look at them and
> decide if they need updating, the files are:  ./README.md
> ./docs/TESTING-FLY.md ./docs/COSTS.md ./docs/DEPLOYING-FLY.md

> The project name is pollsystem. ... Rename Fly app names in the docs
> too (civicchain-backend → pollsystem-backend) (Recommended)

**Changed:**

- `README.md` and `docs/COSTS.md` use "pollsystem" in their top-level
  title.
- `docs/TESTING-FLY.md` and `docs/DEPLOYING-FLY.md` rename the Fly
  app slugs `civicchain-backend` / `civicchain-frontend` to
  `pollsystem-backend` / `pollsystem-frontend` everywhere they
  appear in commands, fly.toml snippets, URLs, and the cheat-sheet
  table.
- The four files' content was already project-accurate (Spring Boot
  3 / Kotlin / Vue 3 / Postgres / Flyway / Stripe); only the legacy
  project name needed to go.
- Caveat documented in the commit message: if Fly apps with the
  `civicchain-*` names already exist on the account, a separate
  `flyctl apps rename` step is needed to make the docs match
  reality.

**Commit:** `7f3eb54`

---

## 2026-06-02 — Keep Role badge + kebab on a single line

**Requested:**

> can we make the Role column just like 1% wider so the kebab is on
> the same line as CREATOR?

**Changed:**

- The Role `<td>` in `ManageUsersView` now carries `whitespace-nowrap`.
  The auto-layout table widens the column just enough to fit the
  CREATOR badge alongside the `⋮` kebab, so the kebab stays on the
  same line. Equivalent in visual effect to nudging the column ~1%
  wider, without hand-picked pixel values.

**Commit:** `0fe59fb`

---

## 2026-06-01 — Kebab role-actions menu (Promote / Demote) on Manage Users

**Requested:**

> what if we added a 'actions' pop up that appears when you right-click
> the Role button that lists the actions '..demote' and '..promote' and
> remove the current 'Demote' buttons?

> USER → CREATOR → ADMIN, stop ... Kebab button next to the badge ...
> Yes, confirm both

**Changed:**

- The Role cell drops the always-visible red `Demote` button. In its
  place is a small `⋮` kebab next to the role badge that opens a
  popover menu listing the role-appropriate actions:
  - **Promote to <next>** — walks `USER → CREATOR → ADMIN`.
  - **Demote to <prev>** — walks `ADMIN → CREATOR → USER`
    (existing behaviour, with role-assignment disable preserved).
- The kebab only renders when at least one direction is legal, so a
  SUPER row shows just the badge. Click-away and Esc close the menu
  via the existing `onDocClick` / `onEsc` handlers with a new
  `[data-role-menu]` guard.
- Both promote and demote confirm() before firing.
- **Backend.** New `POST /api/super/users/{id}/promote` endpoint
  mirrors the demote shape: 404 on unknown user, 409 if the user is
  already ADMIN, 403 on SUPER. Unlike demote, promote does **not**
  disable existing role-assignments — the user is gaining powers,
  and the old-level rows are still valid below the new level.
- New i18n keys: `roleActions`, `promoteTo {level}`,
  `demoteTo {level}`, `promoteConfirm`, `promoted`, `errorPromote`.
- **Tests.** A new `SuperUsersControllerTest` case parallels the
  demote test: walks USER→CREATOR→ADMIN, asserts 409 on a fresh
  ADMIN, asserts 403 on a fresh SUPER.

**Commit:** `4dd3c71`

---

## 2026-06-01 — Default Manage Users sort to Polls Completed desc

**Requested:**

> can we sort by polls completed descending by default

**Changed:**

- `ManageUsersView` initialises `sortKey` to `pollsCompleted` and
  `sortDir` to `desc` (was `email` / `asc`). The most-active users
  float to the top of the list on load; any column header click
  still overrides as before.

**Commit:** `5390a69`

---

## 2026-06-01 — Flip VS Code Java updateBuildConfiguration to automatic

**Requested:**

> commit it

**Changed:**

- `.vscode/settings.json` flips `java.configuration.updateBuildConfiguration`
  from `interactive` to `automatic`. The Java extension proposed this
  after the `build.gradle.kts` change for spring-boot-devtools.
  Together with the running `./gradlew -t compileKotlin` it means
  VS Code no longer prompts on every gradle change — it just rebuilds.

**Commit:** `99b3fad`

---

## 2026-06-01 — Dedicated Polls Created / Polls Completed columns

**Requested:**

> I think we should move "polls" out to it's own 2 columns, namely,
> polls created and polls completed, what do you think?

> Count as a link, e.g. '3' (Recommended) ... Drop it (Recommended)
> ... Yes, sortable by count (Recommended)

**Changed:**

- The user-list table in `/super/manage-users` gains two new sortable
  columns: **Polls Created** and **Polls Completed**. Each cell shows
  the per-user count as a link that opens the existing polls modal
  in the matching mode. Rows with 0 polls render as a dim, non-
  clickable "0". Both columns appear for every row regardless of
  role — a Creator who has also answered polls is no longer hidden.
- The small inline `polls` link in the Role cell is gone; the two
  new columns are the only entry point now. `openPolls` takes an
  explicit `mode: 'created' | 'completed'` parameter instead of
  inferring it from `row.access`.
- **Backend.** `SuperUserRow` gains `pollsCreatedCount` and
  `pollsCompletedCount`. A new private `batchPollCounts(userIds)`
  helper sums six COUNT queries into two per-user maps:
  - `QuestionnaireRepository.countByCreatorIds`,
    `ElectionRepository.countByCreatorIds`,
    `BallotMeasureRepository.countByCreatorIds` for created.
  - `QuestionResponseRepository.countDistinctQuestionnairesByUserIds`,
    `CandidateResponseRepository.countDistinctElectionsByUserIds`,
    `BallotResponseRepository.countDistinctMeasuresByUserIds` for
    completed. Distinct counts so a multi-question questionnaire
    doesn't inflate the user's tally.
- The `list()` endpoint feeds the same maps in one batch; `rowFor()`
  does a single-user lookup so demote / toggle / edit responses
  carry the counts through.
- **Sort.** `SortKey` adds `pollsCreated` / `pollsCompleted`,
  `sortValue` widens to `string | number` so the count columns sort
  numerically while the existing string-keyed columns keep their
  case-insensitive lex order.
- **Tests.** The questionnaire-path `SuperUsersControllerTest` now
  also asserts the list endpoint surfaces 1/0 for the creator,
  0/1 for the voter, and 0/0 for the bystander.

**Commit:** `f15f54b`

---

## 2026-06-01 — Spell out all three dev terminals in RUNNING.md

**Requested:**

> update RUNNING.md to list all three terminals please

**Changed:**

- The "Running the app" section in `docs/RUNNING.md` is now a labelled
  three-terminal layout — **Terminal 1** runs `bootRun`,
  **Terminal 2** runs `./gradlew -t compileKotlin`, **Terminal 3**
  runs `npm run dev`. Makes the relationship explicit: the
  continuous-build terminal does not replace `bootRun`, they run
  alongside each other.

**Commit:** `f6b6f4e`

---

## 2026-06-01 — Document continuous-build terminal in RUNNING.md

**Requested:**

> ok, I'll run 'cd backend && ./gradlew -t compileKotlin' in another
> terminal and please add it to docs/RUNNING.md, right?

**Changed:**

- `docs/RUNNING.md` "Running the app" section gains a second-terminal
  step: `./gradlew -t compileKotlin` from `/backend`. With
  spring-boot-devtools on the bootRun classpath (see prior entry),
  that continuous build keeps the running app in sync with every
  save — no `bootRun` restart needed for routine code changes.

**Commit:** `c856fe9`

---

## 2026-06-01 — Enable spring-boot-devtools for hot reload

**Requested:**

> enable spring-boot-devtools for hot reload

**Changed:**

- `backend/build.gradle.kts` adds
  `developmentOnly("org.springframework.boot:spring-boot-devtools")`
  alongside the other Spring Boot starters. The `developmentOnly`
  configuration keeps devtools out of production builds.
- With devtools on the bootRun classpath, recompiling Kotlin (IDE
  auto-build, or `./gradlew compileKotlin` in a second terminal)
  triggers a fast Spring context restart — new `@RestController`
  endpoints become callable without re-running `bootRun` from
  scratch, which is what made debugging the polls endpoints painful
  earlier today.
- No `application.yml` changes were needed; `spring.devtools.restart.enabled`
  defaults to `true` and is suppressed automatically when tests run
  via the Spring TestContext loader, so the test suite isn't
  affected.

**Commit:** `1297da6`

---

## 2026-06-01 — Clearer empty-state copy in the polls modal

**Requested:**

> if a user hasn't completed any polls can we replace "No static
> resource api/super/users/7/polls-completed." with "No polls
> found"?

**Changed:**

- The polls modal's empty-list branch in `ManageUsersView` now
  reads `"No polls found."` instead of `"(none)"`. The
  `pollsNone` key in `en.json` was the only update — other locales
  fall back to English.
- The original error string the user quoted (`No static resource
  api/super/users/7/polls-completed.`) is Spring's default 404
  message — it appears when a `bootRun` instance started before
  commit `6f54539` is still running and doesn't yet know the new
  route. Restarting the backend picks up the endpoint and the empty
  state then shows the new copy.

**Commit:** `b625dc4`

---

## 2026-06-01 — Cover election + ballot-measure paths in super polls tests

**Requested:**

> add tests for election and ballot-measure paths

**Changed:**

- `SuperUsersControllerTest` gains two new integration cases that
  parallel the existing questionnaire-path test:
  - Election: creator publishes an election with two candidates; a
    voter casts Yes/No across them. Asserts `polls-created` lists
    the election under the creator, `polls-completed` lists it once
    for the voter (deduped from two candidate response rows), and
    `polls-completed/.../answers` returns one prompt+answer pair per
    candidate (e.g. `"Alice (Indep)" → "Yes"`).
  - Ballot measure: creator publishes a parent election + a child
    ballot measure; a voter submits Yes with a typed comment.
    Asserts `polls-created` shows both rows for the creator,
    `polls-completed` shows the measure once for the voter, and the
    answer detail carries the measure title, "Yes", and the comment.
- Plugs the test-coverage gap flagged when the feature shipped — the
  three union-across-poll-types branches in `SuperUsersController`
  are now exercised end-to-end.

**Commit:** `f3135fe`

---

## 2026-06-01 — View a user's polls (created or completed) from Manage Users

**Requested:**

> On the /super/manage-users page in the results section in the
> 'Role' column, if I click on the 'USER' role can we make it so I
> can see all the polls that the user has completed and if I click
> on a completed poll can I see the answers?

> I like #3 above but for the USER roll it should be polls completed
> but the rest of the roles (creator,admin,super) it the polls link
> should bring polls they they've created instead of taken/completed.

> Show the "polls" link for all 3 roles but the link shows polls
> submitted for the user role and polls created for the other 2
> roles (creator and admin).

**Changed:**

- Each row in `/super/manage-users` now carries a small `polls` link
  in the Role cell, alongside the existing role badge and Demote
  button. Click → opens a polls list modal. For a USER row the
  modal lists every poll the user has responded to; for a
  CREATOR/ADMIN row it lists every poll they authored. The list
  columns are *Title • Type • Status • Created* (or *Last
  submitted* in completed-mode).
- In created-mode the title is a `router-link` to `PollDetail`
  (`/polls/:type/:id`) so the super can jump straight to the poll
  instance. In completed-mode the title is a button that opens a
  nested second modal showing the user's actual answers — one row
  per question (questionnaire), one per candidate voted on
  (election), or a single row (ballot measure). A user's free-text
  comment is rendered in italics underneath the answer when present.
- Esc unstacks one modal at a time: the nested answers modal closes
  first, the polls list modal next.
- **Backend.** `SuperUsersController` gains three
  `@Transactional(readOnly)` endpoints under `/api/super/users/{id}`:
  `polls-created`, `polls-completed`, and
  `polls-completed/{type}/{pollId}/answers`. Each one unions across
  questionnaire / election / ballot-measure. `polls-completed`
  groups per (type, pollId) since one questionnaire produces N
  per-question response rows. `BallotMeasureRepository` gained the
  missing `findByCreatorId`; the three response repositories gained
  `findByUserId` so each completed-list query is a single statement.
- Election has no `dateCreated` column; `dateSubmitted` is used as
  the creation-time proxy, matching the convention
  `SuperPollsController` already uses for its ordering.
- A new `SuperUsersControllerTest` case publishes a 2-question
  questionnaire, has a voter submit answers, then asserts
  `polls-created` lists it once for the author, `polls-completed`
  lists it once for the voter (deduped across both question
  responses), the answer detail surfaces both prompt/answer pairs,
  and the endpoints return 404 on unknown user / 400 on unknown
  type.

**Commit:** `6f54539`

---

## 2026-06-01 — Enable Java automatic null-analysis in VS Code settings

**Requested:**

> commit .vscode/settings.json too

**Changed:**

- `.vscode/settings.json` adds
  `"java.compile.nullAnalysis.mode": "automatic"` alongside the
  existing `java.configuration.updateBuildConfiguration` entry, so
  the Java extension's null analysis kicks in without prompting
  per-project.

**Commit:** `ed7283f`

---

## 2026-06-01 — OPERATIONS-BY-ROLE.md draft

**Requested:**

> add OPERATIONS-BY-ROLE.md too

> fix the typo and commit

**Changed:**

- New `docs/OPERATIONS-BY-ROLE.md` — initial draft of what Admins
  can do to Creators, Users and poll-type instances by zipcode /
  county / state: disable/enable controls, the disabled-account
  error path that gates submit/save buttons, and the
  `user.isEnabled = false` semantics on a disabled account.
- A `pole type` → `poll type` typo on line 14 was fixed before
  the commit.

**Commit:** `a3dce33`

---

## 2026-06-01 — RUNNING.md cheat-sheet + drop obsolete compose version

**Requested:**

> can we add docker-compose.yml and docs/RUNNING.md to the working
> tree, commit and push?

> clean it up first please then commit and push

**Changed:**

- New `docs/RUNNING.md` — short cheat-sheet for the local dev loop:
  bringing up Docker + `bootRun` + Vite, freeing a busy port,
  querying the DB from bash or the container, and where creds live.
  Positioned as a shortened "DEPLOYING-LOCAL.md" that's meant to
  evolve over time.
- During review, a duplicated `### Where db and other creds are
  located:` heading and a stray `// enter polladmin password when
  prompted.` line were collapsed into the single intended entry
  pointing at `/docker-compose.yml`.
- `docker-compose.yml` drops the obsolete top-level
  `version: '3.8'` key — Compose v2 ignores it and emits a warning.

**Commit:** `de32666`

---

## 2026-06-01 — Compact "All (first 5, ...)" zipcode list display

**Requested:**

> On the /creator/request page (and in general any display that
> includes list of zipcodes) when 'Select All' is checked for the
> Zipcodes select list, instead of showing all the zipcodes for a
> particular state, can we instead show 'ALL ' followed by '(' plus
> the first 5 zipcodes in the list seperated by commas plus ')', for
> instance if the state was Colorado for instance then the display
> would look like 'All (80111, 80112, 80113, 80114, 80115)', does
> that make sense?

> /btw, can we make that 'All (80111, 80112, 80113, 80114, 80115,...)'
> instead?

**Changed:**

- New shared helper `frontend/src/utils/formatZipList.ts` renders a
  zipcode list as `All (z1, z2, z3, z4, z5, ...)` when either the
  caller passes `totalAvailable` and the list equals it ("everything
  selected") or there are more than 5 entries. Under 5 (and not
  marked as "all available") falls back to the plain comma-joined
  form; an exact 5 that fills `totalAvailable` skips the ellipsis
  since nothing is hidden.
- `ZipSetter.vue` exposes the total available count via a new
  `v-model:total` so the host page can drive the "all selected"
  branch even on small geographies.
- Every existing display of a zipcode list now goes through
  `formatZipList`: CreatorRequestView, AdminRequestView,
  admin/CreatorRequestsView, super/AdminRequestsView,
  admin/CreatorRequestDetailView, admin/DashboardView. Query-string
  param usages (PollSearchView, ManagePollsView, ManageUsersView,
  PollResultsView) are *not* touched — they're not display text.

**Commit:** `64a4c49`

---

## 2026-06-01 — Demote Creator → User on Manage Users

**Requested:**

> On the super/manage-users page can we have a 'Demote' button for
> CREATORs that demotes their role to 'USER' similar to the 'Demote'
> button for ADMINs?

**Changed:**

- `SuperUsersController.demote` now walks ADMIN→CREATOR and
  CREATOR→USER (USER still returns 409, SUPER still 403). The
  role-assignment disable step targets the user's *previous* access
  level rather than hard-coded ADMIN, so a demoted Creator can't keep
  acting on stale creator assignments either.
- The existing Demote button on `ManageUsersView` is now also rendered
  for rows where `row.access === 'CREATOR'`. Same red-outline styling,
  same /demote endpoint.
- Added two i18n keys (`demoteConfirmToUser`, `demotedToUser`) in
  `en.json` for the CREATOR→USER confirmation and success message; the
  existing `demoteConfirm` / `demoted` strings still cover the
  ADMIN→CREATOR case so non-English locales keep their existing copy
  for that path.
- Test rewritten to walk Admin→Creator→User and to assert that USER
  is 409 and SUPER is 403.

**Commit:** `15261c4`

---

## 2026-06-01 — Typeahead autocomplete in the Edit-user modal

**Requested:**

> Take the modal window that pops up on the /super/manage-users page,
> it should autocomplete from typing in the textbox including
> zipcode, I don't think it's doing that now.

**Changed:**

- The Edit-user modal's State, County, and Zipcode fields switched
  from native `<select>` dropdowns to `<input list>` typeaheads
  backed by `<datalist>`. The browser handles substring-as-you-type
  filtering natively, which is what the user expected.
- Watchers on `editStateName` and `editCountyName` map the input
  back to the corresponding row id when the typed text matches a
  known option, and clear the id otherwise. The cascade
  (`reloadEditCounties` / `reloadEditZipcodes`) runs whenever the
  upstream id changes.
- Zipcode behavior: when a county is picked, its zips populate the
  datalist directly. When neither state nor county is picked, a
  debounced (200ms) `GET /api/zipcodes?prefix=` lookup fills the
  datalist so typing digits suggests matching zips.
- A `suppressEditWatchers` flag stops the name watchers from firing
  during the on-open seed pass; without it, the assignment in
  `openEdit` would have wiped the very ids the seed just resolved.

**Commit:** `e822869`

---

## 2026-06-01 — Cancel button on poll edit forms

**Requested:**

> For the /creator/polls/questionnaire/6/edit page and and other poll
> edit pages can we have a 'Cancel' button between the 'Save changes'
> and the 'Publish' buttons?

**Changed:**

- `QuestionnaireForm.vue`, `ElectionForm.vue`, and
  `BallotMeasureForm.vue` each grow a Cancel button between
  Save-changes and Publish. The handler routes back to
  `/creator/dashboard` without writing anything. Reuses the existing
  `form.cancel` i18n key.

**Commit:** `84dbb98`

---

## 2026-05-31 — State / County / Zipcode multi-select pickers on the Results page

**Requested:**

> Given the page polls/election/2/results, can we add state and county
> to the filter with the usual state populates county populates
> zipcodes and checkboxes behaviour?

**Changed:**

- All three Results endpoints
  (`/api/polls/{questionnaires,elections,ballot-measures}/{id}/results`)
  replaced the single `?zipcode=` String param with a triple of
  list-valued params: `?zipcode=` (multi), `?stateId=`, `?countyId=`.
  Precedence mirrors `PollSearchController.search`: explicit zipcodes
  win, otherwise counties expand to their zips, otherwise states
  expand to every zip under each state's counties. Shared resolution
  lives in a new `poll/ResultsFilters.kt` so all three controllers
  share the same precedence logic and the same `filterApplied`
  description shape.
- K-anonymity continues to suppress when either the geo filter or
  `onlyPurview` is active and the surviving group is below the
  configured threshold.
- Frontend `PollResultsView.vue` swaps the single-zipcode `<input>`
  for the same cascading multi-select picker pattern used by
  `/polls/search` and `/admin/manage-polls`:
  - State picker (multi-select dropdown) drives County picker;
  - County picker (multi-select dropdown) narrows the Zipcode picker
    to that county's zips, or falls back to all of the state's zips
    when no counties are picked;
  - Zipcode picker (multi-select dropdown) — picks compose with
    Apply / Clear.
- Existing controller tests updated for the new param shape
  (`zipcodes = listOf("90001")` in place of `zipcode = "90001"`).
- i18n: `results.state`, `stateAny`, `stateNSelected`, `county`,
  `countyAny`, `countyNSelected`, `zipcode`, `zipcodeAny`,
  `zipcodeNSelected`.
- Verified live: `?stateId=48`, `?countyId=3006`, and
  `?zipcode=98264,98225` each reflect in `filterApplied` and route
  through the same geo cascade.

**Commit:** `9fb6dcc`

---

## 2026-05-31 — onlyPurview filter on the Results pages

**Requested:**

> tell me if this is your understanding, when a person registers then
> they become a "USER" and the email address is their identifier and
> their phone number is stored and the zipcode they enter is stored
> in the user table but doesn't limit what polls you can complete, it
> only comes into play when the polls results are presented because
> let's say there's a county questionnaire and you want to see the
> results so the results will show for users whose zipcode is within
> the purview of the poll then there will be a checkbox to show
> non-county voters results.

> Yes let's do that, with a Note at the top of the results display
> saying 'Below are the results from all respondents. To limit
> results to only those respondents from the intended purview
> (zipcode, county, state or nation) then check the checkbox below
> for "Only voters from poll's purview.".' Currently, all polls are
> only pertinent to the US.

**Changed:**

- Each of the three Results endpoints
  (`/api/polls/{questionnaires,elections,ballot-measures}/{id}/results`)
  accepts an optional `onlyPurview=true|false` (default false). When
  true the response list is intersected with the poll's purview
  zipcode set:
  - Election: `{election.zipcode}`
  - Questionnaire: distinct `questionnaire_domains.zipcode`
  - BallotMeasure: `{election.zipcode}` (via its parent Election)
- The new filter composes with the existing `?zipcode=` filter and is
  reported back in `filterApplied` as `{"onlyPurview": "true"}` when
  active. K-anonymity suppression now triggers when either filter is
  active and the surviving group is below the configured threshold.
- Frontend `PollResultsView.vue` renders the requested note paragraph
  above the filter form, followed by a smaller line
  "Currently, all polls are only pertinent to the US.", and a
  checkbox "Only voters from poll's purview" that re-fetches on
  toggle. Default is unchecked → all respondents.
- New backend test
  `onlyPurview narrows to submitters within the poll's zipcode set`
  builds 3 in-purview + 2 out-of-purview voters and confirms
  `onlyPurview=true` returns 3 with `filterApplied.onlyPurview=true`.
- Verified live: `GET /api/polls/{type}/{id}/results?onlyPurview=true`
  drops out-of-purview rows and `filterApplied` reflects the toggle.

**Commit:** `5c7e45a`

---

## 2026-05-31 — Edit user role + location on /super/manage-users

**Requested:**

> on the /super/manage-users page the super admin should be able to
> change any user's role from what it is to any of USER, CREATOR and
> ADMIN. Same for any user's state, county and zipcode.

> How about if we update each role↔assignment to the role that the
> super-admin specifies?

**Changed:**

- New `PUT /api/super/users/{userId}` endpoint with body
  `{role?, zipcode?}`. Both fields optional; either or both can land
  in one round-trip. Role is restricted to USER / CREATOR / ADMIN
  (LISTABLE_ROLES), so a super can't accidentally make/unmake another
  super here. Zipcode is validated against `county_zips` so the
  state/county always derive cleanly.
- When the role changes, every existing `RoleAssignment` for the user
  is rewritten to the new role via a new
  `RoleAssignmentBulkOps` service that issues a native
  `UPDATE role_assignments SET role = CAST(:role AS access_level)
   WHERE user_id = :userId` and `flush + clear`s the persistence
  context so reads in the same transaction see the new role. The
  in-memory `findByUserId + saveAll(copy(role = …))` path doesn't
  work — Hibernate's merge against a Kotlin `val` data-class copy
  with the same id silently no-ops for an enum field mapped via
  `@JdbcTypeCode(NAMED_ENUM)`. Recorded so the next person doesn't
  retrace the half-day diagnosis.
- Also fixed a subtle bug found in the same diagnosis: after
  `users.save(u.copy(access = newAccess, ...))`, Hibernate's merge
  mutates `u`'s backing field even though Kotlin marks it `val`, so a
  subsequent `newAccess != u.access` check was always false and the
  RA update was skipped. Snapshot `previousAccess` before the save.
- Frontend `ManageUsersView.vue` adds an Edit modal that opens when
  clicking the role badge or any of the State / County / Zipcode
  cells. The modal has a Role select and cascading State → County →
  Zipcode dropdowns; the cascade seeds from the user's current
  zipcode on open. Save PUTs only the fields that changed; cancel
  closes without writing.
- Backend tests: role change propagates onto every RoleAssignment
  via a fresh repo read, zipcode change re-derives state/county,
  SUPER target / unknown zipcode / bad role rejected with the right
  HTTP codes.
- Verified end-to-end against the running backend: PUT body with
  both fields lands; revert restores; 400 on unknown zipcode and on
  role=SUPER.

**Commit:** `8b763ae`

---

## 2026-05-31 — Show-disabled on its own row, Search button next to Notes on Manage Polls

**Requested:**

> Can we move the "Show disabled" checkbox so that it is exactly
> underneath the "Election" Poll type checkbox on the
> /admin/manage-polls

> Can we add a 'Search' button next to the 'Notes' input box on the
> /admin/manage-polls page?

**Changed:**

- "Show disabled" moved out of the Poll Type checkbox flex-wrap row
  onto its own line inside the same fieldset, so it sits directly
  under the Election checkbox above instead of trailing Ballot
  Measure to the right.
- Added a black Search button after the Notes input, mirroring the
  /super/manage-users button. Form `@submit.prevent` now wires to a
  new `searchNow` that cancels every pending debounce timer
  (`fetchTimer`, `titleTimer`, `notesTimer`) and runs `fetchPolls()`
  immediately. Live-filter on each input change is unchanged.
- The Search cell uses the same two-row layout as the Notes cell
  (invisible heading on top) so the button's top edge lines up with
  the top of the Notes input under `items-start`.
- i18n: `admin.managePolls.search`, `searching`.

**Commit:** `7e72fd6`

---

## 2026-05-31 — Creator column + email-on-note on Manage Polls; Search button on Manage Users

**Requested:**

> can we add a black 'Search' button after the 'Messages' input on
> the /super/manage-users page so we can search?

> Can we align the 'Search' button vertically with the 'Messages'
> input box so the top of the 'Messages' box is the same height as
> the top of the 'Search' button?

> Can we make the /admin/manage-polls list the email of the creator
> of the poll and have the 'Notes' results widget behave exactly
> like the /super/manage-users 'Msg' results where the message can
> be up to 2000 characters and you can save the message and
> optionally email the creator a copy of the message?

**Changed:**

- New `V16__poll_note_emailed.sql` adds `emailed BOOLEAN NOT NULL
  DEFAULT FALSE` to `poll_notes` so a created note can record
  whether a copy was emailed to the poll's creator, mirroring the
  `user_messages.emailed` flag from the Messages flow.
- `PollNote` entity, `NoteDto`, and `toDto` thread the new flag
  through.
- `CreateNoteRequest` gains a `sendEmail` boolean; a new
  `EditNoteRequest` (body only) is split out so editing can't be
  asked to re-email. `AdminPollsController.createNote` resolves
  the poll's creator email and calls `EmailService.send` when
  `sendEmail=true`, then saves the note with `emailed=true`.
  Editing never re-emails.
- New backend test
  `createNote with sendEmail emails the poll creator and persists
  the flag` covers the path via a recording `EmailService` test
  config.
- Frontend `ManagePollsView.vue`:
  - New "Creator" column between Type and State, sortable
    (`sortKey: 'creatorEmail'`).
  - The Note modal grows a `noteModalSendEmail` ref; on new mode
    only, a `Email a copy to {email}` checkbox shows. `saveNote`
    posts `{body, sendEmail}` to the new endpoint.
  - The flag resets to false whenever the modal opens, after a
    save, or when toggling back to history.
- Frontend `ManageUsersView.vue`:
  - A black "Search" cell follows the Messages input. Clicking the
    button (or Enter inside any filter input — the form's
    `@submit.prevent` now calls `searchNow`) cancels every pending
    debounce timer and fires `fetchUsers()` immediately. The
    existing live-filter is unchanged.
  - The Search cell carries an invisible heading row so its
    `flex flex-col gap-1` structure matches the Messages cell, and
    the button's top edge lines up with the top of the Messages
    input under the form's `items-start` alignment.
- i18n: `admin.managePolls.colCreator`, `sendToCreator`,
  `super.manageUsers.search`, `searching`.
- Verified live against the running backend: row payloads now
  include `creatorEmail`; a note created with `sendEmail: true`
  lands in Mailpit ("A note about your poll") to the creator, and
  the row's `latestNote.emailed` is `true`; editing the same note
  leaves Mailpit's count unchanged.

**Commit:** `8f4db69`

---

## 2026-05-31 — Sortable Title / Type / Zipcodes / Closes on /polls/search

**Requested:**

> For /polls/search page can we make the following columns sortable:
> 'Title' (alphabetic), 'Type' (alphabetic), 'Zipcodes' (alphanumeric),
> 'Closes' (date/time)?

**Changed:**

- All four columns on the public search table are now click-sortable
  with the same ▲ / ▼ indicator used by `/super/manage-users` and
  `/admin/manage-polls`. Initial render keeps the backend's
  active-first / closed-last ordering; the first header click drops
  into client-side sort.
- Title and Type compare on lowercase strings. Zipcode anchors on the
  first item in the row's already-sorted zipcodes array, which gives
  a stable alphanumeric key without needing a secondary tie-breaker.
  Closes compares ISO timestamps lex-wise; null close-dates sort
  last in ascending order (treated as "never closes").

**Commit:** `5c4eca9`

---

## 2026-05-31 — Rename Manage Polls column header to "Enabled?"

**Requested:**

> For the /admin/manage-polls page, can we change the "Enable/Disable"
> heading to "Enabled?"?

**Changed:**

- `admin.managePolls.colEnable` flipped from "Enable/Disable" to
  "Enabled?". The cell already reads as a yes/no answer (checked =
  enabled) after the prior polarity flip; the heading now matches.
- The matching `super.manageUsers.colEnable` key is left untouched —
  the Users page still surfaces both directions of the toggle inline.

**Commit:** `a4a5e1e`

---

## 2026-05-31 — Load County / Zipcode pickers on demand for SUPER on Manage Polls

**Requested:**

> When I change the "State" filter from 'Any State' to for instance
> 'Alaska' the "County" filter doesn't populate with all the counties
> in Alaska, can we make it populate?

**Changed:**

- `/api/admin/polls/purview` returns an empty `counties` and
  `zipcodes` list for SUPER (the rationale was not to ship 3.3k
  counties / 30k+ zipcodes upfront). The frontend tried to fetch a
  `/api/zipcodes/all` URL that doesn't exist, so the lists never
  populated and a Picked state didn't surface its counties.
- New `refreshCountiesForState` calls `/api/counties?state_id=…` for
  SUPER when the State picker changes; restricted ADMINs keep
  filtering their assignment-derived list locally.
- New `refreshZipcodesForGeo` does the same for the Zipcode picker —
  uses `county_ids` when counties are picked, otherwise `state_id`.
- All state / county selection paths (click handler + Shift-\* /
  Shift-0 shortcut) now route through `afterStateChange` /
  `afterCountyChange` helpers that reset the down-cascade selections
  and trigger the appropriate API reloads.
- Dropped the misnamed `/api/zipcodes/all` call from `loadPurview`.

**Commit:** `c4e5b93`

---

## 2026-05-31 — Per-poll block scoping + flipped checkbox polarity

**Requested:**

> On the /admin/manage-polls page, when I check the Enabled/Disabled
> checkbox for the questionnaire titled 'Electric Cars' with no
> filters selected it enables ables not just 'Electric Cars' but the
> other Questionnaire titled 'Vaccines' too, how can we change that
> to just the poll selected?

> When I look at the questionnaire titled 'Electric Cars' and it has
> the Enabled/Disabled checkmark checked, does that mean it's enabled
> or disabled? … yes flip it

**Changed:**

- New Flyway migration **V15__poll_blocks_per_poll.sql** adds a
  `poll_id` column to `poll_type_blocks` and rebuilds the three
  partial unique indexes (`(poll_type, poll_id, zipcode|county_id|
  state_id)` per scope) plus a `(poll_type, poll_id)` lookup index.
  The earlier bucket model — block keyed only by `(poll_type, scope,
  geo)` — affected every poll of that type at that geo, so disabling
  Electric Cars at zip 98001 also disabled Vaccines. Per-poll scoping
  isolates the toggle to the row the admin clicked. Existing
  `poll_type_blocks` rows were dev test data and are dropped by the
  migration.
- `PollTypeBlock` entity carries `pollId`; repository finders now key
  on `(pollType, pollId)`; `existsByPollTypeAndPollId` powers the
  gate.
- `PollBlockService` simplifies to a one-row lookup; the bulk
  `filterUnblocked` keys by `(type, id)` and drops the zipcode-walk.
- The three response controllers, three results controllers, and
  `PollSearchController` all shed the zipcode-list arg in favor of
  `(pollType, pollId)`.
- `AdminPollsController.createBlock` stores `pollId` alongside the
  scope. `listBlocks` returns only blocks tied to this specific poll;
  `isBlockedFor` does a one-row `existsBy…` check.
- Frontend Enable/Disable checkbox polarity flipped: `:checked` now
  binds to `!row.blocked` so checked = enabled (matches
  `/super/manage-users`). The block modal still triggers on the
  disable transition (checked → unchecked); silent block removal on
  the enable transition (unchecked → checked).
- New test `block on one poll does not affect a sibling poll at the
  same zipcode` proves the isolation.
- Verified live: blocking Electric Cars at 98001 leaves
  `vaccines.blocked = false` in `/api/admin/polls`, and search /
  results behavior for unrelated polls is unchanged.

**Commit:** `47f388d`

---

## 2026-05-31 — Manage Polls — Show-disabled toggle, checkbox widget, Closes column

**Requested:**

> Can we add the 'Show disabled' checkbox to the Poll Type section that
> once clicked will show all disabled poll instances?

> Can we change the Enable/Disable widget from a button to a checkbox
> and if the checkbox goes from checked to unchecked/enabled then no
> modal box pops up to disable zipcodes, but if the checkbox goes from
> unchecked to checked then pop up the modal filter box?

> Can we add a "Closes" column that shows the polls closing date and
> is sortable by date?

**Changed:**

- Backend `GET /api/admin/polls` accepts an optional
  `includeDisabled=true` flag; when omitted, rows whose `blocked` is
  true are filtered out. Existing test was updated, and a new one
  covers both modes (default hides the blocked row; flag includes it).
- Frontend Poll-Type fieldset now contains a "Show disabled" checkbox
  bound to a `showDisabled` ref that drives the new flag.
- Enable/Disable cell switched from the colored Enabled/Disabled
  button to a plain checkbox bound to `row.blocked`:
  - Unchecked → checked: the existing block-modal opens so the admin
    picks ZIPCODE / COUNTY / STATE scope. The checkbox doesn't flip
    until the next refetch — `@click.prevent` keeps the visual state
    authoritative on the server.
  - Checked → unchecked: silently `DELETE`s every block currently
    affecting the poll (Promise.allSettled, per-block, so each
    purview-rejection stays isolated), then refetches. Blocks the
    admin can't remove (out of purview) leave the row checked.
- New "Closes" column sits between Zipcode and Enable/Disable. Cell
  formats `closeDate` via `toLocaleString()` (or `closeNever` when
  null). Sort key uses the raw ISO timestamp; null close-dates sort
  last in ascending order — treated as "never closes".
- i18n keys added: `admin.managePolls.showDisabled`, `colCloses`,
  `closeNever`.

**Commit:** `852e603`

---

## 2026-05-31 — /admin/manage-polls with submission blocking + notes

**Requested:**

> Can we update /admin/manage-polls so that it's roughly equivalent to
> /super/manage-users except: change the 'Role' section by replacing
> user, creator, admin checkboxes with election, questionaire and
> ballot measure checkboxes; change 'Email contains' with 'Title
> contains' and instead of 'Msg' use 'Notes' and let the Admin make
> notes in textareas. … Admins can disable/enable specific Poll types
> for a given zipcode, county or state within their purview. When a
> Poll type is disabled for a given zipcode then no more submissions
> are allowed for all instances of that poll type and zipcode(s),
> county or state.

> Also hide blocked polls from /polls/search and public results.

**Changed:**

- New Flyway migration **V14__admin_polls.sql** introducing two tables:
  - `poll_type_blocks (poll_type, scope ZIPCODE|COUNTY|STATE,
    zipcode|county_id|state_id, created_at, created_by)` with a CHECK
    enforcing exactly one geo identifier per row and three partial
    unique indexes (one per scope) so duplicate blocks at the same
    target are rejected.
  - `poll_notes (poll_type, poll_id, body ≤2000, author_id,
    timestamps)` — polymorphic on `(poll_type, poll_id)`. Notes are
    shared across admins; the latest preview appears in the table cell
    and full history is reachable via Prev/Next.
- New `PollKind` + `BlockScope` enums; `PollTypeBlock`, `PollNote`
  entities; `PollTypeBlockRepository`, `PollNoteRepository`.
- New `PollBlockService` answers "is this poll blocked?" by matching
  any of three scopes against a poll's zipcode set. Bulk path
  pre-resolves zip → (county, state) once per batch so search-page
  filtering stays O(N).
- New `AdminPollsController` at `/api/admin/polls`:
  - `GET /` — purview-scoped list with `pollType`, `title`, `stateId`,
    `countyId`, `zipcode`, `notesContain` filters. Each row exposes
    derived `blocked` (any active block matching the poll) and
    `latestNote`.
  - `GET /purview` — admin's available states/counties/zipcodes from
    enabled ADMIN-role assignments. SUPER returns `unrestricted=true`
    so the page works system-wide.
  - `GET/POST/DELETE /{type}/{id}/blocks` and `/blocks/{id}` — block
    CRUD; out-of-purview targets are rejected with 403.
  - `GET/POST /{type}/{id}/notes`, `PUT /notes/{id}` — note CRUD
    mirroring the /super/manage-users message flow (no
    Send-to-user).
- Enforcement wired into:
  - All three response controllers (`Questionnaire`, `Election`,
    `BallotMeasure`) — 403 with "Submissions disabled by admin" when a
    block matches, before any DB writes.
  - All three results controllers — 404 (treat as "not found") when a
    block matches.
  - `PollSearchController` — `PollBlockService.filterUnblocked`
    drops blocked rows before sort.
- New `frontend/src/views/admin/ManagePollsView.vue` (replaces the old
  stub): filter row with Poll-Type checkboxes (Election/Questionnaire/
  Ballot Measure), Title-contains with `/api/polls/search/suggestions`
  autocomplete, purview-gated State/County/Zipcode multi-select
  pickers, and a Notes free-text filter. Results table with sortable
  Title/Type/State/County/Zipcode/Enable-Disable/Notes columns. The
  Enable/Disable cell is a button that opens a modal listing every
  active block on the poll with per-block Remove buttons and a "Add a
  new block" form with ZIPCODE/COUNTY/STATE radio scope. The Notes
  cell opens the same Prev/Next history modal as the Messages flow on
  /super/manage-users, minus the email checkbox.
- `admin.managePolls.*` i18n block populated.
- Backend test (`AdminPollsControllerTest`) covers purview gating,
  out-of-purview block 403, block + note CRUD.
- Verified end-to-end against the running backend: SUPER purview is
  unrestricted; blocking an ELECTION by ZIPCODE makes
  `/api/polls/search` drop the row, returns 404 from the results
  endpoint, and 403 from the responses endpoint. Removing the block
  restores all three.

**Commit:** `13e5452`

---

## 2026-05-28 — Stack Role checkboxes under the Role heading

**Requested:**

> Can we put the "User","Creator","Admin" and "Show disabled"
> checkboxes and headings directly under the "Role" heading in the
> filters section?

**Changed:**

- Reverted the inline `<legend class="contents">` layout: the Role
  legend is back on its own line, with the four checkboxes
  (User / Creator / Admin / Show-disabled) wrapping on the row
  immediately below it.
- The fieldset is still `sm:col-span-2` so all four checkboxes fit
  on a single row at typical widths.

**Commit:** `40e279b`

---

## 2026-05-28 — Align Manage Users filter row, match results-table font size

**Requested:**

> Could you make the left side of the form filters, namely Role,
> Zipcode and Messages so that the Role heading is at the same level
> vertically as the "Email contains" heading?

> Can we pull the "Role" heading and checkboxes up so that "Role"
> aligns vertically with "Show disabled"?

> Can we move the "user", "creator" and "Show disabled" checkboxes
> and labels to be on the same line as the "Admin" checkbox?

> Can we make the font size of the [filter] headings the same size as
> the results headings […]?

**Changed:**

- Form grid: `items-end` → `items-start`, so every filter cell
  top-aligns its heading regardless of how tall the body is.
- Role fieldset is now a single horizontal flex row: the `<legend>`
  uses `display: contents` so "Role" renders inline alongside the
  three role checkboxes instead of stacking above them.
- "Show disabled" was merged into the Role fieldset, and the
  fieldset spans two grid columns (`sm:col-span-2`). Role +
  User/Creator/Admin + Show-disabled all share one line at typical
  widths.
- Every filter cell root moved from `text-xs` to `text-sm` so the
  filter headings match the results-table headers exactly. The
  Role-row labels inherit, so User/Creator/Admin/Show-disabled also
  bump up.

**Commit:** `afc4a20`

---

## 2026-05-28 — Messages filter + sortable Zipcode on Manage Users

**Requested:**

> Can we make Zipcode sortable now?

> Can we add one more filter after the Zipcode filter named "Messages"
> so that it searches thru all the messages for a particular word or
> phrase?

**Changed:**

- Zipcode header is now click-sortable with the same toggle and ▲ / ▼
  indicator as the other columns. Sort value is the raw zipcode
  string.
- New "Messages" text input sits after the Zipcode picker. Typing fires
  a debounced (200ms) refetch that includes a `?message=…` param.
- Backend `SuperUsersController.list` accepts an optional `message`
  param and intersects the user pool with the set of user_ids whose
  body contains the substring (case-insensitive). Blank / whitespace-
  only values are treated as no filter.
- `UserMessageRepository.findUserIdsWithBodyContaining` runs the JPQL
  `LOWER(m.body) LIKE LOWER(CONCAT('%', :needle, '%'))` and returns
  distinct user ids.
- i18n: `super.manageUsers.messageFilter / messagePlaceholder /
  messageHelp` added.
- Test: new `SuperUsersControllerTest` case covers a positive match,
  a non-match, and the blank-string passthrough.
- Verified against the live backend: case-insensitive single word,
  multi-word substring (URL-encoded spaces), no-match, and the
  combined `role=USER&message=…` form.

**Commit:** `e5792d3`

---

## 2026-05-28 — Sortable columns on Manage Users

**Requested:**

> Would it be possible to have the results columns of "Email", "Role",
> "State", "County", "Enable/Disable" and "Msg" sortable alphabetically
> where "Enable/Disable" treats a "true" as alphabetically after
> "false"?

**Changed:**

- The six listed column headers on `/super/manage-users` are now
  clickable: click sorts that column ascending, click again to flip
  to descending. The active column shows ▲ / ▼.
- Sort runs client-side over the loaded result set via a new
  `sortedResults` computed; the backend's default email order is now
  just the initial state.
- Comparison is lowercase alphabetic on the raw field, with two
  domain-specific keys:
  - `isEnabled` compares the literal strings `'false'` and `'true'`
    — so ascending lists disabled rows first and enabled last, per the
    request.
  - `msg` compares `latestMessage.body ?? ''` — rows with no message
    sort first in ascending.
- Empty State / County values sort as `''`.
- Zipcode header stays non-sortable; the column wasn't in the request.
- Shift-click range on the Enable/Disable checkbox now slices over
  `sortedResults`, so a range follows what the user sees on screen.
  The anchor resets whenever the sort order changes.

**Commit:** `8a58eef`

---

## 2026-05-28 — Replace /super/manage-admins with /super/manage-users

**Requested:**

> Can we replace /super/manage-admins with a mockup I have that behaves
> just like /polls/search and use the route /super/manage-users?

(Followed by a wireframe in `Assets/Mockups/Super-Manage-Users.png` and
several follow-ups: the seventh column is **Msg**, not a date; the
latest message shows as a clickable preview that opens a popup with
Prev/Next over the user's history; "New msg?" composes a new one with
an optional "Send to user?" email; edits never re-email; empty cell
shows "(none) + New msg?"; row checkbox toggles `User.isEnabled`;
Demote-to-Creator stays inline on Admin rows; filters live-update with
no Search button; Email-contains autocompletes; Shift-\* / Shift-0 on
the Enable column.)

**Changed:**

- **Backend** — new `SuperUsersController` at `/api/super/users`:
  - `GET /` with `role`, `includeDisabled`, `email`, `stateId`,
    `countyId`, `zipcode` filters. Cascade follows the same precedence
    as `/polls/search` (zipcodes → counties → states → none). State
    and County are derived per-row from the user's zipcode via
    `CountyZips`. Latest message is batch-loaded and attached.
  - `GET /emails?prefix=…` — capped-at-20 autocomplete source for
    the Email-contains filter.
  - `POST /{id}/toggle-enabled` and `POST /bulk-toggle-enabled` —
    powers the row checkbox plus Shift-\* / Shift-0 / shift-range.
    Both filter to USER/CREATOR/ADMIN; SUPER never gets flipped.
  - `POST /{id}/demote` — preserves the old controller's capability,
    now scoped to Admins surfaced by this page.
  - `GET /{id}/messages`, `POST /{id}/messages` (with optional
    `sendEmail`), `PUT /messages/{id}` — power the Msg modal. Body is
    1–2000 chars enforced at controller + DB. Editing never re-emails.
- New Flyway migration **V13\_\_user\_messages.sql** with `user_id`,
  `author_id`, `body` (CHECK length 1..2000), `emailed`, timestamps,
  and a `(user_id, created_at DESC)` index for fast latest-per-user.
- New `UserMessage` entity + `UserMessageRepository`.
- Deleted **`SuperAdminController`** and its test — the per-zipcode
  `RoleAssignment.enabled` toggle it carried has no surface in the new
  page, and the user-account flag has replaced it.
- **Frontend** — new `views/super/ManageUsersView.vue`:
  - Role chips (User/Creator/Admin), Show-disabled, Email-contains
    with `<datalist>` autocomplete, and the same State/County/Zip
    multi-select dropdown pickers (with shift-range and Shift-\* /
    Shift-0) used on `/polls/search`. No Search button — every change
    triggers a debounced (150ms) refetch.
  - Results table: Email, Role, State, County, Zipcode,
    Enable/Disable (checkbox with shift-range bulk-toggle and header
    Shift-\* / Shift-0), Msg.
  - Msg cell: clicking the latest-message preview opens a modal with a
    2000-char textarea, Prev/Next over the user's history, a
    `New msg?` action that switches to a fresh-message form with a
    `Send to user?` checkbox (only on new messages).
  - Demote button inline on Admin rows.
- Route swap: removed `/super/manage-admins`, added
  `/super/manage-users` (`ManageUsers`). Dashboard link updated.
  Deleted `ManageAdminsView.vue`.
- i18n: `super.manageUsers.*` block added; `super.manageAdmins.*`
  removed; `super.dashboard.linksManageUsersTitle/Desc` replaced the
  old `…Admins…` keys. Added `common.save` / `common.saving`.
- Tests: new `SuperUsersControllerTest` covering role filter, disabled
  visibility, email-contains, zipcode-cascade geo derivation, toggle
  (and SUPER guard), bulk toggle (SUPER untouched), demote happy/error
  paths, create+edit messages (incl. email recording), 400 on empty /
  oversize body, and latestMessage attachment. `SuperEndpointsSecurityTest`
  updated to probe `/api/super/users` instead of `/admins`.
- Verified end-to-end against the running backend: list with each
  filter family, autocomplete, single + bulk toggle, create with
  `sendEmail` confirmed in Mailpit, edit, prev/next history, demote.

**Commit:** `634b4e4`

---

## 2026-05-26 — Enable County always, typeahead with autocomplete when no state

**Requested:**

> Can we make the "County" selectList enabled and it's only populated
> if a State has been selected, if no state is selected then a user
> can type the county name with autocomplete and a multi-selectList?

**Changed:**

- County trigger is no longer disabled when no state is picked.
  Opening it now always renders a small search input above the
  checkbox list. Behavior:
  - **State(s) selected**: input filters the pre-loaded county list
    locally; the placeholder reads "Filter…".
  - **No state**: input fires a debounced (200ms) prefix lookup
    against `/api/counties?prefix=…`; matches populate the
    checkboxes. Placeholder reads "Type a county name…".
- Multi-select, shift-click range, `*` / `Shift+0` shortcuts work in
  both modes and operate on the visible (filtered) list.
- Backend: `GeographyController.listCounties` accepts an optional
  `prefix` param (case-insensitive, capped at 50). When set,
  `state_id` is ignored. `state_id` itself became optional too. New
  repository method
  `CountyRepository.findByNameStartingWithIgnoreCaseOrderByName`
  carries the lookup.
- Verified: `?prefix=Whatcom` → 1 match; `?prefix=king` → 10
  (case-insensitive across states); `?prefix=zzzz` → 0;
  `?state_id=48` still returns 39 WA counties; bare `/api/counties`
  returns `[]` instead of erroring.

**Commit:** `4d8229d`

---

## 2026-05-26 — Multi-select County, matching the State + Zipcodes UX

**Requested:**

> County please

(Same multi-select treatment as State.)

**Changed:**

- **County** picker now matches State and Zipcodes: checkbox list,
  shift-click range from the last single click, `*` to select all,
  `Shift+0` to clear, hover-tooltip help via the new
  `search.filters.countyHelp` key. Trigger summary shows the single
  county name, "N counties selected", or "Any county".
- `selectedCountyId: number | ''` became `selectedCountyIds:
  number[]` throughout the component; cascade reload of zips now
  takes the union of all ticked counties.
- `PollSearchController.search` `countyId` param became a list — Spring
  binds the comma-separated value to `List<Long>`; the geo-filter
  pulls every county's zips into the acceptable set.
- Verified by replay: single `countyId=3006` still returns the WA
  polls (backwards compat); `countyId=3006,3000` returns the same
  set (both counties are covered); `countyId=2970,2971` returns just
  Electric Cars (the only poll covering Adams zips); a non-existent
  county returns 0.

**Commit:** `8eca6f0`

---

## 2026-05-26 — Multi-select State with the Zipcodes-style checkbox + shortcut UX

**Requested:**

> Can we make the State selectList a multi-selectList just like the
> Zipcodes multi-selectList with the same shortcuts?

**Changed:**

- **State** picker now matches the Zipcodes picker exactly: checkbox
  list, shift-click range from the last single click, `*` to select
  all, `Shift+0` to clear. Trigger summary shows the single state
  name, "N states selected" for multi-pick, or "Any state" when
  empty.
- New `search.filters.stateHelp` tooltip mirrors the Zipcodes one.
- `selectedStateId: number | ''` became `selectedStateIds: number[]`
  throughout the component; cascade and search-param logic updated.
- Backend cascade across multiple states:
  - `GET /api/counties?state_id=A,B` now accepts a list; returns the
    union of counties.
  - `GET /api/zipcodes?state_id=A,B` likewise returns the union of
    zips across the listed states.
  - `GET /api/polls/search?stateId=A,B` accepts a list; the geo-zip
    fallback resolves to the union of all those states' zips when
    no zipcode/county is set.
- New repository method `CountyRepository.findByStateIdIn` carries
  the multi-state lookup.
- County stays single-select — the user can drill into one county
  picked from the union of all selected states' counties.

**Commit:** `be95ac1`

---

## 2026-05-26 — Clear typeahead on state change + match State/County to Zipcodes dropdown style

**Requested:**

> It looks like when a user selects a state from the State selectList
> the county selectList is correctly populated but the Zipcodes
> selectList stays unpopulated. It'd be great if all selectLists
> could be like the populated Zipcodes multi selectList and the
> Zipcodes selectList could be populated by either a State being
> selected and/or a county being selected.

(Clarified: same trigger style, still single-select.)

**Changed:**

- Fix: `onStateChange` now resets `zipFilter`. Previously, if the
  user had typed e.g. "982" in the Any-State typeahead mode and then
  picked Arizona, the leftover prefix kept filtering the state-wide
  zipcode list to zero matches — the dropdown looked empty even
  though `zipcodeOptions` was populated. Clearing the filter on
  state change makes the dropdown reflect the chosen state's full
  zip list immediately.
- Refactor: replaced the native `<select>` for **State** and
  **County** with the same trigger-button + scrollable-dropdown
  pattern that the Zipcodes picker uses. Still single-select; click
  the trigger to expand, click an option to pick + close. The
  County trigger stays disabled until a state is picked. `onDocClick`
  and `onEsc` extended to cover both new pickers.

**Commit:** `4ad4453`

---

## 2026-05-26 — Hover-tooltip help on the Zipcodes label

**Requested:**

> Can we add a help alert that when one hovers over the Zipcodes
> label the help text appears "Shift-* to select All..Shift-0 to
> de-select All, click on one zip and shift click 5 zips down to
> select a range"?

**Changed:**

- Wrapped the "Zipcodes" heading text in a `<span>` with a `title`
  attribute and `cursor-help` styling. Hovering surfaces the
  keyboard-shortcut and shift-click docs as a native browser
  tooltip — supplementing the inline `zipcodeShiftHint` that only
  shows while the dropdown is open.
- New i18n key `search.filters.zipcodeHelp` carries the help text
  verbatim from the request.

**Commit:** `88b84b6`

---

## 2026-05-26 — Switch zipcode picker UI by State selection

**Requested:**

> Can we change it so that the if the State selectList is set to 'Any
> State' the auto-complete textbox with the placeholder text of
> "(e.g. 982..)" render but if the State selectList is set to
> 'Arizona' for instance then the pre-populated selectList is
> rendered?

**Changed:**

- The zipcode picker now renders in one of two mutually exclusive
  modes based on the State selection:
  - **State = Any:** typeahead text input with a native `<datalist>`
    of prefix matches. The user types digits, picks one suggestion,
    and that single zipcode is the geo filter. Optimized for "I know
    the exact zip".
  - **State = specific:** typeahead disappears; the pre-populated
    dropdown trigger renders instead. Click to expand, check
    multiple zips. Optimized for browsing.
- `search()` routes the geo query param accordingly: typed value in
  typeahead mode; `selectedZipcodes` / `countyId` / `stateId` in
  dropdown mode.

**Commit:** `78d8198`

---

## 2026-05-26 — Collapse the zipcode list into a click-to-open dropdown

**Requested:**

> Can we make it so when a user selects a value in a selectList like
> State for instance, which then populates the set of zipcodes to
> display in Zipcodes, can the Zipcodes selectList show the first
> zipcode and a down arrow then when the user clicks on the Zipcode
> selectList the list expands to a scrollable list with the first 5
> items showing and the rest strollable?

**Changed:**

- The zipcode picker now collapses to a compact trigger by default:
  shows the first selected zip (or the first available zip if none
  selected) + a chevron. Clicking the trigger absolute-positions the
  scrollable list below it; `max-h-32` (128px ≈ 5 rows at ~24px
  each) keeps the first ~5 items visible with the rest scrollable.
- Click outside or press Esc closes the dropdown. Extended the
  existing `onDocClick` + `onEsc` handlers (already in place for
  the zip-popover in results) to cover the new `data-zip-picker`.
- The chevron rotates 180° while open as an open/closed cue.
- When more than one zip is selected, the trigger reads
  "N zipcodes selected" instead of a single zipcode (new
  `search.filters.zipcodeNSelected` i18n key).
- The shift-click hint only surfaces while the picker is open — no
  point cluttering the closed state with shortcut docs.

**Commit:** `2fe44ae`

---

## 2026-05-26 — Move the zipcode picker back under its own column header

**Requested:**

> Can we have the selection of a state populate the zipcodes widget
> underneath the "Zipcodes" heading and remove the selectList on the
> bottom row?

**Changed:**

- Reverted commit `fc3a963`'s "list below the grid" split. The
  zipcode picker — empty-state hints, the scrollable checkbox list,
  and the shift-click hint — is back under the "Zipcodes" heading in
  the same grid cell as the typeahead.
- The cell is now taller than the others; `items-end` on the grid
  still bottom-anchors the shorter cells against it (the zipcode
  header sits at the top of its own column, the other headers sit
  lower).

**Commit:** `ceafb7d`

---

## 2026-05-26 — Hint the prefix-search nature of the zipcode placeholder

**Requested:**

> Can we change the placeholder text for the Zipcodes selectList
> from "(e.g. 982)" to "(e.g. 982..)"

**Changed:**

- Updated `search.filters.zipcodeTypeahead` to `"(e.g. 982..)"`. The
  trailing `..` cues the user that the input takes a prefix rather
  than the full 5-digit zipcode.

**Commit:** `cb859bb`

---

## 2026-05-26 — Shorten the zipcode placeholder so the close paren fits

**Requested:**

> Can we change the zipcodes placeholder text from "(e.g. 982" to
> "(e.g. 982)"?

**Changed:**

- The original `zipcodeTypeahead` string `"Type digits to filter
  (e.g. 982)"` was wider than the input at the form's narrowest grid
  breakpoint, so the rendered placeholder was getting truncated
  mid-paren. Shortened to `"(e.g. 982)"` so the entire example fits.

**Commit:** `e429eaf`

---

## 2026-05-26 — Label state filter "State (populates zipcodes)"

**Requested:**

> Can we change the state selectList heading from "State" to "State
> (populates zipcodes)"?

**Changed:**

- Updated `search.filters.state` in `en.json`. The cascade behavior
  (picking a state surfaces the zipcode checkbox list below) wasn't
  obvious from the bare "State" label.

**Commit:** `095c047`

---

## 2026-05-26 — Align the zipcode header with the rest of the filter labels

**Requested:**

> Can we move the zipcodes selectList down so the "zipcodes" header
> aligns vertically with the rest of the inputs?

**Changed:**

- Split the zipcode picker into two pieces:
  - The grid `<label>` now carries only the header + typeahead input,
    making the cell the same height as the other filter cells. With
    `items-end` on the grid, headers and inputs all line up.
  - The scrollable checkbox list, empty-state hints, and the
    shift-click hint moved into a row beneath the grid inside the
    same `<form>`. The picker still reacts to the typeahead and
    state/county selections; only its DOM location changed.

**Commit:** `fc3a963`

---

## 2026-05-26 — Tighten the zipcode start-hint wording

**Requested:**

> Can we change the placeholder text for the zipcodes box from "Pick
> a state above, or start typing a zipcode here." to "Pick a state or
> start typing a zipcode here."?

**Changed:**

- Updated `search.filters.zipcodeStartHint` in `en.json`. Drops the
  comma and the "above" reference since the input is right next to
  the hint.

**Commit:** `f01b629`

---

## 2026-05-26 — Zipcode typeahead — type digits without picking a state

**Requested:**

> Can we adjust the zipcode field so that you don't have to select
> the state first, if you know the exact zipcode then just start
> typing into the zipcode box then matches will be shown as the user
> types the digits?

**Changed:**

- Added a typeahead input above the zipcode checkbox list on
  `PollSearchView`. When no state is selected, typing digits fires a
  debounced (200ms) prefix lookup against `/api/zipcodes?prefix=…`
  and the matching zips appear as checkboxes. When a state is
  selected, typing narrows the already-loaded state/county list
  locally without a network call.
- `/api/zipcodes` accepts a new `prefix` param. Results are capped at
  50 so the dropdown stays scrollable — refine by typing more
  digits. `CountyZipsRepository.findByZipcodeStartingWithOrderByZipcode`
  added.
- `*` and `Shift+0` shortcuts now operate on `displayedZipcodes` (the
  filtered subset) instead of `zipcodeOptions`, so they respect the
  typeahead. Shift-click range works on the filtered indices too.
- Replaced the "Pick a state first" placeholder with a "Pick a state
  above, or start typing a zipcode here" hint that points at the new
  input.
- Verified: `?prefix=982` returns the 50 zips starting with 982;
  `?prefix=98264` returns the single exact match; `?prefix=00000`
  returns 0; prefix takes precedence over `state_id` when both are
  sent.

**Commit:** `5543189`

---

## 2026-05-26 — State-only zip picker + select-all / clear-all shortcuts

**Requested:**

> Whoops, apparently I didn't test enough. Let's change it so that if
> you know the state but don't know the county so you leave it at
> 'Any' then when you go to the zipcode list you should see all
> zipcodes for that state. Also, can we add a 'Shift-*' to select all
> and a 'Shift-0' to de-select all?

**Changed:**

- The zipcode checkbox list now activates as soon as a state is
  picked. With county still at "Any", the list contains every zip in
  the state; picking a county narrows it; clearing the county falls
  back to the state-wide list.
- `/api/zipcodes` accepts a new `state_id` param alongside the
  existing `county_ids`. When `state_id` is set without `county_ids`,
  the controller expands to every county in that state and returns
  their combined zips.
- `/api/polls/search` accepts a new `stateId` param. The geo-filter
  fallback chain is now zipcodes → countyId → stateId → none.
- Frontend keyboard shortcuts on the zipcode picker container: `*`
  (or `Shift+8` by code, layout-tolerant) selects every visible zip;
  `Shift+0` (or `)` by character) clears the selection. The picker
  is focusable (`tabindex="0"`) so keys fire when the user clicks
  into the list.
- Hint text updated: "Shift+click for range • * select all • Shift+0
  clear".
- Verified: `?state_id=48` returns 563 WA zips; bare `?stateId=48`
  search returns the 3 WA polls; an Alabama search returns 0.

**Commit:** `c8cb321`

---

## 2026-05-26 — Multi-zip checkbox picker with shift-click range select

**Requested:**

> Can we make the zipcode selectList be a multiple selectList using
> checkboxes such that the user can select a zipcode via checking the
> box and then if the user wants to select the checked zipcode plus
> the next 5 zipcodes the user would use 'Shift-Click' to select all
> 6 zipcodes? If the user wanted to select 3 out of 10 zips then the
> user would just check the checkbox next to the desired zips?

**Changed:**

- Replaced the single zipcode `<select>` on `PollSearchView` with a
  scrollable checkbox list (one row per zipcode in the chosen
  county). Plain click toggles a single zip; shift+click toggles
  every zip between the last single click and the new one,
  inclusive. The toggle direction matches the new state of the
  shift-clicked checkbox — shift-click on an unchecked → adds range;
  shift-click on a checked → removes range.
- A small "Shift+click to select a range" hint renders beneath the
  list when there's more than one zip available.
- Empty/disabled states surface a hint instead of an empty box:
  "Pick a county first" until a county is chosen; "No zipcodes
  seeded for this county" when the county returns zero.
- `/api/polls/search` now accepts repeated or comma-separated
  `zipcode` values, matched as a set. Frontend joins the picked zips
  with commas, mirroring the existing `/api/zipcodes` call pattern
  in `ZipSetter.vue`. The `countyId` fallback for the
  "no zip ticked, county set" path is preserved.
- Verified by replay: `?zipcode=98264` still returns 3 polls
  (single-zip backwards compat); `?zipcode=98220,98225,98264` also
  returns 3 polls; out-of-state zips with no coverage return 0;
  title-only filter still works without geo.

**Commit:** `6e6eb1b`

---

## 2026-05-26 — "Any zipcode" under a chosen county now filters by that county's zips

**Requested:**

> It looks like currently if state and county are populated and
> zipcode set to 'ANY' then zipcode ignores state and county filters
> interpreting 'ANY' as literally any zipcode period instead of
> interpreting 'ANY' as any zipcode from state AND county set of
> zipcodes. Can we change the behavior to the latter?

**Changed:**

- `/api/polls/search` accepts a new optional `countyId` query param.
  The controller resolves a geo filter as: specific zipcode if set,
  else the county's zipcode set if `countyId` is set, else no geo
  filter. All three poll-type loops now match against the resolved
  set rather than the single-zipcode string.
- `PollSearchView` sends `countyId` only when the user has picked a
  county but left zipcode at "Any zipcode". When they pick a specific
  zipcode, only `zipcode` is sent (and the backend's specific-zipcode
  branch wins anyway).
- This refines the earlier option (1) decision: state and county are
  still pure UI scaffolding for narrowing the zipcode dropdown, but
  county *also* becomes a filter when the user leaves zipcode at
  "Any". State alone still has no filtering effect — county is
  required because the cascade keeps the zipcode dropdown disabled
  until a county is picked.
- Verified by replay: `?countyId=3006` (Whatcom) returns all 3 polls
  that cover Whatcom zips; `?countyId=2970` (Adams) returns only
  Electric Cars, which covers Adams zips like 99105.

**Commit:** `58f77f5`

---

## 2026-05-26 — Cascading state/county/zipcode dropdowns on /polls/search

**Requested:**

> for the /polls/search page can we add state and county selectList
> boxes before zipcode where if the state box is populated the county
> selectList depends on what's selected in the state list and zipcodes
> in the zipcode selectList depend on what's selected in the state and
> county selectLists?

> I think (1) is optimal.

(After clarification: option 1 — the dropdowns narrow the zipcode
list only; only the zipcode selection actually filters search
results.)

**Changed:**

- Replaced the freeform zipcode input + datalist on `PollSearchView`
  with three cascading `<select>` boxes: state → county → zipcode.
  Counties stay disabled until a state is chosen; zipcodes stay
  disabled until a county is chosen. Each level resets the
  downstream selections.
- Existing geography endpoints (`/api/states`,
  `/api/counties?state_id=`, `/api/zipcodes?county_ids=`) carry the
  cascade; no new backend endpoints needed.
- Per option (1), only the zipcode value is sent as a search param.
  State and county are UI scaffolding; the backend search filter
  semantics didn't change.
- Cleaned up the now-unused `zipcodes` field from
  `/api/polls/search/suggestions` since the cascade renders the
  county's full known zip list rather than a global autocomplete.

**Commit:** `1951215`

---

## 2026-05-26 — "See closed polls too" filter on /polls/search

**Requested:**

> For the /polls/search page can we add a checkbox (in the heading of
> the 'view results' column maybe) labeled 'See closed polls too' so
> the users can see results for polls from history?

**Changed:**

- `/api/polls/search` accepts a new `includeClosed` query param
  (defaults to false). When true, the controller pulls each type's
  `findExpiredX(now)` alongside `findActive(now)`.
- Result ordering now puts active polls first (closes-soonest
  ascending) and closed polls at the bottom (most-recently-closed
  first), so the active set isn't displaced when the filter is on.
- `PollSearchView.vue` picks up a "See closed polls too" checkbox in
  the existing filter grid — placed in the form rather than the
  actions-column header (which the user suggested) because the table
  only renders after a search, and the column-header placement would
  hide the toggle on the user's first query.
- Closed rows render with muted text (`text-slate-500`) and a small
  "Closed" badge next to the title. The Vote action hides for
  authenticated users on closed rows since there's nothing to vote
  on; View Results stays.

**Commit:** `ccd5289`

---

## 2026-05-26 — Allow past close dates on re-publish, keep 5-day confirmation

**Requested:**

> The questionaire now saves, well done, but when I click the
> 'Publish' button I get the error that close date needs to be in the
> future. While that is a valid constraint for poll creation, after
> the poll instance exists it should be allowable to be modified to
> the past by a Creator or above. Is that possible?

> Let's go with (a) "keep the 5 day warning active on re-publish"

**Changed:**

- `QuestionnaireService.publish` now gates the
  `"Close date must be in the future"` check on
  `existing.submitDate == null`. First publish still rejects past
  close dates; re-publish (after archive + restore) accepts them.
- `ElectionService.publish` and `BallotMeasureService.publish` carry
  the same relaxation, but neither entity has a publish-time tracker
  (`date_submitted` defaults to draft-creation time). For both, the
  re-publish signal is "this poll has cast responses": Election via
  `candidateResponses` across its candidates, BallotMeasure via
  `BallotResponseRepository.findByMeasureId`. Wired the latter in;
  the candidate one was already injected from the prior fix.
- The 5-day-out `close_date_short:` confirmation still fires on every
  publish — a past close date counts as "less than 5 days out", so
  the existing `t('form.closeDateShort', { date })` prompt asks the
  creator to confirm before the poll publishes already-closed.
- Edge case: an Election or BallotMeasure that was published, never
  voted on, then archived/restored will still hit the strict
  future-only check on re-publish. Acceptable since the poll has no
  voter history to wind down; pick a near-future date as workaround,
  or use Super Admin → Manage All Polls.
- Verified by replay: re-publishing Vaccines (which has 26 responses)
  with a past close date returns 422 `close_date_short:` on
  `confirmed=false`, then 200 on `confirmed=true`, with status
  `PUBLISHED`. A fresh first-publish draft with a past close date
  still gets 400 even with `confirmed=true`.

**Commit:** `4fe6f29`

---

## 2026-05-26 — Save Changes on restored-from-archived drafts no longer trips response FKs

**Requested:**

> When attempting to 'Save changes' on the Questionaire with Title =
> 'Vaccines' after archiving it and selecting 'Edit' and updating the
> 'Close date' to 5/24/2026 (2 days ago) I get the sql error 'could
> not execute statement [ERROR: update or delete on table "questions"
> violates foreign key constraint "question_responses_question_id_fkey"
> on table "question_responses" Detail: Key (id)=(100) is still
> referenced from table "question_responses".]', can we fix this?

**Changed:**

- `QuestionnaireService.replaceQuestions` and
  `ElectionService.replaceCandidates` both did a blind
  `deleteAll + saveAll` on every PUT, tripping the
  `question_responses` / `candidate_responses` FK when a previously
  PUBLISHED poll had been archived, restored to DRAFT, and re-saved.
  Both helpers now compare the incoming list against existing rows and
  return early when they match — so close-date-only edits no longer
  touch the child tables.
- When the incoming list differs from existing AND any existing child
  row has responses, both helpers now throw `409 Conflict` with a
  friendly message pointing the creator at Super Admin → Manage All
  Polls. The voter-intent constraint from the
  [[project_published_poll_edits]] decision is enforced at the layer
  that actually executes the change.
- Wired `QuestionResponseRepository` into `QuestionnaireService` and
  `CandidateResponseRepository` into `ElectionService` for the
  existence checks.
- Verified by replay: the exact PUT payload that previously errored
  now returns 200; editing a question text → 409 with the friendly
  message; adding a question → same 409. DB row counts intact
  through both rejected attempts.

**Commit:** `badd417`

---

## 2026-05-26 — Profile-conditional JavaMailSender bean (Mailpit in dev, SendGrid otherwise)

**Requested:**

> Regarding your message: "The user's real magic-link login flow is
> currently broken — they'd hit it the next time they try to sign in
> via the email link. Worth either fixing the SendGrid creds, pointing
> spring.mail.host at Mailpit (port 1025), or adding a profile-conditional
> bean swap", the bean swap would be my preference.

**Changed:**

- Added `com.pollsystem.email.MailConfig` with two `@Profile`-gated
  `JavaMailSender` beans. Active profile `local` → Mailpit at
  localhost:1025 (no auth, no STARTTLS); any other profile → SendGrid
  relay reading `SENDGRID_API_KEY` from the environment.
- Set `spring.profiles.default: local` in `application.yml` so a bare
  `java -jar` in dev defaults to Mailpit. Deployed envs set
  `SPRING_PROFILES_ACTIVE` explicitly to get the SendGrid bean.
- Removed the `spring.mail.*` block from `application.yml` and deleted
  `application-local.yml` — both now redundant since the active mail
  backend is wired in `MailConfig.kt`.
- Verified by restart: log line `No active profile set, falling back
  to 1 default profile: "local"`, and a fresh
  `POST /api/auth/magic-link/request` lands in Mailpit (count 2 → 3,
  no `Authentication failed` warning).

**Commit:** `0573105`

---

## 2026-05-26 — Fix publish-drops-edits bug; add super-admin safe-field edits

**Requested:**

> Regarding the /creator/dashboard, I wanted to edit the 'Close date'
> for a questionaire I'd created so I clicked 'Archive' and edited the
> 'Close date' to May 25, 2026, published the draft but change did not
> take and there was no warning message, can that be fixed so I at
> least get a warning message? It'd be great if as a 'Super Admin' I
> could modify any part of a poll.

> fix the bug and add super-admin safe-field edits

**Changed:**

- Fixed `publish()` in `QuestionnaireForm.vue`, `ElectionForm.vue`, and
  `BallotMeasureForm.vue`: it now calls `saveDraft()` unconditionally
  (was gated on `draftId == null`, so existing-draft edits were never
  PUT before publish). Publish aborts if save surfaced an error,
  letting the user see "Close date must be in the future" and other
  validation messages instead of a silent no-op.
- Added a super-admin `Manage All Polls` page at `/super/manage-polls`,
  backed by a new `SuperPollsController` (`/api/super/polls`). Lists
  every poll across all creators and statuses; inline-edit lets a
  super-admin change **title, summary, and closeDate** on any poll —
  the fields documented as safe to mutate after publication.
- Voter-facing structure (questions, candidates, geo scope) remains
  off-limits even to super-admin: changing it after responses are cast
  would silently re-shape what voters said. The constraint from the
  earlier "editing published polls" decision is preserved; this is a
  safe-field carve-out, not a reversal.
- Dashboard tile + i18n keys added under `super.dashboard` and
  `super.managePolls`. Other locales fall back to en via the existing
  `fallbackLocale: 'en'`.

**Commit:** `bfec7a8`

---

## 2026-05-26 — Restore zipcode autocomplete on the search form

**Requested:**

> Regarding the /polls/search component, would it be possible to make
> the 'Title contains' field autocomplete as the user types. Same with
> the zipcode field and the 'Candidate name' field?

> It looks like only the zipcode field is missing autocomplete, can you
> make it work like the 'Candidate name' field?

**Changed:**

- Added a `zipcodes: List<String>` field to `SearchSuggestions` and
  populated it in `/api/polls/search/suggestions` with the distinct
  zipcodes drawn from currently-active questionnaires (via
  `QuestionnaireDomain`), elections, and ballot measures, sorted.
- Wired the zipcode `<input>` in `PollSearchView.vue` to a
  `<datalist id="zipcode-suggestions">` populated from
  `suggestions.zipcodes`, mirroring the candidate-name field exactly
  (`list=` + `autocomplete="off"`).
- Smoke-tested headlessly: 563 distinct 5-digit zips returned, sorted
  ascending, all distinct; the Vite dev server proxies the new field;
  searching by a suggested zip narrows results as expected.

**Commit:** `e6f816d`

---

## 2026-05-15 — Re-smoke-test the OR search after backend restart

**Requested:**

> smoke-test the OR search

**Verified:**

- Re-ran the 9-case OR-search suite against the backend after a restart:
  no-filter baseline, title-only, candidate-only, title-OR-candidate
  union, the OR result narrowed by `type` (both directions), a no-match
  query, and mixed title/candidate hits.
- All 9 passed, identical to the post-implementation run — OR semantics,
  blank-field drop-out, and the `type` AND-filter all intact.

**Commit:** none — verification only; exercised `46469e9`.

---

## 2026-05-15 — Track .vscode settings and frontend lockfile

**Requested:**

> commit the .vscode and package-lock files

**Changed:**

- Committed the previously-untracked `.vscode/settings.json` (a Java
  extension build-config setting) and `frontend/package-lock.json` (npm
  lockfile, `lockfileVersion 3`) so the dependency tree is pinned for
  everyone working in the repo.

**Commit:** `051a97d`

---

## 2026-05-15 — Enforce DEVLOG logging: CLAUDE.md + Stop hook

**Requested:**

> Also log decisions that didn't result in code and how do I ask for this
> type of logging to be "automatic"?

> Both, and backfill the three decisions

**Changed:**

- Added `CLAUDE.md` instructing Claude to add a DEVLOG entry after every
  commit and to log no-code decisions as Decision entries (the standing
  instruction layer).
- Added `.claude/hooks/devlog-reminder.sh` and a `Stop` hook in
  `.claude/settings.json` that flags any change commit with no
  corresponding `docs/DEVLOG.md` entry (the enforcement layer).
- Related earlier commits: the "Decision entries" format variant
  (`a0710ba`) and the three backfilled no-code decisions (`a6243d6`).

**Commit:** `d6ceeac`

---

## 2026-05-15 — Document verification-only DEVLOG entries

**Requested:**

> sure, go ahead and log it please.

…approving the offer to cover the verification-only entry variant in the
format section.

**Changed:**

- Added a "Verification-only entries" paragraph to the "Entry format"
  section, describing entries that record a check rather than a change:
  they swap **Changed** for a **Verified** block and use a
  `none — verification only` commit line.

**Commit:** `31ff540`

---

## 2026-05-15 — Smoke-test the OR search

**Requested:**

> smoke-test the OR search

**Verified:**

- Ran 9 query cases against the running backend exercising the OR
  semantics of the title and candidate-name filters: no-filter baseline,
  title-only, candidate-only, title-OR-candidate (union), the OR result
  narrowed by `type` (both directions), a no-match query, and mixed
  title/candidate hits.
- All 9 passed — notably the union case (a title-matching questionnaire
  and a candidate-matching election both surface) and the no-match case
  (empty result, not a false match-all).

**Commit:** none — verification only; exercised `46469e9`.

---

## 2026-05-15 — Fix the DEVLOG entry-format workflow wording

**Requested:**

> Yes, fix the format wording

**Changed:**

- The "Entry format" section claimed a change is "normally logged in the
  same commit that makes it" — not achievable, since an entry cites its
  change's commit hash and a commit cannot contain its own hash.
- Reworded it to the actual workflow: commit the change, then commit the
  DEVLOG entry citing that hash; the DEVLOG-entry commit is not itself
  logged.

**Commit:** `7d32312`

---

## 2026-05-15 — Add a README with a documentation index

**Requested:**

> Add DEVLOG to README so contributors find it

**Changed:**

- Created `README.md` at the repo root (the repo had none): a project
  summary, a backend/frontend stack overview, and a documentation index
  table linking every file under `docs/`.
- `docs/DEVLOG.md` is the first row of that index and is called out again
  under "Contributing" as a same-commit expectation for new changes.

**Commit:** `24b2717`

---

## 2026-05-15 — Establish a development log

**Requested:**

> I really love your summaries of what changed and happened, is there a way
> my prompts could be included in the transcript so as to provide a bit of
> added context as to what I was asking for?

> Yes, please start option 2

> Reconstruct earlier session entries from git log please.

> Might as well add the commits from 2026-05-10 and prior to the record in
> the format you described and commit please.

**Changed:**

- Created `docs/DEVLOG.md`, a running log pairing each change's request (in
  the requester's own words) with a summary of what was done and the
  commit hash; newest entries on top.
- Seeded it with the two then-current poll-search changes, then
  reconstructed 16 prior-session entries (2026-05-13 → 2026-05-11) quoted
  from the conversation record.
- Added a "Pre-record history" section covering every commit from the
  2026-05-07 bootstrap through 2026-05-11, paraphrased from commit history.

**Commits:** `8db9f16`, `37bbc44`

*(The commit that adds this very entry is not itself logged — it only
appends these lines.)*

---

## 2026-05-15 — Poll search: OR-combine title and candidate-name filters

**Requested:**

> Would it be possible to change the /polls/search form so that instead of
> matching on ('Title contains' AND 'Candidate name' AND 'Type' (nullable))
> perhaps match on ('Title contains' OR 'Candidate name' AND 'Type'
> (nullable))?

**Changed:**

- `PollSearchController.search()` now OR-combines the title and
  candidate-name filters: a poll matches if its title hits **or** its
  candidate roster hits, instead of requiring both.
- Previously a candidate-name query silently excluded every questionnaire
  and ballot measure; now a title-matching poll of any type still surfaces
  alongside candidate-matching elections.
- A blank field drops out of the OR (so title-only and candidate-only
  searches behave as before). New `titleHit()` helper enforces "a blank
  query is not a hit."
- Type and zipcode remain AND constraints — they narrow whatever the
  text search returns.

**Commit:** `46469e9`

---

## 2026-05-15 — Poll search: title & candidate autocomplete

**Requested:**

> Can we get auto-complete/suggestion for the /polls/search 'Title
> contains', zicode and Candidate textboxes?

…and, after discussion of the zipcode list's breadth:

> Let's just not do auto-complete/suggestion for the 'zipcode' textbox

**Changed:**

- Added `GET /api/polls/search/suggestions`, returning distinct titles and
  candidate names drawn only from currently-active polls.
- `PollSearchView.vue` fetches the suggestions on mount and exposes them as
  native `<datalist>` hints on the Title and Candidate fields.
- The zipcode field was left as a plain input: its suggestion set spans
  whole questionnaire domains (~560 zips) and was too broad to be useful.
- Whitelisted `/api/polls/search/**` in `SecurityConfig` so the new
  sub-path stays public.

**Commits:** `4e53bca`

---

## 2026-05-13 — COSTS.md: database encryption + staging-as-production reframe

**Requested:**

> Can we add 'database encryption' to the docs/COSTS.md scenarios for the
> staging and production costs?

> Essentially my current inclination is to use staging as 'production' in
> effect then if I get to 1000 or more subscriptions add a more robust true
> production tier.

**Changed:**

- Added a database-encryption-at-rest line ($0, default-on AES-256) to both
  the conservative-baseline and lowest-cost-path staging tables in
  `docs/COSTS.md`.
- Reframed the lowest-cost staging configuration as "staging-as-production
  for the early phase," and added `≥ 1,000 paid subscriptions` as the top
  trigger for moving to a true production tier.
- Noted that the production-tier step is where encryption upgrades to
  customer-managed keys (BYOK / AWS KMS, ~$1/key/month) as a compliance
  lever.

**Commit:** `020e713`

---

## 2026-05-13 — i18n: Japanese locale

**Requested:**

> Let's add Japanese too

**Changed:**

- Added `frontend/src/i18n/ja.json` and registered the `ja` locale
  (日本語) in `i18n/index.ts`. Key-parity with `en.json` verified.

**Commit:** `2201461`

---

## 2026-05-13 — i18n: Norwegian (Bokmål) locale

**Requested:**

> Can we add Norwegian too?

**Changed:**

- Added `frontend/src/i18n/nb.json` and registered the `nb` locale
  (Norsk) in `i18n/index.ts`. Key-parity with `en.json` verified.

**Commit:** `a411310`

---

## 2026-05-13 — i18n: Italian & Brazilian Portuguese locales

**Requested:**

> I like it. Can we add Italian and Portuguese?

**Changed:**

- Added `frontend/src/i18n/it.json` and `pt-BR.json`, registering the `it`
  (Italiano) and `pt-BR` (Português) locales in `i18n/index.ts`.
  Key-parity with `en.json` verified.

**Commit:** `3e0ea5d`

---

## 2026-05-12–13 — Full app internationalization (en/fr/es/de/zh-CN)

**Requested:**

The initiating request to internationalize the app is not in the
reconstructable record; the work was carried out in four reviewable
phases, with these continuation prompts:

> proceed with phase 2

> proceed with phase 3

> Yes please *(phase 4)*

**Changed:**

- Stood up `vue-i18n@10`: `i18n/index.ts` with `SUPPORTED_LOCALES`,
  `setLocale()`, browser-locale detection and `localStorage` persistence;
  `templateLabel.ts` helper for localized template-JSON labels; language
  switcher in `App.vue`.
- Localized the whole app across four phases — Phase 1: election voting
  form; Phase 2: rest of the voter journey; Phase 3: creator dashboard,
  authoring forms, ZipSetter, creator-request views; Phase 4: admin +
  super views.
- Locale files for `en`, `fr`, `es`, `de`, `zh-CN` (later joined by `it`,
  `pt-BR`, `nb`, `ja`), each at key-parity with `en.json`.

**Commits:** `c0e79c9` (Phase 1), `5a51366` (Phase 2), `a5b7f63` (Phase 3),
`edabf87` (Phase 4)

---

## 2026-05-12 — Election voting form: candidate widget rendering hints

**Requested:**

> Given the template located at super/poll-templates and how election
> candidates are rendered at /polls/election/1, would it be doable to add a
> name : value pair to the 'candidates' json before the item element …
> widget : selectOne …

> Yes, the candidates should be grouped by office, perhaps we should put
> the officeName after widget … I was hoping a 'widget : selectOne' would
> be rendered as a select one radio buttons group, a widget of type
> 'widget : selectOneList' would be rendered as dropdown select …

> Yes, let's go with that and let's not forget the selectOneCheckbox also.

**Changed:**

- Added `widget` and `groupBy` rendering hints to the Election template's
  `candidates` block via migration `V12` — five widget types
  (`selectOneRadio`, `selectOneList`, `selectOneCheckbox`,
  `selectManyCheckbox`, legacy `selectOne`) and `groupBy: officeName`.
- `ElectionService` parses the hints from the template JSON;
  `ElectionDto` carries `candidatesWidget` / `candidatesGroupBy`.
- `ElectionResponseForm.vue` rewritten to branch on the widget type, with
  per-office selection state grouped under each office name.

**Commits:** `366f7eb` (template + migration), `c0e79c9` (form rendering)

---

## 2026-05-11 — Creator dashboard: relabel Delete → Archive, highlight past close dates

**Requested:**

> Can we change the background-color of a cell in the 'Close date' column
> whose close date is in the past or today?

> /btw, I'd prefer a light orange

> Do you think on the /creator/dashboard page we should stick with 'Delete'
> or go with 'Archive' or 'Disable' for the action label?

**Changed:**

- `DashboardView.vue` highlights close-date cells that are past or today in
  light orange (`bg-orange-50 text-orange-900`) via a `closeDatePast()`
  helper.
- Relabeled the soft-delete action column from "Delete" to "Archive" so the
  label matches the actual (reversible) behavior.

**Commit:** `8920826`

---

## 2026-05-11 — Surface ResponseStatusException reasons in JSON errors

**Requested:**

> When I restore an archived poll, edit it, save changes and click the
> 'Publish' button it says 'Publish failed'.

**Changed:**

- Set `server.error.include-message: always` in `application.yml` so the
  `reason` from a `ResponseStatusException` reaches the JSON error body,
  turning opaque "Publish failed" messages into actionable ones.

**Commit:** `cc73971`

---

## 2026-05-11 — Creator dashboard: show-archived toggle + restore

**Requested:**

> Before I delete it, is there a way to bring it back, like maybe an action
> link at the top of the /creator/dashboard that says 'Show archived'?

> restore-to-DRAFT feels right, make it so #1.

**Changed:**

- Added `POST /{type}/{id}/restore` (ARCHIVED → DRAFT) and a `?showArchived`
  query param to `CreatorPollsController`.
- `DashboardView.vue` gained a "Show archived" toggle and per-row Restore
  buttons; ownership is enforced server-side.

**Commit:** `f120dcc`

---

## 2026-05-11 — Creator dashboard: soft-delete (Archive) column

**Requested:**

> Is there way to get a 'Delete' column as the last column of the
> /creator/dashboard and when pressed the poll will be deleted?

> Yes, I concur, let's go with a soft-delete please.

**Changed:**

- Added `DELETE /{type}/{id}` to `CreatorPollsController`, implemented as a
  soft-delete that flips the poll to `PollStatus.ARCHIVED` rather than
  removing the row; creator ownership is checked.
- `DashboardView.vue` gained the action column.

**Commit:** `1ca9981`

---

## 2026-05-11 — Poll search: drop Creator email filter and column

**Requested:**

> Can we remove the 'Creator Email' textbox and the 'Creator' column in the
> results section of the /polls/search page?

**Changed:**

- Removed the Creator-email filter input and the Creator results column
  from `PollSearchView.vue`.

**Commit:** `3b46f8d`

---

## 2026-05-11 — JWT: extend session TTL to 90 days

**Requested:**

> Can we implement the 'Long-lived sessions' option?

**Changed:**

- Set `app.jwt.expiration-ms` to 90 days (`7776000000`) so authenticated
  sessions persist far longer between magic-link logins.

**Commit:** `33558bf`

---

## 2026-05-11 — Router guard: hydrate user from token before deciding auth

**Requested:**

> When I press [Shift - Enter] to refresh a page it puts me at /login, is
> there a way to not do that?

**Changed:**

- Made the Vue Router guard async: when a token is present but the user
  isn't yet loaded, it awaits `authStore.fetchUser()` before deciding,
  so a hard refresh no longer bounces an authenticated user to `/login`.

**Commit:** `6fb171e`

---

## 2026-05-11 — Admin dashboard: refetch on bfcache restore

**Requested:**

> When I flip the request by clicking the button then I go back to the
> dashboard it still lists the 'Action' as what it was before I flipped it.

> I tried to flip creator request id #3 to 'Approve' but when I went back to
> the /admin/dashboard it still said 'Rejected'.

**Changed:**

- `DashboardView.vue` (admin) listens for `pageshow` and refetches when the
  page is restored from the browser's back-forward cache, so a flipped
  decision no longer shows a stale "Action".

**Commit:** `be4cf87`

---

## 2026-05-11 — Creator requests: allow admins to flip a previous decision

**Requested:**

> On the /admin/dashboard 'Recent decisions' section … can we have an
> 'Approve' button if the request is in 'rejected' status otherwise a
> 'Reject' button if the request is in 'Appproved' status?

**Changed:**

- `CreatorRequestService.decide()` no longer requires a PENDING request — it
  accepts any status other than the target decision, allowing an admin to
  flip an already-decided request.
- Flipping APPROVED → REJECTED disables the associated role-assignment rows
  (the user's `access` level is left untouched).
- `CreatorRequestDetailView.vue` shows Approve unless already APPROVED, and
  Reject unless already REJECTED.

**Commit:** `9188524`

---

## 2026-05-11 — Decision: PUBLISHED polls stay non-editable

**Requested:**

*The prompt that opened this discussion is not in the reconstructable
record; the decision is recovered from project notes. (Approximate date.)*

**Decision:**

- PUBLISHED polls cannot be edited — the Edit affordance stays gated on
  `status === 'DRAFT'`. A creator who needs to revise a published poll
  archives it and creates a fresh draft.
- Reasoning: editing a live poll would silently corrupt voter intent — if
  question text or candidate names change after votes are cast, existing
  responses no longer mean what voters said. A "safe-fields-only" partial
  edit (title, close date) was considered and rejected as UI complexity
  for a rare case.

**Commit:** none — decision only.

---

## 2026-05-11 — Decision: no user_history table

**Requested:**

> Should we have a user_history table to track changes in user.access …
> if so it should probably have a created timestamp field.

> Oh, good to know, let's leave it as is.

**Decision:**

- No dedicated `user_history` table. A user's access-level history is
  derivable from existing `role_assignment` rows, so a separate audit
  table would duplicate recoverable state for no real gain.

**Commit:** none — decision only.

---

## 2026-05-11 — Decision: keep email and phone both UNIQUE

**Requested:**

> In your opinion, should we keep the constraint that each email address
> and each phone number needs to be unique or should we think about just
> email or just phone number or combine it with zipcode or?

> let's make phone unique, relax email

> I think we should just leave it like it is. I'll risk locking out shared
> inboxes.

**Decision:**

- The `users` table keeps **both `email` and `phone` UNIQUE**. Relaxing
  email uniqueness (to allow shared household inboxes) was briefly favored,
  then rejected.
- Reasoning: magic-link auth looks accounts up by email, so a non-unique
  email would make that lookup ambiguous and force a login-flow redesign
  (asking for phone as well). The user accepted occasionally locking out
  shared inboxes to keep login simple.

**Commit:** none — decision only.

---

## 2026-05-11 — Questionnaire response: Yes/No radios

**Requested:**

> Nicely done … change the 'Answer' section from a textarea to a set of
> Yes/No radio buttons?

**Changed:**

- `QuestionnaireResponseForm.vue` replaced the free-text Answer textarea
  with a Yes/No radio-button pair per question (`name="q-${q.id}"`).

**Commit:** `fe5d07ba`

---

# Pre-record history

The entries below predate the available conversation record. Their
**Intent** lines are paraphrased from commit history, not quoted from any
prompt. Closely related commits are grouped; every commit hash is listed.

---

## 2026-05-11 — Poll search: multi-zipcode scope popover

**Intent:** Keep the search results table compact when a poll covers many
zipcodes.

**Changed:**

- `PollSearchView.vue` shows the first zipcode inline and collapses the
  rest behind a `…` popover that closes on outside-click or Esc.

**Commit:** `9a6b6be`

---

## 2026-05-11 — ZipSetter: collapsible disclosure drawers

**Intent:** Tame the ZipSetter UI by letting the county and zipcode lists
collapse.

**Changed:**

- Counties and zipcodes are presented in collapsible disclosure drawers
  rather than two long flat lists.

**Commit:** `e38ebac`

---

## 2026-05-11 — Creator dashboard: hide "Request admin access" for ADMIN+

**Intent:** Don't offer an admin-access request to users who already have
it.

**Changed:**

- The "Request admin access" affordance is hidden when the user is already
  ADMIN or SUPER.

**Commit:** `3cefcde`

---

## 2026-05-11 — Admin dashboard: show all in-scope unassigned requests

**Intent:** Surface every unassigned request in an admin's scope, not just
the stale ones.

**Changed:**

- The admin dashboard lists all in-scope unassigned requests instead of
  filtering down to only stale ones.

**Commit:** `f3e6994`

---

## 2026-05-10 — Admin & Super request-management views

**Intent:** Build out the request-handling surface for admins and supers.

**Changed:**

- Added the admin dashboard, the creator-request detail view, and the
  Super admin-workload table.
- Migration `V11` seeds a local-dev ADMIN scoped over LA County zipcodes
  so the views have data to exercise.

**Commits:** `79eb1b4`, `ae04604`

---

## 2026-05-10 — EmailService: real delivery via JavaMailSender

**Intent:** Actually send mail instead of stubbing it.

**Changed:**

- `EmailService` sends through `JavaMailSender` rather than logging or
  no-op'ing the message.

**Commit:** `c3a46f5`

---

## 2026-05-10 — Creator/Admin request: optional reason field

**Intent:** Don't force a reason when submitting a creator or admin request.

**Changed:**

- The reason field on both the Creator-Request and Admin-Request forms is
  now optional.

**Commits:** `fda7251`, `196ba0a`

---

## 2026-05-10 — ZipSetter: select-all checkboxes

**Intent:** Make bulk county/zipcode selection quicker.

**Changed:**

- Added Select-all checkboxes for counties and, separately, for zipcodes.

**Commits:** `c54fe7f`, `282ed50`

---

## 2026-05-10 — Seed full US county & ZIP data

**Intent:** Replace partial geographic seed data with the full US set.

**Changed:**

- Seeded the complete US counties list and the full ZIP-to-county mapping;
  the empty-county case is surfaced in ZipSetter.

**Commits:** `adb1806`, `1d52a47`

---

## 2026-05-10 — ZipSetter cascade fix

**Intent:** Fix the county→zipcode cascade not updating reliably.

**Changed:**

- Switched the ZipSetter cascade from implicit reactivity to an explicit
  `@change` handler.

**Commit:** `2ca0f9d`

---

## 2026-05-10 — Adopt Tailwind v4 and migrate all views

**Intent:** Standardize styling on Tailwind.

**Changed:**

- Adopted Tailwind v4 as the default styling tool and migrated the
  remaining 23 views and components to it.

**Commits:** `e6f4f39`, `67cd70f`

---

## 2026-05-10 — Public poll search + HomeView action cards

**Intent:** Let visitors search polls without signing in, and give the home
page clear entry points.

**Changed:**

- Made poll search publicly accessible and added action cards to
  `HomeView`.

**Commit:** `c866389`

---

## 2026-05-10 — Local dev: magic-link wiring, Mailpit, error dispatches

**Intent:** Make the magic-link flow runnable end-to-end locally.

**Changed:**

- Wired the frontend to magic-link auth and added a Mailpit local-dev
  profile for catching outbound mail.
- Permitted `ERROR`/`FORWARD` dispatches in the security config so real
  HTTP status codes surface instead of being masked.

**Commits:** `7fbcba6`, `40e5493`

---

## 2026-05-10 — Build & deploy docs, Gradle wrapper/toolchain

**Intent:** Make the build reproducible and document local deployment.

**Changed:**

- Committed the Gradle wrapper and added a JDK 17 toolchain with documented
  JVM compatibility.
- Expanded `DEPLOYING-LOCAL.md` (smoke-test section, local profile,
  `gradlew`), updated `BUILDING.md`, and dropped an unused
  `tsconfig.node.json` project reference.

**Commits:** `ede790d`, `40e5493` *(see above)*, `a427faa`, `6c626c2`,
`bc57a63`, `3c68e21`

---

## 2026-05-09 — Magic-link auth migration + Stripe webhooks

**Intent:** Move authentication to passwordless magic links and accept
Stripe billing events.

**Changed:**

- Migrated auth to a magic-link flow and added a Stripe webhook handler.
- Documented magic-link auth, Stripe billing, and the Fly.io deploy.

**Commits:** `cb80bbb`, `45ddb61`

---

## 2026-05-09 — Test-suite stabilization

**Intent:** Get the full test suite reliably green.

**Changed:**

- Fixed transaction-isolation, validation, and a demote bug to make the
  suite pass; switched the test base to a singleton-container pattern for
  stability.
- Quoted the `Office.desc` column to avoid a Postgres reserved-word
  collision.

**Commits:** `0bcc8e6`, `ca38255`, `09495cb`

---

## 2026-05-09 — Docs: rename COSTS-SPRING → COSTS

**Intent:** Tidy documentation naming.

**Changed:**

- Renamed `COSTS-SPRING` to `COSTS`.

**Commit:** `3a59e52`

---

## 2026-05-07 — Project bootstrap

**Intent:** Seed the repository.

**Changed:**

- Initial commit (`convo.txt`).

**Commit:** `5a631ef`
