AutoSpace 0.5.0-beta.30 is the thirtieth public beta — a prerelease, on the beta line.

## Bug fixes
- Phone apps on the car screen: fixed the refusal where creating the car display failed with a SHOW_WHEN_LOCKED_INSECURE error. The display flags were audited one by one against what the phone allows, and the flag that cannot go with a public display is gone; the car display still stays usable while the phone itself is locked. The experiment stays off by default, in Settings under Screen & sharing, and still needs Shevery (with Compatibility Stubs on) or Shizuku running and granted on the phone.
- Various bug fixes and stability improvements.

## Maintenance
- General maintenance.
