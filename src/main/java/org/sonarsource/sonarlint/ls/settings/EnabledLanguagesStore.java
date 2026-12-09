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

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.EnabledLanguages;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;

import static java.lang.String.format;

/**
 * Global user selection of languages to analyze.
 * <p>
 * The language server cannot write VS Code settings. The selection is stored as a JSON array of
 * {@link Language} names in the SonarLint user home the backend already receives
 * ({@code SONARLINT_USER_HOME}, otherwise {@code ~/.sonarlint}, or the test override).
 * A missing or unreadable file means only the default languages are enabled. An empty array means the user disabled every language.
 */
public final class EnabledLanguagesStore {

  public static final String FILE_NAME = "enabled-languages.json";

  private static final Gson GSON = new Gson();
  private static final Type STRING_LIST = new TypeToken<List<String>>() {
  }.getType();

  private final Path userHome;
  private final LanguageClientLogger logOutput;

  public EnabledLanguagesStore(Path userHome, LanguageClientLogger logOutput) {
    this.userHome = userHome;
    this.logOutput = logOutput;
  }

  /**
   * Same default as the backend when {@code sonarlintUserHome} is not passed at initialization.
   */
  public static Path resolveUserHome() {
    var override = SettingsManager.getSonarLintUserHomeOverride();
    if (override != null) {
      return override;
    }
    var fromEnv = System.getenv("SONARLINT_USER_HOME");
    if (fromEnv != null) {
      return Path.of(fromEnv);
    }
    return Path.of(System.getProperty("user.home"), ".sonarlint");
  }

  public Path file() {
    return userHome.resolve(FILE_NAME);
  }

  /**
   * @return the saved selection, or the default languages when the user has not chosen or the file cannot be read.
   *         An empty set when the user disabled every language.
   */
  public synchronized Set<Language> load() {
    var file = file();
    if (!Files.isRegularFile(file)) {
      return EnabledLanguages.defaultEnabledLanguages();
    }
    try {
      var names = GSON.<List<String>>fromJson(Files.readString(file, StandardCharsets.UTF_8), STRING_LIST);
      if (names == null) {
        logOutput.warn("Enabled languages file is empty; the default languages stay enabled");
        return EnabledLanguages.defaultEnabledLanguages();
      }
      return parse(names, logOutput);
    } catch (Exception e) {
      logOutput.warnWithStackTrace("Unable to read enabled languages from " + file + "; the default languages stay enabled", e);
      return EnabledLanguages.defaultEnabledLanguages();
    }
  }

  /**
   * @param enabledLanguages {@code null} deletes the file. The next load uses the default languages.
   */
  public synchronized void save(@Nullable Set<Language> enabledLanguages) {
    var file = file();
    try {
      if (enabledLanguages == null) {
        Files.deleteIfExists(file);
        return;
      }
      Files.createDirectories(userHome);
      var names = enabledLanguages.stream().map(Language::name).sorted().toList();
      // A unique temporary file per write: several language servers (one per IDE window) share the user home
      var temporary = Files.createTempFile(userHome, FILE_NAME, ".tmp");
      try {
        Files.writeString(temporary, GSON.toJson(names), StandardCharsets.UTF_8);
        moveIntoPlace(temporary, file);
      } finally {
        Files.deleteIfExists(temporary);
      }
    } catch (IOException e) {
      logOutput.errorWithStackTrace("Unable to persist enabled languages to " + file, e);
    }
  }

  private static void moveIntoPlace(Path temporary, Path file) throws IOException {
    try {
      Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /**
   * Initialization options omit the field when the extension has nothing to say. A persisted selection is then kept.
   * An explicit list, including an empty one, replaces the persisted selection.
   */
  public synchronized Set<Language> resolveFromInitialization(@Nullable List<String> fromInitialization) {
    return fromInitialization == null ? load() : update(fromInitialization);
  }

  /**
   * Persists the selection the user just made.
   *
   * @param names {@code null} restores the default languages: the saved file is deleted
   * @return the languages now enabled. An empty set when {@code names} is empty. Unknown names are skipped.
   */
  public synchronized Set<Language> update(@Nullable List<String> names) {
    if (names == null) {
      save(null);
      return EnabledLanguages.defaultEnabledLanguages();
    }
    var parsed = parse(names, logOutput);
    save(parsed);
    return parsed;
  }

  public static Set<Language> parse(List<String> names, LanguageClientLogger logOutput) {
    var parsed = EnumSet.noneOf(Language.class);
    for (var name : names) {
      if (name == null || name.isBlank()) {
        continue;
      }
      try {
        parsed.add(Language.valueOf(name.trim()));
      } catch (IllegalArgumentException e) {
        logOutput.warn(format("Ignoring unknown enabled language '%s'", name));
      }
    }
    return Set.copyOf(parsed);
  }

}
