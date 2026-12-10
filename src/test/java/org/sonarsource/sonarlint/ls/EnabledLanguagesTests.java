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

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class EnabledLanguagesTests {

  private final LanguageClientLogger log = mock(LanguageClientLogger.class);

  @Test
  void defaultLanguagesAreASubsetOfTheStandaloneCatalog() {
    assertThat(EnabledLanguages.defaultEnabledLanguages()).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
    assertThat(EnabledLanguages.getStandaloneLanguages()).containsAll(EnabledLanguages.defaultEnabledLanguages());
  }

  @Test
  void displayNameIsTheLabelOfTheLanguage() {
    assertThat(EnabledLanguages.displayName(Language.CPP)).isEqualTo("C++");
    assertThat(EnabledLanguages.displayName(Language.PYTHON)).isEqualTo("Python");
  }

  @Test
  void everyStandaloneLanguageHasALabel() {
    assertThat(EnabledLanguages.getStandaloneLanguages()).allSatisfy(language -> assertThat(EnabledLanguages.displayName(language)).isNotBlank());
  }

  @Test
  void noSelectionEnablesTheDefaultLanguages() {
    assertThat(EnabledLanguages.resolveEnabledLanguages(null, log)).containsExactlyInAnyOrder(Language.SECRETS, Language.PYTHON);
  }

  @Test
  void emptySelectionEnablesNothing() {
    assertThat(EnabledLanguages.resolveEnabledLanguages(List.of(), log)).isEmpty();
  }

  @Test
  void unknownBlankAndNullNamesAreSkipped() {
    assertThat(EnabledLanguages.resolveEnabledLanguages(Arrays.asList("PYTHON", "NOT_A_LANGUAGE", "  JAVA ", null, "  "), log))
      .containsExactlyInAnyOrder(Language.PYTHON, Language.JAVA);

    verify(log).warn(contains("NOT_A_LANGUAGE"));
  }

  @Test
  void languagesOutsideTheStandaloneCatalogAreSkipped() {
    assertThat(EnabledLanguages.resolveEnabledLanguages(List.of("JAVA", "COBOL", "TEXT"), log)).containsExactly(Language.JAVA);
  }

  @Test
  void parseLanguageTrimsTheName() {
    assertThat(EnabledLanguages.parseLanguage(" CPP ", log)).contains(Language.CPP);
    assertThat(EnabledLanguages.parseLanguage(null, log)).isEmpty();
    assertThat(EnabledLanguages.parseLanguage("", log)).isEmpty();
  }

}
