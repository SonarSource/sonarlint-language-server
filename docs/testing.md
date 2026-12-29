---
title: Testing
description: Which test level to choose, which harness to use, what to fake and how to run one test.
---

# Testing

Tests live under `src/test/java/`. Paths below are relative to `src/test/java/org/sonarsource/sonarlint/ls/` unless they start
with `src/`. Test through the public entry point, which for this repository is the LSP protocol, not internal collaborators.

## Choose a test level

1. **Integration test (default).** Use it for any behavior a client can observe: diagnostics, commands, notifications,
   settings changes, connected mode, notebooks. It lives in `integrationtests/`.
2. **Unit test**, only when an integration test is a poor fit:
   - pure logic with many input variants, such as parsing, URI or text range handling (`util/URIUtilsTest.java`);
   - the JSON-RPC wire format of a custom message (`AiAuthenticationProtocolTests.java`);
   - Git logic against a prepared repository (`util/GitUtilsTests.java`);
   - an error path or race that cannot be triggered through LSP.

This repository has no E2E tests.

## Integration harness

Extend `integrationtests/AbstractLanguageServerIntegrationTests`. It starts `ServerMain` with the analyzers in `target/plugins`
and connects to it over a socket. Call the server through `lsProxy` and assert on what `client` (a `FakeLanguageClient`)
received.

- Each test class starts its own server: add a test to an existing class when its `initialize(...)` options fit.
- Call `initialize(...)` from `@BeforeAll`. Set per-test settings in `setupGlobalSettings` and `setUpFolderSettings`.
- Wait with `awaitUntilAsserted`, `waitForLogToContain` or `awaitLatch`, not with `Thread.sleep`.
- Create directories with `makeInstanceTempDir` or `makeStaticTempDir`: `@TempDir` has issues on Windows, and CI runs the
  tests on Linux and Windows.
- Test analyzers are declared in the `copy-test-plugins` execution of `pom.xml`.

## Fake the outside world, run the rest for real

Run for real: the language server, the SonarLint Core backend, the analyzers, the file system and Git.

| Outside dependency | Use |
|---|---|
| IDE (LSP client) | `FakeLanguageClient`, nested in the harness. It holds settings, `javaConfigs`, diagnostics and logs |
| SonarQube Server or Cloud | `src/test/java/testutils/MockWebServerExtension.java`, as in `integrationtests/ConnectedModeIntegrationTests.java` |
| Binaries download site | `integrationtests/FakeBinariesServer.java`, started by the harness |
| Failing analyzer download | a local HTTP server, as in `integrationtests/RetryLanguageDownloadIntegrationTests.java` |
| C and C++ compiler | the scripts in `src/test/assets/cfamily/` |
| Git repository | zipped repositories in `src/test/resources/test-repos/`, unpacked with `src/test/java/testutils/JavaUnzip.java` |

- `MockWebServerExtension` forgets its responses after each test, so register them per test. A request without a response,
  query string included, gets a 404.
- `FakeBinariesServer` serves only what the build downloads into `target/ondemand`; it redirects other requests to the real
  site, so some tests need network access.

## Unit test helpers

- `src/test/java/testutils/SonarLintLogTester.java` provides a logger and records what is logged.
- `src/test/java/testutils/ImmediateExecutorService.java` runs submitted tasks on the calling thread.
- `SystemStubsExtension` sets system properties for one test (`backend/BackendServiceFacadeTests.java`).
- Mockito is available for the boundary of the class under test, such as `SonarLintExtendedLanguageClient` or the
  SonarLint Core RPC services.

## Avoid

- Mocking internal classes such as `ProjectBindingManager` or `SettingsManager` to test behavior that an integration test can
  observe. Some existing unit tests do; do not copy that pattern.
- A unit test that only checks that one internal class calls another.
- Real SonarQube servers or accounts.

## Run

```bash
mvn test -Dtest=LanguageServerIntegrationTests#analyzeSimpleJsFileOnOpen   # one integration test
mvn test -Dtest=UtilsTests                                                 # one test class
```

Keep the Maven `test` goal or a later one: it downloads the test analyzers before running tests.
