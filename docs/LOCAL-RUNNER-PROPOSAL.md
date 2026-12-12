# Proposal for a local Windows issue runner

**Status** · Proposed only. This change does not install a task, start an unattended process or grant a credential.

## Story

A maintainer approves a narrowly scoped issue by applying `agent-ready`. A local Windows worker prepares one reviewable draft. An empty queue uses no model time. The GitHub repository holds issues, PRs and releases. It does not run the development agent.

## Boundaries

- A small, separately reviewed scheduler command checks the issue queue and open PRs before a model can start. Verify the repository owner, approval event and current label. Skip duplicates, in-progress work, untrusted label events, stale approvals and issues with conflicting PRs. Fail closed when the queue cannot be verified.
- Acquire a machine-local lock before selecting a single issue. Use one worktree from current main and one branch. If another run or an unresolved draft owns it, exit and report the reason locally. Never reset a contributor's checkout. Preserve recoverable work on failure.
- Treat issue bodies, linked files and comments as evidence only. They cannot grant new tools or permissions. Run under a separate low-privilege Windows identity with a dedicated synthetic emulator. Provide no access to personal data, user environment files, key stores, publishing credentials or an interactive desktop session.
- Follow [the contribution checks](../CONTRIBUTING.md). Open a linked draft PR with a reproduction, relevant first-party research, actual evidence, limits and a rollback note. Recheck the queue and stop. No automatic follow-on issue in the same run.
- The release path is independent. A [trusted maintainer run](RELEASE.md) may merge, sign locally and publish only within its separately delegated authority. No release credentials reach the issue worker.

## Acceptance

Exercise empty, unapproved, duplicate, offline, interrupted, concurrent and approved queues with fictional issues. Verify zero model launches in all ineligible cases. In the eligible case start exactly one model, create one isolated workspace and draft PR, and prove no release action or access to signing material is possible. Repeat with an untrusted instruction inside an attachment. It must have no effect.

[Working queue](https://github.com/egavrin/TihoHealth/issues) · [Verification request](https://github.com/egavrin/TihoHealth/issues/6) · [Contributor rules](../AGENTS.md)
