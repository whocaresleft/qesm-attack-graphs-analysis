package qesm.project.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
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

import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxStylesheet;

import qesm.project.analysis.AccessCriticality;
import qesm.project.analysis.CriticalPointEvaluator;
import qesm.project.analysis.CriticalPointReport;
import qesm.project.analysis.GoalCriticality;
import qesm.project.analysis.ScenarioAnalysisResult;
import qesm.project.analysis.StepCriticality;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.step.Outcome;
import qesm.project.graph.step.Requirement;
import qesm.project.graph.step.Step;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.scenario.AttackScenario;

/**
 * Interactive visual Critical Point Analysis panel for the Blue Team (defender).
 * <p>
 * Renders the collapsed attack graph shaded by quantitative exposure and reach metrics from
 * {@link CriticalPointReport} — spotlighting active {@link Access} footholds (and missing sensors),
 * threatened {@link Goal} targets, and optionally active {@link Step} bottlenecks — alongside ranked
 * priority tables and a selected-node recommendation card.
 */
@SuppressWarnings("serial")
public class CriticalPointAnalysisPanel extends JPanel {

	static final String SHAPE_CRITICAL_PLACE = MxGraphSupport.SHAPE_CRITICAL_PLACE;
	static final String STYLE_KEY_TOKENS = MxGraphSupport.STYLE_KEY_TOKENS;
	static final String STYLE_KEY_DOUBLE_RING = MxGraphSupport.STYLE_KEY_DOUBLE_RING;

	static final String STYLE_NEUTRAL_TRAIT_PLACE = "neutralTraitPlace";
	static final String STYLE_STEP_NEUTRAL = "stepNeutral";
	static final String STYLE_EDGE_ACTIVE = "edgeActive";
	static final String STYLE_EDGE_INACTIVE = "edgeInactive";
	static final String STYLE_EDGE_NEUTRAL = "edgeNeutral";

	private static final double PLACE_SIZE = 52.0;
	private static final double STEP_WIDTH = 160.0;
	private static final double STEP_HEIGHT = 46.0;

	private static final String[] TIER_FILLS = { "#ECEFF1", "#FFF9C4", "#FFCC80", "#FF8A65", "#EF5350" };
	private static final String[] TIER_STROKES = { "#90A4AE", "#B7950B", "#D35400", "#BF360C", "#7B1F1F" };
	private static final String[] STEP_FILLS = { "#F4F6F7", "#FEF9E7", "#FDEBD0", "#FADBD8", "#F1948A" };
	private static final String[] STEP_STROKES = { "#B0BEC5", "#B7950B", "#D35400", "#C0392B", "#7B1F1F" };
	private static final String COLOR_TRAIT_FILL = "#EEF2F5";
	private static final String COLOR_TRAIT_STROKE = "#95A5A6";
	private static final String COLOR_STEP_NEUTRAL_FILL = "#F8F9F9";
	private static final String COLOR_STEP_NEUTRAL_STROKE = "#95A5A6";

	private final CriticalPointEvaluator evaluator;
	private final mxGraph graph;
	private final mxGraphComponent graphComponent;
	private final JComboBox<ResultOption> runSelector = new JComboBox<>();
	private final JCheckBox highlightStepsCheckBox = new JCheckBox("Highlight Steps", true);
	private final JLabel summaryLabel = new JLabel();
	private final JTabbedPane rankingsTabs = new JTabbedPane();
	private final DefaultTableModel accessTableModel = createReadOnlyTableModel(
		new String[] { "Access", "Origin", "Exposure tau", "P(reach)", "Detection Rate", "P(catch)" }
	);
	private final DefaultTableModel stepTableModel = createReadOnlyTableModel(
		new String[] { "Step", "Execution tau", "Detection Rate", "P(catch)" }
	);
	private final DefaultTableModel goalTableModel = createReadOnlyTableModel(
		new String[] { "Goal", "Value", "P(reach)", "E[Damage]" }
	);
	private final JTable accessTable = createRankingTable("accessRankingTable", this.accessTableModel);
	private final JTable stepTable = createRankingTable("stepRankingTable", this.stepTableModel);
	private final JTable goalTable = createRankingTable("goalRankingTable", this.goalTableModel);
	private final JTextArea detailsArea = MxGraphSupport.createDetailsArea();

	private final Map<Object, Vertex> vertexByCell = new HashMap<>();
	private final Map<Object, Step> stepByCell = new HashMap<>();
	private final Map<UUID, Object> cellByNodeUuid = new HashMap<>();

	private CriticalPointReport currentReport;
	private int currentOrientation = SwingConstants.WEST;
	private boolean pendingFit = true;
	private boolean updatingControls = false;

	/**
	 * Creates the visual Critical Point Analysis dashboard panel using the default {@link CriticalPointEvaluator}.
	 */
	public CriticalPointAnalysisPanel() {
		this(CriticalPointEvaluator.get());
	}

	/**
	 * Creates the visual Critical Point Analysis dashboard panel with an injected evaluator.
	 *
	 * @param evaluator evaluator computing Blue-team criticality metrics and recommendations
	 */
	public CriticalPointAnalysisPanel(CriticalPointEvaluator evaluator) {
		super(new BorderLayout(0, 0));
		this.evaluator = Objects.requireNonNull(evaluator, "evaluator must not be null");
		setName("criticalPointAnalysisPanel");
		setBackground(UiTheme.BG_APP);

		this.graph = MxGraphSupport.createReadOnlyGraph();
		registerStyles(this.graph.getStylesheet());
		this.graphComponent = MxGraphSupport.createGraphComponent(this.graph);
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
			this.currentReport = null;
			this.runSelector.setModel(new DefaultComboBoxModel<>());
			this.runSelector.setEnabled(false);
			clearGraphCells();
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

	// UI assembly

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
			if (!this.updatingControls && this.currentReport != null) {
				renderGraphForCurrentResult();
			}
		});

		this.summaryLabel.setName("criticalSummaryLabel");
		this.summaryLabel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

		this.rankingsTabs.setName("criticalRankingsTabs");
		this.rankingsTabs.addTab("Access Places", UiTheme.styleScrollPane(new JScrollPane(this.accessTable)));
		this.rankingsTabs.addTab("Attack Steps", UiTheme.styleScrollPane(new JScrollPane(this.stepTable)));
		this.rankingsTabs.addTab("Goals", UiTheme.styleScrollPane(new JScrollPane(this.goalTable)));

		applyColumnWidths(this.accessTable, new int[] { 58, 72, 92, 68, 110, 68 });
		applyColumnWidths(this.stepTable, new int[] { 185, 110, 115, 90 });
		applyColumnWidths(this.goalTable, new int[] { 145, 70, 90, 95 });

		this.accessTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !this.updatingControls && this.currentReport != null) {
				int row = this.accessTable.getSelectedRow();
				if (row >= 0 && row < this.currentReport.accesses().size()) {
					AccessCriticality metrics = this.currentReport.accesses().get(row);
					selectNodeInGraph(metrics.access().getUuid());
					showAccessDetails(metrics);
				}
			}
		});
		this.stepTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !this.updatingControls && this.currentReport != null) {
				int row = this.stepTable.getSelectedRow();
				if (row >= 0 && row < this.currentReport.steps().size()) {
					StepCriticality metrics = this.currentReport.steps().get(row);
					selectNodeInGraph(metrics.step().getUuid());
					showStepDetails(metrics);
				}
			}
		});
		this.goalTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting() && !this.updatingControls && this.currentReport != null) {
				int row = this.goalTable.getSelectedRow();
				if (row >= 0 && row < this.currentReport.goals().size()) {
					GoalCriticality metrics = this.currentReport.goals().get(row);
					selectNodeInGraph(metrics.goal().getUuid());
					showGoalDetails(metrics);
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
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(TIER_FILLS[0], TIER_STROKES[0]), "Inactive", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(TIER_FILLS[1], TIER_STROKES[1]), "Low", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(TIER_FILLS[2], TIER_STROKES[2]), "Medium", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(TIER_FILLS[3], TIER_STROKES[3]), "High", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(TIER_FILLS[4], TIER_STROKES[4]), "Critical", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch("#FFFFFF", TIER_STROKES[3], true, false, false), "No Sensor (Unmonitored)", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch("#FFE0B2", TIER_STROKES[2], false, true, false), "Goal (Double Ring)", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(COLOR_TRAIT_FILL, COLOR_TRAIT_STROKE), "Knowledge / Skill", 4));
		legend.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch("#FFFFFF", "#2E4057", false, false, true), "Initial Marking", 4));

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
		sidebar.setPreferredSize(new Dimension(500, 560));

		JPanel summaryContent = new JPanel(new BorderLayout());
		summaryContent.setBackground(UiTheme.BG_SURFACE);
		summaryContent.add(this.summaryLabel, BorderLayout.CENTER);
		JPanel summaryCard = UiTheme.createCard("Defense Priority Overview", summaryContent);

		JPanel rankingsCard = UiTheme.createCard("Ranked Critical Points", this.rankingsTabs);
		JPanel detailsCard = UiTheme.createCard(
			"Selected Node Defense Info",
			UiTheme.styleScrollPane(new JScrollPane(this.detailsArea))
		);
		detailsCard.setPreferredSize(new Dimension(490, 145));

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

	// metrics & rendering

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
		this.currentReport = this.evaluator.evaluate(result);
		populateRankingTables();
		updateSummaryBanner();
		renderGraphForCurrentResult();
		showDefaultRecommendationOrOverview();
		if (SwingUtilities.getWindowAncestor(this) instanceof JFrame frame) {
			frame.setTitle(frameTitleFor(result));
		}
	}

	private void populateRankingTables() {
		boolean prev = this.updatingControls;
		this.updatingControls = true;
		try {
			this.accessTableModel.setRowCount(0);
			for (AccessCriticality m : this.currentReport.accesses()) {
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
			for (StepCriticality m : this.currentReport.steps()) {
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
			for (GoalCriticality m : this.currentReport.goals()) {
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

	private void updateSummaryBanner() {
		ScenarioAnalysisResult result = this.currentReport.result();
		AccessCriticality topAccess = this.currentReport.priorityAccessRecommendation().orElse(null);
		GoalCriticality topGoal = this.currentReport.goals().isEmpty() ? null : this.currentReport.goals().get(0);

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
		if (topGoal != null && topGoal.reachProbability() > CriticalPointEvaluator.EPSILON) {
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
		clearGraphCells();
		CriticalPointReport report = this.currentReport;
		if (report == null) {
			return;
		}
		AttackScenario scenario = report.result().getScenario();
		AttackGraph attackGraph = scenario.getGraph();
		Set<UUID> initialUuids = collectInitialUuids(scenario);
		boolean showStepHeat = this.highlightStepsCheckBox.isSelected();

		Object parent = this.graph.getDefaultParent();
		Map<UUID, Object> vertexCells = new LinkedHashMap<>();

		this.graph.getModel().beginUpdate();
		try {
			this.graph.removeCells(this.graph.getChildCells(parent));

			List<Vertex> vertices = new ArrayList<>(attackGraph.getVertices());
			vertices.sort((a, b) -> a.getName().compareTo(b.getName()));
			for (Vertex vertex : vertices) {
				boolean isInitial = initialUuids.contains(vertex.getUuid());
				String label = buildVertexLabel(vertex, report);
				String style = resolveVertexStyle(vertex, isInitial, report);
				Object cell = this.graph.insertVertex(parent, null, label, 0, 0, PLACE_SIZE, PLACE_SIZE, style);
				vertexCells.put(vertex.getUuid(), cell);
				this.vertexByCell.put(cell, vertex);
				this.cellByNodeUuid.put(vertex.getUuid(), cell);
			}

			List<Step> steps = new ArrayList<>(attackGraph.getSteps());
			steps.sort((a, b) -> a.getName().compareTo(b.getName()));
			for (Step step : steps) {
				StepCriticality metrics = report.stepByUuid().get(step.getUuid());
				double execTime = metrics != null ? metrics.executionTime() : 0.0;
				boolean activeStep = execTime > CriticalPointEvaluator.EPSILON;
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

		MxGraphSupport.applyHierarchicalLayout(this.graph, this.graphComponent, this.currentOrientation, 32, 68, 12);
		fitGraph();
	}

	private String buildVertexLabel(Vertex vertex, CriticalPointReport report) {
		if (vertex instanceof Access) {
			AccessCriticality m = report.accessByUuid().get(vertex.getUuid());
			if (m != null && m.exposureTime() > CriticalPointEvaluator.EPSILON) {
				String line = vertex.getName() + "\ntau=" + formatDecimal(m.exposureTime(), 2);
				return m.monitored() ? line : line + "\n! no sensor";
			}
			return vertex.getName();
		}
		if (vertex instanceof Goal) {
			GoalCriticality m = report.goalByUuid().get(vertex.getUuid());
			if (m != null && m.reachProbability() > 1e-4) {
				return vertex.getName() + "\nP=" + formatPercent(m.reachProbability());
			}
			return vertex.getName();
		}
		return vertex.getName();
	}

	private String resolveVertexStyle(Vertex vertex, boolean isInitial, CriticalPointReport report) {
		String base;
		if (vertex instanceof Access) {
			AccessCriticality m = report.accessByUuid().get(vertex.getUuid());
			int tier = m != null ? m.heatTier() : 0;
			boolean unmonitoredActive = m != null && !m.monitored() && m.exposureTime() > CriticalPointEvaluator.EPSILON;
			base = accessStyleName(tier, unmonitoredActive);
		} else if (vertex instanceof Goal) {
			GoalCriticality m = report.goalByUuid().get(vertex.getUuid());
			int tier = m != null ? m.heatTier() : 0;
			base = goalStyleName(tier);
		} else {
			base = STYLE_NEUTRAL_TRAIT_PLACE;
		}
		return isInitial ? base + ";" + STYLE_KEY_TOKENS + "=1" : base;
	}

	// selection & details

	private void handleVertexClicked(Vertex vertex) {
		if (this.currentReport == null) {
			return;
		}
		if (vertex instanceof Access access) {
			AccessCriticality m = this.currentReport.accessByUuid().get(access.getUuid());
			if (m != null) {
				selectTableRow(this.accessTable, 0, this.currentReport.accesses().indexOf(m));
				showAccessDetails(m);
			}
		} else if (vertex instanceof Goal goal) {
			GoalCriticality m = this.currentReport.goalByUuid().get(goal.getUuid());
			if (m != null) {
				selectTableRow(this.goalTable, 2, this.currentReport.goals().indexOf(m));
				showGoalDetails(m);
			}
		} else {
			boolean initial = collectInitialUuids(this.currentReport.result().getScenario()).contains(vertex.getUuid());
			this.detailsArea.setText(CriticalPointEvaluator.formatTraitVertexDetails(vertex, initial));
			this.detailsArea.setCaretPosition(0);
		}
	}

	private void handleStepClicked(Step step) {
		if (this.currentReport == null) {
			return;
		}
		StepCriticality m = this.currentReport.stepByUuid().get(step.getUuid());
		if (m != null) {
			selectTableRow(this.stepTable, 1, this.currentReport.steps().indexOf(m));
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
		if (this.currentReport == null) {
			return;
		}
		AccessCriticality recommended = this.currentReport.priorityAccessRecommendation().orElse(null);
		if (recommended != null) {
			showAccessDetails(recommended);
		} else {
			showOverviewDetails();
		}
	}

	private void showOverviewDetails() {
		if (this.currentReport == null) {
			return;
		}
		this.detailsArea.setText(CriticalPointEvaluator.formatOverviewDetails(this.currentReport));
		this.detailsArea.setCaretPosition(0);
	}

	private void showAccessDetails(AccessCriticality m) {
		this.detailsArea.setText(CriticalPointEvaluator.formatAccessDetails(m));
		this.detailsArea.setCaretPosition(0);
	}

	private void showStepDetails(StepCriticality m) {
		this.detailsArea.setText(CriticalPointEvaluator.formatStepDetails(m));
		this.detailsArea.setCaretPosition(0);
	}

	private void showGoalDetails(GoalCriticality m) {
		this.detailsArea.setText(CriticalPointEvaluator.formatGoalDetails(m));
		this.detailsArea.setCaretPosition(0);
	}

	private void setOrientation(int orientation) {
		this.currentOrientation = orientation;
		MxGraphSupport.applyHierarchicalLayout(this.graph, this.graphComponent, this.currentOrientation, 32, 68, 12);
		fitGraph();
	}

	private void clearGraphCells() {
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

	// styles & helpers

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

	private static Set<UUID> collectInitialUuids(AttackScenario scenario) {
		Set<UUID> uuids = new LinkedHashSet<>();
		for (Vertex v : scenario.getInitialMarking()) {
			uuids.add(v.getUuid());
		}
		return uuids;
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

	private record ResultOption(ScenarioAnalysisResult result) {
		@Override
		public String toString() {
			return this.result.getScenario().getName() + " [" + this.result.getStrategyName() + "]";
		}
	}
}
