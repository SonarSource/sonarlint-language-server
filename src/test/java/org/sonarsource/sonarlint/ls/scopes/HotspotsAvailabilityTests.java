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

package org.sonarsource.sonarlint.ls.scopes;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient.HotspotsAvailabilityParams;
import org.sonarsource.sonarlint.ls.connected.Origin;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderWrapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HotspotsAvailabilityTests {

  private static final ConfigurationScope FOLDER_A = scope("file:///workspace/a/");
  private static final ConfigurationScope SUB_A = scope("file:///workspace/a/sub/");
  private static final ConfigurationScope FOLDER_B = scope("file:///workspace/b/");

  private final SonarLintExtendedLanguageClient client = mock(SonarLintExtendedLanguageClient.class);
  private final ConfigurationScopeManager scopeManager = mock(ConfigurationScopeManager.class);
  private final List<ConfigurationScope> declared = new ArrayList<>();
  private HotspotsAvailability underTest;

  @BeforeEach
  void setUp() {
    when(scopeManager.allScopes()).thenAnswer(invocation -> List.copyOf(declared));
    when(scopeManager.scopeById(anyString())).thenAnswer(invocation -> declared.stream().filter(s -> s.uri().toString().equals(invocation.getArgument(0))).findFirst());
    underTest = new HotspotsAvailability(client, scopeManager);
  }

  @Test
  void isAvailableUntilToldOtherwise() {
    assertThat(underTest.isAvailable()).isTrue();
  }

  @Test
  void aWorkspaceWithoutFolderIsNotAvailableAtStartup() {
    underTest.initialized(List.of());

    assertThat(underTest.isAvailable()).isFalse();
    assertThat(sent()).containsExactly(false);
  }

  @Test
  void aWorkspaceWithFoldersIsAvailableAtStartupAndTheClientIsTold() {
    underTest.initialized(List.of(mock(WorkspaceFolderWrapper.class)));

    assertThat(underTest.isAvailable()).isTrue();
    assertThat(sent()).containsExactly(true);
  }

  @Test
  void staysAvailableWhileOneScopeIsAvailable() {
    declare(FOLDER_A, SUB_A);

    underTest.changeAvailability(FOLDER_A.uri().toString(), false);
    assertThat(underTest.isAvailable()).isTrue();
    underTest.changeAvailability(SUB_A.uri().toString(), false);

    assertThat(underTest.isAvailable()).isFalse();
    assertThat(sent()).containsExactly(false);
  }

  @Test
  void isAvailableAgainWhenAScopeIsAvailableAgain() {
    declare(FOLDER_A);
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);

    underTest.changeAvailability(FOLDER_A.uri().toString(), true);

    assertThat(underTest.isAvailable()).isTrue();
    assertThat(sent()).containsExactly(false, true);
  }

  @Test
  void tellsTheClientOnFlipsOnly() {
    declare(FOLDER_A);

    underTest.changeAvailability(FOLDER_A.uri().toString(), true);
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);

    assertThat(sent()).containsExactly(false);
  }

  @Test
  void aSubProjectRemovedWithoutItsFolderIsForgotten() {
    declare(FOLDER_A, SUB_A);
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);
    assertThat(underTest.isAvailable()).isTrue();

    remove(SUB_A);

    assertThat(underTest.isAvailable()).isFalse();
    assertThat(sent()).containsExactly(false);
  }

  @Test
  void removingTheLastAvailableFolderIsNotAvailable() {
    declare(FOLDER_A, FOLDER_B);
    underTest.changeAvailability(FOLDER_B.uri().toString(), false);

    remove(FOLDER_A);

    assertThat(underTest.isAvailable()).isFalse();
    assertThat(sent()).containsExactly(false);
  }

  @Test
  void removingTheLastFolderIsNotAvailable() {
    declare(FOLDER_A);

    remove(FOLDER_A);

    assertThat(underTest.isAvailable()).isFalse();
  }

  @Test
  void aLateReportForARemovedScopeDoesNotOutliveIt() {
    declare(FOLDER_A, FOLDER_B);
    underTest.changeAvailability(FOLDER_B.uri().toString(), false);
    remove(FOLDER_A);

    underTest.changeAvailability(FOLDER_A.uri().toString(), false);
    declare(FOLDER_A);
    underTest.scopesChanged(List.of(new ScopeChange(null, FOLDER_A)));

    assertThat(underTest.isAvailable()).isTrue();
    assertThat(sent()).containsExactly(false, true);
  }

  @Test
  void aReportForTheRootScopeIsIgnored() {
    declare(FOLDER_A);

    underTest.changeAvailability("<root>", false);

    assertThat(underTest.isAvailable()).isTrue();
    assertThat(sent()).isEmpty();
  }

  @Test
  void aScopeOpenedAfterwardsIsAvailableAgainWhateverItWasToldBefore() {
    declare(FOLDER_A);
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);
    remove(FOLDER_A);

    declare(FOLDER_A);
    underTest.scopesChanged(List.of(new ScopeChange(null, FOLDER_A)));

    assertThat(underTest.isAvailable()).isTrue();
    assertThat(sent()).containsExactly(false, true);
  }

  @Test
  void settingsChangeDoesNotForgetWhatWasToldBefore() {
    declare(FOLDER_A);
    underTest.initialized(List.of(mock(WorkspaceFolderWrapper.class)));
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);
    clearInvocations(client);

    underTest.initialized(List.of(mock(WorkspaceFolderWrapper.class)));

    assertThat(underTest.isAvailable()).isFalse();
    verifyNoInteractions(client);
  }

  @Test
  void reportBeforeInitializationIsKept() {
    declare(FOLDER_A);
    underTest.changeAvailability(FOLDER_A.uri().toString(), false);

    underTest.initialized(List.of(mock(WorkspaceFolderWrapper.class)));

    assertThat(underTest.isAvailable()).isFalse();
    verify(client, atLeastOnce()).didChangeHotspotsAvailability(new HotspotsAvailabilityParams(false));
    verify(client, never()).didChangeHotspotsAvailability(new HotspotsAvailabilityParams(true));
  }

  private void declare(ConfigurationScope... scopes) {
    declared.addAll(List.of(scopes));
  }

  private void remove(ConfigurationScope scope) {
    declared.remove(scope);
    underTest.scopesChanged(List.of(new ScopeChange(scope, null)));
  }

  private List<Boolean> sent() {
    var captor = ArgumentCaptor.forClass(HotspotsAvailabilityParams.class);
    verify(client, atLeast(0)).didChangeHotspotsAvailability(captor.capture());
    return captor.getAllValues().stream().map(HotspotsAvailabilityParams::available).toList();
  }

  private static ConfigurationScope scope(String uri) {
    return new ConfigurationScope(URI.create(uri), uri, ".", Origin.SETTINGS, null);
  }
}
