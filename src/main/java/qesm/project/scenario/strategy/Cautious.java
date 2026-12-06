package qesm.project.scenario.strategy;

import qesm.project.common.Exponential;
import qesm.project.graph.step.Step;
import qesm.project.scenario.AttackScenario;

/**
 * The attacker prefers the steps with the lowest risk of being detected.
 * <p>
 * {@code weight = max(MIN_WEIGHT, 1 - risk)} where {@code risk} is the probability that executing the
 * step leads to a detection:
 * <ul>
 *   <li>detected while ongoing: race between duration and detection time,
 *       {@code pOngoing = detectionRate / (detectionRate + durationRate)} (0 without detection time);</li>
 *   <li>detected at failure: {@code (1 - pOngoing) * failureDetectedProbability}.</li>
 * </ul>
 */
public final class Cautious implements AttackStrategy {
	
	@Override
	public double weightOf(Step step, AttackScenario scenario) {
		return Math.max(MIN_WEIGHT, 1.0 - detectionRisk(step));
	}
	
	private static double detectionRisk(Step step) {
		double detectedWhileOngoing = 0.0;
		if (step.getDetectionTime() instanceof Exponential detection && step.getDuration() instanceof Exponential duration) {
			detectedWhileOngoing = detection.getRate() / (detection.getRate() + duration.getRate());
		}
		return detectedWhileOngoing + (1.0 - detectedWhileOngoing) * step.getFailureDetectedProbability();
	}

	@Override
	public int hashCode() {
		return Cautious.class.hashCode();
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof Cautious;
	}

	@Override
	public String toString() {
		return "Cautious";
	}
}
