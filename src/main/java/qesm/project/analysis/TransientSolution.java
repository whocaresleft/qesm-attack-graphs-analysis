package qesm.project.analysis;

import java.util.Map;
import java.util.Objects;

import org.oristool.petrinet.Marking;

/**
 * Raw output of a transient CTMC evaluation: reachable markings indexed into columns
 * of the probability matrix {@code probabilities[timeIndex][markingIndex]}.
 */
public record TransientSolution(Map<Marking, Integer> stateIndices, double[][] probabilities) {

	public TransientSolution {
		Objects.requireNonNull(stateIndices, "stateIndices must not be null");
		Objects.requireNonNull(probabilities, "probabilities must not be null");
	}
}
