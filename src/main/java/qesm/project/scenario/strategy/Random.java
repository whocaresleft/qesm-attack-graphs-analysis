package qesm.project.scenario.strategy;

import qesm.project.graph.step.Step;
import qesm.project.scenario.AttackScenario;

/**
 * The attacker chooses uniformly at random among the startable steps.
 */
public class Random implements AttackStrategy {
	
	@Override
	public double weightOf(Step step, AttackScenario scenario) {
		return DEFAULT_WEIGHT;
	}
}
