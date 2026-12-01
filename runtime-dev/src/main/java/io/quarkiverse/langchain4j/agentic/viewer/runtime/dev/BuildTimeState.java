package io.quarkiverse.langchain4j.agentic.viewer.runtime.dev;

import java.util.List;
import java.util.Map;

import io.quarkiverse.langchain4j.agentic.viewer.runtime.dev.builder.BuilderCandidate;
import io.quarkiverse.langchain4j.agentic.viewer.runtime.dev.builder.BuiltSystems;
import io.quarkiverse.langchain4j.agentic.viewer.runtime.topology.AgenticSystem;
import io.quarkiverse.langchain4j.agentic.viewer.runtime.topology.TopologyChecks;

/**
 * What the build knows, handed to the dev-mode runtime by a static-init service (AgenticViewerProcessor#recordSystems).
 */
public final class BuildTimeState {

    private static volatile List<AgenticSystem> systems = List.of();
    private static volatile List<String> topologyContributors = List.of();
    private static volatile List<BuilderCandidate> builderCandidates = List.of();
    private static volatile Map<String, String> declarativeAgents = Map.of();
    private static volatile int loopWarningIterations = TopologyChecks.DEFAULT_LOOP_ITERATIONS;

    private BuildTimeState() {
    }

    /**
     * Called at the static init of each application start: what the previous application (before a hot reload) built
     * or produced is forgotten, as the runtime-dev classes may outlive it.
     *
     * @param buildTimeSystems the agentic systems known at build time (declarative ones)
     * @param nodeIdsByAgentClass the node of each agent class of the declarative systems (its first one)
     * @param loopIterations the iterations above which a loop without exit condition is reported (boxed, see
     *        AgenticViewerProcessor#recordSystems)
     * @param contributorClassNames the application's AgenticTopologyContributor implementations
     * @param candidates the beans that may be builder systems (builder-discovery=cdi)
     */
    public static void set(List<AgenticSystem> buildTimeSystems, Map<String, String> nodeIdsByAgentClass, Integer loopIterations,
            List<String> contributorClassNames, List<BuilderCandidate> candidates) {
        BuiltSystems.clear();
        systems = List.copyOf(buildTimeSystems);
        declarativeAgents = Map.copyOf(nodeIdsByAgentClass);
        loopWarningIterations = loopIterations;
        topologyContributors = List.copyOf(contributorClassNames);
        builderCandidates = List.copyOf(candidates);
    }

    /**
     * @return the iterations above which a loop without exit condition is reported, for builder systems
     */
    public static int getLoopWarningIterations() {
        return loopWarningIterations;
    }

    /**
     * @return the node of each agent class of the declarative systems, by class name
     */
    public static Map<String, String> getDeclarativeAgents() {
        return declarativeAgents;
    }

    /**
     * @return the beans that may be builder systems, created when the Dev UI asks
     */
    public static List<BuilderCandidate> getBuilderCandidates() {
        return builderCandidates;
    }

    /**
     * @return the class names of the application's AgenticTopologyContributor implementations
     */
    public static List<String> getTopologyContributors() {
        return topologyContributors;
    }

    /**
     * @return the agentic systems known at build time, empty before static init
     */
    public static List<AgenticSystem> getSystems() {
        return systems;
    }
}
