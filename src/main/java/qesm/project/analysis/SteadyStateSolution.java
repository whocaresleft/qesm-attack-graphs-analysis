package qesm.project.analysis;

import java.util.Map;
import java.util.Set;

import org.oristool.petrinet.Marking;

/**
 * Raw stationary CTMC distribution, per-marking transient sojourn times, and recurrent markings
 * computed for an infinite-horizon analysis.
 */
public record SteadyStateSolution(
	Map<Marking, Double> stationaryProbabilities,
	Map<Marking, Double> transientSojournTimes,
	Set<Marking> recurrentMarkings,
	int reachableMarkingsCount
) {}
