package qesm.project.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import qesm.project.graph.exception.GraphCycleDetectedException;
import qesm.project.graph.exception.UnresolvedStepVertexException;
import qesm.project.graph.step.Outcome;
import qesm.project.graph.step.Requirement;
import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Vertex;

public final class AttackGraphBuilder {
	
	private enum State {UNVISITED, VISITING, VISITED}
	
	private UUID uuid;
	private String name;
	
	private final Map<UUID, Step> steps;
	private final Map<UUID, Vertex> vertices;
	
	private AttackGraphBuilder() {
		steps = new HashMap<>();
		vertices = new HashMap<>();
	}
	
	public static AttackGraphBuilder create() {
		return new AttackGraphBuilder();
	}
	
	public AttackGraphBuilder withUuid(UUID uuid) {
		this.uuid = uuid;
		return this;
	}
	
	public AttackGraphBuilder withName(String name) {
		this.name = name;
		return this;
	}
	
	public AttackGraphBuilder withSteps(Set<Step> steps) {
		this.steps.clear();
		if (steps != null) steps.forEach(this::addStep);
		return this;
	}
	
	public AttackGraphBuilder withVertices(Set<Vertex> vertices) {
		this.vertices.clear();
		if (vertices != null) vertices.forEach(this::addVertex);
		return this;
	}
	
	public AttackGraphBuilder addVertex(Vertex vertex) {
		if (vertex != null) {
			Vertex old = vertices.put(vertex.getUuid(), vertex);
			if (old != null) vertices.put(vertex.getUuid(), old);
		}
		return this;
	}
	
	public AttackGraphBuilder addStep(Step step) {
		if (step != null) {
			Step old = steps.put(step.getUuid(), step);
			if (old != null) steps.put(step.getUuid(), old);
		}
		return this;
	}
	
	public AttackGraph build() throws UnresolvedStepVertexException, GraphCycleDetectedException {
		fixNulls();
		validateStepsVertices();
		validateAcyclic();
		return AttackGraph.create(uuid, name, new HashMap<>(steps), new HashMap<>(vertices));
	}
	
	private Vertex getVertexByUuid(UUID vertexUuid) {
		return vertices.get(vertexUuid);
	}
	
	private void fixNulls() {
		if (uuid == null) uuid = UUID.randomUUID();
		if (name == null) name = "Graph@" + uuid.toString();
	}
	
	private void validateStepsVertices() throws UnresolvedStepVertexException {
		for (Step step : steps.values()) {
			if (step.getProduces().stream().anyMatch(o -> getVertexByUuid(o.getUuid()) == null)
					|| step.getRequires().stream().anyMatch(r -> getVertexByUuid(r.getUuid()) == null))
				throw new UnresolvedStepVertexException(step);
		}
	}
	
	private void validateAcyclic() throws GraphCycleDetectedException {
		Map<Step, Set<Step>> adjacencyList = new HashMap<>();
		steps.values().forEach(step -> adjacencyList.put(step, new HashSet<>()));
		
		Map<UUID, List<Step>> vertexToRequiringSteps = new HashMap<>();
		for (Step step : steps.values())
			for (Requirement req : step.getRequires())
				vertexToRequiringSteps.computeIfAbsent(req.getUuid(), _ -> new ArrayList<>()).add(step);

		for (Step first : steps.values()) {
			for (Outcome out : first.getProduces()) {
				List<Step> consumers = vertexToRequiringSteps.getOrDefault(out.getUuid(), Collections.emptyList());
				
				for (Step second : consumers)
					adjacencyList.get(first).add(second);
			}
		}
		
		Map<Step, State> states = new HashMap<>();
		for (Step step : steps.values())
			states.put(step, State.UNVISITED);
		
		Deque<Step> pathStack = new ArrayDeque<>();
		
		for (Step step : steps.values()) {
			if (states.get(step) == State.UNVISITED) {
				Collection<Step> cycle = findCycle(step, adjacencyList, states, pathStack);
				if (cycle != null) {
					throw new GraphCycleDetectedException(cycle);
				}
			}
		}
	}
	
	private static Collection<Step> findCycle(Step current, Map<Step, Set<Step>> adj, Map<Step, State> states, Deque<Step> pathStack) {
		states.put(current, State.VISITING);
		pathStack.addLast(current);
		
		for (Step neighbor : adj.getOrDefault(current, Collections.emptySet())) {
			State neighborState = states.get(neighbor);
			
			if (neighborState == State.VISITING) {
				List<Step> cycle = new ArrayList<>();
				boolean foundStart = false;
				for (Step step : pathStack) {
					if (step.equals(neighbor))
						foundStart = true;
					
					if (foundStart)
						cycle.add(step);
				}
				cycle.add(neighbor);
				return cycle;
			}
			
			if (neighborState == State.UNVISITED) {
				Collection<Step> cycle = findCycle(neighbor, adj, states, pathStack);
				if (cycle != null) {
					return cycle;
				}
			}
		}
		
		pathStack.removeLast();
		states.put(current, State.VISITED);
		return null;
	}
	
	@Override
	public int hashCode() {
		return Objects.hash(vertices, name, steps, uuid);
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj)
			return true;
		if (obj == null)
			return false;
		if (getClass() != obj.getClass())
			return false;
		AttackGraphBuilder other = (AttackGraphBuilder) obj;
		return Objects.equals(vertices, other.vertices) && Objects.equals(name, other.name)
				&& Objects.equals(steps, other.steps) && Objects.equals(uuid, other.uuid);
	}

	@Override
	public String toString() {
		return "AttackGraphBuilder [uuid=" + uuid + ", name=" + name + ", steps=" + steps + ", vertices=" + vertices + "]";
	}
}
