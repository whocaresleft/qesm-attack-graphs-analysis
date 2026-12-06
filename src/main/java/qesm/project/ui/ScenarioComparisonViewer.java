package qesm.project.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

import qesm.project.analysis.AttackScenarioAnalyzer;
import qesm.project.analysis.ScenarioAnalysisResult;
import qesm.project.analysis.ScenarioAnalyzer;
import qesm.project.analysis.ScenarioVariantResolver;
import qesm.project.analysis.ScenarioVariantResolver.PetriNetCacheKey;
import qesm.project.analysis.ScenarioVariantResolver.TargetScenarioEntry;
import qesm.project.analysis.StrategyOption;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.petrinet.ScenarioPetriNetMapper;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.strategy.AttackStrategy;
import qesm.project.xml.ScenarioDirectoryLoader;
import qesm.project.xml.ScenarioLoader;

/**
 * Swing dashboard for loading {@link AttackScenario} XML files from a directory, comparing
 * multiple scenarios or strategies via CTMC transient analysis, inspecting plotted metric curves,
 * and opening the hierarchical {@link PetriNetViewer} or {@link CriticalPointAnalysisPanel} on demand.
 */
@SuppressWarnings("serial")
public class ScenarioComparisonViewer extends JPanel {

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

	private final ScenarioLoader scenarioLoader;
	private final ScenarioAnalyzer scenarioAnalyzer;
	private final ScenarioPetriNetMapper petriNetMapper;
	private final ScenarioVariantResolver variantResolver = new ScenarioVariantResolver();

	private Path currentDirectory;
	private final DefaultListModel<AttackScenario> scenarioListModel = new DefaultListModel<>();
	private final JList<AttackScenario> scenarioList;

	private final DefaultListModel<Class<? extends AttackStrategy>> strategyListModel = new DefaultListModel<>();
	private final JList<Class<? extends AttackStrategy>> strategyList;

	private final Set<AttackScenario> previousSelectedScenarios = new LinkedHashSet<>();
	private final Set<Class<? extends AttackStrategy>> previousSelectedStrategies = new LinkedHashSet<>();
	private final Set<Class<? extends AttackStrategy>> manuallySelectedStrategies = new HashSet<>();
	private boolean syncingStrategies = false;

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
	private final ComparisonChartsTabs chartsTabs = new ComparisonChartsTabs();
	private final Map<String, JFrame> openChildFrames = new HashMap<>();

	/**
	 * Creates the comparison dashboard by loading all scenarios found in {@code initialDirectory}.
	 *
	 * @param initialDirectory directory containing attack graph and scenario XML files
	 */
	public ScenarioComparisonViewer(Path initialDirectory) {
		this(
			Objects.requireNonNull(initialDirectory, "initialDirectory must not be null"),
			ScenarioDirectoryLoader.get().loadScenarios(initialDirectory),
			initialDirectory.toAbsolutePath().normalize().toString(),
			ScenarioDirectoryLoader.get(),
			AttackScenarioAnalyzer.get(),
			AttackScenarioPetriNetMapper.get()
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
			"In-memory scenarios",
			ScenarioDirectoryLoader.get(),
			AttackScenarioAnalyzer.get(),
			AttackScenarioPetriNetMapper.get()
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
			initialDirectory.toAbsolutePath().normalize().toString(),
			ScenarioDirectoryLoader.get(),
			AttackScenarioAnalyzer.get(),
			AttackScenarioPetriNetMapper.get()
		);
	}

	/**
	 * Dependency-injected constructor allowing custom loader, analyzer, and mapper implementations.
	 */
	public ScenarioComparisonViewer(
		Path initialDirectory,
		List<AttackScenario> initialScenarios,
		ScenarioLoader scenarioLoader,
		ScenarioAnalyzer scenarioAnalyzer,
		ScenarioPetriNetMapper petriNetMapper
	) {
		this(
			initialDirectory,
			List.copyOf(Objects.requireNonNull(initialScenarios, "initialScenarios must not be null")),
			initialDirectory != null ? initialDirectory.toAbsolutePath().normalize().toString() : "In-memory scenarios",
			scenarioLoader,
			scenarioAnalyzer,
			petriNetMapper
		);
	}

	private ScenarioComparisonViewer(
		Path directory,
		List<AttackScenario> initialScenarios,
		String folderLabel,
		ScenarioLoader scenarioLoader,
		ScenarioAnalyzer scenarioAnalyzer,
		ScenarioPetriNetMapper petriNetMapper
	) {
		super(new BorderLayout(0, 0));
		this.scenarioLoader = Objects.requireNonNull(scenarioLoader, "scenarioLoader must not be null");
		this.scenarioAnalyzer = Objects.requireNonNull(scenarioAnalyzer, "scenarioAnalyzer must not be null");
		this.petriNetMapper = Objects.requireNonNull(petriNetMapper, "petriNetMapper must not be null");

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

		JPanel contentWrapper = new JPanel(new BorderLayout());
		contentWrapper.setOpaque(false);
		contentWrapper.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		contentWrapper.add(createMainSplitPane(), BorderLayout.CENTER);

		add(createToolbar(), BorderLayout.NORTH);
		add(contentWrapper, BorderLayout.CENTER);
		add(this.statusBar, BorderLayout.SOUTH);

		setStrategies(StrategyOption.loadAvailableStrategies());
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

		JPanel chartsCard = UiTheme.createCard("Transient Curves Over Time", this.chartsTabs.getComponent());

		JSplitPane resultsSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableCard, chartsCard);
		resultsSplit.setDividerLocation(220);
		UiTheme.styleSplitPane(resultsSplit);
		return resultsSplit;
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
			this.variantResolver.clearCaches();
			for (AttackScenario scenario : scenarios) {
				this.scenarioListModel.addElement(scenario);
				ensureStrategyRegistered(scenario.getStrategy());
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

	private void setStrategies(List<StrategyOption> strategies) {
		this.syncingStrategies = true;
		try {
			this.strategyList.clearSelection();
			this.strategyListModel.clear();
			this.previousSelectedStrategies.clear();
			this.manuallySelectedStrategies.clear();
			this.variantResolver.clearCaches();
			this.variantResolver.registerStrategies(strategies);
			for (StrategyOption strategy : strategies) {
				this.strategyListModel.addElement(strategy.strategyClass());
			}
		} finally {
			this.syncingStrategies = false;
		}
	}

	private int ensureStrategyRegistered(AttackStrategy strategy) {
		this.variantResolver.registerStrategyFromInstance(strategy);
		Class<? extends AttackStrategy> strategyClass = strategy.getClass();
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
			List<AttackScenario> loaded = this.scenarioLoader.loadScenarios(nextDir);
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
			this.scenarioList.addSelectionInterval(0, count - 1);
		} else {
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
					int idx = ensureStrategyRegistered(scenario.getStrategy());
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
			this.statusBar.setText("No scenario or strategy selected. Select at least one scenario and one strategy to analyze.");
		} else if (noScenarioSelected) {
			this.statusBar.setText("No scenario selected. Select at least one scenario to analyze.");
		} else if (noStrategySelected) {
			this.statusBar.setText("No strategy selected. Select at least one strategy to analyze.");
		} else {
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
			this.statusBar.setText("No scenarios available to analyze.");
			return;
		}

		List<AttackScenario> selectedScenarios = this.scenarioList.getSelectedValuesList();
		List<Class<? extends AttackStrategy>> selectedStrategies = this.strategyList.getSelectedValuesList();

		if (selectedScenarios.isEmpty() && selectedStrategies.isEmpty()) {
			this.statusBar.setText("Select at least one scenario and at least one strategy to analyze.");
			return;
		}
		if (selectedScenarios.isEmpty()) {
			this.statusBar.setText("Select at least one scenario to analyze.");
			return;
		}
		if (selectedStrategies.isEmpty()) {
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
			List<TargetScenarioEntry> targets = this.variantResolver.buildTargetScenarios(selectedScenarios, selectedStrategies);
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
			this.statusBar.setText("Analysis failed: " + ex.getMessage());
			return;
		}

		try {
			List<ScenarioAnalysisResult> results = this.scenarioAnalyzer.analyzeAll(analysisList, timeStep);
			this.variantResolver.cacheResults(results, cacheKeys, timeStep);
			displayResults(results, timeStep);
		} catch (RuntimeException ex) {
			this.statusBar.setText("Analysis failed: " + ex.getMessage());
		}
	}

	private double parseTimeStep() {
		double timeStep;
		try {
			timeStep = Double.parseDouble(this.timeStepField.getText().trim());
		} catch (NumberFormatException ex) {
			this.statusBar.setText("Invalid numeric timeStep.");
			return Double.NaN;
		}

		if (!Double.isFinite(timeStep) || timeStep <= 0.0) {
			this.statusBar.setText("Invalid parameter: require timeStep > 0.");
			return Double.NaN;
		}

		return timeStep;
	}

	private boolean validateTimeStepAgainstScenarios(double timeStep, List<TargetScenarioEntry> targets) {
		for (TargetScenarioEntry target : targets) {
			AttackScenario scenario = target.scenario();
			if (timeStep > scenario.getTimeBound()) {
				this.statusBar.setText(
					"Invalid parameter: timeStep (" + timeStep + ") exceeds time bound ("
						+ scenario.getTimeBound() + ") of " + scenario.getName() + "."
				);
				return false;
			}
		}
		return true;
	}

	private void displayResults(List<ScenarioAnalysisResult> results, double timeStep) {
		if (results.isEmpty()) {
			return;
		}
		this.comparisonTableModel.setRowCount(0);
		ScenarioAnalysisResult best = results.get(0);
		double minTimeBound = best.getTimeBound();
		double maxTimeBound = best.getTimeBound();
		for (ScenarioAnalysisResult result : results) {
			AttackScenario scenario = result.getScenario();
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
			if (result.getFinalGoalProbability() > best.getFinalGoalProbability()) {
				best = result;
			}
			minTimeBound = Math.min(minTimeBound, result.getTimeBound());
			maxTimeBound = Math.max(maxTimeBound, result.getTimeBound());
		}

		this.chartsTabs.displayResults(results);

		String horizonText = Double.compare(minTimeBound, maxTimeBound) == 0
			? "t = 0.." + Double.toString(maxTimeBound)
			: "t = per-scenario (" + Double.toString(minTimeBound) + ".." + Double.toString(maxTimeBound) + ")";
		this.statusBar.setText(
			"Analyzed " + results.size() + " scenario(s) for " + horizonText
				+ ", dt = " + Double.toString(timeStep)
				+ "  |  Best P(Goal): " + best.getScenario().getName()
				+ String.format(Locale.US, " (%.4f)", Double.valueOf(best.getFinalGoalProbability()))
		);
	}

	private void clearResults(String statusMessage) {
		this.comparisonTableModel.setRowCount(0);
		this.chartsTabs.clear();
		this.statusBar.setText(statusMessage);
	}

	private void openSelectedPetriNetViewer() {
		List<AttackScenario> selectedScenarios = this.scenarioList.getSelectedValuesList();
		List<Class<? extends AttackStrategy>> selectedStrategies = this.strategyList.getSelectedValuesList();
		if (!hasValidSelectionForAction(selectedScenarios, selectedStrategies, "to view its Petri net")) {
			return;
		}

		List<AttackScenarioPetriNet> petriNets;
		try {
			List<TargetScenarioEntry> targets = this.variantResolver.buildTargetScenarios(selectedScenarios, selectedStrategies);
			petriNets = this.variantResolver.getOrMapPetriNets(targets, this.petriNetMapper);
		} catch (RuntimeException ex) {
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
			List<TargetScenarioEntry> targets = this.variantResolver.buildTargetScenarios(selectedScenarios, selectedStrategies);
			if (!validateTimeStepAgainstScenarios(timeStep, targets)) {
				return;
			}
			results = this.variantResolver.getOrAnalyzeResults(targets, timeStep, this.scenarioAnalyzer);
		} catch (RuntimeException ex) {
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
			this.statusBar.setText("Select a scenario and a strategy first " + actionSuffix + ".");
			return false;
		}
		if (selectedScenarios.isEmpty()) {
			this.statusBar.setText("Select a scenario first " + actionSuffix + ".");
			return false;
		}
		if (selectedStrategies.isEmpty()) {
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
		JFrame existing = this.openChildFrames.get(frameName);
		if (existing != null && existing.isDisplayable()) {
			existing.setTitle(title);
			existing.getContentPane().removeAll();
			existing.getContentPane().add(content, BorderLayout.CENTER);
			existing.revalidate();
			existing.repaint();
			if ((existing.getExtendedState() & Frame.ICONIFIED) != 0) {
				existing.setExtendedState(existing.getExtendedState() & ~Frame.ICONIFIED);
			}
			existing.setVisible(true);
			existing.toFront();
			existing.requestFocus();
			EventQueue.invokeLater(afterVisible);
			return;
		}

		JFrame frame = new JFrame(title);
		frame.setName(frameName);
		frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		frame.getContentPane().add(content, BorderLayout.CENTER);
		frame.setSize(width, height);
		frame.setLocationRelativeTo(this);
		frame.addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosed(WindowEvent e) {
				ScenarioComparisonViewer.this.openChildFrames.remove(frameName, frame);
			}
		});
		this.openChildFrames.put(frameName, frame);
		frame.setVisible(true);
		EventQueue.invokeLater(afterVisible);
	}

	static final class ToggleListSelectionModel extends DefaultListSelectionModel {
		private boolean gestureStarted = false;

		@Override
		public void setSelectionInterval(int index0, int index1) {
			if (index0 == index1 && getValueIsAdjusting()) {
				if (this.gestureStarted) {
					return;
				}
				if (isSelectedIndex(index0)) {
					super.removeSelectionInterval(index0, index0);
				} else {
					super.addSelectionInterval(index0, index0);
				}
				this.gestureStarted = true;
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
