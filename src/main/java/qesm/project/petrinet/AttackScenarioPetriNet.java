package qesm.project.petrinet;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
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
 * as marking expressions so that the analysis can be made absorbing on them.
 */
public class AttackScenarioPetriNet {

	private final PetriNet net;
	private final Marking initialMarking;
	private final Place attackerIdle;
	private final Map<UUID, Place> vertexPlaces;
	private final Collection<Place> detectionPlaces;
	private final String goalCondition;
	private final Optional<String> failCondition;
	
	private AttackScenarioPetriNet(PetriNet net, Marking initialMarking, Place attackerIdle, Map<UUID, Place> vertexPlaces, Collection<Place> detectionPlaces, String goalCondition, Optional<String> failCondition) {
		this.net = net;
		this.initialMarking = initialMarking;
		this.attackerIdle = attackerIdle;
		this.vertexPlaces = vertexPlaces;
		this.detectionPlaces = detectionPlaces;
		this.goalCondition = goalCondition;
		this.failCondition = failCondition;
	}
	
	static AttackScenarioPetriNet create(PetriNet net, Marking initialMarking, Place attackerIdle, Map<UUID, Place> vertexPlaces, Collection<Place> detectionPlaces, String goalCondition, Optional<String> failCondition) {
		return new AttackScenarioPetriNet(net, initialMarking, attackerIdle, vertexPlaces, detectionPlaces, goalCondition, failCondition);
	}
	
	/** @return the Petri net */
	public PetriNet getNet() { return net; }
	
	/** @return a copy of the initial marking (initial vertices and the {@code AttackerIdle} token) */
	public Marking getInitialMarking() { return new Marking(initialMarking); }
	
	/** @return the place holding the token of an attacker who is not executing any step */
	public Place getAttackerIdle() { return attackerIdle; }
	
	/** @return the place of each vertex of the attack graph, by vertex UUID */
	public Map<UUID, Place> getVertexPlaces() { return Collections.unmodifiableMap(vertexPlaces); }
	
	/** @return all the places marked when the attacker is detected */
	public Collection<Place> getDetectionPlaces() { return Collections.unmodifiableCollection(detectionPlaces); }
	
	/** @return marking expression true when the required combination of targets is reached */
	public String getGoalCondition() { return goalCondition; }
	
	/** @return marking expression true when the scenario fail condition holds, if any */
	public Optional<String> getFailCondition() { return failCondition; }
	
	public Optional<Place> getVertexPlace(UUID vertexUuid) {
		return Optional.ofNullable(vertexPlaces.get(vertexUuid));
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
