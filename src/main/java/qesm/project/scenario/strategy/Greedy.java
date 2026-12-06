package qesm.project.scenario.strategy;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import qesm.project.graph.step.Outcome;
import qesm.project.graph.step.Requirement;
import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Goal;
import qesm.project.scenario.AttackScenario;

/**
 * The attacker prefers the steps leading to the most valuable goal.
 * <p>
 * {@code weight = 1 + max value of the goals reachable from the outcomes of the step}
 * <p>
 * A goal is reachable if it is produced by the step itself or by any step that (transitively)
 * requires one of its outcomes. Steps that lead to no goal keep the base weight {@code 1}.
 */
public final class Greedy implements AttackStrategy {
	
	@Override
	public double weightOf(Step step, AttackScenario scenario) {
		return DEFAULT_WEIGHT + Math.max(0.0, maxReachableGoalValue(step, scenario));
	}
	
	private static double maxReachableGoalValue(Step step, AttackScenario scenario) {
		Set<UUID> reached = new HashSet<>();
		double maxValue = 0.0;
		
		Set<Step> frontier = Set.of(step);
		Set<Step> visited = new HashSet<>(frontier);
		
		while (!frontier.isEmpty()) {
			Set<Step> next = new HashSet<>();
			for (Step current : frontier) {
				for (Outcome outcome : current.getProduces()) {
					reached.add(outcome.getUuid());
					if (outcome instanceof Goal goal) maxValue = Math.max(maxValue, goal.getValue());
				}
			}
			for (Step candidate : scenario.getGraph().getSteps()) {
				if (!visited.contains(candidate) && requiresAnyOf(candidate, reached)) {
					visited.add(candidate);
					next.add(candidate);
				}
			}
			frontier = next;
		}
		return maxValue;
	}
	
	private static boolean requiresAnyOf(Step step, Set<UUID> vertices) {
		for (Requirement requirement : step.getRequires()) {
			if (vertices.contains(requirement.getUuid())) return true;
		}
		return false;
	}

	@Override
	public int hashCode() {
		return Greedy.class.hashCode();
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof Greedy;
	}

	@Override
	public String toString() {
		return "Greedy";
	}
}
