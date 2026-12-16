## Agent skills

### Issue tracker

Issues and specs live in GitHub Issues, managed with the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Domain docs

Single-context: `CONTEXT.md` and `docs/adr/` at the repo root. Technical decisions are documented as ADRs. See `docs/agents/domain.md`.

### Workflow

Spec → tickets → one branch and PR per spec (independent tickets in parallel worktrees) against `dev` → code review on the PR and on-device checks by the main session (orchestrator); the user only does the strictly manual checks → the orchestrator merges into `dev` → `main` for complete iterations. Implementer agents never merge. See `docs/agents/workflow.md`.

### Coding standards

Clean architecture with a pure-Kotlin domain, no workarounds, and recurring mistakes turned into lint rules. See `docs/agents/coding-standards.md`.
