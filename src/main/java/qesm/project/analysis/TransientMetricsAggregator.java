package qesm.project.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.Place;

import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.DetectionCause;
import qesm.project.scenario.AttackScenario;

/**
 * Aggregates raw {@link TransientSolution} state probabilities into domain-level curves,
 * exposure times, and detection breakdowns stored in {@link ScenarioAnalysisResult}.
 */
final class TransientMetricsAggregator {

	private TransientMetricsAggregator() {}

	static ScenarioAnalysisResult aggregate(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		double timeBound,
		double timeStep,
		double[] timePoints,
		TransientSolution solution
	) {
		MarkingCondition goalCondition = MarkingCondition.fromString(petriNet.getGoalCondition());
		MarkingCondition failCondition = petriNet.getFailCondition()
			.map(MarkingCondition::fromString)
			.orElse(null);

		List<GoalValuePlace> goalPlaces = extractGoalPlaces(scenario, petriNet);
		List<AccessPlace> accessPlaces = extractAccessPlaces(scenario, petriNet);
		List<StepOngoingPlace> stepPlaces = extractStepOngoingPlaces(scenario, petriNet);
		DetectionPlacesByCause detectionByCause = classifyDetectionPlaces(petriNet);

		Map<Marking, Integer> stateIndices = solution.stateIndices();
		double[][] probabilities = solution.probabilities();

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
		Map<UUID, Double> accessReachByUuid = new LinkedHashMap<>();
		for (AccessPlace ap : accessPlaces) {
			accessReachByName.put(ap.name(), Double.valueOf(0.0));
			accessReachByUuid.put(ap.uuid(), Double.valueOf(0.0));
		}
		Map<String, Double> goalReachByName = new LinkedHashMap<>();
		Map<UUID, Double> goalReachByUuid = new LinkedHashMap<>();
		for (GoalValuePlace gvp : goalPlaces) {
			goalReachByName.put(gvp.name(), Double.valueOf(0.0));
			goalReachByUuid.put(gvp.uuid(), Double.valueOf(0.0));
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
						detectionProbByPlace.merge(
							detPlace.getName(),
							Double.valueOf(endProb),
							(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
						);
					}
				}
			}
			for (AccessPlace ap : accessPlaces) {
				if (marking.getTokens(ap.place()) > 0) {
					accessReachByName.merge(
						ap.name(),
						Double.valueOf(endProb),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
					accessReachByUuid.merge(
						ap.uuid(),
						Double.valueOf(endProb),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
				}
			}
			for (GoalValuePlace gvp : goalPlaces) {
				if (marking.getTokens(gvp.place()) > 0) {
					goalReachByName.merge(
						gvp.name(),
						Double.valueOf(endProb),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
					goalReachByUuid.merge(
						gvp.uuid(),
						Double.valueOf(endProb),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
				}
			}
		}

		double meanAttackDuration = trapezoidalIntegral(timePoints, inProgressCurve);
		Map<String, Double> accessExposures = new LinkedHashMap<>();
		Map<UUID, Double> accessExposuresByUuid = new LinkedHashMap<>();
		for (int aIdx = 0; aIdx < accessPlaces.size(); aIdx++) {
			double exposure = trapezoidalIntegral(timePoints, accessInProgressCurves[aIdx]);
			AccessPlace ap = accessPlaces.get(aIdx);
			accessExposures.put(ap.name(), Double.valueOf(exposure));
			accessExposuresByUuid.put(ap.uuid(), Double.valueOf(exposure));
		}

		Map<String, Double> stepExecutionTimes = new LinkedHashMap<>();
		Map<UUID, Double> stepExecutionsByUuid = new LinkedHashMap<>();
		for (int sIdx = 0; sIdx < stepPlaces.size(); sIdx++) {
			double executionTime = trapezoidalIntegral(timePoints, stepOngoingCurves[sIdx]);
			StepOngoingPlace sp = stepPlaces.get(sIdx);
			stepExecutionTimes.put(sp.name(), Double.valueOf(executionTime));
			stepExecutionsByUuid.put(sp.uuid(), Double.valueOf(executionTime));
		}

		Map<UUID, Double> ownerDetectionProbabilitiesByUuid = computeOwnerDetectionProbabilities(
			scenario,
			petriNet,
			detectionProbByPlace
		);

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
			accessExposuresByUuid,
			accessReachByUuid,
			stepExecutionsByUuid,
			goalReachByUuid,
			ownerDetectionProbabilitiesByUuid,
			stateIndices.size()
		);
	}

	private static Map<UUID, Double> computeOwnerDetectionProbabilities(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		Map<String, Double> detectionProbByPlace
	) {
		Map<UUID, Double> byOwner = new LinkedHashMap<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			byOwner.put(vertex.getUuid(), Double.valueOf(sumOwnerDetection(petriNet, vertex.getUuid(), detectionProbByPlace)));
		}
		for (Step step : scenario.getGraph().getSteps()) {
			byOwner.put(step.getUuid(), Double.valueOf(sumOwnerDetection(petriNet, step.getUuid(), detectionProbByPlace)));
		}
		return byOwner;
	}

	private static double sumOwnerDetection(
		AttackScenarioPetriNet petriNet,
		UUID ownerUuid,
		Map<String, Double> detectionProbByPlace
	) {
		double sum = 0.0;
		for (Place detPlace : petriNet.getDetectionPlacesForOwner(ownerUuid)) {
			sum += detectionProbByPlace.getOrDefault(detPlace.getName(), Double.valueOf(0.0)).doubleValue();
		}
		return sum;
	}

	private static List<GoalValuePlace> extractGoalPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<GoalValuePlace> goalPlaces = new ArrayList<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			if (vertex instanceof Goal goal) {
				Place place = petriNet.getVertexPlace(goal.getUuid()).orElseThrow();
				goalPlaces.add(new GoalValuePlace(goal.getUuid(), goal.getName(), place, goal.getValue()));
			}
		}
		return goalPlaces;
	}

	private static List<AccessPlace> extractAccessPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<AccessPlace> accessPlaces = new ArrayList<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			if (vertex instanceof Access access) {
				Place place = petriNet.getVertexPlace(access.getUuid()).orElseThrow();
				accessPlaces.add(new AccessPlace(access.getUuid(), access.getName(), place));
			}
		}
		return accessPlaces;
	}

	private static List<StepOngoingPlace> extractStepOngoingPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<StepOngoingPlace> stepPlaces = new ArrayList<>();
		for (Step step : scenario.getGraph().getSteps()) {
			Place ongoingPlace = petriNet.getStepOngoingPlace(step.getUuid()).orElseThrow();
			stepPlaces.add(new StepOngoingPlace(step.getUuid(), step.getName(), ongoingPlace));
		}
		return stepPlaces;
	}

	private static DetectionPlacesByCause classifyDetectionPlaces(AttackScenarioPetriNet petriNet) {
		List<Place> vertexDetection = new ArrayList<>();
		List<Place> stepOngoingDetection = new ArrayList<>();
		List<Place> stepFailureDetection = new ArrayList<>();

		for (Place detPlace : petriNet.getDetectionPlaces()) {
			DetectionCause cause = petriNet.getDetectionCause(detPlace)
				.orElseThrow(() -> new IllegalStateException("Missing DetectionCause for place " + detPlace.getName()));
			switch (cause) {
				case VERTEX_SENSOR -> vertexDetection.add(detPlace);
				case STEP_ONGOING -> stepOngoingDetection.add(detPlace);
				case STEP_FAILURE -> stepFailureDetection.add(detPlace);
			}
		}
		return new DetectionPlacesByCause(vertexDetection, stepOngoingDetection, stepFailureDetection);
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

	private record GoalValuePlace(UUID uuid, String name, Place place, double value) {}

	private record AccessPlace(UUID uuid, String name, Place place) {}

	private record StepOngoingPlace(UUID uuid, String name, Place place) {}

	private record DetectionPlacesByCause(
		List<Place> vertexDetection,
		List<Place> stepOngoingDetection,
		List<Place> stepFailureDetection
	) {}
}
