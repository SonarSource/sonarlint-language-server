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

import com.google.gson.Gson;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.lsp4j.jsonrpc.json.MessageJsonHandler;
import org.junit.jupiter.api.Test;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.ArtifactSourceDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStateDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStatusDto;
import org.sonarsource.sonarlint.core.rpc.protocol.client.language.LanguageEnablementTrigger;
import org.sonarsource.sonarlint.core.rpc.protocol.client.language.SuggestEnablingLanguagesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;

import static org.assertj.core.api.Assertions.assertThat;

// The integration tests use LSP4J on both ends: they round-trip ordinals silently, so the wire format is checked here
class EnumNameSerializerTests {

  // same Gson as the one of the language server launcher
  private final Gson gson = new MessageJsonHandler(Map.of(), EnumNameSerializer::register).getGson();

  @Test
  void languagesAreWrittenAsTheirName() {
    assertThat(gson.toJson(Language.JAVA)).isEqualTo("\"JAVA\"");
    assertThat(gson.toJson(List.of(Language.JS, Language.CPP))).isEqualTo("[\"JS\",\"CPP\"]");
  }

  @Test
  void otherEnumsOfThePluginStatusesAreWrittenAsTheirName() {
    var json = gson.toJson(new PluginStatusDto(Language.JS, "JavaScript", PluginStateDto.FAILED, ArtifactSourceDto.ON_DEMAND, null, null, null));

    assertThat(json).contains("\"language\":\"JS\"", "\"state\":\"FAILED\"", "\"source\":\"ON_DEMAND\"");
  }

  @Test
  void suggestedLanguagesAndTriggerAreWrittenAsTheirName() {
    var json = gson.toJson(new SuggestEnablingLanguagesParams("scope", Set.of(Language.PYTHON), LanguageEnablementTrigger.FILE_OPENED));

    assertThat(json).contains("[\"PYTHON\"]", "\"trigger\":\"FILE_OPENED\"");
  }

  @Test
  void languagesAreReadFromTheirNameOrTheirOrdinal() {
    assertThat(gson.fromJson("\"JAVA\"", Language.class)).isEqualTo(Language.JAVA);
    assertThat(gson.fromJson(String.valueOf(Language.JAVA.ordinal()), Language.class)).isEqualTo(Language.JAVA);
  }
}
