# den-tv

A home screen for Android TV that looks like *your* stuff: Camp Nou on match night, Super Saiyan
eyes that follow whatever app you select, Zoro's swords pointing the way, a Kamehameha when you need
one. Pick a look from your phone, mix your own, and let the TV switch looks by itself on match days
and new-episode nights.

![Camp Nou Nights](docs/camp-nou.jpg)

| ![Super Saiyan](docs/super-saiyan.jpg) | ![Three-Sword Style](docs/three-sword.jpg) |
|---|---|
| Super Saiyan: the Dragon Balls gather over the selected app | Three-Sword Style: the swords point at it |

Built on [cleanyourtv](https://github.com/Gathin23/cleanyourtv), which cleans an Android TV up safely
and replaces its ad-filled home screen. den-tv adds the looks on top.

## What works today

| Part | Status |
|---|---|
| [`themes/den-mix/`](themes/den-mix/) | **Works now.** Every scene as a wallpaper for the cleanyourtv launcher, a new one every 5 minutes |
| [`looks/`](looks/) | **Done.** 61 looks as small JSON files, which the launcher reads |
| [`mockups/den-looks.html`](mockups/den-looks.html) | **Works now.** Open it in a browser: the full experience, with the phone settings page driving a TV preview, first-time setup with phone pairing, and live data from `fanhub/` (sample data where it can't reach the internet) |
| [`launcher/`](launcher/DEN.md) | **v1.0.** cleanyourtv's launcher with den-tv's looks: a Looks tile, the den-mix wallpapers built in, every watcher, clock and icon styles, icon layouts, wake, focus and app-opening animations, moments, a screensaver, and the Fan Hub add-on with live matches, form and standings, new episodes and the phone app. Install with [INSTALL.md](INSTALL.md); details in [launcher/DEN.md](launcher/DEN.md) |
| Phone app served by the TV | **Done.** Part of the Fan Hub: looks, tweaks, rules, people, remote and TV health from your phone |
| [`fanhub/`](fanhub/) | **Works now.** Real fixtures, results, the La Liga table, anime episode dates and the hike forecast; `node fanhub/cli.js` prints them. Live in-match scores need two free keys |

## Set up a TV

Follow [INSTALL.md](INSTALL.md): turn on USB debugging on the TV, then paste one line on a Windows PC or Mac, or
use an Android phone, or let Claude Code do it ([PROMPT.md](PROMPT.md)). It works on Android TV and Google TV sets
(Sony, TCL, Hisense, Xiaomi, Vu, OnePlus, Nvidia Shield and most others), not on Samsung, LG or Fire TV.

## The looks

| Category | Looks |
|---|---|
| Football | Camp Nou Nights, GOAT, Albiceleste, El Clásico Eve, Floodlights, Rocafonda 304, Wonderkid, Barça Wings |
| Cricket | Wankhede Roar, Hitman, King Kohli, Chase Master, Blue Billion, Master Blaster |
| Heroes | Hero Wall, Super Saiyan, Ultra Instinct, Prince of Saiyans, Nine-Tails, Sage Mode, Copy Ninja, Crow Genjutsu, Avenger, Humanity's Strongest, Bankai, Arise, One Punch, Set Your Heart Ablaze, King of Curses, Straw Hat, Three-Sword Style, Navigator, Butterfly Mansion |
| One Piece | Gear 5, Wanted, King of Hell, Lost Again, Fire Fist, ROOM, Black Leg, Hana Hana, Drum Island |
| Anime | Crimson Moon, Domain Expansion, Grand Line, Water Breathing, Manga Panel, Anime Dusk |
| Wizarding World | Owl Post (an owl flies to your app), Phoenix Song, Chamber of Secrets (a snake slithers to it), The Great Hall, Quidditch Final (the Golden Snitch) |
| Outdoors | Trail Dawn, Sahyadri Monsoon |
| Night & neon | Neon Tokyo |
| Seasonal | Diwali Night |
| Together | Our Wall, Seoul Nights, Bollywood Marquee |
| After dark | Noir, Velvet Night, High Roller, Midnight Lounge |
| Geek & code | Geek HUD, Coder |
| Reactor | Cyan Core, Ember Core, Stealth, Nebula: the clock inside a turning reactor that swells while the voice assistant speaks |

Each look picks a scene, a hero, a watcher, a focus effect, a wake animation, a clock, extras and a
big moment from one shared library. On top of any look you can switch on widgets: a "Did you know?" facts card or ticker about the heroes in the look, and a next-match countdown. App icons have 13 styles (Dragon Balls, Wanted posters, manga ink, neon, jersey patches and more) and 7 layouts (a football formation, a cricket field, a bookshelf, a big carousel and more), with live badges, smart order, a folder that unrolls like a scroll, and your own names and pictures. The Fan Hub opens from its dock tile in whichever look is on. [looks/README.md](looks/README.md) lists every option.

## The voice assistant

Give it a name (Jarvis, say) on the phone page and the TV greets you when it wakes, comments when you open an app or
come back to Home, says goodnight and does what you ask from the phone: arrows, volume, open, search YouTube or the TV,
play and pause, a sleep timer, the score. English and everyday Hindi without any key; anything else, in any language,
with a free Gemini key. It speaks at its own day and night volume, can stay silent at night, and calls each person
what they choose. Big & simple Home gives one person six huge tiles with their names read out. See
[guide/voice.html](guide/voice.html) or the website's Voice page.

## Your own characters

Make a character with an AI image tool and upload it on the phone page: den-tv makes its eyes follow
the selected app, blink, tilt and walk. See [docs/make-a-character.md](docs/make-a-character.md).

## Your pictures

Everything in this repo is drawn in code, so it can be shared. Player photos and official artwork
belong to their photographers and studios: put them on your own TV, but don't commit them here.

## Licence

MIT. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md) for what comes from cleanyourtv.
