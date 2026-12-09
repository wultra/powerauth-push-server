# Copilot Instructions — powerauth-push-server

This file captures conventions used when working with GitHub Copilot in the
`powerauth-push-server` repository.

---

## Changelog

`CHANGELOG.md` lives at the **repo root**. Update it as part of every PR — before
creating the PR, not after merge.

### Format

Strictly follows [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/) and
[Semantic Versioning](https://semver.org/spec/v2.0.0.html):

```markdown
# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]
### Added
- New feature description [(#N)](https://github.com/wultra/powerauth-push-server/issues/N)

### Changed
- Changed behaviour description [(#N)](...)

### Fixed
- Bug fix description [(#N)](...)

## [1.2.3] - 2025-03-01
### Added
- ...

[unreleased]: https://github.com/wultra/powerauth-push-server/compare/1.2.3...HEAD
[1.2.3]: https://github.com/wultra/powerauth-push-server/compare/1.2.2...1.2.3
```

**Change type subsections** (use only those that apply):

- `Added` — new features
- `Changed` — changes in existing functionality
- `Deprecated` — soon-to-be removed features
- `Removed` — removed features
- `Fixed` — bug fixes
- `Security` — security vulnerability fixes

**Rules:**

- The header must mention both [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
  and [Semantic Versioning](https://semver.org/spec/v2.0.0.html).
- Always add new entries under the `## [Unreleased]` section at the top.
- On release: rename `## [Unreleased]` to `## [x.y.z] - YYYY-MM-DD` (ISO 8601 date), add
  a fresh empty `## [Unreleased]` above it, update the `[unreleased]` reference link, and
  add the new version's compare link at the bottom.
- Versions and sections must be linkable via reference-style links at the bottom of the
  file.
- Each entry: `- <Description starting with a verb> [(#N)](url)` — link to the **issue**,
  not the PR.
- Descriptions should be human-readable, not raw commit messages (e.g. "Fixed NPE when
  application list is empty" not "fix #811: add missing import").
- Skip the Changelog update only for changes with no user-visible impact (e.g. pure
  CI/tooling or internal test-only changes).

---

## Migration guides

Besides the changelog, update the migration guide for the **next unreleased** version whenever a
change requires or benefits from operator awareness on upgrade. The version `X.Y.Z` matches the
`<version>` in the root `pom.xml` without `-SNAPSHOT`; the guide is `docs/PowerAuth-Push-Server-X.Y.Z.md`
and the index is `docs/Migration-Instructions.md`.

Update it for:
- new, changed, removed, or renamed configuration properties and environment variables
  (even optional ones with a safe default)
- Liquibase / manual SQL database changes
- changed API behavior, error codes, callback payloads, or formats
- any other breaking or behavior change relevant to upgrading

Rules:
- If the file for the target version doesn't exist yet, create it (title `# Migration from A.B.x to X.Y.Z`,
  sections such as `## Database Changes`, then one section per change; see existing guides) and add it
  at the top of the version list in `docs/Migration-Instructions.md`.
- Mark breaking changes with a `<!-- begin box warning -->` ... `<!-- end -->` block.
- Document a new property in `docs/Configuration-Properties.md` too, including its environment variable.
- Skip for internal-only changes and bug fixes that need no operator action.
