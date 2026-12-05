# AGENTS.md — working agreement for this repo

# App Overview
**ThumbStitch** — is an Android game designed to emulate real-world cross-stitch as a way for
a user to draw a picture from a pattern. Rather than a "tap-to-paint" gameplay, the goal is a
realistic stitching pattern defined by X shapes across a cell. Each cell is defined by the 4
intersections/holes where the needle and thread come up and go down to create a single stitch.
2 stitches crossing create the X which completes the cell. 

Read **[docs/ARCHTITECTURE.md)** for the domain facts (project design, API layers, interaction,
completion rules, pattern and current-board progress) and milestones for implementation.
Read **[docs/README.md](docs/README.md)** for current project status overview and 
expectations around components to use and build and test information.

Repo: `docsmooth/crossstitchAndroid` · default branch `main` · visibility **PUBLIC**
Never commit directky to `main`.

---

## 🚦 Issue gating — do this BEFORE changing any flow, brief, or doc

**No flow change, brief rewrite, or dependency change happens without a GitHub issue that is claimed
first.** This is a hard gate, not a suggestion. For every unit of work:

1. **Find or create the issue.** Search first (`gh issue list -R $R`, `gh search issues`). If none
   fits, create one and attach it to the right epic. Epics carry the "epic" label in github.
2. **Claim it** before starting: `gh issue edit <n> -R $R --add-assignee @me`. If it is already
   assigned to someone else, stop and confirm.
3. **Label it**: hierarchy (`epic`) plus type (`enhancement`, `bug`, `build`, `documentation`, `accessibility`)
4. **Work the smallest issue that fits.** If a request spans several, split it and claim each; if
   scope grows mid-task, file a follow-up rather than silently expanding.
5. **Reference the issue** in commits/PRs (`#<n>`). Only commit or push when the user asks.
6. **Update the appropriate docs/$document in the same change.** A domain or user interaction that isn't 
reflected in `docs/*.md` isn't done — the docs are the human-readable record of how the app works.

If a request would have you touch code or tests without a claimed issue, **pause and create/claim
one first**, then continue.

### gh is the GitHub client here
Use the **`gh` CLI** (authenticated as `docsmooth`, `repo` scope) in IDEs, unless a `github` MCP server
is registered and already connected. 
`main` has **branch protection allowing only PR merges - do not commit directly to main**
direct commits to `main` are mechanically possible with --force for user `docsmooth`;
Still branch (`$agent/<slug>`) and open a PR for anything beyond a typo, so the issue trail matches the diff.

### Epics and sub-issues
This repo has **epic, bug, and feature types** configured — convey level with an `Epic:` title prefix plus the
`epic` label. `gh` has no first-class sub-issue command; use REST with the child's internal **id**
(not its number): 
```bash
R=docsmooth/crossstitchAndroid
child_id=$(gh api repos/$R/issues/<childNumber> --jq .id)
gh api --method POST repos/$R/issues/<parentNumber>/sub_issues -F sub_issue_id=$child_id
# verify: gh api repos/$R/issues/<parentNumber>/sub_issues --jq '.[].number'
```

---

## How changes actually ship (TBD)

Github CI must pass before PRs can merge, and CI will run on main post-merge. In Epic 3
there is no APK builder in the CI - that's likely covered by issue #23.

Install JDK 17 and the Android SDK with platform 35, and configure `ANDROID_HOME`
or an Android Studio `local.properties` file. From the repository root:

```sh
./gradlew assembleDebug testDebugUnitTest
```

If Android Studio is available, build and run tests for Android Studio as well. If it is
not, wait for Github CI to pass, or fix and re-push PR.

## Conventions

- **Config over constants** any potential option should be something that could be set in a future
  difficulty level or configuration menu option. Even if it isn't today, don't inline options.
- **Distinguish verified / assumed / recommended** in `docs/*.md` and in what you report back. If the
  code and `docs/*.md` documentation disagree, **stop and ask for clarification**.
- **camelCase** as the default variable naming.
- **Build tests for all features and bugs** - if it was a design decision or an issue we discovered,
  there needs to be a test to ensure it doesn't happen again.
