package qesm.project.petrinet;

import java.util.Objects;

import org.oristool.petrinet.Place;
import org.oristool.petrinet.Transition;

import qesm.project.graph.vertex.Vertex;

/**
 * Structural descriptor of a vertex-level sensor sub-network inside {@link AttackScenarioPetriNet}.
 */
public record VertexDetectionSubNet(
	Vertex vertex,
	Place vertexPlace,
	Transition detectionTransition,
	Place detectedPlace
) {
	public VertexDetectionSubNet {
		Objects.requireNonNull(vertex, "vertex must not be null");
		Objects.requireNonNull(vertexPlace, "vertexPlace must not be null");
		Objects.requireNonNull(detectionTransition, "detectionTransition must not be null");
		Objects.requireNonNull(detectedPlace, "detectedPlace must not be null");
	}
}
