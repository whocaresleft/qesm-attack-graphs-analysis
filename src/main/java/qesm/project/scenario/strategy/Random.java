package qesm.project.scenario.strategy;

import qesm.project.graph.step.Step;
import qesm.project.scenario.AttackScenario;

/**
 * The attacker chooses uniformly at random among the startable steps.
 */
public final class Random implements AttackStrategy {
	
	@Override
	public double weightOf(Step step, AttackScenario scenario) {
		return DEFAULT_WEIGHT;
	}

	@Override
	public int hashCode() {
		return Random.class.hashCode();
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof Random;
	}

	@Override
	public String toString() {
		return "Random";
	}
}
