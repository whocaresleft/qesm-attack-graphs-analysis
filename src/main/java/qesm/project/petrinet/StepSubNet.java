package qesm.project.petrinet;

import java.util.List;
import java.util.Objects;

import org.oristool.petrinet.Place;
import org.oristool.petrinet.Transition;

import qesm.project.graph.step.Step;

/**
 * Structural descriptor of the GSPN sub-network mapped from a single {@link Step}.
 */
public record StepSubNet(
	Step step,
	String name,
	double initialWeight,
	Transition start,
	Transition execution,
	Transition detection,
	Place ongoing,
	Place ended,
	Place detectedPlace,
	Place detectedAtFailurePlace,
	List<Place> requires,
	List<Place> produces,
	List<Transition> outcomes,
	List<Place> internalPlaces,
	List<Transition> internalTransitions
) {
	public StepSubNet {
		Objects.requireNonNull(step, "step must not be null");
		Objects.requireNonNull(name, "name must not be null");
		Objects.requireNonNull(start, "start must not be null");
		requires = List.copyOf(requires);
		produces = List.copyOf(produces);
		outcomes = List.copyOf(outcomes);
		internalPlaces = List.copyOf(internalPlaces);
		internalTransitions = List.copyOf(internalTransitions);
	}
}
