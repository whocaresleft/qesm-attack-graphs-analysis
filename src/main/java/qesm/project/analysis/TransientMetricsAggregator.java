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
			accessReachByName.put(ap.displayKey(), Double.valueOf(0.0));
			accessReachByUuid.put(ap.uuid(), Double.valueOf(0.0));
		}
		Map<String, Double> goalReachByName = new LinkedHashMap<>();
		Map<UUID, Double> goalReachByUuid = new LinkedHashMap<>();
		for (GoalValuePlace gvp : goalPlaces) {
			goalReachByName.put(gvp.displayKey(), Double.valueOf(0.0));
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
						ap.displayKey(),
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
						gvp.displayKey(),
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
			accessExposures.put(ap.displayKey(), Double.valueOf(exposure));
			accessExposuresByUuid.put(ap.uuid(), Double.valueOf(exposure));
		}

		Map<String, Double> stepExecutionTimes = new LinkedHashMap<>();
		Map<UUID, Double> stepExecutionsByUuid = new LinkedHashMap<>();
		for (int sIdx = 0; sIdx < stepPlaces.size(); sIdx++) {
			double executionTime = trapezoidalIntegral(timePoints, stepOngoingCurves[sIdx]);
			StepOngoingPlace sp = stepPlaces.get(sIdx);
			stepExecutionTimes.put(sp.displayKey(), Double.valueOf(executionTime));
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

	static ScenarioAnalysisResult aggregateSteadyState(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		double timeStep,
		SteadyStateSolution solution
	) {
		MarkingCondition goalCondition = MarkingCondition.fromString(petriNet.getGoalCondition());
		MarkingCondition failCondition = petriNet.getFailCondition()
			.map(MarkingCondition::fromString)
			.orElse(null);

		List<GoalValuePlace> goalPlaces = extractGoalPlaces(scenario, petriNet);
		List<AccessPlace> accessPlaces = extractAccessPlaces(scenario, petriNet);
		List<StepOngoingPlace> stepPlaces = extractStepOngoingPlaces(scenario, petriNet);
		DetectionPlacesByCause detectionByCause = classifyDetectionPlaces(petriNet);

		Map<String, Double> detectionProbByPlace = new LinkedHashMap<>();
		for (Place detPlace : petriNet.getDetectionPlaces()) {
			detectionProbByPlace.put(detPlace.getName(), Double.valueOf(0.0));
		}
		Map<String, Double> accessReachByName = new LinkedHashMap<>();
		Map<UUID, Double> accessReachByUuid = new LinkedHashMap<>();
		Map<String, Double> accessExposures = new LinkedHashMap<>();
		Map<UUID, Double> accessExposuresByUuid = new LinkedHashMap<>();
		for (AccessPlace ap : accessPlaces) {
			accessReachByName.put(ap.displayKey(), Double.valueOf(0.0));
			accessReachByUuid.put(ap.uuid(), Double.valueOf(0.0));
			accessExposures.put(ap.displayKey(), Double.valueOf(0.0));
			accessExposuresByUuid.put(ap.uuid(), Double.valueOf(0.0));
		}
		Map<String, Double> goalReachByName = new LinkedHashMap<>();
		Map<UUID, Double> goalReachByUuid = new LinkedHashMap<>();
		for (GoalValuePlace gvp : goalPlaces) {
			goalReachByName.put(gvp.displayKey(), Double.valueOf(0.0));
			goalReachByUuid.put(gvp.uuid(), Double.valueOf(0.0));
		}
		Map<String, Double> stepExecutionTimes = new LinkedHashMap<>();
		Map<UUID, Double> stepExecutionsByUuid = new LinkedHashMap<>();
		for (StepOngoingPlace sp : stepPlaces) {
			stepExecutionTimes.put(sp.displayKey(), Double.valueOf(0.0));
			stepExecutionsByUuid.put(sp.uuid(), Double.valueOf(0.0));
		}

		double finalGoalProb = 0.0;
		double finalDetectedProb = 0.0;
		double finalInProgressProb = 0.0;
		double finalExpectedValue = 0.0;
		double finalVertexDetProb = 0.0;
		double finalStepOngoingDetProb = 0.0;
		double finalStepFailureDetProb = 0.0;

		for (Map.Entry<Marking, Double> entry : solution.stationaryProbabilities().entrySet()) {
			Marking marking = entry.getKey();
			Double probObj = entry.getValue();
			double prob = probObj != null ? probObj.doubleValue() : 0.0;

			boolean isGoal = goalCondition.evaluate(marking);
			boolean isDetected = !isGoal && failCondition != null && failCondition.evaluate(marking);
			double markingGoalValue = computeMarkingGoalValue(marking, goalPlaces);

			if (isGoal) {
				finalGoalProb += prob;
			} else if (isDetected) {
				finalDetectedProb += prob;
				if (anyPlaceMarked(marking, detectionByCause.vertexDetection())) {
					finalVertexDetProb += prob;
				} else if (anyPlaceMarked(marking, detectionByCause.stepOngoingDetection())) {
					finalStepOngoingDetProb += prob;
				} else if (anyPlaceMarked(marking, detectionByCause.stepFailureDetection())) {
					finalStepFailureDetProb += prob;
				}
				for (Place detPlace : petriNet.getDetectionPlaces()) {
					if (marking.getTokens(detPlace) > 0) {
						detectionProbByPlace.merge(
							detPlace.getName(),
							Double.valueOf(prob),
							(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
						);
					}
				}
			} else {
				finalInProgressProb += prob;
			}
			finalExpectedValue += markingGoalValue * prob;

			for (AccessPlace ap : accessPlaces) {
				if (marking.getTokens(ap.place()) > 0) {
					accessReachByName.merge(
						ap.displayKey(),
						Double.valueOf(prob),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
					accessReachByUuid.merge(
						ap.uuid(),
						Double.valueOf(prob),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
				}
			}
			for (GoalValuePlace gvp : goalPlaces) {
				if (marking.getTokens(gvp.place()) > 0) {
					goalReachByName.merge(
						gvp.displayKey(),
						Double.valueOf(prob),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
					goalReachByUuid.merge(
						gvp.uuid(),
						Double.valueOf(prob),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
				}
			}
		}

		double meanAttackDuration = 0.0;
		for (Map.Entry<Marking, Double> entry : solution.transientSojournTimes().entrySet()) {
			Marking marking = entry.getKey();
			boolean isGoal = goalCondition.evaluate(marking);
			boolean isDetected = !isGoal && failCondition != null && failCondition.evaluate(marking);
			if (isGoal || isDetected) {
				continue;
			}
			Double tauObj = entry.getValue();
			double tau = tauObj != null ? tauObj.doubleValue() : 0.0;
			meanAttackDuration += tau;
			for (AccessPlace ap : accessPlaces) {
				if (marking.getTokens(ap.place()) > 0) {
					accessExposures.merge(
						ap.displayKey(),
						Double.valueOf(tau),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
					accessExposuresByUuid.merge(
						ap.uuid(),
						Double.valueOf(tau),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
				}
			}
			for (StepOngoingPlace sp : stepPlaces) {
				if (marking.getTokens(sp.place()) > 0) {
					stepExecutionTimes.merge(
						sp.displayKey(),
						Double.valueOf(tau),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
					stepExecutionsByUuid.merge(
						sp.uuid(),
						Double.valueOf(tau),
						(a, b) -> Double.valueOf(a.doubleValue() + b.doubleValue())
					);
				}
			}
		}

		for (Marking recurrent : solution.recurrentMarkings()) {
			boolean isGoal = goalCondition.evaluate(recurrent);
			boolean isDetected = !isGoal && failCondition != null && failCondition.evaluate(recurrent);
			if (isGoal || isDetected) {
				continue;
			}
			meanAttackDuration = Double.POSITIVE_INFINITY;
			for (AccessPlace ap : accessPlaces) {
				if (recurrent.getTokens(ap.place()) > 0) {
					accessExposures.put(ap.displayKey(), Double.valueOf(Double.POSITIVE_INFINITY));
					accessExposuresByUuid.put(ap.uuid(), Double.valueOf(Double.POSITIVE_INFINITY));
				}
			}
			for (StepOngoingPlace sp : stepPlaces) {
				if (recurrent.getTokens(sp.place()) > 0) {
					stepExecutionTimes.put(sp.displayKey(), Double.valueOf(Double.POSITIVE_INFINITY));
					stepExecutionsByUuid.put(sp.uuid(), Double.valueOf(Double.POSITIVE_INFINITY));
				}
			}
		}

		Map<UUID, Double> ownerDetectionProbabilitiesByUuid = computeOwnerDetectionProbabilities(
			scenario,
			petriNet,
			detectionProbByPlace
		);

		return ScenarioAnalysisResult.createInfiniteHorizon(
			scenario,
			petriNet,
			timeStep,
			finalGoalProb,
			finalDetectedProb,
			finalInProgressProb,
			finalExpectedValue,
			finalVertexDetProb,
			finalStepOngoingDetProb,
			finalStepFailureDetProb,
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
			solution.reachableMarkingsCount()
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
		List<Goal> goals = new ArrayList<>();
		Map<String, Integer> nameCounts = new LinkedHashMap<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			if (vertex instanceof Goal goal) {
				goals.add(goal);
				nameCounts.merge(goal.getName(), Integer.valueOf(1), (a, b) -> a + b);
			}
		}
		List<GoalValuePlace> goalPlaces = new ArrayList<>(goals.size());
		for (Goal goal : goals) {
			Place place = petriNet.getVertexPlace(goal.getUuid()).orElseThrow();
			String key = disambiguateKey(goal.getName(), goal.getUuid(), nameCounts);
			goalPlaces.add(new GoalValuePlace(goal.getUuid(), key, place, goal.getValue()));
		}
		return goalPlaces;
	}

	private static List<AccessPlace> extractAccessPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		List<Access> accesses = new ArrayList<>();
		Map<String, Integer> nameCounts = new LinkedHashMap<>();
		for (Vertex vertex : scenario.getGraph().getVertices()) {
			if (vertex instanceof Access access) {
				accesses.add(access);
				nameCounts.merge(access.getName(), Integer.valueOf(1), (a, b) -> a + b);
			}
		}
		List<AccessPlace> accessPlaces = new ArrayList<>(accesses.size());
		for (Access access : accesses) {
			Place place = petriNet.getVertexPlace(access.getUuid()).orElseThrow();
			String key = disambiguateKey(access.getName(), access.getUuid(), nameCounts);
			accessPlaces.add(new AccessPlace(access.getUuid(), key, place));
		}
		return accessPlaces;
	}

	private static List<StepOngoingPlace> extractStepOngoingPlaces(AttackScenario scenario, AttackScenarioPetriNet petriNet) {
		Map<String, Integer> nameCounts = new LinkedHashMap<>();
		for (Step step : scenario.getGraph().getSteps()) {
			nameCounts.merge(step.getName(), Integer.valueOf(1), (a, b) -> a + b);
		}
		List<StepOngoingPlace> stepPlaces = new ArrayList<>(scenario.getGraph().getSteps().size());
		for (Step step : scenario.getGraph().getSteps()) {
			Place ongoingPlace = petriNet.getStepOngoingPlace(step.getUuid()).orElseThrow();
			String key = disambiguateKey(step.getName(), step.getUuid(), nameCounts);
			stepPlaces.add(new StepOngoingPlace(step.getUuid(), key, ongoingPlace));
		}
		return stepPlaces;
	}

	private static String disambiguateKey(String name, UUID uuid, Map<String, Integer> nameCounts) {
		if (nameCounts.getOrDefault(name, Integer.valueOf(0)).intValue() <= 1) {
			return name;
		}
		return name + " (" + uuid + ")";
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

	private record GoalValuePlace(UUID uuid, String displayKey, Place place, double value) {}

	private record AccessPlace(UUID uuid, String displayKey, Place place) {}

	private record StepOngoingPlace(UUID uuid, String displayKey, Place place) {}

	private record DetectionPlacesByCause(
		List<Place> vertexDetection,
		List<Place> stepOngoingDetection,
		List<Place> stepFailureDetection
	) {}
}
