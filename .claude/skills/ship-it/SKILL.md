---
name: ship-it
description: Release ThorKBM. Use when the user says "ship it" or "ship" in this repo, or when Command Panel's ship-it asks to ship ThorKBM too. Commits, writes release notes, bumps VERSION and versionCode, pushes main and the tag, and watches the release job.
---

# Ship it

Ask before each gated step. Never skip an ask because something similar was decided earlier in the session.

1. **Commit.** If there are uncommitted changes, show a short summary and ask whether to commit (and how to split them if they cover unrelated work). Clean tree: skip. Short, imperative messages in the style of `git log`, staged by explicit path.
2. **Release notes.** Follow the `release-notes` skill and the `## Release notes` block in CLAUDE.md. Ask: **append to the last release notes, or start fresh?**
   - Append: add a new `## <version>` section at the top of `RELEASE_NOTES.md`, under the `# ThorKBM` title, above the previous release.
   - Fresh: replace the file with `# ThorKBM` and only the new `## <version>` section.
   - Only user-visible changes since the last tag (`git log v<prev>..HEAD` plus anything just committed). Say where to find a new setting ("Settings > About"). Style: `- **Feature:** what it does.`
3. **Version.** Ask what to bump to (suggest the next minor and patch from `git tag -l --sort=-v:refname`). Make sure the tag doesn't exist. Write it to `VERSION` (becomes `versionName`) and increment `versionCode` by 1 in `app/build.gradle.kts`.
4. Commit the notes and bump together as `Release <version>`.
5. **Push:** `git push origin main`, then `git tag v<version> && git push origin v<version>`. The tag runs the `release` job in `.github/workflows/android.yml`, which builds the signed APK and creates the GitHub Release with `RELEASE_NOTES.md` as its body.
6. Watch the run (`gh run watch`) and report the release URL, or the failure with its log.
