package qesm.project.xml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import qesm.project.graph.AttackGraph;
import qesm.project.scenario.AttackScenario;
import qesm.project.xml.exception.XmlLoadingException;
import qesm.project.xml.exception.XmlMappingException;
import qesm.project.xml.graph.AttackGraphXmlLoader;
import qesm.project.xml.graph.AttackGraphXmlMapper;
import qesm.project.xml.scenario.AttackScenarioXmlLoader;
import qesm.project.xml.scenario.AttackScenarioXmlMapper;
import qesm.project.xml.scenario.dto.AttackScenarioXml;

/**
 * Loads all {@link AttackGraph} and {@link AttackScenario} XML files from a directory,
 * resolves graph references by UUID, and returns the resulting scenarios sorted by filename.
 */
public final class ScenarioDirectoryLoader implements ScenarioLoader {

	private static final String ROOT_ATTACK_GRAPH = "attackGraph";
	private static final String ROOT_ATTACK_SCENARIO = "attackScenario";

	private static final ScenarioDirectoryLoader INSTANCE = new ScenarioDirectoryLoader(
		AttackGraphXmlLoader.get(),
		AttackGraphXmlMapper.get(),
		AttackScenarioXmlLoader.get(),
		AttackScenarioXmlMapper.get()
	);

	private final AttackGraphXmlLoader graphLoader;
	private final AttackGraphXmlMapper graphMapper;
	private final AttackScenarioXmlLoader scenarioLoader;
	private final AttackScenarioXmlMapper scenarioMapper;

	public ScenarioDirectoryLoader(
		AttackGraphXmlLoader graphLoader,
		AttackGraphXmlMapper graphMapper,
		AttackScenarioXmlLoader scenarioLoader,
		AttackScenarioXmlMapper scenarioMapper
	) {
		this.graphLoader = Objects.requireNonNull(graphLoader, "graphLoader must not be null");
		this.graphMapper = Objects.requireNonNull(graphMapper, "graphMapper must not be null");
		this.scenarioLoader = Objects.requireNonNull(scenarioLoader, "scenarioLoader must not be null");
		this.scenarioMapper = Objects.requireNonNull(scenarioMapper, "scenarioMapper must not be null");
	}

	/**
	 * @return the singleton directory loader instance
	 */
	public static ScenarioDirectoryLoader get() {
		return INSTANCE;
	}

	/**
	 * Scans {@code directory} for {@code .xml} files, loads all attack graphs first, and then maps
	 * all attack scenarios against their referenced graph.
	 *
	 * @param directory directory containing attack graph and scenario XML files
	 * @return unmodifiable list of loaded scenarios ordered by filename
	 * @throws IllegalArgumentException if {@code directory} is null or not an existing directory
	 * @throws XmlLoadingException if any XML file cannot be parsed or has an unsupported root element
	 * @throws XmlMappingException if a scenario references a graph UUID not present in the directory
	 */
	@Override
	public List<AttackScenario> loadScenarios(Path directory) {
		if (directory == null || !Files.isDirectory(directory)) {
			throw new IllegalArgumentException("Expected an existing directory: " + directory);
		}

		List<Path> xmlFiles = listSortedXmlFiles(directory);
		Map<UUID, AttackGraph> graphsByUuid = new LinkedHashMap<>();
		List<Path> scenarioFiles = new ArrayList<>();

		for (Path file : xmlFiles) {
			String rootElement = XmlHelper.readRootElementName(file);
			switch (rootElement) {
				case ROOT_ATTACK_GRAPH -> {
					AttackGraph graph = this.graphMapper.toAttackGraph(this.graphLoader.load(file));
					if (graphsByUuid.putIfAbsent(graph.getUuid(), graph) != null) {
						throw new XmlMappingException("Duplicate AttackGraph UUID in directory: " + graph.getUuid());
					}
				}
				case ROOT_ATTACK_SCENARIO -> scenarioFiles.add(file);
				default -> throw new XmlLoadingException(
					"Unknown XML root element '<" + rootElement + ">' in file: " + file.getFileName()
				);
			}
		}

		List<AttackScenario> scenarios = new ArrayList<>(scenarioFiles.size());
		for (Path scenarioFile : scenarioFiles) {
			AttackScenarioXml scenarioXml = this.scenarioLoader.load(scenarioFile);
			if (scenarioXml.graph == null || scenarioXml.graph.ref == null) {
				throw new XmlMappingException("Missing <graph> reference in scenario file: " + scenarioFile.getFileName());
			}
			UUID graphUuid = XmlHelper.parseUuid(scenarioXml.graph.ref);
			AttackGraph graph = graphsByUuid.get(graphUuid);
			if (graph == null) {
				throw new XmlMappingException(
					"Scenario '" + scenarioXml.name + "' references unknown AttackGraph UUID: " + scenarioXml.graph.ref
				);
			}
			scenarios.add(this.scenarioMapper.toAttackScenario(scenarioXml, graph));
		}
		return List.copyOf(scenarios);
	}

	private static List<Path> listSortedXmlFiles(Path directory) {
		try (Stream<Path> entries = Files.list(directory)) {
			return entries
				.filter(Files::isRegularFile)
				.filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xml"))
				.sorted(Comparator.comparing(path -> path.getFileName().toString()))
				.toList();
		} catch (IOException e) {
			throw new XmlLoadingException("Unable to list XML files in directory: " + directory, e);
		}
	}
}
