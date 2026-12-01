---
id: TASK-102
title: >-
  Nightly snapshot CI red: langchain4j 1.24 removed ChatMessagesAccess, which
  quarkus-langchain4j uses
status: Done
assignee:
  - '@claude'
created_date: '2026-10-30 12:02'
updated_date: '2026-12-01 10:55'
labels:
  - ci
  - upstream
dependencies: []
references:
  - .github/workflows/snapshots.yml
  - TASK-65
priority: medium
type: bug
ordinal: 158000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Since the 2026-10-30 run, the nightly job against the langchain4j snapshots (`.github/workflows/snapshots.yml`, TASK-65) fails in both configurations: 28 errors in deployment, every `QuarkusDevModeTest` / `@QuarkusTest` failing to build with `NoClassDefFoundError: dev/langchain4j/agentic/agent/ChatMessagesAccess` from quarkus-langchain4j `AgenticProcessor#generateAgentImplementations` (`generateAgentClass`).

Cause (confirmed by comparing the jars): langchain4j-agentic `1.24.0-beta34-SNAPSHOT` (BOM `1.24.0-SNAPSHOT`, jar `1.24.0-beta34-20261030.091737-2`) removed `ChatMessagesAccess` (`lastUserMessage`, `lastChatRequest`, `lastChatResponse`, `removeLastResponseEvent`) and `AgentInvocationHandler$LastResponse`; it added `DecisionAgentBuilder`, `DecisionAgentInvocationHandler` and `AgentInvocationHandler$ForwardingRegistrar`. `1.23.0-beta33-SNAPSHOT` still has them. The agent classes quarkus-langchain4j generates implement that interface: the pinned 1.14.2 and the newest release 2.0.0.Beta1 (langchain4j 1.21.0) both still use it, and no quarkus-langchain4j snapshot is published. The viewer itself does not use these classes.

Decision (2026-10-30, owner): keep the nightly red and wait for a quarkus-langchain4j release compatible with langchain4j 1.24, rather than adding a stand-in `ChatMessagesAccess` on the snapshots profile. Reconsider the stand-in if that release is long in coming, since meanwhile the nightly can no longer report breaks of the viewer's own hooks (as in TASK-92).

Checked on the snapshot at the time: runtime and runtime-dev compile, and the tests that need no Quarkus build pass (`LangChain4jInternalsTest`, `AgenticAnnotationScannerTest`, `ScannerParityTest`, `PlannerTypeDetectorTest`: 34 tests, -Ppatterns,langchain4j-snapshots). The dev-mode and `@QuarkusTest` suites could not run. The Testcontainers `ServiceConfigurationError` in the same log comes from the OpenWebUI Dev UI card closing at shutdown and is only logged.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [x] #1 quarkus-langchain4j is upgraded to a release whose generated agent classes load with langchain4j 1.24 (root pom `quarkus-langchain4j.version`, with `langchain4j.version` and `quarkus.version` kept in sync as CLAUDE.md describes)
- [x] #2 The nightly snapshot job is green in both configurations (without-patterns, with-patterns)
- [x] #3 Any viewer break the new langchain4j brings (LangChain4jInternals hooks, scan, pattern adapters) is fixed, and both regular CI configurations build
<!-- AC:END -->

## Implementation Plan

<!-- SECTION:PLAN:BEGIN -->
1. quarkus-langchain4j 1.15.1 (Quarkus 3.40.1.1, langchain4j 1.23.0) no longer references ChatMessagesAccess (checked in its runtime and deployment jars; 1.14.2 did): upgrade the root pom to it, keeping quarkus.version and langchain4j.version in sync with its parent pom. 2.0.0.Beta4 is also clean but needs Quarkus 4.0.0.CR1: out of scope.
2. Bump the snapshots profile default (1.23.0-SNAPSHOT -> 1.25.0-SNAPSHOT, the current BOM snapshot).
3. Build both regular CI configurations (default, -Ppatterns), fix any break.
4. Build both snapshot configurations against 1.25.0-SNAPSHOT, fix any break of the viewer's hooks.
5. Update docs/CLAUDE.md mentions of the pinned versions.

6. Restore the snapshots.yml schedule once on a quarkus-langchain4j release compatible with langchain4j 1.24 (1.15.x backport, or 2.0 on Quarkus 4), then check ListenerHookSpikeTest.cdiListenerSeesOnlyAiAgents and the CLAUDE.md note on CDI listeners.

7. (2026-12-01, owner: migrate) quarkus-langchain4j 2.0.0 (released 2026-11-28: Quarkus 4.0.0, langchain4j 1.24.0, has the agenticService() fix, no ChatMessagesAccess). Root pom: quarkus.version 4.0.1 (io.quarkus.platform:quarkus-bom has no 4.0.0, only 4.0.1), quarkus-langchain4j.version 2.0.0, langchain4j.version 1.24.0. Fix Quarkus 4 breaks, run both CI configurations, both snapshot configurations, update ListenerHookSpikeTest/CDI-listener notes, restore the nightly schedule, update docs attributes and CLAUDE.md.
<!-- SECTION:PLAN:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
Upgraded to Quarkus 3.40.1.1 / quarkus-langchain4j 1.15.1 / langchain4j 1.23.0 (1.15.1 jars no longer reference ChatMessagesAccess); snapshots profile default 1.25.0-SNAPSHOT.
Breaks found by the default build, fixed:
- BuilderTopology.agentCode took the first method carrying any dev.langchain4j.agentic.declarative.* annotation, suppliers included, so the AGENT code ref depended on getDeclaredMethods order (BuilderAgentDetailsTest got systemMessage instead of answer). Now only the agent-defining annotations (scanner's @Agent + WORKFLOW_ANNOTATIONS).
- Quarkus 3.40 DevUIBuildTimeDataTest sets its URI in @BeforeEach(ValueRegistry): the anonymous instances created inside tests had none (No URI available). New test helper DevUiBuildTimeData passes the test's ValueRegistry (AgenticSystemsDevModeTest x2, DisabledDevUiDevModeTest).
Seen, harmless: Arc 'programmatic lookup problem' WARN from quarkus-langchain4j-agentic AiAgentCreateInfo.ChatModelInfo.NotNeeded when the fixture ChatModel bean is removed as unused.
Targeted run green: BuilderAgentDetailsTest, BuilderCodeRefsTest, AgenticSystemsDevModeTest, DisabledDevUiDevModeTest (19 tests). Full builds still to run.

- langchain4j 1.23 ParallelMapperPlanner names the per-item output keys after the mapper's agent id (translateAll_<i>), no longer after the sub-agent's output key (translation_<i>). Nothing in the viewer depends on the form: JsonRpcEventSequenceTest.parallelMapper updated. Default build: deployment green (host run), integration-tests 132 with this one failure, now passing (6/6).

2026-11-20, nightly still red after the 1.15.1 upgrade, new cause (both snapshot configurations, integration-tests: 112 failures/errors, every declarative system bean fails to create). NPE 'DecisionAgentBuilder.listener(...) because builder is null' in quarkus-langchain4j 1.15.1 AgenticRecorder$QuarkusAgenticContextConsumer.configureDecisionAgent.
Cause (read in the sources): since langchain4j 1.24.0 (released 2026-11-18, also in 1.25.0-beta35-SNAPSHOT) AgenticServices.applyConfigurator also hands the configurator every workflow, supervisor and planner agent, with a new context (AgenticServiceCreationContext: agentBuilder() and decisionAgentBuilder() null, new agenticService() non-null). 1.15.1's consumer assumes 'agentBuilder() null means decision agent'. quarkus-langchain4j fixed it in 379a1e49f 'Bump to LangChain4j 1.24.0' (main, 2026-11-16: checks agenticService() first and registers the CDI AgentListeners on it), on main only: main is Quarkus 4.0.0; the 1.15 branch (Quarkus 3.40.1.1) and 2.0.0.Beta4 are still on langchain4j 1.23.0 without the fix. So langchain4j 1.24.0 itself is not usable with any released quarkus-langchain4j.
Viewer impact to expect once upgraded: CDI AgentListeners will also reach workflow/supervisor/planner agents (ListenerHookSpikeTest.cdiListenerSeesOnlyAiAgents and the 'CDI listeners only reach AI agents' notes will no longer hold). The viewer registers no CDI AgentListener bean, so its events are not doubled.

Decision (2026-11-20, owner): pause the nightly until a compatible quarkus-langchain4j release. snapshots.yml: schedule commented out (workflow_dispatch kept, reason in the file), CLAUDE.md says so. Checked the same day: no PR or issue on quarkus-langchain4j's 1.15 branch about langchain4j 1.24 yet (its recent PRs are store backports).

2026-12-01, migration to quarkus-langchain4j 2.0.0 / Quarkus 4.0.1 / langchain4j 1.24.0 (io.quarkus.platform:quarkus-bom has no 4.0.0).
- QuarkusUnitTest is QuarkusExtensionTest in Quarkus 4 (same API): renamed in 4 deployment tests.
- Quarkus 4 is on Jackson 3 (tools.jackson); langchain4j still brings Jackson 2, which runtime-dev used. Ported runtime-dev to Jackson 3 (the Dev UI serializes with it): PayloadTruncator (Bounded: writeName/writePropertyId, generator methods return JsonGenerator, unchecked exceptions, TokenBuffer.forGeneration, writePOJO/writeTree sent back through the mapper since the buffer has no write context), CdiRunInvoker, RunManager, RuntimeInputSchema, AgenticViewerJsonRpcService. Jackson 2 defaults kept where Jackson 3 changed them: truncator properties in declaration order (SORT_PROPERTIES_ALPHABETICALLY off) and FAIL_ON_EMPTY_BEANS on (marker, not {}); CdiRunInvoker FAIL_ON_NULL_FOR_PRIMITIVES off, and catches JacksonException (convertValue no longer wraps it in IllegalArgumentException). Tests on Jackson 3 (DevUIJsonRPCTest returns tools.jackson JsonNode): imports, fields()->properties(), fieldNames()->propertyNames(), SerializerProvider->SerializationContext, writeStartArray(int) removed.
- Deployment tests: 204/204 green.

Upstream behaviour change confirmed: since 2.0.0 a CDI AgentListener sees the whole system (scope lifecycle, workflow nodes, AI agents, human steps), the same events as the root listener, none twice. ListenerHookSpikeTest updated (cdiListenerSeesTheWholeNestedSequence; the HITL test now expects the step); RootListeners Javadoc and CLAUDE.md note updated. The viewer keeps its per-root registration (system id, per-run managers).
Nightly schedule restored in snapshots.yml (pause comment removed); CLAUDE.md snapshot note and version notes updated (platform BOM skipped 4.0.0; Jackson 3 only).
Validation (2026-12-01, local, JDK 25):
- mvn clean install: deployment 204, integration 132, ITs 6 (NativeArtifactIT skipped), BUILD SUCCESS
- mvn clean install -Ppatterns: deployment 213 (1 skipped), integration 172, ITs 6 (1 skipped), BUILD SUCCESS
- nightly commands with the newest BOM snapshot (1.25.0-SNAPSHOT; agentic and patterns 1.25.0-beta35-SNAPSHOT, checked with dependency:tree): -Plangchain4j-snapshots 204/132/6 and -Ppatterns,langchain4j-snapshots 213/172/6, both BUILD SUCCESS
- UI tests (-Pui-tests AgenticSystemsPageUiTest,LargeSystemUiTest): 34/34
- mvn install -pl docs: no drift (attributes 4.0.1 / 2.0.0)
The nightly workflow itself runs on GitHub only after a push: AC #2 checked from the identical local commands (as for TASK-65).

Rerun on b9f9765 (owner's Jackson 3 asString/refactoring commit): mvn clean install 204/132/6 and -Ppatterns 213/172/6, both BUILD SUCCESS.
<!-- SECTION:NOTES:END -->

## Final Summary

<!-- SECTION:FINAL_SUMMARY:BEGIN -->
Upgraded to quarkus-langchain4j 2.0.0 (Quarkus 4.0.1, langchain4j 1.24.0), whose agentic recorder handles the configurator call langchain4j 1.24 makes for workflow agents, and restored the nightly snapshot schedule. Quarkus 4 breaks fixed: QuarkusUnitTest -> QuarkusExtensionTest; runtime-dev and tests ported to Jackson 3, keeping the Jackson 2 behaviour where Jackson 3 changed defaults (truncator property order and empty-bean marker, null primitives in run inputs, conversion errors naming the input). ListenerHookSpikeTest now records that CDI AgentListeners reach every agent. Verified: both regular CI configurations, both snapshot configurations against 1.25.0-SNAPSHOT, the Playwright Dev UI tests and the docs build, all green locally.
<!-- SECTION:FINAL_SUMMARY:END -->
