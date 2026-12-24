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
package org.sonarsource.sonarlint.ls.folders;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.eclipse.lsp4j.FileChangeType;
import org.eclipse.lsp4j.FileEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.sonarsource.sonarlint.core.rpc.protocol.common.ClientFileDto;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient.GetJavaConfigResponse;
import org.sonarsource.sonarlint.ls.backend.BackendService;
import org.sonarsource.sonarlint.ls.backend.BackendServiceFacade;
import org.sonarsource.sonarlint.ls.file.FileTypeClassifier;
import org.sonarsource.sonarlint.ls.file.VersionedOpenFile;
import org.sonarsource.sonarlint.ls.java.JavaConfigCache;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;
import org.sonarsource.sonarlint.ls.scopes.ConfigurationScopeManager;
import org.sonarsource.sonarlint.ls.settings.SettingsManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ModuleEventsProcessorTest {
  ModuleEventsProcessor moduleEventsProcessor;
  WorkspaceFoldersManager workspaceFoldersManager = mock(WorkspaceFoldersManager.class);
  ConfigurationScopeManager scopeManager = mock(ConfigurationScopeManager.class);
  FileTypeClassifier fileTypeClassifier = mock(FileTypeClassifier.class);
  JavaConfigCache javaConfigCache = mock(JavaConfigCache.class);
  BackendServiceFacade backendServiceFacade = mock(BackendServiceFacade.class);
  SettingsManager settingsManager = mock(SettingsManager.class);

  @BeforeEach
  void setUp() {
    moduleEventsProcessor = new ModuleEventsProcessor(workspaceFoldersManager, scopeManager, fileTypeClassifier, javaConfigCache, backendServiceFacade, settingsManager);
  }

  @Test
  void should_get_client_file_dto_outside_workspace_folder() {
    var content = "print('Hello, World!')";
    var testFile1 = new VersionedOpenFile(URI.create("file:///tmp/test.py"), "python", 1, content);

    var clientFileDto = moduleEventsProcessor.getClientFileDto(testFile1);

    assertThat(clientFileDto).isNotNull();
    assertThat(clientFileDto.getDetectedLanguage()).isEqualTo(Language.PYTHON);
    assertThat(clientFileDto.getContent()).isEqualTo(content);
    assertThat(clientFileDto.getConfigScopeId()).isEqualTo(BackendService.ROOT_CONFIGURATION_SCOPE);
    assertThat(clientFileDto.getUri()).hasToString(testFile1.getUri().toString());
    assertThat(clientFileDto.getCharset()).isEqualTo(StandardCharsets.UTF_8.name());
  }

  @Test
  void should_register_a_java_test_outside_the_workspace_when_folder_settings_are_unavailable() {
    var backend = mock(BackendService.class);
    var classifier = new FileTypeClassifier(mock(LanguageClientLogger.class));
    var processor = new ModuleEventsProcessor(workspaceFoldersManager, scopeManager, classifier, javaConfigCache, backendServiceFacade, settingsManager);
    var file = new VersionedOpenFile(URI.create("file:///tmp/FooTest.java"), "java", 1, "class FooTest {}");
    var javaConfig = new GetJavaConfigResponse();
    javaConfig.setTest(true);
    when(javaConfigCache.getOrFetch(file.getUri())).thenReturn(Optional.of(javaConfig));
    when(settingsManager.getCurrentDefaultFolderSettings()).thenReturn(null);
    when(backendServiceFacade.getBackendService()).thenReturn(backend);

    processor.notifyBackendWithFileLanguageAndContent(file);

    ArgumentCaptor<List<ClientFileDto>> addedFiles = ArgumentCaptor.captor();
    verify(backend).updateFileSystem(addedFiles.capture(), eq(List.of()), eq(List.of()));
    assertThat(addedFiles.getValue()).singleElement().satisfies(dto -> {
      assertThat(dto.getConfigScopeId()).isEqualTo(BackendService.ROOT_CONFIGURATION_SCOPE);
      assertThat(dto.getUri()).isEqualTo(file.getUri());
      assertThat(dto.isTest()).isTrue();
    });
  }

  @Test
  void should_get_client_file_dto_inside_workspace_folder() {
    var content = "print('Hello, World!')";
    var fileUri = URI.create("file:///tmp/test.py");
    var mockFolder = mock(WorkspaceFolderWrapper.class);
    when(workspaceFoldersManager.findFolderForFile(fileUri)).thenReturn(Optional.of(mockFolder));
    when(scopeManager.resolveConfigScopeId(fileUri)).thenReturn("file:///tmp/");
    when(mockFolder.getRootPath()).thenReturn(Path.of(URI.create("file:///tmp/").getPath()));
    when(mockFolder.getUri()).thenReturn(URI.create("file:///tmp/"));
    when(mockFolder.getSettings()).thenReturn(null);
    var testFile1 = new VersionedOpenFile(fileUri, "python", 1, content);

    var clientFileDto = moduleEventsProcessor.getClientFileDto(testFile1);

    assertThat(clientFileDto).isNotNull();
    assertThat(clientFileDto.getDetectedLanguage()).isEqualTo(Language.PYTHON);
    assertThat(clientFileDto.getContent()).isEqualTo(content);
    assertThat(clientFileDto.getConfigScopeId()).isEqualTo("file:///tmp/");
    assertThat(clientFileDto.getUri()).hasToString(testFile1.getUri().toString());
    assertThat(clientFileDto.getCharset()).isEqualTo(StandardCharsets.UTF_8.name());
  }

  @Test
  void should_get_client_file_dto_relative_to_sub_project_scope() {
    var fileUri = URI.create("file:///tmp/moduleA/src/Foo.java");
    var mockFolder = mock(WorkspaceFolderWrapper.class);
    when(workspaceFoldersManager.findFolderForFile(fileUri)).thenReturn(Optional.of(mockFolder));
    when(scopeManager.resolveConfigScopeId(fileUri)).thenReturn("file:///tmp/moduleA/");
    when(mockFolder.getRootPath()).thenReturn(Path.of(URI.create("file:///tmp/").getPath()));
    when(mockFolder.getUri()).thenReturn(URI.create("file:///tmp/"));
    when(mockFolder.getSettings()).thenReturn(null);

    var clientFileDto = moduleEventsProcessor.getClientFileDto(new VersionedOpenFile(fileUri, "java", 1, "class Foo {}"));

    assertThat(clientFileDto.getConfigScopeId()).isEqualTo("file:///tmp/moduleA/");
    assertThat(clientFileDto.getIdeRelativePath()).isEqualTo(Path.of("src", "Foo.java"));
  }

  @Test
  void should_notify_backend_on_watched_files_change() {
    var backend = mock(BackendService.class);
    var events = List.of(
      new FileEvent("file:///C:/tmp/%40slot/test1.py", FileChangeType.Created),
      new FileEvent("file:///C:/tmp/%40slot/test2.py", FileChangeType.Changed),
      new FileEvent("file:///C:/tmp/%40slot/test3.py", FileChangeType.Deleted));
    when(backendServiceFacade.getBackendService()).thenReturn(backend);

    moduleEventsProcessor.didChangeWatchedFiles(events);

    var deletedFilesCaptor = ArgumentCaptor.forClass(List.class);
    var addedFilesCaptor = ArgumentCaptor.forClass(List.class);
    var changedFilesCaptor = ArgumentCaptor.forClass(List.class);

    verify(backend).updateFileSystem(addedFilesCaptor.capture(), changedFilesCaptor.capture(), deletedFilesCaptor.capture());
    assertThat(addedFilesCaptor.getValue()).hasSize(1);
    assertThat(((ClientFileDto) addedFilesCaptor.getValue().get(0)).getUri()).hasToString("file:///C:/tmp/@slot/test1.py");
    assertThat(changedFilesCaptor.getValue()).hasSize(1);
    assertThat(((ClientFileDto) changedFilesCaptor.getValue().get(0)).getUri()).hasToString("file:///C:/tmp/@slot/test2.py");
    assertThat(deletedFilesCaptor.getValue()).hasSize(1);
    assertThat(deletedFilesCaptor.getValue().get(0)).hasToString("file:///C:/tmp/@slot/test3.py");
  }

  @ParameterizedTest(name = "Should detect {0} as {1}")
  @MethodSource("provideParametersForLanguageDetection")
  void shouldDetectLanguage(String clientLanguageId, Language expected) {
    assertThat(ModuleEventsProcessor.toLanguage(clientLanguageId))
      .isEqualTo(expected);
  }

  private static Stream<Arguments> provideParametersForLanguageDetection() {
    return Stream.of(
      Arguments.of(null, null),
      Arguments.of("javascript", Language.JS),
      Arguments.of("javascriptreact", Language.JS),
      Arguments.of("vue", Language.JS),
      Arguments.of("vue component", Language.JS),
      Arguments.of("babel es6 javascript", Language.JS),

      Arguments.of("python", Language.PYTHON),

      Arguments.of("typescript", Language.TS),
      Arguments.of("typescriptreact", Language.TS),

      Arguments.of("azure-pipelines", Language.AZUREPIPELINES),

      Arguments.of("html", Language.HTML),

      Arguments.of("oraclesql", Language.PLSQL),
      Arguments.of("plsql", Language.PLSQL),

      Arguments.of("apex", Language.APEX),
      Arguments.of("apex-anon", Language.APEX),

      Arguments.of("php", Language.PHP),
      Arguments.of("java", Language.JAVA),
      Arguments.of("c", Language.C),
      Arguments.of("cpp", Language.CPP),
      Arguments.of("rust", Language.RUST),
      Arguments.of("shellscript", Language.SHELL),

      Arguments.of("yaml", Language.YAML),

      Arguments.of("unknown", null));
  }
}
