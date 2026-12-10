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

import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.ArtifactSourceDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginStateDto;
import org.sonarsource.sonarlint.core.rpc.protocol.client.language.LanguageEnablementTrigger;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;

/**
 * LSP4J writes enums as their ordinal, which is meaningless to a client and changes when a constant is added or
 * reordered. The enums that reach the client are written as their name instead; reading still accepts both.
 * <p>
 * The names are therefore identifiers on the client side (they are persisted in the user settings and matched against
 * the language catalog): never rename a constant of these enums, in particular {@link Language}.
 */
public final class EnumNameSerializer {

  private static final JsonSerializer<Enum<?>> NAME_SERIALIZER = (value, type, context) -> new JsonPrimitive(value.name());

  private EnumNameSerializer() {
    // utility class
  }

  public static void register(GsonBuilder gson) {
    gson.registerTypeAdapter(Language.class, NAME_SERIALIZER);
    gson.registerTypeAdapter(LanguageEnablementTrigger.class, NAME_SERIALIZER);
    gson.registerTypeAdapter(PluginStateDto.class, NAME_SERIALIZER);
    gson.registerTypeAdapter(ArtifactSourceDto.class, NAME_SERIALIZER);
  }
}
