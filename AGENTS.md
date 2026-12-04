# Engineering and Agent Instructions

## Product integrity
- Treat UAPP as the sole functional benchmark requested by the product owner.
- Build an original application. Do not fork, port, decompile, copy, or reuse proprietary source code, branding, artwork, or assets.
- Do not introduce other music-player projects as dependencies, templates, or product references.
- Do not claim feature parity until behavior is implemented and tested.

## Evidence over assumptions
- Distinguish documented Android APIs, measured device behavior, implementation behavior, and hypotheses.
- Use authoritative Android, USB, and audio documentation for technical decisions.
- Do not assume a USB device's UAC version, endpoint topology, supported rates, formats, clocking, or DSD support.
- Do not call output bit-perfect because a setting is enabled or a reported sample rate matches.
- Report source encoding, decoder output, DSP state, selected backend, negotiated USB format, and verification confidence separately.
- Never silently fall back, resample, or convert. Disclose route changes and reasons.
- Mark unknown or unverified capabilities as unknown or unverified.

## Engineering quality
- Prefer small, reviewable changes with tests.
- Keep the audio engine independent from UI state and Android presentation code.
- Keep platform-specific USB code behind a narrow interface.
- Define error handling, cancellation, resource ownership, and disconnect behavior.
- Check dependency maintenance, license, Android compatibility, and necessity.
- Keep secrets, signing keys, credentials, private files, and private audio out of the repository.
- Do not add undisclosed analytics or telemetry.

## Required completion report
For every implementation task, report:
1. Files changed.
2. Behavior implemented.
3. Tests actually run and results.
4. Tests not run and why.
5. Known limitations and unresolved risks.
6. Exact manual steps required on the target phone.

Never claim a build, test, USB transfer, or hardware check passed unless it was actually run and evidence is available.

## GSD-style workflow
1. Establish context and requirements.
2. Research unknowns and constraints.
3. Write an implementation plan with observable acceptance criteria.
4. Implement one bounded phase.
5. Verify and review.
6. Update project state and next actions.

## Ralph-style iteration
- Re-read project state at the start of each iteration.
- Select one unfinished, dependency-ready task.
- Implement only that task.
- Run relevant checks.
- Review the diff for regressions and unsupported claims.
- Record evidence and remaining work.
- Stop when criteria are met, an owner decision is required, or the iteration limit is reached.

Do not create an unbounded autonomous loop. Every loop needs a task, stop condition, and verification requirement.