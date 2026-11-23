package qesm.project.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.awt.Dimension;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.WindowConstants;

import org.assertj.swing.data.Index;
import org.assertj.swing.data.TableCell;
import org.assertj.swing.edt.GuiActionRunner;
import org.assertj.swing.finder.WindowFinder;
import org.assertj.swing.fixture.FrameFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import qesm.project.common.Exponential;
import qesm.project.common.GoalCombination;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.strategy.AttackStrategy;
import qesm.project.scenario.strategy.Cautious;
import qesm.project.scenario.strategy.Greedy;
import qesm.project.scenario.strategy.Random;

public class ScenarioComparisonViewerTest {

	private FrameFixture window;

	@BeforeEach
	public void setup() {
		Access accessA1 = Access.create(uuid("a1"), "A1", Exponential.fromRate(0.05));
		Goal goalG1 = Goal.create(uuid("e1"), "G1", 20.0, NoneDistribution.get());
		Goal goalG2 = Goal.create(uuid("e2"), "G2", 5.0, NoneDistribution.get());

		Step stepRisky = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST1_Risky")
			.withSuccessProbability(0.7)
			.withFailureProbability(0.1)
			.withFailureDetectedProbability(0.2)
			.withDuration(Exponential.fromRate(0.5))
			.withDetectionTime(Exponential.fromRate(0.3))
			.addRequirement(accessA1)
			.addOutcome(goalG1)
			.build();

		Step stepSafe = StepBuilder.create()
			.withUuid(uuid("52"))
			.withName("ST2_Safe")
			.withSuccessProbability(0.95)
			.withFailureProbability(0.05)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(accessA1)
			.addOutcome(goalG2)
			.build();

		AttackGraph graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("TestGraph")
			.addVertex(accessA1)
			.addVertex(goalG1)
			.addVertex(goalG2)
			.addStep(stepRisky)
			.addStep(stepSafe)
			.build();

		List<AttackScenario> scenarios = List.of(
			createScenario(uuid("11"), "Scenario - Random", graph, new Random(), accessA1, goalG1, goalG2),
			createScenario(uuid("12"), "Scenario - Greedy", graph, new Greedy(), accessA1, goalG1, goalG2),
			createScenario(uuid("13"), "Scenario - Cautious", graph, new Cautious(), accessA1, goalG1, goalG2)
		);

		JFrame[] frameHolder = new JFrame[1];
		GuiActionRunner.execute(() -> {
			ScenarioComparisonViewer viewer = new ScenarioComparisonViewer(scenarios);
			JFrame f = new JFrame("Scenario Comparison Viewer Test");
			f.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
			f.setContentPane(viewer);
			frameHolder[0] = f;
		});
		this.window = new FrameFixture(frameHolder[0]);
		this.window.show(new Dimension(1280, 820));
	}

	@AfterEach
	public void tearDown() {
		if (this.window != null) {
			this.window.cleanUp();
		}
	}

	@Test
	public void testInitialViewSelectsFirstScenarioAndPopulatesComparisonTableAndCharts() {
		this.window.list("scenarioList").requireItemCount(3);
		assertThat(selectedScenarioIndices()).containsExactly(0);
		this.window.textBox("timeBoundField").requireText("10.0");
		this.window.textBox("timeStepField").requireText("0.5");

		this.window.table("comparisonTable").requireRowCount(1);
		this.window.table("comparisonTable").requireColumnCount(9);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(0), "Scenario - Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(2), "Random");

		this.window.tabbedPane("chartsTabbedPane").requireTabTitles(
			"P(Goal Reached)",
			"P(Detected)",
			"P(In Progress)",
			"Expected Goal Value",
			"Detection Breakdown",
			"Defender Observer Analysis"
		);
		this.window.button("openPetriNetButton").requireEnabled();
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 1 scenario(s)");
		assertThat(this.window.textBox("defenderAnalysisArea").text()).contains(
			"Detection Cause Breakdown",
			"Recommended Access Observer Placement",
			"Active Observer Interception"
		);
	}

	@Test
	public void testSelectSubsetOfScenariosAndRunAnalysisUpdatesComparisonTable() {
		this.window.list("scenarioList").selectItems(0, 2);
		this.window.button("runAnalysisButton").click();

		this.window.table("comparisonTable").requireRowCount(2);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(0), "Scenario - Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(0), "Scenario - Cautious");
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 2 scenario(s)");
	}

	@Test
	public void testSelectAllAndClearSelectionButtonsUpdateScenarioListSelection() {
		this.window.button("clearSelectionButton").click();
		this.window.list("scenarioList").requireNoSelection();
		this.window.button("openPetriNetButton").requireDisabled();

		this.window.button("selectAllButton").click();
		assertThat(selectedScenarioIndices()).containsExactly(0, 1, 2);
		this.window.button("openPetriNetButton").requireEnabled();
	}

	@Test
	public void testCustomTimeBoundAndTimeStepInToolbarRecomputesAnalysis() {
		this.window.textBox("timeBoundField").setText("15.0");
		this.window.textBox("timeStepField").setText("1.0");
		this.window.button("runAnalysisButton").click();

		assertThat(this.window.label("statusBar").text()).contains("t = 0..15.0", "dt = 1.0");
		this.window.table("comparisonTable").requireRowCount(1);
	}

	@Test
	public void testInvalidTimeBoundOrTimeStepOrEmptySelectionUpdatesStatusBarWithoutCrashing() {
		this.window.textBox("timeBoundField").setText("-5");
		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Invalid");

		this.window.textBox("timeBoundField").setText("5.0");
		this.window.textBox("timeStepField").setText("10.0");
		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Invalid");

		this.window.textBox("timeStepField").setText("0.5");
		this.window.button("clearSelectionButton").click();
		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Select at least one scenario");
	}

	@Test
	public void testSwitchTabsInChartsTabbedPane() {
		this.window.tabbedPane("chartsTabbedPane").selectTab(1);
		this.window.tabbedPane("chartsTabbedPane").requireSelectedTab(Index.atIndex(1));

		this.window.tabbedPane("chartsTabbedPane").selectTab(4);
		this.window.tabbedPane("chartsTabbedPane").requireSelectedTab(Index.atIndex(4));

		this.window.tabbedPane("chartsTabbedPane").selectTab(5);
		this.window.tabbedPane("chartsTabbedPane").requireSelectedTab(Index.atIndex(5));
	}

	@Test
	public void testOpenPetriNetButtonOpensPetriNetViewerWindowOnDemand() {
		this.window.list("scenarioList").selectItems(1);
		this.window.button("openPetriNetButton").click();

		FrameFixture petriNetWindow = WindowFinder.findFrame("petriNetViewerFrame").using(this.window.robot());
		petriNetWindow.requireVisible();
		petriNetWindow.label("subNetTitleLabel").requireText(Pattern.compile("^Step Sub-Net:.*"));
		petriNetWindow.close();
	}

	@Test
	public void testConstructorWhenScenariosListOrDirectoryIsNullThrowsNullPointerException() {
		assertThatExceptionOfType(NullPointerException.class)
			.isThrownBy(() -> new ScenarioComparisonViewer((List<AttackScenario>) null));
		assertThatExceptionOfType(NullPointerException.class)
			.isThrownBy(() -> new ScenarioComparisonViewer((Path) null));
	}

	private int[] selectedScenarioIndices() {
		if (!(this.window.robot().finder().findByName("scenarioList") instanceof JList<?> list)) {
			throw new AssertionError("scenarioList not found");
		}
		int[][] selectedHolder = new int[1][];
		GuiActionRunner.execute(() -> selectedHolder[0] = list.getSelectedIndices());
		return selectedHolder[0];
	}

	private static AttackScenario createScenario(
		UUID scenarioUuid,
		String name,
		AttackGraph graph,
		AttackStrategy strategy,
		Access initialAccess,
		Goal goalG1,
		Goal goalG2
	) {
		return AttackScenarioBuilder.create()
			.withUuid(scenarioUuid)
			.withName(name)
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(10.0)
			.withStrategy(strategy)
			.withFailCondition(AnyDetection.get())
			.addTarget(goalG1)
			.addTarget(goalG2)
			.addVertexToInitialMarking(initialAccess)
			.build();
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
