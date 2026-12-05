package qesm.project.petrinet;

/**
 * Classifies how a detection flag place in {@link AttackScenarioPetriNet} is triggered.
 */
public enum DetectionCause {
	VERTEX_SENSOR,
	STEP_ONGOING,
	STEP_FAILURE
}
