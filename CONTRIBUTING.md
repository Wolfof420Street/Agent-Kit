# Contributing to agentkit-kotlin

Thank you for your interest in contributing! This document covers the workflow, conventions, and expectations for contributors.

## Getting Started

1. Fork the repository on GitHub
2. Clone your fork: `git clone https://github.com/wolf/agentkit-kotlin.git`
3. Create a feature branch: `git checkout -b feat/your-feature-name`
4. Make your changes following the conventions below
5. Run the full test suite: `./gradlew build`
6. Commit and push to your fork
7. Open a Pull Request against the `main` branch

## Branching Model

- `main` is the default branch and always represents the latest development state
- Feature branches: `feat/description`
- Bug fix branches: `fix/description`
- Documentation branches: `docs/description`
- Release branches: `release/vX.Y.Z` (created by maintainers)

## Commit Conventions

We follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/):

```
<type>(<scope>): <description>

[optional body]

[optional footer(s)]
```

Types:
- `feat`: New feature
- `fix`: Bug fix
- `docs`: Documentation only
- `style`: Code style changes (formatting, no logic change)
- `refactor`: Code refactoring (no feature or bug change)
- `test`: Adding or updating tests
- `chore`: Build, CI, or tooling changes

Examples:
```
feat(cdp-client): add Solana account creation endpoint
fix(core): handle unknown network ID in Networks.fromId
docs: add wallet provider comparison table
test(actions-wallet): add WireMock stub for transfer retry
```

## Pull Request Process

1. Ensure your branch is up to date with `main` (rebase, not merge)
2. All tests must pass: `./gradlew test`
3. Coverage must be >= 80%: `./gradlew jacocoTestCoverageVerification`
4. Linting must pass: `./gradlew ktlintCheck detekt`
5. Update `CHANGELOG.md` in the `[Unreleased]` section with your change
6. Request review from at least one maintainer
7. Squash-merge will be used — write a meaningful PR title following conventional commits

### PR Checklist

- [ ] Tests added/updated and passing
- [ ] KtLint and Detekt clean
- [ ] JaCoCo coverage >= 80%
- [ ] CHANGELOG.md updated
- [ ] KDoc added for all public APIs
- [ ] No hardcoded secrets or API keys

## Running Tests

```bash
# Run all tests
./gradlew test

# Run tests for a specific module
./gradlew :agentkit-cdp-client:test

# Run a single test class
./gradlew :agentkit-cdp-client:test --tests "CdpJwtSignerTest"

# Run tests with coverage report
./gradlew jacocoTestReport

# Verify coverage threshold
./gradlew jacocoTestCoverageVerification
```

## Code Style

- We use **KtLint** for formatting and **Detekt** for static analysis
- Run `./gradlew ktlintFormat` to auto-format
- No `@Suppress` or `@SuppressWarnings` without a documented justification comment

## Development Setup

Requirements:
- JDK 17 or 21 (Temurin recommended)
- Gradle 8.x (wrapper included)

```bash
# Verify setup
./gradlew --version

# Build everything
./gradlew build

# Format code
./gradlew ktlintFormat
```

## Versioning

We follow [Semantic Versioning](https://semver.org/spec/v2.0.0.html) strictly.

- During `0.x.y` incubation, breaking changes are allowed in minor bumps
- Every breaking change must be documented in `CHANGELOG.md`
- Stable API is `1.0.0` once the surface is frozen
- Use annotated Git tags for releases, for example:
  `git tag -a v0.1.0 -m "initial release"`
- The publish workflow should trigger only on tag pushes matching `v*`

## Adding Dependencies

New dependencies must be:
1. Apache 2.0, MIT, or BSD licensed
2. Added to `gradle/libs.versions.toml` (version catalog)
3. Justified in the PR description

## Getting Help

- Open a [GitHub Discussion](https://github.com/wolf/agentkit-kotlin/discussions)
- Open an [Issue](https://github.com/wolf/agentkit-kotlin/issues) for bugs or feature requests

## Maven Central Publishing

The publish workflow uses the GitHub Environment `maven-central`.

Required secrets and environment configuration should include:

- Maven Central deployment credentials
- GPG signing material for artifact signing
- Any repository token needed by the publish plugin or release workflow

Document new publish prerequisites in pull requests that change release automation.
