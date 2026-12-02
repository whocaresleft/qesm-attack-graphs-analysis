package qesm.project;

import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import qesm.project.analysis.AttackScenarioAnalyzer;
import qesm.project.analysis.ScenarioAnalysisResult;
import qesm.project.analysis.ScenarioComparisonViewer;
import qesm.project.analysis.ScenarioDirectoryLoader;
import qesm.project.scenario.AttackScenario;

/**
 * Main entry point for loading attack graph and scenario XML files from a directory, running
 * transient CTMC comparisons across scenarios/strategies, and launching the comparison GUI.
 */
public final class Main {

	private static final String EXAMPLES_RESOURCE = "/examples";

	private Main() {}

	/**
	 * Runs the folder-based scenario comparison pipeline and opens {@link ScenarioComparisonViewer}
	 * unless {@code --no-gui} is supplied.
	 *
	 * @param args optional directory path followed by {@code --no-gui}
	 */
	public static void main(String[] args) {
		Path scenariosDir = resolveDirectory(args);
		
		if (Arrays.asList(args).contains("--no-gui")) {
			List<AttackScenario> scenarios = ScenarioDirectoryLoader.get().loadScenarios(scenariosDir);

			double timeBound = scenarios.isEmpty() ? 30.0 : scenarios.get(0).getTimeBound();
			double timeStep = AttackScenarioAnalyzer.DEFAULT_TIME_STEP;

			List<ScenarioAnalysisResult> results = scenarios.isEmpty()
				? List.of()
				: List.of(AttackScenarioAnalyzer.get().analyze(scenarios.get(0), timeBound, timeStep));

			printComparisonSummary(scenariosDir, results, timeBound, timeStep);
		}
		else {
			ScenarioComparisonViewer.show(scenariosDir);
		}
	}

	private static void printComparisonSummary(
		Path scenariosDir,
		List<ScenarioAnalysisResult> results,
		double timeBound,
		double timeStep
	) {
		System.out.println("=== QESM Attack Graph Strategy Comparison ===");
		System.out.println("Directory : " + scenariosDir.toAbsolutePath().normalize());
		System.out.printf(Locale.US, "Horizon   : t = 0..%.1f (dt = %.2f)%n%n", timeBound, timeStep);

		System.out.printf(
			Locale.US,
			"%-34s %-16s %-10s %-10s %-12s %-10s %-10s %-8s %s%n",
			"Scenario", "Strategy", "P(Goal)", "P(Det)", "P(InProg)", "E[Value]", "E[Dur]", "Markings", "Top Access Exposure"
		);
		System.out.println("-".repeat(126));
		for (ScenarioAnalysisResult result : results) {
			String topAccess = result.getAccessExposureTimes().entrySet().stream()
				.findFirst()
				.map(e -> e.getKey() + String.format(Locale.US, " (%.2f)", e.getValue()))
				.orElse("N/A");
			System.out.printf(
				Locale.US,
				"%-34s %-16s %-10.4f %-10.4f %-12.4f %-10.3f %-10.3f %-8d %s%n",
				result.getScenario().getName(),
				result.getStrategyName(),
				result.getFinalGoalProbability(),
				result.getFinalDetectedProbability(),
				result.getFinalInProgressProbability(),
				result.getFinalExpectedValue(),
				result.getMeanAttackDuration(),
				result.getReachableMarkingsCount(),
				topAccess
			);
		}
	}

	private static Path resolveDirectory(String[] args) {
		for (String arg : args) {
			if (!arg.startsWith("--")) {
				return Path.of(arg);
			}
		}
		try {
			URL url = Main.class.getResource(EXAMPLES_RESOURCE);
			if (url == null) {
				throw new IllegalArgumentException("Missing resource directory: " + EXAMPLES_RESOURCE);
			}
			return Path.of(url.toURI());
		} catch (URISyntaxException e) {
			throw new IllegalStateException(e);
		}
	}
}
