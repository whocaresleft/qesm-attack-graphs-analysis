package qesm.project.analysis;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.Icon;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import org.oristool.petrinet.Place;

import com.mxgraph.canvas.mxGraphics2DCanvas;
import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.shape.mxEllipseShape;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.util.mxUtils;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxStylesheet;

import qesm.project.common.Distribution;
import qesm.project.common.Exponential;
import qesm.project.common.UiTheme;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.step.Outcome;
import qesm.project.graph.step.Requirement;
import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.scenario.AttackScenario;

/**
 * Interactive visual Critical Point Analysis panel for the Blue Team (defender).
 * <p>
 * Renders the collapsed attack graph shaded by quantitative exposure and reach metrics from
 * {@link ScenarioAnalysisResult} — spotlighting active {@link Access} footholds (and missing sensors),
 * threatened {@link Goal} targets, and optionally active {@link Step} bottlenecks — alongside ranked
 * priority tables and a selected-node recommendation card.
 */
@SuppressWarnings("serial")
public class CriticalPointAnalysisPanel extends JPanel {

	static final String SHAPE_CRITICAL_PLACE = "criticalPlace";
	static final String STYLE_KEY_TOKENS = "tokens";
	static final String STYLE_KEY_DOUBLE_RING = "doubleRing";

	static final String STYLE_NEUTRAL_TRAIT_PLACE = "neutralTraitPlace";
	static final String STYLE_STEP_NEUTRAL = "stepNeutral";
	static final String STYLE_EDGE_ACTIVE = "edgeActive";
	static final String STYLE_EDGE_INACTIVE = "edgeInactive";
	static final String STYLE_EDGE_NEUTRAL = "edgeNeutral";

	private static final double PLACE_SIZE = 52.0;
	private static final double STEP_WIDTH = 160.0;
	private static final double STEP_HEIGHT = 46.0;
	private static final double EPSILON = 1e-6;

	private static final String[] TIER_FILLS = { "#ECEFF1", "#FFF9C4", "#FFCC80", "#FF8A65", "#EF5350" };
	private static final String[] TIER_STROKES = { "#90A4AE", "#B7950B", "#D35400", "#BF360C", "#7B1F1F" };
	private static final String[] STEP_FILLS = { "#F4F6F7", "#FEF9E7", "#FDEBD0", "#FADBD8", "#F1948A" };
	private static final String[] STEP_STROKES = { "#B0BEC5", "#B7950B", "#D35400", "#C0392B", "#7B1F1F" };
	private static final String COLOR_TRAIT_FILL = "#EEF2F5";
	private static final String COLOR_TRAIT_STROKE = "#95A5A6";
	private static final String COLOR_STEP_NEUTRAL_FILL = "#F8F9F9";
	private static final String COLOR_STEP_NEUTRAL_STROKE = "#95A5A6";

	static {
		mxGraphics2DCanvas.putShape(SHAPE_CRITICAL_PLACE, new CriticalPlaceShape());
	}

	private final mxGraph graph;
	private final mxGraphComponent graphComponent;
	private final JComboBox<ResultOption> runSelector = new JComboBox<>();
	private final JCheckBox highlightStepsCheckBox = new JCheckBox("Highlight Steps", true);
	private final JLabel summaryLabel = new JLabel();
	private final JTabbedPane rankingsTabs = new JTabbedPane();
	private final DefaultTableModel accessTableModel = createReadOnlyTableModel(
		new String[] { "Access", "Origin", "Exposure tau", "P(reach)", "Sensor", "P(catch)" }
	);
	private final DefaultTableModel stepTableModel = createReadOnlyTableModel(
		new String[] { "Step", "Exec tau", "Det Rate", "P(catch)" }
	);
	private final DefaultTableModel goalTableModel = createReadOnlyTableModel(
		new String[] { "Goal", "Value", "P(reach)", "E[Damage]" }
	);
	private final JTable accessTable = createRankingTable("accessRankingTable", this.accessTableModel);
	private final JTable stepTable = createRankingTable("stepRankingTable", this.stepTableModel);
	private final JTable goalTable = createRankingTable("goalRankingTable", this.goalTableModel);
	private final JTextArea detailsArea = createDetailsArea();

	private final Map<Object, Vertex> vertexByCell = new HashMap<>();
	private final Map<Object, Step> stepByCell = new HashMap<>();
	private final Map<UUID, Object> cellByNodeUuid = new HashMap<>();
	private final List<AccessMetrics> currentAccessMetrics = new ArrayList<>();
	private final List<StepMetrics> currentStepMetrics = new ArrayList<>();
	private final List<GoalMetrics> currentGoalMetrics = new ArrayList<>();
	private final Map<UUID, AccessMetrics> accessMetricsByUuid = new HashMap<>();
	private final Map<UUID, StepMetrics> stepMetricsByUuid = new HashMap<>();
	private final Map<UUID, GoalMetrics> goalMetricsByUuid = new HashMap<>();

	private ScenarioAnalysisResult currentResult;
	private int currentOrientation = SwingConstants.WEST;
	private boolean pendingFit = true;
	private boolean updatingControls = false;

	/**
	 * Creates the visual Critical Point Analysis dashboard panel.
	 */
	public CriticalPointAnalysisPanel() {
		super(new BorderLayout(0, 0));
		setName("criticalPointAnalysisPanel");
		setBackground(UiTheme.BG_APP);

		this.graph = createReadOnlyGraph();
		registerStyles(this.graph.getStylesheet());
		this.graphComponent = createGraphComponent(this.graph);
		this.graphComponent.setName("criticalGraphComponent");

		configureControls();
		installGraphInteractions();

		JPanel contentWrapper = new JPanel(new BorderLayout());
		contentWrapper.setOpaque(false);
		contentWrapper.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		contentWrapper.add(createMainContent(), BorderLayout.CENTER);

		add(createTopBar(), BorderLayout.NORTH);
		add(contentWrapper, BorderLayout.CENTER);

		clear("Run an analysis to inspect critical points.");
	}

	/**
	 * Populates the panel with analyzed results and selects the first run.
	 *
	 * @param results non-empty list of scenario analysis results
	 */
	public void setResults(List<ScenarioAnalysisResult> results) {
		this.updatingControls = true;
		try {
			DefaultComboBoxModel<ResultOption> model = new DefaultComboBoxModel<>();
			for (ScenarioAnalysisResult result : results) {
				model.addElement(new ResultOption(result));
			}
			this.runSelector.setModel(model);
			boolean hasResults = !results.isEmpty();
			this.runSelector.setEnabled(hasResults);
			if (hasResults) {
				this.runSelector.setSelectedIndex(0);
				displayResult(results.get(0));
			} else {
				clear("No analysis results available.");
			}
		} finally {
			this.updatingControls = false;
		}
	}

	/**
	 * Clears the graph and ranked tables and displays {@code message}.
	 *
	 * @param message status/empty-state text shown in the summary and detail area
	 */
	public void clear(String message) {
		this.updatingControls = true;
		try {
			this.currentResult = null;
			this.runSelector.setModel(new DefaultComboBoxModel<>());
			this.runSelector.setEnabled(false);
			clearGraphAndMetrics();
			this.accessTableModel.setRowCount(0);
			this.stepTableModel.setRowCount(0);
			this.goalTableModel.setRowCount(0);
			this.summaryLabel.setText("<html><i>" + escapeHtml(message) + "</i></html>");
			this.detailsArea.setText(message);
			this.detailsArea.setCaretPosition(0);
		} finally {
			this.updatingControls = false;
		}
	}

	/**
	 * Fits and centers the criticality graph within the current viewport once sized.
	 */
	public void fitGraph() {
		int viewWidth = this.graphComponent.getViewport().getWidth();
		int viewHeight = this.graphComponent.getViewport().getHeight();
		if (viewWidth <= 40 || viewHeight <= 40) {
			this.pendingFit = true;
			return;
		}
		this.pendingFit = false;
		this.graphComponent.zoomActual();
		mxRectangle bounds = this.graph.getGraphBounds();
		if (bounds != null && bounds.getWidth() > 0 && bounds.getHeight() > 0) {
			double scale = Math.min(
				1.0,
				Math.min((viewWidth - 28.0) / bounds.getWidth(), (viewHeight - 28.0) / bounds.getHeight())
			);
			this.graphComponent.zoomTo(Math.max(0.25, scale), true);
		}
		this.graphComponent.zoomAndCenter();
	}

	static String accessStyleName(int tier, boolean unmonitoredActive) {
		if (unmonitoredActive && tier > 0) {
			return "accessUnmonitoredTier" + tier;
		}
		return "accessTier" + tier;
	}

	static String goalStyleName(int tier) {
		return "goalTier" + tier;
	}

	static String stepStyleName(int tier) {
		return "stepTier" + tier;
	}

	// ---------------------------------------------------------------- UI assembly

	private void configureControls() {
		this.runSelector.setName("criticalRunSelector");
		UiTheme.styleComboBox(this.runSelector, 280);
		this.runSelector.addActionListener(_ -> {
			if (this.updatingControls) {
				return;
			}
			Object selected = this.runSelector.getSelectedItem();
			if (selected instanceof ResultOption option) {
				displayResult(option.result());
			}
		});

		this.highlightStepsCheckBox.setName("highlightStepsCheckBox");
		UiTheme.styleCheckBox(this.highlightStepsCheckBox);
		this.highlightStepsCheckBox.addActionListener(_ -> {
			if (!this.updatingControls && this.currentResult != null) {
				renderGraphForCurrentResult();
			}
		});

		this.summaryLabel.setName("criticalSummaryLabel");
		this.summaryLabel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

		this.rankingsTabs.setName("criticalRankingsTabs");
		this.rankingsTabs.addTab("Access Places", UiTheme.styleScrollPane(new JScrollPane(this.accessTable)));
		this.rankingsTabs.addTab("Attack Steps", UiTheme.styleScrollPane(new JScrollPane(this.stepTable)));
		this.rankingsTabs.addTab("Goals", UiTheme.styleScrollPane(new JScrollPane(this.goalTable)));

		applyColumnWidths(this.accessTable, new int[] { 70, 65, 85, 65, 95, 65 });
		applyColumnWidths(this.stepTable, new int[] { 175, 75, 95, 75 });
		applyColumnWidths(this.goalTable, new int[] { 145, 70, 90, 95 });

		this.accessTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !this.updatingControls) {
				int row = this.accessTable.getSelectedRow();
				if (row >= 0 && row < this.currentAccessMetrics.size()) {
					selectNodeInGraph(this.currentAccessMetrics.get(row).access().getUuid());
					showAccessDetails(this.currentAccessMetrics.get(row));
				}
			}
		});
		this.stepTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !this.updatingControls) {
				int row = this.stepTable.getSelectedRow();
				if (row >= 0 && row < this.currentStepMetrics.size()) {
					selectNodeInGraph(this.currentStepMetrics.get(row).step().getUuid());
					showStepDetails(this.currentStepMetrics.get(row));
				}
			}
		});
		this.goalTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !this.updatingControls) {
				int row = this.goalTable.getSelectedRow();
				if (row >= 0 && row < this.currentGoalMetrics.size()) {
					selectNodeInGraph(this.currentGoalMetrics.get(row).goal().getUuid());
					showGoalDetails(this.currentGoalMetrics.get(row));
				}
			}
		});

		this.detailsArea.setName("criticalDetailsArea");
	}

	private JPanel createTopBar() {
		JPanel container = UiTheme.createToolbarPanel();

		JPanel controls = UiTheme.createToolbarRow(8);
		controls.add(new JLabel("Run:"));
		controls.add(this.runSelector);
		controls.add(this.highlightStepsCheckBox);
		controls.add(UiTheme.createToolbarSeparator());
		controls.add(UiTheme.createCompactButton("criticalHorizontalButton", "Horizontal", UiTheme.ButtonVariant.SECONDARY, () -> setOrientation(SwingConstants.WEST)));
		controls.add(UiTheme.createCompactButton("criticalVerticalButton", "Vertical", UiTheme.ButtonVariant.SECONDARY, () -> setOrientation(SwingConstants.NORTH)));
		controls.add(UiTheme.createCompactButton("criticalZoomInButton", "Zoom In", UiTheme.ButtonVariant.SECONDARY, this.graphComponent::zoomIn));
		controls.add(UiTheme.createCompactButton("criticalZoomOutButton", "Zoom Out", UiTheme.ButtonVariant.SECONDARY, this.graphComponent::zoomOut));
		controls.add(UiTheme.createCompactButton("criticalFitButton", "Fit", UiTheme.ButtonVariant.SECONDARY, this::fitGraph));

		JPanel legend = UiTheme.createToolbarRow(12);
		legend.add(legendItem(LegendSwatchIcon.circle(TIER_FILLS[0], TIER_STROKES[0], false, false, false), "Inactive"));
		legend.add(legendItem(LegendSwatchIcon.circle(TIER_FILLS[1], TIER_STROKES[1], false, false, false), "Low"));
		legend.add(legendItem(LegendSwatchIcon.circle(TIER_FILLS[2], TIER_STROKES[2], false, false, false), "Medium"));
		legend.add(legendItem(LegendSwatchIcon.circle(TIER_FILLS[3], TIER_STROKES[3], false, false, false), "High"));
		legend.add(legendItem(LegendSwatchIcon.circle(TIER_FILLS[4], TIER_STROKES[4], false, false, false), "Critical"));
		legend.add(legendItem(LegendSwatchIcon.circle("#FFFFFF", TIER_STROKES[3], true, false, false), "No Sensor (Unmonitored)"));
		legend.add(legendItem(LegendSwatchIcon.circle("#FFE0B2", TIER_STROKES[2], false, true, false), "Goal (Double Ring)"));
		legend.add(legendItem(LegendSwatchIcon.circle(COLOR_TRAIT_FILL, COLOR_TRAIT_STROKE, false, false, false), "Knowledge / Skill"));
		legend.add(legendItem(LegendSwatchIcon.circle("#FFFFFF", "#2E4057", false, false, true), "Initial Marking"));

		container.add(controls);
		container.add(legend);
		return container;
	}

	private JSplitPane createMainContent() {
		JPanel graphCard = UiTheme.createCard("Attack Graph Criticality Heat Map", this.graphComponent);

		JPanel sidebar = createSidebar();
		JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, graphCard, sidebar);
		splitPane.setResizeWeight(0.64);
		UiTheme.styleSplitPane(splitPane);
		return splitPane;
	}

	private JPanel createSidebar() {
		JPanel sidebar = new JPanel(new BorderLayout(0, 8));
		sidebar.setOpaque(false);
		sidebar.setPreferredSize(new Dimension(455, 560));

		JPanel summaryContent = new JPanel(new BorderLayout());
		summaryContent.setBackground(UiTheme.BG_SURFACE);
		summaryContent.add(this.summaryLabel, BorderLayout.CENTER);
		JPanel summaryCard = UiTheme.createCard("Defense Priority Overview", summaryContent);

		JPanel rankingsCard = UiTheme.createCard("Ranked Critical Points", this.rankingsTabs);
		JPanel detailsCard = UiTheme.createCard(
			"Selected Node Defense Info",
			UiTheme.styleScrollPane(new JScrollPane(this.detailsArea))
		);
		detailsCard.setPreferredSize(new Dimension(445, 155));

		JSplitPane middleBottomSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, rankingsCard, detailsCard);
		middleBottomSplit.setResizeWeight(0.65);
		UiTheme.styleSplitPane(middleBottomSplit);

		sidebar.add(summaryCard, BorderLayout.NORTH);
		sidebar.add(middleBottomSplit, BorderLayout.CENTER);
		return sidebar;
	}

	private void installGraphInteractions() {
		this.graphComponent.addComponentListener(new ComponentAdapter() {
			@Override
			public void componentResized(ComponentEvent e) {
				if (CriticalPointAnalysisPanel.this.pendingFit) {
					fitGraph();
				}
			}

			@Override
			public void componentShown(ComponentEvent e) {
				if (CriticalPointAnalysisPanel.this.pendingFit) {
					fitGraph();
				}
			}
		});

		this.graphComponent.getGraphControl().addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				Object cell = CriticalPointAnalysisPanel.this.graphComponent.getCellAt(e.getX(), e.getY());
				if (cell == null) {
					showOverviewDetails();
					return;
				}
				Vertex vertex = CriticalPointAnalysisPanel.this.vertexByCell.get(cell);
				if (vertex != null) {
					handleVertexClicked(vertex);
					return;
				}
				Step step = CriticalPointAnalysisPanel.this.stepByCell.get(cell);
				if (step != null) {
					handleStepClicked(step);
				}
			}
		});
	}

	// ---------------------------------------------------------------- metrics & rendering

	/**
	 * Formats a descriptive window title for the given analyzed result.
	 *
	 * @param result the displayed analysis result
	 * @return formatted frame title
	 */
	public static String frameTitleFor(ScenarioAnalysisResult result) {
		return "Critical Point Analysis - " + result.getScenario().getName() + " [" + result.getStrategyName() + "]";
	}

	private void displayResult(ScenarioAnalysisResult result) {
		this.currentResult = result;
		computeAllMetrics(result);
		populateRankingTables();
		updateSummaryBanner(result);
		renderGraphForCurrentResult();
		showDefaultRecommendationOrOverview();
		if (SwingUtilities.getWindowAncestor(this) instanceof JFrame frame) {
			frame.setTitle(frameTitleFor(result));
		}
	}

	private void computeAllMetrics(ScenarioAnalysisResult result) {
		this.currentAccessMetrics.clear();
		this.currentStepMetrics.clear();
		this.currentGoalMetrics.clear();
		this.accessMetricsByUuid.clear();
		this.stepMetricsByUuid.clear();
		this.goalMetricsByUuid.clear();

		AttackScenario scenario = result.getScenario();
		AttackScenarioPetriNet petriNet = result.getPetriNet();
		AttackGraph attackGraph = scenario.getGraph();
		Set<UUID> initialUuids = collectInitialUuids(scenario);
		Set<UUID> targetUuids = collectTargetUuids(scenario);

		Map<String, Double> accessExposures = result.getAccessExposureTimes();
		Map<String, Double> accessReachProbs = result.getAccessReachProbabilities();
		Map<String, Double> stepExecTimes = result.getStepExecutionTimes();
		Map<String, Double> goalReachProbs = result.getGoalReachProbabilities();
		Map<String, Double> detByPlace = result.getDetectionProbabilitiesByPlace();

		double maxAccessExp = maxMapValue(accessExposures);
		double maxStepExec = maxMapValue(stepExecTimes);
		double maxGoalReach = maxMapValue(goalReachProbs);

		for (Vertex vertex : attackGraph.getVertices()) {
			if (vertex instanceof Access access) {
				double exposure = accessExposures.getOrDefault(access.getName(), Double.valueOf(0.0)).doubleValue();
				double reachProb = accessReachProbs.getOrDefault(access.getName(), Double.valueOf(0.0)).doubleValue();
				double detRate = exponentialRateOf(access.getDetectionTime());
				boolean monitored = detRate > 0.0;
				double catchProb = sumDetectionProb(petriNet.getDetectionPlacesForOwner(access.getUuid()), detByPlace);
				boolean initial = initialUuids.contains(access.getUuid());
				int tier = computeHeatTier(exposure, maxAccessExp);
				AccessMetrics metrics = new AccessMetrics(
					access, initial, exposure, reachProb, monitored, detRate, catchProb, tier
				);
				this.currentAccessMetrics.add(metrics);
				this.accessMetricsByUuid.put(access.getUuid(), metrics);
			} else if (vertex instanceof Goal goal) {
				double reachProb = goalReachProbs.getOrDefault(goal.getName(), Double.valueOf(0.0)).doubleValue();
				double detRate = exponentialRateOf(goal.getDetectionTime());
				double catchProb = sumDetectionProb(petriNet.getDetectionPlacesForOwner(goal.getUuid()), detByPlace);
				double expectedDamage = goal.getValue() * reachProb;
				boolean isTarget = targetUuids.contains(goal.getUuid());
				boolean initial = initialUuids.contains(goal.getUuid());
				int tier = computeHeatTier(reachProb, maxGoalReach);
				GoalMetrics metrics = new GoalMetrics(
					goal, isTarget, initial, reachProb, expectedDamage, detRate > 0.0, detRate, catchProb, tier
				);
				this.currentGoalMetrics.add(metrics);
				this.goalMetricsByUuid.put(goal.getUuid(), metrics);
			}
		}

		for (Step step : attackGraph.getSteps()) {
			double execTime = stepExecTimes.getOrDefault(step.getName(), Double.valueOf(0.0)).doubleValue();
			double ongoingDetRate = exponentialRateOf(step.getDetectionTime());
			double catchProb = sumDetectionProb(petriNet.getDetectionPlacesForOwner(step.getUuid()), detByPlace);
			int tier = computeHeatTier(execTime, maxStepExec);
			StepMetrics metrics = new StepMetrics(step, execTime, ongoingDetRate, catchProb, tier);
			this.currentStepMetrics.add(metrics);
			this.stepMetricsByUuid.put(step.getUuid(), metrics);
		}

		this.currentAccessMetrics.sort(
			Comparator.<AccessMetrics>comparingDouble(m -> m.exposureTime()).reversed()
				.thenComparing(m -> Boolean.valueOf(m.monitored()))
				.thenComparing(m -> m.access().getName())
		);
		this.currentStepMetrics.sort(
			Comparator.<StepMetrics>comparingDouble(m -> m.executionTime()).reversed()
				.thenComparing(m -> m.step().getName())
		);
		this.currentGoalMetrics.sort(
			Comparator.<GoalMetrics>comparingDouble(m -> m.reachProbability()).reversed()
				.thenComparingDouble(m -> -m.expectedDamage())
				.thenComparing(m -> m.goal().getName())
		);
	}

	private void populateRankingTables() {
		boolean prev = this.updatingControls;
		this.updatingControls = true;
		try {
			this.accessTableModel.setRowCount(0);
			for (AccessMetrics m : this.currentAccessMetrics) {
				String sensorText = m.monitored()
					? String.format(Locale.US, "r=%.3f", Double.valueOf(m.detectionRate()))
					: "UNMONITORED";
				this.accessTableModel.addRow(new Object[] {
					m.access().getName(),
					m.initial() ? "Initial" : "Acquired",
					formatDecimal(m.exposureTime(), 3),
					formatPercent(m.reachProbability()),
					sensorText,
					String.format(Locale.US, "%.4f", Double.valueOf(m.catchProbability()))
				});
			}

			this.stepTableModel.setRowCount(0);
			for (StepMetrics m : this.currentStepMetrics) {
				String detText = m.ongoingDetRate() > 0.0
					? String.format(Locale.US, "r=%.3f", Double.valueOf(m.ongoingDetRate()))
					: (m.step().getFailureDetectedProbability() > 0.0 ? "fail-det" : "none");
				this.stepTableModel.addRow(new Object[] {
					m.step().getName(),
					formatDecimal(m.executionTime(), 3),
					detText,
					String.format(Locale.US, "%.4f", Double.valueOf(m.catchProbability()))
				});
			}

			this.goalTableModel.setRowCount(0);
			for (GoalMetrics m : this.currentGoalMetrics) {
				this.goalTableModel.addRow(new Object[] {
					m.goal().getName() + (m.target() ? " *" : ""),
					formatDecimal(m.goal().getValue(), 1),
					formatPercent(m.reachProbability()),
					formatDecimal(m.expectedDamage(), 2)
				});
			}
		} finally {
			this.updatingControls = prev;
		}
	}

	private void updateSummaryBanner(ScenarioAnalysisResult result) {
		AccessMetrics topAccess = pickPriorityAccessRecommendation();
		GoalMetrics topGoal = this.currentGoalMetrics.isEmpty() ? null : this.currentGoalMetrics.get(0);

		StringBuilder html = new StringBuilder("<html>");
		html.append("<b>").append(escapeHtml(result.getScenario().getName()))
			.append("</b> (").append(escapeHtml(result.getStrategyName()))
			.append(", T=").append(Double.toString(result.getTimeBound())).append(")<br/>");
		html.append(String.format(
			Locale.US,
			"P(Goal): <b>%.1f%%</b> &nbsp;|&nbsp; P(Detected): <b>%.1f%%</b> &nbsp;|&nbsp; E[Duration]: <b>%.2f</b>",
			Double.valueOf(result.getFinalGoalProbability() * 100.0),
			Double.valueOf(result.getFinalDetectedProbability() * 100.0),
			Double.valueOf(result.getMeanAttackDuration())
		));
		if (topAccess != null) {
			String action = !topAccess.monitored() ? "Place sensor at" : "Strengthen sensor at";
			html.append("<br/><span style='color:#922B21;'><b>Top Defense Action:</b> ")
				.append(action).append(' ').append(escapeHtml(topAccess.access().getName()))
				.append(String.format(Locale.US, " (tau=%.2f)", Double.valueOf(topAccess.exposureTime())))
				.append("</span>");
		}
		if (topGoal != null && topGoal.reachProbability() > EPSILON) {
			html.append("<br/><span><b>Top Threatened Goal:</b> ")
				.append(escapeHtml(topGoal.goal().getName()))
				.append(String.format(Locale.US, " (P=%.1f%%, E[Dmg]=%.2f)",
					Double.valueOf(topGoal.reachProbability() * 100.0),
					Double.valueOf(topGoal.expectedDamage())))
				.append("</span>");
		}
		html.append("</html>");
		this.summaryLabel.setText(html.toString());
	}

	private void renderGraphForCurrentResult() {
		clearGraphAndMetrics();
		if (this.currentResult == null) {
			return;
		}
		ScenarioAnalysisResult result = this.currentResult;
		AttackScenario scenario = result.getScenario();
		AttackGraph attackGraph = scenario.getGraph();
		Set<UUID> initialUuids = collectInitialUuids(scenario);
		boolean showStepHeat = this.highlightStepsCheckBox.isSelected();

		Object parent = this.graph.getDefaultParent();
		Map<UUID, Object> vertexCells = new LinkedHashMap<>();

		this.graph.getModel().beginUpdate();
		try {
			this.graph.removeCells(this.graph.getChildCells(parent));

			List<Vertex> vertices = new ArrayList<>(attackGraph.getVertices());
			vertices.sort(Comparator.comparing(v -> v.getName()));
			for (Vertex vertex : vertices) {
				boolean isInitial = initialUuids.contains(vertex.getUuid());
				String label = buildVertexLabel(vertex);
				String style = resolveVertexStyle(vertex, isInitial);
				Object cell = this.graph.insertVertex(parent, null, label, 0, 0, PLACE_SIZE, PLACE_SIZE, style);
				vertexCells.put(vertex.getUuid(), cell);
				this.vertexByCell.put(cell, vertex);
				this.cellByNodeUuid.put(vertex.getUuid(), cell);
			}

			List<Step> steps = new ArrayList<>(attackGraph.getSteps());
			steps.sort(Comparator.comparing(s -> s.getName()));
			for (Step step : steps) {
				StepMetrics metrics = this.stepMetricsByUuid.get(step.getUuid());
				double execTime = metrics != null ? metrics.executionTime() : 0.0;
				boolean activeStep = execTime > EPSILON;
				String label = showStepHeat && activeStep
					? step.getName() + "\ntau=" + formatDecimal(execTime, 2)
					: step.getName();
				String stepStyle = showStepHeat
					? stepStyleName(metrics != null ? metrics.heatTier() : 0)
					: STYLE_STEP_NEUTRAL;
				Object stepCell = this.graph.insertVertex(parent, null, label, 0, 0, STEP_WIDTH, STEP_HEIGHT, stepStyle);
				this.stepByCell.put(stepCell, step);
				this.cellByNodeUuid.put(step.getUuid(), stepCell);

				String edgeStyle = !showStepHeat
					? STYLE_EDGE_NEUTRAL
					: (activeStep ? STYLE_EDGE_ACTIVE : STYLE_EDGE_INACTIVE);
				for (Requirement req : step.getRequires()) {
					Object srcCell = vertexCells.get(req.getUuid());
					if (srcCell != null) {
						this.graph.insertEdge(parent, null, "", srcCell, stepCell, edgeStyle);
					}
				}
				for (Outcome out : step.getProduces()) {
					Object dstCell = vertexCells.get(out.getUuid());
					if (dstCell != null) {
						this.graph.insertEdge(parent, null, "", stepCell, dstCell, edgeStyle);
					}
				}
			}
		} finally {
			this.graph.getModel().endUpdate();
		}

		applyLayout();
		fitGraph();
	}

	private String buildVertexLabel(Vertex vertex) {
		if (vertex instanceof Access) {
			AccessMetrics m = this.accessMetricsByUuid.get(vertex.getUuid());
			if (m != null && m.exposureTime() > EPSILON) {
				String line = vertex.getName() + "\ntau=" + formatDecimal(m.exposureTime(), 2);
				return m.monitored() ? line : line + "\n! no sensor";
			}
			return vertex.getName();
		}
		if (vertex instanceof Goal) {
			GoalMetrics m = this.goalMetricsByUuid.get(vertex.getUuid());
			if (m != null && m.reachProbability() > 1e-4) {
				return vertex.getName() + "\nP=" + formatPercent(m.reachProbability());
			}
			return vertex.getName();
		}
		return vertex.getName();
	}

	private String resolveVertexStyle(Vertex vertex, boolean isInitial) {
		String base;
		if (vertex instanceof Access) {
			AccessMetrics m = this.accessMetricsByUuid.get(vertex.getUuid());
			int tier = m != null ? m.heatTier() : 0;
			boolean unmonitoredActive = m != null && !m.monitored() && m.exposureTime() > EPSILON;
			base = accessStyleName(tier, unmonitoredActive);
		} else if (vertex instanceof Goal) {
			GoalMetrics m = this.goalMetricsByUuid.get(vertex.getUuid());
			int tier = m != null ? m.heatTier() : 0;
			base = goalStyleName(tier);
		} else {
			base = STYLE_NEUTRAL_TRAIT_PLACE;
		}
		return isInitial ? base + ";" + STYLE_KEY_TOKENS + "=1" : base;
	}

	// ---------------------------------------------------------------- selection & details

	private void handleVertexClicked(Vertex vertex) {
		if (vertex instanceof Access access) {
			AccessMetrics m = this.accessMetricsByUuid.get(access.getUuid());
			if (m != null) {
				selectTableRow(this.accessTable, 0, this.currentAccessMetrics.indexOf(m));
				showAccessDetails(m);
				return;
			}
		} else if (vertex instanceof Goal goal) {
			GoalMetrics m = this.goalMetricsByUuid.get(goal.getUuid());
			if (m != null) {
				selectTableRow(this.goalTable, 2, this.currentGoalMetrics.indexOf(m));
				showGoalDetails(m);
				return;
			}
		} else {
			this.detailsArea.setText(
				"ATTACKER ATTRIBUTE: " + vertex.getName() + "\n"
					+ "Type: " + vertex.getClass().getSimpleName() + "\n"
					+ "Initially granted: "
					+ (this.currentResult != null && collectInitialUuids(this.currentResult.getScenario()).contains(vertex.getUuid()) ? "Yes" : "No")
					+ "\n\nNote: Knowledge/Skill vertices represent attacker capabilities rather than deployable defense sensors."
			);
			this.detailsArea.setCaretPosition(0);
		}
	}

	private void handleStepClicked(Step step) {
		StepMetrics m = this.stepMetricsByUuid.get(step.getUuid());
		if (m != null) {
			selectTableRow(this.stepTable, 1, this.currentStepMetrics.indexOf(m));
			showStepDetails(m);
		}
	}

	private void selectTableRow(JTable table, int tabIndex, int row) {
		if (row < 0 || row >= table.getRowCount()) {
			return;
		}
		boolean prev = this.updatingControls;
		this.updatingControls = true;
		try {
			this.rankingsTabs.setSelectedIndex(tabIndex);
			table.setRowSelectionInterval(row, row);
			table.scrollRectToVisible(table.getCellRect(row, 0, true));
		} finally {
			this.updatingControls = prev;
		}
	}

	private void selectNodeInGraph(UUID nodeUuid) {
		Object cell = this.cellByNodeUuid.get(nodeUuid);
		if (cell != null) {
			this.graph.setSelectionCell(cell);
			this.graphComponent.scrollCellToVisible(cell, true);
		}
	}

	private void showDefaultRecommendationOrOverview() {
		AccessMetrics recommended = pickPriorityAccessRecommendation();
		if (recommended != null) {
			showAccessDetails(recommended);
		} else {
			showOverviewDetails();
		}
	}

	private void showOverviewDetails() {
		if (this.currentResult == null) {
			return;
		}
		ScenarioAnalysisResult r = this.currentResult;
		StringBuilder sb = new StringBuilder();
		sb.append("OVERVIEW: ").append(r.getScenario().getName()).append(" (").append(r.getStrategyName()).append(")\n");
		sb.append(String.format(
			Locale.US,
			"Goal Probability: %.2f%% | Detected: %.2f%% | Mean Duration: %.3f%n",
			Double.valueOf(r.getFinalGoalProbability() * 100.0),
			Double.valueOf(r.getFinalDetectedProbability() * 100.0),
			Double.valueOf(r.getMeanAttackDuration())
		));
		sb.append(String.format(
			Locale.US,
			"Detection Causes -> Vertex Sensors: %.4f, Ongoing Steps: %.4f, Step Failures: %.4f%n",
			Double.valueOf(r.getFinalVertexDetectedProbability()),
			Double.valueOf(r.getFinalStepOngoingDetectedProbability()),
			Double.valueOf(r.getFinalStepFailureDetectedProbability())
		));
		AccessMetrics topAccess = pickPriorityAccessRecommendation();
		if (topAccess != null) {
			sb.append("\nPrimary Observer Target: ").append(topAccess.access().getName())
				.append(String.format(Locale.US, " (exposure tau=%.3f, %s)",
					Double.valueOf(topAccess.exposureTime()),
					topAccess.monitored() ? "already monitored" : "unmonitored"));
		}
		this.detailsArea.setText(sb.toString());
		this.detailsArea.setCaretPosition(0);
	}

	private void showAccessDetails(AccessMetrics m) {
		StringBuilder sb = new StringBuilder();
		sb.append("ACCESS PLACE: ").append(m.access().getName()).append('\n');
		sb.append("Origin: ").append(m.initial() ? "Initial foothold" : "Acquired by attack step").append('\n');
		sb.append(String.format(Locale.US, "Active Exposure tau(A): %.3f  |  P(reached at T): %s%n",
			Double.valueOf(m.exposureTime()), formatPercent(m.reachProbability())));
		if (m.monitored()) {
			sb.append(String.format(Locale.US, "Sensor Status: MONITORED (rate = %.4f)  |  P(catch) = %.4f%n",
				Double.valueOf(m.detectionRate()), Double.valueOf(m.catchProbability())));
		} else {
			sb.append("Sensor Status: UNMONITORED (no observer installed)\n");
		}
		sb.append("\nDefense Recommendation: ");
		if (m.exposureTime() <= EPSILON) {
			sb.append("Inactive in this scenario under the current initial marking and strategy; no sensor needed here.");
		} else if (!m.monitored()) {
			sb.append("HIGH PRIORITY - Deploy an observer at ")
				.append(m.access().getName())
				.append(" to exploit ").append(formatDecimal(m.exposureTime(), 2))
				.append(" time units of unmonitored attacker dwelling time.");
		} else if (!m.initial()) {
			sb.append("Harden prerequisites leading to this acquired foothold or increase its detection rate (already intercepts ")
				.append(formatPercent(m.catchProbability())).append(" of runs).");
		} else {
			sb.append("Attacker starts here; increase this sensor rate or add downstream observers along outgoing steps.");
		}
		this.detailsArea.setText(sb.toString());
		this.detailsArea.setCaretPosition(0);
	}

	private void showStepDetails(StepMetrics m) {
		Step s = m.step();
		StringBuilder sb = new StringBuilder();
		sb.append("ATTACK STEP: ").append(s.getName()).append('\n');
		sb.append(String.format(Locale.US, "Active Execution Exposure tau(step): %.3f%n", Double.valueOf(m.executionTime())));
		sb.append(String.format(
			Locale.US,
			"Probabilities -> Success: %.2f, Fail: %.2f, Fail-Detected: %.2f%n",
			Double.valueOf(s.getSuccessProbability()),
			Double.valueOf(s.getFailureProbability()),
			Double.valueOf(s.getFailureDetectedProbability())
		));
		sb.append(String.format(
			Locale.US,
			"Step Detection -> Ongoing rate: %s  |  Combined P(catch): %.4f%n",
			m.ongoingDetRate() > 0.0 ? String.format(Locale.US, "%.4f", Double.valueOf(m.ongoingDetRate())) : "none",
			Double.valueOf(m.catchProbability())
		));
		sb.append("\nDefense Recommendation: ");
		if (m.executionTime() <= EPSILON) {
			sb.append("This step is rarely or never executed under the selected strategy.");
		} else if (m.ongoingDetRate() <= 0.0 && s.getFailureDetectedProbability() <= 0.0) {
			sb.append("High-traffic unmonitored transition; add IDS monitoring during execution or strengthen its input/output Access sensors.");
		} else {
			sb.append("Bottleneck step on active attack path; strengthening step monitoring or hardening its required Accesses slows/intercepts attackers.");
		}
		this.detailsArea.setText(sb.toString());
		this.detailsArea.setCaretPosition(0);
	}

	private void showGoalDetails(GoalMetrics m) {
		StringBuilder sb = new StringBuilder();
		sb.append("GOAL TARGET: ").append(m.goal().getName()).append(m.target() ? " (Scenario Target)" : "").append('\n');
		sb.append(String.format(
			Locale.US,
			"Value: %.1f  |  P(reached at T): %s  |  Expected Damage: %.2f%n",
			Double.valueOf(m.goal().getValue()),
			formatPercent(m.reachProbability()),
			Double.valueOf(m.expectedDamage())
		));
		sb.append(m.monitored()
			? String.format(Locale.US, "Goal Sensor: MONITORED (rate=%.4f, P(catch)=%.4f)%n",
				Double.valueOf(m.detectionRate()), Double.valueOf(m.catchProbability()))
			: "Goal Sensor: UNMONITORED\n");
		sb.append("\nDefense Recommendation: ");
		if (m.reachProbability() <= EPSILON) {
			sb.append("Not reached within horizon T under this strategy.");
		} else {
			sb.append("High-impact target; harden the hottest incoming Access places and steps feeding into this Goal.");
		}
		this.detailsArea.setText(sb.toString());
		this.detailsArea.setCaretPosition(0);
	}

	private AccessMetrics pickPriorityAccessRecommendation() {
		AccessMetrics bestUnmonitored = null;
		AccessMetrics bestAcquired = null;
		AccessMetrics bestActive = null;
		for (AccessMetrics m : this.currentAccessMetrics) {
			if (m.exposureTime() <= EPSILON) {
				continue;
			}
			if (bestActive == null) {
				bestActive = m;
			}
			if (!m.monitored() && bestUnmonitored == null) {
				bestUnmonitored = m;
			}
			if (!m.initial() && bestAcquired == null) {
				bestAcquired = m;
			}
		}
		if (bestUnmonitored != null) {
			return bestUnmonitored;
		}
		return bestAcquired != null ? bestAcquired : bestActive;
	}

	private void setOrientation(int orientation) {
		this.currentOrientation = orientation;
		applyLayout();
		fitGraph();
	}

	private void applyLayout() {
		mxHierarchicalLayout layout = new mxHierarchicalLayout(this.graph, this.currentOrientation);
		layout.setIntraCellSpacing(32);
		layout.setInterRankCellSpacing(68);
		layout.setParallelEdgeSpacing(12);
		this.graph.getModel().beginUpdate();
		try {
			layout.execute(this.graph.getDefaultParent());
		} finally {
			this.graph.getModel().endUpdate();
		}
		this.graphComponent.refresh();
	}

	private void clearGraphAndMetrics() {
		this.vertexByCell.clear();
		this.stepByCell.clear();
		this.cellByNodeUuid.clear();
		this.graph.getModel().beginUpdate();
		try {
			this.graph.removeCells(this.graph.getChildCells(this.graph.getDefaultParent()));
		} finally {
			this.graph.getModel().endUpdate();
		}
	}

	// ---------------------------------------------------------------- styles & helpers

	private static mxGraph createReadOnlyGraph() {
		mxGraph g = new mxGraph();
		g.setCellsEditable(false);
		g.setCellsResizable(false);
		g.setCellsDisconnectable(false);
		g.setDisconnectOnMove(false);
		g.setAllowDanglingEdges(false);
		return g;
	}

	private static void registerStyles(mxStylesheet stylesheet) {
		for (int tier = 0; tier < TIER_FILLS.length; tier++) {
			int fontStyle = tier >= 3 ? mxConstants.FONT_BOLD : 0;
			double strokeWidth = tier >= 3 ? 2.2 : 1.7;
			stylesheet.putCellStyle(
				accessStyleName(tier, false),
				placeStyle(TIER_FILLS[tier], TIER_STROKES[tier], strokeWidth, fontStyle, false, false)
			);
			if (tier > 0) {
				stylesheet.putCellStyle(
					accessStyleName(tier, true),
					placeStyle(TIER_FILLS[tier], TIER_STROKES[tier], 2.6, mxConstants.FONT_BOLD, true, false)
				);
			}
			stylesheet.putCellStyle(
				goalStyleName(tier),
				placeStyle(TIER_FILLS[tier], TIER_STROKES[tier], 2.0, mxConstants.FONT_BOLD, false, true)
			);
			String stepFont = tier == 0 ? "#78909C" : "#1A1A1A";
			stylesheet.putCellStyle(
				stepStyleName(tier),
				stepStyle(STEP_FILLS[tier], STEP_STROKES[tier], stepFont, strokeWidth, fontStyle)
			);
		}
		stylesheet.putCellStyle(
			STYLE_NEUTRAL_TRAIT_PLACE,
			placeStyle(COLOR_TRAIT_FILL, COLOR_TRAIT_STROKE, 1.3, 0, false, false)
		);
		stylesheet.putCellStyle(
			STYLE_STEP_NEUTRAL,
			stepStyle(COLOR_STEP_NEUTRAL_FILL, COLOR_STEP_NEUTRAL_STROKE, "#34495E", 1.4, 0)
		);
		stylesheet.putCellStyle(STYLE_EDGE_ACTIVE, edgeStyle("#34495E", 1.6));
		stylesheet.putCellStyle(STYLE_EDGE_INACTIVE, edgeStyle("#CFD8DC", 1.1));
		stylesheet.putCellStyle(STYLE_EDGE_NEUTRAL, edgeStyle("#607D8B", 1.3));
	}

	private static Map<String, Object> placeStyle(
		String fill,
		String stroke,
		double strokeWidth,
		int fontStyle,
		boolean dashed,
		boolean doubleRing
	) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_SHAPE, SHAPE_CRITICAL_PLACE);
		style.put(mxConstants.STYLE_PERIMETER, mxConstants.PERIMETER_ELLIPSE);
		style.put(mxConstants.STYLE_FILLCOLOR, fill);
		style.put(mxConstants.STYLE_STROKECOLOR, stroke);
		style.put(mxConstants.STYLE_STROKEWIDTH, Double.valueOf(strokeWidth));
		style.put(mxConstants.STYLE_FONTCOLOR, "#1A1A1A");
		style.put(mxConstants.STYLE_FONTSIZE, Integer.valueOf(10));
		style.put(mxConstants.STYLE_FONTSTYLE, Integer.valueOf(fontStyle));
		style.put(mxConstants.STYLE_VERTICAL_LABEL_POSITION, mxConstants.ALIGN_BOTTOM);
		style.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_TOP);
		style.put(mxConstants.STYLE_SPACING_TOP, Integer.valueOf(2));
		if (dashed) {
			style.put(mxConstants.STYLE_DASHED, Boolean.TRUE);
		}
		if (doubleRing) {
			style.put(STYLE_KEY_DOUBLE_RING, Boolean.TRUE);
		}
		return style;
	}

	private static Map<String, Object> stepStyle(
		String fill,
		String stroke,
		String fontColor,
		double strokeWidth,
		int fontStyle
	) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_RECTANGLE);
		style.put(mxConstants.STYLE_PERIMETER, mxConstants.PERIMETER_RECTANGLE);
		style.put(mxConstants.STYLE_FILLCOLOR, fill);
		style.put(mxConstants.STYLE_STROKECOLOR, stroke);
		style.put(mxConstants.STYLE_STROKEWIDTH, Double.valueOf(strokeWidth));
		style.put(mxConstants.STYLE_FONTCOLOR, fontColor);
		style.put(mxConstants.STYLE_FONTSIZE, Integer.valueOf(9));
		style.put(mxConstants.STYLE_FONTSTYLE, Integer.valueOf(fontStyle));
		style.put(mxConstants.STYLE_ROUNDED, Boolean.TRUE);
		style.put(mxConstants.STYLE_WHITE_SPACE, "wrap");
		style.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_CENTER);
		style.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_MIDDLE);
		return style;
	}

	private static Map<String, Object> edgeStyle(String stroke, double strokeWidth) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_STROKECOLOR, stroke);
		style.put(mxConstants.STYLE_STROKEWIDTH, Double.valueOf(strokeWidth));
		style.put(mxConstants.STYLE_ROUNDED, Boolean.TRUE);
		style.put(mxConstants.STYLE_ENDARROW, mxConstants.ARROW_CLASSIC);
		style.put(mxConstants.STYLE_ENDFILL, Integer.valueOf(1));
		return style;
	}

	private static mxGraphComponent createGraphComponent(mxGraph g) {
		mxGraphComponent component = new mxGraphComponent(g);
		component.setBorder(BorderFactory.createEmptyBorder());
		component.getViewport().setBackground(UiTheme.BG_SURFACE);
		component.setConnectable(false);
		component.setPanning(true);
		component.setAntiAlias(true);
		component.setTextAntiAlias(true);
		component.addMouseWheelListener(e -> {
			if (e.getWheelRotation() < 0) {
				component.zoomIn();
			} else {
				component.zoomOut();
			}
		});
		return component;
	}

	private static DefaultTableModel createReadOnlyTableModel(String[] columns) {
		return new DefaultTableModel(columns, 0) {
			@Override
			public boolean isCellEditable(int row, int column) {
				return false;
			}
		};
	}

	private static JTable createRankingTable(String name, DefaultTableModel model) {
		JTable table = new JTable(model);
		table.setName(name);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		UiTheme.styleTable(table);
		return table;
	}

	private static void applyColumnWidths(JTable table, int[] preferredWidths) {
		for (int i = 0; i < preferredWidths.length && i < table.getColumnModel().getColumnCount(); i++) {
			table.getColumnModel().getColumn(i).setPreferredWidth(preferredWidths[i]);
		}
	}

	private static JTextArea createDetailsArea() {
		JTextArea area = new JTextArea();
		area.setEditable(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		UiTheme.styleTextArea(area);
		return area;
	}

	private static JLabel legendItem(Icon icon, String text) {
		JLabel label = new JLabel(text, icon, SwingConstants.LEFT);
		label.setForeground(UiTheme.TEXT_SECONDARY);
		label.setIconTextGap(4);
		return label;
	}

	private static Set<UUID> collectInitialUuids(AttackScenario scenario) {
		Set<UUID> uuids = new LinkedHashSet<>();
		for (Vertex v : scenario.getInitialMarking()) {
			uuids.add(v.getUuid());
		}
		return uuids;
	}

	private static Set<UUID> collectTargetUuids(AttackScenario scenario) {
		Set<UUID> uuids = new LinkedHashSet<>();
		for (Goal g : scenario.getTargets()) {
			uuids.add(g.getUuid());
		}
		return uuids;
	}

	private static double maxMapValue(Map<String, Double> map) {
		double max = 0.0;
		for (Double v : map.values()) {
			if (v != null && v.doubleValue() > max) {
				max = v.doubleValue();
			}
		}
		return max;
	}

	private static double exponentialRateOf(Distribution dist) {
		return dist instanceof Exponential exp ? exp.getRate() : 0.0;
	}

	private static double sumDetectionProb(List<Place> detPlaces, Map<String, Double> detByPlace) {
		double sum = 0.0;
		for (Place p : detPlaces) {
			sum += detByPlace.getOrDefault(p.getName(), Double.valueOf(0.0)).doubleValue();
		}
		return sum;
	}

	private static int computeHeatTier(double value, double maxValue) {
		if (value <= EPSILON || maxValue <= 1e-9) {
			return 0;
		}
		double ratio = value / maxValue;
		if (ratio <= 0.25) {
			return 1;
		}
		if (ratio <= 0.55) {
			return 2;
		}
		if (ratio <= 0.80) {
			return 3;
		}
		return 4;
	}

	private static String formatDecimal(double value, int decimals) {
		return String.format(Locale.US, "%." + decimals + "f", Double.valueOf(value));
	}

	private static String formatPercent(double prob) {
		return String.format(Locale.US, "%.1f%%", Double.valueOf(prob * 100.0));
	}

	private static String escapeHtml(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/**
	 * Custom ellipse place shape supporting centered initial-marking token dots and double-ring Goal outlines.
	 */
	private static final class CriticalPlaceShape extends mxEllipseShape {

		private static final Color TOKEN_COLOR = new Color(0x1A, 0x1A, 0x1A);

		@Override
		public void paintShape(mxGraphics2DCanvas canvas, mxCellState state) {
			super.paintShape(canvas, state);
			boolean doubleRing = mxUtils.isTrue(state.getStyle(), STYLE_KEY_DOUBLE_RING, false);
			int tokens = mxUtils.getInt(state.getStyle(), STYLE_KEY_TOKENS, 0);
			if (!doubleRing && tokens <= 0) {
				return;
			}
			Graphics2D g = canvas.getGraphics();
			if (g == null) {
				return;
			}
			Color oldColor = g.getColor();
			Stroke oldStroke = g.getStroke();
			Object oldAA = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
			try {
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				double minDim = Math.min(state.getWidth(), state.getHeight());
				if (doubleRing) {
					double inset = Math.max(3.5, minDim * 0.11);
					Color strokeColor = mxUtils.getColor(state.getStyle(), mxConstants.STYLE_STROKECOLOR, Color.DARK_GRAY);
					g.setColor(strokeColor);
					double scale = state.getView() != null ? state.getView().getScale() : 1.0;
					g.setStroke(new BasicStroke((float) Math.max(1.0, scale * 1.4)));
					g.draw(new Ellipse2D.Double(
						state.getX() + inset,
						state.getY() + inset,
						Math.max(2.0, state.getWidth() - 2.0 * inset),
						Math.max(2.0, state.getHeight() - 2.0 * inset)
					));
				}
				if (tokens > 0) {
					double dotSize = Math.max(4.0, minDim * 0.24);
					g.setColor(TOKEN_COLOR);
					g.fill(new Ellipse2D.Double(
						state.getCenterX() - dotSize / 2.0,
						state.getCenterY() - dotSize / 2.0,
						dotSize,
						dotSize
					));
				}
			} finally {
				g.setColor(oldColor);
				g.setStroke(oldStroke);
				if (oldAA != null) {
					g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
				}
			}
		}
	}

	private static final class LegendSwatchIcon implements Icon {

		private final Color fill;
		private final Color stroke;
		private final boolean dashed;
		private final boolean doubleRing;
		private final boolean token;
		private final int size = 14;

		private LegendSwatchIcon(Color fill, Color stroke, boolean dashed, boolean doubleRing, boolean token) {
			this.fill = fill;
			this.stroke = stroke;
			this.dashed = dashed;
			this.doubleRing = doubleRing;
			this.token = token;
		}

		static LegendSwatchIcon circle(
			String fillHex,
			String strokeHex,
			boolean dashed,
			boolean doubleRing,
			boolean token
		) {
			return new LegendSwatchIcon(Color.decode(fillHex), Color.decode(strokeHex), dashed, doubleRing, token);
		}

		@Override
		public void paintIcon(Component c, Graphics graphics, int x, int y) {
			if (!(graphics instanceof Graphics2D g)) {
				return;
			}
			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				Ellipse2D outer = new Ellipse2D.Double(x + 1.0, y + 1.0, this.size - 2.0, this.size - 2.0);
				g2.setColor(this.fill);
				g2.fill(outer);
				g2.setColor(this.stroke);
				if (this.dashed) {
					g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] { 2.5f, 2.0f }, 0f));
				} else {
					g2.setStroke(new BasicStroke(1.3f));
				}
				g2.draw(outer);
				if (this.doubleRing) {
					g2.setStroke(new BasicStroke(1.0f));
					g2.draw(new Ellipse2D.Double(x + 3.2, y + 3.2, this.size - 6.4, this.size - 6.4));
				}
				if (this.token) {
					double dot = 4.5;
					double cx = x + this.size / 2.0;
					double cy = y + this.size / 2.0;
					g2.setColor(CriticalPlaceShape.TOKEN_COLOR);
					g2.fill(new Ellipse2D.Double(cx - dot / 2.0, cy - dot / 2.0, dot, dot));
				}
			} finally {
				g2.dispose();
			}
		}

		@Override
		public int getIconWidth() {
			return this.size;
		}

		@Override
		public int getIconHeight() {
			return this.size;
		}
	}

	private record ResultOption(ScenarioAnalysisResult result) {
		@Override
		public String toString() {
			return this.result.getScenario().getName() + " [" + this.result.getStrategyName() + "]";
		}
	}

	private record AccessMetrics(
		Access access,
		boolean initial,
		double exposureTime,
		double reachProbability,
		boolean monitored,
		double detectionRate,
		double catchProbability,
		int heatTier
	) {}

	private record StepMetrics(
		Step step,
		double executionTime,
		double ongoingDetRate,
		double catchProbability,
		int heatTier
	) {}

	private record GoalMetrics(
		Goal goal,
		boolean target,
		boolean initial,
		double reachProbability,
		double expectedDamage,
		boolean monitored,
		double detectionRate,
		double catchProbability,
		int heatTier
	) {}
}
