# RedLine Launcher (formerly RedLine)

Native Kotlin + Jetpack Compose. Original icons/design only (no Apple assets).

## Phase 1 (v1.0.x)
- Home screen: 4x6 icon grid, pages (swipe), page dots, 4-slot dock
- Rounded-square icons (adaptive icon layers clipped iOS-style)
- Long-press an icon: menu (Open / Edit Home Screen / Remove / App Info / Delete)
- Long-press + drag: rearrange, move between pages (hold at screen edge), move to/from dock
- Jiggle mode with "-" badge (removes from home, app stays in the list), "Done" button
- Swipe down: search. Swipe up: all apps list
- Banner to set it as the default launcher (Android role request)
- Wallpaper = system wallpaper

## Phase 2 (v1.1.x)
- Folders: drag an icon onto the middle of another icon and hold (~0.5s) -> folder. Tap to open, rename on top,
  long-press an app inside to get "-" badges and remove it. Folders with <2 apps dissolve.
- App Library: last page, apps auto-grouped (Social, Productivity, Entertainment, Games, Utilities)
- Dock: translucent glass look with border (true blur of the system wallpaper is not possible for a normal app)
- Smoother reflow / folder-merge pulse / folder open animation

## Phase 3 (v1.2.x) - app name and icon: RedLine, package com.spywell.iui
- Today page (left of home): clock + date, battery (level, charging, temperature), storage widgets
- Settings (long-press an icon > Edit Home Screen > Settings): icon shape (squircle/circle/square),
  icon size, show/hide names, icon pack (ADW/Nova compatible packs from the Play Store), make default, reset layout
- Not done: weather widget (needs location + internet), Android system widgets (AppWidgetHost)

## v1.3.x (friendlier)
- Frequently used: RedLine counts app opens (needs 2+ opens). Shown on the Today page, as the first card in App Library,
  and as a row in search. "Make a folder on home screen" on the Today page turns it into a real folder.
- All apps list is A to Z with letter headers; keyboard Search key opens the first result
- Search box on the Today page, haptic feedback on long-press / folder merge
- One-time welcome tips (Settings > Show tips again), Settings > Clear frequently used list
- Navigation gestures: Android turns off its own gesture navigation for any non-system launcher. RedLine cannot change
  that; Settings has a shortcut to the Full Screen Gesture app, which provides back/home/recents swipes on any launcher.

## RedLine design (v2.0.x)
Palette: white #FFFFFF, red #E53935, deep red #C62828, text #111111, secondary #666666, light red #FFEBEE, divider #FFCDD2.
- White home, red headings, black text, widgets = white + 2dp red border + 18dp corners, search bars with red outline
- Every app icon is restyled: white tile, red outline, red (or black) glyph. Settings > Icon style: Original / Red on white /
  White on red / Black on white. Icons with no clean logo shape are recolored red/black/white.
- Dock has 5 slots. Today page: greeting, search, frequently used, clock (large / minimal / analog), battery, storage.
- App drawer (swipe up) has a red ALL APPS heading, A-Z, frequently used row. Settings > Theme: RedLine or Classic dark.

### Roadmap from the RedLine master prompt (not done yet, built phase by phase)
- Weather widget (needs internet + location permission, so a deliberate opt-in), world clock, calendar, to-do, notes, music
- Android AppWidgetHost (third-party widgets, resize, persistence)
- Gesture engine settings (double tap lock, pinch overview, two-finger swipe). Android only allows opening the notification
  shade / locking the screen through an accessibility service, so these need that opt-in.
- Hide apps, custom labels, wallpaper picker, grid size, widget border / radius settings
- Modular Gradle split (launcher-core, icon-engine, widget-engine ...), DataStore/Room, tests

## Build
Push to `main` under `apps/ios-launcher/**` builds the APK. Version lives in `version.properties`
(shown in the app: open search/all-apps, scroll to the bottom; also in the APK file name).
Signing key: `signing/launcher.jks` (do not change, or updates will not install over old versions).

## v2.2 – v2.6 (tile home)

- Simple mode (default): tile pages + app drawer. The classic iOS-style home is still behind Settings > "Simple: tiles + app drawer".
- Swipe right from the first home page = **Widgets** page; swipe left = more home pages; **blank pages** can be added (Edit > swipe to the last page > "+ Add blank page").
- Swipe up on the dock / page dots = app drawer. Swipe from the right edge = Control Centre.
- Edit mode: drag tiles, resize, move to next page, remove, add built-in tiles and phone widgets (AppWidgetHost).
- Groups screen (auto categories + "Mere Apps"), RedLine tile with Spywell logo and developer credit.
- Not done yet: weather tile, POCO-style settings layout, in-launcher double-tap-to-lock, widget resize by drag handles.

## v3.0 – Kid mode (parental control)

- Settings > Parental control > Kid mode. First time: set a 4-digit **recovery PIN**, choose allowed apps (default: dialer, contacts, messages, camera, gallery, clock, calculator), turn it on.
- Kid home shows only the allowed apps. Every other app is in the **LOCKED FOLDER**, which opens only after a **fingerprint** (BiometricPrompt, biometrics only: the phone's pattern/PIN/password is not accepted). The recovery PIN is a fallback for a failed sensor (5 wrong tries = 60 s lock).
- A parent session (5/10/30/60 min) starts after unlocking; it ends by itself or with "Lock now".
- **Enforcement:** optional accessibility service "RedLine Kid Lock" (reads only the package name) sends HOME when a locked app opens from notifications / recents. Without it apps are only hidden, not blocked.
- Limits: a fingerprint of any person enrolled on the phone opens the folder; a child cannot uninstall RedLine or change settings only while the accessibility service is on and the Settings app stays locked.
