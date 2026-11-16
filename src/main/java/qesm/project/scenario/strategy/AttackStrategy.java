package qesm.project.scenario.strategy;

import qesm.project.graph.step.Step;
import qesm.project.scenario.AttackScenario;

/**
 * Decides how the attacker chooses the next {@link Step} among the ones that are currently startable.
 * <p>
 * In the Petri net every step begins with an immediate {@code <step>_start} transition. All startable
 * steps compete for the single {@code AttackerIdle} token, and the conflict is resolved by SIRIO using:
 * <ol>
 *   <li>the <b>priority</b>: only the enabled start transitions with the highest priority can fire;</li>
 *   <li>the <b>weight</b>: among those, a transition fires with probability {@code w / sum(w)}.</li>
 * </ol>
 * Weighted strategies override {@link #weightOf}, priority based strategies override {@link #priorityOf},
 * and a strategy may combine both.
 */
public interface AttackStrategy {

	/** Default weight: all steps are equally likely to be chosen. */
	double DEFAULT_WEIGHT = 1.0;
	
	/** Default priority: no step is strictly preferred over another. */
	int DEFAULT_PRIORITY = 0;
	
	/** Smallest weight a strategy should return, so that no startable step becomes impossible to choose. */
	double MIN_WEIGHT = 1e-3;
	
	/**
	 * @return a finite, strictly positive weight of {@code step} in the given scenario
	 */
	default double weightOf(Step step, AttackScenario scenario) { return DEFAULT_WEIGHT; }
	
	/**
	 * @return the priority of {@code step} in the given scenario (higher values are preferred)
	 */
	default int priorityOf(Step step, AttackScenario scenario) { return DEFAULT_PRIORITY; }
}
