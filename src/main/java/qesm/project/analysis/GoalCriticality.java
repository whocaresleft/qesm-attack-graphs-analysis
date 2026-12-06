package qesm.project.analysis;

import qesm.project.graph.vertex.Goal;

/**
 * Blue-team criticality metrics for a {@link Goal} vertex.
 */
public record GoalCriticality(
	Goal goal,
	boolean target,
	boolean initial,
	double reachProbability,
	double expectedDamage,
	boolean monitored,
	double detectionRate,
	double catchProbability,
	int heatTier
) {}
