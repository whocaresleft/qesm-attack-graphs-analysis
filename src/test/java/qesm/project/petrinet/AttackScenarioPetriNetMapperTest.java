package qesm.project.petrinet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIterable;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.oristool.models.gspn.GSPNTransient;
import org.oristool.models.pn.PostUpdater;
import org.oristool.models.pn.Priority;
import org.oristool.models.stpn.trees.StochasticTransitionFeature;
import org.oristool.petrinet.EnablingFunction;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Transition;
import org.oristool.petrinet.TransitionFeature;
import org.oristool.util.Pair;

import qesm.project.common.Exponential;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.graph.vertex.Skill;
import qesm.project.petrinet.exception.InvalidStrategyWeightException;
import qesm.project.petrinet.exception.UnsupportedFailConditionException;
import qesm.project.petrinet.exception.UnsupportedStepDurationException;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.failcondition.FailCondition;
import qesm.project.scenario.failcondition.NeverFail;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.AttackStrategy;
import qesm.project.scenario.strategy.Cautious;
import qesm.project.scenario.strategy.Greedy;
import qesm.project.scenario.strategy.LowHangingFruit;
import qesm.project.scenario.strategy.Random;
import qesm.project.xml.TestResourceHelper;
import qesm.project.xml.graph.AttackGraphXmlLoader;
import qesm.project.xml.graph.AttackGraphXmlMapper;
import qesm.project.xml.scenario.AttackScenarioXmlLoader;
import qesm.project.xml.scenario.AttackScenarioXmlMapper;

public class AttackScenarioPetriNetMapperTest {

	private static final double EPSILON = 1e-6;
	private static final double TIME_BOUND = 100.0;

	private Access accessA1;
	private Access accessA2;
	private Skill skillS1;
	private Knowledge knowledgeK1;
	private Goal goalG1;
	private Goal goalG2;
	private Step stepSt1;
	private Step stepSt2;
	private AttackGraph graph;
	private AttackScenarioPetriNetMapper mapper;

	@BeforeEach
	void setup() {
		mapper = AttackScenarioPetriNetMapper.get();

		accessA1 = Access.create(uuid("a1"), "A1", Exponential.fromRate(0.05));
		accessA2 = Access.create(uuid("a2"), "A2", NoneDistribution.get());
		skillS1 = Skill.create(uuid("c1"), "S1");
		knowledgeK1 = Knowledge.create(uuid("d1"), "K1");
		goalG1 = Goal.create(uuid("e1"), "G1", 10.0, Exponential.fromRate(0.1));
		goalG2 = Goal.create(uuid("e2"), "G2", 5.0, NoneDistribution.get());

		stepSt1 = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST1")
			.withSuccessProbability(0.6)
			.withFailureProbability(0.3)
			.withFailureDetectedProbability(0.1)
			.withDuration(Exponential.fromRate(1.0))
			.withDetectionTime(Exponential.fromRate(0.1))
			.addRequirement(accessA1)
			.addRequirement(skillS1)
			.addRequirement(knowledgeK1)
			.addOutcome(accessA2)
			.addOutcome(goalG1)
			.build();

		stepSt2 = StepBuilder.create()
			.withUuid(uuid("52"))
			.withName("ST2")
			.withSuccessProbability(1.0)
			.withFailureProbability(0.0)
			.withFailureDetectedProbability(0.0)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(accessA1)
			.addOutcome(goalG2)
			.build();

		graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("graph")
			.addVertex(accessA1)
			.addVertex(accessA2)
			.addVertex(skillS1)
			.addVertex(knowledgeK1)
			.addVertex(goalG1)
			.addVertex(goalG2)
			.addStep(stepSt1)
			.addStep(stepSt2)
			.build();
	}

	@Test
	void testMapVerticesToPlacesAndInitialMarking() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());
		Marking initialMarking = petriNet.getInitialMarking();

		assertThatIterable(petriNet.getNet().getPlaceNames())
			.contains("A1", "A2", "S1", "K1", "G1", "G2", "AttackerIdle");
		assertThat(initialMarking.getTokens("AttackerIdle")).isEqualTo(1);
		assertThat(initialMarking.getTokens("A1")).isEqualTo(1);
		assertThat(initialMarking.getTokens("S1")).isEqualTo(1);
		assertThat(initialMarking.getTokens("K1")).isEqualTo(1);
		assertThat(initialMarking.getTokens("A2")).isZero();
		assertThat(initialMarking.getTokens("G1")).isZero();
		assertThat(petriNet.getVertexPlace(goalG1.getUuid()))
			.hasValueSatisfying(place -> assertThat(place.getName()).isEqualTo("G1"));
	}

	@Test
	void testGetInitialMarkingReturnsDefensiveCopy() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());
		Marking copy = petriNet.getInitialMarking();
		copy.setTokens(petriNet.getAttackerIdle(), 0);

		assertThat(petriNet.getInitialMarking().getTokens("AttackerIdle")).isEqualTo(1);
	}

	@Test
	void testMapCreatesDetectionSubnetOnlyForVerticesWithDetectionTime() {
		PetriNet net = mapScenario(new Random(), AnyDetection.get()).getNet();

		assertThatIterable(net.getTransitionNames())
			.contains("A1_detection", "G1_detection")
			.doesNotContain("A2_detection", "G2_detection");
		assertThatIterable(net.getPlaceNames())
			.contains("A1_detected", "G1_detected")
			.doesNotContain("A2_detected", "G2_detected");
		assertThat(isExponential(net.getTransition("A1_detection"), 0.05)).isTrue();
	}

	@Test
	void testMapStepToCompleteSubnet() {
		PetriNet net = mapScenario(new Random(), AnyDetection.get()).getNet();

		assertThatIterable(net.getPlaceNames())
			.contains("ST1_ongoing", "ST1_ended", "ST1_detected", "ST1_detectedAtFailure");
		assertThatIterable(net.getTransitionNames())
			.contains("ST1_start", "ST1_execution", "ST1_detection", "ST1_success", "ST1_failure", "ST1_failureDetected");
		assertThat(isExponential(net.getTransition("ST1_execution"), 1.0)).isTrue();
		assertThat(isExponential(net.getTransition("ST1_detection"), 0.1)).isTrue();
		assertThat(immediateWeight(net, "ST1_success")).isCloseTo(0.6, within(EPSILON));
		assertThat(immediateWeight(net, "ST1_failure")).isCloseTo(0.3, within(EPSILON));
		assertThat(immediateWeight(net, "ST1_failureDetected")).isCloseTo(0.1, within(EPSILON));
	}

	@Test
	void testMapStepWhenDetectionIsNoneAndFailureProbabilitiesAreZero() {
		PetriNet net = mapScenario(new Random(), AnyDetection.get()).getNet();

		assertThatIterable(net.getTransitionNames())
			.contains("ST2_start", "ST2_execution", "ST2_success")
			.doesNotContain("ST2_detection", "ST2_failure", "ST2_failureDetected");
		assertThatIterable(net.getPlaceNames())
			.doesNotContain("ST2_detected", "ST2_detectedAtFailure");
	}

	@Test
	void testMapWhenVertexNamesAreDuplicateOrContainSpacesOrStartWithDigits() {
		Skill duplicateSkill = Skill.create(uuid("c2"), "S1");
		Knowledge spacedKnowledge = Knowledge.create(uuid("d2"), "my knowledge-1");
		Knowledge digitKnowledge = Knowledge.create(uuid("d3"), "1st Secret");
		AttackGraph customGraph = AttackGraphBuilder.create()
			.withUuid(uuid("02"))
			.withName("graph")
			.addVertex(skillS1)
			.addVertex(duplicateSkill)
			.addVertex(spacedKnowledge)
			.addVertex(digitKnowledge)
			.addVertex(goalG1)
			.build();

		AttackScenario scenario = createScenario(customGraph, GoalCombination.ANY, new Random(), NeverFail.get());
		AttackScenarioPetriNet petriNet = mapper.map(scenario);

		assertThatIterable(petriNet.getNet().getPlaceNames())
			.contains("S1", "S1_000000c2", "my_knowledge_1", "n_1st_Secret", "G1", "AttackerIdle");
		assertThat(petriNet.getVertexPlace(skillS1.getUuid()).orElseThrow().getName())
			.isNotEqualTo(petriNet.getVertexPlace(duplicateSkill.getUuid()).orElseThrow().getName());
	}

	@Test
	void testAttackerExecutesOneStepAtATimeUsingAttackerIdlePlace() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());
		PetriNet net = petriNet.getNet();
		Marking marking = petriNet.getInitialMarking();

		assertThat(net.isEnabled(net.getTransition("ST1_start"), marking)).isTrue();
		assertThat(net.isEnabled(net.getTransition("ST2_start"), marking)).isTrue();

		marking.setTokens(petriNet.getAttackerIdle(), 0);
		marking.setTokens(net.getPlace("ST1_ongoing"), 1);

		assertThat(net.isEnabled(net.getTransition("ST1_start"), marking)).isFalse();
		assertThat(net.isEnabled(net.getTransition("ST2_start"), marking)).isFalse();
	}

	@Test
	void testStepStartIsDisabledWhenAllItsOutcomesAreAlreadyMarked() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());
		PetriNet net = petriNet.getNet();
		Marking marking = petriNet.getInitialMarking();

		marking.setTokens(net.getPlace("G1"), 1);
		assertThat(net.isEnabled(net.getTransition("ST1_start"), marking)).isTrue();

		marking.setTokens(net.getPlace("A2"), 1);
		assertThat(net.isEnabled(net.getTransition("ST1_start"), marking)).isFalse();
	}

	@Test
	void testStepStartDoesNotConsumeRequirementPlaces() {
		PetriNet net = mapScenario(new Random(), AnyDetection.get()).getNet();
		Transition startTransition = net.getTransition("ST1_start");

		assertThat(net.getPrecondition(net.getPlace("A1"), startTransition)).isNotNull();
		assertThat(net.getPostcondition(startTransition, net.getPlace("A1"))).isNotNull();
		assertThat(net.getPrecondition(net.getPlace("S1"), startTransition)).isNotNull();
		assertThat(net.getPostcondition(startTransition, net.getPlace("S1"))).isNotNull();
		assertThat(net.getPrecondition(net.getPlace("K1"), startTransition)).isNotNull();
		assertThat(net.getPostcondition(startTransition, net.getPlace("K1"))).isNotNull();
	}

	@Test
	void testStopConditionWhenFailConditionIsAnyDetection() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());

		assertThat(petriNet.getGoalCondition()).isEqualTo("G1>0");
		assertThat(petriNet.getFailCondition()).hasValueSatisfying(condition ->
			assertThat(condition).contains("A1_detected>0", "G1_detected>0", "ST1_detected>0", "ST1_detectedAtFailure>0")
		);
		assertThat(petriNet.getStopCondition()).startsWith("(G1>0) || (");
	}

	@Test
	void testStopConditionWhenFailConditionIsNeverFail() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), NeverFail.get());

		assertThat(petriNet.getFailCondition()).isEmpty();
		assertThat(petriNet.getStopCondition()).isEqualTo("G1>0");
	}

	@Test
	void testStopConditionWhenAnyDetectionHasNoDetectionPlaces() {
		Step stepWithoutDetection = StepBuilder.create()
			.withUuid(uuid("55"))
			.withName("Silent")
			.withSuccessProbability(1.0)
			.withFailureProbability(0.0)
			.withFailureDetectedProbability(0.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(accessA2)
			.addOutcome(goalG2)
			.build();
		AttackGraph silentGraph = AttackGraphBuilder.create()
			.withUuid(uuid("04"))
			.withName("silent")
			.addVertex(accessA2)
			.addVertex(goalG2)
			.addStep(stepWithoutDetection)
			.build();
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("05"))
			.withName("silentScenario")
			.withGraph(silentGraph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(TIME_BOUND)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addTarget(goalG2)
			.addVertexToInitialMarking(accessA2)
			.build();

		AttackScenarioPetriNet petriNet = mapper.map(scenario);

		assertThat(petriNet.getDetectionPlaces()).isEmpty();
		assertThat(petriNet.getFailCondition()).isEmpty();
		assertThat(petriNet.getStopCondition()).isEqualTo("G2>0");
	}

	@Test
	void testGoalConditionWhenGoalsRequiredIsAll() {
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("06"))
			.withName("allGoals")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ALL)
			.withTimeBound(TIME_BOUND)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.addTarget(goalG1)
			.addTarget(goalG2)
			.addVertexToInitialMarking(accessA1)
			.build();

		AttackScenarioPetriNet petriNet = mapper.map(scenario);

		assertThat(petriNet.getGoalCondition()).isEqualTo("G1>0 && G2>0");
	}

	@Test
	void testOutcomesNeverExceedOneTokenDuringTransientAnalysis() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), NeverFail.get());
		Pair<Map<Marking, Integer>, double[][]> result = runTransientAnalysis(petriNet, MarkingCondition.NONE);

		assertThat(result.first().keySet()).allSatisfy(marking -> {
			assertThat(marking.getTokens("A2")).isLessThanOrEqualTo(1);
			assertThat(marking.getTokens("G1")).isLessThanOrEqualTo(1);
			assertThat(marking.getTokens("G2")).isLessThanOrEqualTo(1);
			assertThat(marking.getTokens("AttackerIdle")).isLessThanOrEqualTo(1);
		});
	}

	@Test
	void testTransientAnalysisWithStopConditionComputesGoalAndDetectionProbabilities() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());
		Pair<Map<Marking, Integer>, double[][]> result = runTransientAnalysis(petriNet, petriNet.getStopMarkingCondition());

		double goalProbability = probabilityAtEnd(result, MarkingCondition.fromString(petriNet.getGoalCondition()));
		double failProbability = probabilityAtEnd(result, MarkingCondition.fromString(petriNet.getFailCondition().orElseThrow()));

		assertThat(goalProbability).isGreaterThan(0.0);
		assertThat(failProbability).isGreaterThan(0.0);
		assertThat(goalProbability + failProbability).isLessThanOrEqualTo(1.0 + EPSILON);
	}

	@Test
	void testMapStepWhenSuccessProbabilityIsZeroOmitsSuccessTransition() {
		Step failingStep = StepBuilder.create()
			.withUuid(uuid("56"))
			.withName("ST_zero")
			.withSuccessProbability(0.0)
			.withFailureProbability(0.7)
			.withFailureDetectedProbability(0.3)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(accessA1)
			.addOutcome(goalG1)
			.build();
		AttackGraph customGraph = AttackGraphBuilder.create()
			.withUuid(uuid("07"))
			.withName("failingGraph")
			.addVertex(accessA1)
			.addVertex(goalG1)
			.addStep(failingStep)
			.build();
		AttackScenario scenario = createScenario(customGraph, GoalCombination.ANY, new Random(), NeverFail.get());

		PetriNet net = mapper.map(scenario).getNet();

		assertThatIterable(net.getTransitionNames())
			.contains("ST_zero_start", "ST_zero_execution", "ST_zero_failure", "ST_zero_failureDetected")
			.doesNotContain("ST_zero_success");
	}

	@Test
	void testMapStepWithNoOutcomesOmitsEnablingFunctionAndPostUpdater() {
		Step noOutcomeStep = StepBuilder.create()
			.withUuid(uuid("57"))
			.withName("ST_empty")
			.withSuccessProbability(1.0)
			.withFailureProbability(0.0)
			.withFailureDetectedProbability(0.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(accessA1)
			.build();
		AttackGraph customGraph = AttackGraphBuilder.create()
			.withUuid(uuid("08"))
			.withName("emptyOutcomeGraph")
			.addVertex(accessA1)
			.addVertex(goalG1)
			.addStep(noOutcomeStep)
			.build();
		AttackScenario scenario = createScenario(customGraph, GoalCombination.ANY, new Random(), NeverFail.get());

		PetriNet net = mapper.map(scenario).getNet();

		assertThat(net.getTransition("ST_empty_start").getFeatures())
			.noneMatch(EnablingFunction.class::isInstance);
		assertThat(net.getTransition("ST_empty_success")).isNotNull();
		assertThat(net.getTransition("ST_empty_success").getFeatures())
			.noneMatch(PostUpdater.class::isInstance);
	}

	@Test
	void testMapWhenNamesAreBlankOrCollideWithSameUuidSuffix() {
		Skill blankSkill = Skill.create(UUID.fromString("00000000-0000-0000-0000-0000000000c1"), "   ");
		Skill dup1 = Skill.create(UUID.fromString("00000001-0000-0000-0000-0000000000c2"), "Dup");
		Skill dup2 = Skill.create(UUID.fromString("00000002-0000-0000-0000-0000000000c2"), "Dup");
		Skill dup3 = Skill.create(UUID.fromString("00000003-0000-0000-0000-0000000000c2"), "Dup");
		AttackGraph customGraph = AttackGraphBuilder.create()
			.withUuid(uuid("09"))
			.withName("collisionGraph")
			.addVertex(blankSkill)
			.addVertex(dup1)
			.addVertex(dup2)
			.addVertex(dup3)
			.addVertex(goalG1)
			.build();

		AttackScenario scenario = createScenario(customGraph, GoalCombination.ANY, new Random(), NeverFail.get());
		PetriNet net = mapper.map(scenario).getNet();

		assertThatIterable(net.getPlaceNames())
			.contains("n_", "Dup", "Dup_000000c2", "Dup_000000c2_2");
	}

	@Test
	void testAttackScenarioPetriNetAccessorsAndToString() {
		AttackScenarioPetriNet petriNet = mapScenario(new Random(), AnyDetection.get());

		assertThat(petriNet.getScenario()).isNotNull();
		assertThat(petriNet.getScenario().getGraph()).isSameAs(graph);
		assertThat(petriNet.getVertexPlaces())
			.hasSize(6)
			.containsKey(accessA1.getUuid());
		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> petriNet.getVertexPlaces().clear());
		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> petriNet.getDetectionPlaces().clear());
		assertThat(petriNet.getVertexPlace(uuid("99"))).isEmpty();
		assertThat(petriNet.getStepOngoingPlaces())
			.hasSize(2)
			.containsKeys(stepSt1.getUuid(), stepSt2.getUuid());
		assertThat(petriNet.getStepOngoingPlace(stepSt1.getUuid()))
			.isPresent()
			.get()
			.extracting(p -> p.getName())
			.isEqualTo("ST1_ongoing");
		assertThat(petriNet.getStepOngoingPlace(uuid("99"))).isEmpty();
		assertThat(petriNet.getDetectionPlacesForOwner(accessA1.getUuid()))
			.extracting(p -> p.getName())
			.containsExactly("A1_detected");
		assertThat(petriNet.getDetectionPlacesForOwner(stepSt1.getUuid()))
			.extracting(p -> p.getName())
			.containsExactlyInAnyOrder("ST1_detected", "ST1_detectedAtFailure");
		assertThat(petriNet.getDetectionPlacesForOwner(uuid("99"))).isEmpty();
		assertThat(petriNet.toString())
			.contains("AttackScenarioPetriNet", "AttackerIdle", "ST1_start", petriNet.getStopCondition());
	}

	@Test
	void testMapWhenStrategyIsRandomAssignsEqualWeights() {
		PetriNet net = mapScenario(new Random(), NeverFail.get()).getNet();

		assertThat(immediateWeight(net, "ST1_start")).isEqualTo(immediateWeight(net, "ST2_start"));
	}

	@Test
	void testMapWhenStrategyIsGreedyAssignsHigherWeightToHigherValueGoal() {
		PetriNet net = mapScenario(new Greedy(), NeverFail.get()).getNet();

		assertThat(immediateWeight(net, "ST1_start")).isGreaterThan(immediateWeight(net, "ST2_start"));
	}

	@Test
	void testMapWhenStrategyIsCautiousAssignsHigherWeightToSaferStep() {
		PetriNet net = mapScenario(new Cautious(), NeverFail.get()).getNet();

		assertThat(immediateWeight(net, "ST2_start")).isGreaterThan(immediateWeight(net, "ST1_start"));
	}

	@Test
	void testMapWhenStrategyIsLowHangingFruitAssignsHigherWeightToFasterAndMoreLikelyStep() {
		PetriNet net = mapScenario(new LowHangingFruit(), NeverFail.get()).getNet();

		assertThat(immediateWeight(net, "ST2_start")).isGreaterThan(immediateWeight(net, "ST1_start"));
	}

	@Test
	void testMapWhenCustomPriorityStrategyIsUsedAppliesPriorityToStartTransitions() {
		AttackStrategy priorityStrategy = new AttackStrategy() {
			@Override
			public int priorityOf(Step step, AttackScenario scenario) {
				return step.equals(stepSt2) ? 5 : 1;
			}
		};

		PetriNet net = mapScenario(priorityStrategy, NeverFail.get()).getNet();

		assertThat(priorityValue(net.getTransition("ST2_start"))).isEqualTo(5);
		assertThat(priorityValue(net.getTransition("ST1_start"))).isEqualTo(1);
	}

	@Test
	void testMapWhenStrategyIsGreedyComputesTransitiveGoalValueAndDeadEndWeight() {
		Step hop1 = StepBuilder.create()
			.withUuid(uuid("61"))
			.withName("hop1")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(accessA1)
			.addOutcome(accessA2)
			.build();
		Step hop2 = StepBuilder.create()
			.withUuid(uuid("62"))
			.withName("hop2")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(skillS1)
			.addRequirement(accessA2)
			.addOutcome(goalG1)
			.build();
		Access deadEndAccess = Access.create(uuid("a3"), "A3", NoneDistribution.get());
		Step deadEnd = StepBuilder.create()
			.withUuid(uuid("63"))
			.withName("deadEnd")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(accessA1)
			.addOutcome(deadEndAccess)
			.build();
		AttackGraph chainGraph = AttackGraphBuilder.create()
			.withUuid(uuid("10"))
			.withName("chainGraph")
			.addVertex(accessA1)
			.addVertex(accessA2)
			.addVertex(deadEndAccess)
			.addVertex(skillS1)
			.addVertex(goalG1)
			.addStep(hop1)
			.addStep(hop2)
			.addStep(deadEnd)
			.build();
		AttackScenario scenario = createScenario(chainGraph, GoalCombination.ANY, new Greedy(), NeverFail.get());

		PetriNet net = mapper.map(scenario).getNet();

		assertThat(immediateWeight(net, "hop1_start")).isCloseTo(11.0, within(EPSILON));
		assertThat(immediateWeight(net, "hop2_start")).isCloseTo(11.0, within(EPSILON));
		assertThat(immediateWeight(net, "deadEnd_start")).isCloseTo(AttackStrategy.DEFAULT_WEIGHT, within(EPSILON));
	}

	@Test
	void testLowHangingFruitClampsToMinWeightWhenSuccessIsZeroOrDurationIsInfinite() {
		LowHangingFruit strategy = new LowHangingFruit();
		AttackScenario scenario = createScenario(graph, GoalCombination.ANY, strategy, NeverFail.get());
		Step zeroSuccessStep = StepBuilder.create()
			.withUuid(uuid("64"))
			.withName("zeroSuccess")
			.withSuccessProbability(0.0)
			.withFailureProbability(1.0)
			.withDuration(Exponential.fromRate(2.0))
			.build();
		Step infiniteDurationStep = StepBuilder.create()
			.withUuid(uuid("65"))
			.withName("infDuration")
			.withSuccessProbability(1.0)
			.withDuration(NoneDistribution.get())
			.build();

		assertThat(strategy.weightOf(zeroSuccessStep, scenario)).isEqualTo(AttackStrategy.MIN_WEIGHT);
		assertThat(strategy.weightOf(infiniteDurationStep, scenario)).isEqualTo(AttackStrategy.MIN_WEIGHT);
	}

	@Test
	void testCautiousClampsToMinWeightWhenDetectionRiskIsOneAndHandlesNonExponentialDuration() {
		Cautious strategy = new Cautious();
		AttackScenario scenario = createScenario(graph, GoalCombination.ANY, strategy, NeverFail.get());
		Step alwaysDetectedStep = StepBuilder.create()
			.withUuid(uuid("66"))
			.withName("alwaysDetected")
			.withSuccessProbability(0.0)
			.withFailureDetectedProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.build();
		Step nonExpDurationStep = StepBuilder.create()
			.withUuid(uuid("67"))
			.withName("nonExpDuration")
			.withSuccessProbability(1.0)
			.withDuration(NoneDistribution.get())
			.withDetectionTime(Exponential.fromRate(0.5))
			.build();

		assertThat(strategy.weightOf(alwaysDetectedStep, scenario)).isEqualTo(AttackStrategy.MIN_WEIGHT);
		assertThat(strategy.weightOf(nonExpDurationStep, scenario)).isEqualTo(1.0);
	}

	@Test
	void testMapWhenStrategyReturnsNonPositiveOrNonFiniteWeightThrowsException() {
		for (double invalidWeight : new double[] { 0.0, -0.5, Double.NaN, Double.POSITIVE_INFINITY }) {
			AttackStrategy invalidStrategy = new AttackStrategy() {
				@Override
				public double weightOf(Step step, AttackScenario scenario) {
					return invalidWeight;
				}
			};

			assertThatExceptionOfType(InvalidStrategyWeightException.class)
				.isThrownBy(() -> mapScenario(invalidStrategy, NeverFail.get()))
				.satisfies(ex -> {
					assertThat(ex.getStrategy()).isSameAs(invalidStrategy);
					assertThat(ex.getStep()).isNotNull();
					if (Double.isNaN(invalidWeight)) {
						assertThat(ex.getWeight()).isNaN();
					} else {
						assertThat(ex.getWeight()).isEqualTo(invalidWeight);
					}
				});
		}
	}

	@Test
	void testMapWhenStepDurationIsNotExponentialThrowsException() {
		Step stepWithNoDuration = StepBuilder.create()
			.withUuid(uuid("53"))
			.withName("ST3")
			.withSuccessProbability(1.0)
			.withFailureProbability(0.0)
			.withFailureDetectedProbability(0.0)
			.withDuration(NoneDistribution.get())
			.addRequirement(accessA1)
			.addOutcome(goalG1)
			.build();
		AttackGraph graphWithUnsupportedStep = AttackGraphBuilder.create()
			.withUuid(uuid("03"))
			.withName("graph")
			.addVertex(accessA1)
			.addVertex(goalG1)
			.addStep(stepWithNoDuration)
			.build();
		AttackScenario scenario = createScenario(graphWithUnsupportedStep, GoalCombination.ANY, new Random(), NeverFail.get());

		assertThatExceptionOfType(UnsupportedStepDurationException.class)
			.isThrownBy(() -> mapper.map(scenario))
			.satisfies(ex -> assertThat(ex.getStep()).isEqualTo(stepWithNoDuration));
	}

	@Test
	void testMapWhenFailConditionIsUnsupportedThrowsException() {
		FailCondition unsupportedFailCondition = new FailCondition() {};
		AttackScenario scenario = createScenario(graph, GoalCombination.ANY, new Random(), unsupportedFailCondition);

		assertThatExceptionOfType(UnsupportedFailConditionException.class)
			.isThrownBy(() -> mapper.map(scenario))
			.satisfies(ex -> assertThat(ex.getFailCondition()).isSameAs(unsupportedFailCondition));
	}

	@Test
	void testMapFromXmlMinimalScenario() {
		AttackScenario scenario = loadXmlScenario("sampleGraph.xml", "01-valid-minimal.xml");

		AttackScenarioPetriNet petriNet = mapper.map(scenario);
		PetriNet net = petriNet.getNet();

		assertThatIterable(net.getPlaceNames())
			.contains("A1", "A2", "S1", "K1", "G1", "G2", "AttackerIdle", "ST1_ongoing", "ST1_ended");
		assertThat(petriNet.getInitialMarking().getTokens("AttackerIdle")).isEqualTo(1);
		assertThat(petriNet.getInitialMarking().getTokens("A1")).isZero();
		assertThat(petriNet.getGoalCondition()).isEqualTo("G1>0");
		assertThat(petriNet.getFailCondition()).isEmpty();
		assertThat(immediateWeight(net, "ST1_start")).isCloseTo(11.5, within(EPSILON));
	}

	@Test
	void testMapFromXmlFullScenario() {
		AttackScenario scenario = loadXmlScenario("sampleGraph.xml", "02-valid-full.xml");

		AttackScenarioPetriNet petriNet = mapper.map(scenario);
		PetriNet net = petriNet.getNet();

		assertThat(petriNet.getInitialMarking().getTokens("AttackerIdle")).isEqualTo(1);
		assertThat(petriNet.getInitialMarking().getTokens("A1")).isEqualTo(1);
		assertThat(petriNet.getInitialMarking().getTokens("S1")).isZero();
		assertThat(petriNet.getGoalCondition()).isEqualTo("G1>0 && G2>0");
		assertThat(petriNet.getFailCondition()).hasValueSatisfying(condition ->
			assertThat(condition).contains(
				"A1_detected>0", "A2_detected>0", "G1_detected>0", "G2_detected>0",
				"ST1_detected>0", "ST1_detectedAtFailure>0"
			)
		);
		assertThat(immediateWeight(net, "ST1_start")).isCloseTo(9.0 / 11.0, within(EPSILON));
	}

	@Test
	void testStructuralDescriptorsAndDetectionCauses() {
		AttackScenario scenario = loadXmlScenario("sampleGraph.xml", "02-valid-full.xml");
		AttackScenarioPetriNet petriNet = mapper.map(scenario);
		PetriNet net = petriNet.getNet();

		assertThat(petriNet.getDetectionCause(net.getPlace("A1_detected"))).contains(DetectionCause.VERTEX_SENSOR);
		assertThat(petriNet.getDetectionCause(net.getPlace("G1_detected"))).contains(DetectionCause.VERTEX_SENSOR);
		assertThat(petriNet.getDetectionCause(net.getPlace("ST1_detected"))).contains(DetectionCause.STEP_ONGOING);
		assertThat(petriNet.getDetectionCause(net.getPlace("ST1_detectedAtFailure"))).contains(DetectionCause.STEP_FAILURE);
		assertThat(petriNet.getDetectionCause(net.getPlace("A1"))).isEmpty();
		assertThat(petriNet.getDetectionCauses()).hasSize(petriNet.getDetectionPlaces().size());

		assertThat(petriNet.getVertexDetectionSubNets()).hasSize(4);
		VertexDetectionSubNet a1SubNet = petriNet.getVertexDetectionSubNets().get(net.getPlace("A1"));
		assertThat(a1SubNet).isNotNull();
		assertThat(a1SubNet.detectedPlace()).isEqualTo(net.getPlace("A1_detected"));
		assertThat(a1SubNet.detectionTransition()).isEqualTo(net.getTransition("A1_detection"));

		assertThat(petriNet.getStepSubNets()).hasSize(1);
		StepSubNet stepSubNet = petriNet.getStepSubNets().get(0);
		assertThat(stepSubNet.name()).isEqualTo("ST1");
		assertThat(stepSubNet.start()).isEqualTo(net.getTransition("ST1_start"));
		assertThat(stepSubNet.execution()).isEqualTo(net.getTransition("ST1_execution"));
		assertThat(stepSubNet.detection()).isEqualTo(net.getTransition("ST1_detection"));
		assertThat(stepSubNet.ongoing()).isEqualTo(net.getPlace("ST1_ongoing"));
		assertThat(stepSubNet.ended()).isEqualTo(net.getPlace("ST1_ended"));
		assertThat(stepSubNet.detectedPlace()).isEqualTo(net.getPlace("ST1_detected"));
		assertThat(stepSubNet.detectedAtFailurePlace()).isEqualTo(net.getPlace("ST1_detectedAtFailure"));
	}

	private AttackScenarioPetriNet mapScenario(AttackStrategy strategy, FailCondition failCondition) {
		return mapper.map(createScenario(graph, GoalCombination.ANY, strategy, failCondition));
	}

	private AttackScenario createScenario(
		AttackGraph attackGraph,
		GoalCombination goalCombination,
		AttackStrategy strategy,
		FailCondition failCondition
	) {
		AttackScenarioBuilder builder = AttackScenarioBuilder.create()
			.withUuid(uuid("02"))
			.withName("scenario")
			.withGraph(attackGraph)
			.withGoalCombination(goalCombination)
			.withTimeBound(TIME_BOUND)
			.withStrategy(strategy)
			.withFailCondition(failCondition)
			.addTarget(goalG1);
		for (var vertex : attackGraph.getVertices()) {
			if (vertex.equals(accessA1) || vertex.equals(skillS1) || vertex.equals(knowledgeK1)) {
				builder.addVertexToInitialMarking(vertex);
			}
		}
		return builder.build();
	}

	private static AttackScenario loadXmlScenario(String graphFile, String scenarioFile) {
		Path graphPath = TestResourceHelper.resource("/xml/scenario/map/", graphFile);
		Path scenarioPath = TestResourceHelper.resource("/xml/scenario/map/", scenarioFile);
		AttackGraph loadedGraph = AttackGraphXmlMapper.get().toAttackGraph(AttackGraphXmlLoader.get().load(graphPath));
		return AttackScenarioXmlMapper.get().toAttackScenario(
			AttackScenarioXmlLoader.get().load(scenarioPath),
			loadedGraph
		);
	}

	private static Pair<Map<Marking, Integer>, double[][]> runTransientAnalysis(
		AttackScenarioPetriNet petriNet,
		MarkingCondition stopCondition
	) {
		return GSPNTransient.builder()
			.timePoints(0.0, TIME_BOUND, TIME_BOUND / 10.0)
			.stopOn(stopCondition)
			.build()
			.compute(petriNet.getNet(), petriNet.getInitialMarking());
	}

	private static double probabilityAtEnd(Pair<Map<Marking, Integer>, double[][]> result, MarkingCondition condition) {
		double[][] probabilities = result.first().isEmpty() ? new double[0][0] : result.second();
		int lastIndex = probabilities.length - 1;
		double sum = 0.0;
		for (var entry : result.first().entrySet()) {
			if (condition.evaluate(entry.getKey())) {
				sum += probabilities[lastIndex][entry.getValue()];
			}
		}
		return sum;
	}

	private static double immediateWeight(PetriNet net, String transitionName) {
		StochasticTransitionFeature feature = stochasticFeatureOf(net.getTransition(transitionName));
		assertThat(feature.isIMM()).isTrue();
		return feature.weight().evaluate(new Marking());
	}

	private static boolean isExponential(Transition transition, double rate) {
		StochasticTransitionFeature feature = stochasticFeatureOf(transition);
		StochasticTransitionFeature expected = StochasticTransitionFeature.newExponentialInstance(BigDecimal.valueOf(rate));
		return feature.isEXP() && feature.density().toString().equals(expected.density().toString());
	}

	private static StochasticTransitionFeature stochasticFeatureOf(Transition transition) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof StochasticTransitionFeature stf) {
				return stf;
			}
		}
		throw new AssertionError("Missing StochasticTransitionFeature on " + transition.getName());
	}

	private static int priorityValue(Transition transition) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof Priority priority) {
				return priority.value();
			}
		}
		throw new AssertionError("Missing Priority on " + transition.getName());
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
