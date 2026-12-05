package qesm.project.analysis;

import java.util.Collection;
import java.util.List;

import qesm.project.scenario.AttackScenario;

/**
 * Executes transient quantitative analysis on {@link AttackScenario} instances.
 */
public interface ScenarioAnalyzer {

	ScenarioAnalysisResult analyze(AttackScenario scenario);

	ScenarioAnalysisResult analyze(AttackScenario scenario, double timeStep);

	ScenarioAnalysisResult analyze(AttackScenario scenario, double timeBound, double timeStep);

	List<ScenarioAnalysisResult> analyzeAll(Collection<AttackScenario> scenarios, double timeStep);

	List<ScenarioAnalysisResult> analyzeAll(Collection<AttackScenario> scenarios, double timeBound, double timeStep);
}
