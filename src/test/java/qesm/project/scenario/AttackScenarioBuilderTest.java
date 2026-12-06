package qesm.project.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import qesm.project.common.Exponential;
import qesm.project.common.NoneDistribution;
import qesm.project.common.exception.InvalidDistributionRateException;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.graph.vertex.Skill;
import qesm.project.scenario.exception.TargetNotGoalException;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.failcondition.NeverFail;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.Cautious;
import qesm.project.scenario.strategy.Greedy;
import qesm.project.scenario.strategy.LowHangingFruit;
import qesm.project.scenario.strategy.Random;

class AttackScenarioBuilderTest {

	@Test
	void defaultsGoalCombinationToAnyWhenOmitted() {
		Goal goal = Goal.create(UUID.randomUUID(), "G1", 10.0, NoneDistribution.get());
		AttackGraph graph = AttackGraphBuilder.create().addVertex(goal).build();

		AttackScenario scenario = AttackScenarioBuilder.create()
			.withGraph(graph)
			.addTarget(goal)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.withTimeBound(Double.POSITIVE_INFINITY)
			.build();

		assertThat(scenario.getGoalsRequired()).isEqualTo(GoalCombination.ANY);
		assertThat(scenario.getTimeBound()).isEqualTo(Double.POSITIVE_INFINITY);
	}

	@Test
	void throwsTargetNotGoalExceptionWhenTargetUuidResolvesToNonGoalVertex() {
		UUID sharedId = UUID.randomUUID();
		Access accessInGraph = Access.create(sharedId, "A1", NoneDistribution.get());
		Goal fakeGoal = Goal.create(sharedId, "G1", 10.0, NoneDistribution.get());
		AttackGraph graph = AttackGraphBuilder.create().addVertex(accessInGraph).build();

		AttackScenarioBuilder builder = AttackScenarioBuilder.create()
			.withGraph(graph)
			.addTarget(fakeGoal)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.withTimeBound(10.0);

		assertThatExceptionOfType(TargetNotGoalException.class)
			.isThrownBy(builder::build)
			.withMessage("Vertex is not a goal in the graph");
	}

	@Test
	void builtDomainObjectsRemainImmutableAfterFurtherBuilderMutations() {
		Access a1 = Access.create(UUID.randomUUID(), "A1", NoneDistribution.get());
		Access a2 = Access.create(UUID.randomUUID(), "A2", NoneDistribution.get());
		Goal g1 = Goal.create(UUID.randomUUID(), "G1", 10.0, NoneDistribution.get());
		Goal g2 = Goal.create(UUID.randomUUID(), "G2", 20.0, NoneDistribution.get());

		StepBuilder stepBuilder = StepBuilder.create()
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(a1)
			.addOutcome(g1);
		Step step = stepBuilder.build();
		stepBuilder.addRequirement(a2).addOutcome(g2);
		assertThat(step.getRequires()).containsExactly(a1);
		assertThat(step.getProduces()).containsExactly(g1);

		AttackGraphBuilder graphBuilder = AttackGraphBuilder.create()
			.addVertex(a1)
			.addVertex(g1)
			.addStep(step);
		AttackGraph graph = graphBuilder.build();
		graphBuilder.addVertex(a2).addVertex(g2);
		assertThat(graph.getVertices()).containsExactlyInAnyOrder(a1, g1);

		AttackScenarioBuilder scenarioBuilder = AttackScenarioBuilder.create()
			.withGraph(graph)
			.addVertexToInitialMarking(a1)
			.addTarget(g1)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.withTimeBound(10.0);
		AttackScenario scenario = scenarioBuilder.build();
		scenarioBuilder.addVertexToInitialMarking(g1).addTarget(g2);
		assertThat(scenario.getInitialMarking()).containsExactly(a1);
		assertThat(scenario.getTargets()).containsExactly(g1);
	}

	@Test
	void exponentialRejectsNaNRate() {
		assertThatExceptionOfType(InvalidDistributionRateException.class)
			.isThrownBy(() -> Exponential.fromRate(Double.NaN));
	}

	@Test
	void scenariosWithDistinctStrategyInstancesAreEqualAndDomainToStringsIncludeIdentifiers() {
		UUID accessId = UUID.randomUUID();
		UUID goalId = UUID.randomUUID();
		UUID knowledgeId = UUID.randomUUID();
		UUID skillId = UUID.randomUUID();
		UUID scenarioId = UUID.randomUUID();

		Access access = Access.create(accessId, "Foothold", NoneDistribution.get());
		Goal goal = Goal.create(goalId, "CrownJewel", 50.0, NoneDistribution.get());
		Knowledge knowledge = Knowledge.create(knowledgeId, "Creds");
		Skill skill = Skill.create(skillId, "Exploit");

		Step stepA = StepBuilder.create()
			.withUuid(UUID.nameUUIDFromBytes("step".getBytes()))
			.withName("Move")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(access)
			.addOutcome(goal)
			.build();
		Step stepB = StepBuilder.create()
			.withUuid(UUID.nameUUIDFromBytes("step".getBytes()))
			.withName("Move")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(access)
			.addRequirement(knowledge)
			.addOutcome(goal)
			.build();
		assertThat(stepA).isNotEqualTo(stepB);
		assertThat(stepA.hashCode()).isNotEqualTo(stepB.hashCode());

		AttackGraph graph = AttackGraphBuilder.create()
			.withUuid(UUID.randomUUID())
			.withName("G")
			.addVertex(access)
			.addVertex(goal)
			.addStep(stepA)
			.build();

		AttackScenario s1 = AttackScenarioBuilder.create()
			.withUuid(scenarioId)
			.withName("S")
			.withGraph(graph)
			.withTimeBound(15.0)
			.withStrategy(new Greedy())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(access)
			.addTarget(goal)
			.build();
		AttackScenario s2 = AttackScenarioBuilder.create()
			.withUuid(scenarioId)
			.withName("S")
			.withGraph(graph)
			.withTimeBound(15.0)
			.withStrategy(new Greedy())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(access)
			.addTarget(goal)
			.build();

		assertThat(s1).isEqualTo(s2).hasSameHashCodeAs(s2);
		assertThat(new Random()).isEqualTo(new Random()).hasSameHashCodeAs(new Random());
		assertThat(new Cautious()).isEqualTo(new Cautious()).hasSameHashCodeAs(new Cautious());
		assertThat(new LowHangingFruit()).isEqualTo(new LowHangingFruit()).hasSameHashCodeAs(new LowHangingFruit());
		assertThat(access.toString()).contains(accessId.toString(), "Foothold");
		assertThat(goal.toString()).contains(goalId.toString(), "CrownJewel", "50.0");
		assertThat(knowledge.toString()).contains(knowledgeId.toString(), "Creds");
		assertThat(skill.toString()).contains(skillId.toString(), "Exploit");
	}
}
