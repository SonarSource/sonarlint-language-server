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

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStateDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStatusDto;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.RetryLanguageDownloadParams;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.SetStandaloneEnabledLanguagesParams;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Stands in for binaries.sonarsource.com so the on-demand download of the CFamily analyzer, which the test environment
 * does not bundle, fails. The retry request then has to bring the language back to the downloading state.
 */
class RetryLanguageDownloadMediumTests extends AbstractLanguageServerMediumTests {

  private static final String ON_DEMAND_URL_PROPERTY = "sonarlint.ondemand.url";

  private static HttpServer fakeBinaries;
  private static String previousOnDemandUrl;

  @BeforeAll
  static void initialize() throws Exception {
    fakeBinaries = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    fakeBinaries.createContext("/", exchange -> {
      try {
        exchange.sendResponseHeaders(500, -1);
      } finally {
        exchange.close();
      }
    });
    fakeBinaries.start();
    previousOnDemandUrl = System.getProperty(ON_DEMAND_URL_PROPERTY);
    System.setProperty(ON_DEMAND_URL_PROPERTY, "http://127.0.0.1:" + fakeBinaries.getAddress().getPort());
    initialize(Map.of(
      "telemetryStorage", "not/exists",
      "productName", "SLCORE tests",
      "productVersion", "0.1",
      "showVerboseLogs", false,
      "productKey", "productKey",
      "standaloneEnabledLanguages", List.of("SECRETS")));
  }

  @AfterAll
  static void stopFakeBinaries() {
    if (previousOnDemandUrl == null) {
      System.clearProperty(ON_DEMAND_URL_PROPERTY);
    } else {
      System.setProperty(ON_DEMAND_URL_PROPERTY, previousOnDemandUrl);
    }
    fakeBinaries.stop(0);
  }

  @Test
  void retryRestartsTheFailedDownloadOfTheTrimmedLanguageOnly() {
    lsProxy.setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(List.of("SECRETS", "CPP")));
    await().atMost(60, SECONDS).untilAsserted(() -> assertThat(cppStates()).contains(PluginStateDto.FAILED));

    lsProxy.retryLanguageDownload(null);
    lsProxy.retryLanguageDownload(new RetryLanguageDownloadParams(null));
    lsProxy.retryLanguageDownload(new RetryLanguageDownloadParams("   "));
    lsProxy.retryLanguageDownload(new RetryLanguageDownloadParams("NOT_A_LANGUAGE"));
    // notifications are handled in order: once the unknown language is logged, the previous ones were handled too
    await().atMost(20, SECONDS).untilAsserted(() -> assertThat(client.logs)
      .anyMatch(log -> log.getMessage().contains("Ignoring unknown language 'NOT_A_LANGUAGE'")));
    assertThat(downloadingStatesAfterTheFirstFailure()).isEmpty();

    lsProxy.retryLanguageDownload(new RetryLanguageDownloadParams("  CPP  "));

    await().atMost(60, SECONDS).untilAsserted(() -> assertThat(downloadingStatesAfterTheFirstFailure()).isNotEmpty());
  }

  private static List<PluginStateDto> cppStates() {
    return client.pluginStatusChanges.stream()
      .flatMap(params -> params.getPluginStatuses().stream())
      .filter(status -> status.getLanguage() == Language.CPP)
      .map(PluginStatusDto::getState)
      .toList();
  }

  private static List<PluginStateDto> downloadingStatesAfterTheFirstFailure() {
    var states = cppStates();
    var firstFailure = states.indexOf(PluginStateDto.FAILED);
    return states.subList(firstFailure + 1, states.size()).stream()
      .filter(state -> state == PluginStateDto.DOWNLOADING)
      .toList();
  }

}
