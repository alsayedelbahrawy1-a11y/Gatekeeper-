# Changelog

Newest first. One section per release: version, date, codename for major (X.0) releases, then what changed for the user.

## 6.1 - 2026-12-31
- Twelve constellations drawn as geometry: Orion, Cassiopeia, Cygnus, Lyra, Scorpius, Ursa Major, Leo, Taurus, Gemini, Aquila, Perseus and Andromeda.
- A shop lists them with their stardust price and the level that unlocks them; reach the level, or buy early with stardust.
- Pick an active constellation and every finished session fills one of its stars, in order. When the shape is complete it stays in the sky and plays its celebration once.
- The sky draws finished constellations with their lines and the active one filling up; the 6.0 stars stay where they are.
- The gamification text is English throughout, and the titles are Stargazer, Watcher, Seeker, Keeper, Navigator, Sage, Meridian.

## 6.0 "Orion" - 2026-12-31
- A night sky fills with stars: every completed focus session lights one golden star, and the sky keeps them with their date and place.
- The star is born the moment the session ends, with a golden pulse, a sparkle and a light haptic on the completion screen.
- Stardust: one per focused minute, plus ten for a session that ends with no blocked-app attempt during it.
- Levels: the first costs 300 stardust and each one after costs 25 more (300, 325, 350...). A level-up plays the constellation once.
- Seven Arabic titles from راصد to مُرشد, one every two levels, shown under the level.
- The sky is reachable from a card on Today, and a soft starry animation plays behind it.

## 5.12 - 2026-12-31
- Apps tab rebuilt on a RecyclerView: long lists scroll smoothly, the search filter and Most tempted keep working, and the chevron still opens the app's detail page.
- Stats reorganized into four zones: the week card (chart, gold best day, goal pill, focus/allowed/held/passes), receipts and Activity Log side by side, Patterns with the 24h rhythm wave, and Top Apps.
- The block screen's check-in can ask a follow-up question instead of taking one fixed reply.
- +5m now works while a session is paused.
- Break alarm knows whether it is a short or a long break, stops cleanly from the notification, the on-screen button, the next session, skip break and the ten minute safety timeout, and its wake lock is always released.
- Importing a backup asks for the unblock challenge when blocked apps would be removed.
- The dark lock screen keeps readable contrast while the app is in light mode.
- A session that runs past midnight is split across the two days instead of landing on one.

## 5.11 - 2026-12-31
- Settings: the permission badge next to the word Settings is gone. The warning card when permissions are missing and the per-row badges stay.

## 5.10 - 2026-12-31
- Tab order is now Today, Focus, Stats, Apps, Settings.

## 5.9 - 2026-12-31
- Tabs are built once and kept, so switching is instant and you can swipe between pages.
- The session clock no longer clips in landscape and the buttons fit around the mark.
- Stats gained an average line on the week chart and the daily rhythm wave in Patterns.

## 5.8 - 2026-12-31
- UI polish: the halo behind the clock and logo is gone, lighter ripple, fixed-width numerals.
- Daily receipt has a Day | Week switch, Tomorrow's Priority sits under the receipt, and the loading chip no longer sticks.
- Session controls hide after five seconds, the tab bar slides, and the logo is bigger on break and completion.
- New wave and speaker icons.

## 5.7 - 2026-12-31
- Hadith text is set in Amiri.
- Ticket exports are five times sharper.
- Excuses are gone from the receipts.

## 5.6 - 2026-12-31
- The break alarm keeps ringing through a foreground service and stops when you tell it to.
- The break screen stays awake.
- The splash shows on every launch.

## 5.5 - 2026-12-31
- One shared path for drawing shields and for saving and sharing tickets; dead code removed.

## 5.4 - 2026-12-31
- Second AI Studio pass: duplicate declarations fixed and the Gemini reply parser respects the reward rules.

## 5.3 - 2026-12-31
- First AI Studio pass, seventeen fixes: the streak counts only qualified days and Held is counted once.
- Sessions extended past midnight are handled correctly and the receipt notification waits for the right day.
- Notification buttons refresh the countdown, and a closed block screen stops the Gemini retry loop.
- Backup and restore fix the week chart, and blocked apps transfer between devices.
- Gradients are cached, and the app list, day sync and ambience prepare off the main thread.
