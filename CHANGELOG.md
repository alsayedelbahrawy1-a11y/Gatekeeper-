# Changelog

Newest first. One section per release: version, date, codename for major (X.0) releases, then what changed for the user.

## 7.6.30 - 2027-01-02
- The home widgets now refresh whenever the app changes state, not only when a session ends: starting, pausing, ending, a break beginning or finishing, and the countdown being parked all push an update, so a widget is never showing yesterday's number.
- Three widget layouts were re-padded: the awareness card, the pulse card and the week card line up their text the same way at every cell size.
- The session clock fits itself to the width it has, measuring the text and shrinking only when it would overflow, so long times no longer clip in landscape.
- A break that ended while the app was in the background is settled as soon as the block screen or the session comes back, instead of waiting for the next resume.
- The archive grades pending breaks from the data it has now rather than a cached grade, so a finished break shows the right grade on the first look.
- Pending dispatch state survives a restart: the weekly digest anchor, the receipt date and stamps, the hadith of the day, and the ticket's hide and dark choices are remembered while the envelope is being prepared.
- Dialogs opened by the session are tracked and closed with it, and the parked-thought dialog is kept as a single instance instead of stacking.
- The daily cue line clears itself with the day it belongs to, and the guard window chips say plainly which window they turn off.
## 7.6.29 - 2027-01-02
- Settings is five groups instead of one long page: Appearance, Gatekeeper, Protection, Sessions, System. Each opens on its own, carries a one-word badge for its state, and every setting that was there before is still there, in the group it belongs to.
- In landscape Settings is a rail of those five names with the chosen group's cards beside it, so nothing needs scrolling past.
- Focus in landscape is two panes: the cue, the task field and the recent chips on the left, the chosen preset, the preset grid and Start on the right.
- The Archive passport in landscape is a two-column ledger: monuments, marks and the drafts shelf on the left, the paper key and the grade ladder on the right.
## 7.6.27 - 2027-01-01
- Real alpha edge fades on Today, Apps and the block screen: a DST_IN mask up to 21dp that grows with the scroll and costs nothing at rest, replacing the solid background rectangle that left a visible seam over the radial glow.
- The tab bar scrim is a soft alpha fade instead of a solid band.
- Motion: screens open and close, dialogs animate in, Stats slides sideways, the tool button is calmer, the block screen's breath runs at 60fps, and the session states crossfade.
- Archive and Today rebuild less often, so switching tabs is lighter.
- Hairlines are one value across the app.
- Fixes: the weekly digest arrows step correctly, the Held back number on Today is right, the evening plan field lifts the page when the keyboard opens, and the grade backfill moved off the main thread so opening the Archive does not stall.
- Dead code removed: the rarity upgrade chain, the collectibles count, the plate bitmap stub, the pity and dispatch counters, and the paper style accessors. Nothing called them, and the build's method list was updated in the same commit.
## 7.6.26 - 2027-01-01
- First run offers a starter preset pack (Study, Calm, or start blank) and states the privacy and the consequence before anything starts.
- Sage is the primary ink; gold stays reserved for rare marks.
- Week start is a setting, Saturday by default, and it drives the map, the receipt and the weekly digest. Clock format is a setting too, 12h by default.
- The gatekeeper has a tone (Calm, Direct, Reflective) and a reply language (Arabic or English).
- The block screen's replies carry a short factual meta line, and the old jargon labels are now plain: Inside Cover · Month Summary, Grade Ladder · Session Print Tiers, First Day Cover, Se-Tenant Pair.
- Three first-time hints that dismiss themselves once seen: tap the centre for Zen, swipe the receipt, drag to tear the pass.
- Empty states now say what to do next instead of nothing: no protected apps yet, no book yet, no blocked opens yet.
## 7.6.25 - 2027-01-01
- A home screen widget: today's focus and goal percentage, and one button that opens the running session or starts your last preset. It reads its state when it draws, so it survives a restart.
- Static shortcuts on the launcher icon: Start 25m, Flow Session, Lock All Apps.
- Scheduled curfew windows: the times you set lock every blocked app, and the lock screen names the window and when it ends.
- CSV and Markdown export of your sessions from Settings, next to the backup.
- An optional biometric gate, off by default. When it is on, unblocking can be confirmed with the phone's own biometric prompt. Emergency unlock and Strict Block stay code-only, and there is no new library.
- A 24 hour timeline strip in Stats under the map, showing the real focus hours of the selected day.
- The Ember flow scene is now Resonance, with a slower horizon that breathes with the session. A saved Ember choice carries over to Resonance.
- Inside a session: a parked thoughts scratchpad that collects what you jot down and shows it on Session Complete, a strict mode that refuses a pause without the code, and a pause nudge delay you set yourself.
- On the block screen: an urge wave instead of a flat bar, a cool-down redirect once the pause escalates, a friction tier per app that is passed to the gatekeeper, and a reason line that hands back a first step.
- A calibration card and a 7 day pass trend in Stats, and the gatekeeper now sees the trend.
- Clarity: AA colours in both themes, tighter card radii, every micro label under 9.5sp raised, a light oak and linen shelf in light mode, and the Archive tab reads Library.
## 7.6.24 - 2027-01-01
- The session clock no longer clips: 78 and 58 in portrait, 58 and 46 in landscape, 92 and 68 on a tablet, and in landscape the size is capped by height and shrunk to fit the width.
- The clock text keeps its font padding, loses the negative letter spacing and gets side padding, so the digits have room in every layout.
- The flow and session scenes clip their art to their own rectangle, the Ripples are a wide oval instead of a circle, and the Ember is wider and taller, so nothing crosses the clock in landscape.
- A horizontal swipe inside the preset list or the recent-task row belongs to that row now, not to the tabs.
- Two new icons, a receipt and an archive book, used on the receipt row and the library card.
- The hadith card reads "قال النبي ﷺ: ..." with the grade and the book name in Arabic, and the attribution line only appears when there is one.
- The weekly digest's Best Day is ruby on gold.
- The receipt and the digest print the app name and the build's own version in the footer, never a typed number.
- The selected book spine carries a 1.2dp gold edge.
- Smaller things: the preset hero number is 46 instead of 58, presets and recent tasks scroll horizontally instead of wrapping, settings keeps its scroll position after a change, the stats footer loses the redundant See stats link, and only unfinished tasks are offered as recent tasks.
## 7.6.23 - 2027-01-01
- The block screen no longer comes back at you: the service knows when the block screen is up or an unlocked app is launching, so it stops kicking that package. Kicks are single-flight with a 1.6s cooldown.
- A granted pass buys 1.5s of grace, so the service does not re-block the app the moment it opens.
- The exit-warning pill and vignette cancel their animations when the warning is dismissed.
- The service only presses Home when the blocked app is actually on screen; otherwise it opens the block screen directly.
- Block screen: an unlocked app opens straight away instead of passing through the screen, a tear runs once, the screen finishes and leaves the task list, and a blocked app with a blocked companion (ReVanced and friends) says so before you grant a pass.
- Tabs: the page is built and the styles settle even when the index did not change, the pager follows the tab you pick, and tapping the tab you are already on brings it back into place.
- A live pass survives midnight: only passes that have actually expired are cleared, and a stale break-alarm flag is cleaned up when the alarm is not ringing.
- If you leave the app during the launch ritual, the notification permission is asked the next time the session renders instead of being skipped.
## 7.6.22 - 2027-01-01
- The receipt and the weekly digest are compressed for sharing: the app and session list, the Outcomes line, the chart key, the tilted CLEAN DAY / CLEAN WEEK stamp and the duplicated version line are gone. The portrait stamp is 114 instead of 174, so the page is shorter.
- NET FOCUS replaces NET TIME SAVED, reading +3h 39m or -30m.
- The weekly digest drops TOP FOCUS TASKS and MOST PASSED APP, and its desk and paper are unified on Ledger Cream.
- The 14D streak shows only on today, serials read DAY 001/365 and WK 01, and a +N MORE STAMPS counter takes the place of the long list.
- Perforations read properly on the dark and gold stamps: a stronger teeth rim on G4 and G5 and on the monthly gold plates, and a raised mat behind them in the book viewer and on the dispatch reveal.
- Imperforate Proof is unmistakable now: straight cut edges, a double gold frame and four crop ticks.
- Any version the app prints comes from the build itself, so a receipt can never show a stale number again.
## 7.6.21 - 2027-01-01
- The session clock is bigger: 85 in portrait and 63 for H:MM:SS, 68 and 52 in landscape, 96 and 72 on a tablet, all from one dimens file so no mode drifts on its own.
- The break screen calmed down: the gradient mist is about half as strong, the waves settle to a thin line when the break finishes instead of staying spread out, and the time bar is drawn at 60fps instead of resizing a view.
- Stop alarm can no longer end up under the content in landscape. The backdrop is measured from whichever anchor is actually on screen, with a 12dp gap, and the block above it scrolls instead of crowding.
- Session Complete pulses once when it opens, then holds still.
- Zen keeps a 2dp hairline, a 1.06 scale, 0.23 mist and a 420ms crossfade.
- The break message reserves two lines, so it no longer gets cut.
## 7.6.20 - 2027-01-01
- Sealed Dispatch rotates now, so opening an envelope does not mean turning the phone back.
- In landscape the dispatch screen uses tighter padding and a shorter envelope, so the copy, Mount now and the archive button all fit without hunting.
- Onboarding and the block screen stay portrait on purpose.
## 7.6.19 - 2027-01-01
- The app ticker keeps running during a Flow session, so a granted app's countdown does not freeze at zero.
- When a session has finished and the break has not started, a blocked app now opens a lock screen that says Break waiting, with Open Session and Home, instead of letting the app through.
- The new-stamp chip is a fixed banner in the session done screen rather than an overlay floating over the content.
- The archive shelf keeps its scroll position across a re-render or a rotation, and the specimen link reads All Recent Specimens (last 12).
- The dispatch envelope no longer mounts by itself after three seconds: a Mount now button mounts it and plays the sound, and imperforate proofs get their own badge and label.
- The weekly digest always prints on the dark desk, and the receipt's weekly view keeps its date row, hides the seal card, and says Today sealed and Seal today.
- A session that crosses midnight is judged clean against both days, and the month sheet counts check-ins across the month boundary.
- Today refreshes when the daily goal, the session sound, or the day's blocks and passes change.
- Small fixes: month stamp specs load once and are reused, markdown fences and bold are stripped from the gatekeeper's reply, the duplicate favourite listener is gone, and every month of the year gets a shelf slot even when empty.
## 7.6.18 - 2027-01-01
- The app rotates: Today, the Archive, the specimen sheet and the trophy inspector are free to turn, while onboarding, the block screen and the dispatch screen stay portrait on purpose.
- Sizes come from three dimens files (default, landscape, sw600dp), so horizontal padding, the shelf height, the session clock and the session mark follow the screen instead of a fixed number.
- The book page reads its paper from the interface colours, so it is paper in light mode and dark paper in dark mode instead of hardcoded near-black.
- The session clock and the animated scene now have separate zones: clock above the art in portrait, clock left and art right in landscape, measured from where the views actually are, so nothing is dimmed over the animation.
- The section is called Archive everywhere, and its first tab is Books instead of Library.
- Activity and History shows the tasks and sessions for the day you pick on the ninety day map, under the map, instead of a long repeated log below.
- The receipt is reachable from two places only: the Receipts card on Today and the end of day notification.
## 7.6.17 - 2027-01-01
- The hold ticket has a Focus instead button: it opens the Focus tab, records the resistance, and never opens the blocked app.
- The break chip in the session done screen takes minus and plus, five minutes a step between five and thirty, and a long break stays long only at fifteen or more.
- The Focus tab says when the chosen session would reach today's goal, not just when it ends.
- The weekly digest picks its paper from the week's share of the goal, lists the top three focus tasks with their time, and the app line now counts granted passes instead of attempts.
- Settings reports when the JSON backup was last exported: today, how many days ago, or never, with an amber badge once it passes thirty days.
- App Detail stamps an outcome on any granted pass from the last 48 hours that has none: Done, Cutoff or Drifted, in one tap, and clears the matching pending verdict.
- The Apps tab sorts open apps first, then the ones that tempted you today, then the rest of the protected list.
- Top Apps covers the last 30 days, and All Apps has a Last 30d and All time switch.
## 7.6.16 - 2027-01-01
- One safe-area engine behind every screen: windows request the short-edge cutout mode, insets are applied when the view attaches rather than before it exists, and nothing sits under a camera hole.
- Every dialog is capped to the usable width and height and scrolls inside itself, so no button clips off-screen in landscape.
- Long labels on Done, Cutoff and Drifted, and the finish buttons, size themselves down instead of truncating.
- Today in landscape is one scroll view with a smaller ring, so the start button is no longer hidden behind the tab bar.
- Break, session done and the launch ritual scroll in the middle with their action buttons pinned at the bottom, and their marks and clocks shrink in landscape.
- The session lock and break lock screens scroll with Home pinned, and the header is balanced so the close button and the app pill no longer overlap.
- On a 320dp screen or at 1.3x font, the app filter row scrolls sideways, the base hold chips take their own line, and the Test key and Change buttons sit under the key text.
- Onboarding keeps the field above the keyboard.
- Sealed Dispatch, the archive inspect screens and the specimen sheet scroll and respect the status bar; the specimen sheet had no status bar inset at all.
## 7.6.15 - 2027-01-01
- The gatekeeper now sees which other apps are open and what you have logged focus on today, and the whole review has a 16 second ceiling across every model. If it runs out, a Cancel button puts your words back in the field.
- The daily receipt stops cutting Arabic task names, picks its paper shadow from the paper colour, and the Today tab picks up a changed tomorrow priority as soon as the receipt closes.
- One tap on a live session or Flow screen hides the controls, and another brings them back. The Flow header reads Flow with the number of locked apps beside it.
- The Focus tab no longer contradicts itself while a session is live: the mode switch is hidden and the hero card shows the real running clock, ticking every second.
- The 90 day heatmap takes a tap. It selects the day, shows that day's focus and allowed time, and offers its receipt. A day with nothing recorded shows no receipt.
- Last 7 Days has a Receipt button on the selected day, and the check-in log opens with the newest 40 entries plus a Show all button.
- The rest shield line says the shield protected the run, in gold, on the day it actually did.
- Settings has a Test key button that asks Google for the model list with no prompt, so it costs no tokens, and reports the model and latency or the real error.
- The hadith ticket has a Reading and Saved switch. Saved hadiths are listed, can be opened in the ticket, and are only removed when you press Remove.
## 7.6.14 - 2027-01-01
- Marking a task done at the end of a session now offers a Next task field, so the session that follows does not print a blank stamp.
- The Focus tab remembers your last three tasks under the task field, one tap to fill it in.
- An evening strip after 20:00 opens today's receipt and takes tomorrow's first task.
- The anti-loop guard now counts every non-emergency pass in the last hour, not only the short ones, so a 4 or 5 minute pass can no longer slip past it. The emergency unlock is unchanged and still typed by hand, so there is always a way through.
- The block screen no longer talks about bounties or rewards: it says a pass auto-closes when the timer ends, and the hold mark is named Iron Wall.
- Pressing Home during a hold now counts as a clean deflection.
- If the Gemini key is missing, the block screen says so before anything waits on it.
- The drifted outcome is amber rather than red, and the lifetime row shows best streak in place of a second active-days tile.
## 7.6.13 - 2027-01-01
- One quiet reminder if a session stays paused for fifteen minutes. Silent, no vibration, no badge, with Resume and an action to open the session and end it.
- It fires once per pause and never twice: a second pause replaces the first alarm instead of adding one.
- It is cancelled the moment the session resumes, ends, or is ended from the notification, and if the session is gone when it fires, nothing is posted.
## 7.6.12 - 2027-01-01
- The Apps tab keeps a live countdown while an app is open, shows the block count in sage green when nothing was let through, and has a Lock button that closes the app at once.
- The flow counter rounds down like a clock instead of up.
- The session-done screen respects the camera cutout.
- Flow backgrounds and the meridian mark stop building a new gradient every frame, so they cost less battery and run cooler.
- If animations are turned off in the phone's accessibility settings, the launch ritual finishes immediately instead of making you wait.
- History reads come from a cache invalidated on every write, and the weekly pace lookup moved off the UI thread, so Today opens faster.
- The faint text in light mode is darker and easier to read.
- The focus-end sound and vibration respect silent mode now. The break alarm still rings on a silenced phone, deliberately.
## 7.6.11 - 2027-01-01
- Flow sessions get visual depth: the scene deepens as the session runs, and the elapsed time is in the notification.
- Holding to finish a flow session takes two seconds now; holding to end a countdown still takes five.
- The session header shows just the duration, without the "Regular ·" prefix.
- The app remembers the last preset you used for countdown and for flow separately, and forgets it cleanly if you delete that preset.
- One stamp per session, even when you extend: 15 plus 5 minutes is one stamp, not two. A countdown that finishes without being logged now records its stamp.
- The weekly relief map moved into Stats with arrows for earlier weeks, and the old Patterns section is gone.
- The Archive has two tabs, Library and Ledger. Kept specimens are back inside the book, four slots with their frozen grades, and the G1 to G5 ladder is a reference key in Ledger.
## 7.6.10 - 2027-01-01
- Today is lighter: the Archive card, the morning briefing card, the contract card and the unlabelled contour picture are gone from it. The library card now lives in Stats.
- The ring speaks plainly: faded with your goal when nothing is logged yet, the real fraction while you work, "Goal reached" when you get there.
- The pace line compares you with the same time of day last week rather than the whole of last week, and when it cannot compare it just states last week's number.
- The week tag shows the seven-day total when the selected day is empty.
- The check-ins card collapses to a single line when nothing happened, with the streak line inside it.
- The start button on Today now opens the Focus tab when no session is running, instead of starting an empty one.
- The daily hadith is still the last card on Today, unchanged.
## 7.6.9 - 2027-01-01
- The last tab is now Ledger instead of Passport, and the lifetime trophies moved out of the fixed header into it.
- Receipt paper colours are no longer unlockables, since the paper is chosen automatically from your goal now.
- Trophies are drawn as monuments in one place instead of being pinned above every page.
## 7.6.8 - 2027-01-01
- The receipt paper now picks itself from how much of your daily goal you finished: five stocks, no manual toggle, and the paper button is gone.
- The day's best stamp prints small and slightly tilted on the receipt, and its postmark is clamped inside the paper instead of running over the edge.
- The outcomes button is renamed to say what it does.
## 7.6.7 - 2027-01-01
- Each month now has five monthly stamps instead of six, each with its own rule and its own tiers: Dawn Focus, Depth, Goal, Active Days, Volume. Every number comes from the month's real sessions.
- A month that has closed freezes its five tiers permanently, so changing your daily goal later cannot rewrite a month you already finished.
- A book earns the Golden Ex Libris when all five of its monthly stamps reach the top tier.
- The five stamps and the Ex Libris sit inside the book's frontispiece.
## 7.6.6 - 2027-01-01
- A stamp's grade is now frozen the moment it is earned and stored by session, so nothing you do later can change a stamp you already have. The first run after this release freezes every stamp mounted before it, once.
- The ladder is named G1 to G5 on the stamp itself: G1 Letterpress, G2 Intaglio, G3 Bichrome, G4 Blind Emboss, G5 Obsidian Gilt.
- Paper and format now follow the month rather than the ISO week, and the ornament follows the notebook, with a fourth ornament added: Cartographic Contour.
- A Swiss Bridge postmark replaces the old arc stamp, the perforation outline is drawn dark on dark and gilt on gilt, and imperforate edges are marked as such.
## 7.6.5 - 2027-01-01
- Opening a book opens it properly: a cloth cover, a frontispiece, then a page for each day that has sessions, with the day's stamps mounted on it.
- Pages turn with a finger drag, with a gutter shadow down the middle of the spread.
- Cover, Front and W1 to W4 buttons jump straight to the cover, the frontispiece, or a week.
- Two long sessions on the same day print as a se-tenant pair: side by side, trimmed at the meeting edge, joined by one shared perforation seam.
- Stamps at grade IV and above sit on a lifted charcoal backing inside the page.
## 7.6.4 - 2027-01-01
- The first Archive tab is now Library, and the month is a book on a shelf instead of a grid of stamps: spine with raised bands, headband, and a printed ticket with the month, the stamp count and the hours.
- The selected book sits pulled a third of the way out, with its cover, its full name, and what is inside it, so the shelf reads as objects rather than cards.
- An annual slipcase row under the shelf holds all twelve months of the year and marks the ones bound so far.
- Each book shows its Notebook Seal count out of four.
- OPEN BOOK opens the current stamp sheet; the book's own pages arrive in the next release.
## 7.6.3 - 2027-01-01
- The envelope no longer advertises odds. "GILDED ODDS" and "BRASS POOL" are gone; the ticket now reads CLEAN or SEALED, which is what the session actually was.
- Opening an envelope now shows the stamp you just printed, at its real size, with its grade and its issue, instead of a hadith card that no longer existed. The reveal header says Stamp Mounted with the grade, and the card opens the Specimen Sheet.
- The hint line says print and mount your stamp rather than reveal your reward, and the button says Specimen Sheet rather than Inspect Foil.
- The morning contract reads MARK DONE instead of CLAIM 2X GILDED, and claiming it no longer opens an envelope that was never real.
- Fixes behind the scenes: the weekly issue rotation was off by one week, grade IV now requires a full session rather than a partial one, sessions that cross midnight now collect their check-ins from both days, dawn is counted by the time a session started, a goal-met day is no longer counted as a rebound, the ledger signature includes mounted stamps and kept specimens so the Archive refreshes, and the receipt desk keeps its paper style.
- No new UI. Nothing is stored differently: the same saved file, read and written the same way.
## 7.6.2 - 2027-01-01
- The pity counter is gone from the envelope screen. It was a number that could no longer move, and a number that can never move again is a lie on screen. Nothing else changed.
## 7.6.1 - 2027-01-01
- Internal cleanup only, nothing changes on screen: the old reward-loop code that nothing calls any more is gone, along with the dead three-a-day cap constant and the old Hadith tab builder. The daily hadith, the stamps and the archive are untouched.
## 7.6 - 2027-01-01
- Morning briefing: the first card on Today is a real echo from your own history. It names the last session you actually studied before today, the weekday and time it started, how long it ran, and how many distractions it held through. No generic greeting.
- The thread stays open: under the echo it names the task you left open, which session of it this will be, and how much time you have already put into it.
- Subject threads in the Archive, built only from your saved focus presets and only by exact text match. Each thread shows its sessions, its hours, and how many of them held. Free-typed tasks never get mixed into a thread, so the numbers cannot drift on spelling.
- Every streak and shame surface is gone from the Archive and from its lifetime stats: no streak count, no "keep your streak" line, no best-streak tile. What is left is real - active days, sessions, total focus time.
## 7.5 - 2027-01-01
- Month close: the whole month lands on one 31 by 24 sheet, day down the columns and hour across the rows. Every session of the month is a mark on it, coloured by what it was - quiet, held twice or more, or finished with a pass - and the sheet never gets deleted or stacked behind a chevron.
- Tapping a mark brings that night back in full: the task as typed, the minutes, how many holds it survived, and where the passes landed.
- Four kept specimens a month, no more. From the sheet you can keep up to four stamps whole; the rest stay on the sheet rather than being thrown away.
- A grade ladder under the sheet counts how many of the month's sessions reached each grade, I through V, from real sessions only.
- The archive bar now prints the real count of stamps mounted this month, with no fraction and no invented target.
## 7.4 - 2027-01-01
- Hadiths leave the reward loop. The daily hadith stays exactly as it was, one card a day, but it is no longer a reward payload: no loot roll, no card collection, no duplicates, no pity counter, and nothing in the Archive counts cards any more.
- Every completed session of 20 minutes or more prints its own session stamp, with no daily cap. The fourth session of a day pays what the first paid.
- The tear ritual is now what mounts the stamp: one tear per session stamp, and if it is left alone the stamp mounts itself after three seconds, so no gesture is ever forced.
- The Archive badge and the Today card count mounted stamps for the month instead of collected cards.

## 7.3.0 - 2027-01-01
- A session stamp: one printed card for one session, carrying the task as typed, the duration, and the temptation record drawn on an arc - an unbroken arc for a quiet session, a diamond for each hold, a hairline break for each pass.
- Five grades, each adding one real printing technique on its own paper stock and its own perforation gauge: I Letterpress, II Intaglio, III Bichrome, IV Blind emboss, V Obsidian Gilt.
- Three weekly issues rotating with the ISO week, each with its own paper tone, border structure, engraving family, numeral treatment and perforation: W01 Architectural, W02 Botanical, W03 Astronomical, and the issue decides the format - portrait, landscape or wide.
- The figure inside the seal is one constructed engraving whose parameters come from the session's own start minute, duration and holds, so the same session always prints the same figure.
- The postmark sits low and left, rotated, in the paper's own ink, and is allowed to run past the edge.
- A Specimen Sheet in the Archive's Stamps tab shows the last twelve completed sessions as stamps, newest first, with the grade and issue each earned.

## 7.2.3 - 2027-01-01
- Opening a past week in the relief atlas shows that week, not this one.
- A week only turns gold when all seven days exist and each met the goal with no passes; an empty week is no longer vacuously perfect.
- Depth counts completed sessions only, so an abandoned long attempt cannot earn Gilded Depth.
- The archive badge counts hadith cards alone and says so, so it can reach its own total instead of stopping at 100 of 109.
- The Rest Shield keeps a set of the dates it was used, and a rebound is counted when a day met the goal and the day before either missed it or was shielded.
- Copy that contradicted the code: 20 minutes instead of 25, and the day seal no longer promises a contract at dawn.
- Removed an unreachable passport stamp, an unused unlock helper and an unused saved field. Sovereign now means only the 500-hour trophy; the rank is Master, the week stamp is Seven Days, and the folio and week labels are Gilded.

## 7.2.2 - 2027-01-01
- The stamp is completely static. The inspect screen no longer tilts the card from the phone's gravity sensor or from finger drag, and the foil sheen is a fixed print instead of a moving highlight.
- The stamp now fills its cell: the card margin around it is a thin mount rather than a frame, and the cell height follows the stamp's own 1.46 aspect plus the name and grade row, so no space is left empty and nothing is letterboxed.
- The inspect screen sizes the stamp to the available screen height, so it dominates that screen.
- The weekly relief atlas is not a collectible: it no longer shares the Today card's collected count, and past weeks read PAST WEEK instead of ARCHIVED.

## 7.2.1 - 2027-01-01
- The monthly stamp is rebuilt: one flat card colour, true punched perforations cut through a transparent layer instead of drawn dots, and an engraved guilloche seal in place of the earlier paper gradients and speckles.
- Geometry is relative to the cell width now rather than scaled from a 180-unit reference, so the seal, the denomination and the overhanging postmark stay inside the cell at any size.
- One typeface family across the stamp, with the Arabic line set in the Arabic serif and no letter spacing.
- Cadence on a finished month shows that month's peak streak instead of today's.

## 7.2 - 2027-01-01
- The museum plates are gone. The Archive is drawn entirely in code now: no downloaded images, nothing photographed.
- Six perforated stamps per calendar month on a 2x3 album sheet: Depth, Goal, Cadence, Restraint, Dawn and Rebound, each computed from real session, day and check-in data, with the paper colour as the grade and a postmark dated the day it was earned.
- Six of six seals the month with its real totals; all six at the top grade makes it a Sovereign Folio. Past months stay exactly as they were earned.
- One topographic relief plate per week, built from that week's real 24-hour focus and drift, and the current week grows the moment a session ends.
- The three 3D trophies now stand for lifetime milestones only: 100 hours, a 30-day streak and 500 hours.
- Rebound counts real recoveries, and a Rest Shield save is now recorded with its date so it counts too.

## 7.1 - 2026-12-31
- Three archive pieces are now 3D: the astrolabe (cel_11), the seal (cel_12) and the shield (cel_13) open as a model that turns under your finger instead of a flat plate.
- The models are generated procedurally (about 71-255 KB each), plain glTF 2.0 with PBR metallic-roughness, no Draco and no KTX2, so gltfio 1.71.5 loads them directly.
- The other 36 plates are unchanged, and so are the dispatch, the draft sketches, Shield Bounty and the passport.

## 7.0 "Obsidian" - 2026-12-31
- The night sky is gone. In its place the Obsidian Archive: 39 public-domain plates from The Met (CC0) to collect.
- A completed session earns a Sealed Dispatch, at most three a day; longer sessions earn more.
- Tear a dispatch open: it cracks with sound and haptics and reveals a plate or one of the hundred hadith cards.
- An early exit logs a Draft Sketch instead, with no dispatch.
- Shield Bounty: holding back from the home screen fills a brass seal, five holds to five of five.
- Focus Passport: what you collected and how the archive has grown.
- The archive card sits on Today and opens the shelves; backup carries the archive with it.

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
