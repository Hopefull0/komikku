# Known issues

Problems found in Komikku's code that are known but not fixed yet, usually because they are rare, minor or need a bigger change than the work that found them. Each entry says where the problem is, how to hit it, what a fix looks like, and whether upstream (mihon / TachiyomiSY) has fixed it.

When you fix an entry, delete it in the same commit. When you find a problem you won't fix now, add it here instead of leaving it in a review or a commit message. Keep each entry self-contained: name files and functions rather than line numbers, which go stale. Entries are grouped by area (downloads, WebView, Cloudflare): add a new one next to the entries it relates to, the same file or class first, and only at the end when it relates to none.

Severity: **race** = only under a thread-timing window, **minor** = small user impact, **leak** = resources kept longer than needed, **performance** = slow or unresponsive under load, **convention** = breaks a rule in `AGENTS.md` without a user-visible bug.

---

## Komikku's WebView renderer-crash handlers log with `logcat`, not `xLogE`

- **Severity:** convention
- **Where:** `onRenderProcessGone` in `app/src/main/java/eu/kanade/presentation/webview/EhLoginWebViewScreen.kt` (inside a `// KMK` block) and in `app/src/main/java/eu/kanade/tachiyomi/ui/setting/connections/DiscordLoginScreen.kt` (a Komikku-only file). Both were added by `d67b3b39b5` when picking mihon `649fc83ffa`, which only had the handlers in `WebViewScreenContent` and `CloudflareInterceptor`.
- **What happens:** nothing user-visible; `AGENTS.md` says "Logging – Komikku code: `xLogE()` / `xLog()` from `exh.log`. Mihon code: `logcat { }`".
- **Fix:** use `xLogE(...)` in both handlers. `DiscordLoginScreen` uses `logcat` elsewhere too (it came from Anikku), so switch those at the same time or leave the file consistent and note why.
- **Upstream:** not applicable (Komikku's own code). SY's `EhLoginWebViewScreen` has no renderer-crash handler.

## The cherry-pick log's copy check treats app names in code as the same name

- **Severity:** minor (only the cherry-pick log tooling; needs an SY copy whose only difference is an app name in code)
- **Where:** `APP_NAME_RE` and its use in `diff_lines`, in `.claude/skills/cherrypick-log/update_cherrypick_log.py`.
- **What happens:** `diff_lines` replaces Mihon, Tachiyomi, TachiyomiSY and Komikku with one placeholder on every changed line, so that strings such as "… stored in Mihon" match their SY copy. It also does so in code, and the pattern has no word boundary at the end, so `MihonSettings` and `TachiyomiSettings` compare as the same identifier. `copy_check` can then find no difference between an SY copy and its mihon original that differ only in such a name, and the SY row becomes `O` without review. The README says the names count as one only in strings.
- **How to hit it:** an SY copy of a mihon commit that keeps a `Tachiyomi…` class or function where mihon renamed it to `Mihon…`, with no other difference. `update` marks the SY row `O` once master has the mihon commit.
- **Fix:** replace the names only in user-facing text: in string resources (`i18n*/**/strings.xml`, `plurals.xml`) and inside string literals of code lines, leaving identifiers alone.
- **Upstream:** not applicable (Komikku's own tooling).

## The cherry-pick log's `update` can overwrite a `mark` made while it runs

- **Severity:** race (only the cherry-pick log tooling; needs two processes writing `cherrypick_log.md` at once)
- **Where:** `cmd_update` and `cmd_mark` in `.claude/skills/cherrypick-log/update_cherrypick_log.py`.
- **What happens:** `cmd_update` reads the log's rows at the start, spends seconds to minutes fetching and detecting, then rewrites the whole file from that snapshot. A `mark` (or another `update`) that writes the file in between is lost: its status and note disappear with no warning. Two agents working in the same checkout hit this: one `update` rewrote the log while another session amended the commit holding it, dropping 576 rows' statuses and notes until the file was restored from git.
- **How to hit it:** start `update` (with a fetch, so it runs long), and run `mark <hash> --note …` from another shell before it finishes. The note is gone afterwards.
- **Fix:** take an exclusive lock (`fcntl.flock` on a lock file next to the log) around read-modify-write in both commands, or have `cmd_update` re-read the file just before writing and refuse (or merge Status and Notes) when it changed since the start.
- **Upstream:** not applicable (Komikku's own tooling).

## The cherry-pick log's `added_by` can't find a library declared with `group =` and `name =`

- **Severity:** minor (only the cherry-pick log tooling; neither mihon's nor TachiyomiSY's catalogs use that form today)
- **Where:** `name_pattern` and `Builder.added_by` in `.claude/skills/cherrypick-log/update_cherrypick_log.py`.
- **What happens:** `added_by` finds the upstream commit that first added a missing dependency by searching for `group:artifact` as a whole name. A catalog line written as `x = { group = "g", name = "a", version.ref = "v" }` never contains `g:a`, so the search finds nothing (or only an older build-script line), and Details say ``added by: not found`` instead of naming the commit and its status. `catalog_entries` itself reads that form fine, so the dependency is still reported missing.
- **How to hit it:** an upstream commit adds a library in the `group =` / `name =` form, and a later Renovate bump of it, co-authored by a person, is missing here.
- **Fix:** also search with a pattern that matches both fields on one line, such as `group *= *"g".*name *= *"a"` (and the reverse order), and take the oldest commit either search finds.
- **Upstream:** not applicable (Komikku's own tooling).

## `sync_log_rows.py` can put the rows a pick touched in the wrong order

- **Severity:** minor (only the cherry-pick log's order; the next full `update` corrects it)
- **Where:** `place` in `.claude/skills/cherry-pick/sync_log_rows.py`.
- **What happens:** `place` moves each row the pick touched to just above the next row that follows it in the order `update` computed, and leaves every other row where it was. When that `update` also moved rows the pick didn't touch (for example the SY-only commits that follow an SY copy which a pick detached from its mihon original), the untouched rows keep their old order, which can disagree with the computed one. The touched rows are then placed against neighbors in that old order, and two of them can end up swapped: with rows `a, b, c, d`, touched rows `a, b` and computed order `a, d, b, c`, the result is `b, c, a, d`.
- **How to hit it:** pick a commit whose `mark` changes a row that anchors other rows (an SY copy whose mihon original becomes `O`), so that `update --no-fetch` moves rows the pick didn't touch, then run `sync_log_rows.py`.
- **Fix:** keep the touched rows in their computed order among themselves: place them as one sequence, each relative to the nearest untouched row that keeps its relative position in both orders, or also move the untouched rows `update` moved because of the touched ones.
- **Upstream:** not applicable (Komikku's own tooling).

## What's new from the just-updated dialog is lost if the activity is recreated during the lookup

- **Severity:** minor (only while the release notes are being fetched, usually under a second)
- **Where:** `onOpenWhatsNew` of the `WhatsNewDialog` in `MainActivity.onCreate` (`app/src/main/java/eu/kanade/tachiyomi/ui/main/MainActivity.kt`), which calls `AboutScreen.getReleaseNotes`.
- **What happens:** the lookup runs on `Migrator.scope`, not the activity, and its result pushes `WhatsNewScreen` with `navigator?.push`, the field of the activity that started it. If the activity is recreated (rotation, theme change) before the lookup ends, the screen goes to the old activity's navigator and never shows. `isCheckingWhatsNew` is only remembered, so the new activity also forgets the lookup; a pending app update then shows right away.
- **How to hit it:** update the app, tap "What's new" in the just-updated dialog and rotate the device before the screen opens.
- **Don't just save `isCheckingWhatsNew`:** making it `rememberSaveable` (suggested in review of komikku-app/komikku#2051) is worse than the bug. `Migrator.scope` is an app-wide `CoroutineScope(Dispatchers.IO + Job())`, so the lookup outlives the activity, and its `onFinish` clears the `isCheckingWhatsNew` state of the composition that started it. The recreated activity restores its own copy as `true`, and nothing ever sets that copy back to `false`. `CheckForUpdates` waits on that flag (`isShowingWhatsNew`) before pushing a pending update, so the update screen would never show while the app process lives, instead of showing too early.
- **Fix:** run the lookup in the composition (`rememberCoroutineScope`) or keep its result in saved state (as `CheckForUpdates` does with `pendingUpdate`), and push `WhatsNewScreen` from the current navigator.
- **Upstream:** not applicable (the What's new flow is Komikku's own).

## Kavita and Suwayomi source IDs are computed in two places

- **Severity:** minor (no user impact today; the copies can drift apart)
- **Where:** `KAVITA_IDS` and `SUWAYOMI_IDS` in `source-api/src/commonMain/kotlin/exh/source/SourceIds.kt` (used by `Kavita.getAcceptedSources` and `Suwayomi.getAcceptedSources`), and the ID computations in `Kavita.loadOAuth` (`app/src/main/java/eu/kanade/tachiyomi/data/track/kavita/Kavita.kt`) and `SuwayomiApi` (`app/src/main/java/eu/kanade/tachiyomi/data/track/suwayomi/SuwayomiApi.kt`).
- **What happens:** the trackers accept sources by ID, and the accepted IDs come from `sourceIdOf` in `SourceIds.kt`. The tracker code still hashes the same keys (`kavita_<n>/all/1`, `tachidesk/en/1`) with its own MD5 code to find the source it reads preferences from. If one side changes its key (an extension renames its source or bumps `versionId`) and the other doesn't, the tracker accepts a source it can't log in to, or logs in to one it no longer accepts. `SourceIdsTest` pins both constants to today's values, so only a change to `SourceIds.kt` is caught.
- **Fix:** have `Kavita.loadOAuth` loop over `KAVITA_IDS.withIndex()` (the set keeps the order of instances 1 to 3, which `oauth.authentications` is indexed by) and `SuwayomiApi` use `SUWAYOMI_IDS.single()`, deleting their MD5 code.
- **Not fixed in komikku-app/komikku's chore/source-id-matching:** that branch only replaces class-name matching with ID matching, and both files are mihon code; changing how they find their source is a separate change to upstream code.
- **Upstream:** not applicable (mihon matches these trackers by class name and computes the IDs only in the tracker code).
