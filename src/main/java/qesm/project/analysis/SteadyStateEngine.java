package qesm.project.analysis;

import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;

public interface SteadyStateEngine {
	SteadyStateSolution compute(PetriNet net, Marking initialMarking, MarkingCondition stopCondition);
}
