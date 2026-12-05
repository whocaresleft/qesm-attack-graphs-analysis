package qesm.project.analysis;

import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;

/**
 * Abstraction over a transient stochastic solver for mapped Petri nets.
 */
@FunctionalInterface
public interface TransientEngine {

	TransientSolution compute(
		PetriNet net,
		Marking initialMarking,
		MarkingCondition stopCondition,
		double[] timePoints
	);
}
