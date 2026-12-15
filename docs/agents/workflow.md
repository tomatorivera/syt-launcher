# Workflow

How work moves from an idea to the app on the phone. Every agent follows this flow.

The user sets the product context (`docs/SRS-launcher.md`, `docs/plan.md`) and this way of working. Agents make the technical decisions (architecture, test seams, ticket breakdown) on their own, favoring a light and fast app (the RNFs of the SRS), and state them without asking for approval. The user only acts on the steps marked as theirs: asking for the code review, installing on the phone, and merging.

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
- Implementers are Sonnet subagents. Each one receives where the project context lives (`CLAUDE.md`, `CONTEXT.md`, `docs/`), the spec and its tickets, and these rules.
- One spec, one branch, one PR: the spec branch is created from the up-to-date `dev`: `<type>/<spec-issue-number>-<short-slug>`, e.g. `feat/14-block-during-rule`. Types: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `ci`.
- Tickets that don't block each other are implemented in parallel, one implementer per ticket, each in its own git worktree on a ticket branch created from the spec branch (`<spec-branch>-t<ticket-number>`). Blocked tickets wait until the tickets blocking them are integrated.
- When a ticket is done, the orchestrator merges its ticket branch into the spec branch with a normal merge. Ticket branches are never pushed as PRs.
- Every ticket has at least one commit, so the history shows each ticket's slice. Pushed branches are not rewritten: fixes are new commits, and changes from `dev` come in with a merge.
- Implementers run `/implement` with their ticket. Use `/tdd` at the seams agreed in the spec.
- Commits follow Conventional Commits, in English (`feat: ...`, `fix: ...`).
- Before opening the PR, the full suite must pass locally on the spec branch: `./gradlew test`. For changes that touch the device (services, screens, permissions), also install with `./build.sh` and check it on the phone.
- Open the PR against `dev` with `gh pr create`. The description includes `Closes #<spec>` and a `Closes #<ticket>` line for each ticket (so the code review finds the spec and every ticket is closed on merge), what changed, and how it was verified.

## 4. Code review

- The user starts the code review by asking the orchestrator. Agents don't start it on their own.
- The orchestrator runs `/code-review` on the PR branch, with the PR's base branch as the fixed point (e.g. `origin/dev`). Both review subagents (Standards and Spec) are Opus at low effort.
- The orchestrator posts the findings as a PR comment (`gh pr comment`), with its own triage: what must be fixed before merge and what is accepted as is, with the reason. The orchestrator sets that criterion, not the implementer.
- The orchestrator sends the must-fix items to the implementer that wrote the code (never a new agent). The implementer fixes them on the same branch, pushes, and replies to the review comment with what it fixed.
- The orchestrator checks the implementer's report before telling the user the PR is ready.
- CI must be green: every PR runs `.github/workflows/ci.yml`, with the unit tests, the integration tests (see [Tests](#tests)) and lint.
- Agents never merge PRs. The user reviews and merges the PR.

## 5. dev → main

- `dev` collects finished specs. `main` only receives complete iterations: the app works end to end for everything merged so far, even if the SRS isn't finished.
- When an iteration is complete, open a PR from `dev` to `main` listing the specs and tickets it includes, and bump `versionName` and `versionCode` in that PR.
- Before merging, the user installs the `dev` build on the phone and checks it.
- Merging to `main` runs `.github/workflows/release.yml`, which publishes the signed daily build as a GitHub Release (`docs/adr/0005-main-publica-la-version-diaria.md`). It fails if a Release for that `versionName` already exists.
- The signing key lives outside the repo, in the user's machine and in the `SYT_KEYSTORE_*` / `SYT_KEY_ALIAS` GitHub secrets. Never commit it, print it, or replace those secrets.

## Tests

| Kind | Where | Runs on |
|---|---|---|
| Unit | `rules` module (pure Kotlin) | PC and CI, `./gradlew test` |
| Integration | `app` module, JVM tests with Robolectric that exercise Android components together (see `SettingsActivityTest`) | PC and CI, `./gradlew test` |
| On device | Manual check on the phone with `./build.sh` | Phone only; not in CI |

CI runs `./gradlew test` on every PR, so both unit and integration tests must run without a phone or emulator.
