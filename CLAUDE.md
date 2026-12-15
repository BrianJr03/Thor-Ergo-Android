# ThorKBM

Global rules in `~/.claude/CLAUDE.md` apply. Releasing is the `ship-it` skill in `.claude/skills/`. ThorKBM is Command Panel's sister repo and first panel plugin; see `~/Desktop/Projects/command-panel/CLAUDE.md` ("ThorKBM") for the cross-repo rules, and `docs/ARCHITECTURE.md` before changing anything.

## Release rules

- **Bump `versionCode` every release.** It's hard-coded in `app/build.gradle.kts`, and Android rejects an update whose `versionCode` isn't higher than the installed one. Only `versionName` comes from `VERSION`.
- **Keep releases signed with the current release key** (the `KEYSTORE_*` CI secrets, `thor-ergo`), or Android won't install over the existing app and in-app updates break.
- **Attach exactly one release APK** (no `-debug` builds). The updater downloads the first non-debug `.apk` asset of the latest release.
- The first release that includes the in-app updater has to be installed by hand; later ones update from inside the app.
- The debug build has its own app id (`jr.brian.thorkbm.debug`), so an update downloaded from it installs the release app separately instead of updating the debug app.

## Release notes

- File: `RELEASE_NOTES.md`, title `# ThorKBM`, then one `## <version>` section per release, newest first.
- **Keep the `## <version>` headings**: the in-app updater reads the release body and shows only the sections newer than the installed version.
- Style: `- **Feature:** what it does.`, plain bullets for end users, and say where to find a new setting.
- Version: `VERSION` file (becomes `versionName`) plus `versionCode` in `app/build.gradle.kts`.
- Written at release time (`ship-it`), not per commit.

## Squad

- Board: **#5** "ThorKBM" (owner `BrianJr03`), https://github.com/users/BrianJr03/projects/5. **Issues are disabled on the repo**, so every ticket stays a draft item on the board (no issue conversion; Jeff closes by setting Status=Done and noting the commit in the draft's body).
- Base branch: `main`.
- Build + test: `./gradlew test` (CI also runs lint and a debug APK).
- Verification: adb scripts on the Thor's lower screen. Ask before installing on the device.
