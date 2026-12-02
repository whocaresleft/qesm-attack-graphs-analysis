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
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.UUID;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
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
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.XYItemRenderer;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import org.jspecify.annotations.NonNull;

import qesm.project.common.Exponential;
import qesm.project.common.GoalCombination;
import qesm.project.graph.AttackGraph;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.petrinet.PetriNetViewer;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.FailCondition;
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
	
	private static final String[] TABLE_COLUMNS = {
		"Scenario",
		"Graph",
		"Strategy",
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

	private Path currentDirectory;
	private final DefaultListModel<AttackScenario> scenarioListModel = new DefaultListModel<>();
	private final JList<AttackScenario> scenarioList;
	
	private final DefaultListModel<Class<? extends AttackStrategy>> strategyListModel = new DefaultListModel<>();
	private final JList<Class<? extends AttackStrategy>> strategyList;
	
	private final Map<UUID, AttackScenarioPetriNet> cachedPetriNets = new LinkedHashMap<>();

	private final JTextField folderPathField = new JTextField(26);
	private final JTextField timeBoundField = new JTextField(6);
	private final JTextField timeStepField = new JTextField(5);
	
	private final JButton openPetriNetButton = new JButton("Open Petri Net Viewer");
	private final JLabel statusBar = new JLabel();

	private final DefaultTableModel comparisonTableModel;
	private final JTable comparisonTable;
	private final JTabbedPane chartsTabbedPane = new JTabbedPane();

	private final XYSeriesCollection goalSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection detectedSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection inProgressSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection expectedValueSeriesDataset = new XYSeriesCollection();
	private final XYSeriesCollection detectionBreakdownDataset = new XYSeriesCollection();
	private final JTextArea defenderAnalysisArea = createDefenderAnalysisArea();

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
		super(new BorderLayout(8, 8));
		this.currentDirectory = directory;

		this.folderPathField.setName("folderPathField");
		this.folderPathField.setEditable(false);
		this.folderPathField.setText(folderLabel);

		this.timeBoundField.setName("timeBoundField");
		this.timeStepField.setName("timeStepField");
		this.timeStepField.setText(Double.toString(AttackScenarioAnalyzer.DEFAULT_TIME_STEP));

		this.openPetriNetButton.setName("openPetriNetButton");
		this.openPetriNetButton.addActionListener(_ -> openSelectedPetriNetViewer());

		this.statusBar.setName("statusBar");
		this.statusBar.setBorder(BorderFactory.createEmptyBorder(0, 8, 6, 8));

		this.scenarioList = createScenarioList();
		this.strategyList = createStrategyList();
		this.comparisonTableModel = createComparisonTableModel();
		this.comparisonTable = createComparisonTable(this.comparisonTableModel);

		this.charts = createChartsAndPopulateTabs();

		add(createToolbar(), BorderLayout.NORTH);
		add(createMainSplitPane(), BorderLayout.CENTER);
		add(this.statusBar, BorderLayout.SOUTH);

		setScenarios(initialScenarios);
		setStrategies(loadStrategies());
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
			JFrame frame = new JFrame("QESM Attack Graph Strategy Analyzer");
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
		JList<AttackScenario> list = new JList<>(this.scenarioListModel);
		list.setName("scenarioList");
		list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
		list.setCellRenderer(new ScenarioListCellRenderer());
		list.addListSelectionListener(_ -> updateSelectionDependentButtons());
		return list;
	}

	private JList<Class<? extends AttackStrategy>> createStrategyList() {
		JList<Class<? extends AttackStrategy>> list = new JList<>(this.strategyListModel);
		list.setName("strategyList");
		list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
		list.setCellRenderer((lst, value, _, isSelected, _) -> {
		    JLabel label = new JLabel(value.getSimpleName());
		    label.setOpaque(true);
		    if (isSelected) {
		        label.setBackground(lst.getSelectionBackground());
		        label.setForeground(lst.getSelectionForeground());
		    } else {
		        label.setBackground(lst.getBackground());
		        label.setForeground(lst.getForeground());
		    }
		    return label;
		});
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
		table.setFillsViewportHeight(true);
		table.setRowHeight(24);
		table.getTableHeader().setReorderingAllowed(false);
		return table;
	}

	private JPanel createToolbar() {
		JPanel container = new JPanel();
		container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
		container.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));

		JPanel folderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
		folderRow.add(new JLabel("Scenario Folder:"));
		folderRow.add(this.folderPathField);

		JButton browseButton = new JButton("Browse Folder...");
		browseButton.setName("browseFolderButton");
		browseButton.addActionListener(_ -> browseFolder());
		folderRow.add(browseButton);

		JPanel paramsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
		paramsRow.add(new JLabel("Time Bound (T):"));
		paramsRow.add(this.timeBoundField);
		paramsRow.add(new JLabel("Time Step (dt):"));
		paramsRow.add(this.timeStepField);
		
		JButton runButton = new JButton("Run Comparison Analysis");
		runButton.setName("runAnalysisButton");
		runButton.addActionListener(_ -> runSelectedAnalysis());
		paramsRow.add(runButton);

		paramsRow.add(this.openPetriNetButton);

		container.add(folderRow);
		container.add(paramsRow);
		return container;
	}

	private JSplitPane createMainSplitPane() {
		JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, createSidebar(), createResultsPanel());
		splitPane.setDividerLocation(340);
		splitPane.setOneTouchExpandable(true);
		return splitPane;
	}

	private JPanel createSidebar() {
		JPanel sidebar = new JPanel();
		sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
		sidebar.setPreferredSize(new Dimension(350, 700));
		
		JPanel scenarioSidebar = new JPanel(new BorderLayout(4, 6));
		scenarioSidebar.setPreferredSize(new Dimension(340, 330));
		scenarioSidebar.setBorder(BorderFactory.createTitledBorder("Scenarios (Multi-Select)"));

		JScrollPane scenariolistScroll = new JScrollPane(this.scenarioList);
		scenarioSidebar.add(scenariolistScroll, BorderLayout.CENTER);

		JPanel scenarioButtonBar = new JPanel(new GridBagLayout());
		GridBagConstraints sgbc = new GridBagConstraints();
		sgbc.insets = new Insets(2, 2, 2, 2);
		sgbc.fill = GridBagConstraints.HORIZONTAL;
		sgbc.weightx = 1.0;

		JButton scenarioSelectAllButton = new JButton("Select All");
		scenarioSelectAllButton.setName("selectAllButton");
		scenarioSelectAllButton.addActionListener(_ -> selectAllScenarios());
		sgbc.gridx = 0;
		scenarioButtonBar.add(scenarioSelectAllButton, sgbc);

		JButton scenarioClearButton = new JButton("Clear Selection");
		scenarioClearButton.setName("clearSelectionButton");
		scenarioClearButton.addActionListener(_ -> clearScenarioSelection());
		sgbc.gridx = 1;
		scenarioButtonBar.add(scenarioClearButton, sgbc);
		scenarioSidebar.add(scenarioButtonBar, BorderLayout.SOUTH);
		
		
		JPanel strategySidebar = new JPanel(new BorderLayout(4, 6));
		strategySidebar.setPreferredSize(new Dimension(340, 330));
		strategySidebar.setBorder(BorderFactory.createTitledBorder("Strategies (Multi-Select)"));

		JScrollPane strategyListScroll = new JScrollPane(this.strategyList);
		strategySidebar.add(strategyListScroll, BorderLayout.CENTER);

		JPanel strategyButtonBar = new JPanel(new GridBagLayout());
		GridBagConstraints agbc = new GridBagConstraints();
		agbc.insets = new Insets(2, 2, 2, 2);
		agbc.fill = GridBagConstraints.HORIZONTAL;
		agbc.weightx = 1.0;

		JButton strategySelectAllButton = new JButton("Select All");
		strategySelectAllButton.setName("selectAllButton");
		strategySelectAllButton.addActionListener(_ -> selectAllStrategies());
		agbc.gridx = 0;
		strategyButtonBar.add(strategySelectAllButton, agbc);

		JButton strategyClearButton = new JButton("Clear Selection");
		strategyClearButton.setName("clearSelectionButton");
		strategyClearButton.addActionListener(_ -> clearStrategySelection());
		agbc.gridx = 1;
		strategyButtonBar.add(strategyClearButton, agbc);
		strategySidebar.add(strategyButtonBar, BorderLayout.SOUTH);
		
		
		sidebar.add(scenarioSidebar);
		sidebar.add(strategySidebar);
		return sidebar;
	}

	private JSplitPane createResultsPanel() {
		JScrollPane tableScroll = new JScrollPane(this.comparisonTable);
		tableScroll.setBorder(BorderFactory.createTitledBorder("Strategy & Scenario Comparison"));
		tableScroll.setPreferredSize(new Dimension(900, 210));

		this.chartsTabbedPane.setName("chartsTabbedPane");
		this.chartsTabbedPane.setBorder(BorderFactory.createTitledBorder("Transient Curves Over Time"));

		JSplitPane resultsSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, this.chartsTabbedPane);
		resultsSplit.setDividerLocation(210);
		resultsSplit.setOneTouchExpandable(true);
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
		JFreeChart breakdownChart = createMetricChart(
			"Detection Breakdown by Cause",
			"Probability",
			this.detectionBreakdownDataset,
			true
		);

		this.chartsTabbedPane.addTab("P(Goal Reached)", new ChartPanel(goalChart));
		this.chartsTabbedPane.addTab("P(Detected)", new ChartPanel(detectedChart));
		this.chartsTabbedPane.addTab("P(In Progress)", new ChartPanel(inProgressChart));
		this.chartsTabbedPane.addTab("Expected Goal Value", new ChartPanel(expectedValueChart));
		this.chartsTabbedPane.addTab("Detection Breakdown", new ChartPanel(breakdownChart));
		this.chartsTabbedPane.addTab("Defender Observer Analysis", new JScrollPane(this.defenderAnalysisArea));

		return List.of(goalChart, detectedChart, inProgressChart, expectedValueChart, breakdownChart);
	}

	private static JTextArea createDefenderAnalysisArea() {
		JTextArea area = new JTextArea();
		area.setName("defenderAnalysisArea");
		area.setEditable(false);
		area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		return area;
	}

	private static JFreeChart createMetricChart(
		String title,
		String rangeAxisLabel,
		XYSeriesCollection dataset,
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
		chart.setBackgroundPaint(Color.WHITE);
		XYPlot plot = chart.getXYPlot();
		plot.setBackgroundPaint(Color.WHITE);
		plot.setDomainGridlinePaint(new Color(0xE0E0E0));
		plot.setRangeGridlinePaint(new Color(0xE0E0E0));
		if (probabilityAxis) {
			plot.getRangeAxis().setRange(0.0, 1.05);
		} else {
			plot.getRangeAxis().setAutoRange(true);
		}
		return chart;
	}

	private void setScenarios(List<AttackScenario> scenarios) {
		this.scenarioListModel.clear();
		this.cachedPetriNets.clear();
		for (AttackScenario scenario : scenarios) {
			this.scenarioListModel.addElement(scenario);
		}

		double initialTimeBound = scenarios.isEmpty() ? 30.0 : scenarios.get(0).getTimeBound();
		this.timeBoundField.setText(Double.toString(initialTimeBound));

		if (!scenarios.isEmpty()) {
			this.scenarioList.setSelectedIndex(0);
			updateSelectionDependentButtons();
			runSelectedAnalysis();
		} else {
			clearResults("No scenario XML files found in folder.");
			updateSelectionDependentButtons();
		}
	}

	private void setStrategies(List<Class<? extends AttackStrategy>> strategies) {
		this.strategyListModel.clear();
		this.cachedPetriNets.clear();
		for (Class<? extends AttackStrategy> strategy : strategies) {
			this.strategyListModel.addElement(strategy);
		}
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
			this.scenarioList.setSelectionInterval(0, count - 1);
		}
		updateSelectionDependentButtons();
	}

	private void selectAllStrategies() {
		int count = this.strategyListModel.getSize();
		if (count > 0) {
			this.strategyList.setSelectionInterval(0, count - 1);
		}
	}
	
	private void clearScenarioSelection() {
		this.scenarioList.clearSelection();
		updateSelectionDependentButtons();
	}
	
	private void clearStrategySelection() {
		this.strategyList.clearSelection();
	}

	private void updateSelectionDependentButtons() {
		this.openPetriNetButton.setEnabled(!this.scenarioList.isSelectionEmpty());
	}

	private void runSelectedAnalysis() {
		List<AttackScenario> selected = this.scenarioList.getSelectedValuesList();
	
		if (selected.isEmpty()) {
			this.statusBar.setText("Select at least one scenario to analyze.");
			return;
		}

		Map<AttackScenarioSignature, Set<Class<? extends AttackStrategy>>> existingStrategiesByScenario = new HashMap<>();
		for (AttackScenario scenario : selected) {
			existingStrategiesByScenario.computeIfAbsent(AttackScenarioSignature.from(scenario), _ -> new HashSet<>()).add(scenario.getStrategy().getClass());
		}
		
		List<AttackScenario> variants = new ArrayList<>();
		
		// Create variants
		for (AttackScenario scenario : selected) {
			AttackStrategy currentStrategy = scenario.getStrategy();
			AttackScenarioSignature currentSignature = AttackScenarioSignature.from(scenario);
			
			for (Class<? extends AttackStrategy> strategyClass : this.strategyList.getSelectedValuesList()) {
				if (currentStrategy.getClass() !=  strategyClass && !(existingStrategiesByScenario.get(currentSignature).contains(strategyClass))) {
					try {
						AttackStrategy strategy = strategyClass.getDeclaredConstructor().newInstance();
						variants.add(AttackScenarioBuilder.clone(scenario).withStrategy(strategy).build());
						existingStrategiesByScenario.getOrDefault(currentSignature, Set.of()).add(strategyClass);
					} catch (Exception e) { /* nothing :) */ }
				}
			}
		}
		
		List<AttackScenario> analysisList = new ArrayList<>();
		analysisList.addAll(selected);
		analysisList.addAll(variants);
		
		double timeBound;
		double timeStep;
		try {
			timeBound = Double.parseDouble(this.timeBoundField.getText().trim());
			timeStep = Double.parseDouble(this.timeStepField.getText().trim());
		} catch (NumberFormatException ex) {
			this.statusBar.setText("Invalid numeric timeBound or timeStep.");
			return;
		}

		if (!Double.isFinite(timeBound) || timeBound <= 0.0 || !Double.isFinite(timeStep) || timeStep <= 0.0 || timeStep > timeBound) {
			this.statusBar.setText("Invalid parameters: require 0 < timeStep <= timeBound.");
			return;
		}

		try {
			List<ScenarioAnalysisResult> results = AttackScenarioAnalyzer.get().analyzeAll(analysisList, timeBound, timeStep);
			displayResults(results, timeBound, timeStep);
		} catch (RuntimeException ex) {
			this.statusBar.setText("Analysis failed: " + ex.getMessage());
		}
	}

	private void displayResults(List<ScenarioAnalysisResult> results, double timeBound, double timeStep) {
		this.comparisonTableModel.setRowCount(0);
		this.goalSeriesDataset.removeAllSeries();
		this.detectedSeriesDataset.removeAllSeries();
		this.inProgressSeriesDataset.removeAllSeries();
		this.expectedValueSeriesDataset.removeAllSeries();
		this.detectionBreakdownDataset.removeAllSeries();

		for (int idx = 0; idx < results.size(); idx++) {
			ScenarioAnalysisResult result = results.get(idx);
			AttackScenario scenario = result.getScenario();
			this.cachedPetriNets.put(scenario.getUuid(), result.getPetriNet());

			this.comparisonTableModel.addRow(new Object[] {
				scenario.getName(),
				scenario.getGraph().getName(),
				result.getStrategyName(),
				String.format(Locale.US, "%.4f", Double.valueOf(result.getFinalGoalProbability())),
				String.format(Locale.US, "%.4f", Double.valueOf(result.getFinalDetectedProbability())),
				String.format(Locale.US, "%.4f", Double.valueOf(result.getFinalInProgressProbability())),
				String.format(Locale.US, "%.3f", Double.valueOf(result.getFinalExpectedValue())),
				String.format(Locale.US, "%.3f", Double.valueOf(result.getMeanAttackDuration())),
				Integer.valueOf(result.getReachableMarkingsCount())
			});

			String seriesKey = scenario.getName() + " (" + result.getStrategyName() + ")";
			addCurveSeries(this.goalSeriesDataset, seriesKey, result.getTimePoints(), result.getGoalProbabilityCurve());
			addCurveSeries(this.detectedSeriesDataset, seriesKey, result.getTimePoints(), result.getDetectedProbabilityCurve());
			addCurveSeries(this.inProgressSeriesDataset, seriesKey, result.getTimePoints(), result.getInProgressProbabilityCurve());
			addCurveSeries(this.expectedValueSeriesDataset, seriesKey, result.getTimePoints(), result.getExpectedValueCurve());
			addCurveSeries(this.detectionBreakdownDataset, seriesKey + " - Vertex Det", result.getTimePoints(), result.getVertexDetectedProbabilityCurve());
			addCurveSeries(this.detectionBreakdownDataset, seriesKey + " - Step Ongoing Det", result.getTimePoints(), result.getStepOngoingDetectedProbabilityCurve());
			addCurveSeries(this.detectionBreakdownDataset, seriesKey + " - Step Failure Det", result.getTimePoints(), result.getStepFailureDetectedProbabilityCurve());
		}

		styleAllCharts();
		this.defenderAnalysisArea.setText(formatDefenderReport(results));
		this.defenderAnalysisArea.setCaretPosition(0);

		ScenarioAnalysisResult best = results.stream()
			.max(Comparator.comparingDouble(result -> result.getFinalGoalProbability()))
			.orElseThrow();
		this.statusBar.setText(
			"Analyzed " + results.size() + " scenario(s) for t = 0.." + Double.toString(timeBound)
				+ ", dt = " + Double.toString(timeStep)
				+ "  |  Best P(Goal): " + best.getScenario().getName()
				+ String.format(Locale.US, " (%.4f)", Double.valueOf(best.getFinalGoalProbability()))
		);
	}

	private void clearResults(String statusMessage) {
		this.comparisonTableModel.setRowCount(0);
		this.goalSeriesDataset.removeAllSeries();
		this.detectedSeriesDataset.removeAllSeries();
		this.inProgressSeriesDataset.removeAllSeries();
		this.expectedValueSeriesDataset.removeAllSeries();
		this.detectionBreakdownDataset.removeAllSeries();
		this.defenderAnalysisArea.setText(statusMessage);
		this.statusBar.setText(statusMessage);
	}

	private static String formatDefenderReport(List<ScenarioAnalysisResult> results) {
		StringBuilder sb = new StringBuilder();
		for (ScenarioAnalysisResult result : results) {
			AttackScenario scenario = result.getScenario();
			Map<String, Access> accessByName = new LinkedHashMap<>();
			for (Vertex vertex : scenario.getGraph().getVertices()) {
				if (vertex instanceof Access access) {
					accessByName.put(access.getName(), access);
				}
			}

			sb.append("=== ").append(scenario.getName()).append(" (").append(result.getStrategyName()).append(") ===\n");
			sb.append(String.format(
				Locale.US,
				"Mean Attack Duration E[Duration]: %.3f (horizon T=%.1f)%n",
				Double.valueOf(result.getMeanAttackDuration()),
				Double.valueOf(result.getTimeBound())
			));
			sb.append(String.format(
				Locale.US,
				"Detection Cause Breakdown: Vertex Det = %.4f, Step Ongoing Det = %.4f, Step Failure Det = %.4f (Total P(Detected) = %.4f)%n",
				Double.valueOf(result.getFinalVertexDetectedProbability()),
				Double.valueOf(result.getFinalStepOngoingDetectedProbability()),
				Double.valueOf(result.getFinalStepFailureDetectedProbability()),
				Double.valueOf(result.getFinalDetectedProbability())
			));

			sb.append("\nRecommended Access Observer Placement (Active Exposure Time tau(A)):\n");
			String topUnmonitored = null;
			double topUnmonitoredExposure = -1.0;
			for (Map.Entry<String, Double> entry : result.getAccessExposureTimes().entrySet()) {
				String accessName = entry.getKey();
				double exposure = entry.getValue().doubleValue();
				Access access = accessByName.get(accessName);
				String sensorStatus;
				if (access != null && access.getDetectionTime() instanceof Exponential exp) {
					sensorStatus = String.format(Locale.US, "MONITORED rate=%.4f", Double.valueOf(exp.getRate()));
				} else {
					sensorStatus = "UNMONITORED";
					if (exposure > topUnmonitoredExposure) {
						topUnmonitoredExposure = exposure;
						topUnmonitored = accessName;
					}
				}
				sb.append(String.format(Locale.US, "  %-18s exposure = %7.3f  [%s]%n", accessName, Double.valueOf(exposure), sensorStatus));
			}
			if (topUnmonitored != null) {
				sb.append(String.format(
					Locale.US,
					"  -> Priority new sensor placement: %s (highest unmonitored exposure = %.3f)%n",
					topUnmonitored,
					Double.valueOf(topUnmonitoredExposure)
				));
			}

			sb.append("\nActive Observer Interception P(d > 0 at T):\n");
			if (result.getDetectionProbabilitiesByPlace().isEmpty()) {
				sb.append("  <none>\n");
			} else {
				for (Map.Entry<String, Double> entry : result.getDetectionProbabilitiesByPlace().entrySet()) {
					sb.append(String.format(Locale.US, "  %-34s P(catch) = %.4f%n", entry.getKey(), entry.getValue()));
				}
			}

			sb.append("\nGoal Reach Probabilities P(G > 0 at T):\n");
			for (Map.Entry<String, Double> entry : result.getGoalReachProbabilities().entrySet()) {
				sb.append(String.format(Locale.US, "  %-18s P(reached) = %.4f%n", entry.getKey(), entry.getValue()));
			}
			sb.append('\n');
		}
		return sb.toString();
	}

	private static void addCurveSeries(XYSeriesCollection dataset, String key, double[] timePoints, double[] values) {
		XYSeries series = new XYSeries(key, false, true);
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
		AttackScenario selected = this.scenarioList.getSelectedValue();
		if (selected == null) {
			this.statusBar.setText("Select a scenario first to view its Petri net.");
			return;
		}
		AttackScenarioPetriNet petriNet = this.cachedPetriNets.computeIfAbsent(
			selected.getUuid(),
			_ -> AttackScenarioPetriNetMapper.get().map(selected)
		);
		PetriNetViewer viewer = new PetriNetViewer(petriNet);
		JFrame frame = new JFrame("Petri Net Viewer - " + selected.getName());
		frame.setName("petriNetViewerFrame");
		frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		frame.setContentPane(viewer);
		frame.setSize(1280, 820);
		frame.setLocationRelativeTo(this);
		frame.setVisible(true);
		EventQueue.invokeLater(viewer::resetZoom);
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
			super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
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
}
