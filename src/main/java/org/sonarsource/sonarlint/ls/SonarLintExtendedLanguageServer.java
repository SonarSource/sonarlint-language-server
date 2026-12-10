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

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import javax.annotation.CheckForNull;
import javax.annotation.Nullable;
import org.eclipse.lsp4j.TextDocumentItem;
import org.eclipse.lsp4j.jsonrpc.services.JsonNotification;
import org.eclipse.lsp4j.jsonrpc.services.JsonRequest;
import org.eclipse.lsp4j.jsonrpc.util.Preconditions;
import org.eclipse.lsp4j.jsonrpc.validation.NonNull;
import org.eclipse.lsp4j.services.LanguageServer;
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
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.GetSupportedFilePatternsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetBindingSuggestionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetSharedConnectedModeConfigFileParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetSharedConnectedModeConfigFileResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetConnectionSuggestionsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetMCPServerConfigurationParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetMCPServerConfigurationResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.auth.HelpGenerateUserTokenResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.org.OrganizationDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.FuzzySearchProjectsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.FuzzySearchProjectsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.labs.JoinIdeLabsProgramParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.labs.JoinIdeLabsProgramResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.GetPluginStatusesResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.ChangeDependencyRiskStatusParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.binding.GetBindingSuggestionsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.client.connection.GetConnectionSuggestionsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AcceptedBindingSuggestionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiAgentIntegrationStateObservedParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiIntegrationActionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiIntegrationCliStateObservedParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.FindingsFilteredParams;
import org.sonarsource.sonarlint.core.rpc.protocol.common.SonarCloudRegion;

public interface SonarLintExtendedLanguageServer extends LanguageServer {

  @JsonRequest("sonarlint/listAllRules")
  CompletableFuture<Map<String, List<Rule>>> listAllRules();

  @JsonRequest("sonarlint/checkConnection")
  CompletableFuture<SonarLintExtendedLanguageClient.ConnectionCheckResult> checkConnection(ConnectionCheckParams connectionId);

  class ConnectionCheckParams {
    @Nullable
    private String connectionId;

    @Nullable
    private String token;

    @Nullable
    private String organization;

    @Nullable
    private String serverUrl;

    @Nullable
    private String region;

    public ConnectionCheckParams(String connectionId) {
      this.connectionId = connectionId;
    }

    public ConnectionCheckParams(@Nullable String token, @Nullable String organization, @Nullable String serverUrl, @Nullable String region) {
      this.token = token;
      this.serverUrl = serverUrl;
      this.organization = organization;
      this.region = region;
    }

    @Nullable
    public String getToken() {
      return token;
    }

    @Nullable
    public String getOrganization() {
      return organization;
    }

    @Nullable
    public String getServerUrl() {
      return serverUrl;
    }

    @Nullable
    public String getConnectionId() {
      return connectionId;
    }

    public void setConnectionId(String connectionId) {
      this.connectionId = connectionId;
    }

    @Nullable
    public String getRegion() {
      return region;
    }
  }

  /**
   * The binding of every scope that has a connection, whichever source declares it (the folder settings or a
   * {@code .sonar-config.json}).
   */
  @JsonRequest("sonarlint/getBindings")
  CompletableFuture<List<BindingInfo>> getBindings();

  record BindingInfo(String scopeUri, String name, String relativePath, String projectKey, @Nullable String connectionId, String source,
    String status, @Nullable String serverUrl, @Nullable String organization, @Nullable SonarCloudRegion region) {
    public static final String BOUND = "BOUND";
    public static final String MISSING_CONNECTION = "MISSING_CONNECTION";
  }

  @JsonRequest("sonarlint/getRemoteProjectsForConnection")
  CompletableFuture<Map<String, String>> getRemoteProjectsForConnection(GetRemoteProjectsForConnectionParams getRemoteProjectsForConnectionParams);

  @JsonRequest("sonarlint/fuzzySearchProjects")
  CompletableFuture<FuzzySearchProjectsResponse> fuzzySearchProjects(FuzzySearchProjectsParams params);

  class GetRemoteProjectsForConnectionParams {
    private String connectionId;

    public GetRemoteProjectsForConnectionParams(String connectionId) {
      this.connectionId = connectionId;
    }

    public String getConnectionId() {
      return connectionId;
    }

    public void setConnectionId(String connectionId) {
      this.connectionId = connectionId;
    }
  }

  class DidClasspathUpdateParams {

    @NonNull
    private String projectUri;

    public DidClasspathUpdateParams(@NonNull final String projectUri) {
      this.projectUri = Preconditions.<String>checkNotNull(projectUri, "projectUri");
    }

    @NonNull
    public String getProjectUri() {
      return projectUri;
    }

    public void setProjectUri(@NonNull String projectUri) {
      this.projectUri = Preconditions.checkNotNull(projectUri, "projectUri");
    }

  }

  @JsonNotification("sonarlint/didClasspathUpdate")
  void didClasspathUpdate(DidClasspathUpdateParams params);

  /**
   * Possible server modes for the <code>redhat.vscode-java</code> Language Server
   * https://github.com/redhat-developer/vscode-java/blob/5642bf24b89202acf3911fe7a162b6dbcbeea405/src/settings.ts#L198
   */
  enum ServerMode {
    LIGHTWEIGHT("LightWeight"),
    HYBRID("Hybrid"),
    STANDARD("Standard");

    private final String serializedForm;

    ServerMode(String serializedForm) {
      this.serializedForm = serializedForm;
    }

    static ServerMode of(String serializedForm) {
      return Stream.of(values())
        .filter(m -> m.serializedForm.equals(serializedForm))
        .findFirst()
        .orElse(ServerMode.LIGHTWEIGHT);
    }
  }

  class DidJavaServerModeChangeParams {

    @NonNull
    private String serverMode;

    public DidJavaServerModeChangeParams() {
    }

    public DidJavaServerModeChangeParams(@NonNull final String serverMode) {
      this.serverMode = Preconditions.<String>checkNotNull(serverMode, "serverMode");
    }

    @NonNull
    public String getServerMode() {
      return serverMode;
    }

    public void setServerMode(@NonNull String serverMode) {
      this.serverMode = Preconditions.checkNotNull(serverMode, "serverMode");
    }

  }

  @JsonNotification("sonarlint/didJavaServerModeChange")
  void didJavaServerModeChange(DidJavaServerModeChangeParams params);

  class DidLocalBranchNameChangeParams {
    private String folderUri;
    @Nullable
    private String branchName;

    public DidLocalBranchNameChangeParams(String folderUri, @Nullable String branchName) {
      setFolderUri(folderUri);
      setBranchName(branchName);
    }

    public String getFolderUri() {
      return folderUri;
    }

    @CheckForNull
    public String getBranchName() {
      return branchName;
    }

    public void setBranchName(@Nullable String branchName) {
      this.branchName = branchName;
    }

    public void setFolderUri(String folderUri) {
      this.folderUri = folderUri;
    }
  }

  @JsonNotification("sonarlint/didLocalBranchNameChange")
  void didLocalBranchNameChange(DidLocalBranchNameChangeParams params);

  class OnTokenUpdateNotificationParams {
    private final String connectionId;
    private final String token;

    public OnTokenUpdateNotificationParams(String connectionId, String token) {
      this.connectionId = connectionId;
      this.token = token;
    }

    public String getToken() {
      return token;
    }

    public String getConnectionId() {
      return connectionId;
    }
  }

  @JsonNotification("sonarlint/onTokenUpdate")
  void onTokenUpdate(OnTokenUpdateNotificationParams onTokenUpdateNotificationParams);

  class GetRemoteProjectsNamesParams {
    private String connectionId;
    private List<String> projectKeys;

    public GetRemoteProjectsNamesParams(String connectionId, List<String> projectKeys) {
      setConnectionId(connectionId);
      setProjectKeys(projectKeys);
    }

    public List<String> getProjectKeys() {
      return projectKeys;
    }

    public void setProjectKeys(List<String> projectKeys) {
      this.projectKeys = projectKeys;
    }

    public String getConnectionId() {
      return connectionId;
    }

    public void setConnectionId(String connectionId) {
      this.connectionId = connectionId;
    }
  }

  record GetRemoteProjectNamesByKeysParams(String connectionId, List<String> projectKeys) {
  }

  @JsonRequest("sonarlint/getRemoteProjectNamesByProjectKeys")
  CompletableFuture<Map<String, String>> getRemoteProjectNamesByProjectKeys(GetRemoteProjectNamesByKeysParams params);

  class GenerateTokenParams {
    String baseServerUrl;

    public GenerateTokenParams(String baseServerUrl) {
      setBaseServerUrl(baseServerUrl);
    }

    public String getBaseServerUrl() {
      return baseServerUrl;
    }

    public void setBaseServerUrl(String baseServerUrl) {
      this.baseServerUrl = baseServerUrl;
    }
  }

  @JsonRequest("sonarlint/generateToken")
  CompletableFuture<HelpGenerateUserTokenResponse> generateToken(GenerateTokenParams params);

  class ShowHotspotLocationsParams {
    String hotspotKey;
    String fileUri;

    public ShowHotspotLocationsParams(String hotspotKey) {
      setHotspotKey(hotspotKey);
    }

    public String getHotspotKey() {
      return hotspotKey;
    }

    public void setHotspotKey(String hotspotKey) {
      this.hotspotKey = hotspotKey;
    }
  }

  @JsonRequest("sonarlint/showHotspotLocations")
  CompletableFuture<Void> showHotspotLocations(ShowHotspotLocationsParams hotspotKey);

  class OpenHotspotInBrowserLsParams {
    private String hotspotId;
    private String fileUri;

    public OpenHotspotInBrowserLsParams(String hotspotId, String workspaceFolder) {
      this.hotspotId = hotspotId;
      this.fileUri = workspaceFolder;
    }

    public String getHotspotId() {
      return hotspotId;
    }

    public void setHotspotId(String hotspotId) {
      this.hotspotId = hotspotId;
    }

    public String getFileUri() {
      return fileUri;
    }

    public void setFileUri(String fileUri) {
      this.fileUri = fileUri;
    }
  }

  @JsonNotification("sonarlint/openHotspotInBrowser")
  void openHotspotInBrowser(OpenHotspotInBrowserLsParams params);

  @JsonNotification("sonarlint/openDependencyRiskInBrowser")
  void openDependencyRiskInBrowser(OpenDependencyRiskInBrowserParams params);

  record OpenDependencyRiskInBrowserParams(UUID issueId, String folderUri) {
  }

  @JsonNotification("sonarlint/dependencyRiskIssueInvestigatedLocally")
  CompletableFuture<Void> dependencyRiskIssueInvestigatedLocally();

  class ShowHotspotRuleDescriptionParams {
    String hotspotId;
    String fileUri;

    public ShowHotspotRuleDescriptionParams(String hotspotId, String fileUri) {
      setFileUri(fileUri);
      setHotspotId(hotspotId);
    }

    public String getHotspotId() {
      return hotspotId;
    }

    public void setHotspotId(String hotspotId) {
      this.hotspotId = hotspotId;
    }

    public void setFileUri(String fileUri) {
      this.fileUri = fileUri;
    }
  }

  @JsonNotification("sonarlint/showHotspotRuleDescription")
  CompletableFuture<Void> showHotspotRuleDescription(ShowHotspotRuleDescriptionParams params);

  class HelpAndFeedbackLinkClickedNotificationParams {
    String id;

    public HelpAndFeedbackLinkClickedNotificationParams(String id) {
      this.id = id;
    }

    public String getId() {
      return id;
    }
  }

  @JsonNotification("sonarlint/helpAndFeedbackLinkClicked")
  CompletableFuture<Void> helpAndFeedbackLinkClicked(HelpAndFeedbackLinkClickedNotificationParams params);

  record LMToolCalledParams(String toolName, boolean success) {
  }

  @JsonNotification("sonarlint/lmToolCalled")
  void lmToolCalled(LMToolCalledParams params);

  class ScanFolderForHotspotsParams {
    private final String folderUri;

    List<TextDocumentItem> documents;

    public ScanFolderForHotspotsParams(String folderUri, List<TextDocumentItem> documents) {
      this.folderUri = folderUri;
      this.documents = documents;
    }

    public String getFolderUri() {
      return folderUri;
    }

    public List<TextDocumentItem> getDocuments() {
      return documents;
    }
  }

  @JsonNotification("sonarlint/scanFolderForHotspots")
  CompletableFuture<Void> scanFolderForHotspots(ScanFolderForHotspotsParams params);

  @JsonNotification("sonarlint/forgetFolderHotspots")
  CompletableFuture<Void> forgetFolderHotspots();

  class UriParams {
    private final String uri;

    public UriParams(String uri) {
      this.uri = uri;
    }

    public String getUri() {
      return uri;
    }
  }

  @JsonRequest("sonarlint/listSupportedFilePatterns")
  CompletableFuture<GetSupportedFilePatternsResponse> getFilePatternsForAnalysis(UriParams params);

  @JsonRequest("sonarlint/getBindingSuggestion")
  CompletableFuture<GetBindingSuggestionsResponse> getBindingSuggestion(GetBindingSuggestionParams params);

  @JsonRequest("sonarlint/getConnectionSuggestions")
  CompletableFuture<GetConnectionSuggestionsResponse> getConnectionSuggestions(GetConnectionSuggestionsParams params);

  class ChangeIssueStatusParams {
    private final String configurationScopeId;
    private final String issueId;
    private final String newStatus;
    private final String fileUri;
    private final String comment;
    private final boolean isTaintIssue;

    public ChangeIssueStatusParams(String configurationScopeId, @Nullable String issueId, String newStatus, String fileUri,
      @Nullable String comment, boolean isTaintIssue) {
      this.configurationScopeId = configurationScopeId;
      this.issueId = issueId;
      this.newStatus = newStatus;
      this.fileUri = fileUri;
      this.comment = comment;
      this.isTaintIssue = isTaintIssue;
    }

    public String getConfigurationScopeId() {
      return configurationScopeId;
    }

    @CheckForNull
    public String getIssueId() {
      return issueId;
    }

    public String getNewStatus() {
      return newStatus;
    }

    public String getFileUri() {
      return fileUri;
    }

    public String getComment() {
      return comment;
    }

    public boolean isTaintIssue() {
      return isTaintIssue;
    }
  }

  @JsonRequest("sonarlint/checkIssueStatusChangePermitted")
  CompletableFuture<CheckIssueStatusChangePermittedResponse> checkIssueStatusChangePermitted(CheckIssueStatusChangePermittedParams params);

  class CheckIssueStatusChangePermittedParams {
    String folderUri;
    String issueKey;

    public CheckIssueStatusChangePermittedParams(String folderUri, String issueKey) {
      this.folderUri = folderUri;
      this.issueKey = issueKey;
    }

    public String getFolderUri() {
      return folderUri;
    }

    public String getIssueKey() {
      return issueKey;
    }
  }

  class CheckIssueStatusChangePermittedResponse {
    private final boolean permitted;
    private final String notPermittedReason;
    private final List<String> allowedStatuses;

    public CheckIssueStatusChangePermittedResponse(boolean permitted, @Nullable String notPermittedReason, List<String> allowedStatuses) {
      this.permitted = permitted;
      this.notPermittedReason = notPermittedReason;
      this.allowedStatuses = allowedStatuses;
    }

    public boolean isPermitted() {
      return permitted;
    }

    @CheckForNull
    public String getNotPermittedReason() {
      return notPermittedReason;
    }

    public List<String> getAllowedStatuses() {
      return allowedStatuses;
    }
  }

  @JsonNotification("sonarlint/changeIssueStatus")
  CompletableFuture<Void> changeIssueStatus(ChangeIssueStatusParams params);

  @JsonNotification("sonarlint/changeDependencyRiskStatus")
  void changeDependencyRiskStatus(ChangeDependencyRiskStatusParams params);

  @JsonRequest("sonarlint/getDependencyRiskTransitions")
  CompletableFuture<GetDependencyRiskTransitionsResponse> getDependencyRiskTransitions(GetDependencyRiskTransitionsParams params);

  record GetDependencyRiskTransitionsParams(UUID dependencyRiskId) {
  }

  record GetDependencyRiskTransitionsResponse(List<String> transitions) {
  }

  class CheckLocalDetectionSupportedResponse {
    boolean isSupported;
    @Nullable
    String reason;

    public CheckLocalDetectionSupportedResponse(boolean isSupported, @Nullable String reason) {
      this.isSupported = isSupported;
      this.reason = reason;
    }

    public boolean isSupported() {
      return isSupported;
    }

    @CheckForNull
    public String getReason() {
      return reason;
    }
  }

  @JsonRequest("sonarlint/checkLocalDetectionSupported")
  CompletableFuture<CheckLocalDetectionSupportedResponse> checkLocalDetectionSupported(UriParams params);

  @JsonRequest("sonarlint/getHotspotDetails")
  CompletableFuture<SonarLintExtendedLanguageClient.ShowRuleDescriptionParams> getHotspotDetails(
    SonarLintExtendedLanguageServer.ShowHotspotRuleDescriptionParams getHotspotDetailsParams);

  class ChangeHotspotStatusParams {

    private final String hotspotKey;
    private final String newStatus;
    private final String fileUri;

    public ChangeHotspotStatusParams(String hotspotKey, String newStatus, String fileUri) {
      this.hotspotKey = hotspotKey;
      this.newStatus = newStatus;
      this.fileUri = fileUri;
    }

    public String getHotspotKey() {
      return hotspotKey;
    }

    public String getNewStatus() {
      return newStatus;
    }

    public String getFileUri() {
      return fileUri;
    }

  }

  @JsonNotification("sonarlint/changeHotspotStatus")
  CompletableFuture<Void> changeHotspotStatus(ChangeHotspotStatusParams params);

  class GetAllowedHotspotStatusesParams {
    private final String hotspotKey;
    private final String folderUri;
    private final String fileUri;

    public GetAllowedHotspotStatusesParams(String hotspotKey, String folderUri, String fileUri) {
      this.hotspotKey = hotspotKey;
      this.folderUri = folderUri;
      this.fileUri = fileUri;
    }

    public String getHotspotKey() {
      return hotspotKey;
    }

    public String getFolderUri() {
      return folderUri;
    }

    public String getFileUri() {
      return fileUri;
    }
  }

  @JsonRequest("sonarlint/getAllowedHotspotStatuses")
  CompletableFuture<GetAllowedHotspotStatusesResponse> getAllowedHotspotStatuses(GetAllowedHotspotStatusesParams params);

  class GetAllowedHotspotStatusesResponse {
    private final boolean permitted;
    private final String notPermittedReason;
    private final List<String> allowedStatuses;

    public GetAllowedHotspotStatusesResponse(boolean permitted, @Nullable String notPermittedReason, List<String> allowedStatuses) {
      this.permitted = permitted;
      this.notPermittedReason = notPermittedReason;
      this.allowedStatuses = allowedStatuses;
    }

    public boolean isPermitted() {
      return this.permitted;
    }

    @CheckForNull
    public String getNotPermittedReason() {
      return this.notPermittedReason;
    }

    public List<String> getAllowedStatuses() {
      return this.allowedStatuses;
    }
  }

  @JsonNotification("sonarlint/reopenResolvedLocalIssues")
  void reopenResolvedLocalIssues(ReopenAllIssuesForFileParams params);

  class ReopenAllIssuesForFileParams {
    private final String relativePath;
    private final String fileUri;
    private final String configurationScopeId;

    public ReopenAllIssuesForFileParams(String relativePath, String fileUri, String configurationScopeId) {
      this.relativePath = relativePath;
      this.fileUri = fileUri;
      this.configurationScopeId = configurationScopeId;
    }

    public String getRelativePath() {
      return relativePath;
    }

    public String getFileUri() {
      return fileUri;
    }

    public String getConfigurationScopeId() {
      return configurationScopeId;
    }
  }

  record AnalyseOpenFileIgnoringExcludesParams(
    boolean triggeredByUser,
    TextDocumentItem textDocument,
    String notebookUri,
    Integer notebookVersion,
    List<TextDocumentItem> notebookCells) {
  }

  @JsonNotification("sonarlint/analyseOpenFileIgnoringExcludes")
  CompletableFuture<Void> analyseOpenFileIgnoringExcludes(AnalyseOpenFileIgnoringExcludesParams params);

  public record AnalyzeVCSChangedFilesParams(List<String> configScopeIds) {
  }

  @JsonNotification("sonarlint/analyzeVCSChangedFiles")
  void analyzeVCSChangedFiles(AnalyzeVCSChangedFilesParams configScopeIds);

  @JsonRequest("sonarlint/getSharedConnectedModeFileContent")
  CompletableFuture<GetSharedConnectedModeConfigFileResponse> getSharedConnectedModeConfigFileContents(GetSharedConnectedModeConfigFileParams params);

  @JsonRequest("sonarlint/getMCPServerConfiguration")
  CompletableFuture<GetMCPServerConfigurationResponse> getMCPServerConfiguration(GetMCPServerConfigurationParams params);

  @JsonRequest("sonarlint/getAiIntegrationState")
  CompletableFuture<GetAiIntegrationStateResponse> getIntegrationState(GetAiIntegrationStateParams params);

  @JsonNotification("sonarlint/aiIntegrationAction")
  void aiIntegrationAction(AiIntegrationActionParams params);

  @JsonNotification("sonarlint/aiIntegrationCliStateObserved")
  void aiIntegrationCliStateObserved(AiIntegrationCliStateObservedParams params);

  @JsonNotification("sonarlint/aiAgentIntegrationStateObserved")
  void aiAgentIntegrationStateObserved(AiAgentIntegrationStateObservedParams params);

  @JsonRequest("sonarlint/prepareInstallCliCommand")
  CompletableFuture<PrepareCliCommandResponse> prepareInstallCliCommand();

  @JsonRequest("sonarlint/uninstallCli")
  CompletableFuture<UninstallCliResponse> uninstallCli();

  @JsonRequest("sonarlint/prepareAuthenticateCliCommand")
  CompletableFuture<PrepareCliCommandResponse> prepareAuthenticateCliCommand(PrepareAuthenticateCliCommandParams params);

  @JsonRequest("sonarlint/authenticateCliWithConnection")
  CompletableFuture<AuthenticateCliWithConnectionResponse> authenticateCliWithConnection(AuthenticateCliWithConnectionParams params);

  @JsonRequest("sonarlint/prepareIntegrateCliCommand")
  CompletableFuture<PrepareCliCommandResponse> prepareIntegrateCliCommand(PrepareIntegrateCliCommandParams params);

  @JsonRequest("sonarlint/inspectMcpConfiguration")
  CompletableFuture<McpConfigurationInspectionResponse> inspectMcpConfiguration(McpConfigurationInspectionParams params);

  @JsonRequest("sonarlint/planMcpConfigurationUpdate")
  CompletableFuture<McpConfigurationUpdatePlanResponse> planMcpConfigurationUpdate(McpConfigurationUpdateParams params);

  @JsonNotification("sonarlint/addedManualBindings")
  void addedManualBindings();

  @JsonNotification("sonarlint/acceptedBindingSuggestion")
  void acceptedBindingSuggestion(AcceptedBindingSuggestionParams params);

  record ListUserOrganizationsParams(String token, String region) {
  }

  @JsonRequest("sonarlint/listUserOrganizations")
  CompletableFuture<List<OrganizationDto>> listUserOrganizations(ListUserOrganizationsParams params);

  record FixSuggestionResolvedParams(String suggestionId, boolean accepted) {
  }

  @JsonNotification("sonarlint/fixSuggestionResolved")
  CompletableFuture<Void> fixSuggestionResolved(FixSuggestionResolvedParams params);

  @JsonNotification("sonarlint/findingsFiltered")
  CompletableFuture<Void> findingsFiltered(FindingsFilteredParams params);

  @JsonRequest("sonarlint/joinIdeLabsProgram")
  CompletableFuture<JoinIdeLabsProgramResponse> joinIdeLabsProgram(JoinIdeLabsProgramParams params);

  @JsonNotification("sonarlint/labsExternalLinkClicked")
  void labsExternalLinkClicked(String linkId);

  @JsonNotification("sonarlint/labsFeedbackLinkClicked")
  void labsFeedbackLinkClicked(String featureId);

  record GetPluginStatusesParams(@Nullable String configurationScopeId) {
  }

  @JsonRequest("sonarlint/getPluginStatuses")
  CompletableFuture<GetPluginStatusesResponse> getPluginStatuses(GetPluginStatusesParams params);

  @JsonNotification("sonarlint/supportedLanguagesPanelOpened")
  void supportedLanguagesPanelOpened();

  @JsonNotification("sonarlint/supportedLanguagesPanelCtaClicked")
  void supportedLanguagesPanelCtaClicked();

  /**
   * Replaces the languages the user wants analyzed in standalone mode.
   * {@code null} or a missing list restores the default languages. An empty list disables every language.
   */
  record SetStandaloneEnabledLanguagesParams(@Nullable List<String> standaloneEnabledLanguages) {
  }

  @JsonNotification("sonarlint/setStandaloneEnabledLanguages")
  void setStandaloneEnabledLanguages(@Nullable SetStandaloneEnabledLanguagesParams params);

  /**
   * @param language the language, serialized as the name of the enum constant: the unique and stable identifier used to
   *                 persist a language, to refer to it in the other requests and to match it in the plugin statuses
   * @param name     label to display
   */
  record StandaloneLanguage(Language language, String name) {
  }

  record ListStandaloneLanguagesResponse(List<StandaloneLanguage> languages) {
  }

  @JsonRequest("sonarlint/listStandaloneLanguages")
  CompletableFuture<ListStandaloneLanguagesResponse> listStandaloneLanguages();

  record RetryLanguageDownloadParams(@Nullable String language) {
  }

  @JsonNotification("sonarlint/retryLanguageDownload")
  void retryLanguageDownload(@Nullable RetryLanguageDownloadParams params);

}
