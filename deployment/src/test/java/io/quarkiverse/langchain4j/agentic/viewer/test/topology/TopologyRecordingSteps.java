package io.quarkiverse.langchain4j.agentic.viewer.test.topology;

import java.util.List;

import io.quarkiverse.langchain4j.agentic.viewer.runtime.topology.AgenticSystem;
import io.quarkus.core.Phase;
import io.quarkus.core.deployment.service.ServiceRegistrar;
import io.quarkus.deployment.annotations.BuildStep;

/**
 * The build step of {@link TopologyRecordingTest}: hands topology values to the application through a static-init
 * service, like AgenticViewerProcessor#recordSystems. Only that test adds it to its build.
 */
public class TopologyRecordingSteps {

    @BuildStep
    void recordTopology(ServiceRegistrar services) {
        List<AgenticSystem> systems = List.of(TopologyFixtures.storyCreator(), TopologyFixtures.routerWithPlanner());
        services.forService("agentic-viewer-topology-recording-test")
                .atPhase(Phase.STATIC_INIT)
                .onStart(ctx -> RecordedTopology.set(systems));
    }
}
