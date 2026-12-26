# den-tv launcher

The den-tv home screen for Android TV and Google TV: the [cleanyourtv](https://github.com/Gathin23/cleanyourtv)
launcher (forked unchanged in the first commit, MIT) with den-tv's looks on top. It installs as
`tv.den.launcher`, so it sits beside the cleanyourtv launcher or replaces it.

## What it does (v1.0)

- **Looks tile.** A Looks tile in the dock opens every look with its wallpaper. OK puts a look on Home and
  Back keeps what is on. The first tile, "Rotate every look", goes back to a new wallpaper every 5 minutes.
- **The den-mix theme is built in.** On the first start the APK copies its wallpapers and settings to where the
  launcher reads a theme, so there is nothing to push. A theme pushed later replaces it as usual.
- **Watchers.** Every watcher in `looks/README.md` follows the focused tile: the eight eye styles, the straw hat,
  Zoro's swords, the Dragon Balls, crows, butterflies, the walkers (Luffy, Gear 5, Zoro going the wrong way
  first) and the rest. Their pictures are rendered from the mockup (`tools/watchers`).
- **Clock styles.** Each look's clock (`thin`, `brush`, `board`, `flap`, `hud`, `term`, `analog`, `ring`, `neon`,
  `crt`, `roll`, `over`, `words`) replaces Home's clock; the date beside it stays.
- **App icon styles.** Tiles keep each app's own banner, full size, and the look's style is a frame over it:
  Wanted poster border, Dragon Ball stars, manga ink, neon edge, jersey stripes, enamel-pin gold, a scorecard
  name strip, pixel blocks, glass sheen, sticker edge, HUD brackets.
- **Wake animations.** When the TV switches on, the look's wake plays: bloom, a HUD or terminal boot, a CRT
  switch-on, a sword slash, a storm, a Sharingan spin, ink spreading, a tunnel and the rest (15). They are off when Launcher settings has animations off or reduced
  motion on.
- **Icon layouts.** Home's row stays one row (so the D-pad works as always), but each look can shape it:
  `formation` (two lines on a pitch), `field` (round the boundary), `arc` (islands along the Grand Line route),
  `shelf` (manga spines, the picked one slides out) and `carousel` (the picked tile big in the middle).
- **Focus effects and extras.** Moving between apps can throw a spotlight, pass a football, draw a ball-tracking
  arc, send ripples or pulse an aura. Extras drift over the wallpaper: flags, floodlight flashes, fireworks, crows,
  petals, embers, confetti, sparks, gold, silver, leaves, wisteria, rain and snow; each scene has its own.
- **Figures, Hero Wall and HUD.** Looks with a figure show a code-drawn character on the right that leans toward
  the picked app and blinks. Hero Wall moves to the next hero at most every 5 minutes. The Geek look adds
  SYSTEM, NETWORK and FEED panels on the right.
- **Big moments.** With live scores on (football-data.org and CricketData.org keys, entered from the phone's
  TV tab → Keys and live data; they stay on the TV), a goal, or every fifty runs, plays the look's celebration: GOAL! with
  confetti, a six sailing out of the ground, a Kamehameha beam, shadow soldiers rising, a punch or Gear 5. A new
  episode slides its card in. Matches update every 2 minutes while live.
- **Badges, smart order and the Shows folder.** Tiles show a red LIVE pill (with the score) on FanCode, Hotstar or
  JioCinema while your match is on, and an orange EP pill on Crunchyroll for a new episode. The phone can sort
  the row by what you watch (now, or every day), and put apps in a **Shows** folder tile on Home.
- **Fan Hub add-on** (`fanhub/`, its own app, `tv.den.fanhub`; its screen is now the Command Centre, below). It fetches each team's next match from
  TheSportsDB (with the score while it is live) and each show's next episode from AniList, and Home shows them
  in the panel under the clock, a countdown before and LIVE during. The launcher stays offline; only the add-on
  goes online. Open **Fan Hub** on the TV for its dashboard, in the colours and wallpaper of the look on Home: the
  next match with a countdown (or the live score), your teams' later matches, the anime week, the weekend's trail
  weather, the next 72 hours, and the phone pairing code. OK fetches again; Menu forgets paired phones.
- **First-time setup.** The first time Home opens, the TV walks through welcome, Wi-Fi and pairing your phone
  (QR code and a 6-digit code that changes every 5 minutes); then the phone takes you through your name, teams and shows, what Home shows
  (greeting, match panel, watcher: each can be off) and a look picked from your interests, while the TV follows
  along. Run it again from the **Set up den-tv** tile at the end of the Looks screen. It needs the Fan Hub app.
- **The phone app.** Pair once (scan the code on the Fan Hub or setup screen); after that the page works whenever
  the TV is on, from any phone on the same Wi-Fi, and you can add it to your phone's home screen. Five tabs:
  - **Looks:** every look by category or search, and your own photos as the wallpaper (they stay on the TV and
    never join the rotation).
  - **Tweak:** the look's watcher, clock, app icons and colour; your name, the greeting, the match panel,
    animations, the wake animation, reduced motion and the idle clock; hide, show and rename apps; teams and shows.
  - **Auto:** looks that change by themselves for match day, India and IPL, a new episode or late night, and
    come back to yours after.
  - **Remote:** arrows and OK (hold an arrow to keep moving), volume, mute, play/pause, Back, Home, sleep, a sleep timer, typing into a search box, HDMI inputs,
    watch now for a live match or new episode, and every app.
  - **TV:** Wi-Fi strength and a speed test, memory and closing background apps, storage, screen time, the kids
    timer, quiet hours and paired phones.

  - **People:** who's watching. Each person has a name for the greeting, a colour and their own look; a guest
    sees only looks for everyone, no match panel and no name, until the TV sleeps. Switch from the phone or from
    the "Watching" tile on the TV's Looks screen.
  - **Your characters** (Looks tab): a picture of yours as a big figure that leans toward the app you pick, or a
    small walker that walks to it; an eyes-closed picture makes it blink. Kept on the TV only.
  - **Widgets on Home** (Tweak tab): "Did you know?" facts along the bottom, the system line, and the weekend
    hike forecast (Open-Meteo, from Friday noon) in the match panel.
  - **Festivals** (Auto tab): Diwali Night for the five days of Diwali, Neon City on New Year's Eve.
  - **More rules** (Auto tab): IPL season (March to May, Wankhede for Mumbai Indians), weekend mornings (Saturday
    and Sunday, 5 to 10, a dawn trail look) and **Surprise me** (a new random look every morning; off at first).
  - **Make your own look** (Looks tab): pick any look's wallpaper, then your own watcher, clock, icons, layout,
    focus effect, wake and extras, and a colour. Up to 20 of your own looks, in the picker under "Mine".
  - **Private profile** (People tab): a PIN-locked person whose own photos show only while they are watching, and
    who never comes up when switching to the next person. The PIN is stored hashed; 5 wrong tries lock it for
    10 minutes. Leaving it (or the TV sleeping) goes back to the first person.
  - **Screen time per person** (TV tab): today's minutes for each person, next to the minutes for each app.

  Pairing only works while the Fan Hub or setup screen shows the code. Back, Home, sleep, typing, opening apps,
  screen time and the kids timer need the **den-tv helper**: on the TV, Settings → Accessibility → den-tv helper →
  On (or from Bugjaeger: `settings put secure enabled_accessibility_services tv.den.fanhub/tv.den.fanhub.Helper`
  then `settings put secure accessibility_enabled 1`; that replaces any other accessibility service that is on).
  The arrows: on Android 13 and later the helper presses the keys; on 12 and earlier it moves the selection to the
  next item itself (scrolling a list at its edge) and clicks it for OK, which works in apps built from Android's own
  views and not in ones that draw their own screens (some players and games). Waking the TV isn't possible for an
  app; the Google TV app does that.
- **Search by voice** (Remote tab): say it into the phone keyboard's mic (a page served over plain http on the
  home network can't use the phone's microphone itself) and the TV opens a search for it across the TV (the global
  search, as the voice button would) or in YouTube (`Voice.search`). **Voice check** reads why the remote's own
  voice button might not listen: whether the Google app is on and may use the microphone, what answers the button,
  and which apps that use the microphone are switched off (a maker's voice or remote-audio service in a debloat
  list), each with the Settings path that turns it back on. It changes nothing itself.
- **Your remote's buttons** (Remote tab → Your remote's buttons). On Google TV the stock home screen answered the
  remote's app buttons, so with it switched off they go dead. The phone teaches the helper a button (`RemoteKeys`:
  it listens for the next one pressed) and picks what it opens: any app, or Home, Back, Sleep, Settings, Mute or
  Play/pause. Arrows, OK, Back, Home, volume and power are never taken. The helper filters keys only while a button
  is set up or being learned, since a key-filtering service can cost some TVs their key repeat. Firmware that sends
  a button only to its own home screen can't be remapped; learning then hears nothing.
- **Your changes to a look, kept or undone.** Changes made in Tweak → This look are saved with that look; it shows
  "Changed" on the phone and on the TV's Looks screen, and **Restore to default look** (in Tweak, or Restore default
  on the look in the list) puts its own parts back. **Save as my own look** keeps the changed version in My looks
  and restores the original.
- **Photo looks.** Looks → Save a photo as a look: one of your photos as the wallpaper with any look's parts, in My
  photos. It stays on the TV, never joins the rotation, isn't shown to a guest, and private photos can't be used.
- **Describe a look.** Looks → Describe a look: a sentence becomes a look of your own. With a Gemini API key
  (TV → Keys and live data; it stays on the TV and the phone can't read it back) Gemini picks the wallpaper and parts from
  den-tv's own; without one, the words are matched to the looks' names. The description is sent to Google.
- **Now playing.** The Remote tab shows the app on the TV, for how long, who's watching and the volume, with Mute.
- **Form and standings.** The Fan Hub shows your team's last five results under the next match (TheSportsDB), and,
  with a football-data.org key, its place in the league table with the teams either side (every 6 hours).
- **Screensaver.** The look on Home drifting slowly behind its own clock style, the date, what's next from the Fan
  Hub (a countdown, or LIVE) and a "Did you know?" fact; the clock moves every minute so nothing burns in. Home's
  idle clock (Tweak → Idle clock on the phone, 10 minutes in den-mix) shows it while Home is open. To use it as the
  TV's screensaver everywhere, run once from Bugjaeger:
  `settings put secure screensaver_components tv.den.launcher/com.gathin.tvhome.DenDream`
  (Google TV's settings only list its own; choosing Ambient mode there again undoes it).
- **Looks by category.** The TV's Looks screen and the phone list the looks in one order, under Football, Cricket,
  One Piece, Dragon Ball, Naruto, Demon Slayer, Jujutsu Kaisen, Anime, Heroes, Outdoors, Seasonal, Together, After
  dark and Geek & code (`category` and `order` in `looks/*.json`).
- **Sachin and Yamal.** Master Blaster (Sachin at Sharjah, the Desert Storm; his straight drive races to the app and
  the crowd chants), Rocafonda 304 and Wonderkid (Lamine Yamal; a trivela curls in to the app) and Barça Wings
  (Yamal and Raphinha; 11 and 10 play a one-two into it). The bat watcher carries the hero's own number.
- **One long row.** Every app sits in one row that scrolls sideways, as in the mockup. The picked app scrolls to
  the middle, and the tiles are sized so the apps either side peek in at both edges. When there are more apps past
  an edge, that edge fades and a pill says how many ("‹ 4", "12 ›"); a slim track under the row shows where the
  focused app is. The focus glow follows the tile wherever the look's icon layout lifts, drops or scales it. Watchers that follow the focused app stay on screen at either end of the row. Hold OK on a tile and
  choose **Remove from Home** to hide an app; the App library button in the top bar lists every app and puts
  hidden ones back.
- **Opening and closing apps.** Opening an app from Home plays an animation from its tile (icon zoom, portal,
  warp speed, sword slash, manga panels, shatter, ink wipe, camera flash), and coming back Home plays one into the
  tile you left (shrink to icon, iris, slide down, shatter out, fade). Tweak → Animations chooses each: match the
  look, one by hand, random, or off.
- **Motion: Full, Calm or Off.** Calm keeps the watcher, the wake (as a plain bloom) and moments, and drops the
  drifting extras and focus effects. A TV with under 1.3 GB of memory starts on Calm.
- **Moving round the layouts.** The carousel wraps round from the last app to the first, and in the formation Up
  and Down move between the two lines.
- **Favourites and Surprise me.** Star looks on the phone; they open a Favourites row at the top of the TV's Looks
  screen and a Favourites chip on the phone. Surprise me puts on a random look (skipping private photos).
- **Sharing a look.** Share one of your own looks as a code, a QR code or a .json file, and import one from a
  friend. Photo looks share without their photo.
- **Picture icons and hiding apps per person.** Tweak → Apps: your own picture for any app's tile (kept on the TV),
  and "Hide for <name>" to hide an app only while that person is watching.
- **Continue and screen-time badges.** A teal CONTINUE pill on an app you left in the last 3 hours, and (if turned
  on) today's minutes on each tile.
- **Keep running.** TV → Memory: apps ticked here are never closed by "Close background apps".
- **Screen care.** Home's contents shift by a few pixels every 3 minutes so nothing stays still long enough to
  burn in (TV → Screen care).
- **Gemini model.** TV → Keys and live data chooses the Gemini model; the key is checked when saved, and a model your key
  can't use falls back to one it can.
- **Set up from the TV alone.** Opening the Fan Hub while den-tv isn't Home offers to make it so: with USB
  debugging on, the Fan Hub connects to the TV's own debugging port (`Adb.java`, ADB's protocol with its own RSA key),
  the TV asks "Allow USB debugging?" once, and `HomeSetup` starts den-tv, switches Google's home screen off, checks
  Home and puts Google's back if it didn't stick, then turns USB debugging off and throws the key away. Holding OK
  on the Fan Hub opens it again, with **Give Home back to Google**. Needs a TV whose USB debugging listens on port
  5555 (most do); see INSTALL.md, way A.
- **Automatic updates.** Twice a day the Fan Hub reads `version.json` from the repo's newest release; a newer den-tv
  or Fan Hub is downloaded, checked (right package, newer, same signing key) and installed while nobody is watching
  Home or the Fan Hub. On Android 12+, with the Fan Hub as the apps' installer, it needs no OK; otherwise the Fan
  Hub's footer says "OK installs it now". The phone's TV tab → Updates shows versions and checks or installs now.
  After a Fan Hub update its helper is switched back on (WRITE_SECURE_SETTINGS, granted at setup).
- **Safer handover.** Google TV's setup wizard is switched off only where it answers Home, and never while it owns
  the saved Wi-Fi network (Android would delete it); TCL's auto-start app-op is granted for the helper. All three
  setup paths (the TV, `install.sh`, `install.ps1`) do the same.
- **Speed up this TV.** cleanyourtv's tested per-model debloat lists ship in the Fan Hub
  (`assets/cleanyourtv.json`, from `tools/cleanyourtv/import.py`); `Speedup` matches the TV by brand and model or
  device codename, and switches off what's ticked over the same Adb session, with cleanyourtv's guards (core
  packages, TV-input software, Settings and input handlers, the keyboard, home screens). Undone from the same screen.
- **Safe mode** (`DenSafe`). Two crashes within ten minutes start Home plain (no look, watcher or animations) until
  an update or a look is picked.
- **Updates wait 3 days** after a release (`version.json` carries its date), except on a TV set to get releases
  first from the phone, or when someone presses Check now.
- **Describe a look, designed whole.** With a Gemini key, Looks → Describe a look has Gemini design a new look
  (name, parts, colours, a title and subtitle, a shirt number, facts and a scene), then paints its wallpaper: Gemini's
  image model where the key allows it, or a poster drawn by the Fan Hub in the look's colours (`LookArt`), with the
  title and number in the hero-wall style. Saved, it's one of My looks with its own "Did you know?" facts. Without a
  key, the words are matched to the looks (filler words ignored, small misspellings and nicknames forgiven).
- **Your widgets** (phone: Tweak → Your widgets), up to 8, none needing a key:
  - Money: markets (indices, shares, gold, currencies; search any share by name) and crypto (Bitcoin, Ether, any
    ticker, in rupees, dollars, euros, pounds or dirhams).
  - Sport: a team's next three matches, live score and last result (football, cricket, basketball, American
    football, hockey, baseball; search any team), and the next Formula 1 race.
  - Around you: weather now, air quality (US AQI and PM2.5), world clocks.
  - Days: a countdown, or a yearly one for birthdays; a country's holidays, or your own calendar (Google Calendar's
    secret iCal address, kept on the TV and never sent back to the phone).
  - Reading: headlines on a topic, three things from "on this day", or a note.

  Home shows them along the bottom, taking turns with "Did you know?"; the Fan Hub shows them in a card that takes
  turns a page at a time when there are more than fit. The Fan Hub fetches them while the TV is on (prices every 5
  minutes, fixtures every 10, weather, air and headlines every 30, calendars hourly) and Home reads them from
  `tv.den.fanhub.widgets`. Sources: Yahoo Finance's public data (can be a little late), ESPN's public scoreboards,
  Jolpica (Formula 1), Open-Meteo, Google Calendar's holiday calendars, Google News and Wikipedia. The Yahoo and
  ESPN ones aren't official APIs and may change.
- **Wizarding World looks.** Owl Post (a castle on the lake; a snowy owl flies to the picked app and hovers,
  flapping), Phoenix Song (a phoenix glides there trailing embers), Chamber of Secrets (a snake slithers along the
  top of the row and rears at the app, flicking its tongue), The Great Hall (floating candles; the owl again) and
  Quidditch Final (the Golden Snitch darts round the app), with Hero Wall posters for Harry, Hermione and
  Dumbledore. `DenWizardWatcher` draws the watchers; the owl, phoenix and Snitch are pictures from the mockup
  (`tools/watchers/sprites.js`), the snake is drawn in code. All of it is code-drawn fan art.
- **Readable text.** A soft shade behind Home's clock and panel, shadows under its text, and hero titles in the
  wallpapers with a dark glow and outline. Tweak → Text contrast: Normal, Strong or Off.
- **A similar TV's list.** A TV with no tested list (say a Konka-built Vu 4K, board keoneae) can use the closest one
  (same brand and maker first, e.g. the Konka-built Vu VIBE TV), but only its parts that are the same on every Android
  TV (`Speedup.PORTABLE`: viewing trackers, Google feedback and partner setup, Play Movies), never the chip's or the
  maker's own and never the Assistant. None start ticked; the same screen switches them back on.
- **Speed-up status** (phone: TV → Speed up): this TV's tested list with each app On or Off, and a button that
  opens Speed up on the TV.
- **Voice assistant** (phone: Remote → Voice assistant, off at first). Home speaks with Android's text-to-speech
  (`DenVoice`): a greeting when the TV wakes (with the next match from the Fan Hub), a line when an app opens or Home
  comes back after one, and goodnight. Its own day and night volumes (set for the line, then yours is put back;
  a fixed-volume TV speaks at its level), night hours with "speak quietly" or "stay silent", chattiness (quiet,
  balanced, full; never two lines within 20 seconds), a name, a language, and per person how it calls them and their
  language. Lines come from `DenVoiceLines` plus a daily batch the Fan Hub writes with Gemini; none repeats within a
  week while others are left. A remote button can be "Goodnight" (says it, then sleeps; Android 12 won't let apps
  catch Power itself).
- **Ask your TV** (phone: Remote). `Jarvis` in the Fan Hub turns a sentence into actions: arrows and OK with counts,
  Back, Home, volume up, down, mute or to a level, play, pause, next, open an app by name, search YouTube (or Netflix
  and Spotify by their own links, else the TV's search), a look by name, a sleep timer, sleep, goodnight, the score
  and the time; English and everyday Hindi without a key. Anything else goes to Gemini with the TV's apps and looks
  and comes back as the same actions (kept to that list) and a reply in the language asked; Home says it.
- **Reactor looks and the Holo Home.** Cyan Core, Ember Core, Stealth and Nebula: grid-floor scenes, the `reactor`
  clock styles (the time inside counter-turning rings round a circle, triangle, hairline or hexagon core, swelling
  with the voice), and `holo` (`DenHoloView`): Home's clock block gives way to a big reactor with the greeting above
  and the date below, glass panels on the right for what's next and what the voice said last, light running down the
  floor, a scan line and rising specks. It sits behind Home's own pills and row, which work as always; still when
  motion is off or Calm.
- **App row position** (phone: Tweak → Home → App row): low (the launcher's own place), middle or high.
- **The assistant's reactor** (`DenReactor`): the Holo Home's centre is the assistant's name ("J.A.R.V.I.S") inside
  rings of ticks, dashes and segments round a bright ring, with a meter that fills with the voice; it turns faster and
  glows while a command comes in (the Fan Hub tells Home, `heard`) or the voice speaks. The time and date sit under it.
  Light comets run along the floor grid towards you.
- **Start-up and wake** (`DenBootView`, Holo Home): switched on from off (Home's first wake within six minutes of
  boot), the reactor builds ring by ring while a systems check types out, "ALL SYSTEMS ONLINE", and it glides into
  place (about 5 s; the voice greets with a start-up line). Back from sleep: a flash of the reactor, a ring of light
  and "WELCOME BACK" (under 2 s).
- **The voice's voice** (phone: Voice assistant → Voice): the TV's own voices for the language, each to hear and
  pick; More voices opens the speech engine's settings to install one.
- **Gemini voices** (phone: Voice assistant → Voice, with a Gemini key): natural male and female voices (Charon, Orus,
  Iapetus, Algenib, Puck, Fenrir, Kore, Aoede) in an Indian English accent, or Hindi. Home asks the Fan Hub
  (`VoiceProvider`, only for apps with den-tv's key; the key never leaves the Fan Hub), which has Gemini's speech
  model say the line (`GeminiVoice`); Home plays it at the voice's volume, glows with its loudness, and keeps the last
  300 lines so repeats are instant. With no key or no internet, the TV's own voice says it.
- **Captions.** A command from the phone shows on the Holo Home's voice card: HEARD › "volume 10", then "✓ Volume 10"
  (or what went wrong), for a few seconds (the Fan Hub tells Home: `heard`, `done`).
- **Jarvis speaks first** (`Jarvis.proactive`, every half minute while the TV is on): ten minutes before one of your
  teams plays, a card over whatever is on (`MatchPromptActivity`: Watch now is picked, so OK puts it on; it goes by
  itself after 25 s) and the voice offers it; a goal or fifty while you're in another app is said out loud; after
  three hours of one app, a nudge to stretch. Alerts follow the voice's on/off, chattiness and quiet hours.
- **Idle command centre** (Holo Home): after three minutes with no key on Home, the row dims and glass panels rise
  with your widgets (air quality as a dial), a light moving across them; any key brings Home back.
- **Holographic tiles** (Holo Home, `DenHoloFocus`): the picked tile swings in from a slight 3D tilt, brackets lock
  onto it and a glint sweeps across.
- **The Fan Hub is a Command Centre** (`CommandCentre`): everything on it can be picked. Matches and episodes (OK puts
  it on, in the app that shows it), your widgets (OK fetches again), quick actions (Ask Jarvis with the TV's
  keyboard, Looks, sleep in 30 or 60 minutes, free up memory, speed up, test the voice, mic test, updates, Wi-Fi,
  pair a phone, the classic dashboard), status chips (online, voice, helper, Gemini, phones, an update waiting) and
  the TV's memory, storage, Wi-Fi and phone address along the bottom. Hold OK for den-tv's setup; Menu forgets phones.
- **Morning and evening brief** (Fan Hub `Brief`, phone: Voice assistant → Brief). The first wake between 5 and 12,
  or between 4 and 11 pm, says the weather, the air, today's matches and new episodes, what's coming up this week and
  (mornings) the markets, and Holo Home shows them for 40 seconds as glass panels in the right-hand column, in place
  of Up next and the voice card, so the app row stays as it is. The idle command centre (3 minutes with no key) hides
  the row completely while it's up.
- **Google Cloud Text-to-Speech** (Fan Hub `CloudVoice`; phone: TV → Keys): the same voices as Gemini's (Chirp 3
  HD: Charon, Orus, Kore…), quicker and with a monthly free allowance, used first when its key is there. Gemini's own
  free speech allows only a few lines a minute; after a refusal it rests ten minutes and the TV's voice speaks
  meanwhile, at once. With Cloud, lines go sentence by sentence; with Gemini, one request per line. A long line's
  sound comes to Home through a pipe.
- **Commands that follow the app you're in** (Fan Hub `Screen`): "search for xyz" searches the app in front (Netflix,
  YouTube, Prime Video, Hotstar, Spotify; the app's own search where it takes one), and "play Stranger Things" plays
  it there: in Netflix its title page straight away when Gemini's search finds it, else the app's search, and with
  reading the screen allowed, the matching result picked. Outside an app, "play …" shows where it streams.
- **Jarvis and the screen** (phone: Remote → Voice assistant → The screen; off unless switched on). Reading the
  words the app in front gives screen readers (the den-tv helper), only when a command needs them: "select Stranger
  Things", "play the second one" (in the selected row), "open My List", "what's on screen?". With **Pictures to
  Gemini** on, a picture of the screen goes to Gemini when an app hides its words (Android 11 and later; apps playing
  protected video come out black). **What can you see?** checks the app on the TV now: what it reveals, how much can
  be picked, whether a picture works, with a small picture on the phone. Nothing read is kept.
- **More with the screen** (reading it allowed; `Screen`): **"what's this?"** (the selected title: what it is, two
  stars, its rating, from Gemini's search), **"skip" / "skip intro"** (the player's own Skip button; and **Skip intros
  for me**, off by default, presses Skip intro, recap or ad by itself while a video app is open, looking every couple
  of seconds), **"English subtitles" / "subtitles off" / "Hindi audio"** (opens the player's language menu and picks
  it, where the player names them), **"continue The Bear"** (plays it, then presses Resume or Continue on its page),
  **"remember this"** (the selected title onto My list), **"What should I watch?" in a streaming app** (Gemini chooses
  from what the app is showing, with a "Select it" button), and **"help me sign in"** (the sign-in code on screen,
  said, and shown on the phone with the link to open; a picture to Gemini when the app hides it and pictures are on).
- **Jarvis respects mute**: with the TV muted (or at volume 0), Jarvis never unmutes it. Its lines show on Home as a
  caption ("🔇 …") instead, and a reply shows on the phone that asked; only the phone's "Hear it" test plays.
- **The phone app, redesigned** (`assets/phone.html`): a dark graphite look with a soft off-white accent (coral for
  alerts, green for status), in Outfit. Four tabs: **Today** (what's on the TV with play and volume, tonight's match,
  air and weather from the brief, quick actions, apps), **Remote** (arrows or touchpad, keys, sleep timer, typing,
  inputs), **Discover** (search, My list, play a link, party mode, what to watch) and **Settings** (grouped: looks,
  Home, Jarvis, automations, people, family, this TV, remote buttons, keys and costs). An **Ask Jarvis** bar sits above
  the tabs everywhere and opens Jarvis as a conversation, with the answers, sign-in codes and links in it. Every card
  of the old app is still there: the page moves each to its new place when it starts. Every page inside Settings has
  one header line (a round back button and its title), cards open with a chevron, switches instead of check boxes,
  quieter hints, selects that fit, a buzz on the remote's buttons, and a coral bar when the TV can't be reached.
  A second colour, the **highlight** (amber by default; sage, rose, lilac or off-white in Settings → This phone), marks
  the tab you're on, switches, labels and Jarvis. **Looks** is a picture grid of each look's wallpaper (the Fan Hub
  shrinks them, `/api/lookthumb`): a tap previews it large, "Put … on" puts it on. Today shows the app's icon and a
  volume slider (`volume_set`). The pairing and setup screens have their own layout (the setup used to stop at once,
  looking for an `#app` that wasn't there). **On the home screen**: a manifest and icons (`/manifest.json`), so Chrome
  and Safari can add den-tv with its own icon, full screen; the phone's back button moves back inside it. The font
  comes from the TV, not the internet. No offline worker: browsers allow one only over HTTPS, and the page is plain
  HTTP on the home network.
- **Gemini costs** (`GeminiUse`; phone: TV → Gemini costs; a Home widget, "Gemini costs"): every Gemini answer's
  tokens priced at Google's rates for its model (Flash-Lite, Flash, Pro, speech, images), searches past 1,500 a day,
  and Google Cloud's voices past a million characters a month; today, this month and the last two weeks, in rupees
  (the rate is set on the phone). On the free tier nothing is charged: it shows ₹0 and what it would be if billed.
  An estimate; Google's bill is the real figure.
- **Routines** (`Routines`; phone: Remote → Routines): a name you say and the commands it runs in turn. Starts with
  "movie night" (volume 12, open Netflix) and "I'm done" (goodnight) until you change them.
- **About what's playing** (reading the screen allowed): "who's that?" / "who's in this?" (the cast and who they play),
  "what song is this?" (from the player's words, or a picture with Pictures to Gemini on; faces are never used to
  identify people), "what did he just say?" (back 10 seconds with subtitles for 16 seconds).
- **Family-safe** (`Family`; phone: TV → Family-safe): people marked as children; while one watches, "play" and "find"
  refuse titles rated for adults (Gemini's search finds the rating), and a page showing 18+, A or TV-MA goes Back.
  "How much time is left?" answers from the kids timer.
- **Smart volume** (`SmartVolume`; phone: TV → Smart volume, or "smart volume on"): a compressor and limiter on the
  TV's whole output, where the TV allows apps that; it says so where it doesn't.
- **Match companion** (`More.matchQuestion`): "who's batting?", "what's the run rate?", "who scored?", answered from a
  search about the match on now.
- **Phone touchpad** (Remote): swipe to move, tap for OK, two fingers for Back (typing into the TV was already there).
- **This week** (phone: TV → This week; "weekly report"; Sunday evening's brief): minutes per day, app and person.
- **Play a link on the TV** (phone: Remote): YouTube (watch, youtu.be, shorts), Netflix, Prime and Spotify links open
  in their apps; anything else in whatever opens it.
- **Party mode** (`Party`, `PartyActivity`; "party mode", phone: Remote → Party mode): a code on the TV that guests on
  the Wi-Fi scan to add YouTube links or songs' names, with no pairing (a song per guest every few seconds, 30 at most,
  only while it's on); links play in turn by themselves, OK or "next song" moves on. Ends when the TV sleeps.
- **Learning your habits** (`Habits`; phone: Voice assistant → Learn my habits, on): an app opened around this time on
  three of the last seven days, not yet today, is offered on a card while Home is in front; yes once and next time it
  opens by itself after ten seconds (Not now stops it); "Not now" twice and it stops offering.
- **The brief in Gemini's own voice** (Voice assistant), the **screensaver dims** after an hour untouched, **more Hindi**
  without Gemini ("home pe jao", "subtitle band karo", "intro skip karo"), **"send that to my phone"** (phone: Remote →
  From Jarvis, with sign-in codes and their links), and **TV health** ("how's the TV?", Command Centre: heat, memory,
  storage, time on, Wi-Fi signal).
- **Screensavers** (`DenScenes`; phone: Tweak → Home → Screensaver; used by the system screensaver and Home's idle
  clock). Drawn in code from what the TV already has, no Gemini requests: **Glance board, with Jarvis** (the default:
  the reactor, time and date on one side; weather, air quality as a dial, markets, up next, new episodes, your list
  and birthdays as cards on the other, each thing once), **Jarvis standby** (the reactor breathing, a radar sweep,
  one status line at a time), **Night sky** (tonight's moon phase, turning stars, a skyline), **Match day** (your
  team's next match: both sides' colours, a countdown, then LIVE), **Photo frame** (Home's photos, never private
  ones, panning and zooming, "on this day"), **Aurora** (ribbons in the look's colour) and **Word clock** (English
  letter grid, or the time in Hindi when the voice speaks Hindi). "The look's wallpaper" keeps the old one.
  **Change with the time of day** is off by default: glance 6–11 am, Jarvis 11 am–6 pm, aurora 6–11 pm, night sky
  after, and match day from two hours before your team plays. Everything drifts a little; the glance board swaps
  sides every ten minutes.
- **Stop playback on Home** (`DenQuiet`; phone: Tweak → Home, on by default): back on Home from an app that's still
  playing (the Home button, not Back), Home takes the sound, which tells a well-made app to stop, and presses pause
  for one that doesn't. Music apps (Spotify, YouTube Music, JioSaavn and the like) keep playing.
- **Calm Holo background** (phone: Tweak → This look, on a Jarvis look; also Tweak → Home): no comets on the floor and
  a much darker background. The Holo Home's row has no band behind it: the tiles float over the floor.
- **Find anything and My list without TMDB** (Fan Hub `WebFind`): with only the Gemini key, Gemini searches Google for
  where a title streams in India (no posters), and once a day asks about everything on the list in one question. TMDB,
  when its key is there, is tried first, at api.themoviedb.org and then api.tmdb.org (some providers, like JioFiber,
  block themoviedb.org).
- **Brackets fit the picked tile**: they close on Home's own highlight frame, bend round its rounded corners, and fade
  with the row when the idle command centre comes up. Home's line along the bottom steps aside while the brief or
  the idle panels show the same things.
- **Gemini's voice starts sooner**: a line is asked for in parts, the first sentence on its own, and each part plays
  as soon as it's back while the rest is made; on a wake, the sound is made while the start-up plays. The Fan Hub
  remembers which speech model works for the key. "Brief me" any time.
- **Find anything** (Fan Hub `Tmdb`, `FindActivity`): "find The Bear", "where can I watch Pushpa 2", "X kahan
  dekhun". With a free TMDB key (phone: TV → Keys) a panel shows the poster and the services that stream it in India,
  each opening it on this TV (Netflix and Prime search, YouTube, or the app). Without a key, the TV's search.
- **What should I watch?** (`Jarvis.suggest`): a match of your team or a new episode first, then three Gemini ideas
  from what you usually watch at this time of day ("put on something funny" works), then your usual apps.
- **Short-term memory** (Fan Hub `Memory`, kept for about 8 days, on the TV only): "again", "say that again", "what
  did I watch last night?", "go back to what I was watching". It counts minutes per app by morning, afternoon and night.
- **My list** (Fan Hub `Watchlist`; phone: TV → My list; or "add The Bear to my list", "add this to my list" after
  a find, "remind me when Dune 3 is out", "take X off my list", "what's on my list"). Needs the TMDB key. A few times a
  day it asks TMDB about each title: a new episode or season of a show, or a film (or show) arriving on a streaming
  service in India. The news is said once while the TV is on, goes in the brief ("ON YOUR LIST") and comes first in
  "What should I watch?". Each title remembers who added it. The Find panel has a "+ My list" button.
- **Different people** (Fan Hub `People`): Home's people, for Jarvis. Watch time is kept per person (Memory), so
  "what did I watch last night?" and "What should I watch?" are about whoever is watching (everyone's, until they
  have their own). "I'm Riya", "Riya is watching" or "main Riya hoon" switches Home to them (not the private person:
  that takes the PIN); "who's watching?" says who. A paired phone can belong to someone (phone: TV → Paired phones),
  and then everything asked from it is theirs: their list, their habits, their suggestions.
- **Welcome home** (Fan Hub `Presence`, `PresenceAlarm`; phone: TV → Paired phones → Welcome home, off unless
  switched on, then per phone). From 45 minutes before the hours (5 to 11 pm unless changed) it looks for the marked
  phones every two minutes at the address each last used for the phone app: a ping, and a knock on the port iPhones
  keep open. A phone away for 20 minutes or more that comes back while the TV has been asleep for 20 minutes wakes the
  TV (a screen wake lock), switches Home to that phone's person and brings Home up; Home says "Welcome home, Riya"
  and the brief, at the voice's usual volume. Once an evening per phone. It only works if the TV keeps its Wi-Fi on
  while asleep, and a phone that changes its address or sleeps deeply can be missed or seen late.
- **Gemini usage** (`GeminiUse`): today's text and speech requests, and when Google last said "too many", on the
  Command Centre's GEMINI chip.
- **A cleanyourtv list from this TV** (phone: Speed up → Make a cleanyourtv list): the model, board, Android and
  firmware with the apps den-tv switched off, in cleanyourtv's debloat.txt form, to share once a week of use shows
  nothing broke.
- **App size** (phone: Tweak → Home → App size): normal, large (5 across) or extra large (4 across).
- **Only your teams are live.** A live list's team counts only when it is yours: "Mumbai Indians" isn't the domestic
  "Mumbai", and "India" isn't "India A", "India Women", "India U19" or "India Legends" (`FanHub.same`); and a match
  the list still calls unfinished long after it could have ended isn't live.
- **Big & simple Home** (`DenSimpleActivity`), per person: a big clock and date, up to six huge tiles (an app, a
  YouTube search or a web address), a thick white ring on the chosen one and its name read out. Home hands over to
  it while that person watches; Menu shows the full Home until the TV sleeps.
- **Mic test** (Fan Hub `MicTest`): which microphones the TV sees (USB, built-in, Bluetooth), five seconds of
  listening on a screen of its own (where Android allows an app to listen), the levels on the phone and the sound
  played back on the TV. Nothing is kept. Groundwork for hands-free listening with a USB mic.
- **Everything else from cleanyourtv:** dock and grid, D-pad navigation, Inputs and Wi-Fi pills, Launcher
  settings, the remote-button helpers and the safety checks in the install script.

## Not possible

- **The rail layout** (a second row of tiles): Home's apps are one sideways row, and a second row would need the
  launcher's grid and D-pad handling rewritten. Looks with `rail` use the plain row.
- **Waking the TV from the phone** and **clearing other apps' caches**: Android doesn't let an app do these. The
  Google TV app on your phone does the first.
- While looks rotate, no watcher shows, because each wallpaper would want a different one.

## Build

```bash
cd launcher && ./gradlew assembleRelease
```

The launcher is `launcher/app/build/outputs/apk/release/app-release.apk` (about 9 MB, most of it wallpapers) and
the Fan Hub is `launcher/fanhub/build/outputs/apk/release/fanhub-release.apk`.
It needs JDK 17 or newer and the Android SDK (platform 34). `build-and-install.sh` (or `build-and-install.ps1` on
Windows) builds both, installs them over ADB and makes den-tv the home screen; they use cleanyourtv's `tools/`, so
clone cleanyourtv next to den-tv first. Every push that changes the launcher, the looks or
the theme also builds it on GitHub: open the repo's **Actions** tab, then the latest **den-tv launcher** run,
and download **den-tv-launcher** and **den-tv-fanhub** at the bottom.

GitHub signs both with den-tv's own key when the repo has the `DEN_KEYSTORE_B64` and `DEN_KEYSTORE_PASSWORD`
secrets (Settings → Secrets and variables → Actions). Then every build installs over the last one, and the
phone page may change the look (the launcher lets only apps with the same key do that). Without the secrets each
build gets a throwaway key and the run shows a warning.

Unit tests: `./gradlew testReleaseUnitTest`. To render den-tv's screens to PNGs without a TV (the eyes, the
picker, Home with a look on), add `-Pden.screens=1 --tests '*DenScreensTest'`; they land in
`app/build/den-screens/`.

## Install on a Vu 4K Google TV

For most people, [INSTALL.md](../INSTALL.md) is the way: one line on a PC or Mac (`install/install.sh` or
`install/install.ps1`), an Android phone, or Claude Code, with the APKs from the repo's Releases. Tagging a commit
`v*` (or running the **den-tv release** workflow) publishes both APKs there, signed with den-tv's key. What follows
is the longer way, building it yourself with cleanyourtv's tools.

cleanyourtv has tested this TV: [`examples/vu-4k-lushan`](https://github.com/Gathin23/cleanyourtv/tree/main/examples/vu-4k-lushan)
(model "VU 4K", Google TV 12, MediaTek, about 1.8 GB RAM). From its notes:

- USB debugging alone opens port 5555; no wireless-debugging pairing is needed.
- APKs install over ADB, and Android 12 is well above the launcher's minimum (Android 8).
- Google's launcher (`com.google.android.apps.tv.launcherx`) is disabled by the install script only after the
  new launcher is running. The setup wizard (`com.google.android.tungsten.setupwraith`) is turned off as well, or
  it takes Home back.
- Never disable `com.vt.tv.smartsense`, `com.vt.tv.smartsense.ui` or `com.vt.tv.aiot`: on the same platform
  that sent the TV into Android Recovery.
- The Live TV app is `com.vt.tv.tvcenter`, and the remote's Input key keeps opening Vu's own input panel.

Steps, from a computer on the same Wi-Fi, with cleanyourtv cloned next to den-tv:

1. On the TV: Settings → System → About → press OK on "Build" 7 times, then Developer options → USB debugging on.
2. Follow cleanyourtv's PROMPT.md to connect, back up and debloat, using `examples/vu-4k-lushan/debloat.txt`.
3. Install den-tv instead of the cleanyourtv launcher:

```bash
TV_HOST=<tv ip> den-tv/launcher/build-and-install.sh
```

   `SKIP_BUILD=1` installs an APK you downloaded from GitHub instead: put it at
   `launcher/app/build/outputs/apk/release/app-release.apk` first.
4. Press Home, open the **Looks** tile and pick a look. Then switch network debugging off, as cleanyourtv's
   prompt says.

### Without a computer: from an Android phone

This is how den-tv first went onto a Vu 4K. You need an Android phone on the same Wi-Fi, with the free app
**Bugjaeger Mobile ADB**.

1. On the TV, turn USB debugging on (step 1 above) and note the TV's IP address.
2. On the phone, download **den-tv-launcher.apk** and **den-tv-fanhub.apk** from the repo's Releases page (or the
   latest **den-tv launcher** run on the Actions tab, and extract each `.apk` from its zip). Don't tap the `.apk` itself: that tries to install it on the phone, and
   Play Protect blocks it because of the remote-button helpers.
3. In Bugjaeger, connect to `<tv ip>:5555`, allow the prompt on the TV, and install the launcher `.apk`, then the
   Fan Hub `.apk`, with Bugjaeger's install button.
4. In Bugjaeger's shell, run these in order. Run the second and third lines only once the first has shown
   den-tv on screen: while Google's launcher is enabled it keeps Home, so `set-home-activity` alone does
   nothing.

```bash
am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n tv.den.launcher/com.gathin.tvhome.MainActivity
pm disable-user --user 0 com.google.android.apps.tv.launcherx; pm disable-user --user 0 com.google.android.tungsten.setupwraith
cmd package set-home-activity --user 0 tv.den.launcher/com.gathin.tvhome.MainActivity
pm grant tv.den.launcher android.permission.ACCESS_FINE_LOCATION
```

   The last line lets Home show the Wi-Fi name. Then turn USB debugging off.

This path skips cleanyourtv's debloat and the remote-button helpers.

### Updating from v0.1 (once)

v0.1 was signed with a throwaway key, so Android refuses v0.2 on top of it. In Bugjaeger's shell, give Home back
to Google's launcher first, so the TV is never left without one, then remove v0.1:

```bash
pm enable com.google.android.apps.tv.launcherx; cmd package set-home-activity --user 0 com.google.android.apps.tv.launcherx/.home.HomeActivity
pm uninstall tv.den.launcher
```

Then install both APKs and run the four lines above again. From v0.2 on, builds signed with den-tv's key install
straight over the last one, and Home stays den-tv.



## Undo

Put Google's launcher back, the same way cleanyourtv's notes describe:

```bash
TV_HOST=<tv ip> cleanyourtv/tools/tv.py "pm enable com.google.android.apps.tv.launcherx"
TV_HOST=<tv ip> cleanyourtv/tools/tv.py "cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity"
```

Then remove den-tv with `pm uninstall tv.den.launcher`, and re-enable anything the debloat turned off with
cleanyourtv's `tools/restore.sh` and the same list.

## How den-tv changes the fork

den-tv's own code is in `Den*.java`. The rest is cleanyourtv's, with these small hooks:

| File | Change |
|---|---|
| `MainActivity.java` | `DenTheme.ensure` before the config loads; `DenLayer.attach`, `onResume`, `onDestroy` |
| `AppAdapter.java` | lets the Looks screen through as a tile (the launcher's own entries stay out otherwise) |
| `AndroidManifest.xml` | the Looks screen, and the app name "den-tv" |
| `res/values/config.xml` | `tv.den.launcher` (the Looks tile) at the end of `dock_apps` |
| `app/build.gradle` | bundles `looks/` and `themes/den-mix/`, version name, Robolectric for the screen renders |
| `gradle.properties` | `launcherApplicationId=tv.den.launcher` |
| `build-and-install.sh` | cleanyourtv's `tools/` from the clone next door, and den-tv's package and components |

Keeping the hooks this small makes it easy to bring in cleanyourtv's later fixes.
