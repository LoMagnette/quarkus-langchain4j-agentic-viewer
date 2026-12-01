package io.quarkiverse.langchain4j.agentic.viewer.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import io.quarkus.devui.tests.DevUIJsonRPCTest;
import io.quarkus.test.QuarkusDevModeTest;
import io.quarkus.value.registry.ValueRegistry;

/**
 * In dev mode, the Dev UI gets the agentic systems over JSON-RPC from the runtime-dev registry, filled with the
 * systems built at build time; the card shows their number.
 */
public class AgenticSystemsDevModeTest extends DevUIJsonRPCTest {

    @RegisterExtension
    static final QuarkusDevModeTest config = new QuarkusDevModeTest()
            .withApplicationRoot(jar -> jar.addClasses(StoryWorkflow.class))
            .setLogRecordPredicate(record -> true);

    private static final String ROOT = StoryWorkflow.class.getName() + "#writeStory";
    /** The Dev UI JSON-RPC websocket of the dev-mode test application (DevUIJsonRPCTest keeps its own private). */
    private static final String JSON_RPC_WS = "ws://localhost:8080/q/dev-ui/json-rpc-ws";

    public AgenticSystemsDevModeTest() {
        super("quarkus-langchain4j-agentic-viewer");
    }

    /** A series (Agentic Test Runs page) runs the system N times over JSON-RPC, its runs out of the run history. */
    @Test
    void aSeriesRunsTheSystemNTimes() throws Exception {
        int history = executeJsonRPCMethod("listRuns", Map.of("systemId", ROOT)).size();
        String seriesId = executeJsonRPCMethod("startSeries", Map.of("systemId", ROOT, "inputs", Map.of("topic", "a mill"),
                "count", 2)).asString();
        JsonNode series = null;
        for (int i = 0; i < 100; i++) {
            series = executeJsonRPCMethod("getSeries", Map.of("seriesId", seriesId));
            if (!"RUNNING".equals(series.path("status").asString())) {
                break;
            }
            Thread.sleep(100);
        }
        assertEquals("SUCCEEDED", series.path("status").asString(), series::toString);
        assertEquals(2, series.path("runs").size());
        assertEquals(seriesId, executeJsonRPCMethod("listSeries", Map.of("systemId", ROOT)).get(0).path("seriesId").asString());
        assertEquals(history, executeJsonRPCMethod("listRuns", Map.of("systemId", ROOT)).size());
        assertFalse(executeJsonRPCMethod("cancelSeries", Map.of("seriesId", seriesId)).asBoolean(), "already ended");
    }

    /** The runs the application starts are recorded by default; the Dev UI switch pauses and resumes them. */
    @Test
    void applicationRunsAreRecordedByDefault() throws Exception {
        JsonNode state = executeJsonRPCMethod("getApplicationRuns", Map.of("systemId", ROOT));
        assertTrue(state.path("enabled").asBoolean());
        assertTrue(state.path("recording").asBoolean());
        assertEquals(0, state.path("skipped").asLong());
        assertFalse(executeJsonRPCMethod("setRecordApplicationRuns", Map.of("systemId", ROOT, "record", false))
                .path("recording").asBoolean());
        assertTrue(executeJsonRPCMethod("setRecordApplicationRuns", Map.of("systemId", ROOT, "record", true))
                .path("recording").asBoolean());
    }

    /** The code behind a node is found in the application sources of dev mode, at the line declaring the method. */
    @Test
    void nodeSourcesInTheApplicationSources() throws Exception {
        JsonNode code = executeJsonRPCMethod("getNodeSources", Map.of("systemId", ROOT, "nodeId", ROOT + "/Writer"));
        assertEquals("AGENT", code.get(0).get("role").asString(), code::toString);
        assertEquals(StoryWorkflow.Writer.class.getName(), code.get(0).get("className").asString());
        assertTrue(code.get(0).get("fileName").asString().endsWith("StoryWorkflow.java"), code::toString);
        assertEquals(23, code.get(0).get("lineNumber").asInt(), "the line declaring write(...) in StoryWorkflow.java");
    }

    /** The internal parts of langchain4j-agentic the live view relies on are all there: no startup warning. */
    @Test
    void noInternalApiWarning() {
        assertTrue(config.getLogRecords().stream().noneMatch(record -> String.valueOf(record.getMessage())
                .contains("lacks internal parts")), "LangChain4jInternals check at startup");
    }

    /** The agents quarkus-langchain4j-agentic detected are the ones the viewer shows: no disagreement logged. */
    @Test
    void quarkusLangChain4jAndTheViewerAgreeOnTheAgents() {
        assertTrue(config.getLogRecords().stream().noneMatch(record -> String.valueOf(record.getMessage())
                .contains("do not agree on these agents")), "AgenticAnnotationScanner.Result.disagreements");
    }

    /** Without langchain4j-agentic-patterns: no adapter bean, no goal path preview, nothing about patterns logged. */
    @Test
    void noPatternAdapterWithoutTheModule(ValueRegistry valueRegistry) throws Exception {
        // the "patterns" build (CI's second configuration) has the module: PatternAdaptersDevModeTest covers it
        assumeFalse(getClass().getClassLoader().getResource(
                "dev/langchain4j/agentic/patterns/goap/GoalOrientedPlanner.class") != null, "patterns module present");
        JsonNode beans = DevUiBuildTimeData.get(valueRegistry, "quarkus-arc", "beans");
        List<String> classes = new ArrayList<>();
        beans.findValues("providerType").forEach(type -> classes.add(type.toString()));
        assertTrue(classes.stream().anyMatch(type -> type.contains("PatternAdapters")), () -> "registry bean in " + classes);
        assertTrue(classes.stream().noneMatch(type -> type.matches(".*(Goap|P2P|Blackboard|Bdi|Debate|Voting)Adapter.*")), classes::toString);
        assertEquals(0, executeJsonRPCMethod("previewGoalPath", Map.of("systemId", ROOT, "inputKeys", List.of("topic")))
                .size(), "no goal path preview without the module");
        assertTrue(config.getLogRecords().stream().noneMatch(record -> record.getLoggerName().contains(".patterns")
                || String.valueOf(record.getThrown()).contains("NoClassDefFoundError")), "no pattern class loading issue");
    }

    @Test
    void listSystems() throws Exception {
        JsonNode systems = executeJsonRPCMethod("listSystems");

        assertEquals(1, systems.size(), systems::toString);
        JsonNode summary = systems.get(0);
        assertEquals(ROOT, summary.get("id").asString());
        assertEquals("StoryWorkflow", summary.get("name").asString());
        assertEquals("DECLARATIVE", summary.get("origin").asString());
        assertEquals("SEQUENCE", summary.get("rootKind").asString());
        assertEquals("[\"SEQUENCE\"]", summary.get("patternKinds").toString());
        assertEquals("[]", summary.get("plannerPatterns").toString());
        assertEquals(1, summary.get("inputCount").asInt());
        assertEquals(StoryWorkflow.class.getName(), summary.get("sourceRef").get("className").asString());
    }

    @Test
    void getTopology() throws Exception {
        JsonNode system = executeJsonRPCMethod("getTopology", Map.of("systemId", ROOT));

        assertEquals(ROOT, system.get("rootNodeId").asString());
        List<String> childIds = new ArrayList<>();
        system.get("root").get("children").forEach(child -> childIds.add(child.get("id").asString()));
        assertEquals(List.of(ROOT + "/Writer", ROOT + "/Editor"), childIds);
        assertEquals("draft", system.get("root").get("children").get(0).get("outputKey").asString());
    }

    @Test
    void getInputSchema() throws Exception {
        JsonNode schema = executeJsonRPCMethod("getInputSchema", Map.of("systemId", ROOT));

        assertEquals("{\"type\":\"object\",\"properties\":{\"topic\":{\"type\":\"string\"}},\"required\":[\"topic\"]}",
                schema.toString());
    }

    @Test
    void startRunReturnsARunId() throws Exception {
        JsonNode runId = executeJsonRPCMethod("startRun", Map.of("systemId", ROOT, "inputs", Map.of("topic", "dragons")));

        assertEquals(36, runId.asString().length(), runId::toString);
    }

    /**
     * The fixture run fails (the fixture app has no model provider, so the agent bean cannot be created): enough to see
     * the replay of the events and the end of the run over the Dev UI websocket. Streamed items arrive as
     * SubscriptionMessage results; the client learns the end from RunFinished / RunFailed.
     */
    @Test
    void streamRunReplaysTheRun() throws Exception {
        String runId = executeJsonRPCMethod("startRun", Map.of("systemId", ROOT, "inputs", Map.of("topic", "dragons")))
                .asString();

        List<JsonNode> events = rawJsonRpcStream("quarkus-langchain4j-agentic-viewer_streamRun",
                "{\"runId\":\"" + runId + "\"}",
                event -> List.of("RunFinished", "RunFailed").contains(event.path("type").asString()));

        assertEquals(List.of("RunStarted", "RunFailed"), events.stream().map(e -> e.path("type").asString()).toList());
        assertTrue(events.stream().allMatch(e -> runId.equals(e.path("runId").asString())));
        assertEquals(Map.of("topic", "dragons").toString(), toMap(events.getFirst().path("inputs")).toString());
    }

    @Test
    void runHistory() throws Exception {
        String runId = executeJsonRPCMethod("startRun", Map.of("systemId", ROOT, "inputs", Map.of("topic", "history")))
                .asString();
        // the fixture run fails at once (no model provider in the fixture app): wait for its end in the history
        JsonNode summary = null;
        for (int i = 0; i < 50 && (summary == null || "RUNNING".equals(summary.path("status").asString())); i++) {
            Thread.sleep(100);
            for (JsonNode run : executeJsonRPCMethod("listRuns", Map.of("systemId", ROOT))) {
                if (runId.equals(run.path("runId").asString())) {
                    summary = run;
                }
            }
        }
        assertNotNull(summary, "run " + runId + " not found in the history");
        assertEquals("FAILED", summary.path("status").asString(), String.valueOf(summary));
        assertEquals("history", summary.path("inputs").path("topic").asString());

        JsonNode trace = executeJsonRPCMethod("getRun", Map.of("runId", runId));
        assertEquals(runId, trace.path("summary").path("runId").asString());
        List<String> types = new ArrayList<>();
        trace.path("events").forEach(event -> types.add(event.path("type").asString()));
        assertEquals(List.of("RunStarted", "RunFailed"), types);

        assertFalse(executeJsonRPCMethod("cancelRun", Map.of("runId", runId)).asBoolean(), "already ended");
        assertFalse(executeJsonRPCMethod("provideHumanInput", Map.of("runId", runId, "value", "yes")).asBoolean(), "nothing waits for human input");
        String unknown = rawJsonRpc("quarkus-langchain4j-agentic-viewer_getRun", "{\"runId\":\"nope\"}");
        assertTrue(unknown.contains("\"error\"") && unknown.contains("Unknown run: nope"), unknown);
        String unknownInput = rawJsonRpc("quarkus-langchain4j-agentic-viewer_provideHumanInput",
                "{\"runId\":\"nope\",\"value\":\"yes\"}");
        assertTrue(unknownInput.contains("\"error\"") && unknownInput.contains("Unknown run: nope"), unknownInput);
    }

    @Test
    void unknownSystemIdIsAnError() throws Exception {
        String startRun = rawJsonRpc("quarkus-langchain4j-agentic-viewer_startRun",
                "{\"systemId\":\"com.example.Nope#run\",\"inputs\":{}}");
        assertTrue(startRun.contains("\"error\"") && startRun.contains("Unknown agentic system: com.example.Nope#run"),
                startRun);
        for (String method : List.of("getTopology", "getInputSchema")) {
            String response = rawJsonRpc("quarkus-langchain4j-agentic-viewer_" + method,
                    "{\"systemId\":\"com.example.Nope#run\"}");
            assertTrue(response.contains("\"error\"") && response.contains("Unknown agentic system: com.example.Nope#run"),
                    method + ": " + response);
        }
    }

    private static Map<String, Object> toMap(JsonNode node) {
        Map<String, Object> map = new LinkedHashMap<>();
        node.properties().forEach(field -> map.put(field.getKey(), field.getValue().asString()));
        return map;
    }

    /**
     * Subscribes to a streaming JSON-RPC method over the Dev UI websocket and collects the streamed objects until one
     * matches {@code last}.
     */
    private List<JsonNode> rawJsonRpcStream(String method, String params, Predicate<JsonNode> last)
            throws Exception {
        int id = (int) (Math.random() * Integer.MAX_VALUE);
        ObjectMapper mapper = new ObjectMapper();
        List<JsonNode> items = new CopyOnWriteArrayList<>();
        CompletableFuture<Void> done = new CompletableFuture<>();
        try (HttpClient client = HttpClient.newHttpClient()) {
            WebSocket socket = client.newWebSocketBuilder()
                    .buildAsync(URI.create(JSON_RPC_WS), new WebSocket.Listener() {
                        private final StringBuilder text = new StringBuilder();

                        @Override
                        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean lastPart) {
                            text.append(data);
                            if (lastPart) {
                                try {
                                    JsonNode message = mapper.readTree(text.toString());
                                    JsonNode result = message.path("result");
                                    if (message.path("id").asInt() == id
                                            && "SubscriptionMessage".equals(result.path("messageType").asString())) {
                                        items.add(result.path("object"));
                                        if (last.test(result.path("object"))) {
                                            done.complete(null);
                                        }
                                    }
                                } catch (Exception e) {
                                    done.completeExceptionally(e);
                                }
                                text.setLength(0);
                            }
                            webSocket.request(1);
                            return null;
                        }
                    }).get(10, TimeUnit.SECONDS);
            try {
                socket.sendText("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":" + params
                        + "}", true).get(10, TimeUnit.SECONDS);
                try {
                    done.get(10, TimeUnit.SECONDS);
                } catch (TimeoutException e) {
                    throw new AssertionError("stream did not end, received: " + items, e);
                }
                return items;
            } finally {
                socket.abort();
            }
        }
    }

    /**
     * Sends one JSON-RPC request over the Dev UI websocket and returns the raw response; DevUIJsonRPCTest only reads
     * successful results.
     */
    private String rawJsonRpc(String method, String params) throws Exception {
        int id = (int) (Math.random() * Integer.MAX_VALUE);
        CompletableFuture<String> response = new CompletableFuture<>();
        List<String> received = new CopyOnWriteArrayList<>();
        try (HttpClient client = HttpClient.newHttpClient()) {
            WebSocket socket = client.newWebSocketBuilder()
                    .buildAsync(URI.create(JSON_RPC_WS),
                            new WebSocket.Listener() {
                                private final StringBuilder text = new StringBuilder();

                                @Override
                                public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                                    text.append(data);
                                    if (last) {
                                        received.add(text.toString());
                                        if (text.toString().matches("(?s).*\"id\"\\s*:\\s*\"?" + id + "\\b.*")) {
                                            response.complete(text.toString());
                                        }
                                        text.setLength(0);
                                    }
                                    webSocket.request(1);
                                    return null;
                                }
                            })
                    .get(10, TimeUnit.SECONDS);
            try {
                socket.sendText("{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":" + params
                        + "}", true).get(10, TimeUnit.SECONDS);
                try {
                    return response.get(10, TimeUnit.SECONDS);
                } catch (TimeoutException e) {
                    throw new AssertionError("no response for id " + id + ", received: " + received, e);
                }
            } finally {
                socket.abort();
            }
        }
    }

    @Test
    void cardShowsTheNumberOfSystems(ValueRegistry valueRegistry) throws Exception {
        // card pages are build-time data of the Dev UI itself
        JsonNode extensions = DevUiBuildTimeData.get(valueRegistry, "devui", "extensions");

        List<String> labels = new ArrayList<>();
        extensions.findParents("title").forEach(page -> {
            if ("Agentic Systems".equals(page.path("title").asString()) && page.has("staticLabel")) {
                labels.add(page.path("staticLabel").asString().trim()); // stored with a leading space
            }
        });
        assertEquals(List.of("1"), labels, extensions::toString);
    }
}
