package qesm.project.petrinet.exception;

import qesm.project.graph.step.Step;
import qesm.project.scenario.strategy.AttackStrategy;

public class InvalidStrategyWeightException extends RuntimeException {

	private static final long serialVersionUID = 4416710116347400302L;

	private final transient Step step;
	private final transient AttackStrategy strategy;
	private final double weight;

	public InvalidStrategyWeightException(AttackStrategy strategy, Step step, double weight) {
		super("Strategy " + strategy.getClass().getSimpleName() + " returned an invalid weight for step '" + step.getName() + "' (" + step.getUuid() + "): " + weight + ", must be finite and strictly positive");
		this.step = step;
		this.strategy = strategy;
		this.weight = weight;
	}

	public Step getStep() { return step; }
	public AttackStrategy getStrategy() { return strategy; }
	public double getWeight() { return weight; }
}
