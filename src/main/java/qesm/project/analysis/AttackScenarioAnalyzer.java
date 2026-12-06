package qesm.project.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.petrinet.ScenarioPetriNetMapper;
import qesm.project.scenario.AttackScenario;

/**
 * Translates {@link AttackScenario} instances into SIRIO GSPNs and runs transient CTMC analysis
 * up to a caller-supplied time horizon and sampling step.
 */
public final class AttackScenarioAnalyzer implements ScenarioAnalyzer {

	/** Default transient sampling interval used when only a scenario is provided. */
	public static final double DEFAULT_TIME_STEP = 0.5;

	private static final AttackScenarioAnalyzer INSTANCE = new AttackScenarioAnalyzer(
		AttackScenarioPetriNetMapper.get(),
		new SirioTransientEngine()
	);

	private final ScenarioPetriNetMapper petriNetMapper;
	private final TransientEngine transientEngine;
	private final SirioSteadyStateEngine steadyStateEngine = new SirioSteadyStateEngine();

	public AttackScenarioAnalyzer(ScenarioPetriNetMapper petriNetMapper, TransientEngine transientEngine) {
		this.petriNetMapper = Objects.requireNonNull(petriNetMapper, "petriNetMapper must not be null");
		this.transientEngine = Objects.requireNonNull(transientEngine, "transientEngine must not be null");
	}

	/**
	 * @return the singleton scenario analyzer instance
	 */
	public static AttackScenarioAnalyzer get() {
		return INSTANCE;
	}

	/**
	 * Analyzes a scenario using its configured {@code timeBound} and {@link #DEFAULT_TIME_STEP}
	 * (clamped to {@code timeBound} when smaller).
	 *
	 * @param scenario the attack scenario to analyze
	 * @return computed transient metric curves
	 */
	@Override
	public ScenarioAnalysisResult analyze(AttackScenario scenario) {
		if (scenario == null) {
			throw new IllegalArgumentException("scenario must not be null");
		}
		double step = Math.min(DEFAULT_TIME_STEP, scenario.getTimeBound());
		return analyze(scenario, scenario.getTimeBound(), step);
	}

	/**
	 * Analyzes a single scenario over its configured {@code [0, scenario.getTimeBound()]}
	 * horizon sampled every {@code timeStep}.
	 *
	 * @param scenario the attack scenario to analyze
	 * @param timeStep finite strictly positive sampling step at most {@code scenario.getTimeBound()}
	 * @return computed transient metric curves
	 */
	@Override
	public ScenarioAnalysisResult analyze(AttackScenario scenario, double timeStep) {
		if (scenario == null) {
			throw new IllegalArgumentException("scenario must not be null");
		}
		return analyze(scenario, scenario.getTimeBound(), timeStep);
	}

	/**
	 * Analyzes a single scenario over {@code [0, timeBound]} sampled every {@code timeStep}.
	 *
	 * @param scenario the attack scenario to analyze
	 * @param timeBound finite strictly positive upper time bound
	 * @param timeStep finite strictly positive sampling step at most {@code timeBound}
	 * @return computed transient metric curves
	 */
	@Override
	public ScenarioAnalysisResult analyze(AttackScenario scenario, double timeBound, double timeStep) {
		if (scenario == null) {
			throw new IllegalArgumentException("scenario must not be null");
		}
		validateTimeParameters(timeBound, timeStep);

		AttackScenarioPetriNet petriNet = this.petriNetMapper.map(scenario);
		if (Double.isInfinite(timeBound)) {
			SteadyStateSolution steadySolution = this.steadyStateEngine.compute(
				petriNet.getNet(),
				petriNet.getInitialMarking(),
				petriNet.getStopMarkingCondition()
			);
			return TransientMetricsAggregator.aggregateSteadyState(scenario, petriNet, timeStep, steadySolution);
		}

		double[] timePoints = buildTimePoints(timeBound, timeStep);
		TransientSolution solution = this.transientEngine.compute(
			petriNet.getNet(),
			petriNet.getInitialMarking(),
			petriNet.getStopMarkingCondition(),
			timePoints
		);

		return TransientMetricsAggregator.aggregate(scenario, petriNet, timeBound, timeStep, timePoints, solution);
	}

	/**
	 * Analyzes all given scenarios over each scenario's own configured {@code timeBound},
	 * sampled every {@code timeStep}.
	 *
	 * @param scenarios scenarios to evaluate
	 * @param timeStep finite strictly positive sampling step at most each scenario's {@code timeBound}
	 * @return unmodifiable list of analysis results in iteration order
	 */
	@Override
	public List<ScenarioAnalysisResult> analyzeAll(Collection<AttackScenario> scenarios, double timeStep) {
		if (scenarios == null) {
			throw new IllegalArgumentException("scenarios must not be null");
		}
		if (!Double.isFinite(timeStep) || timeStep <= 0.0) {
			throw new IllegalArgumentException("timeStep must be finite and strictly positive: " + timeStep);
		}

		List<ScenarioAnalysisResult> results = new ArrayList<>(scenarios.size());
		for (AttackScenario scenario : scenarios) {
			results.add(analyze(scenario, timeStep));
		}
		return List.copyOf(results);
	}

	/**
	 * Analyzes all given scenarios over a shared time horizon and sampling step.
	 *
	 * @param scenarios scenarios to evaluate
	 * @param timeBound finite strictly positive upper time bound
	 * @param timeStep finite strictly positive sampling step at most {@code timeBound}
	 * @return unmodifiable list of analysis results in iteration order
	 */
	@Override
	public List<ScenarioAnalysisResult> analyzeAll(
		Collection<AttackScenario> scenarios,
		double timeBound,
		double timeStep
	) {
		if (scenarios == null) {
			throw new IllegalArgumentException("scenarios must not be null");
		}
		validateTimeParameters(timeBound, timeStep);

		List<ScenarioAnalysisResult> results = new ArrayList<>(scenarios.size());
		for (AttackScenario scenario : scenarios) {
			results.add(analyze(scenario, timeBound, timeStep));
		}
		return List.copyOf(results);
	}

	private static void validateTimeParameters(double timeBound, double timeStep) {
		if (Double.isNaN(timeBound) || timeBound <= 0.0) {
			throw new IllegalArgumentException(
				"timeBound must be strictly positive (finite or +Infinity): " + timeBound
			);
		}
		if (!Double.isFinite(timeStep) || timeStep <= 0.0 || timeStep > timeBound) {
			throw new IllegalArgumentException(
				"timeStep must be finite, strictly positive, and <= timeBound: " + timeStep
			);
		}
	}

	private static double[] buildTimePoints(double timeBound, double timeStep) {
		int intervals = Math.max(1, (int) Math.ceil((timeBound / timeStep) - 1e-12));
		double[] timePoints = new double[intervals + 1];
		for (int i = 0; i <= intervals; i++) {
			timePoints[i] = Math.min(timeBound, i * timeStep);
		}
		return timePoints;
	}
}
