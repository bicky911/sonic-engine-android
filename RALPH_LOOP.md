# Bounded Ralph-Style Execution Loop

This file defines a repeatable work pattern. It does not install or run a background agent.

## Inputs for every loop
- One specific task.
- Measurable completion condition.
- Relevant project state and dependencies.
- Maximum iteration count or explicit stop condition.
- Verification command or manual evidence requirement.

## Loop
1. Read README.md, AGENTS.md, relevant requirements, roadmap, and current state.
2. Select the highest-priority unfinished task whose dependencies are met.
3. State intended change and acceptance criteria.
4. Inspect relevant code and authoritative documentation before editing.
5. Implement the smallest coherent change.
6. Run focused tests, static checks, and build checks available.
7. Review diff for regressions, unnecessary dependencies, security issues, licensing risks, and unsupported claims.
8. Update roadmap/state and record actual test evidence.
9. Commit a coherent result when repository access and task scope permit.

## Stop conditions
Stop and report when criteria are met; a required decision/hardware observation is unavailable; a test fails and cannot responsibly be resolved; iteration limit is reached; next step requires paid access, credentials, or unapproved service; or a change risks overstating audio fidelity or bypassing platform/security constraints.

## Required iteration report
- Task and acceptance criteria.
- Files changed.
- Tests run and exact outcomes.
- Tests not run and reasons.
- Evidence links/log references.
- Remaining risks and next task.

Never loop indefinitely. Never claim unattended progress between user turns unless an actual automation has been configured and verified.