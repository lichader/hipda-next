# TD-44: UI, persistence, parsing, and account state are tightly coupled

Category: Build, architecture, and product quality. Status: partly addressed; the rest deferred to v2.

**P3 · Maintenance.** ThreadDetailFragment has 1,601 lines, HiSettingsHelper 1,139, and MainFrameActivity 960. UI classes coordinate network jobs, static state, parsing outcomes, drafts, dialogs, and navigation. Multiple asynchronous mechanisms make result ownership difficult to track; several parsers mutate settings or launch notification work as side effects.

Source: [ThreadDetailFragment.java](../../hipda/src/main/java/com/lichader/hipdanext/ui/ThreadDetailFragment.java), [HiSettingsHelper.java](../../hipda/src/main/java/com/lichader/hipdanext/bean/HiSettingsHelper.java), [HiParserThreadList.java:21](../../hipda/src/main/java/com/lichader/hipdanext/utils/HiParserThreadList.java#L21).

**Improve:** Extract account/session, forum repository, parser, draft/outbox, and image responsibilities incrementally. Keep parsers pure and expose immutable state through lifecycle-aware models. **Verify:** Move one responsibility at a time behind behavior tests; preserve existing Java/XML flows.

**Update 2026-12-02 (re-check against `28f2dac7`):** the v1 layering ([plan](../architecture-layering-plan.md)) moved every forum page request and parser into the `:forum` module and put repositories and ViewModels between it and the screens. The parsers there are pure, and EventBus and the job queue are gone. Still open: `ThreadDetailFragment` (1,573 lines), `HiSettingsHelper` (1,082) and `MainFrameActivity` (985) are still large.

**Decision 2026-12-02:** the rest is deferred to v2. The remaining large classes are the View-based screens and the settings they read, which the Compose redesign (decision D1) replaces one screen at a time on the layers v1 built.

[Review context, evidence definitions, and priorities](README.md).
