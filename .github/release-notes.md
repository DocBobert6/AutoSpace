AutoSpace 0.5.0-beta.24 is the twenty-fourth public beta — a prerelease, on the beta line.

## New features
- Background media playback: opt a site in under This site and its page audio keeps playing when you leave the browser or switch tabs. The allowlist is managed in Page & display, private tabs never keep playing, and Close browser stops it. A site that checks more than page visibility may still pause.
- Save what's playing in the media sheet: downloads the largest rendition the page exposed, plus its separate audio file when the video carries none, through the normal downloads stack. DRM-locked and segmented streams with no direct file or manifest cannot be saved, and the sheet says so.
- Per-site storage manager in Privacy & blocking: clear one site's cookies and data without signing out everywhere. The engine does not report stored sizes, so none are shown.
- Download quality picker: HLS and DASH downloads list their renditions (resolution and bitrate) under Auto, which stays the default and picks the largest. The choice is remembered on the download.

## Improvements
- The media finder now lists extension-less media the network observer saw, with sizes where known, and slice fetches of one rendition collapse into one row.

## Bug fixes
- Various bug fixes and stability improvements.

## Maintenance
- General maintenance.
