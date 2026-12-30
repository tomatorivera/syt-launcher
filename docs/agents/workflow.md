# Workflow

How work moves from an idea to the app on the phone. Every agent follows this flow.

The user sets the product context (`docs/SRS-launcher.md`, `docs/plan.md`) and this way of working. Agents make the technical decisions (architecture, test seams, ticket breakdown) on their own, favoring a light and fast app (the RNFs of the SRS), and state them without asking for approval. The user only does the strictly manual checks on the phone: anything that needs touching the screen or judging what it shows. Everything that can be checked with commands (tests, `./build.sh`, `adb`, the scripts) is done by the agents. The orchestrator runs the code review and merges.

```
spec (issue) → tickets (issues) → implementation (one branch + PR per spec, to dev) → code review (on the PR) → dev → main (release)
```

## 1. Spec

- Run `/to-spec`. The spec is published as a GitHub issue with the `ready-for-agent` label.
- One spec per feature or per part of a phase from `docs/SRS-launcher.md`, small enough that its tickets can reach `main` as one functional iteration.
- The spec uses the vocabulary of `CONTEXT.md` and respects `docs/adr/`.

## 2. Tickets

- Run `/to-tickets` on the spec issue. Each ticket is a GitHub issue, linked to the spec as a sub-issue, with its blocking edges and the `ready-for-agent` label.
- Tickets are vertical slices: each one delivers a complete, verifiable behaviour, including both its UI and its technical parts (engine, services, storage, tests). Don't split a feature into a "UI ticket" and a "logic ticket".
- The agent decides the breakdown and its blocking edges, and publishes the tickets without asking for approval.
- If a label doesn't exist yet in the repo, create it with `gh label create` before using it.

## 3. Implementation

- The main session is the **orchestrator**. It doesn't write the feature code: it launches the implementers, runs the code review and decides what gets fixed.
- Implementers are Sonnet subagents, at most two at the same time. Each one receives where the project context lives (`CLAUDE.md`, `CONTEXT.md`, `docs/`), the spec and its tickets, and these rules.
- One spec, one branch, one PR: the spec branch is created from the up-to-date `dev`: `<type>/<spec-issue-number>-<short-slug>`, e.g. `feat/14-block-during-rule`. Types: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `ci`.
- Tickets that don't block each other are implemented in parallel, one implementer per ticket, each in its own git worktree on a ticket branch created from the spec branch (`<spec-branch>-t<ticket-number>`). Blocked tickets wait until the tickets blocking them are integrated.
- When a ticket is done, the orchestrator merges its ticket branch into the spec branch with a normal merge. Ticket branches are never pushed as PRs.
- Every ticket has at least one commit, so the history shows each ticket's slice. Pushed branches are not rewritten: fixes are new commits, and changes from `dev` come in with a merge.
- Implementers run `/implement` with their ticket. Use `/tdd` at the seams agreed in the spec.
- Commits follow Conventional Commits, in English (`feat: ...`, `fix: ...`).
- Before opening the PR, the full suite must pass locally on the spec branch: `./gradlew test lintDebug lintRelease`.
- Open the PR against `dev` with `gh pr create`. The description includes `Closes #<spec>` and a `Closes #<ticket>` line for each ticket (so the code review finds the spec and its tickets), what changed, and how it was verified.

## 4. Code review

- The orchestrator starts the code review as soon as the implementer opens the PR.
- The orchestrator runs `/code-review` on the PR branch, with the PR's base branch as the fixed point (e.g. `origin/dev`). Both review subagents (Standards and Spec) are Opus at low effort.
- The orchestrator posts the findings as a PR comment (`gh pr comment`), with its own triage: what must be fixed before merge and what is accepted as is, with the reason. The orchestrator sets that criterion, not the implementer.
- The orchestrator sends the must-fix items to the implementer that wrote the code (never a new agent). The implementer fixes them on the same branch, pushes, and replies to the review comment with what it fixed.
- The orchestrator checks the implementer's report.
- The full local suite, `./gradlew test lintDebug lintRelease`, must have passed on the PR's last commit that changes more than documentation. PRs don't run CI, so as not to spend its minutes: `.github/workflows/ci.yml` is only started by hand (`gh workflow run ci.yml --ref <branch>`).

## 4b. Checks on the phone and merge

- The orchestrator warns the user before using the phone and waits for their OK (the phone must be left alone). Then it delegates the command checks to a phone tester agent (Sonnet): with the phone connected, the tester installs the PR build with `./build.sh` and runs every check that works through commands: `adb logcat`, `adb shell` (`am crash`, `run-as`, `settings`, `cmd role`…), and the repo scripts. Before a check changes a phone setting (accessibility services, default launcher), the tester saves the current value and restores it afterwards. It never changes the time zone or the date, never reboots unless asked, and never runs `uiautomator dump` (it unbinds the accessibility services). The orchestrator stays responsible: it reviews the tester's evidence, investigates failures, and posts the results on the PR.
- Every check on the phone, by command or by the user, is recorded in `docs/pruebas-manuales.md` (in Spanish): name, procedure, expected, result, and the commit of the installed build. Repeating a check updates its entry. No private data.
- The user gets only a short list of the strictly manual checks (touching the screen, judging what it shows), and reports back.
- The orchestrator merges the PR into `dev` with a merge commit (`gh pr merge --merge`) when: the must-fix items are fixed, the full local suite passed, the command checks passed, and the user reported that the manual checks passed. Stacked PRs are merged in order, moving each child to `dev` (`gh pr edit --base dev`) once its parent is merged.
- `dev` isn't GitHub's default branch, so `Closes #n` doesn't close anything when merging into it: after the merge, the orchestrator closes the spec and its tickets with `gh issue close`, with a comment linking the PR.
- The implementers never merge.
- If the phone isn't available, the user may allow merging into `dev` before the checks. The issues stay open until the checks pass.

## 5. dev → main

- `dev` collects finished specs. `main` only receives complete iterations: the app works end to end for everything merged so far, even if the SRS isn't finished.
- When an iteration is complete, the orchestrator opens a PR from `dev` to `main` listing the specs and tickets it includes, and bumps `versionName` and `versionCode` in that PR.
- The phone tester installs the `dev` build and runs the command checks; the user does the manual check of the iteration. Then the orchestrator merges.
- Merging to `main` runs `.github/workflows/release.yml`, which publishes the signed daily build as a GitHub Release (`docs/adr/0005-main-publica-la-version-diaria.md`). It fails if a Release for that `versionName` already exists.
- The signing key lives outside the repo, in the user's machine and in the `SYT_KEYSTORE_*` / `SYT_KEY_ALIAS` GitHub secrets. Never commit it, print it, or replace those secrets.

## Tests

| Kind | Where | Runs on |
|---|---|---|
| Unit | `rules` module (pure Kotlin) | PC and release, `./gradlew test` |
| Integration | `app` module, JVM tests with Robolectric that exercise Android components together (see `SettingsActivityTest`) | PC and release, `./gradlew test` |
| On device, by command | The phone tester agent (for the orchestrator), with `./build.sh`, `adb` and the scripts | Phone only |
| On device, manual | The user: only what needs the screen | Phone only |

The release runs `./gradlew test` before publishing, the only run outside the PC, so both unit and integration tests must run without a phone or emulator.
