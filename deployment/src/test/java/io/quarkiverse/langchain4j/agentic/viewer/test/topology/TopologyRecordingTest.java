package io.quarkiverse.langchain4j.agentic.viewer.test.topology;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;

/**
 * Topology values can be handed over at build time: a build step captures them in a static-init service
 * ({@link TopologyRecordingSteps}), and the application gets equal values back at runtime. The fixtures have a loop
 * exit guard tested at the end of an iteration and activation guards: a captured Boolean would fail at static init.
 */
public class TopologyRecordingTest {

    @RegisterExtension
    static final QuarkusExtensionTest config = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(RecordedTopology.class, TopologyFixtures.class))
            // the test classes as a deployment archive: the build loads the steps the extension processor lists there
            .addBootstrapCustomizer(bootstrap -> bootstrap.addAdditionalDeploymentArchive(testClasses()));

    @Test
    void recordedTopologyEqualsTheOriginal() {
        // runs in the application class loader, like the service
        assertEquals(List.of(TopologyFixtures.storyCreator(), TopologyFixtures.routerWithPlanner()),
                RecordedTopology.systems);
    }

    private static Path testClasses() {
        try {
            return Path.of(TopologyRecordingSteps.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
