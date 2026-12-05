package qesm.project.xml;

import java.nio.file.Path;
import java.util.List;

import qesm.project.scenario.AttackScenario;

/**
 * Loads {@link AttackScenario} instances from a directory or source location.
 */
@FunctionalInterface
public interface ScenarioLoader {

	List<AttackScenario> loadScenarios(Path directory);
}
