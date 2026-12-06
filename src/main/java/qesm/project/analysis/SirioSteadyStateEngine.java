package qesm.project.analysis;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.ejml.data.DMatrixRMaj;
import org.ejml.dense.row.CommonOps_DDRM;
import org.ejml.dense.row.factory.LinearSolverFactory_DDRM;
import org.ejml.interfaces.linsol.LinearSolver;
import org.oristool.models.gspn.chains.AbsorptionProbs;
import org.oristool.models.gspn.chains.CTMCStationary;
import org.oristool.models.gspn.chains.DTMC;
import org.oristool.models.gspn.reachability.GSPNReachability;
import org.oristool.models.gspn.reachability.SPNState;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;

/**
 * Computes asymptotic stationary state probabilities and exact analytical mean transient sojourn times
 * over {@code [0, +Infinity)} using SIRIO's reachability graph and embedded DTMC.
 */
final class SirioSteadyStateEngine implements SteadyStateEngine {

	private static final double PROBABILITY_EPSILON = 1e-12;

	@Override
	public SteadyStateSolution compute(PetriNet net, Marking initialMarking, MarkingCondition stopCondition) {
		DTMC<SPNState> dtmc = GSPNReachability.builder()
			.stopOn(stopCondition)
			.build()
			.compute(net, initialMarking);

		Map<Marking, Double> stationary = CTMCStationary.<Marking, SPNState>builder()
			.build()
			.apply(dtmc);

		Set<Marking> recurrentMarkings = new LinkedHashSet<>();
		for (Map.Entry<Marking, Double> entry : stationary.entrySet()) {
			Double prob = entry.getValue();
			if (prob != null && prob.doubleValue() > PROBABILITY_EPSILON) {
				recurrentMarkings.add(entry.getKey());
			}
		}

		AbsorptionProbs<SPNState> absorption = AbsorptionProbs.compute(dtmc.probsGraph());
		Map<Marking, Double> transientSojournTimes = computeTransientSojournTimes(dtmc, absorption);
		return new SteadyStateSolution(
			stationary,
			transientSojournTimes,
			recurrentMarkings,
			dtmc.probsGraph().nodes().size()
		);
	}

	@SuppressWarnings("null")
	private static Map<Marking, Double> computeTransientSojournTimes(
		DTMC<SPNState> dtmc,
		AbsorptionProbs<SPNState> absorption
	) {
		Map<Marking, Double> sojournByMarking = new LinkedHashMap<>();
		List<SPNState> transientNodes = absorption.transientNodes();
		int n = transientNodes.size();
		if (n == 0) {
			return sojournByMarking;
		}

		Map<SPNState, Integer> indexByState = new HashMap<>(n * 2);
		for (int i = 0; i < n; i++) {
			indexByState.put(transientNodes.get(i), Integer.valueOf(i));
		}

		DMatrixRMaj a = CommonOps_DDRM.identity(n);
		DMatrixRMaj rhs = new DMatrixRMaj(n, 1);

		List<SPNState> initialStates = dtmc.initialStates();
		List<Double> initialProbs = dtmc.initialProbs();
		for (int k = 0; k < initialStates.size(); k++) {
			Integer idx = indexByState.get(initialStates.get(k));
			if (idx != null) {
				rhs.add(idx.intValue(), 0, initialProbs.get(k).doubleValue());
			}
		}

		for (int i = 0; i < n; i++) {
			SPNState node = transientNodes.get(i);
			for (SPNState succ : dtmc.probsGraph().successors(node)) {
				Integer jObj = indexByState.get(succ);
				if (jObj != null) {
					Double edgeWeight = dtmc.probsGraph().edgeValueOrDefault(node, succ, Double.valueOf(0.0));
					double p = edgeWeight != null ? edgeWeight.doubleValue() : 0.0;
					a.add(jObj.intValue(), i, -p);
				}
			}
		}

		LinearSolver<DMatrixRMaj, DMatrixRMaj> solver = LinearSolverFactory_DDRM.lu(n);
		if (!solver.setA(a)) {
			throw new IllegalStateException("Singular transient transition matrix");
		}
		DMatrixRMaj visits = new DMatrixRMaj(n, 1);
		solver.solve(rhs, visits);

		for (int i = 0; i < n; i++) {
			SPNState node = transientNodes.get(i);
			double expectedVisits = Math.max(0.0, visits.get(i, 0));
			double tau = node.exitRate() > 0.0 ? expectedVisits / node.exitRate() : 0.0;
			sojournByMarking.merge(
				node.state(),
				Double.valueOf(tau),
				(first, second) -> Double.valueOf(first.doubleValue() + second.doubleValue())
			);
		}
		return sojournByMarking;
	}
}
