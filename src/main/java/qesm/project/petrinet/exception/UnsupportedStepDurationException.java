package qesm.project.petrinet.exception;

import qesm.project.common.Distribution;
import qesm.project.graph.step.Step;

public class UnsupportedStepDurationException extends RuntimeException {

	private static final long serialVersionUID = 4416710116347400301L;

	private final transient Step step;

	public UnsupportedStepDurationException(Step step) {
		super("Unsupported duration for step '" + step.getName() + "' (" + step.getUuid() + "): " + describe(step.getDuration()) + ", only exponential durations can be mapped to a Petri net");
		this.step = step;
	}

	private static String describe(Distribution distribution) {
		return distribution.getClass().getSimpleName();
	}

	public Step getStep() { return step; }
}
