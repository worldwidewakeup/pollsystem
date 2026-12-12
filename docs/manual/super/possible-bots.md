---
title: Possible bots
summary: Members whose card is billed in a different state from the zipcode they registered with.
order: 8
---

# Possible bots

When someone pays for a membership, BallotBox compares the billing zipcode of
their card with the zipcode they registered with. If the two are in
**different states**, the account is flagged as a possible bot.

A flag changes nothing for the member: they register, sign in and vote as
usual. It's a lead for you to look into, not proof. People move, and some
cards are billed to an old address.

- A different zipcode **in the same state** isn't flagged. Moving across town,
  or a card billed to a work address, is common.
- If Stripe doesn't give a billing zipcode, or gives one from outside the US,
  there's no check.
- Members who paid before giving a zipcode (through Substack) are checked
  when they add their zipcode at first sign-in.
- An account is flagged once. Deleting the account deletes its flag.

## The report

Open **Possible bots** from your Super dashboard. You see:

- a chart of how many accounts were flagged on each of the last 30 days;
- a table of every flag, newest first: the date, the card's billing zipcode
  and its state, the registration zipcode and its state, the phone, and the
  email.

The zipcodes and phone are kept as they were when the account was flagged, so
a later change to the member's profile doesn't change the report.

Look for patterns: many flags on one day, the same billing zipcode again and
again, or phone numbers in a sequence. To act on an account, find it in
[Managing users](managing-users.md).

## The bot check on sign-in and registration

The **Sign in** and **Register** forms also run Cloudflare's bot check
(Turnstile). For most people it's invisible, or a small "Verifying…" box that
clears by itself. A visitor who fails it sees "The bot check didn't pass.
Please try again." and can't request a sign-in email or start a checkout.
