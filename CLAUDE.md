# ThorKBM

Global rules in `~/.claude/CLAUDE.md` apply. Release commands (`ship-it`, `hotfix-it`, `install-release`) are global skills driven by the `## Release` block below. ThorKBM is Command Panel's sister repo and first panel plugin; see `../command-panel/CLAUDE.md` ("ThorKBM") for the cross-repo rules, and `docs/ARCHITECTURE.md` before changing anything.

## Release

- Ships from: `main`, directly. Ask before each gated step (commit, release notes, version) every time.
- Cut: tag push (`git tag v<version> && git push origin v<version>`); the `release` job in `.github/workflows/android.yml` builds the signed APK and creates the GitHub Release with `RELEASE_NOTES.md` as its body.
- Version: `VERSION` file (becomes `versionName`) and `versionCode` +1 in `app/build.gradle.kts`, committed together with the notes as `Release <version>`.
- Build check: `./gradlew test`.
- Hotfix: not set up (the updater only offers newer versions); ship a patch version instead.
- Install: app id `jr.brian.thorkbm` (debug `.debug`). Local release signing from `keystore.properties`.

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
- Written at release time (`ship-it`), not per commit. Append adds a new `## <version>` section at the top under `# ThorKBM`; fresh replaces the file with the title and the new section.

## Squad

- Board: **#5** "ThorKBM" (owner `BrianJr03`), https://github.com/users/BrianJr03/projects/5. **Issues are disabled on the repo**, so every ticket stays a draft item on the board (no issue conversion; Jeff closes by setting Status=Done and noting the commit in the draft's body).
- Base branch: `main`.
- Build + test: `./gradlew test` (CI also runs lint and a debug APK).
- Verification: adb scripts on the Thor's lower screen. Ask before installing on the device.
