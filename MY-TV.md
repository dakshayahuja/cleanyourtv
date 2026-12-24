# My TV: TCL 55Q6C

This fork belongs to Dakshay Ahuja. **The TV it is set up for is a TCL 55Q6C**, and everything for it lives in
[`examples/tcl-55q6c-google-tv/`](examples/tcl-55q6c-google-tv/). When asked to change "my TV", "the TV" or "the
launcher" in this fork, that is the set and that is the folder: start from its README, not from another TCL list.

## The set

| | |
|---|---|
| Model | TCL 55Q6C QD-Mini LED, 55" |
| Board / product | `G08`, model "Smart TV Pro", `G08_4K_GB`, MediaTek `tcl9618`, ~2.4 GB RAM |
| OS / firmware | Google TV, Android 14 (SDK 34), `UTT2.250416.001 AU02` |
| Network | Wi-Fi, DHCP (was `.15` in October, `.19` in December); ADB over **Wireless debugging** (pairing code, port changes each time it is switched on) |
| HDMI | PS5 on HDMI 1 (CEC name "PlayStation 5", input `com.tcl.tvinput/.TvPassThroughService/HW15`) |
| Mac | macOS; use the **system Python** for `tools/venv` (Homebrew's Python is blocked by Local Network privacy) |

## Current state (24 December 2026)

- **Debloated:** the 27 packages in `examples/tcl-55q6c-google-tv/debloat.txt`, all `pm disable-user --user 0`,
  none uninstalled. Includes `launcherx` (Google TV home) and `setupwraith`.
- **Home:** the Clean Your TV launcher (`com.gathin.tvhome`), theme `examples/tcl-55q6c-google-tv/config.json`:
  dock PS5 · YouTube · Spotify · Netflix · Hotstar · Prime · Twitch · Instagram (`com.instagram.airwave`), 8 columns so they stay in one row, other apps hidden behind the
  top-bar library button, cinematic home, greeting "Dakshay", `compact_inputs`, `wrap_dock`, `app_glow`, no stats line, and the Onyx theme's look (dark #0E0F12 base, no dock band, rim focus) with the greeting and `app_glow` kept on.
- **Add-ons:** Weather (`io.github.sumyabazar1.weather`, from `addons/weather/`, hidden from the dock);
  city Hyderabad, Telangana (set in the app). With `game_day` set to the
  Weather package, its reading shows under the clock ("HYDERABAD · AQI 143" / "29° Partly cloudy"),
  through the fork's `headline` column for game_day rows.
- **Christmas look:** `seasonal_skin` "christmas" with `festival_until` 2027-01-07: that is its last day, then it switches itself off. The TV shows only
  the 8 Christmas pictures meanwhile, and those do **not** switch back: after 7 January build and push the usual set
  (step 3 below, without `--christmas`).
- **Screensaver:** Photos (`com.gathin.photodream`, `addons/photo-screensaver/` with this fork's live Unsplash source)
  starts after 10 idle minutes, or at once with the SonyLIV button (again, or Right: next photo): random scenery, 30 s
  each, sharp 4K, Elegant clock, weather for Hyderabad. Down while it shows opens its settings (≡ is TCL's own quick settings): categories, timing,
  clock style, weather. The
  owner's Unsplash key and searches are only in the app's private storage on the TV; never commit them. Back to
  Google's: `settings put secure screensaver_components com.google.android.apps.tv.dreamx/.service.Backdrop`. `media_keeps_awake` (fork-only) holds the screen on
  while any app plays media sound, because Spotify doesn't. It runs in the Home-key helper, so it needs that helper
  bound. The TV also won't go to sleep by itself while music plays; pause it and the idle timer starts afresh.
- **Launcher version:** 3.8 since 24 December 2026; 3.6 before it, from 6 December. 2.5 and the
  side-by-side preview were uninstalled. To go back to 3.6: `adb install -r` of
  `~/Documents/cleanyourtv-work/cleanyourtv-3.6-rollback-code17.apk` (3.6 rebuilt with 3.8's version code, since Android
  refuses a lower one), then push `config-on-tv-before-3.8.json` from the same
  folder as the theme's `config.json`. Updates install over it with `adb install -r` only when signed with the key below.
  A preview can still be built with `-PlauncherApplicationId=com.gathin.tvhome.preview`; uninstall it after,
  since it also answers the Home intent. After a reinstall, toggle the key helpers off and on
  (`enabled_accessibility_services`), or they stay unbound.
- **PS5 tile:** `tv.cleanyourtv.ps5`, source in `examples/tcl-55q6c-google-tv/ps5-shortcut/`.
- **Remote:** YouTube 190, Netflix 4062, Prime 4099, Red 183 → YouTube, Green 184 → Spotify, Yellow 185 →
  Hotstar, Blue 186 → PS5, TCL Channel 4020 → next wallpaper (on Home), SonyLIV 4166 →
  photos, then next photo (`com.gathin.photodream/.ButtonActivity`, a page and not the system screensaver: TCL's firmware
  closes that on its own app buttons). To start the real one: `am start -a com.google.android.pano.action.SLEEP`; the
  launcher's own `screensaver` word does nothing on this TV. Needs `appops set com.gathin.tvhome AUTO_START allow; appops write-settings`, or the key
  services never bind.
- **Kept on purpose:** all streaming apps, Play Store / Services, Chromecast (`mediashell`), voice (`katniss`),
  AirPlay, Miracast, Game Bar / Game Master (`com.tcl.gamebar`), every `com.tcl.tv*`, `com.mediatek.*`, `com.dolby.*`.

## Local setup on the owner's Mac

- Repo: `~/Documents/cleanyourtv` (`main` is what runs on the TV, now 3.8; `upgrade-3.6` is 3.6 and
  `backup/main-2.5` the old 2.5 `main`). Do not merge upstream `main` into them, or press "Sync fork" on GitHub: each is a
  release tag plus the TCL setup. For a new version, branch from `main`, merge the release tag, and move `main` once it
  runs on the TV.
- Toolchain and backups: `~/Documents/cleanyourtv-work`
  - adb: `~/Documents/cleanyourtv-work/android/platform-tools/adb`
  - JDK 17: `~/Documents/cleanyourtv-work/stock-3.6/toolchain/zulu17.54.21-ca-jdk17.0.13-macosx_aarch64`
  - Android SDK: `~/Documents/cleanyourtv-work/stock-3.6/toolchain/sdk`, Gradle cache `~/Documents/cleanyourtv-work/stock-3.6/gradle`
  - **Signing key:** `~/Documents/cleanyourtv-work/stock-3.6/android-user/debug.keystore` (build with
    `ANDROID_USER_HOME` set to that folder). Every 3.6 and 3.8 build installed on the TV is signed with it, and updates
    need the same key. Backups: `~/.cleanyourtv-keystore/debug.keystore` and
    `~/Documents/cleanyourtv-work/debug.keystore.backup-2026-12-06`. Build folders are symlinked to
    `~/Library/Caches/cleanyourtv-build` so iCloud doesn't copy them.
  - 2.5 backup: `~/Documents/cleanyourtv-work/upgrade-backup/` (installed 2.5 APK and live theme)

## Local setup on acernitro (home server, Arch Linux)

Set up on 24 December 2026 so the owner can change the TV from their phone. Same tool versions and signing key as the Mac.

- Repo: `~/Documents/cleanyourtv`. Tools: `~/Documents/cleanyourtv-work`, with short steps in its `README.md`. Pull before
  starting and push when done. Before installing, check the Mac has no newer uncommitted or unpushed work already on the TV.
- **Load the tools first:** `. ~/Documents/cleanyourtv-work/env.sh` sets JDK 17, Android SDK 34, adb, the signing key folder and
  `TV_ADB_BINARY`, so `tools/tv.py`, `tools/theme.sh` and the install scripts work over Wireless debugging.
- **Find the TV:** `adb mdns services`, the address on the `_adb-tls-connect` line; then `adb connect <tv ip:port>`. This machine is
  paired. If the TV isn't listed, ask the owner to switch Wireless debugging on.
- **Screensaver:** `~/Documents/cleanyourtv-work/build-photos.sh` runs tests, lint and the release build. With `TV=<tv ip:port>` in
  front it also installs.
- **Launcher:** build with `./gradlew --no-daemon assembleRelease` in `launcher/`. To install, follow step 4 below, using
  `env.sh` for the JDK and SDK paths.
- **Signing key:** `~/Documents/cleanyourtv-work/android-user/debug.keystore`, the same key as on the Mac. Never commit, replace
  or delete it.

## Working on it

1. Ask the owner to switch **USB debugging** on (Settings → System → Developer options) and accept the prompt.
2. `TV_HOST=<tv ip:port> tools/venv/bin/python tools/tv.py --probe`
3. Theme: `python3 -I examples/tcl-55q6c-google-tv/build-theme.py` assembles `config.json` plus the 25 pictures
   of ridgelines, nature-calm, twilight and two of prismui, or with `--christmas` the 8 Christmas ones (shuffled every 15 min; each app tints the photo with its colour, except
   PS5, listed in `untinted_apps`; the wash is softened with `ambient_strength` 45. Pictures cross-fade (`wallpaper_crossfade`). A skip button (`next_wallpaper_button`)
   sits before Settings. These fork-only switches, plus lighter top-bar glass in `pill_bg.xml`, fit in
   upstream's 640 KB size gate. Settings is icon-only, Wi-Fi keeps its name) into
   `~/Documents/cleanyourtv-work/tv-theme.nosync`; push that folder with `tools/theme.sh`. `index.html` there shows them all.
4. Every reinstall of the launcher: `INPUT_KEY_SERVICE=1 HOME_KEY_SERVICE=1` with the JDK/SDK paths from the
   example README, then `tools/theme.sh ~/Documents/cleanyourtv-work/tv-theme.nosync`.
5. When done, ask the owner to switch USB debugging off, revoke the authorisations and reboot, then
   `tools/venv/bin/python tools/adb-closed.py <tv ip>` must say "Connection refused".

The owner's rules: show exact package names and get approval before disabling anything, `pm disable-user` only
(never uninstall, root, flash or factory reset), keep a rollback for every change, and don't touch the stock
launcher until the replacement is tested. Undo everything: `TV_HOST=<tv ip:port> examples/tcl-55q6c-google-tv/restore-all.sh`.
