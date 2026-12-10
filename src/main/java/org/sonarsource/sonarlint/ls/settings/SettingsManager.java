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

import com.google.common.collect.Maps;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.net.URI;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import javax.annotation.Nullable;
import org.eclipse.lsp4j.ConfigurationItem;
import org.eclipse.lsp4j.ConfigurationParams;
import org.sonar.api.rule.RuleKey;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.DidChangeClientNodeJsPathParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.StandaloneRuleConfigDto;
import org.sonarsource.sonarlint.core.rpc.protocol.common.SonarCloudRegion;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.backend.BackendServiceFacade;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderLifecycleListener;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFolderWrapper;
import org.sonarsource.sonarlint.ls.folders.WorkspaceFoldersManager;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;
import org.sonarsource.sonarlint.ls.util.Utils;

import static java.lang.String.format;
import static java.util.Arrays.stream;
import static org.apache.commons.lang3.StringUtils.defaultIfBlank;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.sonarsource.sonarlint.ls.backend.BackendService.ROOT_CONFIGURATION_SCOPE;
import static org.sonarsource.sonarlint.ls.util.Utils.interrupted;

public class SettingsManager implements WorkspaceFolderLifecycleListener {

  private static Path sonarLintUserHomeOverride = null;

  private static final String ORGANIZATION_KEY = "organizationKey";
  private static final String REGION_KEY = "region";
  private static final String DISABLE_NOTIFICATIONS = "disableNotifications";
  private static final String PROJECT = "project";
  public static final String DEFAULT_CONNECTION_ID = "<default>";
  private static final String SERVER_URL = "serverUrl";
  private static final String SERVER_ID = "serverId";
  private static final String TOKEN = "token";
  private static final String CONNECTION_ID = "connectionId";
  public static final String SONARLINT_CONFIGURATION_NAMESPACE = "sonarlint";
  public static final String DOTNET_DEFAULT_SOLUTION_PATH = "dotnet.defaultSolution";
  public static final String OMNISHARP_USE_MODERN_NET = "omnisharp.useModernNet";
  public static final String OMNISHARP_LOAD_PROJECT_ON_DEMAND = "omnisharp.enableMsBuildLoadProjectsOnDemand";
  public static final String OMNISHARP_PROJECT_LOAD_TIMEOUT = "omnisharp.projectLoadTimeout";
  public static final String VSCODE_FILE_EXCLUDES = "files.exclude";
  private static final String DISABLE_TELEMETRY = "disableTelemetry";
  public static final String ANALYSIS_EXCLUDES = "analysisExcludesStandalone";
  private static final String RULES = "rules";
  private static final String TEST_FILE_PATTERN = "testFilePattern";
  static final String ANALYZER_PROPERTIES = "analyzerProperties";
  private static final String OUTPUT = "output";
  private static final String SHOW_VERBOSE_LOGS = "showVerboseLogs";
  private static final String PATH_TO_NODE_EXECUTABLE = "pathToNodeExecutable";
  private static final String PATH_TO_COMPILE_COMMANDS = "pathToCompileCommands";
  private static final String FOCUS_ON_NEW_CODE = "focusOnNewCode";
  private static final String AUTOMATIC_ANALYSIS = "automaticAnalysis";
  private static final String IDE_LABS_ENABLED = "ideLabsEnabled";

  private static final String WORKSPACE_FOLDER_VARIABLE = "${workspaceFolder}";

  public static final String SONAR_CS_FILE_SUFFIXES = "sonar.cs.file.suffixes";

  private final SonarLintExtendedLanguageClient client;
  private final WorkspaceFoldersManager foldersManager;

  private final AtomicReference<LoadedSettings> loadedSettings = new AtomicReference<>();
  private final CountDownLatch firstLoadFinished = new CountDownLatch(1);
  private final Duration initTimeout;

  private final ExecutorService executor;
  private final List<WorkspaceSettingsChangeListener> globalListeners = new ArrayList<>();
  private final List<WorkspaceFolderSettingsChangeListener> folderListeners = new ArrayList<>();
  private final BackendServiceFacade backendServiceFacade;
  private final LanguageClientLogger logOutput;

  public SettingsManager(SonarLintExtendedLanguageClient client, WorkspaceFoldersManager foldersManager,
    BackendServiceFacade backendServiceFacade, LanguageClientLogger logOutput) {
    this(client, foldersManager, Executors.newCachedThreadPool(Utils.threadFactory("SonarLint settings manager", false)), backendServiceFacade, logOutput,
      Duration.ofMinutes(1));
  }

  SettingsManager(SonarLintExtendedLanguageClient client, WorkspaceFoldersManager foldersManager,
    ExecutorService executor, BackendServiceFacade backendServiceFacade, LanguageClientLogger logOutput, Duration initTimeout) {
    this.client = client;
    this.foldersManager = foldersManager;
    this.executor = executor;
    this.backendServiceFacade = backendServiceFacade;
    this.logOutput = logOutput;
    this.initTimeout = initTimeout;
  }

  private record LoadedSettings(WorkspaceSettings workspace,
    // Folder-level settings used for files outside any workspace folder.
    WorkspaceFolderSettings defaultFolder) {
  }

  public static void setSonarLintUserHomeOverride(Path sonarLintUserHomeOverride) {
    SettingsManager.sonarLintUserHomeOverride = sonarLintUserHomeOverride;
  }

  public static Path getSonarLintUserHomeOverride() {
    return sonarLintUserHomeOverride;
  }

  /**
   * Get workspace-level settings, waiting for the first load to finish.
   */
  public WorkspaceSettings getCurrentSettings() {
    var settings = awaitFirstLoad();
    if (settings == null) {
      throw new IllegalStateException("Unable to initialize settings");
    }
    return settings.workspace();
  }

  /**
   * Get the default folder settings, or null if the first load failed and settings are still unavailable.
   */
  @CheckForNull
  public WorkspaceFolderSettings getCurrentDefaultFolderSettings() {
    var settings = awaitFirstLoad();
    return settings == null ? null : settings.defaultFolder();
  }

  @CheckForNull
  private LoadedSettings awaitFirstLoad() {
    try {
      if (firstLoadFinished.await(initTimeout.toNanos(), TimeUnit.NANOSECONDS)) {
        return loadedSettings.get();
      }
    } catch (InterruptedException e) {
      interrupted(e, logOutput);
    }
    throw new IllegalStateException("Unable to get settings in time");
  }

  public static Map<String, StandaloneRuleConfigDto> getStandaloneRuleConfigByKey(RulesConfiguration initialRulesConfiguration) {
    return getStandaloneRuleConfigByKey(initialRulesConfiguration.includedRules(), initialRulesConfiguration.excludedRules(), initialRulesConfiguration.ruleParameters());
  }

  private static Map<String, StandaloneRuleConfigDto> getStandaloneRuleConfigByKey(Collection<RuleKey> includedRules, Collection<RuleKey> excludedRules,
    Map<RuleKey, Map<String, String>> ruleParameters) {
    var standaloneRuleConfigByKey = new HashMap<String, StandaloneRuleConfigDto>();
    includedRules.forEach(ruleKey -> addRuleToConfig(ruleKey, ruleParameters, standaloneRuleConfigByKey, true));
    excludedRules.forEach(ruleKey -> addRuleToConfig(ruleKey, ruleParameters, standaloneRuleConfigByKey, false));
    return standaloneRuleConfigByKey;
  }

  private static void addRuleToConfig(RuleKey ruleKey, Map<RuleKey, Map<String, String>> ruleParameters,
    Map<String, StandaloneRuleConfigDto> standaloneRuleConfigByKey, boolean isActive) {
    var params = ruleParameters.get(ruleKey);
    standaloneRuleConfigByKey.put(ruleKey.toString(), new StandaloneRuleConfigDto(isActive, params != null ? params : Map.of()));
  }

  public void didChangeConfiguration() {
    executor.execute(() -> {
      try {
        var workspaceSettingsMap = requestSonarLintAndOmnisharpConfigurationAsync(null).get(1, TimeUnit.MINUTES);
        var newWorkspaceSettings = parseSettings(workspaceSettingsMap);
        var serverConnections = newWorkspaceSettings.getServerConnections();
        var newDefaultFolderSettings = parseFolderSettings(workspaceSettingsMap, null, serverConnections);
        var previous = loadedSettings.getAndSet(new LoadedSettings(newWorkspaceSettings, newDefaultFolderSettings));

        // Count down the latch immediately after settings are set to allow getCurrentSettings() calls
        // from listeners and other components
        firstLoadFinished.countDown();

        var oldWorkspaceSettings = previous != null ? previous.workspace() : null;
        var oldDefaultFolderSettings = previous != null ? previous.defaultFolder() : null;
        notifyChangeClientNodeJsPathIfNeeded(oldWorkspaceSettings, newWorkspaceSettings);
        notifyAutomaticAnalysisEnablementChangeIfNeeded(oldWorkspaceSettings, newWorkspaceSettings);
        backendServiceFacade.getBackendService().didChangeConnections(serverConnections);
        backendServiceFacade.getBackendService().updateStandaloneRulesConfiguration(getStandaloneRuleConfigByKey(
          newWorkspaceSettings.getIncludedRules(), newWorkspaceSettings.getExcludedRules(), newWorkspaceSettings.getRuleParameters()));

        foldersManager.getAll().forEach(f -> updateWorkspaceFolderSettings(f, true, () -> serverConnections));
        foldersManager.initialized();
        notifyListeners(newWorkspaceSettings, oldWorkspaceSettings, newDefaultFolderSettings, oldDefaultFolderSettings);
      } catch (InterruptedException e) {
        interrupted(e, logOutput);
      } catch (Exception e) {
        logOutput.errorWithStackTrace("Unable to update configuration.", e);
      } finally {
        // Release readers after a failed first load so they can handle unavailable settings.
        firstLoadFinished.countDown();
        client.settingsApplied();
      }
    });
  }

  private void notifyChangeClientNodeJsPathIfNeeded(@Nullable WorkspaceSettings oldWorkspaceSettings, WorkspaceSettings newWorkspaceSettings) {
    var hasNodeJsPathChanged = oldWorkspaceSettings != null && !Objects.equals(oldWorkspaceSettings.pathToNodeExecutable(), newWorkspaceSettings.pathToNodeExecutable());
    if (hasNodeJsPathChanged) {
      backendServiceFacade.getBackendService().didChangeClientNodeJsPath(new DidChangeClientNodeJsPathParams(Path.of(newWorkspaceSettings.pathToNodeExecutable())));
    }
  }

  private void notifyAutomaticAnalysisEnablementChangeIfNeeded(@Nullable WorkspaceSettings oldWorkspaceSettings, WorkspaceSettings newWorkspaceSettings) {
    var hasAutomaticAnalysisChanged = oldWorkspaceSettings != null && !Objects.equals(oldWorkspaceSettings.isAutomaticAnalysis(), newWorkspaceSettings.isAutomaticAnalysis());
    if (hasAutomaticAnalysisChanged) {
      backendServiceFacade.getBackendService().didChangeAutomaticAnalysisSetting(newWorkspaceSettings.isAutomaticAnalysis());
    }
  }

  private void notifyAnalyzerPropertiesChangeIfNeeded(@Nullable WorkspaceFolderSettings oldDefaultSettings,
    WorkspaceFolderSettings newDefaultSettings, String configurationScopeId) {
    var hasAnalyzerPropertiesChanged = oldDefaultSettings != null && !Objects.equals(oldDefaultSettings.getAnalyzerProperties(), newDefaultSettings.getAnalyzerProperties());
    var hasPathToCompileCommandsChanged = oldDefaultSettings != null
      && !Objects.equals(oldDefaultSettings.getPathToCompileCommands(), newDefaultSettings.getPathToCompileCommands());
    if (hasPathToCompileCommandsChanged) {
      backendServiceFacade.getBackendService().didChangePathToCompileCommands(configurationScopeId, newDefaultSettings.getPathToCompileCommands());
    }
    if (hasAnalyzerPropertiesChanged || hasPathToCompileCommandsChanged) {
      backendServiceFacade.getBackendService().didSetUserAnalysisProperties(configurationScopeId, newDefaultSettings.getAnalyzerProperties());
    }
  }

  private void notifyListeners(WorkspaceSettings newWorkspaceSettings, WorkspaceSettings oldWorkspaceSettings, WorkspaceFolderSettings newDefaultFolderSettings,
    WorkspaceFolderSettings oldDefaultFolderSettings) {
    if (!Objects.equals(oldWorkspaceSettings, newWorkspaceSettings)) {
      logOutput.debug(format("Global settings updated: %s", newWorkspaceSettings));
      globalListeners.forEach(l -> l.onChange(oldWorkspaceSettings, newWorkspaceSettings));
    }
    if (!Objects.equals(oldDefaultFolderSettings, newDefaultFolderSettings)) {
      logOutput.debug(format("Default settings updated: %s", newDefaultFolderSettings));
      notifyAnalyzerPropertiesChangeIfNeeded(oldDefaultFolderSettings, newDefaultFolderSettings, ROOT_CONFIGURATION_SCOPE);
      folderListeners.forEach(l -> l.onChange(null, oldDefaultFolderSettings, newDefaultFolderSettings));
    }
  }

  // Visible for testing
  CompletableFuture<Map<String, Object>> requestSonarLintAndOmnisharpConfigurationAsync(@Nullable URI uri) {
    if (uri != null) {
      logOutput.debug(format("Fetching configuration for folder '%s'", uri));
    } else {
      logOutput.debug("Fetching global configuration");
    }
    var params = new ConfigurationParams();
    var sonarLintConfigurationItem = getConfigurationItem(SONARLINT_CONFIGURATION_NAMESPACE, uri);
    var defaultSolutionItem = getConfigurationItem(DOTNET_DEFAULT_SOLUTION_PATH, uri);
    var modernDotnetItem = getConfigurationItem(OMNISHARP_USE_MODERN_NET, uri);
    var loadProjectsOnDemandItem = getConfigurationItem(OMNISHARP_LOAD_PROJECT_ON_DEMAND, uri);
    var projectLoadTimeoutItem = getConfigurationItem(OMNISHARP_PROJECT_LOAD_TIMEOUT, uri);
    var filesExcludes = getConfigurationItem(VSCODE_FILE_EXCLUDES, uri);

    params.setItems(List.of(sonarLintConfigurationItem, defaultSolutionItem, modernDotnetItem, loadProjectsOnDemandItem, projectLoadTimeoutItem, filesExcludes));

    return client.configuration(params)
      .handle((r, t) -> logIfConfigurationNotFound(r, t, uri))
      .thenApply(response -> parseConfigurationResponse(params, uri, response));
  }

  private List<Object> logIfConfigurationNotFound(@Nullable List<Object> response, @Nullable Throwable throwable, @Nullable URI uri) {
    if (throwable != null) {
      logOutput.error(format("Unable to fetch configuration of folder %s %s", uri != null ? uri.toString() : "null", throwable.getMessage()));
    }
    return response;
  }

  private static Map<String, Object> parseConfigurationResponse(ConfigurationParams params, @Nullable URI uri, @Nullable List<Object> response) {
    if (response != null) {
      var settingsMap = new HashMap<String, Object>();
      for (var i = 0; i < response.size(); i++) {
        var value = response.get(i);
        if (JsonNull.INSTANCE.equals(value)) {
          continue;
        }
        settingsMap.put(params.getItems().get(i).getSection(), value);
      }
      if (!settingsMap.isEmpty()) {
        var updatedProperties = updateProperties(uri, settingsMap);
        updatedProperties.putAll(Utils.parseToMap(settingsMap.get(SONARLINT_CONFIGURATION_NAMESPACE)));
        updatedProperties.remove(SONARLINT_CONFIGURATION_NAMESPACE);
        return updatedProperties;
      }
    }
    return Collections.emptyMap();
  }

  static Map<String, Object> updateProperties(@Nullable URI workspaceUri, Map<String, Object> settingsMap) {
    var sonarLintSettingsMap = Utils.parseToMap(settingsMap.get(SONARLINT_CONFIGURATION_NAMESPACE));
    var analyzerProperties = (Map<String, String>) (sonarLintSettingsMap == null ? Maps.newHashMap() : sonarLintSettingsMap.getOrDefault(ANALYZER_PROPERTIES, Maps.newHashMap()));
    var analysisExcludes = getStringValue(settingsMap, ANALYSIS_EXCLUDES, "");
    forceIgnoreRazorFiles(analyzerProperties);
    var solutionRelativePath = getStringValue(settingsMap, DOTNET_DEFAULT_SOLUTION_PATH, "");
    if (!solutionRelativePath.isEmpty() && workspaceUri != null) {
      // uri: file:///Users/me/Documents/Sonar/roslyn
      // solutionPath: Roslyn.sln
      // we want: /Users/me/Documents/Sonar/roslyn/Roslyn.sln
      try {
        analyzerProperties.put("sonar.cs.internal.solutionPath", Path.of(workspaceUri).resolve(solutionRelativePath).toAbsolutePath().toString());
      } catch (InvalidPathException e) {
        analyzerProperties.put("sonar.cs.internal.solutionPath", "");
      }
    }
    analyzerProperties.put("sonar.cs.internal.useNet6", getStringValue(settingsMap, OMNISHARP_USE_MODERN_NET, "true"));
    analyzerProperties.put("sonar.cs.internal.loadProjectOnDemand", getStringValue(settingsMap, OMNISHARP_LOAD_PROJECT_ON_DEMAND, "false"));
    analyzerProperties.put("sonar.cs.internal.loadProjectsTimeout", getStringValue(settingsMap, OMNISHARP_PROJECT_LOAD_TIMEOUT, "60"));
    settingsMap.put(ANALYZER_PROPERTIES, analyzerProperties);
    settingsMap.put(ANALYSIS_EXCLUDES, addVscodeExcludesToSonarLintExcludes(analysisExcludes, settingsMap));

    return settingsMap;
  }

  private static String getStringValue(Map<String, Object> settingsMap, String key, String defaultValue) {
    String finalValue;
    try {
      var string = new Gson().fromJson((JsonElement) settingsMap.get(key), String.class);
      finalValue = string == null || string.isEmpty() ? defaultValue : string;
    } catch (JsonParseException e) {
      finalValue = defaultValue;
    }
    return finalValue;
  }

  private static String addVscodeExcludesToSonarLintExcludes(String sonarLintExcludes, Map<String, Object> settingsMap) {
    var vscodeFilesExcludeMap = Utils.parseToMap(settingsMap.getOrDefault(VSCODE_FILE_EXCLUDES, new JsonObject()));
    var globPatterns = new StringBuilder();
    assert vscodeFilesExcludeMap != null;
    for (var entry : vscodeFilesExcludeMap.entrySet()) {
      try {
        var excluded = entry.getValue().equals(true);
        if (excluded) {
          globPatterns.append(entry.getKey()).append(",");
        }
      } catch (ClassCastException e) {
        // ignore
      }
    }
    var resultingStringWithTrailingComma = sonarLintExcludes.isBlank() ? globPatterns.toString() : sonarLintExcludes.concat(",").concat(globPatterns.toString());
    return resultingStringWithTrailingComma.isBlank() ? "" : resultingStringWithTrailingComma.substring(0, resultingStringWithTrailingComma.length() - 1);
  }

  private static void forceIgnoreRazorFiles(Map<String, String> analyzerProperties) {
    if (analyzerProperties.containsKey(SONAR_CS_FILE_SUFFIXES)) {
      var currentSetting = analyzerProperties.get(SONAR_CS_FILE_SUFFIXES);
      if (currentSetting.contains(".razor")) {
        var suffixes = currentSetting.split(",");
        var newSetting = stream(suffixes)
          .filter(suffix -> !suffix.contains(".razor"))
          .collect(Collectors.joining(","));
        analyzerProperties.put(SONAR_CS_FILE_SUFFIXES, newSetting);
      }
    } else {
      analyzerProperties.put(SONAR_CS_FILE_SUFFIXES, ".cs");
    }
  }

  static ConfigurationItem getConfigurationItem(String section, @Nullable URI uri) {
    var configItem = new ConfigurationItem();
    configItem.setSection(section);
    if (uri != null) {
      configItem.setScopeUri(uri.toString());
    }
    return configItem;
  }

  private void updateWorkspaceFolderSettings(WorkspaceFolderWrapper f, boolean notifyOnChange,
    Supplier<Map<String, ServerConnectionSettings>> serverConnectionsSupplier) {
    try {
      var folderSettingsMap = requestSonarLintAndOmnisharpConfigurationAsync(f.getUri()).get();
      var newSettings = parseFolderSettings(folderSettingsMap, f.getUri(), serverConnectionsSupplier.get());
      var old = f.getRawSettings();
      if (!Objects.equals(old, newSettings)) {
        f.setSettings(newSettings);
        logOutput.debug(format("Workspace folder '%s' configuration updated: %s", f, newSettings));
        if (notifyOnChange) {
          folderListeners.forEach(l -> l.onChange(f, old, newSettings));
        }
        notifyAnalyzerPropertiesChangeIfNeeded(old, newSettings, f.getUri().toString());
      }
    } catch (InterruptedException e) {
      interrupted(e, logOutput);
    } catch (Exception e) {
      logOutput.errorWithStackTrace("Unable to update configuration of folder " + f.getUri(), e);
    } finally {
      if (!notifyOnChange) {
        client.settingsApplied();
      }
    }
  }

  private WorkspaceSettings parseSettings(Map<String, Object> params) {
    var disableTelemetry = (Boolean) params.getOrDefault(DISABLE_TELEMETRY, false);
    var pathToNodeExecutable = (String) params.get(PATH_TO_NODE_EXECUTABLE);
    var focusOnNewCode = (Boolean) params.getOrDefault(FOCUS_ON_NEW_CODE, false);
    var automaticAnalysis = (Boolean) params.getOrDefault(AUTOMATIC_ANALYSIS, true);
    var labsEnabled = (Boolean) params.getOrDefault(IDE_LABS_ENABLED, false);
    var analysisExcludesStandalone = (String) params.getOrDefault(ANALYSIS_EXCLUDES, "");
    var serverConnections = parseServerConnections(params);
    @SuppressWarnings("unchecked")
    var rulesConfiguration = RulesConfiguration.parse(((Map<String, Object>) params.getOrDefault(RULES, Collections.emptyMap())));
    @SuppressWarnings("unchecked")
    var consoleParams = ((Map<String, Object>) params.getOrDefault(OUTPUT, Collections.emptyMap()));
    var showVerboseLogs = (Boolean) consoleParams.getOrDefault(SHOW_VERBOSE_LOGS, false);
    return new WorkspaceSettings(disableTelemetry, serverConnections, rulesConfiguration.excludedRules(), rulesConfiguration.includedRules(), rulesConfiguration.ruleParameters(),
      showVerboseLogs, pathToNodeExecutable, focusOnNewCode, automaticAnalysis, analysisExcludesStandalone, labsEnabled);
  }

  private Map<String, ServerConnectionSettings> parseServerConnections(Map<String, Object> params) {
    @SuppressWarnings("unchecked")
    var connectedModeMap = (Map<String, Object>) params.getOrDefault("connectedMode", Collections.emptyMap());
    var serverConnections = new HashMap<String, ServerConnectionSettings>();
    parseDeprecatedServerEntries(connectedModeMap, serverConnections);
    @SuppressWarnings("unchecked")
    var connectionsMap = (Map<String, Object>) connectedModeMap.getOrDefault("connections", Collections.emptyMap());
    parseSonarQubeConnections(connectionsMap, serverConnections);
    parseSonarCloudConnections(connectionsMap, serverConnections);
    return serverConnections;
  }

  private void parseDeprecatedServerEntries(Map<String, Object> connectedModeMap, Map<String, ServerConnectionSettings> serverConnections) {
    @SuppressWarnings("unchecked")
    var deprecatedServersEntries = (List<Map<String, Object>>) connectedModeMap.getOrDefault("servers", Collections.emptyList());
    deprecatedServersEntries.forEach(m -> {
      if (checkRequiredAttribute(m, "server", SERVER_ID, SERVER_URL, TOKEN)) {
        var connectionId = (String) m.get(SERVER_ID);
        var url = (String) m.get(SERVER_URL);
        var token = (String) m.get(TOKEN);
        var organization = (String) m.get(ORGANIZATION_KEY);
        var region = (String) m.getOrDefault(REGION_KEY, SonarCloudRegion.EU.name());
        var connectionSettings = new ServerConnectionSettings(connectionId, url, token, organization, false, parseRegion(region));
        addIfUniqueConnectionId(serverConnections, connectionId, connectionSettings);
      }
    });
  }

  private void parseSonarQubeConnections(Map<String, Object> connectionsMap, Map<String, ServerConnectionSettings> serverConnections) {
    @SuppressWarnings("unchecked")
    var sonarqubeEntries = (List<Map<String, Object>>) connectionsMap.getOrDefault("sonarqube", Collections.emptyList());
    sonarqubeEntries.forEach(m -> {
      if (checkRequiredAttribute(m, "SonarQube server", SERVER_URL)) {
        var connectionId = defaultIfBlank((String) m.get(CONNECTION_ID), DEFAULT_CONNECTION_ID);
        var url = (String) m.get(SERVER_URL);
        var token = getTokenFromClient(url);
        var disableNotifications = (Boolean) m.getOrDefault(DISABLE_NOTIFICATIONS, false);
        var connectionSettings = new ServerConnectionSettings(connectionId, url, token, null, disableNotifications, null);
        addIfUniqueConnectionId(serverConnections, connectionId, connectionSettings);
      }
    });
  }

  public Map<String, ServerConnectionSettings> parseSonarQubeConnectionsWithoutToken(Map<String, Object> connectionsMap) {
    var serverConnections = new HashMap<String, ServerConnectionSettings>();
    @SuppressWarnings("unchecked")
    var sonarqubeEntries = (List<Map<String, Object>>) connectionsMap.getOrDefault("sonarqube", Collections.emptyList());
    sonarqubeEntries.forEach(m -> {
      if (checkRequiredAttribute(m, "SonarQube server", SERVER_URL)) {
        var connectionId = defaultIfBlank((String) m.get(CONNECTION_ID), DEFAULT_CONNECTION_ID);
        var url = (String) m.get(SERVER_URL);
        var disableNotifications = (Boolean) m.getOrDefault(DISABLE_NOTIFICATIONS, false);
        var connectionSettings = new ServerConnectionSettings(connectionId, url, null, null, disableNotifications, null);
        addIfUniqueConnectionId(serverConnections, connectionId, connectionSettings);
      }
    });
    return serverConnections;
  }

  private void parseSonarCloudConnections(Map<String, Object> connectionsMap, Map<String, ServerConnectionSettings> serverConnections) {
    @SuppressWarnings("unchecked")
    var sonarcloudEntries = (List<Map<String, Object>>) connectionsMap.getOrDefault("sonarcloud", Collections.emptyList());
    sonarcloudEntries.forEach(m -> {

      if (checkRequiredAttribute(m, "SonarCloud", ORGANIZATION_KEY)) {
        var connectionId = defaultIfBlank((String) m.get(CONNECTION_ID), DEFAULT_CONNECTION_ID);
        var organizationKey = (String) m.get(ORGANIZATION_KEY);
        var disableNotifs = (Boolean) m.getOrDefault(DISABLE_NOTIFICATIONS, false);
        var region = (String) m.getOrDefault(REGION_KEY, SonarCloudRegion.EU.name());
        var token = getTokenFromClient(region + "_" + organizationKey);
        var parsedRegion = parseRegion(region);
        addIfUniqueConnectionId(serverConnections, connectionId,
          new ServerConnectionSettings(connectionId,
            ServerConnectionSettings.getSonarCloudUrl(parsedRegion),
            token, organizationKey, disableNotifs, parsedRegion));
      }
    });
  }

  public Map<String, ServerConnectionSettings> parseSonarCloudConnectionsWithoutToken(Map<String, Object> connectionsMap) {
    var serverConnections = new HashMap<String, ServerConnectionSettings>();
    @SuppressWarnings("unchecked")
    var sonarcloudEntries = (List<Map<String, Object>>) connectionsMap.getOrDefault("sonarcloud", Collections.emptyList());
    sonarcloudEntries.forEach(m -> {
      if (checkRequiredAttribute(m, "SonarCloud", ORGANIZATION_KEY)) {
        var connectionId = defaultIfBlank((String) m.get(CONNECTION_ID), DEFAULT_CONNECTION_ID);
        var organizationKey = (String) m.get(ORGANIZATION_KEY);
        var disableNotifs = (Boolean) m.getOrDefault(DISABLE_NOTIFICATIONS, false);
        var region = (String) m.getOrDefault(REGION_KEY, SonarCloudRegion.EU.name());
        var parsedRegion = parseRegion(region);
        addIfUniqueConnectionId(serverConnections, connectionId,
          new ServerConnectionSettings(connectionId,
            ServerConnectionSettings.getSonarCloudUrl(parsedRegion),
            null, organizationKey, disableNotifs, parsedRegion));
      }
    });
    return serverConnections;
  }

  SonarCloudRegion parseRegion(String region) {
    try {
      return SonarCloudRegion.valueOf(region);
    } catch (IllegalArgumentException e) {
      logOutput.error(format("Unknown SonarQube Cloud region '%s'. Using default region '%s'", region, SonarCloudRegion.EU.name()));
      return SonarCloudRegion.EU;
    }
  }

  private String getTokenFromClient(String serverUrlOrOrganization) {
    try {
      return client.getTokenForServer(serverUrlOrOrganization).get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      logOutput.errorWithStackTrace("Can't get token for server " + serverUrlOrOrganization, e);
      return null;
    } catch (ExecutionException e) {
      logOutput.errorWithStackTrace("Can't get token for server " + serverUrlOrOrganization, e);
      return null;
    }
  }

  public boolean checkRequiredAttribute(Map<String, Object> map, String label, String... requiredAttributes) {
    var missing = stream(requiredAttributes).filter(att -> isBlank((String) map.get(att))).toList();
    if (!missing.isEmpty()) {
      logOutput.error(format("Incomplete %s connection configuration. Required parameters must not be blank: %s.", label, String.join(",", missing)));
      return false;
    }
    return true;
  }

  private void addIfUniqueConnectionId(Map<String, ServerConnectionSettings> serverConnections, String connectionId, ServerConnectionSettings connectionSettings) {
    if (serverConnections.containsKey(connectionId)) {
      if (DEFAULT_CONNECTION_ID.equals(connectionId)) {
        logOutput.error("Please specify a unique 'connectionId' in your settings for each of the SonarQube (Server, Cloud) connections.");
      } else {
        logOutput.error(format("Multiple server connections with the same identifier '%s'. Fix your settings.", connectionId));
      }
    } else {
      serverConnections.put(connectionId, connectionSettings);
    }
  }

  private WorkspaceFolderSettings parseFolderSettings(Map<String, Object> params, @Nullable URI workspaceFolderUri,
    Map<String, ServerConnectionSettings> serverConnections) {
    var testFilePattern = (String) params.get(TEST_FILE_PATTERN);
    var pathToCompileCommands = (String) params.get(PATH_TO_COMPILE_COMMANDS);
    var analyzerProperties = (Map<String, String>) params.getOrDefault(ANALYZER_PROPERTIES, Map.of());
    String connectionId = null;
    String projectKey = null;
    @SuppressWarnings("unchecked")
    var connectedModeMap = (Map<String, Object>) params.getOrDefault("connectedMode", Collections.emptyMap());
    if (connectedModeMap.containsKey(PROJECT)) {
      @SuppressWarnings("unchecked")
      var projectBinding = (Map<String, String>) connectedModeMap.get(PROJECT);
      // params.connectedMode.project is present but empty when there is no project binding
      if (!projectBinding.isEmpty()) {
        projectKey = projectBinding.get("projectKey");
        connectionId = projectBinding.getOrDefault(SERVER_ID, projectBinding.get(CONNECTION_ID));
        if (isBlank(connectionId)) {
          if (serverConnections.isEmpty()) {
            logOutput.error("No SonarQube (Server, Cloud) connections defined for your binding. Please update your settings.");
          } else if (serverConnections.size() == 1) {
            connectionId = serverConnections.keySet().iterator().next();
          } else {
            logOutput.error(format("Multiple connections defined in your settings. Please specify a 'connectionId' in your binding with one of [%s] to disambiguate.",
              String.join(",", serverConnections.keySet())));
            connectionId = null;
          }
        } else if (!serverConnections.containsKey(connectionId)) {
          logOutput.error(format("No SonarQube (Server, Cloud) connections defined for your binding with id '%s'. Please update your settings.", connectionId));
        }
      }
    }
    pathToCompileCommands = substituteWorkspaceFolderVariable(workspaceFolderUri, pathToCompileCommands);
    return new WorkspaceFolderSettings(connectionId, projectKey, analyzerProperties, testFilePattern, pathToCompileCommands);
  }

  @CheckForNull
  private String substituteWorkspaceFolderVariable(@Nullable URI workspaceFolderUri, @Nullable String pathToCompileCommands) {
    if (pathToCompileCommands == null) {
      return null;
    }
    if (!pathToCompileCommands.contains(WORKSPACE_FOLDER_VARIABLE)) {
      return pathToCompileCommands;
    }
    if (!pathToCompileCommands.startsWith(WORKSPACE_FOLDER_VARIABLE)) {
      logOutput.error("Variable ${workspaceFolder} for sonarlint.pathToCompileCommands should be the prefix.");
      return pathToCompileCommands;
    }
    if (workspaceFolderUri == null) {
      logOutput.warn("Using ${workspaceFolder} variable in sonarlint.pathToCompileCommands is only supported for files in the workspace");
      return pathToCompileCommands;
    }
    if (!Utils.uriHasFileScheme(workspaceFolderUri)) {
      logOutput.error("Workspace folder is not in local filesystem, analysis not supported.");
      return null;
    }
    var workspacePath = Paths.get(workspaceFolderUri);
    var pathWithoutWorkspaceFolderPrefix = pathToCompileCommands.substring(WORKSPACE_FOLDER_VARIABLE.length());
    String pathWithoutLeadingSlash = removePossibleLeadingSlash(pathWithoutWorkspaceFolderPrefix);
    return workspacePath.resolve(pathWithoutLeadingSlash).toString();
  }

  private static String removePossibleLeadingSlash(String path) {
    if (path.startsWith("/") || path.startsWith("\\")) {
      return path.substring(1);
    }
    return path;
  }

  public void addListener(WorkspaceSettingsChangeListener listener) {
    globalListeners.add(listener);
  }

  public void addListener(WorkspaceFolderSettingsChangeListener listener) {
    folderListeners.add(listener);
  }

  @Override
  public void added(WorkspaceFolderWrapper added) {
    executor.execute(() -> updateWorkspaceFolderSettings(added, false, () -> getCurrentSettings().getServerConnections()));
  }

  public void shutdown() {
    Utils.shutdownAndAwait(executor, true);
  }

  @CheckForNull
  public ServerConnectionSettings connectionOf(@Nullable String maybeConnectionId) {
    var connectionId = connectionIdOrDefault(maybeConnectionId);
    var serverConnectionSettings = getCurrentSettings().getServerConnections().get(connectionId);
    if (serverConnectionSettings == null) {
      logOutput.error(format("The specified connection id '%s' doesn't exist.", connectionId));
      return null;
    }
    return serverConnectionSettings;
  }

  public static String connectionIdOrDefault(@Nullable String connectionId) {
    return connectionId == null ? DEFAULT_CONNECTION_ID : connectionId;
  }

}
