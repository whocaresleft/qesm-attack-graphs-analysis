package qesm.project.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.oristool.models.gspn.GSPNTransient;
import org.oristool.models.pn.PostUpdater;
import org.oristool.models.stpn.trees.StochasticTransitionFeature;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Place;
import org.oristool.petrinet.Transition;
import org.oristool.petrinet.TransitionFeature;
import org.oristool.util.Pair;

import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.scenario.AttackScenario;

/**
 * Translates {@link AttackScenario} instances into SIRIO GSPNs and runs transient CTMC analysis
 * up to a caller-supplied time horizon and sampling step.
 */
public final class AttackScenarioAnalyzer {

	/** Default transient sampling interval used when only a scenario is provided. */
	public static final double DEFAULT_TIME_STEP = 0.5;

	private static final AttackScenarioAnalyzer INSTANCE = new AttackScenarioAnalyzer();

	private AttackScenarioAnalyzer() {}

	/**
	 * @return the singleton scenario analyzer instance
	 */
	public static AttackScenarioAnalyzer get() {
		return INSTANCE;
	}

	/**
	 * Analyzes a scenario using its configured {@code timeBound} and {@link #DEFAULT_TIME_STEP}
	 * (clamped to {@code timeBound} when smaller).
	 *
	 * @param scenario the attack scenario to analyze
	 * @return computed transient metric curves
	 */
	public ScenarioAnalysisResult analyze(AttackScenario scenario) {
		if (scenario == null) {
			throw new IllegalArgumentException("scenario must not be null");
		}
		double step = Math.min(DEFAULT_TIME_STEP, scenario.getTimeBound());
		return analyze(scenario, scenario.getTimeBound(), step);
	}

	/**
	 * Analyzes a single scenario over its configured {@code [0, scenario.getTimeBound()]}
	 * horizon sampled every {@code timeStep}.
	 *
	 * @param scenario the attack scenario to analyze
	 * @param timeStep finite strictly positive sampling step at most {@code scenario.getTimeBound()}
	 * @return computed transient metric curves
	 */
	public ScenarioAnalysisResult analyze(AttackScenario scenario, double timeStep) {
		if (scenario == null) {
			throw new IllegalArgumentException("scenario must not be null");
		}
		return analyze(scenario, scenario.getTimeBound(), timeStep);
	}

	/**
	 * Analyzes a single scenario over {@code [0, timeBound]} sampled every {@code timeStep}.
	 *
	 * @param scenario the attack scenario to analyze
	 * @param timeBound finite strictly positive upper time bound
	 * @param timeStep finite strictly positive sampling step at most {@code timeBound}
	 * @return computed transient metric curves
	 */
	public ScenarioAnalysisResult analyze(AttackScenario scenario, double timeBound, double timeStep) {
		if (scenario == null) {
			throw new IllegalArgumentException("scenario must not be null");
		}
		validateTimeParameters(timeBound, timeStep);

		AttackScenarioPetriNet petriNet = AttackScenarioPetriNetMapper.get().map(scenario);
		double[] timePoints = buildTimePoints(timeBound, timeStep);

		Pair<Map<Marking, Integer>, double[][]> rawResult = GSPNTransient.builder()
			.timePoints(timePoints)
			.stopOn(petriNet.getStopMarkingCondition())
			.build()
			.compute(petriNet.getNet(), petriNet.getInitialMarking());

		return aggregateMetrics(scenario, petriNet, timeBound, timeStep, timePoints, rawResult);
	}

	/**
	 * Analyzes all given scenarios over each scenario's own configured {@code timeBound},
	 * sampled every {@code timeStep}.
	 *
	 * @param scenarios scenarios to evaluate
	 * @param timeStep finite strictly positive sampling step at most each scenario's {@code timeBound}
	 * @return unmodifiable list of analysis results in iteration order
	 */
	public List<ScenarioAnalysisResult> analyzeAll(Collection<AttackScenario> scenarios, double timeStep) {
		if (scenarios == null) {
			throw new IllegalArgumentException("scenarios must not be null");
		}
		if (!Double.isFinite(timeStep) || timeStep <= 0.0) {
			throw new IllegalArgumentException("timeStep must be finite and strictly positive: " + timeStep);
		}

		List<ScenarioAnalysisResult> results = new ArrayList<>(scenarios.size());
		for (AttackScenario scenario : scenarios) {
			results.add(analyze(scenario, timeStep));
		}
		return List.copyOf(results);
	}

	/**
	 * Analyzes all given scenarios over a shared time horizon and sampling step.
	 *
	 * @param scenarios scenarios to evaluate
	 * @param timeBound finite strictly positive upper time bound
	 * @param timeStep finite strictly positive sampling step at most {@code timeBound}
	 * @return unmodifiable list of analysis results in iteration order
	 */
	public List<ScenarioAnalysisResult> analyzeAll(
		Collection<AttackScenario> scenarios,
		double timeBound,
		double timeStep
	) {
		if (scenarios == null) {
			throw new IllegalArgumentException("scenarios must not be null");
		}
		validateTimeParameters(timeBound, timeStep);

		List<ScenarioAnalysisResult> results = new ArrayList<>(scenarios.size());
		for (AttackScenario scenario : scenarios) {
			results.add(analyze(scenario, timeBound, timeStep));
		}
		return List.copyOf(results);
	}

	private static void validateTimeParameters(double timeBound, double timeStep) {
		if (!Double.isFinite(timeBound) || timeBound <= 0.0) {
			throw new IllegalArgumentException("timeBound must be finite and strictly positive: " + timeBound);
		}
		if (!Double.isFinite(timeStep) || timeStep <= 0.0 || timeStep > timeBound) {
			throw new IllegalArgumentException(
				"timeStep must be finite, strictly positive, and <= timeBound: " + timeStep
			);
		}
	}

	private static double[] buildTimePoints(double timeBound, double timeStep) {
		int intervals = Math.max(1, (int) Math.ceil((timeBound / timeStep) - 1e-12));
		double[] timePoints = new double[intervals + 1];
		for (int i = 0; i <= intervals; i++) {
			timePoints[i] = Math.min(timeBound, i * timeStep);
		}
		return timePoints;
	}

	private static ScenarioAnalysisResult aggregateMetrics(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		double timeBound,
		double timeStep,
		double[] timePoints,
		Pair<Map<Marking, Integer>, double[][]> rawResult
	) {
		MarkingCondition goalCondition = MarkingCondition.fromString(petriNet.getGoalCondition());
		MarkingCondition failCondition = petriNet.getFailCondition()
			.map(MarkingCondition::fromString)
			.orElse(null);

		List<GoalValuePlace> goalPlaces = extractGoalPlaces(scenario, petriNet);
		List<AccessPlace> accessPlaces = extractAccessPlaces(scenario, petriNet);
		List<StepOngoingPlace> stepPlaces = extractStepOngoingPlaces(scenario, petriNet);
		DetectionPlacesByCause detectionByCause = classifyDetectionPlaces(petriNet);

		Map<Marking, Integer> stateIndices = rawResult.first();
		double[][] probabilities = rawResult.second();

		int sampleCount = timePoints.length;
		int lastIdx = sampleCount - 1;

		double[] goalCurve = new double[sampleCount];
		double[] detectedCurve = new double[sampleCount];
		double[] inProgressCurve = new double[sampleCount];
		double[] expectedValueCurve = new double[sampleCount];
		double[] vertexDetectedCurve = new double[sampleCount];
		double[] stepOngoingDetectedCurve = new double[sampleCount];
		double[] stepFailureDetectedCurve = new double[sampleCount];

		double[][] accessInProgressCurves = new double[accessPlaces.size()][sampleCount];
		double[][] stepOngoingCurves = new double[stepPlaces.size()][sampleCount];
		Map<String, Double> detectionProbByPlace = new LinkedHashMap<>();
		for (Place detPlace : petriNet.getDetectionPlaces()) {
			detectionProbByPlace.put(detPlace.getName(), Double.valueOf(0.0));
		}
		Map<String, Double> accessReachByName = new LinkedHashMap<>();
		for (AccessPlace ap : accessPlaces) {
			accessReachByName.put(ap.name(), Double.valueOf(0.0));
		}
		Map<String, Double> goalReachByName = new LinkedHashMap<>();
		for (GoalValuePlace gvp : goalPlaces) {
			goalReachByName.put(gvp.name(), Double.valueOf(0.0));
		}

		for (Map.Entry<Marking, Integer> entry : stateIndices.entrySet()) {
			Marking marking = entry.getKey();
			int col = entry.getValue().intValue();

			boolean isGoal = goalCondition.evaluate(marking);
			boolean isDetected = !isGoal && failCondition != null && failCondition.evaluate(marking);
			double markingGoalValue = computeMarkingGoalValue(marking, goalPlaces);

			boolean vertexDet = isDetected && anyPlaceMarked(marking, detectionByCause.vertexDetection());
			boolean stepOngoingDet = isDetected && !vertexDet && anyPlaceMarked(marking, detectionByCause.stepOngoingDetection());
			boolean stepFailureDet = isDetected && !vertexDet && !stepOngoingDet && anyPlaceMarked(marking, detectionByCause.stepFailureDetection());

			boolean[] activeAccesses = new boolean[accessPlaces.size()];
			boolean[] activeSteps = new boolean[stepPlaces.size()];
			if (!isGoal && !isDetected) {
				for (int aIdx = 0; aIdx < accessPlaces.size(); aIdx++) {
					activeAccesses[aIdx] = marking.getTokens(accessPlaces.get(aIdx).place()) > 0;
				}
				for (int sIdx = 0; sIdx < stepPlaces.size(); sIdx++) {
					activeSteps[sIdx] = marking.getTokens(stepPlaces.get(sIdx).place()) > 0;
				}
			}

			for (int tIdx = 0; tIdx < sampleCount; tIdx++) {
				double prob = probabilities[tIdx][col];
				if (isGoal) {
					goalCurve[tIdx] += prob;
				} else if (isDetected) {
					detectedCurve[tIdx] += prob;
					if (vertexDet) {
						vertexDetectedCurve[tIdx] += prob;
					} else if (stepOngoingDet) {
						stepOngoingDetectedCurve[tIdx] += prob;
					} else if (stepFailureDet) {
						stepFailureDetectedCurve[tIdx] += prob;
					}
				} else {
					inProgressCurve[tIdx] += prob;
					for (int aIdx = 0; aIdx < accessPlaces.size(); aIdx++) {
						if (activeAccesses[aIdx]) {
							accessInProgressCurves[aIdx][tIdx] += prob;
						}
					}
					for (int sIdx = 0; sIdx < stepPlaces.size(); sIdx++) {
						if (activeSteps[sIdx]) {
							stepOngoingCurves[sIdx][tIdx] += prob;
						}
					}
				}
				expectedValueCurve[tIdx] += markingGoalValue * prob;
			}

			double endProb = probabilities[lastIdx][col];
			if (isDetected) {
				for (Place detPlace : petriNet.getDetectionPlaces()) {
					if (marking.getTokens(detPlace) > 0) {
						detectionProbByPlace.merge(detPlace.getName(), Double.valueOf(endProb), (a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue()));
					}
				}
			}
			for (AccessPlace ap : accessPlaces) {
				if (marking.getTokens(ap.place()) > 0) {
					accessReachByName.merge(ap.name(), Double.valueOf(endProb), (a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue()));
				}
			}
			for (GoalValuePlace gvp : goalPlaces) {
				if (marking.getTokens(gvp.place()) > 0) {
					goalReachByName.merge(gvp.name(), Double.valueOf(endProb), (a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue()));
				}
			}
		}

		double meanAttackDuration = trapezoidalIntegral(timePoints, inProgressCurve);
		Map<String, Double> accessExposures = new LinkedHashMap<>();
		for (int aIdx = 0; aIdx < accessPlaces.size(); aIdx++) {
			double exposure = trapezoidalIntegral(timePoints, accessInProgressCurves[aIdx]);
			accessExposures.put(accessPlaces.get(aIdx).name(), Double.valueOf(exposure));
		}
		Map<String, Double> stepExecutionTimes = new LinkedHashMap<>();
		for (int sIdx = 0; sIdx < stepPlaces.size(); sIdx++) {
			double executionTime = trapezoidalIntegral(timePoints, stepOngoingCurves[sIdx]);
			stepExecutionTimes.put(stepPlaces.get(sIdx).name(), Double.valueOf(executionTime));
		}

		return ScenarioAnalysisResult.create(
			scenario,
			petriNet,
			timeBound,
			timeStep,
			timePoints,
			goalCurve,
			detectedCurve,
			inProgressCurve,
			expectedValueCurve,
			vertexDetectedCurve,
			stepOngoingDetectedCurve,
			stepFailureDetectedCurve,
			meanAttackDuration,
			sortDescendingByValue(detectionProbByPlace),
			sortDescendingByValue(accessExposures),
			sortDescendingByValue(accessReachByName),
			sortDescendingByValue(stepExecutionTimes),
			sortDescendingByValue(goalReachByName),
			stateIndices.size()
		);
	}

	private static List<GoalValuePlace> extractGoalPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<GoalValuePlace> goalPlaces = new ArrayList<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			if (vertex instanceof Goal goal) {
				Place place = petriNet.getVertexPlace(goal.getUuid()).orElseThrow();
				goalPlaces.add(new GoalValuePlace(goal.getName(), place, goal.getValue()));
			}
		}
		return goalPlaces;
	}

	private static List<AccessPlace> extractAccessPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<AccessPlace> accessPlaces = new ArrayList<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			if (vertex instanceof Access access) {
				Place place = petriNet.getVertexPlace(access.getUuid()).orElseThrow();
				accessPlaces.add(new AccessPlace(access.getName(), place));
			}
		}
		return accessPlaces;
	}

	private static List<StepOngoingPlace> extractStepOngoingPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<StepOngoingPlace> stepPlaces = new ArrayList<>();
		for (Step step : scenario.getGraph().getSteps()) {
			Place ongoingPlace = petriNet.getStepOngoingPlace(step.getUuid()).orElseThrow();
			stepPlaces.add(new StepOngoingPlace(step.getName(), ongoingPlace));
		}
		return stepPlaces;
	}

	private static DetectionPlacesByCause classifyDetectionPlaces(AttackScenarioPetriNet petriNet) {
		PetriNet net = petriNet.getNet();
		List<Place> vertexDetection = new ArrayList<>();
		List<Place> stepOngoingDetection = new ArrayList<>();
		List<Place> stepFailureDetection = new ArrayList<>();

		for (Place detPlace : petriNet.getDetectionPlaces()) {
			if (hasInhibitorDetectionArc(net, detPlace)) {
				vertexDetection.add(detPlace);
			} else if (isImmediateUpdatedPlace(net, detPlace)) {
				stepFailureDetection.add(detPlace);
			} else {
				stepOngoingDetection.add(detPlace);
			}
		}
		return new DetectionPlacesByCause(vertexDetection, stepOngoingDetection, stepFailureDetection);
	}

	private static boolean hasInhibitorDetectionArc(PetriNet net, Place detPlace) {
		for (Transition transition : net.getTransitions()) {
			if (net.getPostcondition(transition, detPlace) != null && net.getInhibitorArc(detPlace, transition) != null) {
				return true;
			}
		}
		return false;
	}

	private static boolean isImmediateUpdatedPlace(PetriNet net, Place detPlace) {
		for (Transition transition : net.getTransitions()) {
			if (!isImmediateTransition(transition)) {
				continue;
			}
			for (TransitionFeature feature : transition.getFeatures()) {
				if (feature instanceof PostUpdater updater) {
					Marking probe = new Marking();
					updater.update(probe, net, transition);
					if (probe.getTokens(detPlace) > 0) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean isImmediateTransition(Transition transition) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof StochasticTransitionFeature stf) {
				return stf.isIMM();
			}
		}
		return false;
	}

	private static boolean anyPlaceMarked(Marking marking, List<Place> places) {
		for (Place place : places) {
			if (marking.getTokens(place) > 0) {
				return true;
			}
		}
		return false;
	}

	private static double computeMarkingGoalValue(Marking marking, List<GoalValuePlace> goalPlaces) {
		double sum = 0.0;
		for (GoalValuePlace gvp : goalPlaces) {
			if (marking.getTokens(gvp.place()) > 0) {
				sum += gvp.value();
			}
		}
		return sum;
	}

	private static double trapezoidalIntegral(double[] x, double[] y) {
		double area = 0.0;
		for (int i = 1; i < x.length; i++) {
			area += 0.5 * (y[i - 1] + y[i]) * (x[i] - x[i - 1]);
		}
		return area;
	}

	private static Map<String, Double> sortDescendingByValue(Map<String, Double> unsorted) {
		List<Map.Entry<String, Double>> entries = new ArrayList<>(unsorted.entrySet());
		entries.sort((first, second) -> {
			int byValueDesc = Double.compare(second.getValue().doubleValue(), first.getValue().doubleValue());
			return byValueDesc != 0 ? byValueDesc : first.getKey().compareTo(second.getKey());
		});
		Map<String, Double> sorted = new LinkedHashMap<>();
		for (Map.Entry<String, Double> entry : entries) {
			sorted.put(entry.getKey(), entry.getValue());
		}
		return Collections.unmodifiableMap(sorted);
	}

	private record GoalValuePlace(String name, Place place, double value) {}

	private record AccessPlace(String name, Place place) {}

	private record StepOngoingPlace(String name, Place place) {}

	private record DetectionPlacesByCause(
		List<Place> vertexDetection,
		List<Place> stepOngoingDetection,
		List<Place> stepFailureDetection
	) {}
}
