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
import java.util.Arrays;
import java.util.Objects;

public class URIUtils {

  private URIUtils() {
    // static stuff only
  }

  // Use the same key as listFiles and embedded analysis, even when the editor escapes e.g. @ or parentheses.
  public static URI toFileUri(String value) {
    var uri = URI.create(value);
    if (!"file".equalsIgnoreCase(uri.getScheme()) || uri.isOpaque() || uri.getAuthority() != null
      || uri.getQuery() != null || uri.getFragment() != null || !value.contains("%")) {
      return uri;
    }
    try {
      return Path.of(uri).toUri();
    } catch (IllegalArgumentException e) {
      // Preserve URIs that cannot be represented on this filesystem.
      return uri;
    }
  }

  public static String uriStringWithTrailingSlash(String uriString) {
    return uriString.endsWith("/") ? uriString : uriString.concat("/");
  }

  public static URI getFullFileUriFromFragments(String workspaceFolderUriString, Path fileRelativePath) {
    return Paths.get(URI.create(workspaceFolderUriString))
      .resolve(fileRelativePath)
      .toUri();
  }

  public static boolean isAncestor(URI folderUri, URI fileUri) {
    if (folderUri.isOpaque() || fileUri.isOpaque()) {
      throw new IllegalArgumentException("Only hierarchical URIs are supported");
    }
    if (!folderUri.getScheme().equalsIgnoreCase(fileUri.getScheme())) {
      return false;
    }
    if (!Objects.equals(folderUri.getHost(), fileUri.getHost())) {
      return false;
    }
    if (folderUri.getPort() != fileUri.getPort()) {
      return false;
    }
    if (Utils.uriHasFileScheme(folderUri)) {
      return Paths.get(fileUri).startsWith(Paths.get(folderUri));
    }
    // Assume "/" is the separator of "folders"
    var fileSegments = fileUri.getPath().split("/");
    var folderSegments = folderUri.getPath().split("/");
    return folderSegments.length <= fileSegments.length && Arrays.equals(folderSegments, Arrays.copyOfRange(fileSegments, 0, folderSegments.length));
  }
}
