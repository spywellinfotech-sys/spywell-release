# FollowUp (formerly My Contacts)

Personal contact list. Native Kotlin / Jetpack Compose. Contacts are stored in the app's own file (`contacts.json` plus a rolling `contacts.bak.json`), so they cannot vanish because of a phone-contacts sync problem. Android's backup (allowBackup) keeps a copy too.

## Features
- Add / edit / delete contacts: name, phone, phone 2, email, note.
- **Call** (opens the dialer with the number, no permission) and **WhatsApp** (wa.me chat; 10-digit numbers are treated as Indian +91) buttons on every row.
- **Groups**: Buyer, Supplier, Family, Friends by default; add or delete your own from the menu. A contact can be in several groups. Filter the list with the group chips.
- Search by name, number, email or note.
- **CSV export** (backup) and **CSV import**. Export columns: Name, Phone, Phone 2, Email, Note, Groups (separated by `;`).
- **Phone / Google contacts import**: reads the contacts on the phone (this includes Google Contacts synced to the phone) after the READ_CONTACTS permission. A Google Contacts CSV (from contacts.google.com > Export > Google CSV) can also be imported with CSV import.
- **Accounts**: contacts imported from the phone remember which account they live in (each Google email, Phone, SIM...). A second chip row filters by account, with "Sab accounts" for everything and "Sirf app wale" for contacts added by hand. The same person in two accounts stays one contact tagged with both. CSV export/import keeps an Accounts column, and CSV import can tag a whole file with an account name.
- **Delete**: long-press a contact to select (tap to add more, "Sab chuno" selects everything shown), then the bin icon; or menu > "Dikhaye gaye N contacts delete karo" to delete whatever the current filter shows (e.g. one whole account). Deleting only removes contacts from this app's list, never from the phone or Google account.
- **Duplicates**: menu > "Duplicates dhundo / merge karo" lists contacts that share a phone number (last 10 digits) or an email. Per group: Merge (numbers, email, notes, groups and accounts join into the fullest contact; extra numbers / names go into the note) or delete the other copies. Top buttons do it for every group at once ("Sab merge karo" / "Extra copies delete karo"). Only this app's list changes.
- **Calls tab**: your phone's call log grouped date-wise (Aaj / Kal / dd MMM yyyy), with type (aaya / gaya / missed), time and duration. Filters: Aaj, Kal, 7 din, 30 din, any picked date, and Missed / Aaye / Gaye. Search by name or number. Call and WhatsApp buttons on each row, and a + button to save an unknown number as a contact. Needs the READ_CALL_LOG permission (asked on first open).
- **SMS tab**: received and sent messages grouped date-wise with the same date filters and search (name, number or text). Tap a message to expand it. Needs the READ_SMS permission (asked on first open). Call/WhatsApp buttons appear for real phone numbers.
- Call log and SMS are only read from the phone and shown; nothing is stored in the app or sent anywhere.
- **Tasks tab** (bottom bar): follow-ups, commitments (with amount) and plain tasks, each with a date and time. A phone notification fires at that time, and every morning at 9:00 a summary lists today's and late tasks. Alarms are re-armed after a reboot. Tasks can be made from a contact (Edit screen > "+ Task"), from the call log (the clock button on each call), or after a call. Stored in `work.json` with a backup copy; not part of the CSV export.
- **After every call** made from the app: when you come back, it asks how the call went (Interested, Call back, Busy ...), a note, and an optional follow-up (kal / 3 din / 1 hafta, 10:00 AM). History shows on the contact and in telecalling.
- **Telecalling mode** (Tasks tab): queue of a group, all contacts, or missed and unknown numbers from the call log; Call / WhatsApp / Skip, next number after each result. Daily report card (calls, interested, tasks done).
- **Payment due tasks from SMS**: Tasks tab > "SMS se payment due tasks banao" scans the inbox (last 120 days) for bill / EMI / premium / rent / due messages, finds the due date and amount, and lists them; tick the ones you want and they become tasks with a reminder the day before at 10:00. OTP and "payment successful" messages are skipped; already-created ones are not listed again.
- **Theme**: menu > "Theme / Rang": mode (like the phone / light / dark) and 6 colours (Teal, Blue, Purple, Orange, Rose, Green); applies to the header, buttons and chips at once and is remembered.
- **Groups, more**: long-press / tick contacts, then "Group" in the top bar puts them in a group (or makes a new one on the spot, or takes them out of the open group). A "+ Naya group" chip sits at the end of the chip row. With a group open: "+ Contacts jodo" (tick from the whole list), "Naam badlo" (rename) and "Numbers copy" (copies all its numbers, handy for a WhatsApp broadcast list).
- **VCF import**: menu > "VCF file import" reads .vcf contact files (vCard 2.1 / 3.0 / 4.0, Hindi names too): name, up to two numbers, email, note. Same duplicate handling as the other imports.
- **Daily auto-import**: every morning at 9:00 (and when the app opens, at most every 6 hours) the phone / Google contacts are read and the new ones are added to this list (same number = merged, never duplicated). Contacts you deleted in the app are remembered and not brought back; nothing is ever removed from the phone. Menu: "Roz auto-import" on/off and "Abhi sync karo". Needs the Contacts permission.
- **Call history archive**: phones delete call-log entries older than about 30 days. The app keeps its own permanent copy (`calls.json`): it adds the phone's call log every time the app opens and every morning at 9:00, and never removes old entries. Calls the phone deleted before the first sync cannot be recovered.
- **Copy number**: the blue clipboard button on every call-log row copies the number (for example to paste into Truecaller's search; Truecaller has no lookup API for other apps).
- **Force update**: every launch the app checks the newest `followup-v*` release of this public repo (no token needed). If it is newer than the installed version, a full-screen, non-dismissible "Update zaroori hai" screen downloads the APK by itself and opens the installer (Android never allows a silent install: the one "Install" tap in the system dialog is left) (same signing key, so contacts are kept). Offline or a failed check never blocks the app. Menu > "Update check karo" checks on demand. Uses INTERNET and REQUEST_INSTALL_PACKAGES for this only.
- Import skips contacts whose number (last 10 digits) is already in the list, and can put every imported contact into one group.

## Look
Green gradient header with a search pill, colourful avatars (same name = same colour), card rows with call / WhatsApp circles, A-Z sticky sections, group pills, extended "Naya contact" button, friendly empty state, sectioned edit screen with big call / WhatsApp buttons, and a bottom bar for Contacts / Calls / SMS. Light and dark theme follow the phone.

## Version
`version.properties` is the single source of truth. Bump it for every release:
the APK is named `MyContacts-v<VERSION_NAME>.apk`, the release tag is `my-contacts-v<VERSION_NAME>`, and the version is shown in the app header and the menu.

## Signing
`signing/mycontacts.jks` is the fixed sideload key, so each new APK installs over the old one. Do not change it, and keep the repo private.
