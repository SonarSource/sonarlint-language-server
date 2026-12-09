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

import java.io.IOException;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.RetryLanguageDownloadParams;
import org.sonarsource.sonarlint.ls.backend.BackendService;
import org.sonarsource.sonarlint.ls.backend.BackendServiceFacade;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The backend only reacts to a retry when an on-demand download has failed, which medium tests cannot provoke
 * deterministically. These tests check the handler against a mocked backend instead.
 */
class SonarLintLanguageServerRetryDownloadTests {

  private final BackendService backendService = mock(BackendService.class);
  private MockedConstruction<BackendServiceFacade> facade;
  private SonarLintLanguageServer underTest;

  @BeforeEach
  void setUp() throws IOException {
    facade = mockConstruction(BackendServiceFacade.class, (mock, context) -> when(mock.getBackendService()).thenReturn(backendService));
    // The language server exits the JVM when its input ends: give it an input that stays open and silent
    underTest = new SonarLintLanguageServer(new PipedInputStream(new PipedOutputStream()), OutputStream.nullOutputStream(), List.of());
  }

  @AfterEach
  void tearDown() {
    underTest.exit();
    facade.close();
  }

  @Test
  void retryTheKnownLanguageEvenWithSurroundingBlanks() {
    underTest.retryLanguageDownload(new RetryLanguageDownloadParams(" CPP "));

    verify(backendService).retryStandaloneDownload(Language.CPP);
  }

  @Test
  void ignoreAMissingBlankOrUnknownLanguage() {
    underTest.retryLanguageDownload(null);
    underTest.retryLanguageDownload(new RetryLanguageDownloadParams(null));
    underTest.retryLanguageDownload(new RetryLanguageDownloadParams("   "));
    underTest.retryLanguageDownload(new RetryLanguageDownloadParams("NOT_A_LANGUAGE"));

    verify(backendService, never()).retryStandaloneDownload(any());
  }

}
