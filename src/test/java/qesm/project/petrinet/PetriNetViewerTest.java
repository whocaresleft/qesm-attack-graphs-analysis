package qesm.project.petrinet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.swing.JFrame;
import javax.swing.WindowConstants;

import org.assertj.swing.core.MouseButton;
import org.assertj.swing.edt.GuiActionRunner;
import org.assertj.swing.fixture.FrameFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mxgraph.model.mxCell;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;

import qesm.project.common.Exponential;
import qesm.project.common.GoalCombination;
import qesm.project.common.NoneDistribution;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.AttackGraphBuilder;
import qesm.project.graph.step.Step;
import qesm.project.graph.step.StepBuilder;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.graph.vertex.Skill;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.AnyDetection;
import qesm.project.scenario.failcondition.NeverFail;
import qesm.project.scenario.strategy.Random;

public class PetriNetViewerTest {

	private Access accessA1;
	private Goal goalG1;
	private AttackGraph graph;
	private FrameFixture window;

	@BeforeEach
	public void setup() {
		accessA1 = Access.create(uuid("a1"), "A1", Exponential.fromRate(0.05));
		Access accessA2 = Access.create(uuid("a2"), "A2", NoneDistribution.get());
		Skill skillS1 = Skill.create(uuid("c1"), "S1");
		Knowledge knowledgeK1 = Knowledge.create(uuid("d1"), "K1");
		goalG1 = Goal.create(uuid("e1"), "G1", 10.0, Exponential.fromRate(0.1));
		Goal goalG2 = Goal.create(uuid("e2"), "G2", 5.0, NoneDistribution.get());

		Step stepSt1 = StepBuilder.create()
			.withUuid(uuid("51"))
			.withName("ST1")
			.withSuccessProbability(0.6)
			.withFailureProbability(0.3)
			.withFailureDetectedProbability(0.1)
			.withDuration(Exponential.fromRate(1.0))
			.withDetectionTime(Exponential.fromRate(0.1))
			.addRequirement(accessA1)
			.addRequirement(skillS1)
			.addRequirement(knowledgeK1)
			.addOutcome(accessA2)
			.addOutcome(goalG1)
			.build();

		Step stepSt2 = StepBuilder.create()
			.withUuid(uuid("52"))
			.withName("ST2")
			.withSuccessProbability(1.0)
			.withFailureProbability(0.0)
			.withFailureDetectedProbability(0.0)
			.withDuration(Exponential.fromRate(2.0))
			.addRequirement(accessA1)
			.addOutcome(goalG2)
			.build();

		graph = AttackGraphBuilder.create()
			.withUuid(uuid("01"))
			.withName("graph")
			.addVertex(accessA1)
			.addVertex(accessA2)
			.addVertex(skillS1)
			.addVertex(knowledgeK1)
			.addVertex(goalG1)
			.addVertex(goalG2)
			.addStep(stepSt1)
			.addStep(stepSt2)
			.build();

		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("02"))
			.withName("scenario")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(100.0)
			.withStrategy(new Random())
			.withFailCondition(AnyDetection.get())
			.addTarget(goalG1)
			.addVertexToInitialMarking(accessA1)
			.addVertexToInitialMarking(skillS1)
			.addVertexToInitialMarking(knowledgeK1)
			.build();

		AttackScenarioPetriNet scenarioPetriNet = AttackScenarioPetriNetMapper.get().map(scenario);

		JFrame[] frameHolder = new JFrame[1];
		GuiActionRunner.execute(() -> {
			PetriNetViewer viewer = new PetriNetViewer(scenarioPetriNet);
			JFrame f = new JFrame("Petri Net Viewer Test");
			f.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
			f.setContentPane(viewer);
			frameHolder[0] = f;
		});
		window = new FrameFixture(Objects.requireNonNull(frameHolder[0]));
		window.show(new Dimension(1360, 860));
	}

	@AfterEach
	public void tearDown() {
		if (window != null) {
			window.cleanUp();
		}
	}

	@Test
	public void testInitialViewShowsCollapsedStepsAndSelectsFirstEnabledStep() {
		window.label("subNetTitleLabel").requireText(Pattern.compile("^Step Sub-Net: ST1\\b.*"));
		assertThat(window.textBox("detailsArea").text()).contains("STEP SUB-NET: ST1");
		window.button("expandStepButton").requireEnabled();
		window.checkBox("showAttackerIdleCheckBox").requireNotSelected();
		window.checkBox("showVertexDetectionsCheckBox").requireNotSelected();
		assertThat(window.label("statusBar").text())
			.contains("Layout: Horizontal (Left -> Right)", "2 collapsed / 0 expanded steps");
		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(8);
		assertThat(getGraphEdgeCount("mainGraphComponent")).isEqualTo(7);
		assertThat(getGraphVertexCount("subNetGraphComponent")).isEqualTo(16);
	}

	@Test
	public void testInitialViewWhenNoStepIsEnabledFallsBackToFirstStep() {
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("03"))
			.withName("noInitialTokensScenario")
			.withGraph(graph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(100.0)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.addTarget(goalG1)
			.build();

		replaceViewerWith(AttackScenarioPetriNetMapper.get().map(scenario));

		window.label("subNetTitleLabel").requireText(Pattern.compile("^Step Sub-Net: ST1\\b.*"));
		window.button("expandStepButton").requireEnabled();
	}

	@Test
	public void testInitialViewWhenGraphHasNoStepsShowsOverviewAndDisablesExpandButton() {
		AttackGraph steplessGraph = AttackGraphBuilder.create()
			.withUuid(uuid("04"))
			.withName("stepless")
			.addVertex(accessA1)
			.addVertex(goalG1)
			.build();
		AttackScenario scenario = AttackScenarioBuilder.create()
			.withUuid(uuid("05"))
			.withName("steplessScenario")
			.withGraph(steplessGraph)
			.withGoalCombination(GoalCombination.ANY)
			.withTimeBound(100.0)
			.withStrategy(new Random())
			.withFailCondition(NeverFail.get())
			.addTarget(goalG1)
			.build();

		replaceViewerWith(AttackScenarioPetriNetMapper.get().map(scenario));

		window.label("subNetTitleLabel").requireText("Sub-Network");
		window.button("expandStepButton").requireDisabled();
		assertThat(window.textBox("detailsArea").text()).contains(
			"High-Level Attack Petri Net",
			"Steps (collapsed sub-nets): 0 (expanded: 0)",
			"Vertex places: 2"
		);
	}

	@Test
	public void testClickStepInMainGraphRendersStepSubNetworkAndDetails() {
		clickMainGraphCellByName("ST2", 1);

		window.label("subNetTitleLabel").requireText(Pattern.compile("^Step Sub-Net: ST2\\b.*"));
		assertThat(getGraphVertexCount("subNetGraphComponent")).isEqualTo(8);
		assertThat(getGraphEdgeCount("subNetGraphComponent")).isPositive();
		assertThat(window.textBox("detailsArea").text()).contains("STEP SUB-NET: ST2", "A1", "ST2_execution", "G2");
		window.button("expandStepButton").requireEnabled();
	}

	@Test
	public void testClickVertexInMainGraphRendersVertexContextAndDetails() {
		clickMainGraphCellByName("A1", 1);

		window.label("subNetTitleLabel").requireText("Vertex Context: A1");
		assertThat(getGraphVertexCount("subNetGraphComponent")).isEqualTo(5);
		assertThat(window.textBox("detailsArea").text())
			.contains("PLACE: A1", "Attack graph vertex place", "Initial tokens: 1");
		window.button("expandStepButton").requireDisabled();
	}

	@Test
	public void testClickPlaceAndTransitionInSubNetworkUpdatesDetailsArea() {
		clickGraphCellByName("subNetGraphComponent", "A1", 1);
		assertThat(window.textBox("detailsArea").text()).contains("PLACE: A1", "Attack graph vertex place");

		clickGraphCellByName("subNetGraphComponent", "ST1_execution", 1);
		assertThat(window.textBox("detailsArea").text()).contains("TRANSITION: ST1_execution", "Exponential / Timed");
	}

	@Test
	public void testClickEmptyBackgroundInMainGraphClearsStepSelectionAndShowsOverview() {
		mxGraphComponent graphComponent = findGraphComponent("mainGraphComponent");
		Point[] emptyHolder = new Point[1];
		GuiActionRunner.execute(() -> {
			Rectangle visible = graphComponent.getGraphControl().getVisibleRect();
			Point candidate = new Point(visible.x + visible.width - 10, visible.y + visible.height - 10);
			if (graphComponent.getCellAt(candidate.x, candidate.y) != null) {
				candidate = new Point(visible.x + 2, visible.y + 2);
			}
			assertThat(graphComponent.getCellAt(candidate.x, candidate.y)).isNull();
			emptyHolder[0] = candidate;
		});
		window.robot().waitForIdle();
		window.robot().click(
			graphComponent.getGraphControl(),
			Objects.requireNonNull(emptyHolder[0]),
			MouseButton.LEFT_BUTTON,
			1
		);
		window.robot().waitForIdle();

		window.button("expandStepButton").requireDisabled();
		assertThat(window.textBox("detailsArea").text()).contains("High-Level Attack Petri Net");
	}

	@Test
	public void testDoubleClickStepInMainGraphExpandsAndCollapsesStepInline() {
		clickMainGraphCellByName("ST1", 2);

		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(17);
		assertThat(window.label("statusBar").text()).contains("1 collapsed / 1 expanded steps");

		clickMainGraphCellByName("ST1_execution", 2);

		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(8);
		assertThat(window.label("statusBar").text()).contains("2 collapsed / 0 expanded steps");
	}

	@Test
	public void testExpandCollapseStepButtonTogglesSelectedStep() {
		window.button("expandStepButton").click();

		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(17);
		assertThat(window.label("statusBar").text()).contains("1 collapsed / 1 expanded steps");

		window.button("expandStepButton").click();

		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(8);
		assertThat(window.label("statusBar").text()).contains("2 collapsed / 0 expanded steps");
	}

	@Test
	public void testExpandAllStepsAndCollapseAllStepsButtons() {
		window.button("expandAllButton").click();

		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(21);
		assertThat(window.label("statusBar").text()).contains("0 collapsed / 2 expanded steps");

		window.button("collapseAllButton").click();

		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(8);
		assertThat(window.label("statusBar").text()).contains("2 collapsed / 0 expanded steps");
	}

	@Test
	public void testShowAttackerIdleAndShowVertexDetectionsCheckBoxes() {
		window.checkBox("showAttackerIdleCheckBox").check();
		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(9);
		assertThat(getGraphEdgeCount("mainGraphComponent")).isEqualTo(9);

		window.checkBox("showAttackerIdleCheckBox").uncheck();
		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(8);
		assertThat(getGraphEdgeCount("mainGraphComponent")).isEqualTo(7);

		window.checkBox("showVertexDetectionsCheckBox").check();
		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(12);

		window.checkBox("showVertexDetectionsCheckBox").uncheck();
		assertThat(getGraphVertexCount("mainGraphComponent")).isEqualTo(8);
	}

	@Test
	public void testVerticalAndHorizontalLayoutButtonsUpdateStatusBar() {
		window.button("verticalLayoutButton").click();
		assertThat(window.label("statusBar").text()).contains("Layout: Vertical (Top -> Bottom)");

		window.button("horizontalLayoutButton").click();
		assertThat(window.label("statusBar").text()).contains("Layout: Horizontal (Left -> Right)");
	}

	@Test
	public void testNetOverviewButtonDisablesExpandStepButtonAndShowsOverviewDetails() {
		window.button("netOverviewButton").click();

		window.button("expandStepButton").requireDisabled();
		assertThat(window.textBox("detailsArea").text()).contains(
			"High-Level Attack Petri Net",
			"Steps (collapsed sub-nets): 2 (expanded: 0)",
			"Vertex places: 6"
		);
	}

	@Test
	public void testZoomAndFitButtonsExecuteAndKeepPositiveScale() {
		window.button("zoomInButton").click();
		window.button("zoomOutButton").click();
		window.button("resetZoomButton").click();
		window.button("fitMainGraphButton").click();
		window.button("fitSubNetButton").click();

		double mainScale = getGraphScale("mainGraphComponent");
		double subNetScale = getGraphScale("subNetGraphComponent");
		assertThat(mainScale).isFinite();
		assertThat(mainScale).isPositive();
		assertThat(subNetScale).isFinite();
		assertThat(subNetScale).isPositive();
	}

	@Test
	public void testConstructorWhenScenarioPetriNetIsNullThrowsNullPointerException() {
		assertThatExceptionOfType(NullPointerException.class)
			.isThrownBy(() -> new PetriNetViewer(null));
	}

	private void replaceViewerWith(AttackScenarioPetriNet customPetriNet) {
		if (!(window.target() instanceof JFrame frame)) {
			throw new AssertionError("Expected JFrame window target");
		}
		GuiActionRunner.execute(() -> {
			PetriNetViewer customViewer = new PetriNetViewer(customPetriNet);
			frame.setContentPane(customViewer);
			frame.revalidate();
			frame.repaint();
		});
		window.robot().waitForIdle();
	}

	private int getGraphVertexCount(String componentName) {
		mxGraphComponent graphComponent = findGraphComponent(componentName);
		int[] count = new int[1];
		GuiActionRunner.execute(() -> {
			mxGraph graph = graphComponent.getGraph();
			count[0] = graph.getChildVertices(graph.getDefaultParent()).length;
		});
		return count[0];
	}

	private int getGraphEdgeCount(String componentName) {
		mxGraphComponent graphComponent = findGraphComponent(componentName);
		int[] count = new int[1];
		GuiActionRunner.execute(() -> {
			mxGraph graph = graphComponent.getGraph();
			count[0] = graph.getChildEdges(graph.getDefaultParent()).length;
		});
		return count[0];
	}

	private double getGraphScale(String componentName) {
		mxGraphComponent graphComponent = findGraphComponent(componentName);
		double[] scale = new double[1];
		GuiActionRunner.execute(() -> scale[0] = graphComponent.getGraph().getView().getScale());
		return scale[0];
	}

	private void clickMainGraphCellByName(String name, int clickCount) {
		clickGraphCellByName("mainGraphComponent", name, clickCount);
	}

	private void clickGraphCellByName(String componentName, String name, int clickCount) {
		mxGraphComponent graphComponent = findGraphComponent(componentName);
		Point[] pointHolder = new Point[1];
		GuiActionRunner.execute(() -> {
			mxGraph graph = graphComponent.getGraph();
			Object cell = findVertexByName(graph, name);
			graphComponent.scrollCellToVisible(cell, true);
			mxCellState state = graph.getView().getState(cell);
			assertThat(state).isNotNull();
			pointHolder[0] = new Point((int) Math.round(state.getCenterX()), (int) Math.round(state.getCenterY()));
		});
		window.robot().waitForIdle();
		window.robot().click(
			graphComponent.getGraphControl(),
			Objects.requireNonNull(pointHolder[0]),
			MouseButton.LEFT_BUTTON,
			clickCount
		);
		window.robot().waitForIdle();
	}

	private mxGraphComponent findGraphComponent(String componentName) {
		if (window.robot().finder().findByName(componentName) instanceof mxGraphComponent component) {
			return component;
		}
		throw new AssertionError("Graph component not found: " + componentName);
	}

	private static Object findVertexByName(mxGraph graph, String name) {
		for (Object cell : graph.getChildVertices(graph.getDefaultParent())) {
			if (cell instanceof mxCell mx && mx.getValue() != null) {
				String label = mx.getValue().toString();
				if (label.equals(name) || label.startsWith(name + "\n")) {
					return cell;
				}
			}
		}
		throw new AssertionError("Cell not found in graph: " + name);
	}

	private static UUID uuid(String suffix) {
		return UUID.fromString("00000000-0000-0000-0000-" + "0".repeat(12 - suffix.length()) + suffix);
	}
}
