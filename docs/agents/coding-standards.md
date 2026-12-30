# Coding standards

Rules for every agent that writes or reviews code in this repo. `/code-review` checks the Standards axis against this file.

## Clean architecture

Dependencies point inward: the domain knows nothing about Android, and everything Android-specific depends on the domain, never the other way around.

| Layer | What lives there | May depend on |
|---|---|---|
| **Domain** (`rules` module, pure Kotlin) | The concepts of `CONTEXT.md` (`Rule`, `TimeSlot`, `Reason`, `PendingChange`…), the decisions about them (is this target blocked? does this change loosen?), and the interfaces the domain needs from outside (e.g. a repository of rules, a clock) | Nothing outside the Kotlin standard library and `java.time` (part of the JDK, not of Android, and available on Android 13 without desugaring) |
| **Data** (`app` module) | Implementations of the domain's interfaces: Room, preferences, files | Domain |
| **Platform** (`app` module) | Android entry points that talk to the system: accessibility service, receivers, alarms, notification listener. They translate system events into domain calls and domain results into system actions | Domain, Data |
| **UI** (`app` module) | Compose screens and their state holders. Screens render state and forward user intent; they hold no business rules | Domain |

- Business rules live only in the domain. If a screen, service or DAO decides whether something is blocked, loosening or valid, move that decision into the domain.
- The domain receives what it can't know by itself as parameters or interfaces: the current time, the DND state, stored data (`docs/adr/0003`).
- Wiring (which implementation goes behind which interface) happens in one place at the app's edge, not scattered through the code.
- Name things with the vocabulary of `CONTEXT.md`, in English, as listed there.
- Don't add a layer or an abstraction that has nothing in it yet: no pass-through use cases, no interface with a single implementation unless the domain needs it to stay free of Android. Add it when a real need appears.

## No workarounds

Fix the cause, don't hide the symptom, and don't write a justification for a workaround.

- Not allowed as a way to make something pass: `@Suppress`, lint baselines or disabled checks, `@Ignore`d or deleted tests, weakened assertions, empty or swallowing `catch` blocks (`RNF-08`), sleeps or retries to dodge a timing problem, `!!` or casts to silence the type system, copying code to avoid understanding it.
- If the cause is outside this repo (an Android, Chrome or library bug) or fixing it properly is out of the ticket's scope, stop and tell the user: what fails, why, and the options. Don't decide on a workaround alone. If the user accepts one, it gets a comment linking the issue that tracks its removal.

## Recurring problems become lint rules

When the same mistake shows up again (in a code review, in the build, or as something an agent keeps getting wrong), turn it into an automated check instead of only writing it down:

1. Prefer a check the build already runs, so it fails there:
   - **Android Lint** (`./gradlew lint`) for anything Android-specific: manifest, resources, API usage, the `app` module. Custom checks live in their own lint module.
   - A Kotlin static analysis tool such as **detekt**, with custom rules, for Kotlin code in any module, including architecture rules (e.g. "nothing in `rules` imports `android.*`").
2. If a tool isn't set up yet, propose it as a ticket instead of adding it in the middle of unrelated work.
3. If the problem can't be expressed as a rule, add it to this file, in the section it belongs to.

## Logging

The app's own log is `DiagnosticLog` (`DiagnosticLog.current`), and it is the single place to look when something fails.

- Every `catch` in the `app` module logs the exception with its component (`DiagnosticLog.current.error(LogComponent.X, "what failed", e)`), as `RNF-08` requires. The only exception is `DiagnosticLog` itself, which has no other log and reports its own failures to logcat only.
- The log doesn't filter messages: whoever logs must never pass private data (`RF-64`). Never log:
  - the content of notifications (title, text, extras);
  - the text of a `Reason`;
  - web domains that aren't a `Target` of some rule (not even in verbose mode).
