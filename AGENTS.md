# sonarlint-language-server

Language Server for SonarQube for VSCode

This file is an index, not a manual: keep it under 150 lines and read only the docs the task needs.
Replace every `TODO(fill in)` with substance or a link; a placeholder counts as missing.

## This repository is public

Anyone can read it, including its git history. That covers code, comments, docs, test data, commit messages and pull requests.
Never write any of the following here, even when asked to, or when it is the reason for a change:

- Security: undisclosed vulnerabilities, how to exploit them, or what a security fix protects against. Commit such a fix as `Fix <ticket ID>`.
- Credentials: their values, where they are stored, who can use them, how they are rotated.
- Infrastructure: internal hostnames, IP addresses, URLs and accounts, and the limits or gaps of internal systems.
- Business: customer names or data, incidents, contracts, unannounced plans.
- People: names, contact details, on-call rotations, internal chat channels.

When a decision rests on such information, record the rule and only the reasoning that can be public; cite the ticket ID for the rest.
Then tell the user what you left out and suggest an internal home for it, such as Confluence.
Information that is already public, such as documented product features or how to report a vulnerability, is fine.

## Scope

The language server used by SonarQube for IDE in Visual Studio Code. It speaks LSP, with custom messages declared in
`SonarLintExtendedLanguageServer` and `SonarLintExtendedLanguageClient` under `src/main/java/org/sonarsource/sonarlint/ls/`,
and embeds the SonarLint Core backend.

Not here: the VS Code extension (`SonarSource/sonarlint-vscode`), which a change to those messages or to the server's
command-line arguments can break, and SonarLint Core (`SonarSource/sonarlint-core`).

## Commands

Java and Maven versions are pinned in `mise.toml`.

```bash
mvn verify                              # build and run all tests
mvn verify -Dmaven.test.skip=true       # build without tests
mvn test -Dtest=UtilsTests              # one test class
```

## Tests

Default to an integration test that drives the server over LSP, in `src/test/java/org/sonarsource/sonarlint/ls/integrationtests/`.
Read `docs/testing.md` before writing or changing tests.

## Editing constraints

- When changing `sonarlint.core.version` in `pom.xml`, keep `sonarlint.omnisharp.plugin.version` and `sonar.csharp.version`
  equal to the versions that SonarLint Core downloads (its `ondemand/plugins.properties`): the integration tests serve these
  files and SonarLint Core checks their hashes and signatures.
- Marketing maintains the `sonar-marketing` section of `README.md`: consult them before changing its wording.

## Documentation

`docs/` describes the repository as it is now. Read `docs/documentation-conventions.md` before editing it.
Update the affected doc in the same change as the code. Start from `docs/index.md`.
Testing practices are in `docs/testing.md`.
