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
package org.sonarsource.sonarlint.ls.integrationtests;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.eclipse.lsp4j.WorkspaceFolder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStateDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStatusDto;
import org.sonarsource.sonarlint.core.rpc.protocol.client.language.LanguageEnablementTrigger;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.GetPluginStatusesParams;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.SetStandaloneEnabledLanguagesParams;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Changing the enabled languages affects every later analysis, so these tests run against their own language server.
 */
class EnabledLanguagesIntegrationTests extends AbstractLanguageServerIntegrationTests {

  private static Path analysisDir;

  @BeforeAll
  static void initialize() throws Exception {
    analysisDir = makeStaticTempDir();
    initialize(Map.of(
      "telemetryStorage", "not/exists",
      "productName", "SLCORE tests",
      "productVersion", "0.1",
      "showVerboseLogs", false,
      "productKey", "productKey"), new WorkspaceFolder(analysisDir.toUri().toString(), "AnalysisDir"));
  }

  @Test
  void setStandaloneEnabledLanguagesIsAppliedByTheBackend() {
    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(List.of()));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(stateOf(Language.JAVA)).isEqualTo(PluginStateDto.DISABLED));

    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(List.of("JAVA")));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(stateOf(Language.JAVA)).isNotEqualTo(PluginStateDto.DISABLED));

    // a missing list restores the defaults (Secrets and Python), which do not include Java
    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(null));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(stateOf(Language.JAVA)).isEqualTo(PluginStateDto.DISABLED));
  }

  @Test
  void openingAFileOfADisabledLanguageSuggestsEnablingIt() throws Exception {
    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(List.of("SECRETS")));
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(stateOf(Language.JAVA)).isEqualTo(PluginStateDto.DISABLED));

    didOpen(getUri("Foo.java", analysisDir), "java", "public class Foo {}");

    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(client.suggestedLanguages)
      .anySatisfy(suggestion -> {
        assertThat(suggestion.getLanguages()).contains(Language.JAVA);
        assertThat(suggestion.getTrigger()).isEqualTo(LanguageEnablementTrigger.FILE_OPENED);
      }));
  }

  private static PluginStateDto stateOf(Language language) throws Exception {
    return lsProxy.getPluginStatuses(new GetPluginStatusesParams(null)).get(20, SECONDS).getPluginStatuses().stream()
      .filter(status -> status.getLanguage() == language)
      .map(PluginStatusDto::getState)
      .findFirst()
      .orElseThrow();
  }

}
