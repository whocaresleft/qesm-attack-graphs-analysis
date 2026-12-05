package qesm.project.analysis;

import qesm.project.graph.vertex.Access;

/**
 * Blue-team criticality metrics and defense recommendation for an {@link Access} vertex.
 */
public record AccessCriticality(
	Access access,
	boolean initial,
	double exposureTime,
	double reachProbability,
	boolean monitored,
	double detectionRate,
	double catchProbability,
	int heatTier,
	String recommendation
) {}
