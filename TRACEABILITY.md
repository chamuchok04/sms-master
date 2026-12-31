# SMS Master traceability matrix

Spec: *SMS Master Product Design Specification, design baseline v1.0, 31 Dec 2026*. Build: **1.0.0 build 3**, package in.acmpro.labs.smsmaster, 31 Dec 2026.

Status: **Built** = in the app; **Partial** = some of it; **Not built**; **Changed** = done differently, with the reason.

Totals: 167 requirements. Built 110, Partial 26, Changed 10, Not built 21.

## 1 Scope

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 1.1 | Free; no ads, accounts, tracking or cloud classification | Built | Whole app; manifest | No INTERNET permission, no third-party SDKs |
| 1.2 | Offline-first: classification, search, reminders, indexing on device | Built | core/, data/ | Rule-based, no network |
| 1.3 | Keep original SMS text; allow manual corrections | Partial | Thread; long-press > Correct category | Original text always shown. Correction is per sender category, not per message tag |
| 1.4 | System/light/dark/AMOLED themes and user accent colours | Built | Settings > Appearance |  |
| 1.5 | P0: reliable default SMS handling | Built | msg/ (from v0.8) | Carried over from v0.8; 1.0 not yet tested on a phone |
| 1.6 | P0: supported MMS | Built | msg/Mms.kt (from v0.8) | Receive and view; not re-tested in 1.0 |
| 1.7 | P0: compose and reply | Built | Compose button; thread composer | From v0.8 |
| 1.8 | P0: inbox and categories | Built | Inbox chips | 11 categories plus Smart Folders |
| 1.9 | P0: sender threads | Built | Tap any row |  |
| 1.10 | P0: receipt-based active OTP with mask, reveal, copy | Built | Inbox OTP card | See section 4 |
| 1.11 | P0: date, contact and keyword filters | Built | Inbox > filter icon |  |
| 1.12 | P0: credit and debit tags | Built | Inbox rows, thread cards | Plus Refund, Bill due, Failed, Reversal, OTP, Offer |
| 1.13 | P0: themes | Built | Settings > Appearance |  |
| 1.14 | P0: splash | Built | Cold start; Settings > Replay splash | You confirmed it shows |
| 1.15 | P0: About, privacy, support | Changed | Settings > About | Support email and Report an issue removed on your word (build 2) |
| 1.16 | P0: local data safety | Partial | Manifest backup rules; Settings > Data | Cloud backup off, local data only; derived data not encrypted at rest |
| 1.17 | P1: finance summary | Built | Finance tab |  |
| 1.18 | P1: bill and reminder extraction | Built | Reminders tab |  |
| 1.19 | P1: reusable Smart Folders | Built | Filter > Save as Smart Folder; inbox chips; Settings > Smart Folders | Saved query, not a copy |
| 1.20 | P1: user classification overrides | Partial | Correct category (sender); payee re-tag in Finance | No per-message tag override yet |
| 1.21 | P1: local encrypted backup and restore | Partial | Settings > Local backup and restore | v0.8 .smsm file with optional passphrase; no restore preview |
| 1.22 | P1: dual SIM | Built | Composer SIM chip; filter SIM | SIM filter shows only with two SIMs |
| 1.23 | P1: spam, archive and star | Built | Long-press actions; Spam, Starred, Archived chips | Pin renamed Star; Archive is new |
| 1.24 | P1: CSV export | Not built |  | Next build |
| 1.25 | P2: advanced rules, quick-reply templates, scheduled SMS, vault, local ML, Smart Peek | Not built |  | Follow-up by design |
| 1.26 | Non-goal: no bank linking, payments, cloud verification, remote AI | Built |  | None present |
| 1.27 | Non-goal: no external OTP overlay | Built |  | Overlay and SYSTEM_ALERT_WINDOW removed |

## 2 Information architecture

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 2.1 | Inbox: header Messages, search, filter, quick theme switch | Built | Inbox header |  |
| 2.2 | Inbox: pinned OTP, category chips, list, compose button | Built | Inbox |  |
| 2.3 | Finance: credits, debits, spend categories, bank filters, dues, drill-down | Built | Finance tab |  |
| 2.4 | Finance: refunds and reversals reported separately | Not built |  | Tagged in inbox and threads, not yet totalled in Finance |
| 2.5 | Finance: optional export | Not built |  | With CSV export |
| 2.6 | Reminders: pending and completed, dates, title, amount, source SMS | Built | Reminders tab | Overdue, Upcoming, Completed |
| 2.7 | Reminders: confirm, edit, snooze, dismiss, complete | Partial | Reminders cards | Complete, Undo, Dismiss, View source. No edit or snooze; items are listed, not proposed for confirmation |
| 2.8 | Settings: appearance, OTP privacy, notifications, rules, folders, backup, role, About | Partial | Settings tab | All except rules |
| 2.9 | Thread: back, sender, message count | Built | Thread header |  |
| 2.10 | Thread: per-thread filter and search | Not built |  |  |
| 2.11 | Thread: dated cards, original texts, reply | Built | Thread |  |
| 2.12 | Compose: recipient, SIM selector, message, send and delivery state | Built | Compose (from v0.8) | Draft keeping not re-checked |
| 2.13 | Secondary folders: All ... Archived, custom rules and Smart Folders | Partial | Inbox chips | All folders and Smart Folders; custom rules not built |
| 2.14 | Four bottom tabs: Inbox, Finance, Reminders, Settings | Built | Bottom bar |  |
| 2.15 | Opening a sender shows the whole conversation with date dividers | Built | Thread |  |
| 2.16 | Back restores prior category, filters and scroll | Built | Inbox, Results | Screens are kept while you go back |
| 2.17 | Active OTP above chips, fixed while the list scrolls, hidden off the inbox | Built | Inbox |  |
| 2.18 | One search and filter entry point, global or within thread | Partial | Inbox search and filter icons | Two icons; no within-thread scope |
| 2.19 | Filter count, clear and reset, empty states | Built | Filter page; Results header |  |
| 2.20 | First launch: privacy, default role, permissions, indexing, inbox | Built | Setup (from v0.8) |  |
| 2.21 | Role denial and role loss guidance | Built | Inbox banner; Settings > Default SMS app |  |
| 2.22 | Explicit states: empty, no matches, send pending or failed, etc. | Partial | Lists, thread | Main ones shown; storage failure and clipboard unavailable not all covered |

## 3 Visual identity and accessibility

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 3.1 | Approved icon and splash artwork, no redraw | Built | Launcher, splash, About, Settings | Your calendar-free envelope icon |
| 3.2 | About: icon plus ACMPro Labs light and dark lockup | Built | Settings > About | PNG from your prototype |
| 3.3 | Official logo colours fixed whatever the accent | Built |  |  |
| 3.4 | Material 3-inspired custom look; Inter or platform sans-serif | Built |  | Platform sans-serif |
| 3.5 | Surfaces: light #F6F7FA, dark #12151B, AMOLED #000000 | Built | ui/Ui.kt Palette |  |
| 3.6 | Accents: Royal Blue, Teal, Lavender, Copper, Rose, Slate | Built | Settings > Appearance |  |
| 3.7 | Density Compact, Comfortable, Spacious | Built | Settings > Appearance | Your compact and comfortable request |
| 3.8 | Message text 12 to 20 sp, default 14; respects system font scale | Built | Settings > Appearance |  |
| 3.9 | Quick light and dark toggle | Built | Inbox header |  |
| 3.10 | Optional wallpaper-based colours | Not built |  | Optional in spec |
| 3.11 | 48 dp targets, accessible eye labels, amount and status labels | Partial |  | Main controls labelled; not audited with TalkBack |
| 3.12 | Never colour alone; financial colours independent of accent | Built | Tags | Symbol and label with every tag colour |
| 3.13 | Respect reduced motion | Built | Splash | No motion when animations are off |

## 4 Active OTP card

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 4.1 | In-app card at top of inbox, any category; no overlay permission | Built | Inbox |  |
| 4.2 | Parser extracts code with issuer; amounts and references not misread | Built | core/Rules.kt CodeDetector | Delivery codes not tagged as OTP |
| 4.3 | Validity known: countdown and progress from receipt | Built | OTP card | Tested in simulation |
| 4.4 | Validity unknown: 1, 3, 5 or 10 min estimate (default 5), labelled estimated | Built | OTP card; OTP privacy page |  |
| 4.5 | Mask by default; eye toggle; re-mask after 5, 10, 30 s or never | Built | OTP card; OTP privacy page | Default 10 s |
| 4.6 | Mask when backgrounded, if set | Built | OTP privacy page | On by default |
| 4.7 | Copy in one tap, optionally while masked; doesn't restart countdown | Built | OTP card | Shows Copied |
| 4.8 | Several codes: newest first, switch between them | Built | OTP card 1 / 2 | Tap to switch, not swipe |
| 4.9 | Same sender's new code replaces the older one | Built | OTP card |  |
| 4.10 | Expired card removed; dismiss hides card, not the SMS | Built | OTP card | Tested in simulation |
| 4.11 | Reopen: rehydrate from stored deadline, no timer reset | Built | codes table |  |
| 4.12 | OTP hidden on lock screen by default | Built | Notification |  |
| 4.13 | Optional screenshot protection | Built | OTP privacy > Prevent screenshots |  |
| 4.14 | Clipboard auto-clear where safe | Partial |  | Copied as sensitive so previews hide it; no auto-clear |
| 4.15 | Expired OTP SMS deletion only by explicit opt-in | Built | OTP privacy > Delete expired OTP messages | Off by default, asks before turning on |

## 5 Classification, filters, threads

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 5.1 | Priority: user overrides, sender rules, templates, heuristics, unknown | Built | core/Rules.kt Sorter |  |
| 5.2 | Categories: Personal, Transactions, Bills, OTP, Travel, Deliveries, Offers, Spam | Built | Inbox chips |  |
| 5.3 | Custom user categories and rules | Not built |  |  |
| 5.4 | Optional on-device ML | Not built |  | Later by design |
| 5.5 | Date: day or range, presets today, yesterday, last 7 days, this month | Built | Filter page | Local calendar days |
| 5.6 | Contact or sender: name, phone, sender ID | Built | Filter page | Confirmed aliases not built |
| 5.7 | Keyword: text, amount, account suffix, reference | Built | Filter page | Amounts match with or without commas |
| 5.8 | Advanced: type, min and max amount, SIM, unread, starred | Built | Filter page |  |
| 5.9 | Advanced: category, bank or account, archived status | Not built |  |  |
| 5.10 | AND across fields; OR within multi-select | Partial |  | AND only; each field single-choice |
| 5.11 | Validate start not after end, min not above max | Built | Filter page |  |
| 5.12 | Smart Folders: named query that updates by itself | Built |  |  |
| 5.13 | Filters inside a thread | Not built |  |  |
| 5.14 | Tags and metadata above the original text in threads | Built | Thread cards |  |
| 5.15 | Personal threads as chat bubbles with reply | Built | Thread |  |

## 6 Tags and cards

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 6.1 | Per-message tags: Credit, Debit, Refund, Bill due, Failed, Reversal, OTP, Offer | Built | core/Semantic.kt; rows and threads | Spec colours and a symbol |
| 6.2 | Card purchase counts as debit even with 'credit card' in text | Built |  | Unit-tested |
| 6.3 | 'Credit card', 'available balance', 'limit' never income | Built |  | Unit-tested |
| 6.4 | Ambiguous messages stay unknown | Built |  | No tag rather than a guess |
| 6.5 | Credit and debit card: tint, tag, signed amount, original SMS | Built | Thread |  |
| 6.6 | Credit and debit card: merchant, account, reference as fields | Partial | Thread | Highlighted inside the text, not as separate fields |
| 6.7 | Bill card: amber, amount, due date, create-reminder action | Partial | Thread; Reminders | Bills go to Reminders by themselves; no button on the card |
| 6.8 | OTP card in thread masked while active | Changed | Thread | Code shows in full inside its conversation, with Copy; lists keep it masked |

## 7 Finance, reminders, productivity

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 7.1 | Monthly credits and debits, spend distribution, account summaries, dues, drill-down | Built | Finance tab | From v0.8 |
| 7.2 | Refunds and reversals reported separately in Finance | Not built |  |  |
| 7.3 | User adjusts categories | Built | Finance: tap a spend to re-tag the payee |  |
| 7.4 | User marks duplicates | Not built |  |  |
| 7.5 | Failed events and pending bills excluded from cash flow | Built |  |  |
| 7.6 | Own-account transfers and card bill payments not double-counted | Built | Finance | From v0.8 |
| 7.7 | CSV export, user-started, with warning | Not built |  |  |
| 7.8 | Extract dues, travel and delivery dates locally | Built | Reminders |  |
| 7.9 | Every reminder links to its SMS | Built | View source |  |
| 7.10 | No duplicate reminders for repeated alerts | Built |  | One per biller, card or reference |
| 7.11 | Uncertain timing labelled as estimate | Built | Reminders | Shown as About |
| 7.12 | Overdue and completed kept apart; completing never settles a bill | Built | Reminders |  |
| 7.13 | Rules: classify, star, archive, silence, with preview | Not built |  |  |
| 7.14 | Inbox Zero bulk actions with undo | Not built |  |  |
| 7.15 | Spam: blocklist, keywords, suspicious-link heuristic; recoverable | Built | Settings > Spam and blocking (from v0.8) |  |
| 7.16 | Quick-reply templates and saved drafts | Not built |  |  |
| 7.17 | Scheduled messages and private vault | Not built |  | Later by design |

## 8 Splash and settings

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 8.1 | System splash, then a light brand transition | Built |  |  |
| 8.2 | Icon 65% to about 108% then 100%, gentle spring | Built | ui/Splash.kt |  |
| 8.3 | Wordmark fade-up; footer 'An ACMPro Product' and Labs identity | Built | Splash |  |
| 8.4 | 600 to 900 ms, no forced wait when the inbox is ready | Built | Splash | Leaves when ready after 0.75 s, never over 1.8 s |
| 8.5 | Warm launch shows the screen at once; reduced motion respected | Built |  |  |
| 8.6 | Crossfade to first-run onboarding | Partial |  | On a fresh install the splash starts after setup; left as is since you said the splash is fine |
| 8.7 | AndroidX SplashScreen | Changed |  | Android's own launch screen instead; AndroidX can't be fetched on this build machine |
| 8.8 | Appearance defaults | Built |  | System theme, Royal Blue, Comfortable, 14 sp |
| 8.9 | OTP privacy defaults | Built |  | Masked, copy while masked, re-mask 10 s, mask on leaving, 5 min fallback |
| 8.10 | Messages group: role status, notifications, dual SIM, categories, spam, rules, folders | Partial | Settings > Messages | Rules and category management not built |
| 8.11 | Data group: backup, restore, export, index status and rebuild, delete | Partial | Settings > Data | No export or index status |
| 8.12 | About group: icon, version, ACMPro attribution, rate app, privacy, licences, release notes | Built | Settings > About |  |
| 8.13 | About group: feedback email and report issue | Changed |  | Removed on your word (free app) |

## 9 About, support, assets

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 9.1 | About copy: SMS Master / Version 1.0.0 / An ACMPro Product / Designed and developed by ACMPro Labs, India / Free. Offline. Private. | Built | Settings > About | Word for word; tested |
| 9.2 | Google Play ratings and reviews as main feedback | Built | About > Rate and review |  |
| 9.3 | One dedicated support email | Changed |  | Removed. Play Console still needs a developer contact on the store listing |
| 9.4 | Report an issue as an editable mail draft | Changed |  | Removed with the email |
| 9.5 | No WhatsApp support, live chat, ticketing, tracking SDK | Built |  | None present |
| 9.6 | Links to privacy policy, licences, release notes, store | Built | Settings > About | In-app text pages |
| 9.7 | Product icon in launcher, adaptive icon, splash, About, store | Built |  | Play icon 512 px in brand/ |
| 9.8 | ACMPro Labs logo light and dark | Built | Splash, About |  |
| 9.9 | Name SMS Master everywhere | Built |  |  |
| 9.10 | Keep package ID and signing key unless migration is reviewed | Changed |  | New package in.acmpro.labs.smsmaster (your Play Console name) and new keys on your choice; v0.8 data isn't carried over |

## 10 Architecture

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 10.1 | Kotlin with Jetpack Compose | Changed |  | Kotlin with Android Views; Compose libraries are blocked on this build machine |
| 10.2 | Default SMS handler: receive, send, carrier errors, delivery, SIM, role loss | Built | msg/ | From v0.8 |
| 10.3 | Telephony provider as source; SQLite index of derived data | Built | data/Db.kt (v5) |  |
| 10.4 | Classification layer with overrides | Built | core/ |  |
| 10.5 | OTP lifecycle, finance, reminders, folders, backup services | Built |  | JobScheduler in place of WorkManager |
| 10.6 | ViewModel, DataStore, paging | Changed |  | Plain screens, SharedPreferences; lists capped instead of paged |
| 10.7 | Keystore-backed encryption for sensitive derived data | Partial |  | Backup passphrase is Keystore-wrapped; derived tables are in app-private storage, not encrypted |
| 10.8 | Data model: MessageIndex, Classification, Otp/Reminder, Rule/Folder/Preferences | Changed |  | Tags worked out on the fly; codes, money, plans, reminder_state tables; folders in settings |
| 10.9 | Source of truth is the provider message ID; no duplicate rows | Built |  |  |

## 11 Security and release

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 11.1 | SMS permissions only after the default role; stop on role loss | Partial | Setup; inbox banner | Role asked first; role loss shows guidance |
| 11.2 | No INTERNET permission; no SDKs sending SMS, telemetry or ads | Built | Manifest | Checked with aapt |
| 11.3 | Derived records deleted with source; retention defined | Partial |  | Rebuild and Delete worked-out data available; no automatic purge on SMS delete |
| 11.4 | Sensitive data excluded from cloud backup | Built | Manifest backup rules |  |
| 11.5 | Encrypted backup: authenticated, versioned, preview, duplicates, rollback | Partial | Backup (from v0.8) | No restore preview |
| 11.6 | OTP privacy: notifications, clipboard, screenshots, no logs, never sent | Built |  |  |
| 11.7 | Privacy policy published; Data Safety consistent | Not built |  | In-app text ready; public URL and Play forms are yours to do |
| 11.8 | Launch gates: privacy, Android device tests, Play forms, release | Not built |  | Needs your phone test, then Play Console steps |

## 12 Acceptance tests

| ID | Requirement | Status | Where | Note |
|---|---|---|---|---|
| 12.1 | AC-01 Offline | Partial |  | No network use by design; airplane-mode run not done |
| 12.2 | AC-02 OTP | Built | Simulated test | Countdown from receipt, eye, copy, switch, dismiss; no overlay |
| 12.3 | AC-03 Filters | Built | Simulated test | Date, sender, keyword, type, amount; invalid range blocked |
| 12.4 | AC-04 Thread and tags | Built | Simulated test | Tags and signed amounts checked |
| 12.5 | AC-05 Appearance | Partial | Screens drawn in light, dark, AMOLED, Compact, Spacious | Font scaling not tested |
| 12.6 | AC-06 Startup | Partial |  | No artificial delay; not measured on a large history |
| 12.7 | AC-07 Finance and reminders | Partial |  | Bills and failed not counted; dedupe of duplicates not built |
| 12.8 | AC-08 Privacy and support | Partial |  | No uploads; role-loss blocking not tested |
| 12.9 | AC-09 Backup and export | Not built |  | Not tested in 1.0; export not built |
| 12.10 | AC-10 Messaging | Not built |  | Needs your phone |

## Your own asks on 31 Dec

| Ask | Status | Where |
|---|---|---|
| Compact and comfortable message views in Settings | Built | Settings > Appearance > Message density (plus Spacious from the spec) |
| Remove the email address from the app | Built in build 2 | About, Settings, privacy text |
| Sideload APK first, Play bundle after your test | APK done; bundle waits on your test | |
