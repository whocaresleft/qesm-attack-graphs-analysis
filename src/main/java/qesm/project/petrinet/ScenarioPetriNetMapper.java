package qesm.project.petrinet;

import qesm.project.scenario.AttackScenario;

/**
 * Translates an {@link AttackScenario} into a SIRIO {@link AttackScenarioPetriNet}.
 */
@FunctionalInterface
public interface ScenarioPetriNetMapper {

	AttackScenarioPetriNet map(AttackScenario scenario);
}
