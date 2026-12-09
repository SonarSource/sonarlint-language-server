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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.MessageType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.sonarsource.sonarlint.core.issue.IssueNotFoundException;
import org.sonarsource.sonarlint.core.rpc.protocol.SonarLintRpcServer;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiAgent;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiAgentRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiIntegrationHost;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiIntegrationScope;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionResponse.Status;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.GetAiIntegrationStateParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationInspectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationUpdateParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareAuthenticateCliCommandParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareIntegrateCliCommandParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.UninstallCliResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.AnalysisRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.AnalyzeVCSChangedFilesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.analysis.DidChangeAutomaticAnalysisSettingParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.BindingRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.binding.GetSharedConnectedModeConfigFileParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.ConfigurationRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.binding.DidUpdateBindingParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.scope.ConfigurationScopeDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.scope.DidAddConfigurationScopesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.scope.DidRemoveConfigurationScopeParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.ConnectionRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.GetMCPServerConfigurationParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.org.ListUserOrganizationsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.FuzzySearchProjectsParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.FuzzySearchProjectsResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.connection.projects.SonarProjectDto;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.HotspotRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.hotspot.OpenHotspotInBrowserParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.AddIssueCommentParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.issue.IssueRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.labs.IdeLabsRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.labs.JoinIdeLabsProgramParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.GetPluginStatusesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.PluginRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.RetryDownloadParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.plugin.SetStandaloneEnabledLanguagesParams;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.remediation.aicodefix.AiCodeFixRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.remediation.aicodefix.SuggestFixParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.ChangeDependencyRiskStatusParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.DependencyRiskRpcService;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.DependencyRiskTransition;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.sca.OpenDependencyRiskInBrowserParams;
import org.sonarsource.sonarlint.core.rpc.protocol.common.SonarCloudRegion;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.connected.ProjectBinding;
import org.sonarsource.sonarlint.ls.log.LanguageClientLogger;
import org.sonarsource.sonarlint.ls.settings.ServerConnectionSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BackendServiceTests {

  static SonarLintRpcServer backend = mock(SonarLintRpcServer.class);
  HotspotRpcService hotspotService = mock(HotspotRpcService.class);
  DependencyRiskRpcService dependencyRiskRpcService = mock(DependencyRiskRpcService.class);
  ConfigurationRpcService configurationService = mock(ConfigurationRpcService.class);
  BindingRpcService bindingRpcService = mock(BindingRpcService.class);
  ConnectionRpcService connectionRpcService = mock(ConnectionRpcService.class);
  IssueRpcService issueService = mock(IssueRpcService.class);
  AiAgentRpcService aiAgentService = mock(AiAgentRpcService.class);
  IdeLabsRpcService ideLabsRpcService = mock(IdeLabsRpcService.class);
  AnalysisRpcService analysisRpcService = mock(AnalysisRpcService.class);
  static LanguageClientLogger lsLogOutput = mock(LanguageClientLogger.class);
  static SonarLintExtendedLanguageClient client = mock(SonarLintExtendedLanguageClient.class);
  static BackendService underTest = new BackendService(backend, lsLogOutput, client);

  @BeforeAll
  static void setup() {
    when(backend.initialize(any())).thenReturn(CompletableFuture.completedFuture(null));
    underTest.initialize(null);
  }

  @BeforeEach
  void init() {
    when(backend.getHotspotService()).thenReturn(hotspotService);
    when(backend.getConfigurationService()).thenReturn(configurationService);
    when(backend.getBindingService()).thenReturn(bindingRpcService);
    when(backend.getConnectionService()).thenReturn(connectionRpcService);
    when(backend.getIssueService()).thenReturn(issueService);
    when(backend.getAiAgentService()).thenReturn(aiAgentService);
    when(backend.getIdeLabsService()).thenReturn(ideLabsRpcService);
  }

  @Test
  void openHotspotInBrowser() {
    underTest.openHotspotInBrowser(mock(OpenHotspotInBrowserParams.class));

    verify(backend).getHotspotService();
    verify(hotspotService).openHotspotInBrowser(any());
  }

  @Test
  void bind_updates_the_binding_of_the_scope() {
    underTest.bind("scopeId", new ProjectBinding("connectionId", "projectKey"));

    var captor = org.mockito.ArgumentCaptor.forClass(DidUpdateBindingParams.class);
    verify(configurationService).didUpdateBinding(captor.capture());
    assertThat(captor.getValue().getConfigScopeId()).isEqualTo("scopeId");
    assertThat(captor.getValue().getUpdatedBinding().getConnectionId()).isEqualTo("connectionId");
    assertThat(captor.getValue().getUpdatedBinding().getSonarProjectKey()).isEqualTo("projectKey");
    assertThat(captor.getValue().getUpdatedBinding().isBindingSuggestionDisabled()).isTrue();
  }

  @Test
  void unbind_clears_the_binding_of_the_scope() {
    underTest.unbind("scopeId", false);

    var captor = org.mockito.ArgumentCaptor.forClass(DidUpdateBindingParams.class);
    verify(configurationService).didUpdateBinding(captor.capture());
    assertThat(captor.getValue().getConfigScopeId()).isEqualTo("scopeId");
    assertThat(captor.getValue().getUpdatedBinding().getConnectionId()).isNull();
    assertThat(captor.getValue().getUpdatedBinding().getSonarProjectKey()).isNull();
    assertThat(captor.getValue().getUpdatedBinding().isBindingSuggestionDisabled()).isFalse();
  }

  @Test
  void addConfigurationScope_declares_the_scope_with_its_binding() {
    underTest.addConfigurationScope("scopeId", BackendService.ROOT_CONFIGURATION_SCOPE, "name", new ProjectBinding("connectionId", "projectKey"), true, false);

    var result = declaredScope();
    assertThat(result.getId()).isEqualTo("scopeId");
    assertThat(result.getParentId()).isEqualTo(BackendService.ROOT_CONFIGURATION_SCOPE);
    assertThat(result.getName()).isEqualTo("name");
    assertThat(result.getBinding().getConnectionId()).isEqualTo("connectionId");
    assertThat(result.getBinding().getSonarProjectKey()).isEqualTo("projectKey");
  }

  @Test
  void addConfigurationScope_declares_a_scope_the_client_can_bind() {
    underTest.addConfigurationScope("scopeId", "parentId", "name", null, true, false);

    assertThat(declaredScope().isBindable()).isTrue();
  }

  @Test
  void addConfigurationScope_declares_a_scope_the_client_cannot_bind() {
    underTest.addConfigurationScope("scopeId", "parentId", "name", null, false, false);

    assertThat(declaredScope().isBindable()).isFalse();
  }

  @Test
  void addConfigurationScope_declares_the_scope_without_binding() {
    underTest.addConfigurationScope("scopeId", "parentId", "name", null, true, false);

    var result = declaredScope();
    assertThat(result.getParentId()).isEqualTo("parentId");
    assertThat(result.getBinding().getConnectionId()).isNull();
    assertThat(result.getBinding().getSonarProjectKey()).isNull();
    assertThat(result.getBinding().isBindingSuggestionDisabled()).isFalse();
  }

  @Test
  void unbind_can_disable_the_binding_suggestions_of_the_scope() {
    underTest.unbind("scopeId", true);

    var captor = org.mockito.ArgumentCaptor.forClass(DidUpdateBindingParams.class);
    verify(configurationService).didUpdateBinding(captor.capture());
    assertThat(captor.getValue().getUpdatedBinding().isBindingSuggestionDisabled()).isTrue();
  }

  @Test
  void addConfigurationScope_can_disable_the_binding_suggestions_of_an_unbound_scope() {
    underTest.addConfigurationScope("scopeId", "parentId", "name", null, true, true);

    assertThat(declaredScope().getBinding().isBindingSuggestionDisabled()).isTrue();
  }

  @Test
  void removeConfigurationScope_removes_the_scope() {
    underTest.removeConfigurationScope("scopeId");

    var captor = org.mockito.ArgumentCaptor.forClass(DidRemoveConfigurationScopeParams.class);
    verify(configurationService).didRemoveConfigurationScope(captor.capture());
    assertThat(captor.getValue().getRemovedId()).isEqualTo("scopeId");
  }

  private ConfigurationScopeDto declaredScope() {
    var captor = org.mockito.ArgumentCaptor.forClass(DidAddConfigurationScopesParams.class);
    verify(configurationService).didAddConfigurationScopes(captor.capture());
    return captor.getValue().getAddedScopes().get(0);
  }


  @Test
  void getSharedConnectedModeFileContents() {
    var params = new GetSharedConnectedModeConfigFileParams("file:///workspace");

    underTest.getSharedConnectedModeConfigFileContents(params);

    verify(bindingRpcService).getSharedConnectedModeConfigFileContents(params);
  }

  @Test
  void shouldListUserOrganizations() {
    var argumentCaptor = ArgumentCaptor.forClass(ListUserOrganizationsParams.class);
    var token = "token";
    underTest.listUserOrganizations(token, SonarCloudRegion.EU.name());

    verify(connectionRpcService).listUserOrganizations(argumentCaptor.capture());

    assertThat(argumentCaptor.getValue().getCredentials().isLeft()).isTrue();
    assertThat(argumentCaptor.getValue().getCredentials().getLeft().getToken()).isEqualTo(token);
  }

  @Test
  void shouldAddIssueComment() {
    var issueId = UUID.randomUUID();
    when(issueService.addComment(any())).thenReturn(CompletableFuture.failedFuture(new IssueNotFoundException("Could not find issue", issueId)));

    underTest.addIssueComment(new AddIssueCommentParams("configScope", issueId.toString(), "comment"));

    var messageParamsCaptor = ArgumentCaptor.forClass(MessageParams.class);

    verify(client).showMessage(messageParamsCaptor.capture());
    assertThat(messageParamsCaptor.getValue().getMessage()).contains("Could not add a new issue comment. Look at the SonarQube for IDE output for details.");
    assertThat(messageParamsCaptor.getValue().getType()).isEqualTo(MessageType.Error);
  }

  @Test
  void shouldExtractSonarCloudConnections() {
    var connectionId = "connectionId";
    var connections = Map.of(connectionId,
      new ServerConnectionSettings(connectionId, "https://sonarqube.us", "1235", "orgKey", false, SonarCloudRegion.US));

    var result = BackendService.extractSonarCloudConnections(connections);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).getRegion()).isEqualTo(SonarCloudRegion.US);
    assertThat(result.get(0).getConnectionId()).isEqualTo(connectionId);
  }

  @Test
  void shouldForwardSuggestFixRequestToBackend() {
    var configScopeId = "file:///User/folder";
    var issueId = UUID.randomUUID();
    var aiCodeFixRpcService = mock(AiCodeFixRpcService.class);

    when(backend.getAiCodeFixRpcService()).thenReturn(aiCodeFixRpcService);

    underTest.suggestFix(configScopeId, issueId);
    var argumentCaptor = ArgumentCaptor.forClass(SuggestFixParams.class);
    verify(aiCodeFixRpcService).suggestFix(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigurationScopeId()).isEqualTo(configScopeId);
    assertThat(argumentCaptor.getValue().getIssueId()).isEqualTo(issueId);
  }

  @Test
  void shouldForwardOpenDependencyRiskInBrowserRequestToBackend() {
    var folderUri = "file:///User/folder";
    var dependencyKey = UUID.randomUUID();
    var argumentCaptor = ArgumentCaptor.forClass(OpenDependencyRiskInBrowserParams.class);
    when(backend.getDependencyRiskService()).thenReturn(dependencyRiskRpcService);

    underTest.openDependencyRiskInBrowser(folderUri, dependencyKey);

    verify(dependencyRiskRpcService).openDependencyRiskInBrowser(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigScopeId()).isEqualTo(folderUri);
    assertThat(argumentCaptor.getValue().getDependencyRiskKey()).isEqualTo(dependencyKey);
  }

  @Test
  void shouldForwardChangeDependencyRiskStatusRequestToBackend() {
    var folderUri = "file:///User/folder";
    var dependencyKey = UUID.randomUUID();
    var transition = DependencyRiskTransition.ACCEPT;
    var comment = "Because it is acceptable";
    var argumentCaptor = ArgumentCaptor.forClass(ChangeDependencyRiskStatusParams.class);
    when(backend.getDependencyRiskService()).thenReturn(dependencyRiskRpcService);

    underTest.changeDependencyRiskStatus(new ChangeDependencyRiskStatusParams(folderUri, dependencyKey, transition, comment));

    verify(dependencyRiskRpcService).changeStatus(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigurationScopeId()).isEqualTo(folderUri);
    assertThat(argumentCaptor.getValue().getDependencyRiskKey()).isEqualTo(dependencyKey);
    assertThat(argumentCaptor.getValue().getTransition()).isEqualTo(transition);
    assertThat(argumentCaptor.getValue().getComment()).isEqualTo(comment);
  }

  @Test
  void shouldForwardDidChangeAutomaticAnalysisSettingToBackend() {
    var analysisService = mock(AnalysisRpcService.class);
    when(backend.getAnalysisService()).thenReturn(analysisService);
    var enabled = true;
    var disabled = false;
    var argumentCaptor = ArgumentCaptor.forClass(DidChangeAutomaticAnalysisSettingParams.class);

    underTest.didChangeAutomaticAnalysisSetting(enabled);
    underTest.didChangeAutomaticAnalysisSetting(disabled);

    verify(analysisService, times(2)).didChangeAutomaticAnalysisSetting(argumentCaptor.capture());
    assertThat(argumentCaptor.getAllValues()).hasSize(2);
    assertThat(argumentCaptor.getAllValues().get(0).isEnabled()).isTrue();
    assertThat(argumentCaptor.getAllValues().get(1).isEnabled()).isFalse();
  }

  @Test
  void shouldForwardAnalyzeVCSChangedFilesRequestToBackend() {
    when(backend.getAnalysisService()).thenReturn(analysisRpcService);
    var configScopeId = "configScopeId";
    var argumentCaptor = ArgumentCaptor.forClass(AnalyzeVCSChangedFilesParams.class);

    underTest.analyzeVCSChangedFiles(configScopeId);

    verify(analysisRpcService).analyzeVCSChangedFiles(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigScopeId()).isEqualTo(configScopeId);
  }

  @Test
  void shouldForwardMCPServerConfigurationRequestToBackend() {
    var connectionId = "connectionId";
    var token = "token";

    var argumentCaptor = ArgumentCaptor.forClass(GetMCPServerConfigurationParams.class);
    when(backend.getConnectionService()).thenReturn(connectionRpcService);

    underTest.getMCPServerConfiguration(new GetMCPServerConfigurationParams(connectionId, token));

    verify(connectionRpcService).getMCPServerConfiguration(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConnectionId()).isEqualTo(connectionId);
    assertThat(argumentCaptor.getValue().getToken()).isEqualTo(token);
  }

  @Test
  void shouldForwardProjectSearchWithoutReplacingTheBackendFuture() {
    var params = new FuzzySearchProjectsParams("<default>", "needle");
    var response = new CompletableFuture<FuzzySearchProjectsResponse>();
    when(connectionRpcService.fuzzySearchProjects(params)).thenReturn(response);

    assertThat(underTest.fuzzySearchProjects(params)).isSameAs(response).isNotDone();
    var projects = List.of(new SonarProjectDto("outside-catalogue", "Zebra"), new SonarProjectDto("another", "Alpha"));
    response.complete(new FuzzySearchProjectsResponse(projects));
    assertThat(response.join().getTopResults()).containsExactlyElementsOf(projects);
    verify(connectionRpcService).fuzzySearchProjects(params);
  }

  @Test
  void shouldPreserveProjectSearchFailures() {
    var params = new FuzzySearchProjectsParams("unknown", "needle");
    var failure = new IllegalArgumentException("Unknown connection");
    var response = CompletableFuture.<FuzzySearchProjectsResponse>failedFuture(failure);
    when(connectionRpcService.fuzzySearchProjects(params)).thenReturn(response);

    assertThat(underTest.fuzzySearchProjects(params)).isSameAs(response);
    assertThatThrownBy(response::join).hasCause(failure);
  }

  @Test
  void shouldForwardAiIntegrationStateRequestToBackend() {
    var params = new GetAiIntegrationStateParams(AiIntegrationHost.VSCODE, List.of(AiAgent.CURSOR), AiIntegrationScope.GLOBAL, "scope");

    underTest.getIntegrationState(params);

    verify(aiAgentService).getIntegrationState(params);
  }

  @Test
  void shouldForwardCliCommandPreparationRequestsToBackend() {
    var authenticateParams = new PrepareAuthenticateCliCommandParams("server", "organization", "connection");
    var integrateParams = new PrepareIntegrateCliCommandParams(AiAgent.CURSOR);

    underTest.prepareInstallCliCommand();
    underTest.prepareAuthenticateCliCommand(authenticateParams);
    underTest.prepareIntegrateCliCommand(integrateParams);

    verify(aiAgentService).prepareInstallCommand();
    verify(aiAgentService).prepareAuthenticateCommand(authenticateParams);
    verify(aiAgentService).prepareIntegrateCommand(integrateParams);
  }

  @ParameterizedTest
  @EnumSource(Status.class)
  void shouldForwardCliAuthenticationResponse(Status status) {
    var params = new AuthenticateCliWithConnectionParams("connection");
    var response = new AuthenticateCliWithConnectionResponse(status, "diagnostic");
    var future = CompletableFuture.completedFuture(response);
    when(aiAgentService.authenticateCliWithConnection(params)).thenReturn(future);

    var result = underTest.authenticateCliWithConnection(params);

    assertThat(result).isSameAs(future).isCompletedWithValue(response);
    verify(aiAgentService).authenticateCliWithConnection(params);
  }

  @ParameterizedTest
  @EnumSource(UninstallCliResponse.Status.class)
  void shouldForwardCliUninstallResponse(UninstallCliResponse.Status status) {
    var response = new UninstallCliResponse(status, "reset output", "reset warning", "diagnostic");
    var future = CompletableFuture.completedFuture(response);
    when(aiAgentService.uninstallCli()).thenReturn(future);

    assertThat(underTest.uninstallCli()).isSameAs(future).isCompletedWithValue(response);
    verify(aiAgentService).uninstallCli();
  }

  @Test
  void shouldPropagateCliUninstallFailure() {
    var failure = new IllegalStateException("uninstall failed");
    when(aiAgentService.uninstallCli()).thenReturn(CompletableFuture.failedFuture(failure));

    assertThatThrownBy(() -> underTest.uninstallCli().join()).hasCause(failure);
  }

  @Test
  void shouldPropagateCliAuthenticationFailure() {
    var params = new AuthenticateCliWithConnectionParams("connection");
    var failure = new IllegalStateException("authentication failed");
    when(aiAgentService.authenticateCliWithConnection(params)).thenReturn(CompletableFuture.failedFuture(failure));

    assertThatThrownBy(() -> underTest.authenticateCliWithConnection(params).join()).hasCause(failure);
  }

  @Test
  void shouldCancelBackendCliAuthenticationFuture() {
    var params = new AuthenticateCliWithConnectionParams("connection");
    var future = new CompletableFuture<AuthenticateCliWithConnectionResponse>();
    when(aiAgentService.authenticateCliWithConnection(params)).thenReturn(future);

    underTest.authenticateCliWithConnection(params).cancel(true);

    assertThat(future).isCancelled();
  }

  @Test
  void shouldForwardMcpConfigurationInspectionRequestToBackend() {
    var params = new McpConfigurationInspectionParams(AiAgent.CURSOR, "{\"mcpServers\": {}}");

    underTest.inspectMcpConfiguration(params);

    verify(aiAgentService).inspectMcpConfiguration(params);
  }

  @Test
  void shouldForwardMcpConfigurationUpdatePlanRequestToBackend() {
    var params = new McpConfigurationUpdateParams(AiAgent.CURSOR, "{\"mcpServers\": {}}", "{\"command\": \"sonar\"}");

    underTest.planMcpConfigurationUpdate(params);

    verify(aiAgentService).planMcpConfigurationUpdate(params);
  }

  @Test
  void shouldPropagateFailedAiIntegrationStateRequest() {
    var params = new GetAiIntegrationStateParams(AiIntegrationHost.VSCODE, List.of(), AiIntegrationScope.GLOBAL, null);
    when(aiAgentService.getIntegrationState(params)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));

    assertThat(underTest.getIntegrationState(params)).isCompletedExceptionally();
  }

  @Test
  void shouldForwardLabsSubscriptionRequestToBackend() {
    var email = "example@example.com";
    var ideName = "Visual Studio Code";

    var argumentCaptor = ArgumentCaptor.forClass(JoinIdeLabsProgramParams.class);

    underTest.joinIdeLabsProgram(email, ideName);

    verify(ideLabsRpcService).joinIdeLabsProgram(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getEmail()).isEqualTo(email);
    assertThat(argumentCaptor.getValue().getIde()).isEqualTo("vscode");
  }

  @ParameterizedTest
  @MethodSource("ideSourceProvider")
  void shouldCorrectlyDetermineSourceIdeForLabsProgram(String appName, String expectedSource) {
    var sourceIde = BackendService.determineIdeLabsSourceIde(appName);

    assertThat(sourceIde).isEqualTo(expectedSource);
  }

  @Test
  void shouldForwardGetPluginStatusesWithConfigScopeIdToBackend() {
    var configScopeId = "file:///workspace/folder";
    var pluginRpcService = mock(PluginRpcService.class);
    when(backend.getPluginService()).thenReturn(pluginRpcService);

    underTest.getPluginStatuses(configScopeId);

    var argumentCaptor = ArgumentCaptor.forClass(GetPluginStatusesParams.class);
    verify(pluginRpcService).getPluginStatuses(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigurationScopeId()).isEqualTo(configScopeId);
  }

  @Test
  void shouldForwardGetPluginStatusesWithNullConfigScopeIdToBackend() {
    var pluginRpcService = mock(PluginRpcService.class);
    when(backend.getPluginService()).thenReturn(pluginRpcService);

    underTest.getPluginStatuses(null);

    var argumentCaptor = ArgumentCaptor.forClass(GetPluginStatusesParams.class);
    verify(pluginRpcService).getPluginStatuses(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigurationScopeId()).isNull();
  }

  @Test
  void shouldForwardSetEnabledLanguagesToBackend() {
    var pluginRpcService = mock(PluginRpcService.class);
    when(backend.getPluginService()).thenReturn(pluginRpcService);
    var enabled = Set.of(Language.JAVA, Language.PYTHON);

    underTest.setStandaloneEnabledLanguages(enabled);

    var argumentCaptor = ArgumentCaptor.forClass(SetStandaloneEnabledLanguagesParams.class);
    verify(pluginRpcService).setStandaloneEnabledLanguages(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getStandaloneEnabledLanguages()).containsExactlyInAnyOrder(Language.JAVA, Language.PYTHON);
  }

  @Test
  void shouldForwardEmptyEnabledLanguagesToBackend() {
    var pluginRpcService = mock(PluginRpcService.class);
    when(backend.getPluginService()).thenReturn(pluginRpcService);

    underTest.setStandaloneEnabledLanguages(Set.of());

    var argumentCaptor = ArgumentCaptor.forClass(SetStandaloneEnabledLanguagesParams.class);
    verify(pluginRpcService).setStandaloneEnabledLanguages(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getStandaloneEnabledLanguages()).isEmpty();
  }

  @Test
  void shouldForwardNullEnabledLanguagesToBackend() {
    var pluginRpcService = mock(PluginRpcService.class);
    when(backend.getPluginService()).thenReturn(pluginRpcService);

    underTest.setStandaloneEnabledLanguages(null);

    var argumentCaptor = ArgumentCaptor.forClass(SetStandaloneEnabledLanguagesParams.class);
    verify(pluginRpcService).setStandaloneEnabledLanguages(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getStandaloneEnabledLanguages()).isNull();
  }

  @Test
  void shouldForwardRetryDownloadToBackend() {
    var pluginRpcService = mock(PluginRpcService.class);
    when(backend.getPluginService()).thenReturn(pluginRpcService);

    underTest.retryDownload(Language.CPP);

    var argumentCaptor = ArgumentCaptor.forClass(RetryDownloadParams.class);
    verify(pluginRpcService).retryDownload(argumentCaptor.capture());
    assertThat(argumentCaptor.getValue().getConfigurationScopeId()).isNull();
    assertThat(argumentCaptor.getValue().getLanguage()).isEqualTo(Language.CPP);
  }

  private static Stream<Arguments> ideSourceProvider() {
    return Stream.of(
      Arguments.of("Visual Studio Code", "vscode"),
      Arguments.of("Some Unknown IDE", "vscode"),
      Arguments.of("Cursor", "cursor"),
      Arguments.of("Visual Studio Code Insiders", "vscode"),
      Arguments.of("VSCodium", "codium"),
      Arguments.of("Windsurf", "windsurf"),
      Arguments.of("Windsurf EU", "windsurf"),
      Arguments.of("Cursor Insider", "cursor"),
      Arguments.of("Kiro", "kiro"),
      Arguments.of("Devin", "devin"));
  }
}
