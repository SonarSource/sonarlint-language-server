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

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStateDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStatusDto;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.GetPluginStatusesParams;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.SetStandaloneEnabledLanguagesParams;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Changing the enabled languages affects every later analysis, so these tests run against their own language server.
 */
class EnabledLanguagesMediumTests extends AbstractLanguageServerMediumTests {

  @BeforeAll
  static void initialize() throws Exception {
    initialize(Map.of(
      "telemetryStorage", "not/exists",
      "productName", "SLCORE tests",
      "productVersion", "0.1",
      "showVerboseLogs", false,
      "productKey", "productKey"));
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

  private static PluginStateDto stateOf(Language language) throws Exception {
    return lsProxy.getPluginStatuses(new GetPluginStatusesParams(null)).get(20, SECONDS).getPluginStatuses().stream()
      .filter(status -> status.getLanguage() == language)
      .map(PluginStatusDto::getState)
      .findFirst()
      .orElseThrow();
  }

}
