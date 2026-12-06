package qesm.project.graph.vertex;

import java.util.UUID;

import qesm.project.graph.step.Requirement;

public final class Knowledge extends Vertex implements Requirement {

	private Knowledge(UUID uuid, String name) {
		super(uuid, name);
	}
	
	public static Knowledge create(UUID uuid, String name) {
		return new Knowledge(uuid, name);
	}

	@Override
	public String toString() {
		return "Knowledge [uuid=" + getUuid() + ", name=" + getName() + "]";
	}
}
