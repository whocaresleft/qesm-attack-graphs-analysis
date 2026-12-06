package qesm.project.analysis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import qesm.project.common.Distribution;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.scenario.AttackScenario;

/**
 * Evaluates a {@link ScenarioAnalysisResult} to rank critical accesses, steps, and goals,
 * compute heat tiers, pick the highest-priority observer placement, and format defense guidance.
 */
public final class CriticalPointEvaluator {

	public static final double EPSILON = 1e-6;

	private static final CriticalPointEvaluator INSTANCE = new CriticalPointEvaluator();

	public CriticalPointEvaluator() {}

	public static CriticalPointEvaluator get() {
		return INSTANCE;
	}

	public CriticalPointReport evaluate(ScenarioAnalysisResult result) {
		Objects.requireNonNull(result, "result must not be null");
		AttackScenario scenario = result.getScenario();
		AttackGraph attackGraph = scenario.getGraph();
		Set<UUID> initialUuids = collectInitialUuids(scenario);
		Set<UUID> targetUuids = collectTargetUuids(scenario);

		double maxAccessExp = 0.0;
		double maxGoalReach = 0.0;
		for (Vertex vertex : attackGraph.getVertices()) {
			if (vertex instanceof Access access) {
				maxAccessExp = Math.max(maxAccessExp, result.getAccessExposureTime(access.getUuid()));
			} else if (vertex instanceof Goal goal) {
				maxGoalReach = Math.max(maxGoalReach, result.getGoalReachProbability(goal.getUuid()));
			}
		}
		double maxStepExec = 0.0;
		for (Step step : attackGraph.getSteps()) {
			maxStepExec = Math.max(maxStepExec, result.getStepExecutionTime(step.getUuid()));
		}

		List<AccessCriticality> accessMetrics = new ArrayList<>();
		List<StepCriticality> stepMetrics = new ArrayList<>();
		List<GoalCriticality> goalMetrics = new ArrayList<>();
		Map<UUID, AccessCriticality> accessByUuid = new LinkedHashMap<>();
		Map<UUID, StepCriticality> stepByUuid = new LinkedHashMap<>();
		Map<UUID, GoalCriticality> goalByUuid = new LinkedHashMap<>();

		for (Vertex vertex : attackGraph.getVertices()) {
			if (vertex instanceof Access access) {
				double exposure = result.getAccessExposureTime(access.getUuid());
				double reachProb = result.getAccessReachProbability(access.getUuid());
				double detRate = effectiveDetectionRate(access.getDetectionTime());
				boolean monitored = detRate > 0.0;
				double catchProb = result.getDetectionProbabilityForOwner(access.getUuid());
				boolean initial = initialUuids.contains(access.getUuid());
				int tier = computeHeatTier(exposure, maxAccessExp);
				String recommendation = accessRecommendation(access, initial, exposure, monitored, catchProb);
				AccessCriticality metrics = new AccessCriticality(
					access, initial, exposure, reachProb, monitored, detRate, catchProb, tier, recommendation
				);
				accessMetrics.add(metrics);
				accessByUuid.put(access.getUuid(), metrics);
			} else if (vertex instanceof Goal goal) {
				double reachProb = result.getGoalReachProbability(goal.getUuid());
				double detRate = effectiveDetectionRate(goal.getDetectionTime());
				boolean monitored = detRate > 0.0;
				double catchProb = result.getDetectionProbabilityForOwner(goal.getUuid());
				double expectedDamage = goal.getValue() * reachProb;
				boolean isTarget = targetUuids.contains(goal.getUuid());
				boolean initial = initialUuids.contains(goal.getUuid());
				int tier = computeHeatTier(reachProb, maxGoalReach);
				String recommendation = goalRecommendation(reachProb);
				GoalCriticality metrics = new GoalCriticality(
					goal, isTarget, initial, reachProb, expectedDamage, monitored, detRate, catchProb, tier, recommendation
				);
				goalMetrics.add(metrics);
				goalByUuid.put(goal.getUuid(), metrics);
			}
		}

		for (Step step : attackGraph.getSteps()) {
			double execTime = result.getStepExecutionTime(step.getUuid());
			double ongoingDetRate = effectiveDetectionRate(step.getDetectionTime());
			double catchProb = result.getDetectionProbabilityForOwner(step.getUuid());
			int tier = computeHeatTier(execTime, maxStepExec);
			String recommendation = stepRecommendation(step, execTime, ongoingDetRate);
			StepCriticality metrics = new StepCriticality(step, execTime, ongoingDetRate, catchProb, tier, recommendation);
			stepMetrics.add(metrics);
			stepByUuid.put(step.getUuid(), metrics);
		}

		accessMetrics.sort((a, b) -> {
			int byExposure = Double.compare(b.exposureTime(), a.exposureTime());
			if (byExposure != 0) {
				return byExposure;
			}
			int byMonitored = Boolean.compare(a.monitored(), b.monitored());
			return byMonitored != 0 ? byMonitored : a.access().getName().compareTo(b.access().getName());
		});
		stepMetrics.sort((a, b) -> {
			int byExec = Double.compare(b.executionTime(), a.executionTime());
			return byExec != 0 ? byExec : a.step().getName().compareTo(b.step().getName());
		});
		goalMetrics.sort((a, b) -> {
			int byReach = Double.compare(b.reachProbability(), a.reachProbability());
			if (byReach != 0) {
				return byReach;
			}
			int byDamage = Double.compare(b.expectedDamage(), a.expectedDamage());
			return byDamage != 0 ? byDamage : a.goal().getName().compareTo(b.goal().getName());
		});

		Optional<AccessCriticality> priorityAccess = pickPriorityAccessRecommendation(accessMetrics);
		return new CriticalPointReport(
			result,
			accessMetrics,
			stepMetrics,
			goalMetrics,
			priorityAccess,
			accessByUuid,
			stepByUuid,
			goalByUuid
		);
	}

	public static double effectiveDetectionRate(Distribution dist) {
		if (dist == null || dist instanceof NoneDistribution) {
			return 0.0;
		}
		double mean = dist.mean();
		return (Double.isFinite(mean) && mean > 0.0) ? (1.0 / mean) : 0.0;
	}

	public static int computeHeatTier(double value, double maxValue) {
		if (value <= EPSILON || maxValue <= 1e-9) {
			return 0;
		}
		if (Double.isInfinite(value)) {
			return 4;
		}
		double ratio = value / maxValue;
		if (ratio <= 0.25) {
			return 1;
		}
		if (ratio <= 0.55) {
			return 2;
		}
		if (ratio <= 0.80) {
			return 3;
		}
		return 4;
	}

	public static String formatOverviewDetails(CriticalPointReport report) {
		ScenarioAnalysisResult r = report.result();
		StringBuilder sb = new StringBuilder();
		sb.append("OVERVIEW: ").append(r.getScenario().getName()).append(" (").append(r.getStrategyName()).append(")\n");
		sb.append(String.format(
			Locale.US,
			"Goal Probability: %.2f%% | Detected: %.2f%% | Mean Duration: %.3f%n",
			Double.valueOf(r.getFinalGoalProbability() * 100.0),
			Double.valueOf(r.getFinalDetectedProbability() * 100.0),
			Double.valueOf(r.getMeanAttackDuration())
		));
		sb.append(String.format(
			Locale.US,
			"Detection Causes -> Vertex Sensors: %.4f, Ongoing Steps: %.4f, Step Failures: %.4f%n",
			Double.valueOf(r.getFinalVertexDetectedProbability()),
			Double.valueOf(r.getFinalStepOngoingDetectedProbability()),
			Double.valueOf(r.getFinalStepFailureDetectedProbability())
		));
		report.priorityAccessRecommendation().ifPresent(topAccess ->
			sb.append("\nPrimary Observer Target: ").append(topAccess.access().getName())
				.append(String.format(Locale.US, " (exposure tau=%.3f, %s)",
					Double.valueOf(topAccess.exposureTime()),
					topAccess.monitored() ? "already monitored" : "unmonitored"))
		);
		return sb.toString();
	}

	public static String formatAccessDetails(AccessCriticality m) {
		StringBuilder sb = new StringBuilder();
		sb.append("ACCESS PLACE: ").append(m.access().getName()).append('\n');
		sb.append("Origin: ").append(m.initial() ? "Initial foothold" : "Acquired by attack step").append('\n');
		sb.append(String.format(Locale.US, "Active Exposure tau(A): %.3f  |  P(reached at T): %s%n",
			Double.valueOf(m.exposureTime()), formatPercent(m.reachProbability())));
		if (m.monitored()) {
			sb.append(String.format(Locale.US, "Sensor Status: MONITORED (rate = %.4f)  |  P(catch) = %.4f%n",
				Double.valueOf(m.detectionRate()), Double.valueOf(m.catchProbability())));
		} else {
			sb.append("Sensor Status: UNMONITORED (no observer installed)\n");
		}
		sb.append("\nDefense Recommendation: ").append(m.recommendation());
		return sb.toString();
	}

	public static String formatStepDetails(StepCriticality m) {
		Step s = m.step();
		StringBuilder sb = new StringBuilder();
		sb.append("ATTACK STEP: ").append(s.getName()).append('\n');
		sb.append(String.format(Locale.US, "Active Execution Exposure tau(step): %.3f%n", Double.valueOf(m.executionTime())));
		sb.append(String.format(
			Locale.US,
			"Probabilities -> Success: %.2f, Fail: %.2f, Fail-Detected: %.2f%n",
			Double.valueOf(s.getSuccessProbability()),
			Double.valueOf(s.getFailureProbability()),
			Double.valueOf(s.getFailureDetectedProbability())
		));
		sb.append(String.format(
			Locale.US,
			"Step Detection -> Ongoing rate: %s  |  Combined P(catch): %.4f%n",
			m.ongoingDetRate() > 0.0 ? String.format(Locale.US, "%.4f", Double.valueOf(m.ongoingDetRate())) : "none",
			Double.valueOf(m.catchProbability())
		));
		sb.append("\nDefense Recommendation: ").append(m.recommendation());
		return sb.toString();
	}

	public static String formatGoalDetails(GoalCriticality m) {
		StringBuilder sb = new StringBuilder();
		sb.append("GOAL TARGET: ").append(m.goal().getName()).append(m.target() ? " (Scenario Target)" : "").append('\n');
		sb.append(String.format(
			Locale.US,
			"Value: %.1f  |  P(reached at T): %s  |  Expected Damage: %.2f%n",
			Double.valueOf(m.goal().getValue()),
			formatPercent(m.reachProbability()),
			Double.valueOf(m.expectedDamage())
		));
		sb.append(m.monitored()
			? String.format(Locale.US, "Goal Sensor: MONITORED (rate=%.4f, P(catch)=%.4f)%n",
				Double.valueOf(m.detectionRate()), Double.valueOf(m.catchProbability()))
			: "Goal Sensor: UNMONITORED\n");
		sb.append("\nDefense Recommendation: ").append(m.recommendation());
		return sb.toString();
	}

	public static String formatTraitVertexDetails(Vertex vertex, boolean initiallyGranted) {
		return "ATTACKER ATTRIBUTE: " + vertex.getName() + "\n"
			+ "Type: " + vertex.getClass().getSimpleName() + "\n"
			+ "Initially granted: " + (initiallyGranted ? "Yes" : "No")
			+ "\n\nNote: Knowledge/Skill vertices represent attacker capabilities rather than deployable defense sensors.";
	}

	private static Optional<AccessCriticality> pickPriorityAccessRecommendation(List<AccessCriticality> sortedAccesses) {
		AccessCriticality bestUnmonitored = null;
		AccessCriticality bestAcquired = null;
		AccessCriticality bestActive = null;
		for (AccessCriticality m : sortedAccesses) {
			if (m.exposureTime() <= EPSILON) {
				continue;
			}
			if (bestActive == null) {
				bestActive = m;
			}
			if (!m.monitored() && bestUnmonitored == null) {
				bestUnmonitored = m;
			}
			if (!m.initial() && bestAcquired == null) {
				bestAcquired = m;
			}
		}
		if (bestUnmonitored != null) {
			return Optional.of(bestUnmonitored);
		}
		return Optional.ofNullable(bestAcquired != null ? bestAcquired : bestActive);
	}

	private static String accessRecommendation(
		Access access,
		boolean initial,
		double exposureTime,
		boolean monitored,
		double catchProbability
	) {
		if (exposureTime <= EPSILON) {
			return "Inactive in this scenario under the current initial marking and strategy; no sensor needed here.";
		}
		if (!monitored) {
			return "HIGH PRIORITY - Deploy an observer at "
				+ access.getName()
				+ " to exploit " + String.format(Locale.US, "%.2f", Double.valueOf(exposureTime))
				+ " time units of unmonitored attacker dwelling time.";
		}
		if (!initial) {
			return "Harden prerequisites leading to this acquired foothold or increase its detection rate (already intercepts "
				+ formatPercent(catchProbability) + " of runs).";
		}
		return "Attacker starts here; increase this sensor rate or add downstream observers along outgoing steps.";
	}

	private static String stepRecommendation(Step step, double executionTime, double ongoingDetRate) {
		if (executionTime <= EPSILON) {
			return "This step is rarely or never executed under the selected strategy.";
		}
		if (ongoingDetRate <= 0.0 && step.getFailureDetectedProbability() <= 0.0) {
			return "High-traffic unmonitored transition; add IDS monitoring during execution or strengthen its input/output Access sensors.";
		}
		return "Bottleneck step on active attack path; strengthening step monitoring or hardening its required Accesses slows/intercepts attackers.";
	}

	private static String goalRecommendation(double reachProbability) {
		if (reachProbability <= EPSILON) {
			return "Not reached within horizon T under this strategy.";
		}
		return "High-impact target; harden the hottest incoming Access places and steps feeding into this Goal.";
	}

	private static Set<UUID> collectInitialUuids(AttackScenario scenario) {
		Set<UUID> uuids = new LinkedHashSet<>();
		for (Vertex v : scenario.getInitialMarking()) {
			uuids.add(v.getUuid());
		}
		return uuids;
	}

	private static Set<UUID> collectTargetUuids(AttackScenario scenario) {
		Set<UUID> uuids = new LinkedHashSet<>();
		for (Goal g : scenario.getTargets()) {
			uuids.add(g.getUuid());
		}
		return uuids;
	}

	private static String formatPercent(double prob) {
		return String.format(Locale.US, "%.1f%%", Double.valueOf(prob * 100.0));
	}
}
