package qesm.project.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.strategy.Cautious;
import qesm.project.scenario.strategy.Greedy;
import qesm.project.scenario.strategy.LowHangingFruit;
import qesm.project.scenario.strategy.Random;
import qesm.project.xml.exception.XmlLoadingException;
import qesm.project.xml.exception.XmlMappingException;

public class ScenarioDirectoryLoaderTest {

	private ScenarioDirectoryLoader loader;

	@BeforeEach
	public void setup() {
		this.loader = ScenarioDirectoryLoader.get();
	}

	@Test
	public void testLoadScenariosFromExamplesDirectoryLoadsAllShippedScenarios() {
		List<AttackScenario> scenarios = this.loader.loadScenarios(Path.of("src/main/resources/examples"));

		assertThat(scenarios).hasSize(7);
		assertThat(scenarios)
			.extracting(scenario -> scenario.getName())
			.containsExactly(
				"SCADA - Insider",
				"SCADA - External Nation-State",
				"SCADA - Disgruntled Admin",
				"Cloud - High Detection",
				"Enterprise - High Value",
				"Web DMZ - Fast Paths",
				"Single-Step Demo"
			);
		assertThat(scenarios)
			.extracting(scenario -> scenario.getGraph().getName())
			.containsExactly(
				"Advise-SCADA-Attack-Graph",
				"Advise-SCADA-Attack-Graph",
				"Advise-SCADA-Attack-Graph",
				"Cloud-EDR-Attack-Graph",
				"Enterprise-Heist-Attack-Graph",
				"Web-DMZ-Race-Attack-Graph",
				"Single-Step-Attack-Graph"
			);
		assertThat(scenarios.get(0).getStrategy()).isInstanceOf(Cautious.class);
		assertThat(scenarios.get(1).getStrategy()).isInstanceOf(LowHangingFruit.class);
		assertThat(scenarios.get(2).getStrategy()).isInstanceOf(LowHangingFruit.class);
		assertThat(scenarios.get(3).getStrategy()).isInstanceOf(Cautious.class);
		assertThat(scenarios.get(4).getStrategy()).isInstanceOf(Greedy.class);
		assertThat(scenarios.get(5).getStrategy()).isInstanceOf(LowHangingFruit.class);
		assertThat(scenarios.get(6).getStrategy()).isInstanceOf(Random.class);
		for (int i = 0; i < 6; i++) {
			assertThat(scenarios.get(i).getGraph().getVertices()).hasSize(20);
			assertThat(scenarios.get(i).getGraph().getSteps()).hasSize(18);
		}
		assertThat(scenarios.get(6).getGraph().getVertices()).hasSize(2);
		assertThat(scenarios.get(6).getGraph().getSteps()).hasSize(1);
	}

	@Test
	public void testLoadScenariosFromCustomDirectoryWithMultipleGraphsAndScenarios(@TempDir Path tempDir) throws IOException {
		Path graphOneSource = TestResourceHelper.resource("/xml/scenario/map/", "sampleGraph.xml");
		Path scenarioOneSource = TestResourceHelper.resource("/xml/scenario/map/", "01-valid-minimal.xml");
		Path scenarioTwoSource = TestResourceHelper.resource("/xml/scenario/map/", "02-valid-full.xml");

		// Place scenario filenames alphabetically before graph filename to ensure two-pass loading works
		Files.copy(scenarioOneSource, tempDir.resolve("01-scenario-min.xml"));
		Files.copy(scenarioTwoSource, tempDir.resolve("02-scenario-full.xml"));
		Files.copy(graphOneSource, tempDir.resolve("zz-graph.xml"));

		String secondGraphXml = """
			<?xml version="1.0" encoding="UTF-8"?>
			<attackGraph uuid="20000000-0000-0000-0000-000000000002" name="second-graph">
			  <vertices>
			    <access uuid="20000000-0000-0000-0000-0000000000a1" name="Start"/>
			    <goal uuid="20000000-0000-0000-0000-0000000000e1" name="Finish" value="25.0"/>
			  </vertices>
			  <steps>
			    <step uuid="20000000-0000-0000-0000-000000000101" name="StepOne"
			          successProbability="1.0" failureProbability="0.0" failureDetectedProbability="0.0">
			      <duration type="exponential" rate="1.0"/>
			      <requires ref="20000000-0000-0000-0000-0000000000a1"/>
			      <produces ref="20000000-0000-0000-0000-0000000000e1"/>
			    </step>
			  </steps>
			</attackGraph>
			""";
		String secondScenarioXml = """
			<?xml version="1.0" encoding="UTF-8"?>
			<attackScenario uuid="30000000-0000-0000-0000-000000000003"
			                name="SecondGraphScenario"
			                strategy="cautious"
			                goalsRequired="ANY"
			                timeBound="50.0">
			  <graph ref="20000000-0000-0000-0000-000000000002"/>
			  <targets>
			    <goalRef ref="20000000-0000-0000-0000-0000000000e1"/>
			  </targets>
			  <initialMarking>
			    <vertexRef ref="20000000-0000-0000-0000-0000000000a1"/>
			  </initialMarking>
			  <failCondition type="neverfail"/>
			</attackScenario>
			""";
		Files.writeString(tempDir.resolve("aa-second-scenario.xml"), secondScenarioXml);
		Files.writeString(tempDir.resolve("bb-second-graph.xml"), secondGraphXml);

		List<AttackScenario> scenarios = this.loader.loadScenarios(tempDir);

		assertThat(scenarios)
			.extracting(scenario -> scenario.getName())
			.containsExactly("MinimalScenario", "FullScenario", "SecondGraphScenario");
		assertThat(scenarios.get(2).getGraph().getName()).isEqualTo("second-graph");
	}

	@Test
	public void testLoadScenariosIgnoresNonXmlFilesAndSubdirectories(@TempDir Path tempDir) throws IOException {
		Files.copy(
			TestResourceHelper.resource("/xml/scenario/map/", "sampleGraph.xml"),
			tempDir.resolve("graph.xml")
		);
		Files.copy(
			TestResourceHelper.resource("/xml/scenario/map/", "01-valid-minimal.xml"),
			tempDir.resolve("scenario.xml")
		);
		Files.createDirectory(tempDir.resolve("nested-folder.xml"));
		Files.writeString(tempDir.resolve("notes.txt"), "not xml");
		Files.writeString(tempDir.resolve("config.json"), "{}");

		List<AttackScenario> scenarios = this.loader.loadScenarios(tempDir);

		assertThat(scenarios)
			.hasSize(1)
			.first()
			.extracting(scenario -> scenario.getName())
			.isEqualTo("MinimalScenario");
	}

	@Test
	public void testLoadScenariosWhenDirectoryHasOnlyGraphReturnsEmptyList(@TempDir Path tempDir) throws IOException {
		Files.copy(
			TestResourceHelper.resource("/xml/scenario/map/", "sampleGraph.xml"),
			tempDir.resolve("graph.xml")
		);

		List<AttackScenario> scenarios = this.loader.loadScenarios(tempDir);

		assertThat(scenarios).isEmpty();
	}

	@Test
	public void testLoadScenariosWhenScenarioReferencesUnknownGraphThrowsXmlMappingException(@TempDir Path tempDir) throws IOException {
		Files.copy(
			TestResourceHelper.resource("/xml/scenario/map/", "01-valid-minimal.xml"),
			tempDir.resolve("orphan-scenario.xml")
		);

		assertThatExceptionOfType(XmlMappingException.class)
			.isThrownBy(() -> this.loader.loadScenarios(tempDir))
			.withMessageContaining("00000000-0000-0000-0000-000000000001");
	}

	@Test
	public void testLoadScenariosWhenXmlRootElementIsUnknownThrowsXmlLoadingException(@TempDir Path tempDir) throws IOException {
		Files.writeString(tempDir.resolve("unknown.xml"), "<unknownRoot/>");

		assertThatExceptionOfType(XmlLoadingException.class)
			.isThrownBy(() -> this.loader.loadScenarios(tempDir))
			.withMessageContaining("unknownRoot");
	}

	@Test
	public void testLoadScenariosWhenDirectoryIsNullOrNotADirectoryThrowsIllegalArgumentException(@TempDir Path tempDir) throws IOException {
		Path regularFile = tempDir.resolve("file.txt");
		Files.writeString(regularFile, "data");
		Path missingDir = tempDir.resolve("does-not-exist");

		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.loader.loadScenarios(null));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.loader.loadScenarios(regularFile));
		assertThatExceptionOfType(IllegalArgumentException.class)
			.isThrownBy(() -> this.loader.loadScenarios(missingDir));
	}
}
