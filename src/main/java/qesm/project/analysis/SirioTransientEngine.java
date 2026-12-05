package qesm.project.analysis;

import java.util.Map;

import org.oristool.models.gspn.GSPNTransient;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;
import org.oristool.util.Pair;

/**
 * Default {@link TransientEngine} implementation backed by SIRIO's {@link GSPNTransient}.
 */
final class SirioTransientEngine implements TransientEngine {

	@Override
	public TransientSolution compute(
		PetriNet net,
		Marking initialMarking,
		MarkingCondition stopCondition,
		double[] timePoints
	) {
		Pair<Map<Marking, Integer>, double[][]> rawResult = GSPNTransient.builder()
			.timePoints(timePoints)
			.stopOn(stopCondition)
			.build()
			.compute(net, initialMarking);
		return new TransientSolution(rawResult.first(), rawResult.second());
	}
}
