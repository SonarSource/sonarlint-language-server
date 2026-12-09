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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.EnabledLanguages;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class EnabledLanguagesStoreTests {

  @TempDir
  Path home;

  private final LanguageClientLogger log = mock(LanguageClientLogger.class);
  private EnabledLanguagesStore store;

  @BeforeEach
  void setUp() {
    store = new EnabledLanguagesStore(home, log);
  }

  @Test
  void missingFileEnablesTheDefaultLanguages() {
    assertThat(EnabledLanguages.defaultEnabledLanguages()).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
    assertThat(EnabledLanguages.getStandaloneLanguages()).containsAll(EnabledLanguages.defaultEnabledLanguages());
    assertThat(store.load()).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
    assertThat(store.resolveFromInitialization(null)).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
    assertThat(store.file()).doesNotExist();
  }

  @Test
  void emptyArrayDisablesEveryLanguage() throws IOException {
    Files.writeString(store.file(), "[]");

    assertThat(store.load()).isEmpty();
  }

  @Test
  void roundTripKeepsTheSelection() {
    store.save(EnumSet.of(Language.PYTHON, Language.JAVA));

    assertThat(store.load()).containsExactlyInAnyOrder(Language.JAVA, Language.PYTHON);
    assertThat(home).isDirectoryNotContaining("glob:**.tmp");
  }

  @Test
  void failedMoveRemovesTheTemporaryFile() throws IOException {
    // A non-empty directory in place of the selection file makes the final move fail
    Files.createDirectories(store.file().resolve("child"));

    store.save(EnumSet.of(Language.JAVA));

    verify(log).errorWithStackTrace(contains("Unable to persist enabled languages"), any(IOException.class));
    assertThat(home).isDirectoryNotContaining("glob:**.tmp");
  }

  @Test
  void unknownNamesAreSkipped() {
    assertThat(EnabledLanguagesStore.parse(List.of("PYTHON", "NOT_A_LANGUAGE", "  JAVA "), log))
      .containsExactlyInAnyOrder(Language.PYTHON, Language.JAVA);

    verify(log).warn(contains("NOT_A_LANGUAGE"));
  }

  @Test
  void nullUpdateDeletesTheFileAndReturnsTheDefaults() {
    store.save(EnumSet.of(Language.JAVA));

    assertThat(store.update(null)).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
    assertThat(store.file()).doesNotExist();
  }

  @Test
  void updatePersistsAndReturnsTheParsedSelection() {
    assertThat(store.update(List.of("JAVA", "NOT_A_LANGUAGE"))).containsExactly(Language.JAVA);
    assertThat(store.load()).containsExactly(Language.JAVA);
    assertThat(store.update(List.of())).isEmpty();
    assertThat(store.load()).isEmpty();
  }

  @Test
  void corruptFileKeepsTheDefaultLanguagesEnabled() throws IOException {
    Files.writeString(store.file(), "{");

    assertThat(store.load()).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
    verify(log).warnWithStackTrace(contains("Unable to read enabled languages"), any(Exception.class));
  }

  @Test
  void emptyFileKeepsTheDefaultLanguagesEnabled() throws IOException {
    Files.writeString(store.file(), "");

    assertThat(store.load()).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
  }

  @Test
  void nullSelectionDeletesTheFileAndRestoresTheDefaults() {
    store.save(EnumSet.of(Language.JAVA));

    store.save(null);

    assertThat(store.file()).doesNotExist();
    assertThat(store.load()).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
  }

  @Test
  void initializationListReplacesTheSavedSelection() {
    store.save(EnumSet.of(Language.PYTHON));

    assertThat(store.resolveFromInitialization(List.of("JAVA"))).containsExactly(Language.JAVA);
    assertThat(store.load()).containsExactly(Language.JAVA);
  }

  @Test
  void emptyInitializationDisablesEveryLanguage() {
    store.save(EnumSet.of(Language.PYTHON));

    assertThat(store.resolveFromInitialization(List.of())).isEmpty();
    assertThat(store.load()).isEmpty();
  }

  @Test
  void missingInitializationKeepsTheSavedSelection() {
    store.save(EnumSet.of(Language.PYTHON));

    assertThat(store.resolveFromInitialization(null)).containsExactly(Language.PYTHON);
  }

  @Test
  void blankAndNullNamesAreSkipped() {
    assertThat(EnabledLanguagesStore.parse(Arrays.asList("JAVA", null, "  ", "PYTHON"), log))
      .containsExactlyInAnyOrder(Language.JAVA, Language.PYTHON);
  }

  @Test
  void resolveUserHomeUsesTheOverride() {
    var previous = SettingsManager.getSonarLintUserHomeOverride();
    try {
      SettingsManager.setSonarLintUserHomeOverride(home);
      assertThat(EnabledLanguagesStore.resolveUserHome()).isEqualTo(home);
    } finally {
      SettingsManager.setSonarLintUserHomeOverride(previous);
    }
  }

  @Test
  void saveFailureIsLoggedWhenTheHomeIsNotADirectory() throws IOException {
    var blockingFile = Files.createFile(home.resolve("not-a-directory"));
    var broken = new EnabledLanguagesStore(blockingFile, log);

    broken.save(EnumSet.of(Language.JAVA));

    verify(log).errorWithStackTrace(contains("Unable to persist enabled languages"), any(IOException.class));
  }

}
