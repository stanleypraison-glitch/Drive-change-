# Family Accounts

A private Android app for a husband and wife to keep the family's money in one place.
Both phones show the same data and stay in sync through a small Supabase database.

| Home | History | Budgets | Loans | More |
|---|---|---|---|---|
| ![](docs/screenshots/1-home.png) | ![](docs/screenshots/2-history.png) | ![](docs/screenshots/3-budgets.png) | ![](docs/screenshots/4-loans.png) | ![](docs/screenshots/5-more.png) |

| Church card | Church entry | Church statement |
|---|---|---|
| ![](docs/screenshots/7-home-church.png) | ![](docs/screenshots/8-church-spent.png) | ![](docs/screenshots/9-church-statement.png) |

## What it does

- **Income and expenses**: amount, category, wallet, date, note, and who added it. Monthly totals and a day-by-day history.
- **Wallets**: Cash, bank accounts, UPI apps and credit cards, each with its own balance. Moving money between them (for example an ATM withdrawal) is a transfer, not an expense.
- **Monthly budgets**: set a limit per category and see what is left this month.
- **Loans**: money lent to or borrowed from relatives and friends, repayments, and what is still owed.
- **Church money**: money you look after or spend for the church, kept apart from the family's own.
  See [Church money](#church-money) below.
- **Export**: all entries as a CSV file for Excel or Google Sheets.
- **Works offline**: entries are saved on the phone first and upload when there is internet.

## Getting started on the two phones

1. Install the APK on both phones (Android 8.0 or newer). Android will ask you to allow installing from this source the first time.
2. On **phone 1**: open the app, choose **Create account**, then **Start a new family**.
   The family's invite code appears under **More**.
3. On **phone 2**: create an account with a different email, choose **Join your family**, and enter the invite code.

From then on, anything either of you adds appears on the other phone within about 30 seconds while the app is open.
Tap the cloud icon at the top to sync right away.

## Church money

Turn on **Church money** when adding an entry, or use the buttons on the Church card on Home:

- **Spent for Church**: anything you buy for the church, whether you paid from church money you hold
  or from your own pocket.
- **Received**: any money the church gives you: an advance, an offering to look after, or paying you back.

The entry still moves the wallet you choose, so wallet balances stay right, but it is **not** counted in the
family's income, spending or budgets. The Church card shows one running balance:

- **You're holding ₹X**: church money is sitting in your wallets (the Wallets card also shows it).
- **Church owes you ₹X**: you spent more from your own pocket than you received. When the church pays you back,
  record it as **Received** and the balance goes back to **All settled**.

**Statement** lists every church entry with the balance after each one, and the share button sends it as text
(for example to the church treasurer on WhatsApp). Under **More → Church money** you can rename the fund or
add others (for example "Youth fellowship"), each with its own balance.

## How sync works

- Each entry is stored in the phone's own database (Room) and marked as changed.
- The app uploads changed entries to Supabase, then downloads anything the other phone changed since the last sync.
  This happens when the app opens, every 30 seconds while it is open, and after each change.
  A background job retries uploads when the phone comes back online.
- Deletes are soft (the row is flagged), so a delete on one phone reaches the other.
- If both phones edit the same entry while offline, the last one to sync wins.
- Supabase Row Level Security only lets members of a family read or change that family's rows.

## Project layout

```
app/src/main/java/app/familyaccounts/
  data/        Room tables and queries, Supabase client, sync engine, repository
  ui/          Jetpack Compose screens (home, history, budgets, loans, more)
  util/        Money (paise, Indian digit grouping) and date helpers
supabase/migrations/   Database tables, security rules, create/join family functions (run in date order)
supabase.properties    Supabase project URL and publishable key used by the build
```

## Building

Requires JDK 17+ and the Android SDK (platform 36).

```
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest      # unit tests + screen tests (writes docs/screenshots)
```

`TwoPhoneSyncTest` plays two phones against a real Supabase project (create and join a family, edits,
deletes, loans, budgets, church money, 500+ entries). It only runs when `E2E_SUPABASE_URL` and `E2E_SUPABASE_KEY` are set
and "Confirm email" is off. It signs up `e2e-...@example.com` accounts; remove them afterwards with
`delete from public.families where name like 'E2E Family %'; delete from auth.users where email like 'e2e-%@example.com';`

Builds are signed with `app/family-debug.keystore`, a fixed key kept in this private repo so that a new
build installs over the old one without losing anything. It is only for sideloading; it is not a Play Store key.

## Supabase setup

1. Create a Supabase project and run the files in `supabase/migrations/` in order in its SQL editor.
2. Under **Authentication → Sign In / Providers → Email**, turn off **Confirm email**
   (otherwise each of you must click a link in an email before the first sign-in).
3. Put the project URL and publishable key in `supabase.properties` and build.

When an app update comes with a new file in `supabase/migrations/`, run that file in the SQL editor
**before** installing the update. Otherwise the app shows "The Supabase database needs updating" and keeps
changes on the phone until it is done.

Free Supabase projects pause after a week with no activity. Using the app keeps it active.
If it ever pauses, restore it from the Supabase dashboard; no data is lost.
