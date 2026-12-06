package qesm.project.analysis;

import qesm.project.graph.step.Step;

/**
 * Blue-team criticality metrics for an attack {@link Step}.
 */
public record StepCriticality(
	Step step,
	double executionTime,
	double ongoingDetRate,
	double catchProbability,
	int heatTier
) {}
