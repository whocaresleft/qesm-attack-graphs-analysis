package qesm.project.analysis;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Complete Blue-team critical point evaluation produced from a {@link ScenarioAnalysisResult}.
 */
public record CriticalPointReport(
	ScenarioAnalysisResult result,
	List<AccessCriticality> accesses,
	List<StepCriticality> steps,
	List<GoalCriticality> goals,
	Optional<AccessCriticality> priorityAccessRecommendation,
	Map<UUID, AccessCriticality> accessByUuid,
	Map<UUID, StepCriticality> stepByUuid,
	Map<UUID, GoalCriticality> goalByUuid
) {
	public CriticalPointReport {
		accesses = List.copyOf(accesses);
		steps = List.copyOf(steps);
		goals = List.copyOf(goals);
		accessByUuid = Map.copyOf(accessByUuid);
		stepByUuid = Map.copyOf(stepByUuid);
		goalByUuid = Map.copyOf(goalByUuid);
	}
}
