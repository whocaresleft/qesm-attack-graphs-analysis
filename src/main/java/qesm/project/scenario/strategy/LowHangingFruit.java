package qesm.project.scenario.strategy;

import qesm.project.graph.step.Step;
import qesm.project.scenario.AttackScenario;

/**
 * The attacker prefers the steps that are quick and likely to succeed.
 * <p>
 * {@code weight = max(MIN_WEIGHT, successProbability / meanDuration)}
 * (for an exponential duration this is {@code successProbability * rate}).
 */
public class LowHangingFruit implements AttackStrategy {
	
	@Override
	public double weightOf(Step step, AttackScenario scenario) {
		double meanDuration = step.getDuration().mean();
		if (!Double.isFinite(meanDuration) || meanDuration <= 0.0) return MIN_WEIGHT;
		return Math.max(MIN_WEIGHT, step.getSuccessProbability() / meanDuration);
	}
}
