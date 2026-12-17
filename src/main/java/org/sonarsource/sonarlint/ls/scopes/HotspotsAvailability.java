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

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient.HotspotsAvailabilityParams;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderLifecycleListener;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderWrapper;

/**
 * Whether Security Hotspots are possible in the workspace, as told by the backend for each configuration scope: they are as long as
 * one scope can have them. A scope the backend did not tell about yet counts as available. The client is told when the value flips.
 */
public class HotspotsAvailability implements ConfigurationScopeListener, WorkspaceFolderLifecycleListener {

  private final SonarLintExtendedLanguageClient client;
  private final ConfigurationScopeManager scopeManager;
  private final Set<String> unavailableScopeIds = new HashSet<>();
  private boolean available = true;
  private boolean initialized = false;

  public HotspotsAvailability(SonarLintExtendedLanguageClient client, ConfigurationScopeManager scopeManager) {
    this.client = client;
    this.scopeManager = scopeManager;
  }

  public synchronized boolean isAvailable() {
    return available;
  }

  /**
   * Ignored for a scope that is not declared anymore, so that a late report cannot bring a closed scope back.
   */
  public synchronized void markAvailable(String scopeId) {
    if (scopeManager.scopeById(scopeId).isPresent()) {
      unavailableScopeIds.remove(scopeId);
      publishIfChanged();
    }
  }

  public synchronized void markUnavailable(String scopeId) {
    if (scopeManager.scopeById(scopeId).isPresent()) {
      unavailableScopeIds.add(scopeId);
      publishIfChanged();
    }
  }

  @Override
  public synchronized void scopesChanged(List<ScopeChange> changes) {
    changes.stream()
      .filter(change -> change.before() != null && change.after() == null)
      .forEach(change -> unavailableScopeIds.remove(change.before().uri().toString()));
    publishIfChanged();
  }

  /**
   * Tells the client the starting value once, also after a restart of the server, which may have kept a value from before it. It is
   * called again on every settings change, when the backend will not repeat what it reported.
   */
  @Override
  public synchronized void initialized(Collection<WorkspaceFolderWrapper> folders) {
    if (initialized) {
      return;
    }
    initialized = true;
    publish(!folders.isEmpty() && available);
  }

  // Told under the lock so that the client gets the flips in order
  private void publishIfChanged() {
    var current = scopeManager.allScopes().stream().anyMatch(scope -> !unavailableScopeIds.contains(scope.uri().toString()));
    if (current != available) {
      publish(current);
    }
  }

  private void publish(boolean value) {
    available = value;
    client.didChangeHotspotsAvailability(new HotspotsAvailabilityParams(value));
  }
}
