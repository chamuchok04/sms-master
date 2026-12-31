# SMS Master change log

## 1.0.0 (build 3) — 31 Dec 2026

- **Package name `in.acmpro.labs.smsmaster`**, the one Arvindh set in Play Console. Builds 1 and 2 were `in.acmpro.smsmaster`, so build 3 installs as a separate app beside them (uninstall builds 1 and 2 to avoid two SMS Masters). The Play bundle will use this name.
- The code and R stay in the Kotlin package `in.acmpro.smsmaster`; `build.sh` sets the app id at packaging (`APP_ID`, aapt `--rename-manifest-package`). The MMS file provider authority and internal broadcast actions moved to the new prefix so build 3 doesn't clash with builds 1 and 2.
- versionCode 3.

## 1.0.0 (build 2) — 31 Dec 2026

- **No email address in the app** (Arvindh: "this is a free app after all"). Removed Contact us, Report an issue and the mail draft, and the contact line in the privacy text. Feedback is Rate and review on Google Play, the spec's main feedback channel. Changes spec 9's support model.

## 1.0.0 (build 1) — 31 Dec 2026

Rebuilt against *SMS Master Product Design Specification, design baseline v1.0* and its interactive prototype (both in this repo). The v0.8 code base was reused where it fits, as the spec asks (section 10).

- **Package** `in.acmpro.smsmaster` (new; was `in.acmpro.smsmanager`). Installs beside the old early-access app, not over it.
- **Navigation:** four tabs, Inbox, Finance, Reminders, Settings. Child pages use a back arrow and system back.
- **Inbox:** header "Messages" with search, filter and a light/dark switch. Fixed above the list: the default-SMS banner, the active OTP card and the category chips. Categories: All, Personal, Transactions, Bills, Travel, Deliveries, OTP, Offers, Spam, Starred, Archived, then Smart Folders.
- **Active OTP card (spec 4):** in-app only, no overlay permission. Countdown from receipt (saved deadline, never reset by reopening or copying); "SMS-stated" or "Estimated" validity (fallback 1/3/5/10 min, default 5); masked by default with eye, re-mask after 5/10/30 s or never, mask on leaving the app; copy while masked (setting); several codes with "1 / 2 ›", newest first, newer code from the same sender replaces the older; dismiss hides the card only.
- **Tags (spec 6):** Credit, Debit, Refund, Bill due, Failed, Reversal, OTP, Offer, with fixed colours, a symbol and a signed amount. On inbox rows (latest message) and on every message in a thread as a tinted card above the original text. Failed and bill-due are labelled as not counted as spend. Delivery codes are not tagged as OTP.
- **Filters (spec 5):** keyword (text, sender, amount written any way), contact or sender, date presets or a picked range, message type, min/max amount, SIM (on dual-SIM phones), unread/starred. AND across fields, range validation, Reset. Results list per message. **Smart Folders** save a filter as a named query (Settings > Smart Folders, and chips in the inbox).
- **Star and archive:** "Pin" is now "Star" (senders and messages). New Archive for senders (DB v5 column).
- **Reminders (spec 7):** bills, card dues, trips, bookings and deliveries with Overdue / Upcoming / Completed, Complete/Undo, Dismiss and View source. Completing never implies a bill is paid.
- **Finance:** the former Money tab, renamed.
- **Appearance (spec 3, 8):** System, Light, Dark, AMOLED; accents Royal Blue, Teal, Lavender, Copper, Rose, Slate; **message density Compact / Comfortable / Spacious** (Arvindh's compact/comfortable request); message text size 12–20 sp (default 14). Flat surfaces #F6F7FA / #12151B / #000.
- **Splash (spec 8):** official icon 65% → overshoot → 100%, wordmark fade-up, footer "An ACMPro Product" + ACMPro Labs lockup (light/dark). Leaves as soon as the inbox is ready; Settings > Replay splash.
- **About (spec 9):** spec copy, Labs logo, Rate the app, privacy policy, licences, what's new.
- **OTP privacy page:** all OTP settings in one place, plus Prevent screenshots (FLAG_SECURE) and opt-in deletion of old OTP messages (now off by default).
- **Data:** Rebuild the index; Delete worked-out data.
- **Removed:** the OTP pop-up overlay and the `SYSTEM_ALERT_WINDOW` permission; the OTP tab (replaced by the inbox card and OTP chip); the cosmic dark background and the old six colour themes.

Not yet in 1.0.0 (spec P1/P2 or open): CSV export, local automation rules, encrypted-backup format changes, scheduled SMS, vault, wallpaper colours, in-thread filters.
