package qesm.project.scenario.exception;

import java.util.UUID;

public class TargetNotGoalException extends RuntimeException {

	private static final long serialVersionUID = 4416710116347400203L;

	private final UUID uuid;

	public TargetNotGoalException(UUID uuid) {
		super("Vertex is not in a goal in the graph");
		this.uuid = uuid;
	}

	public UUID getUuid() { return uuid; }
}
