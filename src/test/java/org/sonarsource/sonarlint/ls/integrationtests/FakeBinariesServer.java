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

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Stands in for binaries.sonarsource.com in the integration tests: it serves the real artifacts that the build downloaded into
 * {@code target/ondemand}, under the same paths as on binaries. SonarLint Core checks every download against the hashes and
 * signatures it bundles, so these have to be the genuine files. Any other path is redirected to the real binaries, so the
 * tests that download other analyzers are not affected. The base URL goes into the JVM-wide {@value #URL_PROPERTY} property
 * until {@link #stop()}.
 */
final class FakeBinariesServer {

  private static final String URL_PROPERTY = "sonarlint.ondemand.url";
  private static final String REAL_BINARIES_URL = "https://binaries.sonarsource.com";
  private static final Path ROOT = Path.of("target", "ondemand").toAbsolutePath().normalize();

  private final HttpServer server;

  private FakeBinariesServer(HttpServer server) {
    this.server = server;
  }

  static FakeBinariesServer start() throws IOException {
    var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      try (exchange) {
        var file = ROOT.resolve(exchange.getRequestURI().getPath().substring(1)).normalize();
        if (!file.startsWith(ROOT) || !Files.isRegularFile(file)) {
          // any other artifact, such as the CFamily analyzer, is still downloaded from the real binaries
          exchange.getResponseHeaders().add("Location", REAL_BINARIES_URL + exchange.getRequestURI().getRawPath());
          exchange.sendResponseHeaders(302, -1);
          return;
        }
        var bytes = Files.readAllBytes(file);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
      }
    });
    server.start();
    System.setProperty(URL_PROPERTY, "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
    return new FakeBinariesServer(server);
  }

  void stop() {
    System.clearProperty(URL_PROPERTY);
    server.stop(0);
  }
}
