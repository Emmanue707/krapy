# Release smoke checklist

Run after tagging. Binaries and APK: [GitHub releases](https://github.com/Emmanue707/krapy/releases).

## Desktop (Windows / macOS / Linux)

- Install from the release CI artifact, or build locally: `cargo build --release`
- Launch the desktop app
- Run `krapy pair`, scan from the phone, open the mirror window
- Confirm video runs for ~30s without obvious glitches
- Quit with **Ctrl+Shift+Q** (confirm the app exits cleanly)

## Android

- Install `krapy-<version>.apk` from the release
- Grant screen capture (and any first-run prompts)
- With desktop in pair mode, scan the QR code
- Confirm the stream shows on the PC

## Regression

- `cargo test` from repo root
- `cd android && ./gradlew test` (Android tree is in-repo)
- Manual pair/mirror smoke: skip if no phone or desktop handy

## Publish

- If the version bumped, set `softwareVersion` in `web/index.html` JSON-LD to match
- Check [https://krapy.waghitech.com/](https://krapy.waghitech.com/) og/meta tags still match the README version