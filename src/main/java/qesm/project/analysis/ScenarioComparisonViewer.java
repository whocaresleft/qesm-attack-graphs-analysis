package qesm.project.analysis;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.UUID;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.block.BlockBorder;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.StackedXYAreaRenderer2;
import org.jfree.chart.renderer.xy.XYItemRenderer;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.data.xy.DefaultTableXYDataset;
import org.jfree.data.xy.XYDataset;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import org.jspecify.annotations.NonNull;

import qesm.project.common.UiTheme;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.petrinet.PetriNetViewer;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.FailCondition;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.AttackStrategy;

/**
 * Swing dashboard for loading {@link AttackScenario} XML files from a directory, comparing
 * multiple scenarios or strategies via CTMC transient analysis, inspecting plotted metric curves,
 * and opening the hierarchical {@link PetriNetViewer} on demand.
 */
@SuppressWarnings("serial")
public class ScenarioComparisonViewer extends JPanel {

	private record AttackScenarioSignature(
	        GoalCombination goalsRequired,
	        double timeBound,
	        Object graphIdentity,
	        FailCondition failCondition,
	        Set<Goal> targets,
	        Set<Vertex> initialMarking
	) {
	    static AttackScenarioSignature from(AttackScenario s) {
	        AttackGraph g = s.getGraph();
	        Object graphKey = (g != null && g.getUuid() != null) ? g.getUuid() : g;

	        return new AttackScenarioSignature(
	                s.getGoalsRequired(),
	                s.getTimeBound(),
	                graphKey,
	                s.getFailCondition(),
	                s.getTargets() != null ? new HashSet<>(s.getTargets()) : Set.of(),
	                s.getInitialMarking() != null ? new HashSet<>(s.getInitialMarking()) : Set.of()
	        );
	    }
	}
	
	private record PetriNetCacheKey(UUID scenarioUuid, Class<? extends AttackStrategy> strategyClass) {}

	private record TargetScenarioEntry(AttackScenario scenario, PetriNetCacheKey cacheKey) {}

	private record AnalysisCacheKey(PetriNetCacheKey scenarioKey, double timeBound, double timeStep) {}

	private record BreakdownRunOption(ScenarioAnalysisResult result) {
		@Override
		public String toString() {
			return this.result.getScenario().getName() + " [" + this.result.getStrategyName() + "]";
		}
	}

	private static final String[] TABLE_COLUMNS = {
		"Scenario",
		"Graph",
		"Strategy",
		"Horizon (T)",
		"P(Goal Reached)",
		"P(Detected)",
		"P(In Progress)",
		"E[Goal Value]",
		"E[Duration]",
		"Markings"
	};

	private static final Color[] SERIES_COLORS = {
		new Color(0x1F77B4),
		new Color(0xD62728),
		new Color(0x2CA02C),
		new Color(0xFF7F0E),
		new Color(0x9467BD),
		new Color(0x8C564B)
	};

	private static final Color[] BREAKDOWN_CAUSE_COLORS = {
		new Color(0x2E86C1), // Vertex Sensor Detection
		new Color(0xE67E22), // Step Ongoing Detection
		new Color(0xC0392B)  // Step Failure Detection
	};

	private Path currentDirectory;
	private final DefaultListModel<AttackScenario> scenarioListModel = new DefaultListModel<>();
	private final JList<AttackScenario> scenarioList;

	private final DefaultListModel<Class<? extends AttackStrategy>> strategyListModel = new DefaultListModel<>();
	private final JList<Class<? extends AttackStrategy>> strategyList;

	private final Set<AttackScenario> previousSelectedScenarios = new LinkedHashSet<>();
	private final Set<Class<? extends AttackStrategy>> previousSelectedStrategies = new LinkedHashSet<>();
	private final Set<Class<? extends AttackStrategy>> manuallySelectedStrategies = new HashSet<>();
	private boolean syncingStrategies = false;
	private boolean showingSelectionWarning = false;

	private final Map<PetriNetCacheKey, AttackScenarioPetriNet> cachedPetriNets = new LinkedHashMap<>();
	private final Map<AnalysisCacheKey, ScenarioAnalysisResult> cachedAnalysisResults = new LinkedHashMap<>();

	private final JTextField folderPathField = new JTextField(26);
	private final JTextField timeStepField = new JTextField(5);
	
	private final JButton openPetriNetButton = UiTheme.createButton(
		"openPetriNetButton",
		"Open Petri Net Viewer",
		UiTheme.ButtonVariant.ACCENT_PETRI,
		this::openSelectedPetriNetViewer
	);
	private final JButton openCriticalPointButton = UiTheme.createButton(
		"openCriticalPointButton",
		"Open Critical Point Analysis",
		UiTheme.ButtonVariant.ACCENT_CRITICAL,
		this::openCriticalPointAnalysisWindow
	);
	private final JLabel statusBar = new JLabel();

	private final DefaultTableModel comparisonTableModel;
	private final JTable comparisonTable;
	private final JTabbedPane chartsTabbedPane = new JTabbedPane();

	private final XYSeriesCollection goalSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection detectedSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection inProgressSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection expectedValueSeriesDataset = new XYSeriesCollection();
	private final DefaultTableXYDataset detectionBreakdownDataset = new DefaultTableXYDataset();
	private final JComboBox<BreakdownRunOption> detectionBreakdownRunSelector = new JComboBox<>();
	private final JCheckBox detectionBreakdownStackedCheckBox = new JCheckBox("Stacked Area", true);
	private final JLabel detectionBreakdownSummaryLabel = new JLabel();
	private boolean updatingBreakdownSelector = false;
	private JFreeChart detectionBreakdownChart;

	private final List<JFreeChart> charts;

	/**
	 * Creates the comparison dashboard by loading all scenarios found in {@code initialDirectory}.
	 *
	 * @param initialDirectory directory containing attack graph and scenario XML files
	 */
	public ScenarioComparisonViewer(Path initialDirectory) {
		this(
			Objects.requireNonNull(initialDirectory, "initialDirectory must not be null"),
			ScenarioDirectoryLoader.get().loadScenarios(initialDirectory),
			initialDirectory.toAbsolutePath().normalize().toString()
		);
	}

	/**
	 * Creates the comparison dashboard pre-populated with an explicit list of scenarios.
	 *
	 * @param initialScenarios scenarios to list and compare
	 */
	public ScenarioComparisonViewer(List<AttackScenario> initialScenarios) {
		this(
			null,
			List.copyOf(Objects.requireNonNull(initialScenarios, "initialScenarios must not be null")),
			"In-memory scenarios"
		);
	}

	/**
	 * Creates the comparison dashboard showing {@code initialDirectory} alongside the given scenarios.
	 *
	 * @param initialDirectory directory displayed in the folder toolbar
	 * @param initialScenarios scenarios to list and compare
	 */
	public ScenarioComparisonViewer(Path initialDirectory, List<AttackScenario> initialScenarios) {
		this(
			Objects.requireNonNull(initialDirectory, "initialDirectory must not be null"),
			List.copyOf(Objects.requireNonNull(initialScenarios, "initialScenarios must not be null")),
			initialDirectory.toAbsolutePath().normalize().toString()
		);
	}

	private ScenarioComparisonViewer(Path directory, List<AttackScenario> initialScenarios, String folderLabel) {
		super(new BorderLayout(0, 0));
		setBackground(UiTheme.BG_APP);
		this.currentDirectory = directory;

		this.folderPathField.setName("folderPathField");
		this.folderPathField.setEditable(false);
		this.folderPathField.setText(folderLabel);
		UiTheme.styleTextField(this.folderPathField);

		this.timeStepField.setName("timeStepField");
		this.timeStepField.setText(Double.toString(AttackScenarioAnalyzer.DEFAULT_TIME_STEP));
		UiTheme.styleTextField(this.timeStepField);

		this.statusBar.setName("statusBar");
		UiTheme.styleStatusBar(this.statusBar);

		this.scenarioList = createScenarioList();
		this.strategyList = createStrategyList();
		this.comparisonTableModel = createComparisonTableModel();
		this.comparisonTable = createComparisonTable(this.comparisonTableModel);

		this.charts = createChartsAndPopulateTabs();

		JPanel contentWrapper = new JPanel(new BorderLayout());
		contentWrapper.setOpaque(false);
		contentWrapper.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		contentWrapper.add(createMainSplitPane(), BorderLayout.CENTER);

		add(createToolbar(), BorderLayout.NORTH);
		add(contentWrapper, BorderLayout.CENTER);
		add(this.statusBar, BorderLayout.SOUTH);

		setStrategies(loadStrategies());
		setScenarios(initialScenarios);
	}

	/**
	 * Opens the scenario comparison dashboard in a maximized Swing window on the Event Dispatch Thread.
	 *
	 * @param initialDirectory directory containing attack graph and scenario XML files
	 */
	public static void show(Path initialDirectory) {
		Objects.requireNonNull(initialDirectory, "initialDirectory must not be null");
		List<AttackScenario> loadedScenarios = ScenarioDirectoryLoader.get().loadScenarios(initialDirectory);
		EventQueue.invokeLater(() -> {
			ScenarioComparisonViewer viewer = new ScenarioComparisonViewer(initialDirectory, loadedScenarios);
			JFrame frame = new JFrame("Attack Graph Strategy Analyzer");
			frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
			frame.setContentPane(viewer);
			frame.setSize(1360, 860);
			frame.setLocationRelativeTo(null);
			frame.setExtendedState(Frame.MAXIMIZED_BOTH);
			frame.setVisible(true);
		});
	}

	private static List<Class<? extends AttackStrategy>> loadStrategies() {
		ServiceLoader<@NonNull AttackStrategy> loader = ServiceLoader.load(AttackStrategy.class);
		List<Class<? extends AttackStrategy>> list = new ArrayList<>();
		loader.forEach(s -> list.add(s.getClass()));
		return list;
	}
	
	private JList<AttackScenario> createScenarioList() {
		JList<AttackScenario> list = createToggleMultiSelectList(this.scenarioListModel);
		list.setName("scenarioList");
		list.setToolTipText("Click scenarios to toggle multi-selection");
		list.setCellRenderer(new ScenarioListCellRenderer());
		list.addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				onScenarioSelectionChanged();
			}
		});
		return list;
	}

	private JList<Class<? extends AttackStrategy>> createStrategyList() {
		JList<Class<? extends AttackStrategy>> list = createToggleMultiSelectList(this.strategyListModel);
		list.setName("strategyList");
		list.setToolTipText("Click strategies to toggle multi-selection");
		list.setCellRenderer(new StrategyListCellRenderer());
		list.addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				onStrategySelectionChanged();
			}
		});
		return list;
	}

	private static <T> JList<T> createToggleMultiSelectList(DefaultListModel<T> model) {
		JList<T> list = new JList<>(model) {
			@Override
			public int locationToIndex(Point location) {
				int index = super.locationToIndex(location);
				if (index != -1) {
					Rectangle bounds = getCellBounds(index, index);
					if (bounds != null && !bounds.contains(location)) {
						return -1;
					}
				}
				return index;
			}
		};
		list.setSelectionModel(new ToggleListSelectionModel());
		list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
		return list;
	}
	
	private static DefaultTableModel createComparisonTableModel() {
		return new DefaultTableModel(TABLE_COLUMNS, 0) {
			@Override
			public boolean isCellEditable(int row, int column) {
				return false;
			}
		};
	}

	private static JTable createComparisonTable(DefaultTableModel model) {
		JTable table = new JTable(model);
		table.setName("comparisonTable");
		UiTheme.styleTable(table);
		int[] preferredWidths = { 210, 170, 100, 80, 105, 88, 92, 92, 85, 72 };
		for (int i = 0; i < preferredWidths.length && i < table.getColumnModel().getColumnCount(); i++) {
			table.getColumnModel().getColumn(i).setPreferredWidth(preferredWidths[i]);
		}
		return table;
	}

	private JPanel createToolbar() {
		JPanel bar = new JPanel(new GridBagLayout());
		bar.setBackground(UiTheme.BG_SURFACE);
		bar.setOpaque(true);
		bar.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_INPUT),
			BorderFactory.createEmptyBorder(8, 12, 8, 12)
		));

		this.folderPathField.setMinimumSize(new Dimension(140, 28));
		this.folderPathField.setPreferredSize(new Dimension(280, 28));
		this.timeStepField.setMinimumSize(new Dimension(52, 28));
		this.timeStepField.setPreferredSize(new Dimension(60, 28));

		GridBagConstraints gbc = new GridBagConstraints();
		gbc.gridy = 0;
		gbc.anchor = GridBagConstraints.CENTER;

		gbc.gridx = 0;
		gbc.insets = new Insets(0, 0, 0, 6);
		bar.add(new JLabel("Scenario Folder:"), gbc);

		gbc.gridx = 1;
		gbc.weightx = 1.0;
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.insets = new Insets(0, 0, 0, 6);
		bar.add(this.folderPathField, gbc);

		gbc.gridx = 2;
		gbc.weightx = 0.0;
		gbc.fill = GridBagConstraints.NONE;
		gbc.insets = new Insets(0, 0, 0, 8);
		bar.add(UiTheme.createButton(
			"browseFolderButton",
			"Browse Folder...",
			UiTheme.ButtonVariant.SECONDARY,
			this::browseFolder
		), gbc);

		gbc.gridx = 3;
		gbc.insets = new Insets(0, 2, 0, 10);
		bar.add(UiTheme.createToolbarSeparator(), gbc);

		gbc.gridx = 4;
		gbc.insets = new Insets(0, 0, 0, 6);
		bar.add(new JLabel("Time Step (dt):"), gbc);

		gbc.gridx = 5;
		gbc.insets = new Insets(0, 0, 0, 8);
		bar.add(this.timeStepField, gbc);

		gbc.gridx = 6;
		gbc.insets = new Insets(0, 2, 0, 10);
		bar.add(UiTheme.createToolbarSeparator(), gbc);

		gbc.gridx = 7;
		gbc.insets = new Insets(0, 0, 0, 8);
		bar.add(this.openPetriNetButton, gbc);

		gbc.gridx = 8;
		gbc.insets = new Insets(0, 0, 0, 0);
		bar.add(this.openCriticalPointButton, gbc);

		return bar;
	}

	private JSplitPane createMainSplitPane() {
		JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, createSidebar(), createResultsPanel());
		splitPane.setDividerLocation(370);
		UiTheme.styleSplitPane(splitPane);
		return splitPane;
	}

	private JPanel createSidebar() {
		JPanel scenarioContent = new JPanel(new BorderLayout(0, 6));
		scenarioContent.setBackground(UiTheme.BG_SURFACE);
		scenarioContent.add(UiTheme.styleScrollPane(new JScrollPane(this.scenarioList)), BorderLayout.CENTER);
		scenarioContent.add(
			createSelectionButtonBar(
				"selectAllScenariosButton",
				this::selectAllScenarios,
				"clearScenariosButton",
				this::clearScenarioSelection
			),
			BorderLayout.SOUTH
		);
		JPanel scenarioCard = UiTheme.createCard("Scenarios (Multi-Select)", scenarioContent);

		JPanel strategyContent = new JPanel(new BorderLayout(0, 6));
		strategyContent.setBackground(UiTheme.BG_SURFACE);
		strategyContent.add(UiTheme.styleScrollPane(new JScrollPane(this.strategyList)), BorderLayout.CENTER);
		strategyContent.add(
			createSelectionButtonBar(
				"selectAllStrategiesButton",
				this::selectAllStrategies,
				"clearStrategiesButton",
				this::clearStrategySelection
			),
			BorderLayout.SOUTH
		);
		JPanel strategyCard = UiTheme.createCard("Strategies (Multi-Select)", strategyContent);

		JSplitPane sidebarSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, scenarioCard, strategyCard);
		sidebarSplit.setResizeWeight(0.55);
		UiTheme.styleSplitPane(sidebarSplit);

		JButton runAnalysisButton = UiTheme.createHeroButton(
			"runAnalysisButton",
			"Run Comparison Analysis",
			UiTheme.ButtonVariant.PRIMARY,
			UiTheme.createPlayIcon(13, Color.WHITE),
			this::runSelectedAnalysis
		);

		JPanel sidebarContainer = new JPanel(new BorderLayout(0, 10));
		sidebarContainer.setOpaque(false);
		sidebarContainer.setPreferredSize(new Dimension(370, 700));
		sidebarContainer.add(sidebarSplit, BorderLayout.CENTER);
		sidebarContainer.add(runAnalysisButton, BorderLayout.SOUTH);
		return sidebarContainer;
	}

	private static JPanel createSelectionButtonBar(
		String selectAllName,
		Runnable onSelectAll,
		String clearName,
		Runnable onClear
	) {
		JPanel bar = new JPanel(new GridBagLayout());
		bar.setBackground(UiTheme.BG_HEADER);
		bar.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_GRID),
			BorderFactory.createEmptyBorder(6, 6, 6, 6)
		));
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.insets = new Insets(0, 3, 0, 3);
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.weightx = 1.0;

		gbc.gridx = 0;
		bar.add(UiTheme.createCompactButton(selectAllName, "Select All", UiTheme.ButtonVariant.SECONDARY, onSelectAll), gbc);
		gbc.gridx = 1;
		bar.add(UiTheme.createCompactButton(clearName, "Clear Selection", UiTheme.ButtonVariant.SECONDARY, onClear), gbc);
		return bar;
	}

	private JSplitPane createResultsPanel() {
		JScrollPane tableScroll = UiTheme.styleScrollPane(new JScrollPane(this.comparisonTable));
		tableScroll.setPreferredSize(new Dimension(900, 210));
		JPanel tableCard = UiTheme.createCard("Strategy & Scenario Comparison", tableScroll);

		this.chartsTabbedPane.setName("chartsTabbedPane");
		JPanel chartsCard = UiTheme.createCard("Transient Curves Over Time", this.chartsTabbedPane);

		JSplitPane resultsSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableCard, chartsCard);
		resultsSplit.setDividerLocation(220);
		UiTheme.styleSplitPane(resultsSplit);
		return resultsSplit;
	}

	private List<JFreeChart> createChartsAndPopulateTabs() {
		JFreeChart goalChart = createMetricChart(
			"Goal Reach Probability P(Goal Reached at t)",
			"Probability",
			this.goalSeriesDataset,
			true
		);
		JFreeChart detectedChart = createMetricChart(
			"Detection Probability P(Detected at t)",
			"Probability",
			this.detectedSeriesDataset,
			true
		);
		JFreeChart inProgressChart = createMetricChart(
			"In-Progress Probability P(In Progress at t)",
			"Probability",
			this.inProgressSeriesDataset,
			true
		);
		JFreeChart expectedValueChart = createMetricChart(
			"Expected Goal Value E[Value(t)]",
			"Expected Value",
			this.expectedValueSeriesDataset,
			false
		);
		this.detectionBreakdownChart = createMetricChart(
			"Detection Breakdown by Cause",
			"Probability",
			this.detectionBreakdownDataset,
			true
		);
		applyDetectionBreakdownRenderer();

		this.chartsTabbedPane.addTab("P(Goal Reached)", new ChartPanel(goalChart));
		this.chartsTabbedPane.addTab("P(Detected)", new ChartPanel(detectedChart));
		this.chartsTabbedPane.addTab("P(In Progress)", new ChartPanel(inProgressChart));
		this.chartsTabbedPane.addTab("Expected Goal Value", new ChartPanel(expectedValueChart));
		this.chartsTabbedPane.addTab("Detection Breakdown", createDetectionBreakdownTabPanel());

		return List.of(goalChart, detectedChart, inProgressChart, expectedValueChart);
	}

	private JPanel createDetectionBreakdownTabPanel() {
		this.detectionBreakdownRunSelector.setName("detectionBreakdownRunSelector");
		UiTheme.styleComboBox(this.detectionBreakdownRunSelector, 280);
		this.detectionBreakdownRunSelector.setEnabled(false);
		this.detectionBreakdownRunSelector.addActionListener(_ -> {
			if (this.updatingBreakdownSelector) {
				return;
			}
			Object item = this.detectionBreakdownRunSelector.getSelectedItem();
			if (item instanceof BreakdownRunOption option) {
				renderDetectionBreakdownFor(option.result());
			}
		});

		this.detectionBreakdownStackedCheckBox.setName("detectionBreakdownStackedCheckBox");
		UiTheme.styleCheckBox(this.detectionBreakdownStackedCheckBox);
		this.detectionBreakdownStackedCheckBox.addActionListener(_ -> applyDetectionBreakdownRenderer());

		this.detectionBreakdownSummaryLabel.setName("detectionBreakdownSummaryLabel");
		this.detectionBreakdownSummaryLabel.setForeground(UiTheme.TEXT_MUTED);

		JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5));
		controls.setBackground(UiTheme.BG_HEADER);
		controls.setOpaque(true);
		controls.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_GRID));
		controls.add(new JLabel("Run:"));
		controls.add(this.detectionBreakdownRunSelector);
		controls.add(this.detectionBreakdownStackedCheckBox);
		controls.add(this.detectionBreakdownSummaryLabel);

		JPanel panel = new JPanel(new BorderLayout(0, 0));
		panel.setBackground(UiTheme.BG_SURFACE);
		panel.add(controls, BorderLayout.NORTH);
		panel.add(new ChartPanel(this.detectionBreakdownChart), BorderLayout.CENTER);
		return panel;
	}

	private void applyDetectionBreakdownRenderer() {
		if (this.detectionBreakdownChart == null) {
			return;
		}
		XYPlot plot = this.detectionBreakdownChart.getXYPlot();
		boolean stacked = this.detectionBreakdownStackedCheckBox.isSelected();
		XYItemRenderer renderer;
		if (stacked) {
			renderer = new StackedXYAreaRenderer2();
		} else {
			XYLineAndShapeRenderer lineRenderer = new XYLineAndShapeRenderer(true, false);
			BasicStroke stroke = new BasicStroke(2.2f);
			for (int i = 0; i < BREAKDOWN_CAUSE_COLORS.length; i++) {
				lineRenderer.setSeriesStroke(i, stroke);
			}
			renderer = lineRenderer;
		}
		for (int i = 0; i < BREAKDOWN_CAUSE_COLORS.length; i++) {
			renderer.setSeriesPaint(i, BREAKDOWN_CAUSE_COLORS[i]);
		}
		plot.setRenderer(renderer);
	}

	private void renderDetectionBreakdownFor(ScenarioAnalysisResult result) {
		this.detectionBreakdownDataset.removeAllSeries();
		addTableCurveSeries(this.detectionBreakdownDataset, "Vertex Sensor Detection", result.getTimePoints(), result.getVertexDetectedProbabilityCurve());
		addTableCurveSeries(this.detectionBreakdownDataset, "Step Ongoing Detection", result.getTimePoints(), result.getStepOngoingDetectedProbabilityCurve());
		addTableCurveSeries(this.detectionBreakdownDataset, "Step Failure Detection", result.getTimePoints(), result.getStepFailureDetectedProbabilityCurve());
		this.detectionBreakdownChart.setTitle(
			"Detection Breakdown - " + result.getScenario().getName()
				+ " [" + result.getStrategyName() + "] (T=" + result.getTimeBound() + ")"
		);
		this.detectionBreakdownSummaryLabel.setText(String.format(
			Locale.US,
			"Total P(Det): %.1f%%  (Vertex: %.1f%%, Ongoing: %.1f%%, Failure: %.1f%%)",
			Double.valueOf(result.getFinalDetectedProbability() * 100.0),
			Double.valueOf(result.getFinalVertexDetectedProbability() * 100.0),
			Double.valueOf(result.getFinalStepOngoingDetectedProbability() * 100.0),
			Double.valueOf(result.getFinalStepFailureDetectedProbability() * 100.0)
		));
		applyDetectionBreakdownRenderer();
	}

	private static JFreeChart createMetricChart(
		String title,
		String rangeAxisLabel,
		XYDataset dataset,
		boolean probabilityAxis
	) {
		JFreeChart chart = ChartFactory.createXYLineChart(
			title,
			"Time (t)",
			rangeAxisLabel,
			dataset,
			PlotOrientation.VERTICAL,
			true,
			true,
			false
		);
		chart.setBackgroundPaint(UiTheme.BG_SURFACE);
		if (chart.getTitle() != null) {
			chart.getTitle().setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
			chart.getTitle().setPaint(UiTheme.TEXT_PRIMARY);
		}
		if (chart.getLegend() != null) {
			chart.getLegend().setFrame(BlockBorder.NONE);
			chart.getLegend().setItemPaint(UiTheme.TEXT_SECONDARY);
		}
		XYPlot plot = chart.getXYPlot();
		plot.setBackgroundPaint(UiTheme.BG_SURFACE);
		plot.setOutlinePaint(UiTheme.BORDER_INPUT);
		plot.setDomainGridlinePaint(UiTheme.BORDER_GRID);
		plot.setRangeGridlinePaint(UiTheme.BORDER_GRID);
		if (probabilityAxis) {
			plot.getRangeAxis().setRange(0.0, 1.05);
		} else {
			plot.getRangeAxis().setAutoRange(true);
		}
		return chart;
	}

	private void setScenarios(List<AttackScenario> scenarios) {
		this.syncingStrategies = true;
		try {
			this.scenarioList.clearSelection();
			this.scenarioListModel.clear();
			this.strategyList.clearSelection();
			this.previousSelectedScenarios.clear();
			this.previousSelectedStrategies.clear();
			this.manuallySelectedStrategies.clear();
			this.cachedPetriNets.clear();
			this.cachedAnalysisResults.clear();
			for (AttackScenario scenario : scenarios) {
				this.scenarioListModel.addElement(scenario);
				ensureStrategyRegistered(scenario.getStrategy().getClass());
			}
		} finally {
			this.syncingStrategies = false;
		}

		double initialTimeStep = scenarios.isEmpty()
			? AttackScenarioAnalyzer.DEFAULT_TIME_STEP
			: Math.min(AttackScenarioAnalyzer.DEFAULT_TIME_STEP, scenarios.get(0).getTimeBound());
		this.timeStepField.setText(Double.toString(initialTimeStep));

		if (!scenarios.isEmpty()) {
			this.scenarioList.addSelectionInterval(0, 0);
			runSelectedAnalysis();
		} else {
			clearResults("No scenario XML files found in folder.");
			updateSelectionState();
		}
	}

	private void setStrategies(List<Class<? extends AttackStrategy>> strategies) {
		this.syncingStrategies = true;
		try {
			this.strategyList.clearSelection();
			this.strategyListModel.clear();
			this.previousSelectedStrategies.clear();
			this.manuallySelectedStrategies.clear();
			this.cachedPetriNets.clear();
			this.cachedAnalysisResults.clear();
			for (Class<? extends AttackStrategy> strategy : strategies) {
				this.strategyListModel.addElement(strategy);
			}
		} finally {
			this.syncingStrategies = false;
		}
	}

	private int ensureStrategyRegistered(Class<? extends AttackStrategy> strategyClass) {
		int existingIndex = this.strategyListModel.indexOf(strategyClass);
		if (existingIndex >= 0) {
			return existingIndex;
		}
		this.strategyListModel.addElement(strategyClass);
		return this.strategyListModel.getSize() - 1;
	}

	private void browseFolder() {
		JFileChooser chooser = new JFileChooser();
		chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
		chooser.setDialogTitle("Select Attack Graph & Scenario Directory");
		if (this.currentDirectory != null) {
			chooser.setCurrentDirectory(this.currentDirectory.toFile());
		}
		if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
			return;
		}
		File chosen = chooser.getSelectedFile();
		if (chosen == null) {
			return;
		}
		Path nextDir = chosen.toPath();
		try {
			List<AttackScenario> loaded = ScenarioDirectoryLoader.get().loadScenarios(nextDir);
			this.currentDirectory = nextDir;
			this.folderPathField.setText(nextDir.toAbsolutePath().normalize().toString());
			setScenarios(loaded);
		} catch (RuntimeException ex) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Failed to load folder: " + ex.getMessage());
			JOptionPane.showMessageDialog(
				this,
				"Could not load scenarios from " + nextDir + ":\n" + ex.getMessage(),
				"Folder Load Error",
				JOptionPane.ERROR_MESSAGE
			);
		}
	}

	private void selectAllScenarios() {
		int count = this.scenarioListModel.getSize();
		if (count > 0) {
			this.scenarioList.addSelectionInterval(0, count - 1);
		} else {
			this.showingSelectionWarning = true;
			this.statusBar.setText("No scenarios available to select.");
		}
	}

	private void selectAllStrategies() {
		int count = this.strategyListModel.getSize();
		if (count > 0) {
			for (int i = 0; i < count; i++) {
				this.manuallySelectedStrategies.add(this.strategyListModel.getElementAt(i));
			}
			this.strategyList.addSelectionInterval(0, count - 1);
		} else {
			this.showingSelectionWarning = true;
			this.statusBar.setText("No strategies available to select.");
		}
	}

	private void clearScenarioSelection() {
		this.scenarioList.clearSelection();
		updateSelectionState();
	}

	private void clearStrategySelection() {
		this.strategyList.clearSelection();
		updateSelectionState();
	}

	private void onScenarioSelectionChanged() {
		Set<AttackScenario> current = new LinkedHashSet<>(this.scenarioList.getSelectedValuesList());
		Set<AttackScenario> added = new LinkedHashSet<>(current);
		added.removeAll(this.previousSelectedScenarios);
		Set<AttackScenario> removed = new LinkedHashSet<>(this.previousSelectedScenarios);
		removed.removeAll(current);

		this.previousSelectedScenarios.clear();
		this.previousSelectedScenarios.addAll(current);

		if (!added.isEmpty() || !removed.isEmpty()) {
			this.syncingStrategies = true;
			try {
				for (AttackScenario scenario : added) {
					int idx = ensureStrategyRegistered(scenario.getStrategy().getClass());
					this.strategyList.addSelectionInterval(idx, idx);
				}
				for (AttackScenario scenario : removed) {
					Class<? extends AttackStrategy> strategyClass = scenario.getStrategy().getClass();
					boolean stillUsedBySelectedScenario = current.stream()
						.anyMatch(other -> other.getStrategy().getClass().equals(strategyClass));
					if (!stillUsedBySelectedScenario && !this.manuallySelectedStrategies.contains(strategyClass)) {
						int idx = this.strategyListModel.indexOf(strategyClass);
						if (idx >= 0) {
							this.strategyList.removeSelectionInterval(idx, idx);
						}
					}
				}
				this.previousSelectedStrategies.clear();
				this.previousSelectedStrategies.addAll(this.strategyList.getSelectedValuesList());
			} finally {
				this.syncingStrategies = false;
			}
		}

		updateSelectionState();
	}

	private void onStrategySelectionChanged() {
		if (this.syncingStrategies) {
			return;
		}
		Set<Class<? extends AttackStrategy>> current = new LinkedHashSet<>(this.strategyList.getSelectedValuesList());
		for (Class<? extends AttackStrategy> strategyClass : current) {
			if (!this.previousSelectedStrategies.contains(strategyClass)) {
				this.manuallySelectedStrategies.add(strategyClass);
			}
		}
		for (Class<? extends AttackStrategy> strategyClass : this.previousSelectedStrategies) {
			if (!current.contains(strategyClass)) {
				this.manuallySelectedStrategies.remove(strategyClass);
			}
		}
		this.previousSelectedStrategies.clear();
		this.previousSelectedStrategies.addAll(current);

		updateSelectionState();
	}

	private void updateSelectionState() {
		boolean noScenariosLoaded = this.scenarioListModel.isEmpty();
		boolean noScenarioSelected = this.scenarioList.isSelectionEmpty();
		boolean noStrategySelected = this.strategyList.isSelectionEmpty();

		boolean hasValidSelection = !noScenariosLoaded && !noScenarioSelected && !noStrategySelected;
		this.openPetriNetButton.setEnabled(hasValidSelection);
		this.openCriticalPointButton.setEnabled(hasValidSelection);

		if (noScenariosLoaded) {
			return;
		}
		if (noScenarioSelected && noStrategySelected) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("No scenario or strategy selected. Select at least one scenario and one strategy to analyze.");
		} else if (noScenarioSelected) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("No scenario selected. Select at least one scenario to analyze.");
		} else if (noStrategySelected) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("No strategy selected. Select at least one strategy to analyze.");
		} else if (this.showingSelectionWarning) {
			this.showingSelectionWarning = false;
			int scenarioCount = this.scenarioList.getSelectedIndices().length;
			int strategyCount = this.strategyList.getSelectedIndices().length;
			this.statusBar.setText(
				"Ready: " + scenarioCount + " scenario(s) and " + strategyCount
					+ " strategy(ies) selected. Click 'Run Comparison Analysis' to compute."
			);
		}
	}

	private void runSelectedAnalysis() {
		if (this.scenarioListModel.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("No scenarios available to analyze.");
			return;
		}

		List<AttackScenario> selectedScenarios = this.scenarioList.getSelectedValuesList();
		List<Class<? extends AttackStrategy>> selectedStrategies = this.strategyList.getSelectedValuesList();

		if (selectedScenarios.isEmpty() && selectedStrategies.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("Select at least one scenario and at least one strategy to analyze.");
			return;
		}
		if (selectedScenarios.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("Select at least one scenario to analyze.");
			return;
		}
		if (selectedStrategies.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("Select at least one strategy to analyze.");
			return;
		}

		double timeStep = parseTimeStep();
		if (Double.isNaN(timeStep)) {
			return;
		}

		List<AttackScenario> analysisList;
		List<PetriNetCacheKey> cacheKeys;
		try {
			List<TargetScenarioEntry> targets = buildSelectedTargetScenarios(selectedScenarios, selectedStrategies);
			if (!validateTimeStepAgainstScenarios(timeStep, targets)) {
				return;
			}
			analysisList = new ArrayList<>(targets.size());
			cacheKeys = new ArrayList<>(targets.size());
			for (TargetScenarioEntry target : targets) {
				analysisList.add(target.scenario());
				cacheKeys.add(target.cacheKey());
			}
		} catch (RuntimeException ex) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Analysis failed: " + ex.getMessage());
			return;
		}

		try {
			List<ScenarioAnalysisResult> results = AttackScenarioAnalyzer.get().analyzeAll(analysisList, timeStep);
			displayResults(results, cacheKeys, timeStep);
		} catch (RuntimeException ex) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Analysis failed: " + ex.getMessage());
		}
	}

	private double parseTimeStep() {
		double timeStep;
		try {
			timeStep = Double.parseDouble(this.timeStepField.getText().trim());
		} catch (NumberFormatException ex) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Invalid numeric timeStep.");
			return Double.NaN;
		}

		if (!Double.isFinite(timeStep) || timeStep <= 0.0) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Invalid parameter: require timeStep > 0.");
			return Double.NaN;
		}

		return timeStep;
	}

	private boolean validateTimeStepAgainstScenarios(double timeStep, List<TargetScenarioEntry> targets) {
		for (TargetScenarioEntry target : targets) {
			AttackScenario scenario = target.scenario();
			if (timeStep > scenario.getTimeBound()) {
				this.showingSelectionWarning = false;
				this.statusBar.setText(
					"Invalid parameter: timeStep (" + timeStep + ") exceeds time bound ("
						+ scenario.getTimeBound() + ") of " + scenario.getName() + "."
				);
				return false;
			}
		}
		return true;
	}

	private List<TargetScenarioEntry> buildSelectedTargetScenarios(
		List<AttackScenario> selectedScenarios,
		List<Class<? extends AttackStrategy>> selectedStrategies
	) {
		Set<Class<? extends AttackStrategy>> selectedStrategySet = new LinkedHashSet<>(selectedStrategies);
		Map<AttackScenarioSignature, Set<Class<? extends AttackStrategy>>> seenBySignature = new HashMap<>();
		List<TargetScenarioEntry> targets = new ArrayList<>();

		// Pass 1: keep selected scenarios whose own strategy is among the selected strategies
		for (AttackScenario scenario : selectedScenarios) {
			Class<? extends AttackStrategy> ownStrategyClass = scenario.getStrategy().getClass();
			if (selectedStrategySet.contains(ownStrategyClass)) {
				AttackScenarioSignature signature = AttackScenarioSignature.from(scenario);
				if (seenBySignature.computeIfAbsent(signature, _ -> new HashSet<>()).add(ownStrategyClass)) {
					targets.add(new TargetScenarioEntry(
						scenario,
						new PetriNetCacheKey(scenario.getUuid(), ownStrategyClass)
					));
				}
			}
		}

		// Pass 2: create deduplicated variants for remaining (scenario signature, strategy) pairs
		for (AttackScenario scenario : selectedScenarios) {
			AttackScenarioSignature signature = AttackScenarioSignature.from(scenario);
			Set<Class<? extends AttackStrategy>> seenStrategies = seenBySignature.computeIfAbsent(signature, _ -> new HashSet<>());
			for (Class<? extends AttackStrategy> strategyClass : selectedStrategySet) {
				if (seenStrategies.add(strategyClass)) {
					AttackStrategy strategy = instantiateStrategy(strategyClass);
					AttackScenario variant = AttackScenarioBuilder.clone(scenario).withStrategy(strategy).build();
					targets.add(new TargetScenarioEntry(
						variant,
						new PetriNetCacheKey(scenario.getUuid(), strategyClass)
					));
				}
			}
		}
		return targets;
	}

	private static AttackStrategy instantiateStrategy(Class<? extends AttackStrategy> strategyClass) {
		try {
			return strategyClass.getDeclaredConstructor().newInstance();
		} catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("Could not instantiate strategy " + strategyClass.getSimpleName(), ex);
		}
	}

	private void displayResults(
		List<ScenarioAnalysisResult> results,
		List<PetriNetCacheKey> cacheKeys,
		double timeStep
	) {
		this.comparisonTableModel.setRowCount(0);
		this.goalSeriesDataset.removeAllSeries();
		this.detectedSeriesDataset.removeAllSeries();
		this.inProgressSeriesDataset.removeAllSeries();
		this.expectedValueSeriesDataset.removeAllSeries();
		this.detectionBreakdownDataset.removeAllSeries();

		Set<String> usedSeriesKeys = new HashSet<>();
		for (int idx = 0; idx < results.size(); idx++) {
			ScenarioAnalysisResult result = results.get(idx);
			AttackScenario scenario = result.getScenario();
			this.cachedPetriNets.put(cacheKeys.get(idx), result.getPetriNet());
			this.cachedAnalysisResults.put(
				new AnalysisCacheKey(cacheKeys.get(idx), result.getTimeBound(), timeStep),
				result
			);

			this.comparisonTableModel.addRow(new Object[] {
				scenario.getName(),
				scenario.getGraph().getName(),
				result.getStrategyName(),
				Double.toString(result.getTimeBound()),
				String.format(Locale.US, "%.4f", Double.valueOf(result.getFinalGoalProbability())),
				String.format(Locale.US, "%.4f", Double.valueOf(result.getFinalDetectedProbability())),
				String.format(Locale.US, "%.4f", Double.valueOf(result.getFinalInProgressProbability())),
				String.format(Locale.US, "%.3f", Double.valueOf(result.getFinalExpectedValue())),
				String.format(Locale.US, "%.3f", Double.valueOf(result.getMeanAttackDuration())),
				Integer.valueOf(result.getReachableMarkingsCount())
			});

			String baseSeriesKey = scenario.getName() + " (" + result.getStrategyName() + ")";
			String seriesKey = uniqueSeriesKey(baseSeriesKey, usedSeriesKeys);
			addCurveSeries(this.goalSeriesDataset, seriesKey, result.getTimePoints(), result.getGoalProbabilityCurve());
			addCurveSeries(this.detectedSeriesDataset, seriesKey, result.getTimePoints(), result.getDetectedProbabilityCurve());
			addCurveSeries(this.inProgressSeriesDataset, seriesKey, result.getTimePoints(), result.getInProgressProbabilityCurve());
			addCurveSeries(this.expectedValueSeriesDataset, seriesKey, result.getTimePoints(), result.getExpectedValueCurve());
		}

		styleAllCharts();
		populateDetectionBreakdownSelector(results);

		ScenarioAnalysisResult best = results.stream()
			.max(Comparator.comparingDouble(result -> result.getFinalGoalProbability()))
			.orElseThrow();
		double minTimeBound = results.stream()
			.mapToDouble(result -> result.getTimeBound())
			.min()
			.orElseThrow();
		double maxTimeBound = results.stream()
			.mapToDouble(result -> result.getTimeBound())
			.max()
			.orElseThrow();
		String horizonText = Double.compare(minTimeBound, maxTimeBound) == 0
			? "t = 0.." + Double.toString(maxTimeBound)
			: "t = per-scenario (" + Double.toString(minTimeBound) + ".." + Double.toString(maxTimeBound) + ")";
		this.showingSelectionWarning = false;
		this.statusBar.setText(
			"Analyzed " + results.size() + " scenario(s) for " + horizonText
				+ ", dt = " + Double.toString(timeStep)
				+ "  |  Best P(Goal): " + best.getScenario().getName()
				+ String.format(Locale.US, " (%.4f)", Double.valueOf(best.getFinalGoalProbability()))
		);
	}

	private static String uniqueSeriesKey(String baseKey, Set<String> usedKeys) {
		if (usedKeys.add(baseKey)) {
			return baseKey;
		}
		int suffix = 2;
		while (!usedKeys.add(baseKey + " #" + suffix)) {
			suffix++;
		}
		return baseKey + " #" + suffix;
	}

	private void populateDetectionBreakdownSelector(List<ScenarioAnalysisResult> results) {
		this.updatingBreakdownSelector = true;
		try {
			DefaultComboBoxModel<BreakdownRunOption> model = new DefaultComboBoxModel<>();
			for (ScenarioAnalysisResult result : results) {
				model.addElement(new BreakdownRunOption(result));
			}
			this.detectionBreakdownRunSelector.setModel(model);
			boolean hasResults = !results.isEmpty();
			this.detectionBreakdownRunSelector.setEnabled(hasResults);
			if (hasResults) {
				this.detectionBreakdownRunSelector.setSelectedIndex(0);
				renderDetectionBreakdownFor(results.get(0));
			}
		} finally {
			this.updatingBreakdownSelector = false;
		}
	}

	private void clearResults(String statusMessage) {
		this.comparisonTableModel.setRowCount(0);
		this.goalSeriesDataset.removeAllSeries();
		this.detectedSeriesDataset.removeAllSeries();
		this.inProgressSeriesDataset.removeAllSeries();
		this.expectedValueSeriesDataset.removeAllSeries();
		this.detectionBreakdownDataset.removeAllSeries();
		this.updatingBreakdownSelector = true;
		try {
			this.detectionBreakdownRunSelector.setModel(new DefaultComboBoxModel<>());
			this.detectionBreakdownRunSelector.setEnabled(false);
		} finally {
			this.updatingBreakdownSelector = false;
		}
		this.detectionBreakdownSummaryLabel.setText("");
		if (this.detectionBreakdownChart != null) {
			this.detectionBreakdownChart.setTitle("Detection Breakdown by Cause");
		}
		this.showingSelectionWarning = true;
		this.statusBar.setText(statusMessage);
	}

	private static void addCurveSeries(XYSeriesCollection dataset, String key, double[] timePoints, double[] values) {
		XYSeries series = new XYSeries(key, false, true);
		for (int i = 0; i < timePoints.length; i++) {
			series.add(timePoints[i], values[i]);
		}
		dataset.addSeries(series);
	}

	private static void addTableCurveSeries(DefaultTableXYDataset dataset, String key, double[] timePoints, double[] values) {
		XYSeries series = new XYSeries(key, true, false);
		for (int i = 0; i < timePoints.length; i++) {
			series.add(timePoints[i], values[i]);
		}
		dataset.addSeries(series);
	}

	private void styleAllCharts() {
		BasicStroke stroke = new BasicStroke(2.2f);
		for (JFreeChart chart : this.charts) {
			XYPlot plot = chart.getXYPlot();
			XYItemRenderer renderer = plot.getRenderer();
			int seriesCount = plot.getSeriesCount();
			for (int i = 0; i < seriesCount; i++) {
				renderer.setSeriesStroke(i, stroke);
				renderer.setSeriesPaint(i, SERIES_COLORS[i % SERIES_COLORS.length]);
			}
		}
	}

	private void openSelectedPetriNetViewer() {
		List<AttackScenario> selectedScenarios = this.scenarioList.getSelectedValuesList();
		List<Class<? extends AttackStrategy>> selectedStrategies = this.strategyList.getSelectedValuesList();
		if (!hasValidSelectionForAction(selectedScenarios, selectedStrategies, "to view its Petri net")) {
			return;
		}

		List<AttackScenarioPetriNet> petriNets;
		try {
			List<TargetScenarioEntry> targets = buildSelectedTargetScenarios(selectedScenarios, selectedStrategies);
			petriNets = new ArrayList<>(targets.size());
			for (TargetScenarioEntry target : targets) {
				AttackScenario scenario = target.scenario();
				AttackScenarioPetriNet net = this.cachedPetriNets.computeIfAbsent(
					target.cacheKey(),
					_ -> AttackScenarioPetriNetMapper.get().map(scenario)
				);
				petriNets.add(net);
			}
		} catch (RuntimeException ex) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Could not open Petri net viewer: " + ex.getMessage());
			return;
		}

		PetriNetViewer viewer = new PetriNetViewer(petriNets);
		openChildWindow(
			"petriNetViewerFrame",
			PetriNetViewer.frameTitleFor(petriNets.get(0)),
			viewer,
			1280,
			820,
			viewer::resetZoom
		);
	}

	private void openCriticalPointAnalysisWindow() {
		List<AttackScenario> selectedScenarios = this.scenarioList.getSelectedValuesList();
		List<Class<? extends AttackStrategy>> selectedStrategies = this.strategyList.getSelectedValuesList();
		if (!hasValidSelectionForAction(selectedScenarios, selectedStrategies, "to open Critical Point Analysis")) {
			return;
		}

		double timeStep = parseTimeStep();
		if (Double.isNaN(timeStep)) {
			return;
		}

		List<ScenarioAnalysisResult> results;
		try {
			List<TargetScenarioEntry> targets = buildSelectedTargetScenarios(selectedScenarios, selectedStrategies);
			if (!validateTimeStepAgainstScenarios(timeStep, targets)) {
				return;
			}
			results = new ArrayList<>(targets.size());
			for (TargetScenarioEntry target : targets) {
				AttackScenario scenario = target.scenario();
				AnalysisCacheKey analysisKey = new AnalysisCacheKey(
					target.cacheKey(),
					scenario.getTimeBound(),
					timeStep
				);
				ScenarioAnalysisResult result = this.cachedAnalysisResults.computeIfAbsent(
					analysisKey,
					_ -> AttackScenarioAnalyzer.get().analyze(scenario, timeStep)
				);
				this.cachedPetriNets.putIfAbsent(target.cacheKey(), result.getPetriNet());
				results.add(result);
			}
		} catch (RuntimeException ex) {
			this.showingSelectionWarning = false;
			this.statusBar.setText("Could not open Critical Point Analysis: " + ex.getMessage());
			return;
		}

		CriticalPointAnalysisPanel panel = new CriticalPointAnalysisPanel();
		panel.setResults(results);
		openChildWindow(
			"criticalPointAnalysisFrame",
			CriticalPointAnalysisPanel.frameTitleFor(results.get(0)),
			panel,
			1360,
			840,
			panel::fitGraph
		);
	}

	private boolean hasValidSelectionForAction(
		List<AttackScenario> selectedScenarios,
		List<Class<? extends AttackStrategy>> selectedStrategies,
		String actionSuffix
	) {
		if (selectedScenarios.isEmpty() && selectedStrategies.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("Select a scenario and a strategy first " + actionSuffix + ".");
			return false;
		}
		if (selectedScenarios.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("Select a scenario first " + actionSuffix + ".");
			return false;
		}
		if (selectedStrategies.isEmpty()) {
			this.showingSelectionWarning = true;
			this.statusBar.setText("Select at least one strategy first " + actionSuffix + ".");
			return false;
		}
		return true;
	}

	private void openChildWindow(
		String frameName,
		String title,
		Component content,
		int width,
		int height,
		Runnable afterVisible
	) {
		JFrame frame = new JFrame(title);
		frame.setName(frameName);
		frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		frame.getContentPane().add(content, BorderLayout.CENTER);
		frame.setSize(width, height);
		frame.setLocationRelativeTo(this);
		frame.setVisible(true);
		EventQueue.invokeLater(afterVisible);
	}

	private static final class ToggleListSelectionModel extends DefaultListSelectionModel {
		private boolean gestureStarted = false;

		@Override
		public void setSelectionInterval(int index0, int index1) {
			if (index0 == index1) {
				if (getValueIsAdjusting() && this.gestureStarted) {
					return;
				}
				if (isSelectedIndex(index0)) {
					super.removeSelectionInterval(index0, index0);
				} else {
					super.addSelectionInterval(index0, index0);
				}
				if (getValueIsAdjusting()) {
					this.gestureStarted = true;
				}
			} else {
				super.setSelectionInterval(index0, index1);
			}
		}

		@Override
		public void setValueIsAdjusting(boolean isAdjusting) {
			if (!isAdjusting) {
				this.gestureStarted = false;
			}
			super.setValueIsAdjusting(isAdjusting);
		}
	}

	private static final class ScenarioListCellRenderer extends DefaultListCellRenderer {
		@Override
		public Component getListCellRendererComponent(
			JList<?> list,
			Object value,
			int index,
			boolean isSelected,
			boolean cellHasFocus
		) {
			super.getListCellRendererComponent(list, value, index, isSelected, false);
			setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
			setBackground(isSelected ? UiTheme.SELECTION_BG : UiTheme.BG_SURFACE);
			setForeground(isSelected ? UiTheme.SELECTION_FG : UiTheme.TEXT_PRIMARY);
			if (value instanceof AttackScenario scenario) {
				setText(
					scenario.getName()
						+ "  [" + scenario.getStrategy().getClass().getSimpleName() + "]"
						+ "  (T=" + scenario.getTimeBound() + ")"
				);
			}
			return this;
		}
	}

	private static final class StrategyListCellRenderer extends DefaultListCellRenderer {
		@Override
		public Component getListCellRendererComponent(
			JList<?> list,
			Object value,
			int index,
			boolean isSelected,
			boolean cellHasFocus
		) {
			super.getListCellRendererComponent(list, value, index, isSelected, false);
			setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
			setBackground(isSelected ? UiTheme.SELECTION_BG : UiTheme.BG_SURFACE);
			setForeground(isSelected ? UiTheme.SELECTION_FG : UiTheme.TEXT_PRIMARY);
			if (value instanceof Class<?> strategyClass) {
				setText(strategyClass.getSimpleName());
			}
			return this;
		}
	}
}
