package qesm.project.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.oristool.models.pn.PostUpdater;
import org.oristool.models.pn.Priority;
import org.oristool.models.stpn.trees.StochasticTransitionFeature;
import org.oristool.petrinet.EnablingFunction;
import org.oristool.petrinet.InhibitorArc;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Place;
import org.oristool.petrinet.Postcondition;
import org.oristool.petrinet.Precondition;
import org.oristool.petrinet.Transition;
import org.oristool.petrinet.TransitionFeature;

import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.graph.vertex.Skill;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.StepSubNet;

/**
 * Formats inspection details and queries SIRIO transition/updater properties for {@link PetriNetViewer}.
 */
final class PetriNetDetailsFormatter {

	private PetriNetDetailsFormatter() {}

	static String formatOverview(
		AttackScenarioPetriNet scenarioPetriNet,
		int stepCount,
		int expandedCount,
		int vertexPlaceCount
	) {
		PetriNet net = scenarioPetriNet.getNet();
		StringBuilder sb = new StringBuilder();
		sb.append("High-Level Attack Petri Net\n");
		sb.append("Click a Step box to inspect its sub-network on the top right.\n");
		sb.append("Double-click a Step box to expand/collapse it inline.\n\n");
		sb.append("Steps (collapsed sub-nets): ").append(stepCount)
			.append(" (expanded: ").append(expandedCount).append(")\n");
		sb.append("Vertex places: ").append(vertexPlaceCount).append('\n');
		sb.append("Full SIRIO net: ").append(net.getPlaces().size()).append(" places, ")
			.append(net.getTransitions().size()).append(" transitions\n\n");
		sb.append("Goal condition: ").append(scenarioPetriNet.getGoalCondition()).append('\n');
		sb.append("Fail condition: ").append(scenarioPetriNet.getFailCondition().orElse("<none>")).append('\n');
		return sb.toString();
	}

	static String formatStep(AttackScenarioPetriNet scenarioPetriNet, StepSubNet step) {
		PetriNet net = scenarioPetriNet.getNet();
		Marking initialMarking = scenarioPetriNet.getInitialMarking();
		StringBuilder sb = new StringBuilder();
		sb.append("STEP SUB-NET: ").append(step.name()).append('\n');
		sb.append("Start transition: ").append(step.start().getName())
			.append(" (IMM, initial w=").append(formatNumber(step.initialWeight())).append(")\n");

		appendTransitionSummary(sb, step.start(), initialMarking);

		sb.append("\nRequires (vertex read arcs):\n");
		if (step.requires().isEmpty()) {
			sb.append("  <none>\n");
		} else {
			for (Place req : step.requires()) {
				sb.append("  - ").append(req.getName()).append('\n');
			}
		}

		if (step.execution() != null) {
			sb.append("\nExecution: ").append(step.execution().getName()).append('\n');
			appendTransitionSummary(sb, step.execution(), initialMarking);
		}

		if (step.detection() != null) {
			sb.append("\nStep Detection: ").append(step.detection().getName()).append('\n');
			appendTransitionSummary(sb, step.detection(), initialMarking);
			if (step.detectedPlace() != null) {
				sb.append("  Detected place: ").append(step.detectedPlace().getName()).append('\n');
			}
		}

		sb.append("\nOutcomes:\n");
		for (Transition outcome : step.outcomes()) {
			sb.append("  * ").append(outcome.getName())
				.append(" (p=").append(formatNumber(initialWeightOf(outcome, initialMarking))).append(")\n");
			Map<Place, Integer> updates = probePostUpdater(net, outcome);
			for (Map.Entry<Place, Integer> entry : updates.entrySet()) {
				sb.append("      sets ").append(entry.getKey().getName()).append(" = ").append(entry.getValue()).append('\n');
			}
		}
		return sb.toString();
	}

	static String formatPlace(
		AttackScenarioPetriNet scenarioPetriNet,
		Place place,
		Map<Place, Vertex> vertexByPlace,
		Set<Place> vertexPlaceSet,
		Set<Place> detectionPlaceSet,
		Map<Place, StepSubNet> stepByInternalPlace
	) {
		PetriNet net = scenarioPetriNet.getNet();
		int tokens = scenarioPetriNet.getInitialMarking().getTokens(place);
		StringBuilder sb = new StringBuilder();
		sb.append("PLACE: ").append(place.getName()).append('\n');
		sb.append("Role: ").append(describePlaceRole(
			scenarioPetriNet, place, vertexByPlace, vertexPlaceSet, detectionPlaceSet, stepByInternalPlace
		)).append('\n');
		sb.append("Initial tokens: ").append(tokens).append('\n');

		List<Transition> transitions = sortedTransitions(net);
		sb.append("\nIncoming postconditions:\n");
		for (Transition t : transitions) {
			Postcondition post = net.getPostcondition(t, place);
			if (post != null) {
				sb.append("  <- ").append(t.getName())
					.append(" (x").append(post.getMultiplicity()).append(")\n");
			}
		}
		sb.append("\nOutgoing preconditions:\n");
		for (Transition t : transitions) {
			Precondition pre = net.getPrecondition(place, t);
			if (pre != null) {
				sb.append("  -> ").append(t.getName())
					.append(" (x").append(pre.getMultiplicity()).append(")\n");
			}
		}
		sb.append("\nInhibitor arcs:\n");
		for (Transition t : transitions) {
			InhibitorArc inh = net.getInhibitorArc(place, t);
			if (inh != null) {
				sb.append("  -o ").append(t.getName())
					.append(" (x").append(inh.getMultiplicity()).append(")\n");
			}
		}
		return sb.toString();
	}

	static String formatTransition(AttackScenarioPetriNet scenarioPetriNet, Transition transition) {
		PetriNet net = scenarioPetriNet.getNet();
		StringBuilder sb = new StringBuilder();
		sb.append("TRANSITION: ").append(transition.getName()).append('\n');
		appendTransitionSummary(sb, transition, scenarioPetriNet.getInitialMarking());

		sb.append("\nPreconditions:\n");
		for (Precondition pre : net.getPreconditions(transition)) {
			sb.append("  <- ").append(pre.getPlace().getName())
				.append(" (x").append(pre.getMultiplicity()).append(")\n");
		}
		sb.append("\nPostconditions:\n");
		for (Postcondition post : net.getPostconditions(transition)) {
			sb.append("  -> ").append(post.getPlace().getName())
				.append(" (x").append(post.getMultiplicity()).append(")\n");
		}
		sb.append("\nInhibitor arcs:\n");
		for (InhibitorArc inh : net.getInhibitorArcs(transition)) {
			sb.append("  -o ").append(inh.getPlace().getName())
				.append(" (x").append(inh.getMultiplicity()).append(")\n");
		}
		return sb.toString();
	}

	private static void appendTransitionSummary(StringBuilder sb, Transition transition, Marking initialMarking) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof StochasticTransitionFeature stf) {
				sb.append("  Timing: ").append(stf.isIMM() ? "Immediate (IMM)" : "Exponential / Timed").append('\n');
				if (stf.isIMM()) {
					sb.append("  Weight expr: ").append(stf.weight()).append('\n');
					sb.append("  Initial weight: ")
						.append(formatNumber(stf.weight().evaluate(initialMarking)))
						.append('\n');
				} else {
					sb.append("  Density: ").append(stf.density()).append('\n');
				}
			} else if (feature instanceof Priority priority) {
				sb.append("  Priority: ").append(priority.value()).append('\n');
			} else if (feature instanceof EnablingFunction enabling) {
				sb.append("  Enabling: ").append(enabling.getMarkingCondition()).append('\n');
			} else if (feature instanceof PostUpdater updater) {
				sb.append("  PostUpdater: ").append(updater).append('\n');
			}
		}
	}

	private static String describePlaceRole(
		AttackScenarioPetriNet scenarioPetriNet,
		Place place,
		Map<Place, Vertex> vertexByPlace,
		Set<Place> vertexPlaceSet,
		Set<Place> detectionPlaceSet,
		Map<Place, StepSubNet> stepByInternalPlace
	) {
		if (place.equals(scenarioPetriNet.getAttackerIdle())) {
			return "AttackerIdle control place";
		}
		Vertex vertex = vertexByPlace.get(place);
		if (vertex instanceof Goal) {
			return "Attack graph GOAL vertex place";
		}
		if (detectionPlaceSet.contains(place)) {
			return "Detection flag place";
		}
		if (vertex instanceof Access) {
			return "Attack graph vertex place (Access)";
		}
		if (vertex instanceof Knowledge) {
			return "Attack graph vertex place (Knowledge)";
		}
		if (vertex instanceof Skill) {
			return "Attack graph vertex place (Skill)";
		}
		if (vertexPlaceSet.contains(place)) {
			return "Attack graph vertex place";
		}
		StepSubNet owningStep = stepByInternalPlace.get(place);
		if (owningStep != null) {
			return "Step internal place (" + owningStep.name() + ")";
		}
		return "Auxiliary place";
	}

	static Map<Place, Integer> probePostUpdater(PetriNet net, Transition transition) {
		Map<Place, Integer> updates = new LinkedHashMap<>();
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof PostUpdater updater) {
				Marking probe = new Marking();
				updater.update(probe, net, transition);
				for (String targetName : probe.getNonEmptyPlacesNames()) {
					Place targetPlace = net.getPlace(targetName);
					if (targetPlace != null) {
						updates.put(targetPlace, Integer.valueOf(probe.getTokens(targetPlace)));
					}
				}
			}
		}
		return updates;
	}

	static boolean isImmediate(Transition transition) {
		StochasticTransitionFeature stf = findStochasticFeature(transition);
		return stf != null && stf.isIMM();
	}

	static double initialWeightOf(Transition transition, Marking marking) {
		StochasticTransitionFeature stf = findStochasticFeature(transition);
		return stf != null && stf.isIMM() ? stf.weight().evaluate(marking) : 1.0;
	}

	static String formatTransitionLabel(Transition transition, Marking marking) {
		StochasticTransitionFeature stf = findStochasticFeature(transition);
		if (stf != null && stf.isIMM()) {
			double weight = stf.weight().evaluate(marking);
			return transition.getName() + "\nw=" + formatNumber(weight);
		}
		return transition.getName();
	}

	static StochasticTransitionFeature findStochasticFeature(Transition transition) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof StochasticTransitionFeature stf) {
				return stf;
			}
		}
		return null;
	}

	@SuppressWarnings("null")
	static List<Transition> sortedTransitions(PetriNet net) {
		List<Transition> transitions = new ArrayList<>(net.getTransitions());
		transitions.sort(Comparator.comparing(Transition::getName));
		return transitions;
	}

	static String formatNumber(double value) {
		if (Math.abs(value - Math.rint(value)) < 1e-9) {
			return String.valueOf(Math.round(value));
		}
		return String.format("%.3f", Double.valueOf(value));
	}
}
