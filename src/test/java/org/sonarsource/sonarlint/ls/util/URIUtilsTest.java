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
package org.sonarsource.sonarlint.ls.util;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.sonarsource.sonarlint.ls.util.URIUtils.getFullFileUriFromFragments;
import static org.sonarsource.sonarlint.ls.util.URIUtils.uriStringWithTrailingSlash;

class URIUtilsTest {

  @Test
  void should_use_the_workspace_index_uri_for_escaped_files() {
    var path = Path.of("(app)", "@slot", "a b%40.py").toAbsolutePath();
    var escaped = path.toUri().toString().replace("(app)", "%28app%29").replace("@slot", "%40slot");

    assertThat(URIUtils.toFileUri(escaped)).isEqualTo(path.toUri());
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "untitled:/%40slot", "file:%40slot", "file://host/%40slot", "file:///a%00b", "file:///a%40b?q", "file:///a%40b#fragment"
  })
  void should_preserve_non_local_or_invalid_file_identifiers(String value) {
    assertThat(URIUtils.toFileUri(value)).hasToString(value);
  }

  @Test
  void shouldAddTrailingSlash() {
    var uriStringNoTrailingSlash = "file:///my/workspace/folder";

    assertThat(uriStringWithTrailingSlash(uriStringNoTrailingSlash)).isEqualTo("file:///my/workspace/folder/");
  }

  @Test
  void shouldNotAddTrailingSlash() {
    var uriStringTrailingSlash = "file:///my/workspace/folder/";

    assertThat(uriStringWithTrailingSlash(uriStringTrailingSlash)).isEqualTo(uriStringTrailingSlash);
  }

  @ParameterizedTest(name = "URI built from folder path `{0}` and relative file path `{1}` should be `{2}`")
  @CsvSource({
    "file:///my/workspace/folder,src/myFile.py,file:///my/workspace/folder/src/myFile.py",
    "file:///my/workspace/folder,src/my file.py,file:///my/workspace/folder/src/my%20file.py",
    "file:///my%20workspace/folder,src/myFile.py,file:///my%20workspace/folder/src/myFile.py",
  })
  @DisabledOnOs(OS.WINDOWS)
  void shouldBuildFullFileUriFromFragments(String workspaceFolderUriString, String relativePath, String expectedURI) {
    var ideFilePath = Paths.get(relativePath);

    var result = getFullFileUriFromFragments(workspaceFolderUriString, ideFilePath);

    assertThat(result).isEqualTo(URI.create(expectedURI));
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  void shouldMergeToFullUriWindows() {
    var workspaceFolderUriString = "file:///c:/my/workspace/folder";
    var ideFilePath = Path.of("src\\myFile.py");

    var result = getFullFileUriFromFragments(workspaceFolderUriString, ideFilePath);

    assertThat(result).isEqualTo(URI.create("file:///c:/my/workspace/folder/src/myFile.py"));
  }

}