AutoSpace 0.5.0-beta.29 is the twenty-ninth public beta — a prerelease, on the beta line.

## Bug fixes
- Phone apps on the car screen: fixed the failure where every picked app refused to open with a "packageName must match the owner uid" error. The part of AutoSpace that runs through Shevery or Shizuku now presents the correct identity to the phone when it creates the car display, launches the app onto it, and sends touches and keys, so a picked app should open on the car display. If a step still refuses, the message now names the step that failed — creating the display, launching the app, or sending input — instead of showing a bare error. The experiment stays off by default, in Settings under Screen & sharing, and still needs Shevery (with Compatibility Stubs on) or Shizuku running and granted on the phone.
- Various bug fixes and stability improvements.

## Maintenance
- General maintenance.
