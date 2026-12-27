package app.autospace

/**
 * What changed in AutoSpace, newest first, shown on the car screen
 * after an update (and on the phone). Only the changes a driver
 * would notice. Plain words, short lines: this is read in a parked
 * car.
 *
 * This list is AutoSpace's own: the upstream Gearslip notes that
 * used to sit here described another app's releases, so they were
 * replaced (2026-10-25) with what this fork actually ships.
 */
object Changelog {

    class Release(val versionCode: Int, val versionName: String, val changes: List<String>)

    val releases = listOf(
        Release(
            202, "0.5.0-beta.34",
            listOf(
                "Picking your home launcher in Phone apps no longer crashes it. AutoSpace now says plainly that the launcher already runs as the home screen for that display and cannot also open as an app there, and leaves your home screen where it is. Installing an update also no longer leaves a false unexpected-shutdown report behind.",
            ),
        ),
        Release(
            201, "0.5.0-beta.33",
            listOf(
                "Phone apps got easier to live with. Touching the app no longer brings the car buttons back over it: swipe from the left edge, tap the faint edge mark, or use BACK or the knob, and the buttons and Exit fullscreen appear together, then fade after a few seconds. Pin a phone app from its long-press options and it sits in Apps and on the rail with its own icon and a Phone badge, opening straight into Phone apps; if Shevery is stopped or not granted, the screen says so plainly instead of failing silently. Recent phone apps sit at the top of the picker for one-tap relaunch, steering-wheel media keys go to the running phone app, and saying open Twitch (or any phone app with no car version) opens it here, while a car app still wins when there is one. The navigation card now rides over a phone app while a route is running. Each app remembers its display density and whether it starts fullscreen, and the first time the mode is enabled a short card explains Shevery, black DRM apps, and the keyboard limit. The experiment stays off by default, in Settings under Screen & sharing.",
            ),
        ),
        Release(
            200, "0.5.0-beta.32",
            listOf(
                "Auto-immersive fullscreen no longer applies to the main page: the map on Home keeps its side rail and pill, however long the screen sits untouched. Fullscreen is now only for opened app surfaces — the browser, phone apps, the video player and other opened apps — after the idle stretch picked in Settings under Appearance. The setting itself is unchanged, and manual fullscreen in the browser, games and video player works as before.",
            ),
        ),
        Release(
            199, "0.5.0-beta.31",
            listOf(
                "Phone apps on the car screen: YouTube opened on the car display in testing, and this build fixes how it looked. The Back, Apps and Close buttons beside the app are wide enough for their labels now, with the app name at the top of that rail, and the rail slides away after a few seconds — a small tab on the left edge brings it back. The phone status bar and navigation dock stay, so going back inside the app keeps working, and the Exit fullscreen button moved to the top corner, clear of the dock. The experiment stays off by default, in Settings under Screen & sharing.",
            ),
        ),
        Release(
            198, "0.5.0-beta.30",
            listOf(
                "Phone apps on the car screen: fixed the next refusal, where creating the car display failed with a SHOW_WHEN_LOCKED_INSECURE error. The display flags were checked one by one against what the phone allows, and the one flag that cannot go with a public display is gone; the car display still stays usable while the phone itself is locked. The experiment stays off by default, in Settings under Screen & sharing.",
            ),
        ),
        Release(
            197, "0.5.0-beta.29",
            listOf(
                "Phone apps on the car screen: fixed the failure where every app refused to open with a packageName error. The part of AutoSpace that runs through Shevery or Shizuku now introduces itself to the phone correctly, so picking an app should open it on the car display. If anything still refuses, the message now says which step failed — creating the display, launching the app, or sending touches — instead of a bare error. The experiment stays off by default, in Settings under Screen & sharing.",
            ),
        ),
        Release(
            196, "0.5.0-beta.28",
            listOf(
                "Phone apps on the car screen now works with Shevery as well as Shizuku. If Shevery is on the phone, start it and turn on Compatibility Stubs in Shevery Settings, then grant AutoSpace when asked; the screens name whichever of the two you actually have, and Shevery is the one named when both are installed. The experiment stays off by default, in Settings under Screen & sharing.",
            ),
        ),
        Release(
            195, "0.5.0-beta.27",
            listOf(
                "Experimental, off by default: phone apps on the car screen. Turn on Phone apps on car screen in Settings under Screen & sharing, with Shizuku installed, running and granted on the phone, and a Phone apps tile appears in Apps. Pick an app and it opens on a car-sized display instead of mirroring the phone, with Back, Apps and Close beside it and touches sent to the app. Some apps will not open on a second display, DRM and secure-window apps such as banking show black, and the phone keyboard may not appear. While the car is moving the passenger question applies, exactly as in the browser.",
            ),
        ),
        Release(
            194, "0.5.0-beta.26",
            listOf(
                "Auto-immersive fullscreen: an open app or surface now fills the whole display after a few seconds without a touch, with the side rail faded away and an Exit fullscreen button left reachable. Any touch, that button, or the head-unit BACK brings the rail back. Pick Off, 5, 8 or 10 seconds in Settings under Appearance; 8 is the default. It never starts while the keyboard, Settings, a dialog or sheet, a navigation maneuver card, or the passenger question is up, and leaving a surface always brings the rail back.",
            ),
        ),
        Release(
            193, "0.5.0-beta.25",
            listOf(
                "The passenger check is back everywhere it belongs: opening the browser, a video, the mini video card, or something from the offline library while the car is moving asks \"Are you driving?\" again, with the same warning and the same two answers. It also asks when the car starts moving with the browser or a video already open. Answering Yes closes the browser or drops the video to audio only; answering that you are a passenger lets the picture stay. Nothing is remembered between visits, and stopping does not take a passenger's answer away.",
            ),
        ),
        Release(
            192, "0.5.0-beta.24",
            listOf(
                "Browser: sites you allow can keep their audio playing in the background when you leave the browser or switch tabs (opt in per site under This site; the list lives in Page & display). The media sheet gains Save what's playing, which downloads the largest rendition the page exposed, plus its separate audio file when there is one. Privacy & blocking gains a per-site storage manager, so one broken site can be cleared without signing out everywhere. HLS and DASH downloads now ask their quality first, with Auto (largest) as the default.",
            ),
        ),
        Release(
            191, "0.5.0-beta.23",
            listOf(
                "The browser chrome now matches the rest of AutoSpace in every style, light and dark: address bar, tabs, start page, menu, lists, prompts, reader, and find bar all use the same controls. Browser settings are organized into category pages — This site, Privacy & blocking, Page & display, Downloads, Search, Library, and Browser — with every setting kept. New: tracking-protection level (Strict, Basic, or Off), AMP links open as the real page, Copy page URL in the menu, Google Search Fixer can be installed like uBlock Origin, force zoom and reduced motion options, a global switch for the video pop-up button, your own filter-list address, sites can stop asking about outside apps, pages no longer flash white while loading, bookmarks import and export as a file, and long-pressing a video under a clear overlay finds the video.",
            ),
        ),
        Release(
            190, "0.5.0-beta.22",
            listOf(
                "The browser keyboard now opens reliably: password boxes (typed masked, never shown), date and time fields, fields inside embedded frames, and custom search boxes all bring it up, and tapping a field again after dismissing the keyboard reopens it. Video handed to the player pauses in the page and starts where it left off. Fullscreen page video with a direct playable address opens in the AutoSpace player and returns to the page where you stopped; other fullscreen video fits the picture with its controls on the picture. While navigation is running, a small navigation card floats over fullscreen video — drag it while parked, tap it to open maps.",
            ),
        ),
        Release(
            189, "0.5.0-beta.21",
            listOf(
                "Browser follow-up on the new Gecko engine: the video pop-up button honors per-site opt-outs, filter lists re-apply the moment they finish updating, session-only cookies and DOM-storage-off apply when you leave the browser, library save-a-copy and video import use the real file picker, and media handed to the player carries its cookies.",
            ),
        ),
        Release(
            188, "0.5.0-beta.20",
            listOf(
                "The browser has a new engine: Firefox's Gecko engine (the same one Notscape Pioneer uses) replaces the system WebView outright. Sites that would not work before should work now. Tabs, private tabs, bookmarks, history, downloads, the car keyboard, ad blocking and the media finder all carry over, and uBlock Origin can be installed from browser settings. Your bookmarks and history are kept; website logins start fresh, because the old engine's cookies cannot move. The app is much larger now — that is the engine.",
            ),
        ),
        Release(
            187, "0.5.0-beta.19",
            listOf(
                "A second cyberpunk theme, Crimson Rain + Ember: signal red and measured teal on near-black, with squared slab buttons, rocker switches, a red-ring play button, and red mono headers. Shard gets real hazard stripes on delete buttons, a true red-cyan-white glitch on press, a machined chrome edge, scanlines that fade down the card, a redline cap on the LED bar, and real values — counts and states — where the hash readouts were. The floating media card takes the theme frame when it has no album art. Dark only. Pick it in Settings, under Pairs.",
            ),
        ),
        Release(
            186, "0.5.0-beta.18",
            listOf(
                "Neon Rain + Shard, reworked: acid yellow is the primary now, neon cyan is the active colour, signal red is the accent, and the settings sliders are thin angular tracks with a sharp thumb and tick marks. The Appearance screen is fixed too: the first row no longer hides under the header, the Tile size number matches its slider, buttons and pickers read clearly, and the dock-position picker greys out while docking is off. Dark only. Pick it in Settings, under Pairs.",
            ),
        ),
        Release(
            185, "0.5.0-beta.17",
            listOf(
                "A new Neon Rain theme, the most detailed yet: cut-corner Shard buttons with glowing cyan legends — magenta when one is on — scanlines, corner brackets, circuit traces, hex readouts, barcode strips, a system status line, a blinking clock colon, and LED-segment progress bars. Dark only. Pick it in Settings, under Pairs.",
            ),
        ),
        Release(
            184, "0.5.0-beta.16",
            listOf(
                "Dashboard, reworked once more: legends glow warm white now — the gauge numerals — with steel blue kept as the active colour: latched controls, the ring-glow, selected marks, and progress fills are blue. Red stays only in the redline cap and errors; amber stays out.",
            ),
        ),
        Release(
            183, "0.5.0-beta.15",
            listOf(
                "Dashboard, reworked again: amber is gone entirely — the ring-glow and highlights are warm white now — with a signal-red redline cap at the end of sliders and progress bars, and red back for errors. Blue legends, the two-level light mode, and the gauge ticks stay.",
            ),
        ),
        Release(
            182, "0.5.0-beta.14",
            listOf(
                "Dashboard, reworked after its first outing: legends glow steel blue now — amber is kept for the ring-glow, highlights, and selected marks — with gauge ticks on sliders and progress bars, silver trim dividers between sections, and a two-level light mode (dark grey field, near-black buttons).",
            ),
        ),
        Release(
            181, "0.5.0-beta.13",
            listOf(
                "A new Dashboard theme, built from a Nissan Altima dash: buttons with no face, just their labels glowing amber — steel blue when one is on — in dark, and mid-to-dark greys in light. Pick it in Settings, under Pairs.",
            ),
        ),
        Release(
            180, "0.5.0-exp.2",
            listOf(
                "EXPERIMENTAL build, for testing only — it installs beside the beta and never replaces it. Startup is faster, the screen no longer stays on after a drive ends, and the setup-guide words now name the place they actually open.",
            ),
        ),
        Release(
            179, "0.5.0-exp.1",
            listOf(
                "EXPERIMENTAL build, for testing only — it installs beside the beta and never replaces it. Startup is faster, the screen no longer stays on after a drive ends, and the setup-guide words now name the place they actually open.",
            ),
        ),
        Release(
            178, "0.5.0-beta.12",
            listOf(
                "The assistant can now remember what you tell it — your home place and your name — when you turn memory on in Settings > AI assistant. It stays on this phone only, you can see everything remembered and delete any of it, and turning memory off deletes it all. It is off by default.",
            ),
        ),
        Release(
            177, "0.5.0-beta.11",
            listOf(
                "The updater can now see a newer beta: it used to compare only the version numbers and the stage, so a newer beta looked the same as the one you already had and the app said you were up to date. Checking for updates now offers the newest beta.",
            ),
        ),
        Release(
            176, "0.5.0-beta.10",
            listOf(
                "Settings has a new E-reader page: a switch for automatically shelving downloaded EPUBs onto your bookshelf. It is on by default, as before \u2014 the switch only makes the choice visible.",
            ),
        ),
        Release(
            175, "0.5.0-beta.9",
            listOf(
                "Seven small buttons around the app \u2014 Back and Search in the media screen, Stop navigating on the map, Clear in search fields, and Close find, Remove pin, and Close tab in the browser \u2014 now reach the full 48dp touch size, with the glyphs unchanged.",
            ),
        ),
        Release(
            174, "0.5.0-beta.8",
            listOf(
                "The setup guide buttons on the car screen now open AutoSpace's own app settings on the phone, where the permissions the guide asks for can be granted, instead of opening the phone app.",
            ),
        ),
        Release(
            173, "0.5.0-beta.7",
            listOf(
                "The app now calls itself Beta everywhere it used to say alpha: the welcome screen on first setup said \"alpha\" even though this has been a beta since the first public beta, and the same for the version note in the app's description. Nothing else changes.",
            ),
        ),
        Release(
            172, "0.5.0-beta.6",
            listOf(
                "Sites you allowed over plain http in HTTPS-only mode can now be taken back: the browser settings list every allowed site, and removing one makes the warning appear again the next time you visit it.",
            ),
        ),
        Release(
            171, "0.5.0-beta.5",
            listOf(
                "The home widgets no longer slide under the map's right-edge buttons while you are navigating: the widget column now sits clear of them on either side of the screen. The widgets themselves are unchanged.",
            ),
        ),
        Release(
            170, "0.5.0-beta.4",
            listOf(
                "The floating music card steps aside while you are talking with the assistant now, so it never covers the conversation, and comes back when the conversation ends.",
            ),
        ),
        Release(
            169, "0.5.0-beta.3",
            listOf(
                "Weather questions all work the same way now: asking for the forecast, snow, or humidity answers with your local weather, just like asking for the weather does, instead of asking which place you mean. A question with a place in it — a town name, or a ZIP code — still answers for that place, and \"near me\" or \"at home\" means right here.",
            ),
        ),
        Release(
            168, "0.5.0-beta.2",
            listOf(
                "When a page sends you to a site your filter lists allow, that site now loads instead of the hop being captured as a blocked popup. A hop to a site with no such allowance is still captured, as before.",
            ),
        ),
        Release(
            167, "0.5.0-beta.1",
            listOf(
                "First public beta. Fullscreen video in the browser now takes the whole display: the side rail hides and the video fills the screen, with an Exit fullscreen button and the head-unit BACK button to leave it. A playing video also gets a small pop-up button on the page itself — tap it to open that video in the fullscreen player, or turn the button off for just that site from the media sheet.",
            ),
        ),
        Release(
            166, "0.4.155-alpha",
            listOf(
                "A site that breaks with ad-blocking on can be allowed for just that site now: turn blocking off for the site you are on, and it stays on everywhere else. A site whose login needs a third-party cookie can be allowed one for just that site too. Both are remembered per site, and neither is offered in a private tab.",
            ),
        ),
        Release(
            165, "0.4.154-alpha",
            listOf(
                "Tapping an email, map, or text-message link in the browser opens your mail, maps, or messaging app now, instead of stopping at a dead end. Any other app link asks first, naming where it wants to go, before it opens. A phone-number link asks you to confirm the call first, and it works even while driving or from a private tab.",
            ),
        ),
        Release(
            164, "0.4.153-alpha",
            listOf(
                "Web pages can ask to use your microphone or location now: a page that wants either shows a prompt naming the site, and your choice is remembered for that site. A page's file picker opens the phone's file picker with the kinds of files the page asked for. Camera requests are refused for now — the app does not declare the camera permission yet.",
            ),
        ),
        Release(
            163, "0.4.152-alpha",
            listOf(
                "The browser has a zoom control for each site now: in the settings menu under Text size, a Zoom for this site row lets you zoom a too-large page out (or in) from 50% to 200%, and it remembers the size for that site. The Offline library has an Import a video row: pick a video from your phone and it plays in the browser's player, with the file staying right where it is.",
            ),
        ),
        Release(
            162, "0.4.151-alpha",
            listOf(
                "Error pages work like Mariner's now: a site that answers with a 403, 404, or 500 shows its own page instead of hiding it behind an error screen. A site with a certificate problem now names the exact problem, and offers to load the plain-http version when the site has never loaded securely — there is never a way to proceed past a bad certificate.",
            ),
        ),
        Release(
            161, "0.4.150-alpha",
            listOf(
                "Downloads carry the page's identity now: a file you download sends the page it came from, the page's sign-in cookies, and the tab's browser details, so downloads that used to fail on protected sites work the way they do from the page itself. Private-tab downloads stay hidden from the notification shade.",
            ),
        ),
        Release(
            160, "0.4.149-alpha",
            listOf(
                "Popups work like Mariner's now: a login, payment check, or video window that opens a popup gets a real popup tab instead of dragging the page you were on away with it, and a popup that closes itself closes its tab. Blocked popups still show the notice with Open once, Open all, and Allow or Block for the site.",
            ),
        ),
        Release(
            159, "0.4.148-alpha",
            listOf(
                "Web pages can no longer play video or audio on their own unless you let them: a new Autoplay row in the settings menu under Ads & trackers cycles Allowed, Blocked, and Muted only. Blocked waits for your tap, and Muted only starts silent and unmutes at your first tap or key press.",
            ),
        ),
        Release(
            158, "0.4.147-alpha",
            listOf(
                "You can clear your browsing data now: a new Clear browsing data row in the settings menu under Ads & trackers lets you pick history, cookies, cache, and site data to clear, and a Delete browsing data on exit toggle clears all of that plus your open tabs whenever you leave the browser. Bookmarks and downloads are always kept.",
            ),
        ),
        Release(
            157, "0.4.146-alpha",
            listOf(
                "The browser tries a secure connection first now: plain-http addresses upgrade to https when the site offers it, except home-network addresses like localhost and 192.168.x.x. A new HTTPS-only mode in the settings menu under Ads & trackers warns before loading any page that cannot go secure, and you can allow a site once or for good.",
            ),
        ),
        Release(
            156, "0.4.145-alpha",
            listOf(
                "The browser's ad blocking got sharper: pages that only exist to serve ads are now stopped at the door, ad hiding applies in the right order so precise rules win over generic ones, and the Blocked page no longer shows an empty today row on a fresh install.",
            ),
        ),
        Release(
            155, "0.4.144-alpha",
            listOf(
                "Ads and trackers are separate toggles now, in the settings menu under Ads & trackers, and a new Blocked page shows what was blocked on this tab, this session, and over the last 30 days.",
            ),
        ),
        Release(
            154, "0.4.143-alpha",
            listOf(
                "The browser has cookie controls now: accept cookies, block third-party cookies, session-only cookies, and DOM storage, all in the settings menu under Ads & trackers.",
            ),
        ),
        Release(
            153, "0.4.142-alpha",
            listOf(
                "The video player has a lock: tap it in the options and the controls hide until you tap to unlock, so a stray touch can't pause or skip. Subtitles can now use the Open Sans or Inter fonts, a subtitle file saved next to a downloaded video is picked up on its own, and the player remembers your scale and brightness choices.",
            ),
        ),
        Release(
            152, "0.4.141-alpha",
            listOf(
                "Videos from a private tab no longer leave a resume position behind, so they never prompt Resume later. The mini video card now plays through the finder's queue instead of stopping when one video ends.",
            ),
        ),
        Release(
            151, "0.4.140-alpha",
            listOf(
                "The video player now sends the browser's identity with its requests, so videos that only play when the site recognizes the browser — or when its cookies are present — now play in the player instead of failing. Recently played video is also kept in a small on-phone cache.",
            ),
        ),
        Release(
            150, "0.4.139-alpha",
            listOf(
                "The browser now sends Global Privacy Control: sites are told not to sell or share your data, with a switch in browser settings to turn it off.",
            ),
        ),
        Release(
            149, "0.4.138-alpha",
            listOf(
                "Bookmarks and history now show the page title above the address, like the start page pins already did, instead of a bare address. Old entries without a recorded title still show the address exactly as before.",
            ),
        ),
        Release(
            148, "0.4.137-alpha",
            listOf(
                "Browser settings has an 'Open links in a new tab' switch: when it is on, tapping a link opens it in a new tab instead of leaving the page you are on. And a page that fails to load now offers Home, back to the start page, next to Retry and Go back.",
            ),
        ),
        Release(
            147, "0.4.136-alpha",
            listOf(
                "Long-pressing a link now offers two more rows: open it in a background tab without leaving the page you are on, or open it in a private tab.",
            ),
        ),
        Release(
            146, "0.4.135-alpha",
            listOf(
                "The tab switcher now groups tabs into Normal and Private sections, and the tab count on the bar and in the switcher shows how many tabs are in the same group as the tab you are on, instead of the total.",
            ),
        ),
        Release(
            145, "0.4.134-alpha",
            listOf(
                "Reader display: articles in Reader mode now have their own display settings — four themes (White, Sepia, Gray, Night), text size from 14 to 28, a choice of three fonts, and line spacing. The reader still follows the car's colors until you pick a theme.",
            ),
        ),
        Release(
            144, "0.4.133-alpha",
            listOf(
                "The browser now suggests pages from your own bookmarks and history while you type an address or search from a new tab, and the new tab page has a Frequently visited section you can trim with one tap. Private tabs show a lock in the address pill, and swiping the pill now stays within normal or private tabs instead of crossing between them.",
            ),
        ),
        Release(
            143, "0.4.132-alpha",
            listOf(
                "The browser has a proper menu now: new tab, share page, bookmark and pin, reader, media on the page, and desktop site all live in one menu sheet, with a Customize menu to hide rows you never use. Desktop site now reads Mobile site while it is on.",
            ),
        ),
        Release(
            142, "0.4.131-alpha",
            listOf(
                "Install fix: the previous release could not install on some phones, so this one corrects the app's declared link handlers. Nothing else changed.",
            ),
        ),
        Release(
            141, "0.4.130-alpha",
            listOf(
                "Open in app: links and pages that another app handles can now open in that app instead of hitting a dead end, and tapped phone numbers ask before dialing.",
            ),
        ),
        Release(
            140, "0.4.129-alpha",
            listOf(
                "Settings tidying: the hotword rows sit in a more sensible order, and the map day/night setting now uses the same label in both places it appears.",
            ),
        ),
        Release(
            139, "0.4.128-alpha",
            listOf(
                "Small-screen fixes: the floating media card now steps aside for the widget column as well as the map's edge buttons, and the widget column drops its lower widgets on very short screens so nothing runs underneath the bar.",
            ),
        ),
        Release(
            137, "0.4.126-alpha",
            listOf(
                "While the Meridian color scheme is active, navigation always wears the Meridian look, and the navigation style row is locked with a note. Your saved style returns when you leave the Meridian scheme.",
            ),
        ),
        Release(
            132, "0.4.121-alpha",
            listOf(
                "Final audit cleanup: deduped helpers, module-map comments, and contributor docs. No behavior change.",
            ),
        ),
        Release(
            131, "0.4.120-alpha",
            listOf(
                "Settings cleanup: tidier settings code with no change to what any setting does.",
            ),
        ),
        Release(
            130, "0.4.119-alpha",
            listOf(
                "Updater hardening: deferred installs survive restarts, drive-end updates notify once, rate limits are honored, and downloads refuse unsigned or non-secure sources.",
            ),
        ),
        Release(
            129, "0.4.118-alpha",
            listOf(
                "Manifest and dependency cleanup: unused entries removed, the USB accessory is optional, and release builds fail fast without a signing key.",
            ),
        ),
        Release(
            128, "0.4.117-alpha",
            listOf(
                "Onboarding wording is clearer: the intro pages now say exactly what each step does.",
            ),
        ),
        Release(
            127, "0.4.116-alpha",
            listOf(
                "Empty and error states now say what happened: denied calendars, failed pages, unavailable browsing, and an empty launcher each get their own message.",
            ),
        ),
        Release(
            126, "0.4.115-alpha",
            listOf(
                "Dismiss buttons are now full touch size, and the intro theme preview is decoration only.",
            ),
        ),
        Release(
            125, "0.4.114-alpha",
            listOf(
                "Chrome, turn cards, rows, and badges now follow your chosen button style's shapes.",
            ),
        ),
        Release(
            124, "0.4.113-alpha",
            listOf(
                "Dead code removed: unused helpers, the old known-apps list, and the lyrics data file are gone, with no change to anything you see.",
            ),
        ),
        Release(
            123, "0.4.112-alpha",
            listOf(
                "Weather questions are matched more carefully, held directions only fire when their own reply finishes, and slow weather lookups stop hanging.",
            ),
        ),
        Release(
            122, "0.4.111-alpha",
            listOf(
                "The assistant now offers emergency help even when AI is off, and turns that get interrupted no longer leave a stale reply behind.",
            ),
        ),
        Release(
            121, "0.4.110-alpha",
            listOf(
                "Bug reports and logs now scrub keys, network identifiers, and app-usage details before they leave the phone.",
            ),
        ),
        Release(
            120, "0.4.109-alpha",
            listOf(
                "Articles can now be saved to a Newsstand in the browser menu, and links inside the reader open in a browser tab.",
            ),
        ),
        Release(
            119, "0.4.108-alpha",
            listOf(
                "A bookshelf joins the launcher: open EPUB books, pick up where you left off, and listen with read-aloud.",
            ),
        ),
        Release(
            118, "0.4.107-alpha",
            listOf(
                "Downloads are complete: DASH videos save into the Offline library too, with Wi-Fi-only and segmented-download settings.",
            ),
        ),
        Release(
            117, "0.4.106-alpha",
            listOf(
                "Stream playlists now download properly: HLS videos save into the Offline library, where you can pause, resume, or cancel them.",
            ),
        ),
        Release(
            116, "0.4.105-alpha",
            listOf(
                "Downloaded videos and audio now live in an Offline library in the browser menu, where you can play, share, or save a copy.",
            ),
        ),
        Release(
            115, "0.4.104-alpha",
            listOf(
                "Downloads now keep a list: open, delete, or retry them from the browser menu.",
            ),
        ),
        Release(
            114, "0.4.103-alpha",
            listOf(
                "The assistant no longer hears 'skip' inside another word as a command to skip, and barge-in during a reply can now be turned off on the Voice page.",
            ),
        ),
        Release(
            113, "0.4.102-alpha",
            listOf(
                "Controller buttons no longer reach the phone's interface while AutoSpace is open, and controller mapping now captures a button press on the mapping row.",
            ),
        ),
        Release(
            112, "0.4.101-alpha",
            listOf(
                "The car keyboard now capitalizes sentence starts and turns a double space into a period, except in web addresses, and gains a microphone key for voice dictation with the assistant's breathing band.",
            ),
        ),
        Release(
            111, "0.4.100-alpha",
            listOf(
                "New in the car UI: a Recents tab in the dialer, search, favorites-only, and sort in the games lists, a way to hide apps from the launcher, search in bookmarks and history, a playlist sheet in the video player, a visible timer countdown on Home you can tap to cancel, and reset rows for the launcher order and sizes. The gated-off Recommended Apps screen is gone.",
            ),
        ),
        Release(
            110, "0.4.99-alpha",
            listOf(
                "Interface corners now agree across the app: template buttons, media and dialer tabs, and dialogs follow the same style rules as the rest of the interface, and the brightness sheet lists every color scheme.",
            ),
        ),
        Release(
            109, "0.4.98-alpha",
            listOf(
                "Two button styles have new names: Flat is now Bare, and Edge is now Ink. Nothing about how they look or behave changes.",
            ),
        ),
        Release(
            108, "0.4.97-alpha",
            listOf(
                "The disabled donation-ask machinery was removed; nothing visible changes.",
            ),
        ),
        Release(
            107, "0.4.96-alpha",
            listOf(
                "Games get picture options: each console page now has a Display section with CRT shaders (one named look per console), display curvature, rounded corners, an FPS readout, fast-forward, and integer scaling. Shaders stay off until you switch them on, so the picture is unchanged unless you opt in; fast-forward gets its own row in the pause menu, and save states now carry a thumbnail of the game frame.",
            ),
        ),
        Release(
            106, "0.4.95-alpha",
            listOf(
                "Games can now go fully fullscreen: expand a game and it fills the whole screen with the car bar hidden, with Shrink and Pause reachable over the game. Shrinking brings the framed view back exactly, and quitting from the pause menu leaves the game as before.",
            ),
        ),
        Release(
            105, "0.4.94-alpha",
            listOf(
                "Each console now has its own controller mapping in the Games section: pick a console, remap its buttons from a list, and that mapping is the one used when you launch its games. Buttons you don't remap keep working exactly as before.",
            ),
        ),
        Release(
            104, "0.4.93-alpha",
            listOf(
                "More icon packs can be found now — One 8.5, 17 top packs, and 60 more from Eatos are all named, so packs that declare only a theme intent show up in the picker when installed.",
            ),
        ),
        Release(
            103, "0.4.92-alpha",
            listOf(
                "Workshop + Foundry reworked: dark mode is charcoal linen instead of espresso brown, light mode is cool off-white linen instead of cream, the accents stay brass, copper, and olive, and the metal buttons are stronger — a brighter gradient, a deeper shadow, and a bright inner line along the top edge.",
            ),
        ),
        Release(
            102, "0.4.91-alpha",
            listOf(
                "The floating media card's waveform track is clearer now — the unplayed bars show more strongly over album art.",
            ),
        ),
        Release(
            101, "0.4.90-alpha",
            listOf(
                "New look: Aurora Field + Aurora — deep ocean and pale aqua colors with a spring-green primary, and translucent buttons with a diagonal sheen, a white rim, and a softly green-tinted shadow.",
            ),
        ),
        Release(
            100, "0.4.89-alpha",
            listOf(
                "New look: Workshop + Foundry — deep espresso and parchment colors with brass, copper, and olive accents, and brushed-metal buttons with a gloss band and a machined rim.",
            ),
        ),
        Release(
            99, "0.4.88-alpha",
            listOf(
                "The media card's cover now blends into its blurred background along the cover's own edges on all four sides, with a much softer edge than before — so square covers no longer show a hard edge at the sides or lose the top of the cover.",
            ),
        ),
        Release(
            98, "0.4.87-alpha",
            listOf(
                "When you are talking to the assistant, the conversation now shows in the listening bar over the map, with your earlier turns scrolling above the current one — instead of a separate live conversation card. Dismissing the bar ends the conversation.",
            ),
        ),
        Release(
            97, "0.4.86-alpha",
            listOf(
                "The media card's cover now blends softly into its own blurred background at the edges instead of ending in a hard rectangle edge — the middle of the cover stays sharp and whole.",
            ),
        ),
        Release(
            96, "0.4.85-alpha",
            listOf(
                "The media card's background now follows the song that's playing instead of staying on the previous song's cover — the softly blurred background and the sharp cover always show the same song. Cards without art look exactly as before.",
            ),
        ),
        Release(
            95, "0.4.84-alpha",
            listOf(
                "The browser's video pop-out button now looks like the other buttons in the browser bar — the same round frosted button — instead of standing out as a dark square.",
            ),
        ),
        Release(
            94, "0.4.83-alpha",
            listOf(
                "The media card's cover now shows whole and undistorted on its own softly blurred background, the card's buttons and progress bars take their colors from the cover, and the card no longer casts a shadow over the cover.",
            ),
        ),
        Release(
            93, "0.4.82-alpha",
            listOf(
                "Every close button in the app now matches the other buttons — the same shape and colors as the rest of the interface — instead of the older plain circles and bare icons.",
            ),
        ),
        Release(
            92, "0.4.81-alpha",
            listOf(
                "The side rail's icons now spread out to fit the screen instead of bunching at the top, so the spacing looks the same on any display, and the app-grid button at the bottom of the rail is now the same size as the other rail buttons.",
            ),
        ),
        Release(
            91, "0.4.80-alpha",
            listOf(
                "The media card's cover art now stays sharp instead of blurring into a wash, and the faint outline around the card is gone — the art itself is the card's face now. Cards without art look exactly as before.",
            ),
        ),
        Release(
            90, "0.4.79-alpha",
            listOf(
                "The play button in the music player now matches the other player buttons — the same color and round shape as previous and next — instead of taking its color and shape from the album cover. The progress bars still take their color from the cover.",
            ),
        ),
        Release(
            89, "0.4.78-alpha",
            listOf(
                "When you're talking to the assistant on Home, the conversation now shows in just one place instead of two: the live conversation card owns it, and the listening bar steps aside until the card is dismissed — so there's one dismiss button instead of two, and the bar no longer covers the map's corner labels.",
            ),
        ),
        Release(
            88, "0.4.77-alpha",
            listOf(
                "Closing the video player now takes you back to the page you were watching, instead of the search page. New tabs still open to the start page, and returning to the browser restores your last tabs unless 4 or more hours have passed — after that it opens a fresh start page instead. History and Bookmarks sit at the top of the browser settings, and the start page shows your recent history as shortcut chips.",
            ),
        ),
        Release(
            87, "0.4.76-alpha",
            listOf(
                "When the song playing has cover art, the media card now shows that art as its background, barely blurred, instead of the plain color fill. Cards without art look exactly as before.",
            ),
        ),
        Release(
            86, "0.4.75-alpha",
            listOf(
                "Browse rows now show a folder for lists and a music note for songs when the app gives no cover art, and the compact player beside a list is centred like the full player.",
            ),
        ),
        Release(
            85, "0.4.74-alpha",
            listOf(
                "The mini video card now shows the video's title instead of its web address, grows from small to large on its size button before going fullscreen, and can be dragged by its body while parked. Switching between the mini card and the full player now keeps your exact place both ways — no more starting over, and the full player only asks about resuming when you reopen after the app was closed. The full player also has a button to shrink back down to the mini card.",
            ),
        ),
        Release(
            84, "0.4.73-alpha",
            listOf(
                "The live conversation widget now has its own dismiss button, marks AI answers with the AI badge, and reads the current reply larger. Built-in answers join the conversation memory when you're already mid-conversation, so a follow-up question remembers the place you already named — and weather answers name the place they're for, including places you ask about by name.",
            ),
        ),
        Release(
            83, "0.4.72-alpha",
            listOf(
                "The Browser tile in the app grid now shows the Notscape Mariner compass-and-ship circle instead of the magnifier, and the same circle follows it onto the side bar.",
            ),
        ),
        Release(
            82, "0.4.71-alpha",
            listOf(
                "Pitlane has been reworked into zones: a clean solid fill, a carbon-weave frame with hex bolts at the corners, and a crisp chamfered edge. Big surfaces get the full frame, small ones shed the weave, then the bolts, then the thick edge — and switches are now rocker paddles.",
            ),
        ),
        Release(
            81, "0.4.70-alpha",
            listOf(
                "The Material You color scheme has a button style of its own: Morph, with a soft primary wash over buttons that deepens when pressed and opens up when selected, plus a Material You + Morph pair that sets both at once.",
            ),
        ),
        Release(
            80, "0.4.69-alpha",
            listOf(
                "The Night color scheme is now called Nocturne, and it has a button style of its own: Silhouette, with a soft light line along the bottom edge of buttons and a faint halo on cards that fades out at minimum brightness, plus a Nocturne + Silhouette pair that sets both at once.",
            ),
        ),
        Release(
            79, "0.4.68-alpha",
            listOf(
                "The Circuit color scheme has a button style of its own: Sector, with a blue, red, and yellow racing segment across the top edge of buttons, plus a Circuit + Sector pair that sets both at once.",
            ),
        ),
        Release(
            78, "0.4.67-alpha",
            listOf(
                "The floating media card's press-and-hold drag now reads its parked gate live, so repeated drags keep working: hold the card, drag it, release, and hold again to drag again.",
            ),
        ),
        Release(
            77, "0.4.66-alpha",
            listOf(
                "The Neutral color scheme is now called Canvas, and it has a button style of its own: Blueprint, with a crisp hairline ring around buttons, cards, and sheets, plus a Canvas + Blueprint pair that sets both at once.",
            ),
        ),
        Release(
            76, "0.4.65-alpha",
            listOf(
                "The floating media card now moves on a press-and-hold drag: hold the card, then drag it to any spot while parked. That also fixes a bug where the card could stop dragging after the first move.",
            ),
        ),
        Release(
            75, "0.4.64-alpha",
            listOf(
                "Heritage has a button style of its own now: Heirloom, with soft edges and a stitched leather trim in warm cream, plus a Heritage + Heirloom pair that sets both at once.",
            ),
        ),
        Release(
            74, "0.4.63-alpha",
            listOf(
                "Meridian is now a full theme: a dark color scheme and a flat 16dp button style of its own, plus a Meridian pair that sets both at once. The map look setting is now called Navigation style, and in Meridian mode the bar's icons sit clear of the clock and battery line.",
            ),
        ),
        Release(
            73, "0.4.62-alpha",
            listOf(
                "The floating media card can now be dragged to any spot while parked; docking it again puts it back at its corner, and during navigation a docked card sits low at the bottom with the trip time.",
            ),
        ),
        Release(
            72, "0.4.61-alpha",
            listOf(
                "In Meridian mode the side bar now stretches closer to the top and bottom of the screen, lining up with the little map icon at the top of the map.",
            ),
        ),
        Release(
            71, "0.4.60-alpha",
            listOf(
                "Icon packs: a pack that doesn't show up in the picker can now be added by typing its package name, and more packs are found in the first place.",
            ),
        ),
        Release(
            70, "0.4.59-alpha",
            listOf(
                "The bar's icons are centered in the rail now instead of sitting left, and the clock shows just the digits — 12:00, no AM or PM — in a block the same width as the icons.",
            ),
        ),
        Release(
            69, "0.4.58-alpha",
            listOf(
                "In Meridian mode the app-drawer button at the bottom of the bar is now four filled squares instead of an empty outline, so it reads as a real icon next to the others.",
            ),
        ),
        Release(
            68, "0.4.57-alpha",
            listOf(
                "Icon packs: the picker no longer lists dead entries — Samsung and One UI are gone, and so is any pack with no usable icons — and more of your phone's icon packs now show up.",
            ),
        ),
        Release(
            67, "0.4.56-alpha",
            listOf(
                "Verve's button style is refined: the same 24dp corner now runs across cards, sheets, and the app bar, the press spring settles without overshoot, and selected controls carry a faint primary tint.",
            ),
        ),
        Release(
            66, "0.4.55-alpha",
            listOf(
                "In Meridian mode the app bar now floats as a slim side rail on wide displays and a bottom pill on narrow or short ones, with the clock on top and the active app on a white square.",
            ),
        ),
        Release(
            65, "0.4.54-alpha",
            listOf(
                "Voice navigation no longer waits out the listen window: once the confirmation finishes, guidance starts at once, and car noise can no longer cancel it.",
            ),
        ),
        Release(
            64, "0.4.53-alpha",
            listOf(
                "Experimental features are now the regular interface: the floating media card, home widgets, and the steering-side rail as the only app bar are always on, and the experimental section is gone.",
                "The media card's background is now the album art itself, and the card shows the elapsed and total time.",
                "Map theme is a regular setting: Themed follows your style and color scheme, or pick Meridian's fixed colors.",
                "Media-card docking is a regular setting: dock the card to a corner, or leave it free.",
            ),
        ),
        Release(
            63, "0.4.52-alpha",
            listOf(
                "Voice navigation now waits until you finish talking: the map starts guiding only after the short listen window closes, so its voice can't be mistaken for a follow-up.",
            ),
        ),
        Release(
            62, "0.4.51-alpha",
            listOf(
                "Fixed the controller closing Games: a paired controller now only drives a game that is actually open — it never moves through menus or backs out of a screen.",
            ),
        ),
        Release(
            61, "0.4.50-alpha",
            listOf(
                "The steering-side app bar floats again: it sits off the screen edges with margins all around, and its corners follow your button style — square under Pitlane, rounded under the rest.",
            ),
        ),
        Release(
            60, "0.4.49-alpha",
            listOf(
                "Games now actually play: the in-game screen runs games with sound, and a Bluetooth controller drives gameplay including the sticks.",
            ),
        ),
        Release(
            59, "0.4.48-alpha",
            listOf(
                "Games: core downloads, BIOS checks, save slots, and the in-game screen with controller controls.",
            ),
        ),
        Release(
            58, "0.4.47-alpha",
            listOf(
                "Fixed the Games section still crashing on open: importing a folder or a single game now opens the file picker on your phone.",
            ),
        ),
        Release(
            57, "0.4.46-alpha",
            listOf(
                "Fixed a crash on opening the Games section: tapping the Games button no longer closes the app.",
            ),
        ),
        Release(
            56, "0.4.45-alpha",
            listOf(
                "Games section: a library and console pages for eight consoles — import a folder of ROMs or a single ROM, browse your library, and pair a Bluetooth controller for menu navigation. Games open only while parked, and playback arrives in a later round.",
            ),
        ),
        Release(
            55, "0.4.44-alpha",
            listOf(
                "The floating media card now scrubs with the same waveform bars as the full player: tap or drag the bars to seek, and the card still switches sessions with a swipe on the song row.",
                "The card's album art background is stronger now, and the small square album art beside the song title is gone, so the title has the full row.",
            ),
        ),
        Release(
            54, "0.4.43-alpha",
            listOf(
                "The steering-side app bar is now a full-height rail at the screen edge, like Google's: the map, the apps grid, and settings all sit beside it instead of sliding underneath it, and its clock shows the full time and battery instead of cutting the time off.",
            ),
        ),
        Release(
            53, "0.4.42-alpha",
            listOf(
                "Mirrored Maps is retired: the phone-mirrored Google Maps tile is removed from the launcher and voice app list, and any stored choice pointing at it falls back to a real navigation app instead of a dead tile.",
            ),
        ),
        Release(
            52, "0.4.41-alpha",
            listOf(
                "Ad blocking is now the real thing: the browser downloads EasyList, EasyPrivacy, AdGuard and uBlock filter lists in the background, hides ad containers on the page, and shows how many requests it blocked in the browser menu — with the bundled host list still covering offline. The menu's My rules row lets you block a host or address, or allow a site the lists break.",
            ),
        ),
        Release(
            51, "0.4.40-alpha",
            listOf(
                "The nav bar now has its own Floating nav bar switch on the Appearance page — it no longer follows the floating-media toggle, so turning floating media on or off never moves the bar.",
            ),
        ),
        Release(
            50, "0.4.39-alpha",
            listOf(
                "The car keyboard gets a rework: glides no longer jump on scrollable screens, the keyboard sits flush at the bottom while typing, learned words rank by how often you use them, mistyped words still get a tap-to-accept suggestion, and holding backspace deletes repeatedly.",
            ),
        ),
        Release(
            49, "0.4.38-alpha",
            listOf(
                "App icons can come from an installed icon pack, picked on the Appearance page — and long-pressing an app offers Change icon to pick a different pack icon for just that app.",
            ),
        ),
        Release(
            48, "0.4.37-alpha",
            listOf(
                "A new Pairs section on the Appearance page sets the button style and color scheme together in one tap — Pitlane, Verve, or Frost + Neutral — and the two pickers still work on their own.",
            ),
        ),
        Release(
            47, "0.4.36-alpha",
            listOf(
                "A new Horizon look joins the Appearance pickers — deep navy tones, full-pill buttons, and 28dp cards.",
            ),
        ),
        Release(
            46, "0.4.35-alpha",
            listOf(
                "The map pane can collapse down to the app's logo, as an experimental option — tapping the logo brings it back, and the pane still counts as open while collapsed.",
            ),
        ),
        Release(
            45, "0.4.34-alpha",
            listOf(
                "On short screens, the floating media card can step aside so the map's edge buttons stay tappable, as an experimental option.",
            ),
        ),
        Release(
            44, "0.4.33-alpha",
            listOf(
                "While the assistant is talking with you, the floating media card can swap for a conversation widget, as an experimental option.",
            ),
        ),
        Release(
            43, "0.4.32-alpha",
            listOf(
                "The browser can pop a page's video out to a mini video card on Home, as an experimental option.",
            ),
        ),
        Release(
            42, "0.4.31-alpha",
            listOf(
                "The app bar can float on the driver's side of the screen instead of along the bottom, as an experimental option.",
            ),
        ),
        Release(
            41, "0.4.30-alpha",
            listOf(
                "The assistant can follow a conversation across turns, as an experimental option: follow-up answers can refer to what you just asked.",
            ),
        ),
        Release(
            40, "0.4.29-alpha",
            listOf(
                "Say the hotword while the assistant is speaking to interrupt it and say something else.",
            ),
        ),
        Release(
            39, "0.4.28-alpha",
            listOf(
                "The floating media card swipes between active media sessions.",
            ),
        ),
        Release(
            38, "0.4.27-alpha",
            listOf(
                "Quick settings panel on the car screen: a Do Not Disturb tile that silences the phone itself, plus brightness and a shortcut to Settings.",
            ),
        ),
        Release(
            37, "0.4.26-alpha",
            listOf(
                "The floating media card can dock to the start, center, or end of the bottom edge, as an experimental option.",
            ),
        ),
        Release(
            36, "0.4.25-alpha",
            listOf(
                "Update status shows on the phone's main page, next to What's new.",
            ),
        ),
        Release(
            35, "0.4.24-alpha",
            listOf(
                "The assistant's listening glow can span the full width of the screen, as an experimental option.",
            ),
        ),
        Release(
            34, "0.4.23-alpha",
            listOf(
                "Floating bars and panels cast a softer shadow over the map.",
            ),
        ),
        Release(
            33, "0.4.22-alpha",
            listOf(
                "Meridian map chrome is now a single switch in About & experimental.",
                "That one switch turns on the whole Meridian look: turn card, trip pill, map panes, and edge controls.",
                "Meridian panes are dark with white text, and the Go button is green.",
            ),
        ),
        Release(
            32, "0.4.21-alpha",
            listOf(
                "Album art on the full Now Playing screen is bigger.",
            ),
        ),
        Release(
            31, "0.4.20-alpha",
            listOf(
                "Map chrome is now called Meridian, and it is experimental: turn on experimental features to use it.",
                "Themed is the map chrome default again.",
                "In Meridian mode, the turn card now shows the distance directly over the street name.",
            ),
        ),
        Release(
            30, "0.4.19-alpha",
            listOf(
                "Autoplay on connect now skips a media app you have not used in a while, instead of starting it anyway.",
                "If you keep stopping autoplay right after it starts, the car now offers to turn autoplay off in one tap.",
            ),
        ),
        Release(
            29, "0.4.18-alpha",
            listOf(
                "Map chrome in Appearance: Google recreation matches Google's navigation look with a solid green turn card and a dark trip pill, and it is the default.",
                "Themed map chrome keeps the turn card and trip pill in the current theme's colors and frosted treatment.",
            ),
        ),
        Release(
            28, "0.4.17-alpha",
            listOf(
                "The media card now shows a soft, blurred version of the album art behind it.",
            ),
        ),
        Release(
            27, "0.4.16-alpha",
            listOf(
                "Widgets stay up while navigating now, instead of hiding whenever the map's own guidance or panels appear: the column moves to the passenger side so the turn card stays clear.",
                "The column still hides for full-screen screens like search, where there is no corner for it, and it still hides while driving until you glance at it with the nav-bar button.",
            ),
        ),
        Release(
            26, "0.4.15-alpha",
            listOf(
                "Widget controls, experimental: a nav-bar button brings the widget column up, the column hides while driving until you glance at it, and each widget can be hidden on its own.",
                "When widgets are on but nothing shows, the column now says why instead of vanishing silently.",
            ),
        ),
        Release(
            25, "0.4.14-alpha",
            listOf(
                "The assistant keeps listening for a few seconds after it answers, so you can keep talking without waking it again.",
                "The overlay shows it is still listening while the window is open; stay quiet and it closes quietly on its own.",
            ),
        ),
        Release(
            24, "0.4.13-alpha",
            listOf(
                "Floating surfaces are a little more see-through throughout: map chrome, the floating media card, widget cards, and the floating nav bar now sit at a lighter frost level, so the map reads through more.",
                "Buttons and tiles on the nav bar stay slightly less see-through than the bar itself, so they keep standing out against it.",
            ),
        ),
        Release(
            23, "0.4.12-alpha",
            listOf(
                "The assistant answers faster: replies now speak sentence by sentence as they arrive instead of waiting for the whole answer, and the reply text appears on screen as it streams.",
                "The assistant connection and voice warm up while you talk, so less of each answer is dead time.",
            ),
        ),
        Release(
            22, "0.4.11-alpha",
            listOf(
                "Map panes, dialogs, and content cards now follow the button style's corners everywhere, so Pitlane's square corners apply consistently instead of only in some places.",
                "Map header buttons now use the same see-through frosted treatment as the rest of the map chrome, in neutral colors, with the search magnifier allowed its vibrant color.",
                "The onboarding Experimental page now lists the frosted map chrome switch, so a fresh install sees all three floating-look extras.",
            ),
        ),
        Release(
            21, "0.4.10-alpha",
            listOf(
                "A new \"All experimental features\" switch at the top of the experimental settings turns on the whole floating look at once: floating media, home widgets, and frosted map chrome. Turning it off turns floating media and home widgets back off; vehicle data stays its own switch at the bottom of the list and is never touched by the master.",
            ),
        ),
        Release(
            20, "0.4.9-alpha",
            listOf(
                "Glide typing fixed in the app launcher: tracing a word no longer scrolls the keyboard away before you lift, so glides insert on lift when confident and offer strip candidates when weak, as they should. Tap typing, flick and long-press hints are unchanged.",
            ),
        ),
        Release(
            19, "0.4.8-alpha",
            listOf(
                "Music player redesigned toward the video player's layout: Previous, 10-second skip back and forward, play, and next in one centred cluster, with the mode row beneath and the seek bar last at the bottom. The seek bar is now waveform-styled bars, and the progress tint and play button pick up the album art's color when the cover has one, falling back to the scheme color when it does not. The play button also morphs shape when play and pause swap. No swipe between sources, and the floating card is unchanged.",
            ),
        ),
        Release(
            18, "0.4.7-alpha",
            listOf(
                "Glide typing on the car keyboard: trace a word across the keys without lifting and it inserts on lift when the trace is confident, or offers candidates on the strip when it is weak. A thin trace line follows your finger (its own switch), and the strip previews the live best guess while you trace. Tap typing, flick and long-press hints all work exactly as before below three keys.",
            ),
        ),
        Release(
            17, "0.4.6-alpha",
            listOf(
                "Car keyboard typing fixed for good: fast typing no longer overwrites recent letters, and one tap can no longer wipe a whole search — every key now appends to the current text. Every keyboard field also shows a caret line at the typing position, so it is always visible where the next character will land.",
            ),
        ),
        Release(
            16, "0.4.5-alpha",
            listOf(
                "New Verve look: a vivid violet color scheme and a rounder button style, each picked on its own in Appearance. Switches spring softly when parked and snap instantly while driving, and cards take Verve's rounder corner.",
            ),
        ),
        Release(
            15, "0.4.4-alpha",
            listOf(
                "Car keyboard typing fixed: rolling taps on a key now type the letter instead of dropping it, slow downward rolls no longer insert a shortcut character, and the page search box follows the page's own edits instead of pushing stale text back over them. The passenger gate also waits for sustained motion and never pops up over an active typing session.",
            ),
        ),
        Release(
            14, "0.4.3-alpha",
            listOf(
                "Map chrome can now be frosted: an experimental switch gives the map pane, turn card, trip bar, and edge buttons the same frosted look as the floating media card, so the map shows through faintly.",
            ),
        ),
        Release(
            13, "0.4.2-alpha",
            listOf(
                "Calls on speaker hold better: the speaker setting is re-applied just after a call starts, and the call's audio route is now logged so speaker problems can be diagnosed from a trace.",
            ),
        ),
        Release(
            12, "0.4.1-alpha",
            listOf(
                "Fixed voice listening going silent until the app was restarted: a listen that gets stuck now times out and recovers on its own.",
            ),
        ),
        Release(
            11, "0.4.0-alpha",
            listOf(
                "First release build: updates now arrive through the app itself, and the first-run guide covers updates, AI answers, and the experimental features.",
            ),
        ),
        Release(
            10, "0.3.01-alpha",
            listOf(
                "AutoSpace is a fork of Gearslip, with a rebuilt look: Frost, Material You and plain styles, in light and dark, with a pure-black Pitch dark mode.",
                "The launcher is a flat alphabetical grid with a pinned row, drag-to-reorder, and sliders for icon, tile and overall size.",
                "The browser searches with no-AI DuckDuckGo, and has tabs, saved pages and history, a strict popup blocker, and a media finder that plays a page's video and audio in AutoSpace's own player.",
                "The video player has speed, sleep timer, audio tracks, subtitles and quality choices, pinch zoom and pan, and a passenger gate: video plays while driving only once you confirm you're a passenger, otherwise you hear the audio.",
                "Screen sharing fills or fits the car screen, with pinch zoom, a player-style chrome row, and exits that never trap you: the car's Back button, the exit button, or the phone's Stop.",
                "A 'Maps (mirrored)' tile mirrors Google Maps from the phone to the car, with touch.",
                "Resolution follows what your car actually offers: 720p, 1080p, 2K or 4K, falling back to 1080p if the higher size fails.",
                "Brightness is two taps away, from the nav bar or the dashboard, and dims the whole car screen.",
                "AutoSpace speaks with Kokoro-82M, entirely on the phone — 53 voices, American Adam by default — with Piper as fallback. No voice ships in the app; download one once in Settings.",
                "It listens with Kroko live words and Parakeet final words, and answers to 'Hey AutoSpace' hands-free. A broken car microphone can fall back to the phone's.",
                "Voice commands open apps, navigate, play music, read and reply to messages, and change brightness and volume. Say 'say that again' to hear the last reply repeated.",
                "AI answers now use the current stable Flash model, so they keep working for new keys.",
            "AI answers now use Groq by default, with Gemini kept as an experimental option you can switch back to.",
                "Subtitles in the video player follow the style you pick in the car's Settings.",
                "Voice downloads resume where they stopped instead of starting over, and a download that fails names the file and the reason.",
                "Color schemes are palettes now; light and dark is its own control, and the old scheme choices carry over exactly.",
                "The car preview on the phone has its own settings: screen size, density, theme, touch markers, simulated driving, and a test mode that fakes a car session on the couch.",
                "Crash reports now write themselves to Downloads/AutoSpace, so a failure leaves a readable record.",
            ),
        ),
    )

    /** The release that matches this build, if it has notes. */
    val current: Release? get() = releases.firstOrNull { it.versionCode == BuildConfig.VERSION_CODE }
}


