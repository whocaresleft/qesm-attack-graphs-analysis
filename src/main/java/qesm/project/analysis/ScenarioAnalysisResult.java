package qesm.project.analysis;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.scenario.AttackScenario;

/**
 * Result of running transient CTMC analysis on a mapped {@link AttackScenarioPetriNet}.
 * <p>
 * Holds the sampled time points together with:
 * <ul>
 *   <li>the four primary curves over time: goal reach probability, detection probability,
 *       in-progress probability, and expected goal value;</li>
 *   <li>the three-way detection breakdown over time (vertex sensors, step ongoing sensors, and
 *       step failure detections);</li>
 *   <li>the mean attack duration (expected time to absorption within the horizon);</li>
 *   <li>per-observer interception probabilities, per-access active exposure times, and per-goal
 *       reach probabilities at the horizon end (both by name and by UUID).</li>
 * </ul>
 */
public final class ScenarioAnalysisResult {

	private static final double[] EMPTY_ARRAY = new double[0];

	private final AttackScenario scenario;
	private final AttackScenarioPetriNet petriNet;
	private final double timeBound;
	private final double timeStep;
	private final double[] timePoints;
	private final double[] goalProbabilityCurve;
	private final double[] detectedProbabilityCurve;
	private final double[] inProgressProbabilityCurve;
	private final double[] expectedValueCurve;
	private final double[] vertexDetectedProbabilityCurve;
	private final double[] stepOngoingDetectedProbabilityCurve;
	private final double[] stepFailureDetectedProbabilityCurve;
	private final double finalGoalProbability;
	private final double finalDetectedProbability;
	private final double finalInProgressProbability;
	private final double finalExpectedValue;
	private final double finalVertexDetectedProbability;
	private final double finalStepOngoingDetectedProbability;
	private final double finalStepFailureDetectedProbability;
	private final double meanAttackDuration;
	private final Map<String, Double> detectionProbabilitiesByPlace;
	private final Map<String, Double> accessExposureTimes;
	private final Map<String, Double> accessReachProbabilities;
	private final Map<String, Double> stepExecutionTimes;
	private final Map<String, Double> goalReachProbabilities;
	private final Map<UUID, Double> accessExposuresByUuid;
	private final Map<UUID, Double> accessReachByUuid;
	private final Map<UUID, Double> stepExecutionsByUuid;
	private final Map<UUID, Double> goalReachByUuid;
	private final Map<UUID, Double> ownerDetectionProbabilitiesByUuid;
	private final int reachableMarkingsCount;

	private ScenarioAnalysisResult(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		double timeBound,
		double timeStep,
		double[] timePoints,
		double[] goalProbabilityCurve,
		double[] detectedProbabilityCurve,
		double[] inProgressProbabilityCurve,
		double[] expectedValueCurve,
		double[] vertexDetectedProbabilityCurve,
		double[] stepOngoingDetectedProbabilityCurve,
		double[] stepFailureDetectedProbabilityCurve,
		double finalGoalProbability,
		double finalDetectedProbability,
		double finalInProgressProbability,
		double finalExpectedValue,
		double finalVertexDetectedProbability,
		double finalStepOngoingDetectedProbability,
		double finalStepFailureDetectedProbability,
		double meanAttackDuration,
		Map<String, Double> detectionProbabilitiesByPlace,
		Map<String, Double> accessExposureTimes,
		Map<String, Double> accessReachProbabilities,
		Map<String, Double> stepExecutionTimes,
		Map<String, Double> goalReachProbabilities,
		Map<UUID, Double> accessExposuresByUuid,
		Map<UUID, Double> accessReachByUuid,
		Map<UUID, Double> stepExecutionsByUuid,
		Map<UUID, Double> goalReachByUuid,
		Map<UUID, Double> ownerDetectionProbabilitiesByUuid,
		int reachableMarkingsCount
	) {
		this.scenario = Objects.requireNonNull(scenario, "scenario must not be null");
		this.petriNet = Objects.requireNonNull(petriNet, "petriNet must not be null");
		this.timeBound = timeBound;
		this.timeStep = timeStep;
		this.timePoints = timePoints.clone();
		this.goalProbabilityCurve = goalProbabilityCurve.clone();
		this.detectedProbabilityCurve = detectedProbabilityCurve.clone();
		this.inProgressProbabilityCurve = inProgressProbabilityCurve.clone();
		this.expectedValueCurve = expectedValueCurve.clone();
		this.vertexDetectedProbabilityCurve = vertexDetectedProbabilityCurve.clone();
		this.stepOngoingDetectedProbabilityCurve = stepOngoingDetectedProbabilityCurve.clone();
		this.stepFailureDetectedProbabilityCurve = stepFailureDetectedProbabilityCurve.clone();
		this.finalGoalProbability = finalGoalProbability;
		this.finalDetectedProbability = finalDetectedProbability;
		this.finalInProgressProbability = finalInProgressProbability;
		this.finalExpectedValue = finalExpectedValue;
		this.finalVertexDetectedProbability = finalVertexDetectedProbability;
		this.finalStepOngoingDetectedProbability = finalStepOngoingDetectedProbability;
		this.finalStepFailureDetectedProbability = finalStepFailureDetectedProbability;
		this.meanAttackDuration = meanAttackDuration;
		this.detectionProbabilitiesByPlace = Collections.unmodifiableMap(new LinkedHashMap<>(detectionProbabilitiesByPlace));
		this.accessExposureTimes = Collections.unmodifiableMap(new LinkedHashMap<>(accessExposureTimes));
		this.accessReachProbabilities = Collections.unmodifiableMap(new LinkedHashMap<>(accessReachProbabilities));
		this.stepExecutionTimes = Collections.unmodifiableMap(new LinkedHashMap<>(stepExecutionTimes));
		this.goalReachProbabilities = Collections.unmodifiableMap(new LinkedHashMap<>(goalReachProbabilities));
		this.accessExposuresByUuid = Collections.unmodifiableMap(new LinkedHashMap<>(accessExposuresByUuid));
		this.accessReachByUuid = Collections.unmodifiableMap(new LinkedHashMap<>(accessReachByUuid));
		this.stepExecutionsByUuid = Collections.unmodifiableMap(new LinkedHashMap<>(stepExecutionsByUuid));
		this.goalReachByUuid = Collections.unmodifiableMap(new LinkedHashMap<>(goalReachByUuid));
		this.ownerDetectionProbabilitiesByUuid = Collections.unmodifiableMap(new LinkedHashMap<>(ownerDetectionProbabilitiesByUuid));
		this.reachableMarkingsCount = reachableMarkingsCount;
	}

	static ScenarioAnalysisResult create(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		double timeBound,
		double timeStep,
		double[] timePoints,
		double[] goalProbabilityCurve,
		double[] detectedProbabilityCurve,
		double[] inProgressProbabilityCurve,
		double[] expectedValueCurve,
		double[] vertexDetectedProbabilityCurve,
		double[] stepOngoingDetectedProbabilityCurve,
		double[] stepFailureDetectedProbabilityCurve,
		double meanAttackDuration,
		Map<String, Double> detectionProbabilitiesByPlace,
		Map<String, Double> accessExposureTimes,
		Map<String, Double> accessReachProbabilities,
		Map<String, Double> stepExecutionTimes,
		Map<String, Double> goalReachProbabilities,
		Map<UUID, Double> accessExposuresByUuid,
		Map<UUID, Double> accessReachByUuid,
		Map<UUID, Double> stepExecutionsByUuid,
		Map<UUID, Double> goalReachByUuid,
		Map<UUID, Double> ownerDetectionProbabilitiesByUuid,
		int reachableMarkingsCount
	) {
		int lastIdx = timePoints.length - 1;
		return new ScenarioAnalysisResult(
			scenario,
			petriNet,
			timeBound,
			timeStep,
			timePoints,
			goalProbabilityCurve,
			detectedProbabilityCurve,
			inProgressProbabilityCurve,
			expectedValueCurve,
			vertexDetectedProbabilityCurve,
			stepOngoingDetectedProbabilityCurve,
			stepFailureDetectedProbabilityCurve,
			goalProbabilityCurve[lastIdx],
			detectedProbabilityCurve[lastIdx],
			inProgressProbabilityCurve[lastIdx],
			expectedValueCurve[lastIdx],
			vertexDetectedProbabilityCurve[lastIdx],
			stepOngoingDetectedProbabilityCurve[lastIdx],
			stepFailureDetectedProbabilityCurve[lastIdx],
			meanAttackDuration,
			detectionProbabilitiesByPlace,
			accessExposureTimes,
			accessReachProbabilities,
			stepExecutionTimes,
			goalReachProbabilities,
			accessExposuresByUuid,
			accessReachByUuid,
			stepExecutionsByUuid,
			goalReachByUuid,
			ownerDetectionProbabilitiesByUuid,
			reachableMarkingsCount
		);
	}

	static ScenarioAnalysisResult createInfiniteHorizon(
		AttackScenario scenario,
		AttackScenarioPetriNet petriNet,
		double timeStep,
		double finalGoalProbability,
		double finalDetectedProbability,
		double finalInProgressProbability,
		double finalExpectedValue,
		double finalVertexDetectedProbability,
		double finalStepOngoingDetectedProbability,
		double finalStepFailureDetectedProbability,
		double meanAttackDuration,
		Map<String, Double> detectionProbabilitiesByPlace,
		Map<String, Double> accessExposureTimes,
		Map<String, Double> accessReachProbabilities,
		Map<String, Double> stepExecutionTimes,
		Map<String, Double> goalReachProbabilities,
		Map<UUID, Double> accessExposuresByUuid,
		Map<UUID, Double> accessReachByUuid,
		Map<UUID, Double> stepExecutionsByUuid,
		Map<UUID, Double> goalReachByUuid,
		Map<UUID, Double> ownerDetectionProbabilitiesByUuid,
		int reachableMarkingsCount
	) {
		return new ScenarioAnalysisResult(
			scenario,
			petriNet,
			Double.POSITIVE_INFINITY,
			timeStep,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			EMPTY_ARRAY,
			finalGoalProbability,
			finalDetectedProbability,
			finalInProgressProbability,
			finalExpectedValue,
			finalVertexDetectedProbability,
			finalStepOngoingDetectedProbability,
			finalStepFailureDetectedProbability,
			meanAttackDuration,
			detectionProbabilitiesByPlace,
			accessExposureTimes,
			accessReachProbabilities,
			stepExecutionTimes,
			goalReachProbabilities,
			accessExposuresByUuid,
			accessReachByUuid,
			stepExecutionsByUuid,
			goalReachByUuid,
			ownerDetectionProbabilitiesByUuid,
			reachableMarkingsCount
		);
	}

	/** @return the analyzed scenario */
	public AttackScenario getScenario() {
		return this.scenario;
	}

	/** @return the mapped SIRIO Petri net of the analyzed scenario */
	public AttackScenarioPetriNet getPetriNet() {
		return this.petriNet;
	}

	/** @return the upper time horizon of the transient analysis */
	public double getTimeBound() {
		return this.timeBound;
	}

	/** @return the sampling step used for the time grid */
	public double getTimeStep() {
		return this.timeStep;
	}

	/** @return {@code true} when transient time-series curves are available (finite time horizon) */
	public boolean hasTimeSeries() {
		return this.timePoints.length > 0;
	}

	/** @return defensive copy of the sampled time points (empty when {@code timeBound == +Infinity}) */
	public double[] getTimePoints() {
		return this.timePoints.clone();
	}

	/** @return defensive copy of {@code P(Goal Reached at t)} across {@link #getTimePoints()} */
	public double[] getGoalProbabilityCurve() {
		return this.goalProbabilityCurve.clone();
	}

	/** @return defensive copy of {@code P(Detected at t)} across {@link #getTimePoints()} */
	public double[] getDetectedProbabilityCurve() {
		return this.detectedProbabilityCurve.clone();
	}

	/** @return defensive copy of {@code P(In Progress at t)} across {@link #getTimePoints()} */
	public double[] getInProgressProbabilityCurve() {
		return this.inProgressProbabilityCurve.clone();
	}

	/** @return defensive copy of {@code E[Goal Value at t]} across {@link #getTimePoints()} */
	public double[] getExpectedValueCurve() {
		return this.expectedValueCurve.clone();
	}

	/** @return defensive copy of {@code P(Detected via Access/Goal sensor at t)} */
	public double[] getVertexDetectedProbabilityCurve() {
		return this.vertexDetectedProbabilityCurve.clone();
	}

	/** @return defensive copy of {@code P(Detected during ongoing Step execution at t)} */
	public double[] getStepOngoingDetectedProbabilityCurve() {
		return this.stepOngoingDetectedProbabilityCurve.clone();
	}

	/** @return defensive copy of {@code P(Detected at Step failure at t)} */
	public double[] getStepFailureDetectedProbabilityCurve() {
		return this.stepFailureDetectedProbabilityCurve.clone();
	}

	/** @return expected active attack duration within {@code [0, timeBound]} */
	public double getMeanAttackDuration() {
		return this.meanAttackDuration;
	}

	/** @return unmodifiable map of detection place name to probability at {@code timeBound}, ordered descending */
	public Map<String, Double> getDetectionProbabilitiesByPlace() {
		return this.detectionProbabilitiesByPlace;
	}

	/** @return unmodifiable map of Access vertex name to active exposure time in {@code [0, timeBound]}, ordered descending */
	public Map<String, Double> getAccessExposureTimes() {
		return this.accessExposureTimes;
	}

	/** @return unmodifiable map of Access vertex name to probability reached by {@code timeBound}, ordered descending */
	public Map<String, Double> getAccessReachProbabilities() {
		return this.accessReachProbabilities;
	}

	/** @return unmodifiable map of Attack Step name to expected active execution time in {@code [0, timeBound]}, ordered descending */
	public Map<String, Double> getStepExecutionTimes() {
		return this.stepExecutionTimes;
	}

	/** @return unmodifiable map of Goal vertex name to probability reached by {@code timeBound}, ordered descending */
	public Map<String, Double> getGoalReachProbabilities() {
		return this.goalReachProbabilities;
	}

	/** @return active exposure time in {@code [0, timeBound]} for the Access with {@code accessUuid} */
	public double getAccessExposureTime(UUID accessUuid) {
		return this.accessExposuresByUuid.getOrDefault(accessUuid, Double.valueOf(0.0)).doubleValue();
	}

	/** @return probability reached by {@code timeBound} for the Access with {@code accessUuid} */
	public double getAccessReachProbability(UUID accessUuid) {
		return this.accessReachByUuid.getOrDefault(accessUuid, Double.valueOf(0.0)).doubleValue();
	}

	/** @return expected active execution time in {@code [0, timeBound]} for the Step with {@code stepUuid} */
	public double getStepExecutionTime(UUID stepUuid) {
		return this.stepExecutionsByUuid.getOrDefault(stepUuid, Double.valueOf(0.0)).doubleValue();
	}

	/** @return probability reached by {@code timeBound} for the Goal with {@code goalUuid} */
	public double getGoalReachProbability(UUID goalUuid) {
		return this.goalReachByUuid.getOrDefault(goalUuid, Double.valueOf(0.0)).doubleValue();
	}

	/** @return total detection probability at {@code timeBound} attributed to {@code ownerUuid} (vertex or step) */
	public double getDetectionProbabilityForOwner(UUID ownerUuid) {
		return this.ownerDetectionProbabilitiesByUuid.getOrDefault(ownerUuid, Double.valueOf(0.0)).doubleValue();
	}

	/** @return number of reachable markings explored during transient analysis */
	public int getReachableMarkingsCount() {
		return this.reachableMarkingsCount;
	}

	/** @return simple class name of the scenario's attacker strategy */
	public String getStrategyName() {
		return this.scenario.getStrategy().getClass().getSimpleName();
	}

	/** @return {@code P(Goal Reached)} at the final time point */
	public double getFinalGoalProbability() {
		return this.finalGoalProbability;
	}

	/** @return {@code P(Detected)} at the final time point */
	public double getFinalDetectedProbability() {
		return this.finalDetectedProbability;
	}

	/** @return {@code P(In Progress)} at the final time point */
	public double getFinalInProgressProbability() {
		return this.finalInProgressProbability;
	}

	/** @return {@code E[Goal Value]} at the final time point */
	public double getFinalExpectedValue() {
		return this.finalExpectedValue;
	}

	/** @return {@code P(Detected via Access/Goal sensor)} at the final time point */
	public double getFinalVertexDetectedProbability() {
		return this.finalVertexDetectedProbability;
	}

	/** @return {@code P(Detected during ongoing Step execution)} at the final time point */
	public double getFinalStepOngoingDetectedProbability() {
		return this.finalStepOngoingDetectedProbability;
	}

	/** @return {@code P(Detected at Step failure)} at the final time point */
	public double getFinalStepFailureDetectedProbability() {
		return this.finalStepFailureDetectedProbability;
	}
}
