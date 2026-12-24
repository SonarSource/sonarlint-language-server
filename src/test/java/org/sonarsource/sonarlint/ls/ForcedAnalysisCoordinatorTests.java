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
package org.sonarsource.sonarlint.ls;

import java.net.URI;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.eclipse.lsp4j.WorkspaceFolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.ServerMode;
import org.sonarsource.sonarlint.ls.backend.BackendService;
import org.sonarsource.sonarlint.ls.backend.BackendServiceFacade;
import org.sonarsource.sonarlint.ls.connected.ProjectBindingManager;
import org.sonarsource.sonarlint.ls.file.OpenFilesCache;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderWrapper;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFoldersManager;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;
import org.sonarsource.sonarlint.ls.notebooks.NotebookDiagnosticPublisher;
import org.sonarsource.sonarlint.ls.notebooks.OpenNotebooksCache;
import org.sonarsource.sonarlint.ls.scopes.ConfigurationScopeManager;
import org.sonarsource.sonarlint.ls.settings.SettingsManager;
import org.sonarsource.sonarlint.ls.settings.WorkspaceFolderSettings;
import org.sonarsource.sonarlint.ls.settings.WorkspaceSettings;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ForcedAnalysisCoordinatorTests {

  private final SonarLintExtendedLanguageClient client = mock(SonarLintExtendedLanguageClient.class);
  private ForcedAnalysisCoordinator underTest;
  private OpenFilesCache openFilesCache;
  private LanguageClientLogger lsLogOutput;
  private final BackendServiceFacade backendServiceFacade = mock(BackendServiceFacade.class);
  private final BackendService backendService = mock(BackendService.class);
  private final WorkspaceFoldersManager workspaceFoldersManager = mock(WorkspaceFoldersManager.class);
  private final ConfigurationScopeManager scopeManager = mock(ConfigurationScopeManager.class);
  private final SettingsManager settingsManager = mock(SettingsManager.class);
  URI workspaceFolderUri = URI.create("file:///my/workspace/folder");

  @BeforeEach
  void init() {
    lsLogOutput = mock(LanguageClientLogger.class);
    when(client.filterOutExcludedFiles(any()))
      .thenReturn(CompletableFuture.completedFuture(
        new SonarLintExtendedLanguageClient.FileUrisResult(List.of("file://Foo1.java", "file://Foo2.java"))));
    openFilesCache = new OpenFilesCache(lsLogOutput);
    OpenNotebooksCache openNotebooksCache = new OpenNotebooksCache(lsLogOutput, mock(NotebookDiagnosticPublisher.class));
    underTest = new ForcedAnalysisCoordinator(workspaceFoldersManager, scopeManager, mock(ProjectBindingManager.class), openFilesCache,
      openNotebooksCache, client, backendServiceFacade, settingsManager);
    when(backendServiceFacade.getBackendService()).thenReturn(backendService);
    when(workspaceFoldersManager.findFolderForFile(any())).thenReturn(Optional.of(new WorkspaceFolderWrapper(workspaceFolderUri,
      new WorkspaceFolder("file:///my/workspace/folder", "folder"), lsLogOutput)));
    when(scopeManager.resolveConfigScopeId(any())).thenReturn(workspaceFolderUri.toString());

  }

  @Test
  void should_reanalyze_files_reencoded_by_the_editor_after_filtering() {
    enableAutomaticAnalysis();
    var file = URI.create("file:///C:/src/@slot/Foo.java");
    var editorUri = "file:///C:/src/%40slot/Foo.java";
    openFilesCache.didOpen(file, editorUri, "java", "class Foo {}", 1);
    when(client.filterOutExcludedFiles(any())).thenReturn(CompletableFuture.completedFuture(
      new SonarLintExtendedLanguageClient.FileUrisResult(List.of(editorUri))));

    underTest.didClasspathUpdate();

    verify(client).filterOutExcludedFiles(argThat(params -> params.getFileUris().equals(List.of(editorUri))));
    verify(backendService).analyzeFilesList(workspaceFolderUri.toString(), List.of(file));
  }

  @Test
  void shouldScheduleAnalysisOfAllOpenJavaFilesWithoutIssueRefreshOnClasspathChange() {
    when(settingsManager.getCurrentSettings())
      .thenReturn(new WorkspaceSettings(true, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(), Collections.emptyMap(),
        false, "", true, true, "", false));
    URI file1Uri = URI.create("file://Foo1.java");
    openFilesCache.didOpen(file1Uri, file1Uri.toString(), "java", "class Foo1 {}", 1);
    URI file2Uri = URI.create("file://Foo2.java");
    openFilesCache.didOpen(file2Uri, file2Uri.toString(), "java", "class Foo2 {}", 1);
    URI file3Uri = URI.create("file://Foo.js");
    openFilesCache.didOpen(file3Uri, file3Uri.toString(), "javascript", "alert();", 1);

    underTest.didClasspathUpdate();

    verify(backendService).analyzeFilesList(workspaceFolderUri.toString(), List.of(file1Uri, file2Uri));
  }

  @Test
  void shouldScheduleAnalysisOfAllOpenJavaFilesWithoutIssueRefreshOnJavaServerModeChangeToStandard() {
    when(settingsManager.getCurrentSettings())
      .thenReturn(new WorkspaceSettings(true, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(), Collections.emptyMap(),
        false, "", true, true, "", false));
    URI file1Uri = URI.create("file://Foo1.java");
    openFilesCache.didOpen(file1Uri, file1Uri.toString(), "java", "class Foo1 {}", 1);
    URI file2Uri = URI.create("file://Foo2.java");
    openFilesCache.didOpen(file2Uri, file2Uri.toString(), "java", "class Foo2 {}", 1);
    URI file3Uri = URI.create("file://Foo.js");
    openFilesCache.didOpen(file3Uri, file3Uri.toString(), "javascript", "alert();", 1);

    underTest.didServerModeChange(ServerMode.STANDARD);

    verify(backendService).analyzeFilesList(workspaceFolderUri.toString(), List.of(file1Uri, file2Uri));
  }

  @Test
  void shouldNotScheduleAnalysisOnJavaServerModeChangeOutToStandard() {
    openFilesCache.didOpen(URI.create("file://Foo1.java"), "file://Foo1.java", "java", "class Foo1 {}", 1);
    openFilesCache.didOpen(URI.create("file://Foo2.java"), "file://Foo2.java", "java", "class Foo2 {}", 1);
    openFilesCache.didOpen(URI.create("file://Foo.js"), "file://Foo.js", "javascript", "alert();", 1);

    underTest.didServerModeChange(ServerMode.LIGHTWEIGHT);

    verify(backendService, times(0)).analyzeFilesList(any(), any());
  }

  @Test
  void shouldNotLaunchAnalysisIfAutomaticAnalysisIsDisabled() {
    when(settingsManager.getCurrentSettings())
      .thenReturn(new WorkspaceSettings(false, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(), Collections.emptyMap(),
        false, "", true, false, "", false));
    URI file1Uri = URI.create("file://Foo1.java");
    openFilesCache.didOpen(file1Uri, file1Uri.toString(), "java", "class Foo1 {}", 1);
    URI file2Uri = URI.create("file://Foo2.java");
    openFilesCache.didOpen(file2Uri, file2Uri.toString(), "java", "class Foo2 {}", 1);
    URI file3Uri = URI.create("file://Foo.js");
    openFilesCache.didOpen(file3Uri, file3Uri.toString(), "javascript", "alert();", 1);

    underTest.didClasspathUpdate();
    underTest.didServerModeChange(ServerMode.STANDARD);
    underTest.analyzeAllUnboundOpenFiles();

    verify(backendService, times(0)).analyzeFilesList(any(), any());
  }

  @Test
  void aChangeOfThePathToCompileCommandsUpdatesTheScopesOfTheFolderBeforeAnalyzingItsCAndCppFiles() {
    enableAutomaticAnalysis();
    var cFile = URI.create("file://Foo1.java");
    openFilesCache.didOpen(cFile, cFile.toString(), "c", "int main() { return 0; }", 1);
    openFilesCache.didOpen(URI.create("file://Foo2.java"), "file://Foo2.java", "java", "class Foo2 {}", 1);
    var folder = workspaceFoldersManager.findFolderForFile(cFile).orElseThrow();
    var scopesUpdated = new CompletableFuture<Boolean>();
    when(scopeManager.update(folder)).thenReturn(scopesUpdated);

    underTest.onChange(folder, folderSettings(null), folderSettings("/build/compile_commands.json"));

    verify(backendService, never()).analyzeFilesList(any(), any());
    scopesUpdated.complete(false);
    verify(backendService).analyzeFilesList(workspaceFolderUri.toString(), List.of(cFile));
  }

  @Test
  void theCAndCppFilesAreStillAnalyzedWhenTheUpdateOfTheScopesFails() {
    enableAutomaticAnalysis();
    var cFile = URI.create("file://Foo1.java");
    openFilesCache.didOpen(cFile, cFile.toString(), "c", "int main() { return 0; }", 1);
    var folder = workspaceFoldersManager.findFolderForFile(cFile).orElseThrow();
    when(scopeManager.update(folder)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("backend down")));

    underTest.onChange(folder, folderSettings(null), folderSettings("/build/compile_commands.json"));

    verify(backendService).analyzeFilesList(workspaceFolderUri.toString(), List.of(cFile));
  }

  @Test
  void nothingIsUpdatedNorAnalyzedWhenThePathToCompileCommandsDoesNotChange() {
    enableAutomaticAnalysis();
    var cFile = URI.create("file://Foo1.java");
    openFilesCache.didOpen(cFile, cFile.toString(), "c", "int main() { return 0; }", 1);
    var folder = workspaceFoldersManager.findFolderForFile(cFile).orElseThrow();

    underTest.onChange(folder, folderSettings("/build/compile_commands.json"), folderSettings("/build/compile_commands.json"));

    verify(scopeManager, never()).update(any());
    verify(backendService, never()).analyzeFilesList(any(), any());
  }

  @Test
  void noScopeIsUpdatedWhenThePathToCompileCommandsOfTheDefaultSettingsChanges() {
    enableAutomaticAnalysis();

    underTest.onChange(null, folderSettings(null), folderSettings("/build/compile_commands.json"));

    verify(scopeManager, never()).update(any());
  }

  private void enableAutomaticAnalysis() {
    when(settingsManager.getCurrentSettings())
      .thenReturn(new WorkspaceSettings(true, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(), Collections.emptyMap(),
        false, "", true, true, "", false));
  }

  private static WorkspaceFolderSettings folderSettings(String pathToCompileCommands) {
    return new WorkspaceFolderSettings(null, null, Collections.emptyMap(), null, pathToCompileCommands);
  }

}
