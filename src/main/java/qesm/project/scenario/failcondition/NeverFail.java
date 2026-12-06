package qesm.project.scenario.failcondition;

public final class NeverFail implements FailCondition {
	
	private static final NeverFail INSTANCE = new NeverFail();
	
	private NeverFail() {}
	
	public static NeverFail get() { return INSTANCE; }

	@Override
	public int hashCode() {
		return NeverFail.class.hashCode();
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof NeverFail;
	}

	@Override
	public String toString() {
		return "NeverFail";
	}
}
