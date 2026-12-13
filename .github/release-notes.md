AutoSpace 0.5.0-beta.20 is the twentieth public beta — a prerelease, on the beta line.

## New features
- The browser engine is replaced outright: Firefox's Gecko engine (GeckoView 160, the engine Notscape Pioneer uses) takes over from the system WebView, with no fallback. Sites that failed in the old browser should work now.
- uBlock Origin can be installed and removed from browser settings, behind a real install prompt.
- Tabs, private tabs, session restore, bookmarks, history, start page, address/search on the car keyboard, find in page, per-site zoom and desktop mode, filter-list ad blocking with per-site exceptions, the strict popup blocker, downloads, media detection and handoff, fullscreen video, permissions, file chooser, reader mode, and form fill all run on the new engine under the same AutoSpace chrome.

## Improvements
- Bookmarks, history, and the saved session carry over from the old browser. Website logins start fresh: the old engine's cookies cannot move to Gecko.

## Bug fixes
- Various bug fixes and stability improvements.

## Maintenance
- General maintenance. The app is much larger now (the Gecko engine); arm64 only, as before.
