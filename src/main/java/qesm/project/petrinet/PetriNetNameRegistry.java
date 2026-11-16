package qesm.project.petrinet;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Generates readable and unique names for places and transitions.
 * <p>
 * SIRIO references places by name inside marking expressions (enabling functions, updaters, stop
 * conditions), so names must be valid identifiers. Domain names are sanitized and, if two elements end
 * up with the same name, the second one is disambiguated with a prefix of its UUID.
 */
final class PetriNetNameRegistry {

	private final Set<String> usedNames = new HashSet<>();

	String register(String baseName, UUID owner) {
		String name = sanitize(baseName);
		if (usedNames.add(name)) return name;
		
		String withUuid = name + "_" + owner.toString().substring(28);
		String candidate = withUuid;
		for (int counter = 2; !usedNames.add(candidate); counter++) {
			candidate = withUuid + "_" + counter;
		}
		return candidate;
	}

	static String sanitize(String name) {
		String sanitized = name.trim().replaceAll("[^A-Za-z0-9_]", "_");
		if (sanitized.isEmpty() || !Character.isLetter(sanitized.charAt(0))) sanitized = "n_" + sanitized;
		return sanitized;
	}
}
