package io.quarkiverse.langchain4j.agentic.viewer.test.topology;

import java.util.List;

import io.quarkiverse.langchain4j.agentic.viewer.runtime.topology.AgenticSystem;

/**
 * Receives topology values handed over at build time (see {@link TopologyRecordingTest}).
 */
public final class RecordedTopology {

    public static volatile List<AgenticSystem> systems;

    private RecordedTopology() {
    }

    public static void set(List<AgenticSystem> recorded) {
        systems = recorded;
    }
}
