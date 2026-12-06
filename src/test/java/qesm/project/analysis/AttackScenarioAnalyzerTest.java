package qesm.project.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import qesm.project.common.Exponential;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Skill;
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
import qesm.project.xml.ScenarioDirectoryLoader;

public class AttackScenarioAnalyzerTest {

	private static final double EPSILON = 1e-6;

	private Access accessA1;
	private Goal goalG1;
	private Goal goalG2;
	private AttackGraph graph;
	private AttackScenarioAnalyzer analyzer;

	@BeforeEach
	public void setup() {
		this.analyzer = AttackScenarioAnalyzer.get();

		this.accessA1 = Access.create(uuid("a1"), "A1", Exponential.fromRate(0.05));
		this.goalG1 = Goal.create(uuid("e1"), "G1", 20.0, NoneDistribution.get());
		this.goalG2 = Goal.create(uuid("e2"), "G2", 5.0, NoneDistribution.get());

		Step riskyHighValueStep = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST_risky")
			.withSuccessProbability(0.7)
			.withFailureProbability(0.1)
			.withFailureDetectedProbability(0.2)
			.withDuration(Exponential.fromRate(0.5))
			.withDetectionTime(Exponential.fromRate(0.4))
			.addRequirement(this.accessA1)
			.addOutcome(this.goalG1)
			.build();

		Step safeFastStep = StepBuilder.create()
			.withUuid(uuid("52"))
			.withName("ST_safe")
			.withSuccessProbability(0.95)
			.withFailureProbability(0.05)
			.withFailureDetectedProbability(0.0)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(this.accessA1)
			.addOutcome(this.goalG2)
			.build();

		this.graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("comparison-graph")
			.addVertex(this.accessA1)
			.addVertex(this.goalG1)
			.addVertex(this.goalG2)
			.addStep(riskyHighValueStep)
			.addStep(safeFastStep)
			.build();
	}

	@Test
	public void testAnalyzeComputesTimePointsAndFourMetricCurves() {
		AttackScenario scenario = buildScenario("GreedyScenario", new Greedy(), AnyDetection.get(), 10.0, this.accessA1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 10.0, 2.0);

		assertThat(result.getScenario()).isSameAs(scenario);
		assertThat(result.getStrategyName()).isEqualTo("Greedy");
		assertThat(result.getTimeBound()).isEqualTo(10.0);
		assertThat(result.getTimeStep()).isEqualTo(2.0);
		assertThat(result.getTimePoints()).containsExactly(0.0, 2.0, 4.0, 6.0, 8.0, 10.0);
		assertThat(result.getGoalProbabilityCurve()).hasSize(6);
		assertThat(result.getDetectedProbabilityCurve()).hasSize(6);
		assertThat(result.getInProgressProbabilityCurve()).hasSize(6);
		assertThat(result.getExpectedValueCurve()).hasSize(6);
		assertThat(result.getReachableMarkingsCount()).isGreaterThan(1);

		assertThat(result.getGoalProbabilityCurve()[0]).isZero();
		assertThat(result.getInProgressProbabilityCurve()[0]).isCloseTo(1.0, within(EPSILON));
		assertThat(result.getFinalGoalProbability()).isGreaterThan(0.0);
		assertThat(result.getFinalGoalProbability()).isLessThanOrEqualTo(1.0);
		assertThat(result.getFinalDetectedProbability()).isGreaterThan(0.0);
		assertThat(result.getFinalDetectedProbability()).isLessThanOrEqualTo(1.0);
		assertThat(result.getFinalExpectedValue()).isGreaterThan(0.0);
	}

	@Test
	public void testAnalyzeProbabilitiesSumToOneAtEveryTimePoint() {
		AttackScenario scenario = buildScenario("RandomScenario", new Random(), AnyDetection.get(), 10.0, this.accessA1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 10.0, 1.0);

		double[] goalCurve = result.getGoalProbabilityCurve();
		double[] detectedCurve = result.getDetectedProbabilityCurve();
		double[] inProgressCurve = result.getInProgressProbabilityCurve();

		for (int i = 0; i < result.getTimePoints().length; i++) {
			assertThat(goalCurve[i]).isBetween(0.0, 1.0 + EPSILON);
			assertThat(detectedCurve[i]).isBetween(0.0, 1.0 + EPSILON);
			assertThat(inProgressCurve[i]).isBetween(0.0, 1.0 + EPSILON);
			assertThat(goalCurve[i] + detectedCurve[i] + inProgressCurve[i]).isCloseTo(1.0, within(EPSILON));
		}
	}

	@Test
	public void testAnalyzeWithDefaultTimeBoundAndTimeStep() {
		AttackScenario scenario = buildScenario("DefaultBounds", new Random(), AnyDetection.get(), 4.0, this.accessA1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario);

		assertThat(result.getTimeBound()).isEqualTo(4.0);
		assertThat(result.getTimeStep()).isEqualTo(AttackScenarioAnalyzer.DEFAULT_TIME_STEP);
		assertThat(result.getTimePoints()).hasSize(9);
		assertThat(result.getTimePoints()[8]).isCloseTo(4.0, within(EPSILON));
	}

	@Test
	public void testAnalyzeWhenFailConditionIsNeverFailProducesZeroDetectionProbability() {
		AttackScenario scenario = buildScenario("NeverFailScenario", new Cautious(), NeverFail.get(), 12.0, this.accessA1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 12.0, 2.0);

		for (double p : result.getDetectedProbabilityCurve()) {
			assertThat(p).isZero();
		}
		assertThat(result.getFinalGoalProbability()).isGreaterThan(0.9);
	}

	@Test
	public void testAnalyzeWhenGoalIsInitiallyMarkedStartsWithGoalProbabilityOneAndFullExpectedValue() {
		AttackScenario scenario = buildScenario("AlreadyAtGoal", new Random(), AnyDetection.get(), 5.0, this.goalG1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 5.0, 2.5);

		assertThat(result.getTimePoints()).containsExactly(0.0, 2.5, 5.0);
		assertThat(result.getGoalProbabilityCurve()[0]).isCloseTo(1.0, within(EPSILON));
		assertThat(result.getFinalGoalProbability()).isCloseTo(1.0, within(EPSILON));
		assertThat(result.getExpectedValueCurve()[0]).isCloseTo(20.0, within(EPSILON));
		assertThat(result.getFinalExpectedValue()).isCloseTo(20.0, within(EPSILON));
		assertThat(result.getFinalInProgressProbability()).isZero();
		assertThat(result.getMeanAttackDuration()).isZero();
	}

	@Test
	public void testAnalyzeAllComparesMultipleStrategiesOnSameGraph() {
		AttackScenario cautious = buildScenario("Cautious", new Cautious(), AnyDetection.get(), 15.0, this.accessA1);
		AttackScenario greedy = buildScenario("Greedy", new Greedy(), AnyDetection.get(), 15.0, this.accessA1);

		List<ScenarioAnalysisResult> results = this.analyzer.analyzeAll(List.of(cautious, greedy), 15.0, 1.5);

		assertThat(results).hasSize(2);
		ScenarioAnalysisResult cautiousResult = results.get(0);
		ScenarioAnalysisResult greedyResult = results.get(1);

		assertThat(cautiousResult.getFinalGoalProbability()).isGreaterThan(greedyResult.getFinalGoalProbability());
		assertThat(cautiousResult.getFinalDetectedProbability()).isLessThan(greedyResult.getFinalDetectedProbability());
	}

	@Test
	public void testAnalyzeAndAnalyzeAllUseEachScenariosOwnTimeBound() {
		AttackScenario shortScenario = buildScenario("ShortHorizon", new Random(), AnyDetection.get(), 6.0, this.accessA1);
		AttackScenario longScenario = buildScenario("LongHorizon", new Greedy(), AnyDetection.get(), 15.0, this.accessA1);

		ScenarioAnalysisResult singleResult = this.analyzer.analyze(shortScenario, 1.5);
		assertThat(singleResult.getTimeBound()).isEqualTo(6.0);
		assertThat(singleResult.getTimeStep()).isEqualTo(1.5);
		assertThat(singleResult.getTimePoints()).containsExactly(0.0, 1.5, 3.0, 4.5, 6.0);

		List<ScenarioAnalysisResult> mixedResults = this.analyzer.analyzeAll(List.of(shortScenario, longScenario), 1.5);
		assertThat(mixedResults).hasSize(2);
		ScenarioAnalysisResult shortResult = mixedResults.get(0);
		ScenarioAnalysisResult longResult = mixedResults.get(1);
		assertThat(shortResult.getTimeBound()).isEqualTo(6.0);
		assertThat(shortResult.getTimePoints()[shortResult.getTimePoints().length - 1]).isCloseTo(6.0, within(EPSILON));
		assertThat(longResult.getTimeBound()).isEqualTo(15.0);
		assertThat(longResult.getTimePoints()[longResult.getTimePoints().length - 1]).isCloseTo(15.0, within(EPSILON));
	}

	@Test
	public void testAnalyzeShippedScadaAdversaryOrganizationsReflectsInsiderAdvantage() {
		List<AttackScenario> scenarios = ScenarioDirectoryLoader.get().loadScenarios(Path.of("src/main/resources/examples"));
		AttackScenario scadaInsider = scenarios.get(0);
		AttackScenario scadaNationState = scenarios.get(1);
		AttackScenario scadaAdmin = scenarios.get(2);

		ScenarioAnalysisResult nationStateResult = this.analyzer.analyze(scadaNationState, 30.0, 0.5);
		ScenarioAnalysisResult adminResult = this.analyzer.analyze(scadaAdmin, 30.0, 0.5);

		assertThat(adminResult.getFinalGoalProbability()).isGreaterThan(nationStateResult.getFinalGoalProbability());
		assertThat(adminResult.getFinalDetectedProbability()).isLessThan(nationStateResult.getFinalDetectedProbability());
		assertThat(adminResult.getMeanAttackDuration()).isLessThan(nationStateResult.getMeanAttackDuration());

		List<ScenarioAnalysisResult> insiderResults = analyzeAcrossAllStrategies(scadaInsider);
		ScenarioAnalysisResult randomResult = resultForStrategy(insiderResults, "Random");
		ScenarioAnalysisResult greedyResult = resultForStrategy(insiderResults, "Greedy");
		ScenarioAnalysisResult cautiousResult = resultForStrategy(insiderResults, "Cautious");
		assertThat(cautiousResult.getFinalGoalProbability()).isGreaterThan(randomResult.getFinalGoalProbability());
		assertThat(cautiousResult.getFinalGoalProbability()).isGreaterThan(greedyResult.getFinalGoalProbability());
	}

	@Test
	public void testAnalyzeShippedStrategyShowcaseScenariosDemonstrateEachWinningStrategy() {
		List<AttackScenario> scenarios = ScenarioDirectoryLoader.get().loadScenarios(Path.of("src/main/resources/examples"));

		// Cloud Production - EDR Stealth Breach: Cautious wins
		List<ScenarioAnalysisResult> cloudResults = analyzeAcrossAllStrategies(scenarios.get(3));
		ScenarioAnalysisResult cloudCautious = resultForStrategy(cloudResults, "Cautious");
		for (ScenarioAnalysisResult other : cloudResults) {
			if (!other.getStrategyName().equals("Cautious")) {
				assertThat(cloudCautious.getFinalGoalProbability()).isGreaterThan(other.getFinalGoalProbability());
				assertThat(cloudCautious.getFinalExpectedValue()).isGreaterThan(other.getFinalExpectedValue());
			}
		}

		// Enterprise Network - Crown Jewels Heist: Greedy wins
		List<ScenarioAnalysisResult> enterpriseResults = analyzeAcrossAllStrategies(scenarios.get(4));
		ScenarioAnalysisResult enterpriseGreedy = resultForStrategy(enterpriseResults, "Greedy");
		ScenarioAnalysisResult enterpriseRandom = resultForStrategy(enterpriseResults, "Random");
		ScenarioAnalysisResult enterpriseCautious = resultForStrategy(enterpriseResults, "Cautious");
		for (ScenarioAnalysisResult other : enterpriseResults) {
			if (!other.getStrategyName().equals("Greedy")) {
				assertThat(enterpriseGreedy.getFinalGoalProbability()).isGreaterThan(other.getFinalGoalProbability());
				assertThat(enterpriseGreedy.getFinalExpectedValue()).isGreaterThan(other.getFinalExpectedValue());
			}
		}
		assertThat(enterpriseGreedy.getMeanAttackDuration()).isLessThan(enterpriseRandom.getMeanAttackDuration());
		assertThat(enterpriseGreedy.getMeanAttackDuration()).isLessThan(enterpriseCautious.getMeanAttackDuration());

		// Web DMZ - Incident Containment Race: LowHangingFruit wins
		List<ScenarioAnalysisResult> webResults = analyzeAcrossAllStrategies(scenarios.get(5));
		ScenarioAnalysisResult webLhf = resultForStrategy(webResults, "LowHangingFruit");
		for (ScenarioAnalysisResult other : webResults) {
			if (!other.getStrategyName().equals("LowHangingFruit")) {
				assertThat(webLhf.getFinalGoalProbability()).isGreaterThan(other.getFinalGoalProbability());
				assertThat(webLhf.getFinalExpectedValue()).isGreaterThan(other.getFinalExpectedValue());
				assertThat(webLhf.getMeanAttackDuration()).isLessThan(other.getMeanAttackDuration());
			}
		}
	}

	private List<ScenarioAnalysisResult> analyzeAcrossAllStrategies(AttackScenario baseScenario) {
		List<AttackScenario> variants = List.of(
			AttackScenarioBuilder.clone(baseScenario).withStrategy(new Random()).build(),
			AttackScenarioBuilder.clone(baseScenario).withStrategy(new Greedy()).build(),
			AttackScenarioBuilder.clone(baseScenario).withStrategy(new Cautious()).build(),
			AttackScenarioBuilder.clone(baseScenario).withStrategy(new LowHangingFruit()).build()
		);
		return this.analyzer.analyzeAll(variants, baseScenario.getTimeBound(), 0.5);
	}

	private static ScenarioAnalysisResult resultForStrategy(List<ScenarioAnalysisResult> results, String strategyName) {
		return results.stream()
			.filter(result -> strategyName.equals(result.getStrategyName()))
			.findFirst()
			.orElseThrow();
	}

	@Test
	public void testScenarioAnalysisResultDefensiveCopiesAndAccessors() {
		AttackScenario scenario = buildScenario("Defensive", new Random(), AnyDetection.get(), 4.0, this.accessA1);
		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 4.0, 2.0);

		double[] pointsCopy = result.getTimePoints();
		pointsCopy[0] = 999.0;
		assertThat(result.getTimePoints()[0]).isZero();

		double[] goalCopy = result.getGoalProbabilityCurve();
		goalCopy[0] = 0.99;
		assertThat(result.getGoalProbabilityCurve()[0]).isZero();

		double[] detCopy = result.getDetectedProbabilityCurve();
		detCopy[0] = 0.88;
		assertThat(result.getDetectedProbabilityCurve()[0]).isZero();

		double[] inProgCopy = result.getInProgressProbabilityCurve();
		inProgCopy[0] = 0.01;
		assertThat(result.getInProgressProbabilityCurve()[0]).isCloseTo(1.0, within(EPSILON));

		double[] valCopy = result.getExpectedValueCurve();
		valCopy[0] = 123.0;
		assertThat(result.getExpectedValueCurve()[0]).isZero();

		assertThat(result.getPetriNet()).isNotNull();
		assertThat(result.getFinalGoalProbability()).isEqualTo(result.getGoalProbabilityCurve()[2]);
		assertThat(result.getFinalDetectedProbability()).isEqualTo(result.getDetectedProbabilityCurve()[2]);
		assertThat(result.getFinalInProgressProbability()).isEqualTo(result.getInProgressProbabilityCurve()[2]);
		assertThat(result.getFinalExpectedValue()).isEqualTo(result.getExpectedValueCurve()[2]);

		double[] vertexDetCopy = result.getVertexDetectedProbabilityCurve();
		vertexDetCopy[0] = 0.77;
		assertThat(result.getVertexDetectedProbabilityCurve()[0]).isZero();

		double[] stepOngoingCopy = result.getStepOngoingDetectedProbabilityCurve();
		stepOngoingCopy[0] = 0.66;
		assertThat(result.getStepOngoingDetectedProbabilityCurve()[0]).isZero();

		double[] stepFailCopy = result.getStepFailureDetectedProbabilityCurve();
		stepFailCopy[0] = 0.55;
		assertThat(result.getStepFailureDetectedProbabilityCurve()[0]).isZero();

		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> result.getDetectionProbabilitiesByPlace().clear());
		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> result.getAccessExposureTimes().clear());
		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> result.getAccessReachProbabilities().clear());
		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> result.getStepExecutionTimes().clear());
		assertThatExceptionOfType(UnsupportedOperationException.class)
			.isThrownBy(() -> result.getGoalReachProbabilities().clear());
	}

	@Test
	public void testAnalyzeDecomposesDetectionIntoVertexStepOngoingAndStepFailureCauses() {
		AttackScenario scenario = buildScenario("DetectionCauses", new Greedy(), AnyDetection.get(), 15.0, this.accessA1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 15.0, 1.5);

		double[] totalDetected = result.getDetectedProbabilityCurve();
		double[] vertexDet = result.getVertexDetectedProbabilityCurve();
		double[] ongoingDet = result.getStepOngoingDetectedProbabilityCurve();
		double[] failureDet = result.getStepFailureDetectedProbabilityCurve();

		assertThat(vertexDet).hasSameSizeAs(result.getTimePoints());
		assertThat(ongoingDet).hasSameSizeAs(result.getTimePoints());
		assertThat(failureDet).hasSameSizeAs(result.getTimePoints());

		for (int i = 0; i < result.getTimePoints().length; i++) {
			assertThat(vertexDet[i] + ongoingDet[i] + failureDet[i]).isCloseTo(totalDetected[i], within(EPSILON));
		}

		assertThat(result.getFinalVertexDetectedProbability()).isGreaterThan(0.0);
		assertThat(result.getFinalStepOngoingDetectedProbability()).isGreaterThan(0.0);
		assertThat(result.getFinalStepFailureDetectedProbability()).isGreaterThan(0.0);
	}

	@Test
	public void testAnalyzeComputesMeanAttackDurationFromInProgressCurve() {
		AttackScenario scenario = buildScenario("DurationScenario", new Random(), AnyDetection.get(), 10.0, this.accessA1);

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 10.0, 0.5);

		assertThat(result.getMeanAttackDuration()).isGreaterThan(0.0);
		assertThat(result.getMeanAttackDuration()).isLessThanOrEqualTo(10.0);
	}

	@Test
	public void testAnalyzeComputesDefenderObserverInterceptionAndAccessExposureRankings() {
		Access unmonitoredStart = Access.create(uuid("a8"), "A1_Unmonitored", NoneDistribution.get());
		Access monitoredMid = Access.create(uuid("a9"), "A2_Monitored", Exponential.fromRate(0.1));
		Goal targetGoal = Goal.create(uuid("e9"), "G_Final", 15.0, NoneDistribution.get());

		Step slowFirstStep = StepBuilder.create()
			.withUuid(uuid("58"))
			.withName("SlowStep")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(0.2))
			.addRequirement(unmonitoredStart)
			.addOutcome(monitoredMid)
			.build();
		Step fastSecondStep = StepBuilder.create()
			.withUuid(uuid("59"))
			.withName("FastStep")
			.withSuccessProbability(0.8)
			.withFailureDetectedProbability(0.2)
			.withDuration(Exponential.fromRate(2.0))
			.withDetectionTime(Exponential.fromRate(0.2))
			.addRequirement(monitoredMid)
			.addOutcome(targetGoal)
			.build();

		AttackGraph observerGraph = AttackGraphBuilder.create()
			.withUuid(uuid("09"))
			.withName("observerGraph")
			.addVertex(unmonitoredStart)
			.addVertex(monitoredMid)
			.addVertex(targetGoal)
			.addStep(slowFirstStep)
			.addStep(fastSecondStep)
			.build();
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("19"))
			.withName("ObserverPlacement")
			.withGraph(observerGraph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(20.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addTarget(targetGoal)
			.addVertexToInitialMarking(unmonitoredStart)
			.build();

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 20.0, 0.5);

		assertThat(result.getAccessExposureTimes()).containsKeys("A1_Unmonitored", "A2_Monitored");
		double startExposure = result.getAccessExposureTimes().get("A1_Unmonitored").doubleValue();
		double midExposure = result.getAccessExposureTimes().get("A2_Monitored").doubleValue();
		assertThat(startExposure).isGreaterThan(midExposure);
		assertThat(midExposure).isGreaterThan(0.0);

		double sumByPlace = result.getDetectionProbabilitiesByPlace().values().stream()
			.mapToDouble(d -> d.doubleValue())
			.sum();
		assertThat(result.getDetectionProbabilitiesByPlace())
			.containsKeys("A2_Monitored_detected", "FastStep_detected", "FastStep_detectedAtFailure");
		assertThat(sumByPlace).isCloseTo(result.getFinalDetectedProbability(), within(EPSILON));

		assertThat(result.getAccessReachProbabilities()).containsKeys("A1_Unmonitored", "A2_Monitored");
		assertThat(result.getAccessReachProbabilities().get("A1_Unmonitored").doubleValue()).isCloseTo(1.0, within(EPSILON));
		assertThat(result.getAccessReachProbabilities().get("A2_Monitored").doubleValue()).isBetween(0.0, 1.0);

		assertThat(result.getStepExecutionTimes()).containsKeys("SlowStep", "FastStep");
		double slowStepExec = result.getStepExecutionTimes().get("SlowStep").doubleValue();
		double fastStepExec = result.getStepExecutionTimes().get("FastStep").doubleValue();
		assertThat(slowStepExec).isGreaterThan(fastStepExec);
		assertThat(fastStepExec).isGreaterThan(0.0);
		assertThat(slowStepExec + fastStepExec).isCloseTo(result.getMeanAttackDuration(), within(EPSILON));

		assertThat(result.getGoalReachProbabilities()).containsKey("G_Final");
		assertThat(result.getGoalReachProbabilities().get("G_Final").doubleValue())
			.isCloseTo(result.getFinalGoalProbability(), within(EPSILON));
	}

	@Test
	public void testAnalyzeDisambiguatesDuplicateNamesInStringKeyedMaps() {
		Access entry = Access.create(uuid("a0"), "Entry", NoneDistribution.get());
		Access dupAccess1 = Access.create(uuid("a1"), "SharedAccess", NoneDistribution.get());
		Access dupAccess2 = Access.create(uuid("a2"), "SharedAccess", NoneDistribution.get());
		Goal dupGoal1 = Goal.create(uuid("e1"), "SharedGoal", 10.0, NoneDistribution.get());
		Goal dupGoal2 = Goal.create(uuid("e2"), "SharedGoal", 20.0, NoneDistribution.get());

		Step stepBranch1 = StepBuilder.create()
			.withUuid(uuid("b1"))
			.withName("SharedStep")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(entry)
			.addOutcome(dupAccess1)
			.build();
		Step stepBranch2 = StepBuilder.create()
			.withUuid(uuid("b2"))
			.withName("SharedStep")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(entry)
			.addOutcome(dupAccess2)
			.build();
		Step finish1 = StepBuilder.create()
			.withUuid(uuid("b3"))
			.withName("Finish1")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(dupAccess1)
			.addOutcome(dupGoal1)
			.build();
		Step finish2 = StepBuilder.create()
			.withUuid(uuid("b4"))
			.withName("Finish2")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.5))
			.addRequirement(dupAccess2)
			.addOutcome(dupGoal2)
			.build();

		AttackGraph duplicateNamesGraph = AttackGraphBuilder.create()
			.withUuid(uuid("d0"))
			.withName("Duplicate Names Graph")
			.addVertex(entry)
			.addVertex(dupAccess1)
			.addVertex(dupAccess2)
			.addVertex(dupGoal1)
			.addVertex(dupGoal2)
			.addStep(stepBranch1)
			.addStep(stepBranch2)
			.addStep(finish1)
			.addStep(finish2)
			.build();

		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("d1"))
			.withName("Duplicate Names Scenario")
			.withGraph(duplicateNamesGraph)
			.withGoalCombination(GoalCombination.ALL)
			.withTimeBound(10.0)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.addVertexToInitialMarking(entry)
			.addTarget(dupGoal1)
			.addTarget(dupGoal2)
			.build();

		ScenarioAnalysisResult result = this.analyzer.analyze(scenario, 10.0, 0.5);

		assertThat(result.getAccessExposureTimes()).hasSize(3);
		assertThat(result.getAccessReachProbabilities()).hasSize(3);
		assertThat(result.getGoalReachProbabilities()).hasSize(2);
		assertThat(result.getStepExecutionTimes()).hasSize(4);

		assertThat(result.getAccessReachProbabilities().values())
			.allSatisfy(prob -> assertThat(prob).isBetween(0.0, 1.0));
		assertThat(result.getGoalReachProbabilities().values())
			.allSatisfy(prob -> assertThat(prob).isBetween(0.0, 1.0));
		assertThat(result.getAccessExposureTimes())
			.containsKeys("Entry", "SharedAccess (" + uuid("a1") + ")", "SharedAccess (" + uuid("a2") + ")");
		assertThat(result.getGoalReachProbabilities())
			.containsKeys("SharedGoal (" + uuid("e1") + ")", "SharedGoal (" + uuid("e2") + ")");
		assertThat(result.getStepExecutionTimes())
			.containsKeys("Finish1", "Finish2", "SharedStep (" + uuid("b1") + ")", "SharedStep (" + uuid("b2") + ")");
	}

	@Test
	public void testAnalyzeWhenArgumentsAreInvalidThrowsIllegalArgumentException() {
		AttackScenario scenario = buildScenario("Valid", new Random(), AnyDetection.get(), 10.0, this.accessA1);

		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(null, 10.0, 1.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(null, 1.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, 0.0, 0.5));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, Double.NaN, 0.5));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, Double.NEGATIVE_INFINITY, 0.5));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, 10.0, 0.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, 10.0, 12.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, 0.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyze(scenario, 12.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyzeAll(null, 10.0, 1.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyzeAll(List.of(scenario), -1.0, 1.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyzeAll(null, 1.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyzeAll(List.of(), 0.0));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.analyzer.analyzeAll(List.of(scenario), 12.0));
	}

	@Test
	public void testAnalyzeInfiniteTimeBoundWithAnyDetectionMatchesAsymptoticTransientValues() {
		AttackScenario scenario = buildScenario(
			"InfiniteAnyDetection",
			new Greedy(),
			AnyDetection.get(),
			Double.POSITIVE_INFINITY,
			this.accessA1
		);

		ScenarioAnalysisResult infiniteResult = this.analyzer.analyze(scenario);
		ScenarioAnalysisResult asymptoticTransient = this.analyzer.analyze(scenario, 250.0, 0.05);

		assertThat(infiniteResult.hasTimeSeries()).isFalse();
		assertThat(infiniteResult.getTimeBound()).isEqualTo(Double.POSITIVE_INFINITY);
		assertThat(infiniteResult.getTimePoints()).isEmpty();
		assertThat(infiniteResult.getGoalProbabilityCurve()).isEmpty();
		assertThat(infiniteResult.getDetectedProbabilityCurve()).isEmpty();
		assertThat(infiniteResult.getInProgressProbabilityCurve()).isEmpty();
		assertThat(infiniteResult.getExpectedValueCurve()).isEmpty();
		assertThat(infiniteResult.getVertexDetectedProbabilityCurve()).isEmpty();
		assertThat(infiniteResult.getStepOngoingDetectedProbabilityCurve()).isEmpty();
		assertThat(infiniteResult.getStepFailureDetectedProbabilityCurve()).isEmpty();

		assertThat(infiniteResult.getFinalInProgressProbability()).isCloseTo(0.0, within(EPSILON));
		assertThat(infiniteResult.getFinalGoalProbability() + infiniteResult.getFinalDetectedProbability())
			.isCloseTo(1.0, within(EPSILON));

		assertThat(infiniteResult.getFinalGoalProbability())
			.isCloseTo(asymptoticTransient.getFinalGoalProbability(), within(1e-2));
		assertThat(infiniteResult.getFinalDetectedProbability())
			.isCloseTo(asymptoticTransient.getFinalDetectedProbability(), within(1e-2));
		assertThat(infiniteResult.getFinalExpectedValue())
			.isCloseTo(asymptoticTransient.getFinalExpectedValue(), within(1e-1));
		assertThat(infiniteResult.getMeanAttackDuration())
			.isCloseTo(asymptoticTransient.getMeanAttackDuration(), within(1e-2));
		assertThat(infiniteResult.getAccessExposureTime(this.accessA1.getUuid()))
			.isCloseTo(asymptoticTransient.getAccessExposureTime(this.accessA1.getUuid()), within(1e-2));

		for (String stepName : asymptoticTransient.getStepExecutionTimes().keySet()) {
			assertThat(infiniteResult.getStepExecutionTimes().get(stepName).doubleValue())
				.isCloseTo(asymptoticTransient.getStepExecutionTimes().get(stepName).doubleValue(), within(1e-2));
		}

		List<AttackScenario> shipped = ScenarioDirectoryLoader.get().loadScenarios(Path.of("src/main/resources/examples"));
		List<ScenarioAnalysisResult> shippedResults = this.analyzer.analyzeAll(shipped, 0.5);
		assertThat(shippedResults).hasSize(shipped.size());
	}

	@Test
	public void testAnalyzeInfiniteTimeBoundWithNeverFailHandlesRetriesAndDeadlock() {
		Access start = Access.create(uuid("c1"), "Start", NoneDistribution.get());
		Skill missingSkill = Skill.create(uuid("c2"), "MissingSkill");
		Goal target = Goal.create(uuid("c3"), "Target", 10.0, NoneDistribution.get());

		Step retryableStep = StepBuilder.create()
			.withUuid(uuid("c4"))
			.withName("RetryStep")
			.withSuccessProbability(0.5)
			.withFailureProbability(0.5)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(start)
			.addOutcome(target)
			.build();

		AttackGraph reachableGraph = AttackGraphBuilder.create()
			.withUuid(uuid("c5"))
			.withName("ReachableNeverFail")
			.addVertex(start)
			.addVertex(target)
			.addStep(retryableStep)
			.build();

		AttackScenario reachableScenario = AttackScenarioBuilder.create()
			.withUuid(uuid("c6"))
			.withName("Reachable NeverFail INF")
			.withGraph(reachableGraph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(Double.POSITIVE_INFINITY)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.addVertexToInitialMarking(start)
			.addTarget(target)
			.build();

		ScenarioAnalysisResult reachableResult = this.analyzer.analyze(reachableScenario);
		assertThat(reachableResult.getFinalGoalProbability()).isCloseTo(1.0, within(EPSILON));
		assertThat(reachableResult.getFinalInProgressProbability()).isCloseTo(0.0, within(EPSILON));
		assertThat(reachableResult.getMeanAttackDuration()).isCloseTo(1.0, within(EPSILON));

		Step blockedStep = StepBuilder.create()
			.withUuid(uuid("c7"))
			.withName("BlockedStep")
			.withSuccessProbability(1.0)
			.withDuration(Exponential.fromRate(1.0))
			.addRequirement(start)
			.addRequirement(missingSkill)
			.addOutcome(target)
			.build();

		AttackGraph deadlockGraph = AttackGraphBuilder.create()
			.withUuid(uuid("c8"))
			.withName("DeadlockGraph")
			.addVertex(start)
			.addVertex(missingSkill)
			.addVertex(target)
			.addStep(blockedStep)
			.build();

		AttackScenario deadlockScenario = AttackScenarioBuilder.create()
			.withUuid(uuid("c9"))
			.withName("Deadlock NeverFail INF")
			.withGraph(deadlockGraph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(Double.POSITIVE_INFINITY)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.addVertexToInitialMarking(start)
			.addTarget(target)
			.build();

		ScenarioAnalysisResult deadlockResult = this.analyzer.analyze(deadlockScenario);
		assertThat(deadlockResult.getFinalGoalProbability()).isCloseTo(0.0, within(EPSILON));
		assertThat(deadlockResult.getFinalInProgressProbability()).isCloseTo(1.0, within(EPSILON));
		assertThat(deadlockResult.getMeanAttackDuration()).isEqualTo(Double.POSITIVE_INFINITY);
		assertThat(deadlockResult.getAccessExposureTime(start.getUuid())).isEqualTo(Double.POSITIVE_INFINITY);

		CriticalPointReport report = CriticalPointEvaluator.get().evaluate(deadlockResult);
		assertThat(report.accessByUuid().get(start.getUuid()).heatTier()).isEqualTo(4);
	}

	private AttackScenario buildScenario(
		String name,
		AttackStrategy strategy,
		FailCondition failCondition,
		double timeBound,
		qesm.project.graph.vertex.Vertex initialVertex
	) {
		return AttackScenarioBuilder.create()
			.withUuid(uuid("10"))
			.withName(name)
			.withGraph(this.graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(timeBound)
			.withStrategy(strategy)
			.withFailCondition(failCondition)
			.addTarget(this.goalG1)
			.addTarget(this.goalG2)
			.addVertexToInitialMarking(initialVertex)
			.build();
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
