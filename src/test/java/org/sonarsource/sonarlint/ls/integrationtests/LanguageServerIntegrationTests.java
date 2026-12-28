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

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.lsp4j.CodeActionContext;
import org.eclipse.lsp4j.CodeActionParams;
import org.eclipse.lsp4j.Diagnostic;
import org.eclipse.lsp4j.DiagnosticSeverity;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.DidCloseTextDocumentParams;
import org.eclipse.lsp4j.DidOpenTextDocumentParams;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.MessageType;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.TextDocumentContentChangeEvent;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.TextDocumentItem;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.eclipse.lsp4j.WorkspaceFolder;
import org.eclipse.lsp4j.jsonrpc.ResponseErrorException;
import org.eclipse.lsp4j.jsonrpc.messages.ResponseErrorCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiAgent;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiAgentDetectionSource;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiIntegrationHost;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AiIntegrationScope;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.AuthenticateCliWithConnectionResponse.Status;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.CliAuthenticationStatus;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.CliInstallationStatus;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.GetAiIntegrationStateParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationInspectionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationState;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.McpConfigurationUpdateParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareAuthenticateCliCommandParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareCliCommandResponse;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.ai.PrepareIntegrateCliCommandParams;
import org.sonarsource.sonarlint.core.rpc.protocol.backend.config.binding.BindingSuggestionOrigin;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AcceptedBindingSuggestionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiAgentIntegrationStateObservedParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiIntegrationAction;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiIntegrationActionParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiIntegrationActionStatus;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.AiIntegrationCliStateObservedParams;
import org.sonarsource.sonarlint.core.rpc.protocol.client.telemetry.FindingsFilteredParams;
import org.sonarsource.sonarlint.core.rpc.protocol.common.CleanCodeAttribute;
import org.sonarsource.sonarlint.core.rpc.protocol.common.CleanCodeAttributeCategory;
import org.sonarsource.sonarlint.core.rpc.protocol.common.ImpactSeverity;
import org.sonarsource.sonarlint.core.rpc.protocol.common.SoftwareQuality;
import org.sonarsource.sonarlint.core.serverapi.proto.sonarqube.ws.Components;
import org.sonarsource.sonarlint.core.serverapi.proto.sonarqube.ws.Settings;
import org.sonarsource.sonarlint.core.rpc.protocol.common.Language;
import org.sonarsource.sonarlint.ls.Rule;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageClient;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer;
import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.DidLocalBranchNameChangeParams;
import org.sonarsource.sonarlint.ls.commands.ShowAllLocationsCommand;
import org.sonarsource.sonarlint.ls.util.EnumLabelsMapper;
import testutils.MockWebServerExtension;

import org.sonarsource.sonarlint.ls.SonarLintExtendedLanguageServer.StandaloneLanguage;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanguageServerIntegrationTests extends AbstractLanguageServerIntegrationTests {

  private static final String CONNECTION_ID = "known";
  private static final String TOKEN = "token";
  private static final String PYTHON_S1481 = "python:S1481";
  private static final String PYTHON_S139 = "python:S139";
  private static final String JAVA_S2168 = "java:S2168";
  private static final String GO_S1862 = "go:S1862";
  private static final String GO_S108 = "go:S108";
  @RegisterExtension
  private static final MockWebServerExtension mockWebServerExtension = MockWebServerExtension.onRandomPort();
  public static final String CLOUDFORMATION_S6273 = "cloudformation:S6273";
  public static final String DOCKER_S6476 = "docker:S6476";
  public static final String TERRAFORM_S6273 = "terraform:S6273";
  public static final String ARM_S4423 = "azureresourcemanager:S4423";
  private static Path analysisDir;

  @BeforeAll
  static void initialize() throws Exception {
    analysisDir = makeStaticTempDir();
    initialize(Map.of(
      "telemetryStorage", "not/exists",
      "productName", "SLCORE tests",
      "productVersion", "0.1",
      "showVerboseLogs", false,
      "productKey", "productKey",
      "additionalAttributes", Map.of(
        "extra", "value")), new WorkspaceFolder(analysisDir.toUri().toString(), "AnalysisDir"));
  }

  @BeforeEach
  void prepare() throws IOException {
    client.isIgnoredByScm = false;
    org.apache.commons.io.FileUtils.cleanDirectory(analysisDir.toFile());
    mockWebServerExtension.addStringResponse("/api/system/status", "{\"status\": \"UP\", \"version\": \"2025.1\", \"id\": \"xzy\"}");
    mockWebServerExtension.addProtobufResponse("/api/settings/values.protobuf", Settings.Values.newBuilder().build());
    mockWebServerExtension.addStringResponse("/api/authentication/validate?format=json", "{\"valid\": true}");
    mockWebServerExtension.addProtobufResponse("/api/components/search.protobuf?qualifiers=TRK&ps=500&p=1", Components.SearchWsResponse.newBuilder().build());
  }

  @Test
  void shouldForwardCliAuthenticationToBackend() throws Exception {
    var response = lsProxy.authenticateCliWithConnection(new AuthenticateCliWithConnectionParams("unknown")).get(60, SECONDS);

    assertThat(response.getStatus()).isEqualTo(Status.FAILED);
    assertThat(response.getMessage()).isNotBlank();
  }

  @Test
  void shouldExposeAiIntegrationOperations() throws Exception {
    var integrationState = lsProxy.getIntegrationState(new GetAiIntegrationStateParams(AiIntegrationHost.VSCODE,
      List.of(AiAgent.CLAUDE_CODE), AiIntegrationScope.GLOBAL, null)).get();
    assertThat(integrationState.getAgents()).singleElement().satisfies(capability -> {
      assertThat(capability.getAgent()).isEqualTo(AiAgent.CLAUDE_CODE);
      assertThat(capability.isCliIntegrationSupported()).isTrue();
    });
    assertThat(integrationState.getCliIntegrations()).extracting(state -> state.getAgent())
      .containsExactly(AiAgent.CLAUDE_CODE, AiAgent.GITHUB_COPILOT_CLI, AiAgent.CODEX, AiAgent.CURSOR, AiAgent.ANTIGRAVITY);

    var cliCommand = lsProxy.prepareInstallCliCommand().get();
    assertThat(cliCommand.isInteractive()).isTrue();

    var content = "{\"mcpServers\": {\"other\": {\"command\": \"other\"}}}";
    var inspection = lsProxy.inspectMcpConfiguration(new McpConfigurationInspectionParams(AiAgent.CLAUDE_CODE, content)).get();
    assertThat(inspection.getState()).isEqualTo(McpConfigurationState.NOT_CONFIGURED);

    var sonarMcpConfiguration = """
      {
        "command": "docker",
        "args": ["run", "--init", "--pull=always", "-i", "--rm", "-e", "SONARQUBE_TOKEN", "-e", "SONARQUBE_URL", "-e", "SONARQUBE_IDE_PORT", "sonarsource/sonarqube-mcp"],
        "env": {
          "SONARQUBE_URL": "http://localhost",
          "SONARQUBE_TOKEN": "test-token",
          "SONARQUBE_IDE_PORT": "64120"
        }
      }
      """;
    var updatePlan = lsProxy.planMcpConfigurationUpdate(new McpConfigurationUpdateParams(AiAgent.CLAUDE_CODE, content, sonarMcpConfiguration)).get();
    assertThat(updatePlan.getUpdatedContent()).contains("\"other\"", "\"sonarqube\"");

    assertPreparedCliCommand(lsProxy.prepareAuthenticateCliCommand(
      new PrepareAuthenticateCliCommandParams("https://next.sonarqube.com/sonarqube", null, null)));
    assertPreparedCliCommand(lsProxy.prepareIntegrateCliCommand(new PrepareIntegrateCliCommandParams(AiAgent.CLAUDE_CODE)));
  }

  @Test
  void aiIntegrationNotificationsShouldCallTelemetry() throws Exception {
    assertThatCode(() -> lsProxy.aiIntegrationAction(new AiIntegrationActionParams(
      AiIntegrationAction.INSTALL_CLI, AiIntegrationActionStatus.SUCCEEDED, AiAgent.CLAUDE_CODE, AiIntegrationHost.VSCODE)))
      .doesNotThrowAnyException();
    assertThatCode(() -> lsProxy.aiIntegrationCliStateObserved(new AiIntegrationCliStateObservedParams(
      CliInstallationStatus.INSTALLED, CliAuthenticationStatus.AUTHENTICATED, AiIntegrationHost.VSCODE)))
      .doesNotThrowAnyException();
    assertThatCode(() -> lsProxy.aiAgentIntegrationStateObserved(new AiAgentIntegrationStateObservedParams(
      AiAgent.CLAUDE_CODE, List.of(AiAgentDetectionSource.IDE), McpConfigurationState.NOT_CONFIGURED, AiIntegrationHost.VSCODE)))
      .doesNotThrowAnyException();

    // Round-trip so the server has consumed the notifications above before the JVM exits.
    assertThat(lsProxy.prepareInstallCliCommand().get(60, SECONDS).isInteractive()).isTrue();
  }

  private static void assertPreparedCliCommand(CompletableFuture<PrepareCliCommandResponse> future) throws Exception {
    try {
      var response = future.get(60, SECONDS);
      assertThat(response.getExecutable()).isNotBlank();
      assertThat(response.getArguments()).isNotNull();
    } catch (ExecutionException e) {
      assertThat(e.getCause()).isInstanceOf(ResponseErrorException.class);
      var responseError = ((ResponseErrorException) e.getCause()).getResponseError();
      assertThat(responseError.getCode()).isEqualTo(ResponseErrorCode.InternalError.getValue());
      assertThat(responseError.getMessage() + responseError.getData()).contains("A working SonarQube CLI installation is required");
    }
  }

  @Test
  void analyzeSimpleJsFileOnOpen() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    var uri = getUri("analyzeSimpleJsFileOnOpen.js", analysisDir);
    didOpen(uri, "javascript", "function foo() {\n  let toto = 0;\n  let plouf = 0;\n}");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(1, 6, 1, 10, "javascript:S1481", "sonarqube", "Remove the declaration of the unused 'toto' variable.", DiagnosticSeverity.Warning),
        tuple(2, 6, 2, 11, "javascript:S1481", "sonarqube", "Remove the declaration of the unused 'plouf' variable.", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleTsFileOnOpen() throws Exception {
    var tsconfig = temp.resolve("tsconfig.json");
    Files.write(tsconfig, "{}".getBytes(StandardCharsets.UTF_8));
    var uri = getUri("analyzeSimpleTsFileOnOpen.ts", analysisDir);

    didOpen(uri, "typescript", "function foo() {\n if(bar() && bar()) { return 42; }\n}");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(tuple(1, 13, 1, 18, "typescript:S1764", "sonarqube", "Correct one of the identical sub-expressions on both sides of operator \"&&\" [+1 location]",
        DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleGoFileOnOpen() throws Exception {
    setRulesConfig(client.globalSettings, GO_S1862, "on"); // NB: make sure the tested rule is enabled
    notifyConfigurationChangeOnClient();

    var uri = getUri("analyzeSimpleGoFileOnOpen.go", analysisDir);

    didOpen(uri, "go", """
      package main
      import "fmt"
      func main() {
      	if condition1 {
      	} else if condition1 { // Noncompliant
      	}
      }
      """);
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(3, 15, 4, 2, GO_S108, "sonarqube", "Either remove or fill this block of code.", DiagnosticSeverity.Warning),
        tuple(4, 11, 4, 21, GO_S1862, "sonarqube", "This condition duplicates the one on line 4. [+1 location]", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleCloudFormationFileOnOpen() throws Exception {
    setRulesConfig(client.globalSettings, CLOUDFORMATION_S6273, "on"); // NB: make sure the tested rule is enabled
    notifyConfigurationChangeOnClient();

    var uri = getUri("sampleCloudFormation.yaml", analysisDir);

    didOpen(uri, "yaml", """
      AWSTemplateFormatVersion: 2010-09-09
      Resources:
        S3Bucket:
          Type: 'AWS::S3::Bucket'
          Properties:
            BucketName: "mybucketname"
            Tags:
              - Key: "anycompany:cost-center" # Noncompliant
                Value: "Accounting"
              - Key: "anycompany:EnvironmentType" # Noncompliant
                Value: "PROD"
      """);

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(7, 15, 7, 39, CLOUDFORMATION_S6273,
          "sonarqube", "Rename tag key \"anycompany:cost-center\" to match the regular expression \"^(([^:]++:)*+([A-Z][A-Za-z]*+))$\".",
          DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleDockerFileOnOpen() throws Exception {
    setRulesConfig(client.globalSettings, DOCKER_S6476, "on"); // NB: make sure the tested rule is enabled
    notifyConfigurationChangeOnClient();

    var uri = getUri("Dockerfile", analysisDir);

    didOpen(uri, "docker", "from ubuntu:22.04 as jammy\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(0, 18, 0, 20, DOCKER_S6476, "sonarqube", "Replace \"as\" with upper case format \"AS\".", DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 4, DOCKER_S6476, "sonarqube", "Replace \"from\" with upper case format \"FROM\".", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleTerraformFileOnOpen() throws Exception {
    setRulesConfig(client.globalSettings, TERRAFORM_S6273, "on"); // NB: make sure the tested rule is enabled
    notifyConfigurationChangeOnClient();

    var uri = getUri("sampleTerraform.tf", analysisDir);

    didOpen(uri, "terraform", """
      resource "aws_s3_bucket" "mynoncompliantbucket" {
        bucket = "mybucketname"
      
        tags = {
          "anycompany:cost-center" = "Accounting" # Noncompliant
        }
      }
      """);

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(4, 4, 4, 28, TERRAFORM_S6273, "sonarqube",
          "Rename tag key \"anycompany:cost-center\" to match the regular expression \"^(([^:]++:)*+([A-Z][A-Za-z]*+))$\".", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleBicepFileOnOpen() throws Exception {
    setRulesConfig(client.globalSettings, ARM_S4423, "on");
    notifyConfigurationChangeOnClient();

    var uri = getUri("sampleBicep.bicep", analysisDir);

    didOpen(uri, "bicep", """
      resource mysqlDbServer 'Microsoft.DBforMySQL/servers@2017-12-01' = {
        name: 'example'
        properties: {
          minimalTlsVersion: 'TLS1_0'
        }
      }
      """);

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(3, 4, 3, 31, ARM_S4423, "sonarqube",
          "Change this code to disable support of older TLS versions.", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleArmJsonFileOnOpen() throws Exception {
    setRulesConfig(client.globalSettings, ARM_S4423, "on");
    notifyConfigurationChangeOnClient();

    var uri = getUri("sampleArm.json", analysisDir);

    didOpen(uri, "json", """
      {
        "$schema": "https://schema.management.azure.com/schemas/2019-04-01/deploymentTemplate.json#",
        "contentVersion": "1.0.0.0",
        "resources": [
          {
            "type": "Microsoft.DBforMySQL/servers",
            "apiVersion": "2017-12-01",
            "name": "Raise an issue: older TLS versions shouldn't be allowed",
            "properties": {
              "minimalTlsVersion": "TLS1_0"
            }
          }
        ]
      }
      """);

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(9, 8, 9, 37, ARM_S4423, "sonarqube",
          "Change this code to disable support of older TLS versions.", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimplePythonFileOnOpen() throws Exception {
    var uri = getUri("analyzeSimplePythonFileOnOpen.py", analysisDir);

    didOpen(uri, "python", "def foo():\n  print 'toto'\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(1, 2, 1, 7, "python:PrintStatementUsage", "sonarqube", "Replace print statement by built-in function.", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimplePythonFileWithCustomRuleConfig() throws Exception {
    var uri = getUri("analyzeSimplePyFileWithCustomRuleConfig.py", analysisDir);
    var pySource = "def foo():\n  toto = 0\n  plouf = 0   # This is a trailing comment that can be very very long\n";

    // Default configuration should result in 2 issues for rule S1481

    didOpen(uri, "python", pySource);
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(1, 2, 1, 6, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"toto\".", DiagnosticSeverity.Warning),
        tuple(2, 2, 2, 7, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"plouf\".", DiagnosticSeverity.Warning)));

    client.clear();

    // Update rules configuration: disable S1481, enable S139
    setRulesConfig(client.globalSettings, PYTHON_S1481, "off", PYTHON_S139, "on");
    notifyConfigurationChangeOnClient();

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(2, 14, 2, 69, PYTHON_S139, "sonarqube", "Move this trailing comment on the previous empty line.", DiagnosticSeverity.Warning)
        // Expected issues on python:S1481 are suppressed by rule configuration
      ));
  }

  @Test
  void analyzeEscapedFileWithUnsavedChangesThroughEmbeddedServer() throws Exception {
    var dir = Files.createDirectories(analysisDir.resolve("(app)").resolve("@slot"));
    var file = Files.createFile(dir.resolve("example.py"));
    var indexedUri = file.toUri().toString();
    var editorUri = indexedUri.replace("(app)", "%28app%29").replace("@slot", "%40slot");
    didOpen(editorUri, "python", "def Foo():\n  pass # Empty\n");
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(editorUri)).extracting(diagnostic -> diagnostic.getCode().getLeft()).contains("python:S1542"));

    didChange(editorUri, "def foo():\n  toto = 0\n");
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(editorUri)).extracting(diagnostic -> diagnostic.getCode().getLeft()).contains(PYTHON_S1481));
    awaitUntilAsserted(() -> assertThat(client.embeddedServerPort).isPositive());
    var body = new Gson().toJson(Map.of("fileAbsolutePaths", List.of(file.toString())));
    var request = HttpRequest.newBuilder(URI.create("http://localhost:" + client.embeddedServerPort + "/sonarlint/api/analysis/files"))
      .header("Origin", "http://localhost:" + client.embeddedServerPort)
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body))
      .build();
    var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(response.body()).contains(PYTHON_S1481);

    didClose(editorUri);
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(editorUri)).isEmpty());
  }

  @Test
  void analyzePythonFileWithDuplicatedStringOnOpen() throws Exception {
    var uri = getUri("@analyzePythonFileWithDuplicatedStringOnOpen.py", analysisDir);
    var editorUri = uri.replace("@", "%40");

    didOpen(editorUri, "python", "def foo():\n  print('/toto')\n  print('/toto')\n  print('/toto')\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(editorUri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(1, 8, 1, 15, "python:S1192", "sonarqube", "Define a constant instead of duplicating this literal '/toto' 3 times. [+2 locations]", DiagnosticSeverity.Warning)));

    var d = client.getDiagnostics(editorUri).get(0);
    var codeActionParams = new CodeActionParams(new TextDocumentIdentifier(editorUri), d.getRange(), new CodeActionContext(List.of(d)));
    var codeActions = lsProxy.getTextDocumentService().codeAction(codeActionParams).get();
    assertThat(codeActions).hasSize(3);
    var allLocationsAction = codeActions.get(1).getRight();
    assertThat(allLocationsAction.getCommand().getCommand()).isEqualTo(ShowAllLocationsCommand.ID);
    assertThat(allLocationsAction.getCommand().getArguments()).hasSize(1);
  }

  @Test
  void analyzeSimplePhpFileOnOpen() throws Exception {
    var uri = getUri("foo.php", analysisDir);

    didOpen(uri, "php", "<?php\nfunction foo() {\n  echo(\"Hello\");\n}\n?>");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(0, 0, 0, 0, "php:S113", "sonarqube", "Add a new line at the end of this file.", DiagnosticSeverity.Warning),
        tuple(2, 2, 2, 15, "php:S6600", "sonarqube", "Remove the parentheses from this \"echo\" call.", DiagnosticSeverity.Warning),
        tuple(4, 0, 4, 2, "php:S1780", "sonarqube", "Remove this closing tag \"?>\".", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleHtmlFileOnOpen() throws Exception {
    var uri = getUri("foo.html", analysisDir);

    didOpen(uri, "html", "<html><body></body></html>");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(0, 0, 0, 6, "Web:DoctypePresenceCheck", "sonarqube", "Insert a <!DOCTYPE> declaration to before this <html> tag.",
          DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 6, "Web:S5254", "sonarqube", "Add \"lang\" and/or \"xml:lang\" attributes to this \"<html>\" element",
          DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 26, "Web:PageWithoutTitleCheck", "sonarqube", "Add a <title> tag to this page.", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleJspFileOnOpen() throws Exception {
    var uri = getUri("foo1.html", analysisDir);

    didOpen(uri, "jsp", "<html><body></body></html>");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(0, 0, 0, 6, "Web:DoctypePresenceCheck", "sonarqube", "Insert a <!DOCTYPE> declaration to before this <html> tag.",
          DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 6, "Web:S5254", "sonarqube", "Add \"lang\" and/or \"xml:lang\" attributes to this \"<html>\" element",
          DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 26, "Web:PageWithoutTitleCheck", "sonarqube", "Add a <title> tag to this page.", DiagnosticSeverity.Warning)));
  }

  @Test
  void noIssueOnTestJSFiles() throws Exception {
    setTestFilePattern(getFolderSettings(analysisDir.toUri().toString()), "{**/*Test*}");
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();

    var jsContent = "function foo() {\n  let toto = 0;\n}";
    var fooTestUri = getUri("fooTest.js", analysisDir);
    didOpen(fooTestUri, "javascript", jsContent);

    assertAnalysisLogsContains(0, 0);
    assertThat(client.getDiagnostics(fooTestUri)).isEmpty();
    client.clear();

    setTestFilePattern(getFolderSettings(analysisDir.toUri().toString()), "{**/*MyTest*}");
    notifyConfigurationChangeOnClient();

    didChange(fooTestUri, jsContent);
    assertAnalysisLogsContains(1, 0);
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(fooTestUri)).hasSize(1));

    client.logs.clear();

    var fooMyTestUri = getUri("fooMyTest.js", analysisDir);
    didOpen(fooMyTestUri, "javascript", jsContent);

    assertAnalysisLogsContains(0, 0);

    assertThat(client.getDiagnostics(fooMyTestUri)).isEmpty();
  }

  @Test
  void analyzeSimplePythonFileOnChange() throws Exception {
    var uri = getUri("analyzeSimplePythonFileOnChange.py", analysisDir);
    didOpen(uri, "python", "def Foo():\n  pass # Empty\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(tuple(0, 4, 0, 7, "python:S1542", "sonarqube", "Rename function \"Foo\" to match the regular expression ^[a-z_][a-z0-9_]*$.", DiagnosticSeverity.Warning)));

    didChange(uri, "def foo():\n  toto = 0\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(tuple(1, 2, 1, 6, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"toto\".", DiagnosticSeverity.Warning)));
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void cleanUpDiagnosticsOnFileClose() throws IOException {
    var uri = getUri("foo2.html", analysisDir);

    didOpen(uri, "html", "<html><body></body></html>");
    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(0, 0, 0, 6, "Web:DoctypePresenceCheck", "sonarqube", "Insert a <!DOCTYPE> declaration to before this <html> tag.",
          DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 6, "Web:S5254", "sonarqube", "Add \"lang\" and/or \"xml:lang\" attributes to this \"<html>\" element",
          DiagnosticSeverity.Warning),
        tuple(0, 0, 0, 26, "Web:PageWithoutTitleCheck", "sonarqube", "Add a <title> tag to this page.", DiagnosticSeverity.Warning)));

    didClose(uri);

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri)).isEmpty());
  }

  @Test
  void analyzeSimpleXmlFileOnOpen() throws Exception {
    var uri = getUri("analyzeSimpleXmlFileOnOpen.xml", analysisDir);

    didOpen(uri, "xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
      "<root>\n" +
      "  <!-- TODO Add content -->\n" +
      "</root>\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(2, 2, 2, 27, "xml:S1135", "sonarqube", "Complete the task associated to this \"TODO\" comment.", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeSimpleCssFileOnOpen() throws Exception {
    var uri = getUri("analyzeSimpleCssFileOnOpen.css", analysisDir);

    didOpen(uri, "css", "* {}\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(0, 2, 0, 4, "css:S4658", "sonarqube", "Empty block", DiagnosticSeverity.Warning)));
  }

  @Test
  void shouldAnalyzeLatestChange() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();

    var uri = getUri("delayAnalysisOnChange.py", analysisDir);

    didOpen(uri, "python", "def foo():\n  print('Error code %d' % '42')\n");

    assertAnalysisLogsContains(1, 0);

    client.logs.clear();

    // Emulate two quick changes, should only trigger one analysis
    lsProxy.getTextDocumentService()
      .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2),
        List.of(new TextDocumentContentChangeEvent("def foo():\n  toto = 0\n"))));
    Thread.sleep(50); // Small delay to ensure the changes are batched together
    lsProxy.getTextDocumentService()
      .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 3),
        List.of(new TextDocumentContentChangeEvent("def foo():\n  toto = 0\n  plouf = 0\n"))));

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(1, 2, 1, 6, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"toto\".", DiagnosticSeverity.Warning),
        tuple(2, 2, 2, 7, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"plouf\".", DiagnosticSeverity.Warning)));
  }

  @Test
  void noAnalysisOnNullContent() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();

    var uri = getUri("foo.py", analysisDir);
    // SLVSCODE-157 - Open/Close/Open/Close triggers a race condition that nullifies content
    lsProxy.getTextDocumentService()
      .didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "python", 1, "# Nothing to see here\n")));
    lsProxy.getTextDocumentService()
      .didClose(new DidCloseTextDocumentParams(new TextDocumentIdentifier(uri)));
    lsProxy.getTextDocumentService()
      .didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "python", 1, "# Nothing to see here\n")));
    lsProxy.getTextDocumentService()
      .didClose(new DidCloseTextDocumentParams(new TextDocumentIdentifier(uri)));

    assertAnalysisLogsContains(0, 0);
    assertThat(client.getDiagnostics(uri)).isEmpty();
  }

  @Test
  void vcsIgnoredShouldNotAnalyzed() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();
    client.logs.clear();

    // Initialize git repository
    Git git = Git.init().setDirectory(analysisDir.toFile()).call();
    // avoid NoHeadException
    git.commit().setMessage("First snow").call();

    var uri = getUri("foo.py", analysisDir);
    var gitignorePath = analysisDir.resolve(".gitignore");
    var gitignoreContent = "foo.py";

    Files.writeString(gitignorePath, gitignoreContent, StandardOpenOption.CREATE);

    didOpen(uri, "python", "# Nothing to see here\n");

    awaitUntilAsserted(() -> assertThat(client.logs).extracting(withoutTimestamp())
      .contains("[Info] [sonarlint : sonarlint-analysis-scheduler] No file to analyze"));
    assertThat(client.getDiagnostics(uri)).isEmpty();
  }

  @Test
  void optOutTelemetry() {
    // Ensure telemetry is disabled and enable verbose logs
    setDisableTelemetry(client.globalSettings, true);
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();

    // We are using the global system property to disable telemetry in tests, so this assertion do not pass
    // assertLogContainsInOrder( "Telemetry disabled");

    // Enable telemetry
    setDisableTelemetry(client.globalSettings, false);
    notifyConfigurationChangeOnClient();

    waitForLogToContain(
      String.format(
        "Global settings updated: WorkspaceSettings[analysisExcludes=,automaticAnalysis=true,connections={%s=ServerConnectionSettings[connectionId=%s,disableNotifications=false," +
          "organizationKey=<null>,region=<null>,serverUrl=%s]},disableTelemetry=false,excludedRules=[],focusOnNewCode=false,ideLabsEnabled=false,includedRules=[]," +
          "pathToNodeExecutable=<null>,ruleParameters={},showVerboseLogs=true]",
        CONNECTION_ID, CONNECTION_ID, mockWebServerExtension.url("/")));
    // We are using the global system property to disable telemetry in tests, so this assertion do not pass
  }

  @Test
  void testUnknownCommand() {
    assertThatThrownBy(() -> lsProxy.getWorkspaceService().executeCommand(new ExecuteCommandParams("unknown", Collections.emptyList())).get())
      .isInstanceOf(ExecutionException.class)
      .hasCauseInstanceOf(ResponseErrorException.class)
      .satisfies(e -> {
        var responseError = ((ResponseErrorException) e.getCause()).getResponseError();
        assertThat(responseError.getCode()).isEqualTo(ResponseErrorCode.InvalidParams.getValue());
        assertThat(responseError.getMessage()).isEqualTo("Unsupported command: unknown");
      });
  }

  @Test
  void test_command_open_standalone_rule_desc_with_unknown_diagnostic_rule() throws ExecutionException, InterruptedException {
    lsProxy.getWorkspaceService().executeCommand(new ExecuteCommandParams("SonarLint.OpenStandaloneRuleDesc", List.of("unknown:rule"))).get();
    await().atMost(10, SECONDS).untilAsserted(() -> assertThat(client.shownMessages)
      .contains(new MessageParams(MessageType.Error, "Can't show rule details for unknown rule with key: unknown:rule")));
  }

  @Test
  void test_command_open_standalone_rule_desc() throws Exception {
    client.showRuleDescriptionLatch = new CountDownLatch(1);
    lsProxy.getWorkspaceService().executeCommand(new ExecuteCommandParams("SonarLint.OpenStandaloneRuleDesc", List.of("javascript:S930"))).get();
    assertTrue(client.showRuleDescriptionLatch.await(1, TimeUnit.MINUTES));

    var firstTabNonContextualInfo = client.ruleDesc.getHtmlDescriptionTabs()[0].getRuleDescriptionTabNonContextual();
    var htmlContent = firstTabNonContextualInfo != null ? firstTabNonContextualInfo.getHtmlContent() : "";

    assertThat(client.ruleDesc.getKey()).isEqualTo("javascript:S930");
    assertThat(client.ruleDesc.getName()).isEqualTo("Function calls should not pass extra arguments");
    assertThat(htmlContent)
      .contains("When you call a function in JavaScript and provide more arguments than the function expects, the extra arguments are simply ignored by the\n" +
        "function.");
    assertThat(client.ruleDesc.getType()).isNull();
    assertThat(client.ruleDesc.getSeverity()).isNull();
    assertThat(client.ruleDesc.getCleanCodeAttributeCategory()).isEqualTo("Intentionality");
    assertThat(client.ruleDesc.getCleanCodeAttribute()).isEqualTo("Not logical");
    assertThat(client.ruleDesc.getImpacts()).containsExactly(Map.entry("Reliability", "High"));
    assertThat(client.ruleDesc.getParameters()).isEmpty();
    assertThat(client.ruleDesc.getHtmlDescriptionTabs()).hasSize(2);
  }

  @Test
  void test_clean_code_taxonomy_fields_are_present() throws Exception {
    client.showRuleDescriptionLatch = new CountDownLatch(1);
    lsProxy.getWorkspaceService().executeCommand(new ExecuteCommandParams("SonarLint.OpenStandaloneRuleDesc", List.of(JAVA_S2168))).get();
    assertTrue(client.showRuleDescriptionLatch.await(1, TimeUnit.MINUTES));

    assertThat(client.ruleDesc.getKey()).isEqualTo(JAVA_S2168);
    assertThat(client.ruleDesc.getCleanCodeAttribute()).isEqualTo(EnumLabelsMapper.cleanCodeAttributeToLabel(CleanCodeAttribute.COMPLETE));
    assertThat(client.ruleDesc.getCleanCodeAttributeCategory()).isEqualTo(EnumLabelsMapper.cleanCodeAttributeCategoryToLabel(CleanCodeAttributeCategory.INTENTIONAL));
    assertThat(client.ruleDesc.getImpacts())
      .containsExactly(Map.entry(EnumLabelsMapper.softwareQualityToLabel(SoftwareQuality.RELIABILITY), EnumLabelsMapper.impactSeverityToLabel(ImpactSeverity.BLOCKER)));
  }

  @Test
  void test_command_open_standalone_rule_desc_with_params() throws Exception {
    client.showRuleDescriptionLatch = new CountDownLatch(1);
    lsProxy.getWorkspaceService().executeCommand(new ExecuteCommandParams("SonarLint.OpenStandaloneRuleDesc", List.of(PYTHON_S139))).get();
    assertTrue(client.showRuleDescriptionLatch.await(1, TimeUnit.MINUTES));

    var firstTabNonContextualInfo = client.ruleDesc.getHtmlDescriptionTabs()[0].getRuleDescriptionTabNonContextual();
    var htmlContent = firstTabNonContextualInfo != null ? firstTabNonContextualInfo.getHtmlContent() : "";

    assertThat(client.ruleDesc.getKey()).isEqualTo(PYTHON_S139);
    assertThat(client.ruleDesc.getName()).isEqualTo("Comments should not be located at the end of lines of code");
    assertThat(htmlContent).contains("This rule verifies that single-line comments are not located at the ends of lines of code.");
    assertThat(client.ruleDesc.getCleanCodeAttribute()).isEqualTo("Not formatted");
    assertThat(client.ruleDesc.getImpacts()).containsEntry("Maintainability", "Low");
    assertThat(client.ruleDesc.getParameters()).hasSize(1)
      .extracting(SonarLintExtendedLanguageClient.RuleParameter::getName, SonarLintExtendedLanguageClient.RuleParameter::getDescription,
        SonarLintExtendedLanguageClient.RuleParameter::getDefaultValue)
      .containsExactly(
        tuple("legalTrailingCommentPattern",
          "Pattern for text of trailing comments that are allowed. By default, Mypy and Black pragma comments as well as comments containing only one word.",
          "^#\\s*+([^\\s]++|fmt.*|type.*|noqa.*)$"));
  }

  @Test
  void testCodeAction_with_diagnostic_rule() throws Exception {
    var uri = getUri("analyzeSimpleJsFileOnOpen.js", analysisDir);
    didOpen(uri, "javascript", """
      function sum(a, b) {
        return a + b;
      }
      sum(1, 2, 3);
      """);

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .hasSize(1));

    var range = new Range(new Position(1, 0), new Position(1, 10));
    var issueId = ((JsonObject) client.getDiagnostics(uri).get(0).getData()).get("entryKey").getAsString();

    var codeActionParams = new CodeActionParams(new TextDocumentIdentifier(uri), range, new CodeActionContext(List.of(client.getDiagnostics(uri).get(0))));
    var list = lsProxy.getTextDocumentService().codeAction(codeActionParams).get();
    assertThat(list).hasSize(3);
    var codeAction = list.get(0).getRight();
    assertThat(codeAction.getTitle()).isEqualTo("SonarQube: Show issue details for 'javascript:S930'");
    var openRuleDesc = codeAction.getCommand();
    assertThat(openRuleDesc.getCommand()).isEqualTo("SonarLint.ShowIssueDetailsCodeAction");
    assertThat(openRuleDesc.getArguments()).hasSize(2);
    assertThat(((JsonPrimitive) openRuleDesc.getArguments().get(0)).getAsString()).isEqualTo(issueId);
    assertThat(((JsonPrimitive) openRuleDesc.getArguments().get(1)).getAsString()).isEqualTo(uri);
    var showAllLocationsCodeAction = list.get(1).getRight();
    assertThat(showAllLocationsCodeAction.getTitle()).isEqualTo("SonarQube: Show all locations for issue 'javascript:S930'");
    var disableRuleCodeAction = list.get(2).getRight();
    assertThat(disableRuleCodeAction.getTitle()).isEqualTo("SonarQube: Deactivate rule 'javascript:S930'");
    var disableRule = disableRuleCodeAction.getCommand();
    assertThat(disableRule.getCommand()).isEqualTo("SonarLint.DeactivateRule");
    assertThat(disableRule.getArguments()).hasSize(1);
    assertThat(((JsonPrimitive) disableRule.getArguments().get(0)).getAsString()).isEqualTo("javascript:S930");
  }

  @Test
  void testListAllRules() {
    String[] languages = new String[]{"AzureResourceManager", "C", "C++", "CSS", "C#", "CloudFormation", "Docker", "Go", "HTML", "IPython Notebooks", "Java",
      "JavaScript", "Kubernetes", "PHP", "Python", "Secrets", "Terraform", "TypeScript", "XML"};
    awaitUntilAsserted(() -> assertThat(lsProxy.listAllRules().join()).containsOnlyKeys(languages));

    awaitUntilAsserted(() -> assertThat(lsProxy.listAllRules().join().get("HTML"))
      .extracting(Rule::getKey, Rule::getName, Rule::isActiveByDefault)
      .contains(tuple("Web:PageWithoutTitleCheck", "\"<title>\" should be present in all pages", true)));
  }

  @Test
  void logErrorWhenClientFailedToReturnConfiguration(@TempDir Path tempDir) {
    // No workspaceFolderPath settings registered in the client mock, so it should fail when server will request workspaceFolderPath
    // configuration
    var folderUri = tempDir.toUri().toString();

    addFolder(folderUri, "No config");

    waitForLogToContainPattern("\\[Error.*\\] Unable to fetch configuration of folder " + folderUri + ".*");
    waitForLogToContainPattern("(?s).*Internal error.*");
  }

  @Test
  void fetchWorkspaceFolderConfigurationWhenAdded() {
    var folderUri = "file:///added_uri";
    setShowVerboseLogs(client.globalSettings, true);
    setTestFilePattern(getFolderSettings(folderUri), "another pattern");
    notifyConfigurationChangeOnClient();

    addFolder(folderUri, "Added");

    waitForLogToContain(
      "Workspace folder 'WorkspaceFolder[name=Added,uri=file:///added_uri]' configuration updated: WorkspaceFolderSettings[analyzerProperties={sonar.cs.file.suffixes=.cs, sonar" +
        ".cs.internal.loadProjectsTimeout=60, sonar.cs.internal.useNet6=true, sonar.cs.internal.loadProjectOnDemand=false},connectionId=<null>,pathToCompileCommands=<null>," +
        "projectKey=<null>,testFilePattern=another pattern]");
  }

  @Test
  void test_analysis_logs_disabled() throws Exception {
    client.folderSettings.computeIfAbsent(analysisDir.toUri().toString(), f -> new HashMap<>());
    Thread.sleep(1000);
    client.logs.clear();

    var uri = getUri("testAnalysisLogsDisabled.py", analysisDir);
    didOpen(uri, "python", "def foo():\n  toto = 0\n");

    assertAnalysisLogsContains(1, 0);
  }

  @Test
  void test_debug_logs_enabled() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();
    Thread.sleep(1000);
    client.logs.clear();

    var uri = getUri("testAnalysisLogsDebugEnabled.py", analysisDir);
    didOpen(uri, "python", "def foo():\n  toto = 0\n");

    assertAnalysisLogsContains(1, 0);
  }

  @Test
  void test_analysis_logs_enabled() throws Exception {
    notifyConfigurationChangeOnClient();
    Thread.sleep(1000);
    client.logs.clear();

    var uri = getUri("testAnalysisLogsEnabled.py", analysisDir);
    didOpen(uri, "python", "def foo():\n  toto = 0\n");

    awaitUntilAsserted(() -> assertThat(client.logs)
      .filteredOn(notFromContextualTSserver())
      .extracting(withoutTimestampAndMillis())
      .contains(
        "[Info] [sonarlint : sonarlint-analysis-scheduler] Index files",
        "[Info] [sonarlint : Report about progress of file indexation] 1 file indexed",
        "[Info] [org.sonar.plugins.python.MultiFileProgressReport : rules execution] 1 source file to be analyzed",
        "[Info] [sonarlint : sonarlint-analysis-scheduler] Analysis detected 1 issue and 0 Security Hotspots in XXXms"));
  }

  @Test
  void test_analysis_with_debug_logs_enabled() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();
    Thread.sleep(1000);
    client.logs.clear();

    var uri = getUri("testAnalysisLogsWithDebugEnabled.py", analysisDir);
    didOpen(uri, "python", "def foo():\n  toto = 0\n");

    awaitUntilAsserted(() -> assertThat(client.logs)
      .filteredOn(notFromContextualTSserver())
      .extracting(withoutTimestampAndMillis())
      .contains(
        "[Info] [sonarlint : sonarlint-analysis-scheduler] Index files",
        "[Debug] [sonarlint : sonarlint-analysis-scheduler] Language of file \"" + uri + "\" is set to \"PYTHON\"",
        "[Info] [sonarlint : Report about progress of file indexation] 1 file indexed",
        "[Debug] [sonarlint : sonarlint-analysis-scheduler] Execute Sensor: Python Sensor",
        "[Info] [sonarlint : sonarlint-analysis-scheduler] Analysis detected 1 issue and 0 Security Hotspots in XXXms"));
  }

  @Test
  @Disabled("Disabled until we can tell apart 0 issues from failed analysis")
  void preservePreviousDiagnosticsWhenFileHasParsingErrors() throws Exception {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();
    var uri = getUri("parsingError.py", analysisDir);

    didOpen(uri, "python", "def foo():\n  print 'toto'\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(1, 2, 1, 7, "python:PrintStatementUsage", "sonarqube", "Replace print statement by built-in function.", DiagnosticSeverity.Warning)));

    client.logs.clear();

    didChange(uri, "def foo()\n  print 'toto'\n");

    awaitUntilAsserted(() -> assertThat(client.logs)
      .extracting(withoutTimestamp())
      .contains("[Error] Unable to parse file: [uri=" + uri + "]"));

    Thread.sleep(1000);

    assertThat(client.getDiagnostics(uri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(), Diagnostic::getSeverity)
      .containsExactly(
        tuple(1, 2, 1, 7, "python:PrintStatementUsage", "sonarqube", "Replace print statement by built-in function.", DiagnosticSeverity.Warning));
  }

  @Test
  void updateBranchNameShouldLogAMessage() {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();

    lsProxy.didLocalBranchNameChange(new DidLocalBranchNameChangeParams("file:///some_folder", "some/branch/name"));

    waitForLogToContain("Folder file:///some_folder is now on branch some/branch/name.");

    assertThat(client.referenceBranchNameByFolder.get("file:///some_folder")).isNull();
  }

  @Test
  void updateBranchNameWithNullBranchShouldLogAnotherMessage() {
    setShowVerboseLogs(client.globalSettings, true);
    notifyConfigurationChangeOnClient();

    lsProxy.didLocalBranchNameChange(new DidLocalBranchNameChangeParams("file:///some_folder", null));

    waitForLogToContain("Folder file:///some_folder is now on an unknown branch.");

    assertThat(client.referenceBranchNameByFolder.get("file:///some_folder")).isNull();
  }

  @Test
  void testCheckConnectionWithUnknownConnection() throws ExecutionException, InterruptedException {
    String unknownConnectionId = "unknown";
    SonarLintExtendedLanguageServer.ConnectionCheckParams testParams = new SonarLintExtendedLanguageServer.ConnectionCheckParams(unknownConnectionId);
    CompletableFuture<SonarLintExtendedLanguageClient.ConnectionCheckResult> result = lsProxy.checkConnection(testParams);

    SonarLintExtendedLanguageClient.ConnectionCheckResult actual = result.get();
    assertThat(actual).isNotNull();
    assertThat(actual.getConnectionId()).isEqualTo(unknownConnectionId);
    assertThat(actual.getReason()).isEqualTo("Connection 'unknown' is unknown");
  }

  @Test
  void testCheckNewSqConnection() throws ExecutionException, InterruptedException {
    mockSupportedServerVersion();
    var serverUrl = mockWebServerExtension.url("/");
    SonarLintExtendedLanguageServer.ConnectionCheckParams testParams = new SonarLintExtendedLanguageServer.ConnectionCheckParams(TOKEN, null, serverUrl, null);
    CompletableFuture<SonarLintExtendedLanguageClient.ConnectionCheckResult> result = lsProxy.checkConnection(testParams);

    SonarLintExtendedLanguageClient.ConnectionCheckResult actual = result.get();
    assertThat(actual).isNotNull();
    assertThat(actual.getConnectionId()).isEqualTo(serverUrl);
    assertThat(actual.isSuccess()).isTrue();
  }

  @Test
  void testCheckConnectionWithKnownConnection() throws ExecutionException, InterruptedException {
    mockSupportedServerVersion();
    SonarLintExtendedLanguageServer.ConnectionCheckParams testParams = new SonarLintExtendedLanguageServer.ConnectionCheckParams(CONNECTION_ID);
    CompletableFuture<SonarLintExtendedLanguageClient.ConnectionCheckResult> result = lsProxy.checkConnection(testParams);

    SonarLintExtendedLanguageClient.ConnectionCheckResult actual = result.get();
    assertThat(actual).isNotNull();
    assertThat(actual.getConnectionId()).isEqualTo(CONNECTION_ID);
    assertThat(actual.isSuccess()).isTrue();
  }

  @Test
  void testCheckConnectionWithNullToken() throws ExecutionException, InterruptedException {
    var testParams = new SonarLintExtendedLanguageServer.ConnectionCheckParams(null, null, "http://localhost:8080", null);
    var result = lsProxy.checkConnection(testParams);

    SonarLintExtendedLanguageClient.ConnectionCheckResult actual = result.get();
    assertThat(actual).isNotNull();
    assertThat(actual.getConnectionId()).isEqualTo("http://localhost:8080");
    assertThat(actual.isSuccess()).isFalse();
    assertThat(actual.getReason()).isEqualTo("Invalid credentials: Token cannot be null or empty for connection validation");
  }

  @Test
  void testCheckConnectionWithEmptyToken() throws ExecutionException, InterruptedException {
    var testParams = new SonarLintExtendedLanguageServer.ConnectionCheckParams("", null, "http://localhost:8080", null);
    var result = lsProxy.checkConnection(testParams);

    SonarLintExtendedLanguageClient.ConnectionCheckResult actual = result.get();
    assertThat(actual).isNotNull();
    assertThat(actual.getConnectionId()).isEqualTo("http://localhost:8080");
    assertThat(actual.isSuccess()).isFalse();
    assertThat(actual.getReason()).isEqualTo("Invalid credentials: Token cannot be null or empty for connection validation");
  }

  @Test
  void testSetConnectionIdInCheckConnectionParams() {
    String OLD = "old";
    String NEW = "new";
    SonarLintExtendedLanguageServer.ConnectionCheckParams connectionCheckParams = new SonarLintExtendedLanguageServer.ConnectionCheckParams(OLD);
    connectionCheckParams.setConnectionId(NEW);

    assertThat(connectionCheckParams.getConnectionId()).isEqualTo(NEW);
  }

  @Test
  void shouldUpdateConfigurationOnTokenChange() {
    lsProxy.onTokenUpdate(new SonarLintExtendedLanguageServer.OnTokenUpdateNotificationParams("connectionId", "123456"));

    awaitUntilAsserted(() -> assertThat(client.logs)
      .extracting(withoutTimestamp())
      .contains("[Info] Updating credentials on token change."));
    client.logs.clear();
  }

  @Test
  void shouldSetConnectionIdForGetRemoteProjectsParams() {
    String OLD = "old";
    String NEW = "new";

    SonarLintExtendedLanguageServer.GetRemoteProjectsForConnectionParams testParams = new SonarLintExtendedLanguageServer.GetRemoteProjectsForConnectionParams(OLD);
    testParams.setConnectionId(NEW);

    assertThat(testParams.getConnectionId()).isEqualTo(NEW);
  }

  @Test
  void test_open_rule_desc_for_file_without_workspace() throws Exception {
    var uri = getUri("analyzeSimplePythonFileOnOpen.py", analysisDir);

    didOpen(uri, "python", "def foo():\n  print 'toto'\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(uri))
      .hasSize(1));
    var issueId = ((JsonObject) client.getDiagnostics(uri).get(0).getData()).get("entryKey");

    client.showRuleDescriptionLatch = new CountDownLatch(1);
    lsProxy.getWorkspaceService().executeCommand(new ExecuteCommandParams("SonarLint.ShowIssueDetailsCodeAction", List.of(issueId, uri))).get();

    assertTrue(client.showRuleDescriptionLatch.await(1, TimeUnit.MINUTES));

    var ruleDescriptionTabNonContextual = client.ruleDesc.getHtmlDescriptionTabs()[0].getRuleDescriptionTabNonContextual();
    var htmlContent = ruleDescriptionTabNonContextual != null ? ruleDescriptionTabNonContextual.getHtmlContent() : "";
    assertThat(client.ruleDesc.getKey()).isEqualTo("python:PrintStatementUsage");
    assertThat(client.ruleDesc.getName()).isEqualTo("The \"print\" statement should not be used");
    assertThat(htmlContent).contains("<p>The <code>print</code> statement was removed in Python 3.0.");
    assertThat(client.ruleDesc.getCleanCodeAttribute()).isEqualTo("Not conventional");
    assertThat(client.ruleDesc.getCleanCodeAttributeCategory()).isEqualTo("Consistency");
    assertThat(client.ruleDesc.getImpacts()).containsEntry("Maintainability", "Medium");
  }

  @Test
  void openHotspotInBrowserShouldLogIfWorkspaceNotFound() {
    lsProxy.openHotspotInBrowser(new SonarLintExtendedLanguageServer.OpenHotspotInBrowserLsParams("id", "/workspace"));

    waitForLogToContain("Can't find workspace folder for file /workspace during attempt to open hotspot in browser.");
  }

  @Test
  void helpAndFeedbackLinkClickedNotificationShouldCallTelemetry() {
    SonarLintExtendedLanguageServer.HelpAndFeedbackLinkClickedNotificationParams params = new SonarLintExtendedLanguageServer.HelpAndFeedbackLinkClickedNotificationParams("faq");
    var result = lsProxy.helpAndFeedbackLinkClicked(params);

    assertThat(result).isNull();
  }

  @Test
  void fixSuggestionResolvedShouldCallTelemetry() {
    var params = new SonarLintExtendedLanguageServer.FixSuggestionResolvedParams(UUID.randomUUID().toString(), true);
    var result = lsProxy.fixSuggestionResolved(params);

    assertThat(result).isNull();
  }

  @Test
  void findingFilterAppliedShouldCallTelemetry() {
    var result = lsProxy.findingsFiltered(new FindingsFilteredParams("severity"));
    assertThat(result).isNull();
  }

  @Test
  void dependencyRiskInvestigatedLocallyShouldCallTelemetry() {
    var result = lsProxy.dependencyRiskIssueInvestigatedLocally();

    assertThat(result).isNull();
  }

  @Test
  void getFilePatternsForAnalysis() throws ExecutionException, InterruptedException {
    var result = lsProxy.getFilePatternsForAnalysis(new SonarLintExtendedLanguageServer.UriParams("notBound")).get();

    assertThat(result.getPatterns()).containsExactlyInAnyOrder("**/*.c",
      "**/*.h",
      "**/*.cc",
      "**/*.cpp",
      "**/*.cxx",
      "**/*.c++",
      "**/*.hh",
      "**/*.hpp",
      "**/*.hxx",
      "**/*.h++",
      "**/*.ipp",
      "**/*.cs",
      "**/*.css",
      "**/*.less",
      "**/*.scss",
      "**/*.html",
      "**/*.xhtml",
      "**/*.cshtml",
      "**/*.vbhtml",
      "**/*.aspx",
      "**/*.ascx",
      "**/*.rhtml",
      "**/*.erb",
      "**/*.shtm",
      "**/*.shtml",
      "**/*.ipynb",
      "**/*.java",
      "**/*.jav",
      "**/*.js",
      "**/*.jsx",
      "**/*.vue",
      "**/*.php",
      "**/*.php3",
      "**/*.php4",
      "**/*.php5",
      "**/*.phtml",
      "**/*.inc",
      "**/*.py",
      "**/*.ts",
      "**/*.tsx",
      "**/*.xml",
      "**/*.xsd",
      "**/*.xsl",
      "**/*.yml",
      "**/*.yaml",
      "**/*.go",
      "**/*.tf",
      "**/*.bicep",
      "**/*.json",
      "**/*.razor");
  }

  @Test
  void shouldRespectAnalysisExcludes() {
    var fileName = "analyseOpenFileIgnoringExcludes.py";
    var fileUri = analysisDir.resolve(fileName).toUri().toString();
    client.shouldAnalyseFile = false;

    didOpen(fileUri, "py", "def foo():\n  toto = 0\n");

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(fileUri)).isEmpty());
  }

  @Test
  void analyseOpenFileIgnoringExcludes() {
    var fileName = "analyseOpenFileIgnoringExcludes.py";
    var fileUri = analysisDir.resolve(fileName).toUri().toString();

    lsProxy.analyseOpenFileIgnoringExcludes(new SonarLintExtendedLanguageServer.AnalyseOpenFileIgnoringExcludesParams(false,
      new TextDocumentItem(fileUri, "py", 1, "def foo():\n  toto = 0\n"), null, null, Collections.emptyList()));

    awaitUntilAsserted(() -> assertThat(client.getDiagnostics(fileUri))
      .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(),
        Diagnostic::getSeverity)
      .containsExactlyInAnyOrder(
        tuple(1, 2, 1, 6, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"toto\".", DiagnosticSeverity.Warning)));
  }

  @Test
  void analyzeVCSChangedFiles() throws Exception {
    var folder = makeStaticTempDir();
    var vcsChangedAnalysisFileName = "analyzeVCSChangedFiles.py";
    var vcsChangedFile = new SonarLintExtendedLanguageClient.FoundFileDto(vcsChangedAnalysisFileName, folder.resolve(vcsChangedAnalysisFileName).toFile().getAbsolutePath(),
      "def foo():\n  toto = 0\n");

    setUpFindFilesInFolderResponse(folder.toUri().toString(), List.of(vcsChangedFile));
    addFolder(folder.toUri().toString(), "VCS Folder");

    // Initialize git repository
    try (var gitRepo = Git.init().setDirectory(folder.toFile()).call()) {
      var fileName = "analyzeVCSChangedFiles.py";
      var fileUri = folder.resolve(fileName);
      Files.createFile(fileUri);
      Files.writeString(fileUri, "def foo():\n toto = 0\n");

      lsProxy.analyzeVCSChangedFiles(new SonarLintExtendedLanguageServer.AnalyzeVCSChangedFilesParams(List.of(folder.toUri().toString())));

      awaitUntilAsserted(() -> assertThat(client.getDiagnostics(fileUri.toUri().toString()))
        .extracting(startLine(), startCharacter(), endLine(), endCharacter(), code(), Diagnostic::getSource, message(),
          Diagnostic::getSeverity)
        .containsExactlyInAnyOrder(
          tuple(1, 2, 1, 6, PYTHON_S1481, "sonarqube", "Remove the unused local variable \"toto\".", DiagnosticSeverity.Warning)));
    } catch (GitAPIException e) {
      throw new IllegalStateException("Failed to initialize Git Repo for tests");
    }
  }

  @Test
  void change_issue_status_permission_check_not_bound() throws ExecutionException, InterruptedException {
    var response = lsProxy.checkIssueStatusChangePermitted(new SonarLintExtendedLanguageServer.CheckIssueStatusChangePermittedParams(temp.toUri().toString(), "key")).get();

    awaitUntilAsserted(() -> {
      assertFalse(response.isPermitted());
      assertThat(response.getNotPermittedReason()).isEqualTo("There is no binding for the folder: " + temp.toUri());
      assertThat(response.getAllowedStatuses()).isEmpty();
    });
  }

  @Test
  void tool_called() {
    // this is just to fix the coverage. A better test should be put in place, see SLLS-340
    assertThatCode(() -> lsProxy.lmToolCalled(new SonarLintExtendedLanguageServer.LMToolCalledParams("name", true)))
      .doesNotThrowAnyException();
  }

  @Test
  void added_manual_binding() {
    // this is just to fix the coverage. A better test should be put in place, see SLLS-340
    assertThatCode(() -> lsProxy.addedManualBindings())
      .doesNotThrowAnyException();
  }

  @Test
  void accepted_binding_suggestion() {
    // this is just to fix the coverage. A better test should be put in place, see SLLS-340
    assertThatCode(() -> lsProxy.acceptedBindingSuggestion(new AcceptedBindingSuggestionParams(BindingSuggestionOrigin.PROJECT_NAME)))
      .doesNotThrowAnyException();
  }

  @Test
  void supportedLanguagesPanelOpenedShouldCallTelemetry() {
    assertThatCode(() -> lsProxy.supportedLanguagesPanelOpened()).doesNotThrowAnyException();
  }

  @Test
  void supportedLanguagesPanelCtaClickedShouldCallTelemetry() {
    assertThatCode(() -> lsProxy.supportedLanguagesPanelCtaClicked()).doesNotThrowAnyException();
  }

  @Test
  void listStandaloneLanguagesReturnsTheCatalog() throws Exception {
    var languages = lsProxy.listStandaloneLanguages().get(20, SECONDS).languages();

    assertThat(languages).extracting(StandaloneLanguage::language).contains(Language.JAVA, Language.SECRETS).doesNotContain(Language.TEXT);
    assertThat(languages).filteredOn(language -> language.language() == Language.JAVA)
      .singleElement()
      .satisfies(java -> assertThat(java.name()).isEqualTo("Java"));
  }

  private static void mockSupportedServerVersion() {
    mockWebServerExtension.addStringResponse("/api/system/status", "{\"status\": \"UP\", \"version\": \"2025.1\", \"id\": \"xzy\"}");
  }

  @Override
  protected void setUpFolderSettings(Map<String, Map<String, Object>> folderSettings) {
    addSonarQubeConnection(client.globalSettings, CONNECTION_ID, mockWebServerExtension.url("/"), TOKEN);
    folderSettings.put(analysisDir.toUri().toString(), new HashMap<>());
  }

  private Predicate<? super MessageParams> notFromContextualTSserver() {
    return m -> !m.getMessage().contains("SonarTS") && !m.getMessage().contains("Using typescript at");
  }

  public static void assertAnalysisLogsContains(int issues, int hotspots) {
    var issuesString = issues == 1 ? "issue" : "issues";
    var hotspotsString = hotspots == 1 ? "Security Hotspot" : "Security Hotspots";
    awaitUntilAsserted(() -> assertThat(client.logs)
      .extracting(withoutTimestampAndMillis())
      .contains(String.format("[Info] [sonarlint : sonarlint-analysis-scheduler] Analysis detected %d %s and %d %s in XXXms", issues, issuesString, hotspots, hotspotsString)));
  }

}
