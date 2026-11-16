package qesm.project.petrinet.exception;

import qesm.project.scenario.failcondition.FailCondition;

public class UnsupportedFailConditionException extends RuntimeException {

	private static final long serialVersionUID = 4416710116347400303L;

	private final transient FailCondition failCondition;

	public UnsupportedFailConditionException(FailCondition failCondition) {
		super("Unsupported fail condition: " + failCondition.getClass().getSimpleName());
		this.failCondition = failCondition;
	}

	public FailCondition getFailCondition() { return failCondition; }
}
