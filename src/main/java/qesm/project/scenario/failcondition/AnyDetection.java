package qesm.project.scenario.failcondition;

public final class AnyDetection implements FailCondition {
	
	private static final AnyDetection INSTANCE = new AnyDetection();
	
	private AnyDetection() {}
	
	public static AnyDetection get() { return INSTANCE; }

	@Override
	public int hashCode() {
		return AnyDetection.class.hashCode();
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof AnyDetection;
	}

	@Override
	public String toString() {
		return "AnyDetection";
	}
}
