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
package org.sonarsource.sonarlint.ls.mediumtests;

import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.SetStandaloneEnabledLanguagesParams;
import org.sonarsource.sonarlint.ls.settings.EnabledLanguagesStore;
import org.sonarsource.sonarlint.ls.settings.SettingsManager;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Changing the enabled languages affects every later analysis, so these tests run against their own language server.
 */
class EnabledLanguagesMediumTests extends AbstractLanguageServerMediumTests {

  @Test
  void setStandaloneEnabledLanguagesPersistsTheSelectionAndRestoresTheDefaults() {
    var selectionFile = SettingsManager.getSonarLintUserHomeOverride().resolve(EnabledLanguagesStore.FILE_NAME);

    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(List.of("SECRETS")));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(selectionFile).content().isEqualTo("[\"SECRETS\"]"));

    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(List.of()));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(selectionFile).content().isEqualTo("[]"));

    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(null));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(Files.exists(selectionFile)).isFalse());
  }

}
