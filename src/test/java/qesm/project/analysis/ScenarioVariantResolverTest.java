package qesm.project.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import qesm.project.analysis.ScenarioVariantResolver.TargetScenarioEntry;
import qesm.project.common.Exponential;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.petrinet.ScenarioPetriNetMapper;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.AttackStrategy;
import qesm.project.scenario.strategy.Greedy;
import qesm.project.scenario.strategy.Random;

class ScenarioVariantResolverTest {

	@Test
	void supportsNonDefaultConstructibleStrategiesAndDeduplicatesEquivalentScenarios() {
		AttackStrategy customStrategy = new AttackStrategy() {
			@Override
			public double weightOf(Step step, AttackScenario scenario) {
				return 2.5;
			}
		};

		Access a1 = Access.create(uuid("a1"), "A1", NoneDistribution.get());
		Goal g1 = Goal.create(uuid("e1"), "G1", 10.0, NoneDistribution.get());
		Step s1 = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST1")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(a1)
			.addOutcome(g1)
			.build();
		AttackGraph graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("G")
			.addVertex(a1)
			.addVertex(g1)
			.addStep(s1)
			.build();

		AttackScenario first = AttackScenarioBuilder.create()
			.withUuid(uuid("11"))
			.withName("First")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(10.0)
			.withStrategy(customStrategy)
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(a1)
			.addTarget(g1)
			.build();

		// Same structural signature as 'first', but using Random
		AttackScenario duplicateSignature = AttackScenarioBuilder.create()
			.withUuid(uuid("12"))
			.withName("Second")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(10.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(a1)
			.addTarget(g1)
			.build();

		ScenarioVariantResolver resolver = new ScenarioVariantResolver();
		resolver.registerStrategies(StrategyOption.loadAvailableStrategies());
		resolver.registerStrategyFromInstance(customStrategy);

		@SuppressWarnings("null")
		List<TargetScenarioEntry> entries = resolver.buildTargetScenarios(
			List.of(first, duplicateSignature),
			List.of(customStrategy.getClass(), Random.class, Greedy.class)
		);

		assertThat(entries).hasSize(3);
		assertThat(entries)
			.<Class<?>>extracting(e -> e.scenario().getStrategy().getClass())
			.containsExactlyInAnyOrder(customStrategy.getClass(), Random.class, Greedy.class);
	}

	@Test
	void cachesMappedPetriNetsAndAnalyzedResultsAcrossRepeatedRequests() {
		Access a1 = Access.create(uuid("a1"), "A1", NoneDistribution.get());
		Goal g1 = Goal.create(uuid("e1"), "G1", 10.0, NoneDistribution.get());
		Step s1 = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST1")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(a1)
			.addOutcome(g1)
			.build();
		AttackGraph graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("G")
			.addVertex(a1)
			.addVertex(g1)
			.addStep(s1)
			.build();
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("11"))
			.withName("Cached")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(10.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(a1)
			.addTarget(g1)
			.build();

		AtomicInteger mapCalls = new AtomicInteger();
		ScenarioPetriNetMapper countingMapper = s -> {
			mapCalls.incrementAndGet();
			return AttackScenarioPetriNetMapper.get().map(s);
		};

		AtomicInteger analyzeCalls = new AtomicInteger();
		ScenarioAnalyzer countingAnalyzer = new AttackScenarioAnalyzer(
			AttackScenarioPetriNetMapper.get(),
			new SirioTransientEngine()
		);
		ScenarioAnalyzer wrappedAnalyzer = new ScenarioAnalyzer() {
			@Override
			public ScenarioAnalysisResult analyze(AttackScenario s) {
				analyzeCalls.incrementAndGet();
				return countingAnalyzer.analyze(s);
			}

			@Override
			public ScenarioAnalysisResult analyze(AttackScenario s, double timeStep) {
				analyzeCalls.incrementAndGet();
				return countingAnalyzer.analyze(s, timeStep);
			}

			@Override
			public ScenarioAnalysisResult analyze(AttackScenario s, double timeBound, double timeStep) {
				analyzeCalls.incrementAndGet();
				return countingAnalyzer.analyze(s, timeBound, timeStep);
			}

			@Override
			public List<ScenarioAnalysisResult> analyzeAll(java.util.Collection<AttackScenario> scenarios, double timeStep) {
				return countingAnalyzer.analyzeAll(scenarios, timeStep);
			}

			@Override
			public List<ScenarioAnalysisResult> analyzeAll(java.util.Collection<AttackScenario> scenarios, double timeBound, double timeStep) {
				return countingAnalyzer.analyzeAll(scenarios, timeBound, timeStep);
			}
		};

		ScenarioVariantResolver resolver = new ScenarioVariantResolver();
		List<TargetScenarioEntry> targets = resolver.buildTargetScenarios(List.of(scenario), List.of(Random.class));

		List<AttackScenarioPetriNet> firstNets = resolver.getOrMapPetriNets(targets, countingMapper);
		List<AttackScenarioPetriNet> secondNets = resolver.getOrMapPetriNets(targets, countingMapper);
		assertThat(firstNets).hasSize(1);
		assertThat(secondNets.get(0)).isSameAs(firstNets.get(0));
		assertThat(mapCalls.get()).isEqualTo(1);

		List<ScenarioAnalysisResult> firstResults = resolver.getOrAnalyzeResults(targets, 1.0, wrappedAnalyzer);
		List<ScenarioAnalysisResult> secondResults = resolver.getOrAnalyzeResults(targets, 1.0, wrappedAnalyzer);
		assertThat(firstResults).hasSize(1);
		assertThat(secondResults.get(0)).isSameAs(firstResults.get(0));
		assertThat(analyzeCalls.get()).isEqualTo(1);

		resolver.clearCaches();
		resolver.getOrAnalyzeResults(targets, 1.0, wrappedAnalyzer);
		assertThat(analyzeCalls.get()).isEqualTo(2);
	}

	@Test
	void throwsWhenSelectedStrategyHasNoRegisteredFactory() {
		Access a1 = Access.create(uuid("a1"), "A1", NoneDistribution.get());
		Goal g1 = Goal.create(uuid("e1"), "G1", 10.0, NoneDistribution.get());
		AttackGraph graph = AttackGraphBuilder.create().addVertex(a1).addVertex(g1).build();
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(10.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addTarget(g1)
			.build();

		ScenarioVariantResolver resolver = new ScenarioVariantResolver();
		assertThatExceptionOfType(IllegalStateException.class)
			.isThrownBy(() -> resolver.buildTargetScenarios(List.of(scenario), List.of(Greedy.class)))
			.withMessageContaining("Greedy");
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
