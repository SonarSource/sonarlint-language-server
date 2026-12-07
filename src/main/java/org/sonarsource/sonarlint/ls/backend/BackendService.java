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
package org.sonarsource.sonarlint.ls.backend;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.annotation.CheckForNull;
import javax.annotation.Nullable;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.MessageType;
import org.sonarsource.sonarlint.core.rpc.protocol.SonarLintRpcServer;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.GetAiIntegrationStateParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.GetAiIntegrationStateResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationInspectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationInspectionResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationUpdateParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationUpdatePlanResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareAuthenticateCliCommandParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareCliCommandResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareIntegrateCliCommandParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.UninstallCliResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.AnalyzeFileListParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.AnalyzeFullProjectParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.AnalyzeVCSChangedFilesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.DidChangeAnalysisPropertiesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.DidChangeAutomaticAnalysisSettingParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.DidChangeClientNodeJsPathParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.DidChangePathToCompileCommandsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.ForceAnalyzeResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.GetSupportedFilePatternsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.GetSupportedFilePatternsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetBindingSuggestionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetSharedConnectedModeConfigFileParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetSharedConnectedModeConfigFileResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.branch.DidVcsRepositoryChangeParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.branch.GetMatchedSonarProjectBranchParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.branch.GetMatchedSonarProjectBranchResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.binding.BindingConfigurationDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.binding.DidUpdateBindingParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.scope.ConfigurationScopeDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.scope.DidAddConfigurationScopesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.scope.DidRemoveConfigurationScopeParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetConnectionSuggestionsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetMCPServerConfigurationParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetMCPServerConfigurationResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.auth.HelpGenerateUserTokenParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.auth.HelpGenerateUserTokenResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.common.TransientSonarCloudConnectionDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.common.TransientSonarQubeConnectionDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.config.DidChangeCredentialsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.config.DidUpdateConnectionsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.config.SonarCloudConnectionConfigurationDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.config.SonarQubeConnectionConfigurationDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.org.ListUserOrganizationsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.org.ListUserOrganizationsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.FuzzySearchProjectsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.FuzzySearchProjectsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.GetAllProjectsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.GetAllProjectsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.GetProjectNamesByKeyParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.GetProjectNamesByKeyResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.validate.ValidateConnectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.validate.ValidateConnectionResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.file.DidCloseFileParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.file.DidOpenFileParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.file.DidUpdateFileSystemParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.ChangeHotspotStatusParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.CheckLocalDetectionSupportedParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.CheckLocalDetectionSupportedResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.CheckStatusChangePermittedParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.CheckStatusChangePermittedResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.OpenHotspotInBrowserParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.initialize.InitializeParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.log.LogLevel;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.log.SetLogLevelParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.AddIssueCommentParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.ChangeIssueStatusParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.GetEffectiveIssueDetailsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.GetEffectiveIssueDetailsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.ReopenAllIssuesForFileParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.ReopenAllIssuesForFileResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.labs.JoinIdeLabsProgramParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.labs.JoinIdeLabsProgramResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.GetPluginStatusesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.GetPluginStatusesResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.RetryDownloadParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.SetStandaloneEnabledLanguagesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.newcode.GetNewCodeDefinitionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.newcode.GetNewCodeDefinitionResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.remediation.aicodefix.SuggestFixParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.remediation.aicodefix.SuggestFixResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.GetEffectiveRuleDetailsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.GetEffectiveRuleDetailsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.GetStandaloneRuleDescriptionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.GetStandaloneRuleDescriptionResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.ListAllStandaloneRulesDefinitionsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.StandaloneRuleConfigDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.rules.UpdateStandaloneRulesConfigurationParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.ChangeDependencyRiskStatusParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.OpenDependencyRiskInBrowserParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.telemetry.GetStatusResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.telemetry.TelemetryRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.tracking.ListAllParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.tracking.ListAllResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.client.binding.GetBindingSuggestionsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.client.connection.GetConnectionSuggestionsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.common.ClientFileDto;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Either;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.core.rpc.protocol.common.SonarCloudRegion;
import org.sonarsource.sonarlint.core.rpc.protocol.common.TokenDto;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer;
import org.sonarsource.sonarlint.ls.connected.ProjectBinding;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;
import org.sonarsource.sonarlint.ls.settings.ServerConnectionSettings;
import org.sonarsource.sonarlint.ls.util.EnumLabelsMapper;

public class BackendService {

  public static final String ROOT_CONFIGURATION_SCOPE = "<root>";
  private static final int INIT_TIMEOUT_SECONDS = 60;

  private final SonarLintRpcServer backend;
  private final LanguageClientLogger logOutput;
  private final SonarLintExtendedLanguageClient client;

  public BackendService(SonarLintRpcServer backend, LanguageClientLogger logOutput, SonarLintExtendedLanguageClient client) {
    this.backend = backend;
    this.logOutput = logOutput;
    this.client = client;
  }

  public void initialize(InitializeParams backendInitParams) {
    try {
      backend.initialize(backendInitParams).get(INIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException("Could not initialize SonarLint Backend", e);
    } catch (TimeoutException e) {
      throw new IllegalStateException("Could not initialize SonarLint Backend in time", e);
    }
  }

  public void syncBackendLogLevel(LogLevel level) {
    backend.getLogService().setLogLevel(new SetLogLevelParams(level));
  }

  public void openHotspotInBrowser(OpenHotspotInBrowserParams params) {
    backend.getHotspotService().openHotspotInBrowser(params);
  }

  public void didChangeConnections(Map<String, ServerConnectionSettings> connections) {
    var scConnections = extractSonarCloudConnections(connections);
    var sqConnections = extractSonarQubeConnections(connections);
    var params = new DidUpdateConnectionsParams(sqConnections, scConnections);
    backend.getConnectionService().didUpdateConnections(params);
  }

  public void didChangeCredentials(String connectionId) {
    var params = new DidChangeCredentialsParams(connectionId);
    backend.getConnectionService().didChangeCredentials(params);
  }

  public static List<SonarQubeConnectionConfigurationDto> extractSonarQubeConnections(Map<String, ServerConnectionSettings> connections) {
    return connections.entrySet().stream()
      .filter(it -> !it.getValue().isSonarCloudAlias())
      .map(it -> new SonarQubeConnectionConfigurationDto(it.getKey(), it.getValue().getServerUrl(), it.getValue().isSmartNotificationsDisabled()))
      .toList();
  }

  public static List<SonarCloudConnectionConfigurationDto> extractSonarCloudConnections(Map<String, ServerConnectionSettings> connections) {
    return connections.entrySet().stream()
      .filter(it -> it.getValue().isSonarCloudAlias())
      .map(it -> new SonarCloudConnectionConfigurationDto(it.getKey(), it.getValue().getOrganizationKey(),
        it.getValue().getRegion() != null ? it.getValue().getRegion() : SonarCloudRegion.EU, it.getValue().isSmartNotificationsDisabled()))
      .toList();
  }

  private static BindingConfigurationDto toBindingConfigurationDto(@Nullable ProjectBinding binding, boolean bindingSuggestionDisabled) {
    if (binding != null) {
      return new BindingConfigurationDto(binding.connectionId(), binding.projectKey(), true);
    }
    return new BindingConfigurationDto(null, null, bindingSuggestionDisabled);
  }

  public void removeConfigurationScope(String configScopeId) {
    var params = new DidRemoveConfigurationScopeParams(configScopeId);
    backend.getConfigurationService().didRemoveConfigurationScope(params);
  }

  public void bind(String configScopeId, ProjectBinding binding) {
    updateBinding(new DidUpdateBindingParams(configScopeId, toBindingConfigurationDto(binding, true)));
  }

  public void unbind(String configScopeId, boolean bindingSuggestionDisabled) {
    updateBinding(new DidUpdateBindingParams(configScopeId, toBindingConfigurationDto(null, bindingSuggestionDisabled)));
  }

  private void updateBinding(DidUpdateBindingParams params) {
    backend.getConfigurationService().didUpdateBinding(params);
  }

  public void addConfigurationScope(String configScopeId, String parentScopeId, String name, @Nullable ProjectBinding binding,
    boolean bindable, boolean bindingSuggestionDisabled) {
    var scope = new ConfigurationScopeDto(configScopeId, parentScopeId, bindable, name, toBindingConfigurationDto(binding, bindingSuggestionDisabled));
    addConfigurationScopes(new DidAddConfigurationScopesParams(List.of(scope)));
  }

  void addConfigurationScopes(DidAddConfigurationScopesParams params) {
    backend.getConfigurationService().didAddConfigurationScopes(params);
  }

  public CompletableFuture<GetEffectiveRuleDetailsResponse> getEffectiveRuleDetails(String configScopeId, String ruleKey, String ruleContextKey) {
    var params = new GetEffectiveRuleDetailsParams(configScopeId, ruleKey, ruleContextKey);
    return getRuleDetails(params);
  }

  public CompletableFuture<CheckLocalDetectionSupportedResponse> checkLocalDetectionSupported(String folderUri) {
    var params = new CheckLocalDetectionSupportedParams(folderUri);
    return backend.getHotspotService().checkLocalDetectionSupported(params)
      .exceptionally(e -> new CheckLocalDetectionSupportedResponse(false, e.getMessage()));
  }

  public CompletableFuture<Void> shutdown() {
    return backend.shutdown();
  }

  public CompletableFuture<GetEffectiveRuleDetailsResponse> getRuleDetails(GetEffectiveRuleDetailsParams params) {
    return backend.getRulesService().getEffectiveRuleDetails(params);
  }

  public void updateStandaloneRulesConfiguration(Map<String, StandaloneRuleConfigDto> ruleConfigByKey) {
    var params = new UpdateStandaloneRulesConfigurationParams(ruleConfigByKey);
    backend.getRulesService().updateStandaloneRulesConfiguration(params);
  }

  public CompletableFuture<GetStandaloneRuleDescriptionResponse> getStandaloneRuleDetails(String ruleKey) {
    var params = new GetStandaloneRuleDescriptionParams(ruleKey);
    return backend.getRulesService().getStandaloneRuleDetails(params);
  }

  public CompletableFuture<ListAllStandaloneRulesDefinitionsResponse> listAllStandaloneRulesDefinitions() {
    return backend.getRulesService().listAllStandaloneRulesDefinitions();
  }

  public CompletableFuture<GetSupportedFilePatternsResponse> getFilePatternsForAnalysis(GetSupportedFilePatternsParams params) {
    return backend.getAnalysisService().getSupportedFilePatterns(params);
  }

  public CompletableFuture<GetBindingSuggestionsResponse> getBindingSuggestion(GetBindingSuggestionParams params) {
    return backend.getBindingService().getBindingSuggestions(params);
  }

  public CompletableFuture<GetConnectionSuggestionsResponse> getConnectionSuggestions(GetConnectionSuggestionsParams params) {
    return backend.getConnectionService().getConnectionSuggestions(params);
  }

  public CompletableFuture<GetSharedConnectedModeConfigFileResponse> getSharedConnectedModeConfigFileContents(GetSharedConnectedModeConfigFileParams params) {
    return backend.getBindingService().getSharedConnectedModeConfigFileContents(params);
  }

  public CompletableFuture<GetMCPServerConfigurationResponse> getMCPServerConfiguration(GetMCPServerConfigurationParams params) {
    return backend.getConnectionService().getMCPServerConfiguration(params);
  }

  public CompletableFuture<GetAiIntegrationStateResponse> getIntegrationState(GetAiIntegrationStateParams params) {
    return backend.getAiAgentService().getIntegrationState(params);
  }

  public CompletableFuture<PrepareCliCommandResponse> prepareInstallCliCommand() {
    return backend.getAiAgentService().prepareInstallCommand();
  }

  public CompletableFuture<UninstallCliResponse> uninstallCli() {
    return backend.getAiAgentService().uninstallCli();
  }

  public CompletableFuture<PrepareCliCommandResponse> prepareAuthenticateCliCommand(PrepareAuthenticateCliCommandParams params) {
    return backend.getAiAgentService().prepareAuthenticateCommand(params);
  }

  public CompletableFuture<AuthenticateCliWithConnectionResponse> authenticateCliWithConnection(AuthenticateCliWithConnectionParams params) {
    return backend.getAiAgentService().authenticateCliWithConnection(params);
  }

  public CompletableFuture<PrepareCliCommandResponse> prepareIntegrateCliCommand(PrepareIntegrateCliCommandParams params) {
    return backend.getAiAgentService().prepareIntegrateCommand(params);
  }

  public CompletableFuture<McpConfigurationInspectionResponse> inspectMcpConfiguration(McpConfigurationInspectionParams params) {
    return backend.getAiAgentService().inspectMcpConfiguration(params);
  }

  public CompletableFuture<McpConfigurationUpdatePlanResponse> planMcpConfigurationUpdate(McpConfigurationUpdateParams params) {
    return backend.getAiAgentService().planMcpConfigurationUpdate(params);
  }

  public void didChangeClientNodeJsPath(DidChangeClientNodeJsPathParams params) {
    backend.getAnalysisService().didChangeClientNodeJsPath(params);
  }

  public CompletableFuture<SonarLintExtendedLanguageServer.CheckIssueStatusChangePermittedResponse> checkStatusChangePermitted(String connectionId, String issueKey) {
    return backend.getIssueService().checkStatusChangePermitted(
      new org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.CheckStatusChangePermittedParams(connectionId, issueKey))
      .thenApply(result -> new SonarLintExtendedLanguageServer.CheckIssueStatusChangePermittedResponse(result.isPermitted(),
        result.getNotPermittedReason(), result.getAllowedStatuses().stream().map(EnumLabelsMapper::resolutionStatusToLabel).toList()))
      .exceptionally(t -> {
        logOutput.errorWithStackTrace("Error getting issue status change permissions", t);
        client.logMessage(new MessageParams(MessageType.Error, "Could not get issue status change for issue \""
          + issueKey + "\". Look at the SonarQube for IDE output for details."));
        return null;
      });
  }

  public CompletableFuture<Void> changeIssueStatus(ChangeIssueStatusParams params) {
    return backend.getIssueService().changeStatus(params);
  }

  public CompletableFuture<Void> addIssueComment(AddIssueCommentParams params) {
    return backend.getIssueService().addComment(params)
      .exceptionally(t -> {
        logOutput.errorWithStackTrace("Error adding issue comment", t);
        client.showMessage(new MessageParams(MessageType.Error, "Could not add a new issue comment. Look at the SonarQube for IDE output for " +
          "details."));
        return null;
      });
  }

  public CompletableFuture<Void> changeHotspotStatus(ChangeHotspotStatusParams params) {
    return backend.getHotspotService().changeStatus(params);
  }

  public CompletableFuture<CheckStatusChangePermittedResponse> getAllowedHotspotStatuses(CheckStatusChangePermittedParams params) {
    return backend.getHotspotService().checkStatusChangePermitted(params);
  }

  public void notifyBackendOnVcsChange(String folderUri) {
    backend.getSonarProjectBranchService().didVcsRepositoryChange(new DidVcsRepositoryChangeParams(folderUri));
  }

  public CompletableFuture<GetMatchedSonarProjectBranchResponse> getMatchedSonarProjectBranch(String configurationScopeId) {
    return backend.getSonarProjectBranchService().getMatchedSonarProjectBranch(new GetMatchedSonarProjectBranchParams(configurationScopeId));
  }

  public CompletableFuture<HelpGenerateUserTokenResponse> helpGenerateUserToken(String serverUrl) {
    var utm = maybeUtm(serverUrl);
    var params = new HelpGenerateUserTokenParams(serverUrl, utm);
    return backend.getConnectionService().helpGenerateUserToken(params);
  }

  @CheckForNull
  private static HelpGenerateUserTokenParams.Utm maybeUtm(String serverUrl) {
    if (ServerConnectionSettings.isSonarCloudAlias(serverUrl)) {
      return new HelpGenerateUserTokenParams.Utm("referral", "sq-ide-product-vscode", "create-new-sqc-connection", "generate-token");
    }
    return null;
  }

  public CompletableFuture<org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.CheckStatusChangePermittedResponse> checkChangeIssueStatusPermitted(
    org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.CheckStatusChangePermittedParams params) {
    return backend.getIssueService().checkStatusChangePermitted(params);
  }

  public CompletableFuture<ReopenAllIssuesForFileResponse> reopenAllIssuesForFile(ReopenAllIssuesForFileParams params) {
    return backend.getIssueService().reopenAllIssuesForFile(params);
  }

  public CompletableFuture<ValidateConnectionResponse> validateConnection(ValidateConnectionParams params) {
    return backend.getConnectionService().validateConnection(params);
  }

  public CompletableFuture<GetNewCodeDefinitionResponse> getNewCodeDefinition(String configScopeId) {
    return backend.getNewCodeService().getNewCodeDefinition(new GetNewCodeDefinitionParams(configScopeId));
  }

  public void toggleCleanAsYouCode() {
    backend.getNewCodeService().didToggleFocus();
  }

  public CompletableFuture<GetStatusResponse> getTelemetryStatus() {
    return backend.getTelemetryService().getStatus();
  }

  public void enableTelemetry() {
    backend.getTelemetryService().enableTelemetry();
  }

  public void disableTelemetry() {
    backend.getTelemetryService().disableTelemetry();
  }

  public TelemetryRpcService getTelemetryService() {
    return backend.getTelemetryService();
  }

  public CompletableFuture<GetAllProjectsResponse> getAllProjects(Either<TransientSonarQubeConnectionDto, TransientSonarCloudConnectionDto> transientConnection) {
    return backend.getConnectionService().getAllProjects(new GetAllProjectsParams(transientConnection));
  }

  public CompletableFuture<FuzzySearchProjectsResponse> fuzzySearchProjects(FuzzySearchProjectsParams params) {
    return backend.getConnectionService().fuzzySearchProjects(params);
  }

  public void updateFileSystem(List<ClientFileDto> addedFiles, List<ClientFileDto> changedFiles, List<URI> deletedFileUris) {
    backend.getFileService().didUpdateFileSystem(new DidUpdateFileSystemParams(addedFiles, changedFiles, deletedFileUris));
  }

  public CompletableFuture<ListAllResponse> getAllTaints(String configScopeId) {
    var params = new ListAllParams(configScopeId, true);
    return backend.getTaintVulnerabilityTrackingService().listAll(params);
  }

  public CompletableFuture<GetProjectNamesByKeyResponse> getProjectNamesByKeys(Either<TransientSonarQubeConnectionDto, TransientSonarCloudConnectionDto> transientConnection,
    List<String> projectKeys) {
    var params = new GetProjectNamesByKeyParams(transientConnection, projectKeys);
    return backend.getConnectionService().getProjectNamesByKey(params);
  }

  public CompletableFuture<ListUserOrganizationsResponse> listUserOrganizations(String token, String region) {
    var params = new ListUserOrganizationsParams(Either.forLeft(new TokenDto(token)), SonarCloudRegion.valueOf(region));
    return backend.getConnectionService().listUserOrganizations(params);
  }

  public void didOpenFile(String configScopeId, URI fileUri) {
    var params = new DidOpenFileParams(configScopeId, fileUri);
    backend.getFileService().didOpenFile(params);
  }

  public void didCloseFile(String configScopeId, URI fileUri) {
    var params = new DidCloseFileParams(configScopeId, fileUri);
    backend.getFileService().didCloseFile(params);
  }

  public void didSetUserAnalysisProperties(String configScopeId, Map<String, String> properties) {
    var params = new DidChangeAnalysisPropertiesParams(configScopeId, properties);
    backend.getAnalysisService().didSetUserAnalysisProperties(params);
  }

  public void analyzeFullProject(String configScopeId, boolean hotspotsOnly) {
    var params = new AnalyzeFullProjectParams(configScopeId, hotspotsOnly);
    backend.getAnalysisService().analyzeFullProject(params);
  }

  public void analyzeFilesList(String configScopeId, List<URI> filesToAnalyze) {
    var params = new AnalyzeFileListParams(configScopeId, filesToAnalyze);
    backend.getAnalysisService().analyzeFileList(params);
  }

  public CompletableFuture<ForceAnalyzeResponse> analyzeVCSChangedFiles(String configScopeId) {
    var params = new AnalyzeVCSChangedFilesParams(configScopeId);
    return backend.getAnalysisService().analyzeVCSChangedFiles(params);
  }

  public void didChangePathToCompileCommands(String configScopeId, @Nullable String pathToCompileCommands) {
    var params = new DidChangePathToCompileCommandsParams(configScopeId, pathToCompileCommands == null ? "" : pathToCompileCommands);
    backend.getAnalysisService().didChangePathToCompileCommands(params);
  }

  public CompletableFuture<GetEffectiveIssueDetailsResponse> getEffectiveIssueDetails(String configScopeId, UUID issueKey) {
    var params = new GetEffectiveIssueDetailsParams(configScopeId, issueKey);
    return backend.getIssueService().getEffectiveIssueDetails(params);
  }

  public CompletableFuture<SuggestFixResponse> suggestFix(String configScopeId, UUID issueKey) {
    var params = new SuggestFixParams(configScopeId, issueKey);
    return backend.getAiCodeFixRpcService().suggestFix(params);
  }

  public CompletableFuture<Void> openDependencyRiskInBrowser(String folderUri, UUID issueId) {
    var params = new OpenDependencyRiskInBrowserParams(folderUri, issueId);
    return backend.getDependencyRiskService().openDependencyRiskInBrowser(params);
  }

  public CompletableFuture<Void> changeDependencyRiskStatus(ChangeDependencyRiskStatusParams params) {
    return backend.getDependencyRiskService().changeStatus(params);
  }

  public void didChangeAutomaticAnalysisSetting(boolean isEnabled) {
    var params = new DidChangeAutomaticAnalysisSettingParams(isEnabled);
    backend.getAnalysisService().didChangeAutomaticAnalysisSetting(params);
  }

  public CompletableFuture<GetPluginStatusesResponse> getPluginStatuses(@Nullable String configScopeId) {
    return backend.getPluginService().getPluginStatuses(new GetPluginStatusesParams(configScopeId));
  }

  public void setStandaloneEnabledLanguages(@Nullable Set<Language> standaloneEnabledLanguages) {
    backend.getPluginService().setStandaloneEnabledLanguages(new SetStandaloneEnabledLanguagesParams(standaloneEnabledLanguages));
  }

  public void retryDownload(Language language) {
    backend.getPluginService().retryDownload(new RetryDownloadParams(null, language));
  }

  public CompletableFuture<JoinIdeLabsProgramResponse> joinIdeLabsProgram(String email, String ideName) {
    var sourceIde = determineIdeLabsSourceIde(ideName);
    var params = new JoinIdeLabsProgramParams(email, sourceIde);
    return backend.getIdeLabsService().joinIdeLabsProgram(params);
  }

  static String determineIdeLabsSourceIde(String appName) {
    if (appName.toLowerCase(Locale.US).contains("cursor")) {
      return "cursor";
    } else if (appName.toLowerCase(Locale.US).contains("windsurf")) {
      return "windsurf";
    } else if (appName.toLowerCase(Locale.US).contains("kiro")) {
      return "kiro";
    } else if (appName.toLowerCase(Locale.US).contains("codium")) {
      return "codium";
    } else if (appName.toLowerCase(Locale.US).contains("devin")) {
      return "devin";
    }
    return "vscode";
  }
}
