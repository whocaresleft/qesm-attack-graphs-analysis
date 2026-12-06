package qesm.project.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.within;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import qesm.project.common.Exponential;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.Random;

class CriticalPointEvaluatorTest {

	private static final double EPSILON = 1e-6;

	@Test
	void evaluatesCriticalityAndRecommendsUnmonitoredExposureAccess() {
		Access initialUnmonitored = Access.create(uuid("a1"), "A1_Unmonitored", NoneDistribution.get());
		Access acquiredMonitored = Access.create(uuid("a2"), "A2_Monitored", Exponential.fromRate(0.1));
		Knowledge secret = Knowledge.create(uuid("d1"), "K1_Secret");
		Goal primaryGoal = Goal.create(uuid("e1"), "G1_Primary", 50.0, NoneDistribution.get());

		Step stepOne = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("SlowStep")
			.withSuccessProbability(0.9)
			.withFailureProbability(0.1)
			.withFailureDetectedProbability(0.0)
			.withDuration(Exponential.fromRate(0.2))
			.addRequirement(initialUnmonitored)
			.addRequirement(secret)
			.addOutcome(acquiredMonitored)
			.build();

		Step stepTwo = StepBuilder.create()
			.withUuid(uuid("52"))
			.withName("FastStep")
			.withSuccessProbability(0.7)
			.withFailureProbability(0.1)
			.withFailureDetectedProbability(0.2)
			.withDuration(Exponential.fromRate(1.5))
			.withDetectionTime(Exponential.fromRate(0.3))
			.addRequirement(acquiredMonitored)
			.addOutcome(primaryGoal)
			.build();

		AttackGraph graph = AttackGraphBuilder.create()
			.withName("EvalGraph")
			.addVertex(initialUnmonitored)
			.addVertex(acquiredMonitored)
			.addVertex(secret)
			.addVertex(primaryGoal)
			.addStep(stepOne)
			.addStep(stepTwo)
			.build();

		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("10"))
			.withName("CriticalEval")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(20.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(initialUnmonitored)
			.addVertexToInitialMarking(secret)
			.addTarget(primaryGoal)
			.build();

		ScenarioAnalysisResult result = AttackScenarioAnalyzer.get().analyze(scenario, 20.0, 0.5);
		CriticalPointReport report = CriticalPointEvaluator.get().evaluate(result);

		assertThat(report.accesses()).hasSize(2);
		assertThat(report.steps()).hasSize(2);
		assertThat(report.goals()).hasSize(1);

		AccessCriticality firstAccess = report.accesses().get(0);
		assertThat(firstAccess.access()).isEqualTo(initialUnmonitored);
		assertThat(firstAccess.monitored()).isFalse();
		assertThat(firstAccess.initial()).isTrue();
		assertThat(firstAccess.heatTier()).isEqualTo(4);
		assertThat(report.priorityAccessRecommendation()).contains(firstAccess);

		AccessCriticality monitoredAccess = report.accessByUuid().get(acquiredMonitored.getUuid());
		assertThat(monitoredAccess.monitored()).isTrue();
		assertThat(monitoredAccess.detectionRate()).isCloseTo(0.1, within(EPSILON));
		assertThat(monitoredAccess.catchProbability()).isGreaterThan(0.0);

		StepCriticality fastMetrics = report.stepByUuid().get(stepTwo.getUuid());
		assertThat(fastMetrics.ongoingDetRate()).isCloseTo(0.3, within(EPSILON));
		assertThat(fastMetrics.catchProbability()).isGreaterThan(0.0);

		GoalCriticality goalMetrics = report.goalByUuid().get(primaryGoal.getUuid());
		assertThat(goalMetrics.target()).isTrue();
		assertThat(goalMetrics.expectedDamage()).isCloseTo(50.0 * goalMetrics.reachProbability(), within(EPSILON));

		assertThat(CriticalPointEvaluator.formatOverviewDetails(report))
			.contains("OVERVIEW: CriticalEval", "Primary Observer Target: A1_Unmonitored");
		String accessDetails = CriticalPointEvaluator.formatAccessDetails(monitoredAccess);
		assertThat(accessDetails).contains("ACCESS PLACE: A2_Monitored", "MONITORED");
		assertThat(accessDetails).doesNotContain("Defense Recommendation:");
		String stepDetails = CriticalPointEvaluator.formatStepDetails(fastMetrics);
		assertThat(stepDetails).contains("ATTACK STEP: FastStep", "Combined P(catch):");
		assertThat(stepDetails).doesNotContain("Defense Recommendation:");
		String goalDetails = CriticalPointEvaluator.formatGoalDetails(goalMetrics);
		assertThat(goalDetails).contains("GOAL TARGET: G1_Primary (Scenario Target)");
		assertThat(goalDetails).doesNotContain("Defense Recommendation:");
		assertThat(CriticalPointEvaluator.formatTraitVertexDetails(secret, true))
			.contains("ATTACKER ATTRIBUTE: K1_Secret", "Initially granted: Yes");
	}

	@Test
	void computesHeatTiersAndDetectionRatePolymorphically() {
		assertThat(CriticalPointEvaluator.effectiveDetectionRate(null)).isZero();
		assertThat(CriticalPointEvaluator.effectiveDetectionRate(NoneDistribution.get())).isZero();
		assertThat(CriticalPointEvaluator.effectiveDetectionRate(Exponential.fromRate(0.25)))
			.isCloseTo(0.25, within(EPSILON));

		assertThat(CriticalPointEvaluator.computeHeatTier(0.0, 10.0)).isZero();
		assertThat(CriticalPointEvaluator.computeHeatTier(2.0, 10.0)).isEqualTo(1);
		assertThat(CriticalPointEvaluator.computeHeatTier(5.0, 10.0)).isEqualTo(2);
		assertThat(CriticalPointEvaluator.computeHeatTier(7.5, 10.0)).isEqualTo(3);
		assertThat(CriticalPointEvaluator.computeHeatTier(9.0, 10.0)).isEqualTo(4);

		assertThatExceptionOfType(NullPointerException.class)
			.isThrownBy(() -> CriticalPointEvaluator.get().evaluate(null));
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
