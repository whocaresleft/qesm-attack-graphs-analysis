package qesm.project.petrinet;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.oristool.models.pn.PostUpdater;
import org.oristool.models.pn.Priority;
import org.oristool.models.stpn.MarkingExpr;
import org.oristool.models.stpn.trees.StochasticTransitionFeature;
import org.oristool.petrinet.EnablingFunction;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Place;
import org.oristool.petrinet.Transition;

import qesm.project.common.Distribution;
import qesm.project.common.Exponential;
import qesm.project.graph.step.Requirement;
import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.exception.InvalidStrategyWeightException;
import qesm.project.petrinet.exception.UnsupportedFailConditionException;
import qesm.project.petrinet.exception.UnsupportedStepDurationException;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.failcondition.FailCondition;
import qesm.project.scenario.failcondition.NeverFail;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.AttackStrategy;

/**
 * Maps an {@link AttackScenario} to a SIRIO GSPN ({@link AttackScenarioPetriNet}).
 * <p>
 * Mapping rules (see the project specification, sections 3.1.1 and 3.1.2):
 * <ul>
 *   <li>Every vertex becomes a place, marked with one token if it belongs to the initial marking.
 *       Vertices are never consumed: steps read them through a precondition plus a postcondition.</li>
 *   <li>Every access or goal with a detection time gets an exponential {@code <v>_detection} transition
 *       that marks {@code <v>_detected} (at most once) while {@code <v>} is marked.</li>
 *   <li>A single {@code AttackerIdle} place makes the attacker execute one step at a time: every
 *       {@code <step>_start} consumes its token, which is given back when the step terminates.</li>
 *   <li>Every step becomes the sub-net:
 *     <pre>
 *  requires + AttackerIdle --[start: IMM, strategy weight/priority]--> ongoing
 *  ongoing --[execution: EXP duration]--> ended
 *  ongoing --[detection: EXP detection time]--> detected + AttackerIdle
 *  ended --[success: IMM, p_success]--> produces (set to 1) + AttackerIdle
 *  ended --[failure: IMM, p_failure]--> AttackerIdle
 *  ended --[failureDetected: IMM, p_failureDetected]--> detectedAtFailure + AttackerIdle
 *     </pre>
 *     The start transition is disabled when all the outcomes of the step are already marked, so a step
 *     executed successfully is never repeated.</li>
 * </ul>
 * Outcomes and detection places are set to 1 through {@link PostUpdater}s, so their marking never
 * exceeds one token and the state space stays finite.
 */
public final class AttackScenarioPetriNetMapper {

	public static final String ATTACKER_IDLE = "AttackerIdle";
	
	private static final AttackScenarioPetriNetMapper INSTANCE = new AttackScenarioPetriNetMapper();
	
	private AttackScenarioPetriNetMapper() {}
	
	public static AttackScenarioPetriNetMapper get() { return INSTANCE; }
	
	public AttackScenarioPetriNet map(AttackScenario scenario) throws UnsupportedStepDurationException, InvalidStrategyWeightException, UnsupportedFailConditionException {
		return new Mapping(scenario).build();
	}
	
	/** State of a single mapping, so that the mapper itself is stateless and reusable. */
	private static final class Mapping {
		
		private final AttackScenario scenario;
		private final PetriNet net = new PetriNet();
		private final Marking marking = new Marking();
		private final PetriNetNameRegistry names = new PetriNetNameRegistry();
		
		private final Map<UUID, Place> vertexPlaces = new LinkedHashMap<>();
		private final Map<UUID, Place> stepOngoingPlaces = new LinkedHashMap<>();
		private final List<Place> detectionPlaces = new ArrayList<>();
		private final Map<UUID, List<Place>> detectionPlacesByOwner = new LinkedHashMap<>();
		private final Place attackerIdle;
		
		Mapping(AttackScenario scenario) {
			this.scenario = scenario;
			this.attackerIdle = net.addPlace(names.register(ATTACKER_IDLE, scenario.getUuid()));
		}
		
		AttackScenarioPetriNet build() {
			marking.setTokens(attackerIdle, 1);
			
			for (Vertex vertex : scenario.getGraph().getVertices()) mapVertex(vertex);
			for (Vertex vertex : scenario.getInitialMarking()) marking.setTokens(placeOf(vertex.getUuid()), 1);
			for (Step step : scenario.getGraph().getSteps()) mapStep(step);
			
			return AttackScenarioPetriNet.create(
				scenario,
				net,
				marking,
				attackerIdle,
				vertexPlaces,
				stepOngoingPlaces,
				detectionPlaces,
				detectionPlacesByOwner,
				goalCondition(),
				failCondition()
			);
		}
		
		// ---------------------------------------------------------------- vertices
		
		private void mapVertex(Vertex vertex) {
			Place place = net.addPlace(names.register(vertex.getName(), vertex.getUuid()));
			marking.setTokens(place, 0);
			vertexPlaces.put(vertex.getUuid(), place);
			
			Distribution detectionTime = switch (vertex) {
				case Access access -> access.getDetectionTime();
				case Goal goal -> goal.getDetectionTime();
				default -> null;
			};
			if (detectionTime instanceof Exponential exponential) mapVertexDetection(vertex, place, exponential);
		}
		
		private void mapVertexDetection(Vertex vertex, Place place, Exponential detectionTime) {
			Place detected = addDetectionPlace(place.getName() + "_detected", vertex.getUuid());
			
			Transition detection = net.addTransition(names.register(place.getName() + "_detection", vertex.getUuid()));
			detection.addFeature(exponential(detectionTime));
			addReadArc(place, detection);
			net.addPostcondition(detection, detected);
			net.addInhibitorArc(detected, detection);
		}
		
		// ---------------------------------------------------------------- steps
		
		private void mapStep(Step step) {
			if (!(step.getDuration() instanceof Exponential duration)) throw new UnsupportedStepDurationException(step);
			
			String base = PetriNetNameRegistry.sanitize(step.getName());
			UUID id = step.getUuid();
			
			Place ongoing = addPlace(base + "_ongoing", id);
			stepOngoingPlaces.put(id, ongoing);
			Place ended = addPlace(base + "_ended", id);
			
			// start: chosen by the attacker strategy among the startable steps
			Transition start = net.addTransition(names.register(base + "_start", id));
			start.addFeature(immediate(strategyWeight(step)));
			start.addFeature(new Priority(scenario.getStrategy().priorityOf(step, scenario)));
			net.addPrecondition(attackerIdle, start);
			for (Requirement requirement : step.getRequires()) addReadArc(placeOf(requirement.getUuid()), start);
			net.addPostcondition(start, ongoing);
			if (!step.getProduces().isEmpty()) start.addFeature(new EnablingFunction("!(" + allOutcomesMarked(step) + ")"));
			
			// execution: the step completes after its duration
			Transition execution = net.addTransition(names.register(base + "_execution", id));
			execution.addFeature(exponential(duration));
			net.addPrecondition(ongoing, execution);
			net.addPostcondition(execution, ended);
			
			// detection: competes with the execution while the step is ongoing
			if (step.getDetectionTime() instanceof Exponential detectionTime) {
				Place detected = addDetectionPlace(base + "_detected", id);
				Transition detection = net.addTransition(names.register(base + "_detection", id));
				detection.addFeature(exponential(detectionTime));
				net.addPrecondition(ongoing, detection);
				net.addPostcondition(detection, attackerIdle);
				detection.addFeature(setToOne(List.of(detected)));
			}
			
			// outcome of the completed step
			if (step.getSuccessProbability() > 0) {
				Transition success = addOutcomeTransition(base + "_success", id, ended, step.getSuccessProbability());
				List<Place> outcomes = step.getProduces().stream().map(outcome -> placeOf(outcome.getUuid())).toList();
				if (!outcomes.isEmpty()) success.addFeature(setToOne(outcomes));
			}
			if (step.getFailureProbability() > 0) {
				addOutcomeTransition(base + "_failure", id, ended, step.getFailureProbability());
			}
			if (step.getFailureDetectedProbability() > 0) {
				Place detectedAtFailure = addDetectionPlace(base + "_detectedAtFailure", id);
				Transition failureDetected = addOutcomeTransition(base + "_failureDetected", id, ended, step.getFailureDetectedProbability());
				failureDetected.addFeature(setToOne(List.of(detectedAtFailure)));
			}
		}
		
		private Transition addOutcomeTransition(String name, UUID id, Place ended, double probability) {
			Transition transition = net.addTransition(names.register(name, id));
			transition.addFeature(immediate(probability));
			transition.addFeature(new Priority(AttackStrategy.DEFAULT_PRIORITY));
			net.addPrecondition(ended, transition);
			net.addPostcondition(transition, attackerIdle);
			return transition;
		}
		
		private double strategyWeight(Step step) {
			AttackStrategy strategy = scenario.getStrategy();
			double weight = strategy.weightOf(step, scenario);
			if (!Double.isFinite(weight) || weight <= 0) throw new InvalidStrategyWeightException(strategy, step, weight);
			return weight;
		}
		
		private String allOutcomesMarked(Step step) {
			return step.getProduces().stream()
				.map(outcome -> placeOf(outcome.getUuid()).getName() + ">0")
				.collect(Collectors.joining(" && "));
		}
		
		// ---------------------------------------------------------------- stop conditions
		
		private String goalCondition() {
			String operator = scenario.getGoalsRequired() == GoalCombination.ALL ? " && " : " || ";
			return scenario.getTargets().stream()
				.map(goal -> placeOf(goal.getUuid()).getName() + ">0")
				.collect(Collectors.joining(operator));
		}
		
		private Optional<String> failCondition() {
			FailCondition failCondition = scenario.getFailCondition();
			if (failCondition instanceof NeverFail) return Optional.empty();
			if (failCondition instanceof AnyDetection) {
				if (detectionPlaces.isEmpty()) return Optional.empty();
				return Optional.of(detectionPlaces.stream()
					.map(place -> place.getName() + ">0")
					.collect(Collectors.joining(" || ")));
			}
			throw new UnsupportedFailConditionException(failCondition);
		}
		
		// ---------------------------------------------------------------- helpers
		
		private Place placeOf(UUID vertexUuid) {
			Place place = vertexPlaces.get(vertexUuid);
			if (place == null) throw new IllegalStateException("No place for vertex " + vertexUuid);
			return place;
		}
		
		private Place addPlace(String name, UUID owner) {
			Place place = net.addPlace(names.register(name, owner));
			marking.setTokens(place, 0);
			return place;
		}
		
		private Place addDetectionPlace(String name, UUID owner) {
			Place place = addPlace(name, owner);
			detectionPlaces.add(place);
			detectionPlacesByOwner.computeIfAbsent(owner, _ -> new ArrayList<>()).add(place);
			return place;
		}
		
		/** Non-consuming arc: the transition requires a token in {@code place} and puts it back. */
		private void addReadArc(Place place, Transition transition) {
			net.addPrecondition(place, transition);
			net.addPostcondition(transition, place);
		}
		
		/** Sets each place to one token when the transition fires, instead of adding a token. */
		private PostUpdater setToOne(Collection<Place> places) {
			String assignments = places.stream()
				.map(place -> place.getName() + "=1")
				.collect(Collectors.joining(";"));
			return new PostUpdater(assignments, net);
		}
		
		private static StochasticTransitionFeature immediate(double weight) {
			return StochasticTransitionFeature.newDeterministicInstance(BigDecimal.ZERO, MarkingExpr.of(weight));
		}
		
		private static StochasticTransitionFeature exponential(Exponential distribution) {
			return StochasticTransitionFeature.newExponentialInstance(BigDecimal.valueOf(distribution.getRate()));
		}
	}
}
