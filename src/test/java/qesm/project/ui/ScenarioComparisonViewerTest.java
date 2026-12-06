package qesm.project.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.awt.Dimension;
import java.awt.Frame;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.swing.JComboBox;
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

import com.mxgraph.model.mxCell;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.view.mxGraph;

import qesm.project.common.Exponential;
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
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.AttackStrategy;
import qesm.project.scenario.strategy.Cautious;
import qesm.project.scenario.strategy.Greedy;
import qesm.project.scenario.strategy.LowHangingFruit;
import qesm.project.scenario.strategy.Random;

public class ScenarioComparisonViewerTest {

	private Access accessA1;
	private Goal goalG1;
	private Goal goalG2;
	private AttackGraph graph;
	private FrameFixture window;

	@BeforeEach
	public void setup() {
		this.accessA1 = Access.create(uuid("a1"), "A1", Exponential.fromRate(0.05));
		this.goalG1 = Goal.create(uuid("e1"), "G1", 20.0, NoneDistribution.get());
		this.goalG2 = Goal.create(uuid("e2"), "G2", 5.0, NoneDistribution.get());

		Step stepRisky = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST1_Risky")
			.withSuccessProbability(0.7)
			.withFailureProbability(0.1)
			.withFailureDetectedProbability(0.2)
			.withDuration(Exponential.fromRate(0.5))
			.withDetectionTime(Exponential.fromRate(0.3))
			.addRequirement(this.accessA1)
			.addOutcome(this.goalG1)
			.build();

		Step stepSafe = StepBuilder.create()
			.withUuid(uuid("52"))
			.withName("ST2_Safe")
			.withSuccessProbability(0.95)
			.withFailureProbability(0.05)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(this.accessA1)
			.addOutcome(this.goalG2)
			.build();

		this.graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("TestGraph")
			.addVertex(this.accessA1)
			.addVertex(this.goalG1)
			.addVertex(this.goalG2)
			.addStep(stepRisky)
			.addStep(stepSafe)
			.build();

		List<AttackScenario> scenarios = List.of(
			createScenario(uuid("11"), "Scenario - Random", this.graph, new Random(), this.accessA1, this.goalG1, this.goalG2),
			createScenario(uuid("12"), "Scenario - Greedy", this.graph, new Greedy(), this.accessA1, this.goalG1, this.goalG2),
			createScenario(uuid("13"), "Scenario - Cautious", this.graph, new Cautious(), this.accessA1, this.goalG1, this.goalG2)
		);

		this.window = openViewerFrame(scenarios);
	}

	@AfterEach
	public void tearDown() {
		if (this.window != null) {
			this.window.cleanUp();
			this.window = null;
		}
	}

	@Test
	public void testInitialViewSelectsFirstScenarioAndAssignsItsStrategyBelow() {
		this.window.list("scenarioList").requireItemCount(3);
		assertThat(selectedScenarioIndices()).containsExactly(0);
		this.window.list("strategyList").requireItemCount(4);
		assertThat(selectedStrategyClasses()).containsExactly(Random.class);
		this.window.textBox("timeStepField").requireText("0.5");

		this.window.table("comparisonTable").requireRowCount(1);
		this.window.table("comparisonTable").requireColumnCount(10);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(0), "Scenario - Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(2), "Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(3), "10.0");

		this.window.tabbedPane("chartsTabbedPane").requireTabTitles(
			"P(Goal Reached)",
			"P(Detected)",
			"P(In Progress)",
			"Expected Goal Value",
			"Detection Breakdown"
		);
		this.window.button("openPetriNetButton").requireEnabled();
		this.window.button("openCriticalPointButton").requireEnabled();
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 1 scenario(s)", "t = 0..10.0", "dt = 0.5");
	}

	@Test
	public void testOpenCriticalPointAnalysisButtonOpensWindowWithRunSelectorAndHighlightStepsToggle() {
		this.window.list("scenarioList").clickItem(2);
		this.window.button("runAnalysisButton").click();
		this.window.button("openCriticalPointButton").click();

		FrameFixture criticalWindow = WindowFinder.findFrame("criticalPointAnalysisFrame").using(this.window.robot());
		criticalWindow.requireVisible();
		assertThat(criticalWindow.target().getTitle()).contains("Scenario - Random", "[Random]");

		criticalWindow.comboBox("criticalRunSelector").requireItemCount(2);
		criticalWindow.comboBox("criticalRunSelector").selectItem(1);
		assertThat(selectedRunText(criticalWindow)).contains("Cautious");
		assertThat(criticalWindow.target().getTitle()).contains("Cautious");

		criticalWindow.table("accessRankingTable").selectRows(0);
		assertThat(criticalWindow.textBox("criticalDetailsArea").text()).contains("ACCESS PLACE: A1");

		criticalWindow.tabbedPane("criticalRankingsTabs").selectTab(1);
		criticalWindow.table("stepRankingTable").requireRowCount(2);
		criticalWindow.table("stepRankingTable").selectRows(0);
		assertThat(criticalWindow.textBox("criticalDetailsArea").text()).contains("ATTACK STEP:");

		criticalWindow.tabbedPane("criticalRankingsTabs").selectTab(2);
		criticalWindow.table("goalRankingTable").requireRowCount(2);
		criticalWindow.table("goalRankingTable").selectRows(0);
		assertThat(criticalWindow.textBox("criticalDetailsArea").text()).contains("GOAL TARGET:");

		criticalWindow.checkBox("highlightStepsCheckBox").uncheck();
		assertThat(criticalGraphStepStyles(criticalWindow)).containsOnly(CriticalPointAnalysisPanel.STYLE_STEP_NEUTRAL);

		criticalWindow.checkBox("highlightStepsCheckBox").check();
		assertThat(criticalGraphStepStyles(criticalWindow)).doesNotContain(CriticalPointAnalysisPanel.STYLE_STEP_NEUTRAL);

		criticalWindow.close();
		criticalWindow.requireNotVisible();
	}

	@Test
	public void testOpenCriticalPointButtonShowsOnlyCurrentlySelectedScenariosAndStrategies() {
		this.window.list("scenarioList").clickItem(2);
		this.window.button("runAnalysisButton").click();
		this.window.table("comparisonTable").requireRowCount(2);

		// Deselect scenario 0 so ONLY scenario 2 (Cautious) remains selected, without clicking Run again
		this.window.list("scenarioList").clickItem(0);
		this.window.button("openCriticalPointButton").click();

		FrameFixture criticalWindow = WindowFinder.findFrame("criticalPointAnalysisFrame").using(this.window.robot());
		criticalWindow.requireVisible();
		criticalWindow.comboBox("criticalRunSelector").requireItemCount(1);
		assertThat(selectedRunText(criticalWindow)).contains("Scenario - Cautious", "[Cautious]");
		assertThat(criticalWindow.target().getTitle()).contains("Scenario - Cautious", "[Cautious]");
		criticalWindow.close();
		criticalWindow.requireNotVisible();

		// Override strategy from Cautious to Greedy without clicking Run again
		this.window.list("strategyList").clickItem(strategyIndexOf(Cautious.class));
		this.window.list("strategyList").clickItem(strategyIndexOf(Greedy.class));
		this.window.button("openCriticalPointButton").click();

		FrameFixture overriddenWindow = WindowFinder.findFrame("criticalPointAnalysisFrame").using(this.window.robot());
		overriddenWindow.requireVisible();
		overriddenWindow.comboBox("criticalRunSelector").requireItemCount(1);
		assertThat(selectedRunText(overriddenWindow)).contains("Scenario - Cautious", "[Greedy]");
		assertThat(overriddenWindow.target().getTitle()).contains("Scenario - Cautious", "[Greedy]");
		overriddenWindow.close();

		this.window.table("comparisonTable").requireRowCount(2);
	}

	@Test
	public void testClickingMultipleScenariosTogglesSelectionWithoutDeselectingPreviousAndSyncsStrategies() {
		// Initially index 0 (Random) is selected
		assertThat(selectedScenarioIndices()).containsExactly(0);
		assertThat(selectedStrategyClasses()).containsExactly(Random.class);

		// Clicking index 2 (Cautious) must keep index 0 selected and add Cautious below
		this.window.list("scenarioList").clickItem(2);
		assertThat(selectedScenarioIndices()).containsExactly(0, 2);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Cautious.class);
		assertThat(this.window.label("statusBar").text()).contains("Ready: 2 scenario(s) and 2 strategy(ies) selected");

		// Clicking index 1 (Greedy) must keep 0 and 2 selected and add Greedy below
		this.window.list("scenarioList").clickItem(1);
		assertThat(selectedScenarioIndices()).containsExactly(0, 1, 2);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Greedy.class, Cautious.class);
		assertThat(this.window.label("statusBar").text()).contains("Ready: 3 scenario(s) and 3 strategy(ies) selected");

		// Clicking index 2 again toggles ONLY index 2 off and removes Cautious
		this.window.list("scenarioList").clickItem(2);
		assertThat(selectedScenarioIndices()).containsExactly(0, 1);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Greedy.class);
		assertThat(this.window.label("statusBar").text()).contains("Ready: 2 scenario(s) and 2 strategy(ies) selected");

		// Running analysis evaluates the 2 selected scenarios with their assigned strategies
		this.window.button("runAnalysisButton").click();
		this.window.table("comparisonTable").requireRowCount(2);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(0), "Scenario - Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(2), "Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(0), "Scenario - Greedy");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(2), "Greedy");
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 2 scenario(s)");
	}

	@Test
	public void testClickingMultipleStrategiesTogglesSelectionWithoutDeselectingPreviousAndOverridesXmlStrategy() {
		int randomIdx = strategyIndexOf(Random.class);
		int greedyIdx = strategyIndexOf(Greedy.class);
		int lhfIdx = strategyIndexOf(LowHangingFruit.class);

		// Initially Scenario 0 (Random) and Random strategy are selected
		assertThat(selectedStrategyClasses()).containsExactly(Random.class);

		// Click Greedy -> both Random and Greedy must be selected
		this.window.list("strategyList").clickItem(greedyIdx);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Greedy.class);

		// Click LowHangingFruit -> all 3 must be selected
		this.window.list("strategyList").clickItem(lhfIdx);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Greedy.class, LowHangingFruit.class);

		// Click Random again -> toggles ONLY Random off, leaving Greedy and LowHangingFruit
		this.window.list("strategyList").clickItem(randomIdx);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Greedy.class, LowHangingFruit.class);

		// Run analysis -> must run ONLY Greedy and LowHangingFruit (not unselected Random)
		this.window.button("runAnalysisButton").click();
		this.window.table("comparisonTable").requireRowCount(2);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(0), "Scenario - Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(2), "Greedy");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(0), "Scenario - Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(2), "LowHangingFruit");
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 2 scenario(s)");
	}

	@Test
	public void testDeselectingScenarioAndSelectingAnotherAssignsOnlyNewScenarioStrategy() {
		// Toggle index 0 off -> nothing selected in either list, UI informs the user
		this.window.list("scenarioList").clickItem(0);
		this.window.list("scenarioList").requireNoSelection();
		this.window.list("strategyList").requireNoSelection();
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();
		assertThat(this.window.label("statusBar").text()).contains("No scenario or strategy selected");

		// Now click index 2 (Cautious) -> ONLY Cautious is assigned below
		this.window.list("scenarioList").clickItem(2);
		assertThat(selectedScenarioIndices()).containsExactly(2);
		assertThat(selectedStrategyClasses()).containsExactly(Cautious.class);
		this.window.button("openPetriNetButton").requireEnabled();
		this.window.button("openCriticalPointButton").requireEnabled();
		assertThat(this.window.label("statusBar").text()).contains("Ready: 1 scenario(s) and 1 strategy(ies) selected");

		// Add index 1 (Greedy) and an extra strategy (LowHangingFruit) -> status bar counts must update live
		this.window.list("scenarioList").clickItem(1);
		assertThat(this.window.label("statusBar").text()).contains("Ready: 2 scenario(s) and 2 strategy(ies) selected");
		this.window.list("strategyList").clickItem(strategyIndexOf(LowHangingFruit.class));
		assertThat(this.window.label("statusBar").text()).contains("Ready: 2 scenario(s) and 3 strategy(ies) selected");
	}

	@Test
	public void testManualStrategySelectionIsPreservedWhenUnrelatedScenarioIsDeselected() {
		int lhfIdx = strategyIndexOf(LowHangingFruit.class);

		// Manually add LowHangingFruit
		this.window.list("strategyList").clickItem(lhfIdx);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, LowHangingFruit.class);

		// Add Scenario 2 (Cautious) then remove Scenario 2
		this.window.list("scenarioList").clickItem(2);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Cautious.class, LowHangingFruit.class);

		this.window.list("scenarioList").clickItem(2);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, LowHangingFruit.class);
	}

	@Test
	public void testTwoScenariosSharingSameStrategyKeepStrategySelectedUntilBothDeselected() {
		this.window.cleanUp();
		AttackScenario firstRandom = createScenario(
			uuid("21"),
			"Random A",
			this.graph,
			new Random(),
			this.accessA1,
			this.goalG1
		);
		AttackScenario secondRandom = createScenario(
			uuid("22"),
			"Random B",
			this.graph,
			new Random(),
			this.accessA1,
			this.goalG2
		);
		this.window = openViewerFrame(List.of(firstRandom, secondRandom));

		// Select secondRandom as well
		this.window.list("scenarioList").clickItem(1);
		assertThat(selectedScenarioIndices()).containsExactly(0, 1);
		assertThat(selectedStrategyClasses()).containsExactly(Random.class);

		// Deselect firstRandom -> Random must remain selected for secondRandom
		this.window.list("scenarioList").clickItem(0);
		assertThat(selectedScenarioIndices()).containsExactly(1);
		assertThat(selectedStrategyClasses()).containsExactly(Random.class);

		// Deselect secondRandom -> Random is now deselected too
		this.window.list("scenarioList").clickItem(1);
		this.window.list("scenarioList").requireNoSelection();
		this.window.list("strategyList").requireNoSelection();
	}

	@Test
	public void testSelectAllAndClearSelectionButtonsForBothScenariosAndStrategies() {
		this.window.button("clearScenariosButton").click();
		this.window.list("scenarioList").requireNoSelection();
		this.window.list("strategyList").requireNoSelection();
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();

		this.window.button("selectAllScenariosButton").click();
		assertThat(selectedScenarioIndices()).containsExactly(0, 1, 2);
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(Random.class, Greedy.class, Cautious.class);
		this.window.button("openPetriNetButton").requireEnabled();
		this.window.button("openCriticalPointButton").requireEnabled();
		assertThat(this.window.label("statusBar").text()).contains("Ready: 3 scenario(s) and 3 strategy(ies) selected");

		this.window.button("clearStrategiesButton").click();
		this.window.list("strategyList").requireNoSelection();
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();
		assertThat(this.window.label("statusBar").text()).contains("No strategy selected");

		this.window.button("selectAllStrategiesButton").click();
		assertThat(selectedStrategyClasses()).containsExactlyInAnyOrder(
			Random.class,
			Greedy.class,
			Cautious.class,
			LowHangingFruit.class
		);
		this.window.button("openPetriNetButton").requireEnabled();
		this.window.button("openCriticalPointButton").requireEnabled();
		assertThat(this.window.label("statusBar").text()).contains("Ready: 3 scenario(s) and 4 strategy(ies) selected");
	}

	@Test
	public void testSelectAllOnSingleScenarioKeepsScenarioSelectedInsteadOfTogglingOff() {
		this.window.cleanUp();
		AttackScenario single = createScenario(
			uuid("31"),
			"Only Scenario",
			this.graph,
			new Greedy(),
			this.accessA1,
			this.goalG1
		);
		this.window = openViewerFrame(List.of(single));

		assertThat(selectedScenarioIndices()).containsExactly(0);
		assertThat(selectedStrategyClasses()).containsExactly(Greedy.class);

		this.window.button("selectAllScenariosButton").click();
		assertThat(selectedScenarioIndices()).containsExactly(0);
		assertThat(selectedStrategyClasses()).containsExactly(Greedy.class);
	}

	@Test
	public void testBorderCasesWhenNothingSelectedOrMissingStrategyOrMissingScenarioOrEmptyFolder() {
		// 1. Scenario selected, NO strategy selected -> status warns immediately and run refuses
		this.window.button("clearStrategiesButton").click();
		assertThat(this.window.label("statusBar").text()).contains("No strategy selected");
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();

		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Select at least one strategy");
		// Existing table from initial run remains intact
		this.window.table("comparisonTable").requireRowCount(1);

		// 2. NO scenario selected, strategy selected -> status warns immediately and run refuses
		this.window.button("clearScenariosButton").click();
		this.window.list("strategyList").clickItem(strategyIndexOf(Greedy.class));
		assertThat(this.window.label("statusBar").text()).contains("No scenario selected");
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();

		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Select at least one scenario");

		// 3. NEITHER scenario NOR strategy selected -> status warns immediately and run refuses
		this.window.button("clearStrategiesButton").click();
		assertThat(this.window.label("statusBar").text()).contains("No scenario or strategy selected");
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();

		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Select at least one scenario and at least one strategy");

		// 4. Empty scenarios list (e.g. empty folder)
		this.window.cleanUp();
		this.window = openViewerFrame(List.of());
		this.window.list("scenarioList").requireItemCount(0);
		this.window.table("comparisonTable").requireRowCount(0);
		this.window.button("openPetriNetButton").requireDisabled();
		this.window.button("openCriticalPointButton").requireDisabled();
		assertThat(this.window.label("statusBar").text()).contains("No scenario XML files found");

		this.window.button("selectAllScenariosButton").click();
		assertThat(this.window.label("statusBar").text()).contains("No scenarios available");

		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("No scenarios available");
	}

	@Test
	public void testDeduplicationAvoidsDuplicateVariantsForIdenticalScenarioSignatures() {
		this.window.button("selectAllScenariosButton").click();
		this.window.button("selectAllStrategiesButton").click();
		this.window.button("runAnalysisButton").click();

		// All 3 scenarios share the same AttackScenarioSignature -> 3 originals + 1 LowHangingFruit variant = 4 rows
		this.window.table("comparisonTable").requireRowCount(4);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(2), "Random");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(2), "Greedy");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(2).column(2), "Cautious");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(3).column(2), "LowHangingFruit");
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 4 scenario(s)");
	}

	@Test
	public void testDistinctScenariosWithSameNameAndMultipleStrategiesDoNotCollideOnChartSeries() {
		this.window.cleanUp();
		AttackScenario targetG1 = createScenario(
			uuid("41"),
			"Same Name",
			this.graph,
			new Random(),
			this.accessA1,
			this.goalG1
		);
		AttackScenario targetG2 = createScenario(
			uuid("42"),
			"Same Name",
			this.graph,
			new Greedy(),
			this.accessA1,
			this.goalG2
		);
		this.window = openViewerFrame(List.of(targetG1, targetG2));

		this.window.button("selectAllScenariosButton").click();
		this.window.button("runAnalysisButton").click();

		// 2 distinct signatures x 2 strategies = 4 rows, no JFreeChart duplicate series exception
		this.window.table("comparisonTable").requireRowCount(4);
		assertThat(this.window.label("statusBar").text()).contains("Analyzed 4 scenario(s)");
	}

	@Test
	public void testCustomTimeStepInToolbarRecomputesAnalysisUsingScenarioTimeBound() {
		this.window.textBox("timeStepField").setText("1.0");
		this.window.button("runAnalysisButton").click();

		assertThat(this.window.label("statusBar").text()).contains("t = 0..10.0", "dt = 1.0");
		this.window.table("comparisonTable").requireRowCount(1);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(3), "10.0");
	}

	@Test
	public void testInvalidTimeStepUpdatesStatusBarWithoutCrashing() {
		this.window.textBox("timeStepField").setText("-5");
		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Invalid");

		this.window.textBox("timeStepField").setText("15.0");
		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Invalid", "10.0");

		this.window.textBox("timeStepField").setText("abc");
		this.window.button("runAnalysisButton").click();
		assertThat(this.window.label("statusBar").text()).contains("Invalid numeric");
	}

	@Test
	public void testMixedScenarioTimeBoundsAnalyzeEachScenarioToItsOwnHorizon() {
		this.window.cleanUp();
		AttackScenario shortHorizon = createScenario(
			uuid("61"),
			"Short Horizon",
			this.graph,
			new Random(),
			6.0,
			this.accessA1,
			this.goalG1
		);
		AttackScenario longHorizon = createScenario(
			uuid("62"),
			"Long Horizon",
			this.graph,
			new Greedy(),
			15.0,
			this.accessA1,
			this.goalG1
		);
		this.window = openViewerFrame(List.of(shortHorizon, longHorizon));

		this.window.table("comparisonTable").requireRowCount(1);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(3), "6.0");
		assertThat(this.window.label("statusBar").text()).contains("t = 0..6.0");

		this.window.button("selectAllScenariosButton").click();
		this.window.button("runAnalysisButton").click();

		this.window.table("comparisonTable").requireRowCount(4);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(0), "Short Horizon");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(3), "6.0");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(0), "Long Horizon");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(1).column(3), "15.0");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(2).column(0), "Short Horizon");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(2).column(3), "6.0");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(3).column(0), "Long Horizon");
		this.window.table("comparisonTable").requireCellValue(TableCell.row(3).column(3), "15.0");
		assertThat(this.window.label("statusBar").text()).contains("t = per-scenario (6.0..15.0)");

		// Deselect scenario 0 so only Long Horizon (T=15.0) remains
		this.window.list("scenarioList").clickItem(0);
		this.window.button("runAnalysisButton").click();
		this.window.table("comparisonTable").requireRowCount(1);
		this.window.table("comparisonTable").requireCellValue(TableCell.row(0).column(3), "15.0");
		assertThat(this.window.label("statusBar").text()).contains("t = 0..15.0");

		this.window.button("openCriticalPointButton").click();
		FrameFixture criticalWindow = WindowFinder.findFrame("criticalPointAnalysisFrame").using(this.window.robot());
		criticalWindow.requireVisible();
		assertThat(criticalWindow.label("criticalSummaryLabel").text()).contains("T=15.0");
		criticalWindow.close();
	}

	@Test
	public void testSwitchTabsInChartsTabbedPane() {
		this.window.tabbedPane("chartsTabbedPane").selectTab(1);
		this.window.tabbedPane("chartsTabbedPane").requireSelectedTab(Index.atIndex(1));

		this.window.tabbedPane("chartsTabbedPane").selectTab(3);
		this.window.tabbedPane("chartsTabbedPane").requireSelectedTab(Index.atIndex(3));

		this.window.tabbedPane("chartsTabbedPane").selectTab(4);
		this.window.tabbedPane("chartsTabbedPane").requireSelectedTab(Index.atIndex(4));
	}

	@Test
	public void testDetectionBreakdownTabSwitchesRunsAndTogglesStackedAreaMode() {
		this.window.list("scenarioList").clickItem(2);
		this.window.button("runAnalysisButton").click();
		this.window.tabbedPane("chartsTabbedPane").selectTab(4);

		this.window.comboBox("detectionBreakdownRunSelector").requireItemCount(2);
		this.window.checkBox("detectionBreakdownStackedCheckBox").requireSelected();
		String firstSummary = this.window.label("detectionBreakdownSummaryLabel").text();
		assertThat(firstSummary).contains("Total P(Det):", "Vertex:", "Ongoing:", "Failure:");

		this.window.comboBox("detectionBreakdownRunSelector").selectItem(1);
		String secondSummary = this.window.label("detectionBreakdownSummaryLabel").text();
		assertThat(secondSummary).contains("Total P(Det):");
		assertThat(secondSummary).isNotEqualTo(firstSummary);

		this.window.checkBox("detectionBreakdownStackedCheckBox").uncheck();
		this.window.checkBox("detectionBreakdownStackedCheckBox").requireNotSelected();
		this.window.checkBox("detectionBreakdownStackedCheckBox").check();
		this.window.checkBox("detectionBreakdownStackedCheckBox").requireSelected();
	}

	@Test
	public void testOpenPetriNetButtonOpensPetriNetViewerWindowWithSelectedStrategy() {
		// Deselect scenario 0, select scenario 1 (Greedy), open PetriNetViewer
		this.window.list("scenarioList").clickItem(0);
		this.window.list("scenarioList").clickItem(1);
		this.window.button("openPetriNetButton").click();

		FrameFixture petriNetWindow = WindowFinder.findFrame("petriNetViewerFrame").using(this.window.robot());
		petriNetWindow.requireVisible();
		assertThat(petriNetWindow.target().getTitle()).contains("Scenario - Greedy", "[Greedy]");
		petriNetWindow.comboBox("petriNetScenarioSelector").requireItemCount(1);
		petriNetWindow.label("subNetTitleLabel").requireText(Pattern.compile("^Step Sub-Net:.*"));
		petriNetWindow.close();
		petriNetWindow.requireNotVisible();

		// Override strategy to Cautious only and verify PetriNetViewer opens with Cautious
		this.window.list("strategyList").clickItem(strategyIndexOf(Greedy.class));
		this.window.list("strategyList").clickItem(strategyIndexOf(Cautious.class));
		this.window.button("openPetriNetButton").click();

		FrameFixture overriddenWindow = WindowFinder.findFrame("petriNetViewerFrame").using(this.window.robot());
		overriddenWindow.requireVisible();
		assertThat(overriddenWindow.target().getTitle()).contains("Scenario - Greedy", "[Cautious]");
		overriddenWindow.close();
	}

	@Test
	public void testOpenPetriNetButtonPopulatesScenarioSelectorForMultipleSelectedScenarios() {
		this.window.list("scenarioList").clickItem(2);
		this.window.button("openPetriNetButton").click();

		FrameFixture petriNetWindow = WindowFinder.findFrame("petriNetViewerFrame").using(this.window.robot());
		petriNetWindow.requireVisible();
		petriNetWindow.comboBox("petriNetScenarioSelector").requireItemCount(2);
		assertThat(petriNetWindow.target().getTitle()).contains("Scenario - Random", "[Random]");

		petriNetWindow.comboBox("petriNetScenarioSelector").selectItem(1);
		assertThat(petriNetWindow.target().getTitle()).contains("Scenario - Cautious", "[Cautious]");

		petriNetWindow.close();
	}

	@Test
	public void testRepeatedClicksReuseExistingPetriNetAndCriticalPointWindows() {
		this.window.button("openPetriNetButton").click();
		FrameFixture firstPetriWindow = WindowFinder.findFrame("petriNetViewerFrame").using(this.window.robot());
		firstPetriWindow.requireVisible();
		Frame firstPetriFrame = firstPetriWindow.target();
		assertThat(firstPetriFrame.getTitle()).contains("Scenario - Random", "[Random]");

		// Switch selection while Petri Net Viewer is still open -> reuses the same JFrame
		this.window.list("scenarioList").clickItem(2);
		this.window.list("scenarioList").clickItem(0);
		this.window.button("openPetriNetButton").click();

		FrameFixture reusedPetriWindow = WindowFinder.findFrame("petriNetViewerFrame").using(this.window.robot());
		reusedPetriWindow.requireVisible();
		assertThat(reusedPetriWindow.target()).isSameAs(firstPetriFrame);
		assertThat(reusedPetriWindow.target().getTitle()).contains("Scenario - Cautious", "[Cautious]");

		this.window.button("openCriticalPointButton").click();
		FrameFixture firstCriticalWindow = WindowFinder.findFrame("criticalPointAnalysisFrame").using(this.window.robot());
		firstCriticalWindow.requireVisible();
		Frame firstCriticalFrame = firstCriticalWindow.target();
		assertThat(firstCriticalFrame.getTitle()).contains("Scenario - Cautious", "[Cautious]");

		// Switch selection while Critical Point Analysis is still open -> reuses the same JFrame
		this.window.list("scenarioList").clickItem(1);
		this.window.list("scenarioList").clickItem(2);
		this.window.button("openCriticalPointButton").click();

		FrameFixture reusedCriticalWindow = WindowFinder.findFrame("criticalPointAnalysisFrame").using(this.window.robot());
		reusedCriticalWindow.requireVisible();
		assertThat(reusedCriticalWindow.target()).isSameAs(firstCriticalFrame);
		assertThat(reusedCriticalWindow.target().getTitle()).contains("Scenario - Greedy", "[Greedy]");

		reusedPetriWindow.close();
		reusedCriticalWindow.close();
	}

	@Test
	public void testConstructorWhenScenariosListOrDirectoryIsNullThrowsNullPointerException() {
		assertThatExceptionOfType(NullPointerException.class)
			.isThrownBy(() -> new ScenarioComparisonViewer((List<AttackScenario>) null));
		assertThatExceptionOfType(NullPointerException.class)
			.isThrownBy(() -> new ScenarioComparisonViewer((Path) null));
	}

	private static FrameFixture openViewerFrame(List<AttackScenario> scenarios) {
		JFrame[] frameHolder = new JFrame[1];
		GuiActionRunner.execute(() -> {
			ScenarioComparisonViewer viewer = new ScenarioComparisonViewer(scenarios);
			JFrame f = new JFrame("Scenario Comparison Viewer Test");
			f.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
			f.setContentPane(viewer);
			frameHolder[0] = f;
		});
		FrameFixture fixture = new FrameFixture(frameHolder[0]);
		fixture.show(new Dimension(1280, 820));
		return fixture;
	}

	private int[] selectedScenarioIndices() {
		if (!(this.window.robot().finder().findByName("scenarioList") instanceof JList<?> list)) {
			throw new AssertionError("scenarioList not found");
		}
		int[][] selectedHolder = new int[1][];
		GuiActionRunner.execute(() -> selectedHolder[0] = list.getSelectedIndices());
		return selectedHolder[0];
	}

	private List<Class<?>> selectedStrategyClasses() {
		if (!(this.window.robot().finder().findByName("strategyList") instanceof JList<?> list)) {
			throw new AssertionError("strategyList not found");
		}
		List<Class<?>> selected = new ArrayList<>();
		GuiActionRunner.execute(() -> {
			for (Object item : list.getSelectedValuesList()) {
				if (item instanceof Class<?> strategyClass) {
					selected.add(strategyClass);
				}
			}
		});
		return selected;
	}

	private int strategyIndexOf(Class<? extends AttackStrategy> strategyClass) {
		if (!(this.window.robot().finder().findByName("strategyList") instanceof JList<?> list)) {
			throw new AssertionError("strategyList not found");
		}
		int[] indexHolder = new int[1];
		GuiActionRunner.execute(() -> {
			int size = list.getModel().getSize();
			indexHolder[0] = -1;
			for (int i = 0; i < size; i++) {
				if (strategyClass.equals(list.getModel().getElementAt(i))) {
					indexHolder[0] = i;
					break;
				}
			}
		});
		assertThat(indexHolder[0]).isGreaterThanOrEqualTo(0);
		return indexHolder[0];
	}

	private String selectedRunText(FrameFixture targetWindow) {
		if (!(targetWindow.robot().finder().findByName("criticalRunSelector") instanceof JComboBox<?> combo)) {
			throw new AssertionError("criticalRunSelector not found");
		}
		String[] textHolder = new String[1];
		GuiActionRunner.execute(() -> {
			Object item = combo.getSelectedItem();
			textHolder[0] = item != null ? item.toString() : "";
		});
		return textHolder[0];
	}

	private List<String> criticalGraphStepStyles(FrameFixture targetWindow) {
		if (!(targetWindow.robot().finder().findByName("criticalGraphComponent") instanceof mxGraphComponent comp)) {
			throw new AssertionError("criticalGraphComponent not found");
		}
		List<String> styles = new ArrayList<>();
		GuiActionRunner.execute(() -> {
			mxGraph g = comp.getGraph();
			for (Object cell : g.getChildVertices(g.getDefaultParent())) {
				if (cell instanceof mxCell mx && mx.getStyle() != null) {
					String base = mx.getStyle().split(";")[0];
					if (base.startsWith("step")) {
						styles.add(base);
					}
				}
			}
		});
		return styles;
	}

	private static AttackScenario createScenario(
		UUID scenarioUuid,
		String name,
		AttackGraph graph,
		AttackStrategy strategy,
		Access initialAccess,
		Goal... targets
	) {
		return createScenario(scenarioUuid, name, graph, strategy, 10.0, initialAccess, targets);
	}

	private static AttackScenario createScenario(
		UUID scenarioUuid,
		String name,
		AttackGraph graph,
		AttackStrategy strategy,
		double timeBound,
		Access initialAccess,
		Goal... targets
	) {
		AttackScenarioBuilder builder = AttackScenarioBuilder.create()
			.withUuid(scenarioUuid)
			.withName(name)
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(timeBound)
			.withStrategy(strategy)
			.withFailCondition(AnyDetection.get())
			.addVertexToInitialMarking(initialAccess);
		for (Goal target : targets) {
			builder.addTarget(target);
		}
		return builder.build();
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
