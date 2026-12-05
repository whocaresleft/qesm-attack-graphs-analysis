package qesm.project.petrinet;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Place;

import qesm.project.scenario.AttackScenario;

/**
 * GSPN obtained from an {@link AttackScenario}, ready to be analyzed with SIRIO.
 * <p>
 * Following the specification, the stopping conditions are not part of the net: they are provided here
 * as marking expressions so that the analysis can be made absorbing on them, alongside typed structural
 * descriptors for steps and detection sensors.
 */
public final class AttackScenarioPetriNet {

	private final AttackScenario scenario;
	private final PetriNet net;
	private final Marking initialMarking;
	private final Place attackerIdle;
	private final Map<UUID, Place> vertexPlaces;
	private final Map<UUID, Place> stepOngoingPlaces;
	private final Collection<Place> detectionPlaces;
	private final Map<UUID, List<Place>> detectionPlacesByOwner;
	private final Map<Place, DetectionCause> detectionCauses;
	private final List<StepSubNet> stepSubNets;
	private final Map<Place, VertexDetectionSubNet> vertexDetectionSubNets;
	private final String goalCondition;
	private final Optional<String> failCondition;

	private AttackScenarioPetriNet(
		AttackScenario scenario,
		PetriNet net,
		Marking initialMarking,
		Place attackerIdle,
		Map<UUID, Place> vertexPlaces,
		Map<UUID, Place> stepOngoingPlaces,
		Collection<Place> detectionPlaces,
		Map<UUID, List<Place>> detectionPlacesByOwner,
		Map<Place, DetectionCause> detectionCauses,
		List<StepSubNet> stepSubNets,
		Map<Place, VertexDetectionSubNet> vertexDetectionSubNets,
		String goalCondition,
		Optional<String> failCondition
	) {
		this.scenario = Objects.requireNonNull(scenario, "scenario must not be null");
		this.net = net;
		this.initialMarking = initialMarking;
		this.attackerIdle = attackerIdle;
		this.vertexPlaces = new LinkedHashMap<>(vertexPlaces);
		this.stepOngoingPlaces = new LinkedHashMap<>(stepOngoingPlaces);
		this.detectionPlaces = List.copyOf(detectionPlaces);
		Map<UUID, List<Place>> ownerCopy = new LinkedHashMap<>();
		for (Map.Entry<UUID, List<Place>> entry : detectionPlacesByOwner.entrySet()) {
			ownerCopy.put(entry.getKey(), List.copyOf(entry.getValue()));
		}
		this.detectionPlacesByOwner = Collections.unmodifiableMap(ownerCopy);
		this.detectionCauses = Collections.unmodifiableMap(new LinkedHashMap<>(detectionCauses));
		this.stepSubNets = List.copyOf(stepSubNets);
		this.vertexDetectionSubNets = Collections.unmodifiableMap(new LinkedHashMap<>(vertexDetectionSubNets));
		this.goalCondition = goalCondition;
		this.failCondition = failCondition;
	}

	static AttackScenarioPetriNet create(
		AttackScenario scenario,
		PetriNet net,
		Marking initialMarking,
		Place attackerIdle,
		Map<UUID, Place> vertexPlaces,
		Map<UUID, Place> stepOngoingPlaces,
		Collection<Place> detectionPlaces,
		Map<UUID, List<Place>> detectionPlacesByOwner,
		Map<Place, DetectionCause> detectionCauses,
		List<StepSubNet> stepSubNets,
		Map<Place, VertexDetectionSubNet> vertexDetectionSubNets,
		String goalCondition,
		Optional<String> failCondition
	) {
		return new AttackScenarioPetriNet(
			scenario,
			net,
			initialMarking,
			attackerIdle,
			vertexPlaces,
			stepOngoingPlaces,
			detectionPlaces,
			detectionPlacesByOwner,
			detectionCauses,
			stepSubNets,
			vertexDetectionSubNets,
			goalCondition,
			failCondition
		);
	}

	/** @return the source attack scenario from which this Petri net was mapped */
	public AttackScenario getScenario() { return scenario; }

	/** @return the Petri net */
	public PetriNet getNet() { return net; }

	/** @return a copy of the initial marking (initial vertices and the {@code AttackerIdle} token) */
	public Marking getInitialMarking() { return new Marking(initialMarking); }

	/** @return the place holding the token of an attacker who is not executing any step */
	public Place getAttackerIdle() { return attackerIdle; }

	/** @return the place of each vertex of the attack graph, by vertex UUID */
	public Map<UUID, Place> getVertexPlaces() { return Collections.unmodifiableMap(vertexPlaces); }

	/** @return the ongoing execution place of each step, by step UUID */
	public Map<UUID, Place> getStepOngoingPlaces() { return Collections.unmodifiableMap(stepOngoingPlaces); }

	/** @return all the places marked when the attacker is detected */
	public Collection<Place> getDetectionPlaces() { return detectionPlaces; }

	/** @return unmodifiable map of each detection place to its {@link DetectionCause} */
	public Map<Place, DetectionCause> getDetectionCauses() { return detectionCauses; }

	/** @return the {@link DetectionCause} of {@code place}, if it is a detection place */
	public Optional<DetectionCause> getDetectionCause(Place place) {
		return Optional.ofNullable(detectionCauses.get(place));
	}

	/** @return immutable structural descriptors of all mapped step sub-networks */
	public List<StepSubNet> getStepSubNets() { return stepSubNets; }

	/** @return immutable map of vertex place to its vertex-level detection sub-network, if monitored */
	public Map<Place, VertexDetectionSubNet> getVertexDetectionSubNets() { return vertexDetectionSubNets; }

	/** @return marking expression true when the required combination of targets is reached */
	public String getGoalCondition() { return goalCondition; }

	/** @return marking expression true when the scenario fail condition holds, if any */
	public Optional<String> getFailCondition() { return failCondition; }

	public Optional<Place> getVertexPlace(UUID vertexUuid) {
		return Optional.ofNullable(vertexPlaces.get(vertexUuid));
	}

	/** @return the ongoing execution place for {@code stepUuid}, if mapped */
	public Optional<Place> getStepOngoingPlace(UUID stepUuid) {
		return Optional.ofNullable(stepOngoingPlaces.get(stepUuid));
	}

	/** @return the detection places owned by {@code ownerUuid} (vertex or step), or empty if unmonitored */
	public List<Place> getDetectionPlacesForOwner(UUID ownerUuid) {
		return detectionPlacesByOwner.getOrDefault(ownerUuid, List.of());
	}

	/** @return the expression on which the analysis should stop: goal reached or attack failed */
	public String getStopCondition() {
		return failCondition
			.map(fail -> "(" + goalCondition + ") || (" + fail + ")")
			.orElse(goalCondition);
	}

	public MarkingCondition getStopMarkingCondition() {
		return MarkingCondition.fromString(getStopCondition());
	}

	@Override
	public String toString() {
		return "AttackScenarioPetriNet [places=" + net.getPlaceNames() + ", transitions=" + net.getTransitionNames()
			+ ", initialMarking=" + initialMarking + ", stopCondition=" + getStopCondition() + "]";
	}
}
