/*
 * SonarLint Language Server
 * Copyright (C) SonarSource Sàrl
 * mailto:info AT sonarsource DOT com
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package org.sonarsource.sonarlint.ls.settings;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.eclipse.lsp4j.WorkspaceFolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.backend.BackendService;
import org.sonarsource.sonarlint.ls.backend.BackendServiceFacade;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderWrapper;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFoldersManager;
import testutils.ImmediateExecutorService;
import testutils.SonarLintLogTester;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SettingsManagerInitializationTests {

  private static final String SERVER_URL = "https://sq.example.org";
  private static final Map<String, Object> INVALID_FOLDER_SETTINGS = Map.of("disableTelemetry", true, "pathToCompileCommands", 123);
  private static final Map<String, Object> VALID_SETTINGS = Map.of("disableTelemetry", true, "pathToCompileCommands", "compile_commands.json");
  private static final Map<String, Object> CONNECTED_WORKSPACE_SETTINGS = Map.of("pathToCompileCommands", "compile_commands.json",
    "connectedMode", Map.of("connections", Map.of("sonarqube", List.of(Map.of("connectionId", "sq", "serverUrl", SERVER_URL)))));

  @RegisterExtension
  final SonarLintLogTester logTester = new SonarLintLogTester();

  private final SonarLintExtendedLanguageClient client = mock(SonarLintExtendedLanguageClient.class);
  private final WorkspaceFoldersManager foldersManager = mock(WorkspaceFoldersManager.class);

  @ParameterizedTest
  @MethodSource("invalidSettings")
  void shouldNotifyWorkspaceListenerOnRecoveryAfterInitialFailure(Map<String, Object> invalidSettings) {
    var underTest = newSettingsManager(new ImmediateExecutorService(), Duration.ofMillis(10));
    var listener = mock(WorkspaceSettingsChangeListener.class);
    underTest.addListener(listener);

    reload(underTest, invalidSettings);

    verify(client).settingsApplied();
    verifyNoInteractions(listener);
    assertThatIllegalStateException().isThrownBy(underTest::getCurrentSettings).withMessage("Unable to initialize settings");
    assertThat(underTest.getCurrentDefaultFolderSettings()).isNull();

    reload(underTest, VALID_SETTINGS);

    var settings = underTest.getCurrentSettings();
    assertThat(settings.isDisableTelemetry()).isTrue();
    assertThat(underTest.getCurrentDefaultFolderSettings().getPathToCompileCommands()).isEqualTo("compile_commands.json");
    verify(listener).onChange(null, settings);
    verify(client, times(2)).settingsApplied();
  }

  private static Stream<Map<String, Object>> invalidSettings() {
    return Stream.of(Map.of("disableTelemetry", "invalid"), INVALID_FOLDER_SETTINGS);
  }

  @Test
  void shouldTimeOutWhileFirstConfigurationHasNotCompleted() {
    var underTest = newSettingsManager(new ImmediateExecutorService(), Duration.ZERO);

    assertThatIllegalStateException().isThrownBy(underTest::getCurrentSettings).withMessage("Unable to get settings in time");
    assertThatIllegalStateException().isThrownBy(underTest::getCurrentDefaultFolderSettings).withMessage("Unable to get settings in time");
  }

  @Test
  void shouldKeepBothSettingsAndNotifyListenersOnRecoveryAfterFailedReload() {
    var underTest = newSettingsManager(new ImmediateExecutorService(), Duration.ofMillis(10));
    reload(underTest, Map.of("pathToCompileCommands", "original.json"));
    var previousWorkspaceSettings = underTest.getCurrentSettings();
    var previousFolderSettings = underTest.getCurrentDefaultFolderSettings();
    var workspaceListener = mock(WorkspaceSettingsChangeListener.class);
    var folderListener = mock(WorkspaceFolderSettingsChangeListener.class);
    underTest.addListener(workspaceListener);
    underTest.addListener(folderListener);

    reload(underTest, INVALID_FOLDER_SETTINGS);

    assertThat(underTest.getCurrentSettings()).isSameAs(previousWorkspaceSettings);
    assertThat(underTest.getCurrentDefaultFolderSettings()).isSameAs(previousFolderSettings);
    verifyNoInteractions(workspaceListener, folderListener);

    reload(underTest, VALID_SETTINGS);

    var newWorkspaceSettings = underTest.getCurrentSettings();
    var newFolderSettings = underTest.getCurrentDefaultFolderSettings();
    assertThat(newWorkspaceSettings.isDisableTelemetry()).isTrue();
    assertThat(newFolderSettings.getPathToCompileCommands()).isEqualTo("compile_commands.json");
    verify(workspaceListener).onChange(previousWorkspaceSettings, newWorkspaceSettings);
    verify(folderListener).onChange(null, previousFolderSettings, newFolderSettings);
  }

  @Test
  void shouldReleaseWaitingReadersAfterInitialFailure() throws Exception {
    var executor = Executors.newFixedThreadPool(3);
    try {
      var underTest = newSettingsManager(executor, Duration.ofSeconds(30));
      mockConfiguration(underTest, null, INVALID_FOLDER_SETTINGS);
      var readersStarted = new CountDownLatch(2);
      var workspaceSettingsReader = executor.submit(() -> {
        readersStarted.countDown();
        return underTest.getCurrentSettings();
      });
      var defaultFolderSettingsReader = executor.submit(() -> {
        readersStarted.countDown();
        return underTest.getCurrentDefaultFolderSettings();
      });
      assertThat(readersStarted.await(5, SECONDS)).isTrue();
      assertThat(workspaceSettingsReader.isDone()).isFalse();
      assertThat(defaultFolderSettingsReader.isDone()).isFalse();

      underTest.didChangeConfiguration();

      assertThatThrownBy(() -> workspaceSettingsReader.get(5, SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(IllegalStateException.class)
        .hasRootCauseMessage("Unable to initialize settings");
      assertThat(defaultFolderSettingsReader.get(5, SECONDS)).isNull();
    } finally {
      executor.shutdownNow();
      executor.awaitTermination(5, SECONDS);
    }
  }

  @Test
  void shouldReleaseWaitingFolderSettingsReadersOnSuccessfulInitialization() throws Exception {
    var executor = Executors.newFixedThreadPool(3);
    try {
      var underTest = newSettingsManager(executor, Duration.ofSeconds(10));
      var folder = createFolderWithProjectBinding(underTest);
      mockConfiguration(underTest, null, CONNECTED_WORKSPACE_SETTINGS);
      var waitingForSettings = new CountDownLatch(2);
      doAnswer(invocation -> {
        waitingForSettings.countDown();
        return invocation.callRealMethod();
      }).when(underTest).getCurrentSettings();
      doAnswer(invocation -> {
        waitingForSettings.countDown();
        return invocation.callRealMethod();
      }).when(underTest).getCurrentDefaultFolderSettings();

      underTest.added(folder);
      var defaultSettingsReader = executor.submit(underTest::getCurrentDefaultFolderSettings);
      assertThat(waitingForSettings.await(5, SECONDS)).isTrue();
      assertThat(folder.getRawSettings()).isNull();
      assertThat(defaultSettingsReader.isDone()).isFalse();

      underTest.didChangeConfiguration();
      assertThat(defaultSettingsReader.get(5, SECONDS).getPathToCompileCommands()).isEqualTo("compile_commands.json");
      executor.shutdown();
      assertThat(executor.awaitTermination(5, SECONDS)).isTrue();

      assertThat(folder.getRawSettings()).isNotNull()
        .extracting(WorkspaceFolderSettings::getConnectionId, WorkspaceFolderSettings::getProjectKey)
        .containsExactly("sq", "bound-project");
      verify(client, times(2)).settingsApplied();
    } finally {
      executor.shutdownNow();
      executor.awaitTermination(5, SECONDS);
    }
  }

  @Test
  void shouldLoadSettingsForFolderAddedAfterInitialFailure() {
    var underTest = newSettingsManager(new ImmediateExecutorService(), Duration.ZERO);
    var folder = createFolderWithProjectBinding(underTest);
    reload(underTest, INVALID_FOLDER_SETTINGS);

    when(foldersManager.getAll()).thenReturn(List.of(folder));
    underTest.added(folder);
    assertThat(folder.getRawSettings()).isNull();

    reload(underTest, CONNECTED_WORKSPACE_SETTINGS);

    assertThat(folder.getRawSettings()).isNotNull()
      .extracting(WorkspaceFolderSettings::getConnectionId, WorkspaceFolderSettings::getProjectKey)
      .containsExactly("sq", "bound-project");
    verify(client, times(3)).settingsApplied();
  }

  private WorkspaceFolderWrapper createFolderWithProjectBinding(SettingsManager settingsManager) {
    var folderUri = URI.create("file:///folder");
    var folder = new WorkspaceFolderWrapper(folderUri, new WorkspaceFolder(folderUri.toString(), "folder"), logTester.getLogger());
    mockConfiguration(settingsManager, folderUri, Map.of("connectedMode", Map.of("project", Map.of("projectKey", "bound-project"))));
    when(client.getTokenForServer(SERVER_URL)).thenReturn(CompletableFuture.completedFuture("stored-token"));
    return folder;
  }

  private SettingsManager newSettingsManager(ExecutorService executor, Duration initTimeout) {
    var backendFacade = mock(BackendServiceFacade.class);
    var backendService = mock(BackendService.class);
    when(backendFacade.getBackendService()).thenReturn(backendService);
    return spy(new SettingsManager(client, foldersManager, executor, backendFacade, logTester.getLogger(), initTimeout));
  }

  private static void reload(SettingsManager settingsManager, Map<String, Object> configuration) {
    mockConfiguration(settingsManager, null, configuration);
    settingsManager.didChangeConfiguration();
  }

  private static void mockConfiguration(SettingsManager settingsManager, @Nullable URI uri, Map<String, Object> configuration) {
    doReturn(CompletableFuture.completedFuture(configuration)).when(settingsManager).requestSonarLintAndOmnisharpConfigurationAsync(uri);
  }
}
