package qesm.project.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import qesm.project.analysis.AttackScenarioAnalyzer;
import qesm.project.analysis.ScenarioAnalysisResult;
import qesm.project.common.Exponential;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.Random;

class ComparisonChartsTabsTest {

	@Test
	void skipsTimeSeriesCurvesForInfiniteHorizonResultsWhileKeepingFiniteCurvesAndBreakdownSummary() {
		Access access = Access.create(UUID.randomUUID(), "Entry", NoneDistribution.get());
		Goal goal = Goal.create(UUID.randomUUID(), "Goal", 10.0, NoneDistribution.get());
		Step step = StepBuilder.create()
			.withUuid(UUID.randomUUID())
			.withName("Exploit")
			.withSuccessProbability(0.7)
			.withFailureDetectedProbability(0.3)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(access)
			.addOutcome(goal)
			.build();
		AttackGraph graph = AttackGraphBuilder.create()
			.withUuid(UUID.randomUUID())
			.withName("G")
			.addVertex(access)
			.addVertex(goal)
			.addStep(step)
			.build();

		AttackScenario finiteScenario = AttackScenarioBuilder.create()
			.withUuid(UUID.randomUUID())
			.withName("Finite")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(10.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(access)
			.addTarget(goal)
			.build();

		AttackScenario infiniteScenario = AttackScenarioBuilder.create()
			.withUuid(UUID.randomUUID())
			.withName("Infinite")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(Double.POSITIVE_INFINITY)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(access)
			.addTarget(goal)
			.build();

		ScenarioAnalysisResult finiteResult = AttackScenarioAnalyzer.get().analyze(finiteScenario, 10.0, 0.5);
		ScenarioAnalysisResult infiniteResult = AttackScenarioAnalyzer.get().analyze(infiniteScenario);

		ComparisonChartsTabs tabs = new ComparisonChartsTabs();

		tabs.displayResults(List.of(infiniteResult, finiteResult));
		assertThat(tabs.getPrimaryChartSeriesCount(0)).isEqualTo(1);
		assertThat(tabs.getDetectionBreakdownSeriesCount()).isEqualTo(3);

		tabs.displayResults(List.of(infiniteResult));
		assertThat(tabs.getPrimaryChartSeriesCount(0)).isZero();
		assertThat(tabs.getDetectionBreakdownSeriesCount()).isZero();
		assertThat(tabs.getDetectionBreakdownSummaryText()).contains("Total P(Det):");
	}
}
