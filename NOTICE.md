# Licence

AutoSpace is licensed under the GNU Affero General Public License v3.0. The full text is in `LICENSE`.

You may use, run, and modify AutoSpace freely. If you distribute a modified version, or let others use one over a network, you must publish your changes under the same license. The obligation follows the code even when you hand out no binary, which suits software that runs as a background service.

## Upstream credit

AutoSpace is based on Gearslip by Twink Software LLC, also licensed under AGPL-3.0. Upstream credit is retained in `README.md` and in the app (Settings → About).

## Phone apps experiment (r236)

The experimental phone-apps-on-car-screen feature implements, clean-room,
the mechanism AnyAuto by GitMag (GPL-3.0, github.com/GitMag/AnyAuto)
proved: a Shizuku shell service creates a trusted virtual display that
ordinary phone apps open on, and input is sent to that display. No
AnyAuto code is copied. The Shizuku client libraries
(dev.rikka.shizuku, Apache-2.0) are used under their licence.

Shevery (com.hamondev.shevery, Apache-2.0) is also supported as
the privilege provider, through its Compatibility Stubs, which
deliver the legacy Shizuku binder to the provider above. No
Shevery code or library is bundled in AutoSpace.

## No commercial licence for this fork

The upstream project's separate commercial licence covers upstream Gearslip only. It does not cover AutoSpace, and buying it buys nothing for AutoSpace. There is no commercial licence route for this fork, and no upstream contact channel for it: the upstream Matrix room and the upstream author's profiles are not AutoSpace's.

## Contributions

Contributions to AutoSpace are under AGPL-3.0. This fork has no contributor license agreement. The upstream Gearslip CLA — which grants rights to Twink Software LLC, including for commercial relicensing — does not apply to this fork and has been removed; do not sign it for AutoSpace work.
