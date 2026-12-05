package qesm.project.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

import org.oristool.petrinet.InhibitorArc;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Place;
import org.oristool.petrinet.Postcondition;
import org.oristool.petrinet.Precondition;
import org.oristool.petrinet.Transition;

import com.mxgraph.model.mxCell;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.swing.mxGraphOutline;
import com.mxgraph.util.mxConstants;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxStylesheet;

import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.graph.vertex.Skill;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.StepSubNet;
import qesm.project.petrinet.VertexDetectionSubNet;

/**
 * Interactive Swing viewer for an {@link AttackScenarioPetriNet} backed by JGraphX.
 * <p>
 * Renders a high-level macro view by default where each attack step sub-network is collapsed
 * into a single macro-node, while clicking any step (or vertex) visualizes its internal SIRIO
 * sub-network in the side panel. Steps can also be expanded inline via double-click or the toolbar.
 */
@SuppressWarnings("serial")
public class PetriNetViewer extends JPanel {

	private static final double PLACE_SIZE = 50.0;
	private static final double TRANSITION_WIDTH = 110.0;
	private static final double TRANSITION_HEIGHT = 34.0;
	private static final double MACRO_WIDTH = 148.0;
	private static final double MACRO_HEIGHT = 40.0;

	static final String SHAPE_PETRI_PLACE = MxGraphSupport.SHAPE_PETRI_PLACE;
	static final String STYLE_KEY_TOKENS = MxGraphSupport.STYLE_KEY_TOKENS;

	static final String STYLE_PLACE = "place";
	static final String STYLE_ACCESS_PLACE = "accessPlace";
	static final String STYLE_KNOWLEDGE_PLACE = "knowledgePlace";
	static final String STYLE_SKILL_PLACE = "skillPlace";
	static final String STYLE_GOAL_PLACE = "goalPlace";
	static final String STYLE_DETECTION_PLACE = "detectionPlace";
	static final String STYLE_STEP_MACRO = "stepMacro";
	static final String STYLE_EXP_TRANSITION = "expTransition";
	static final String STYLE_IMM_TRANSITION = "immTransition";
	static final String STYLE_MACRO_EDGE = "macroEdge";
	static final String STYLE_NORMAL_EDGE = "normalEdge";
	static final String STYLE_READ_EDGE = "readEdge";
	static final String STYLE_INHIBITOR_EDGE = "inhibitorEdge";
	static final String STYLE_UPDATER_EDGE = "updaterEdge";

	private static final String COLOR_INTERNAL_FILL = "#FFFFFF";
	private static final String COLOR_INTERNAL_STROKE = "#2E4057";
	private static final String COLOR_ACCESS_FILL = "#DF9A9A";
	private static final String COLOR_ACCESS_STROKE = "#8E3B3B";
	private static final String COLOR_KNOWLEDGE_FILL = "#C9F5C9";
	private static final String COLOR_KNOWLEDGE_STROKE = "#2E7D32";
	private static final String COLOR_SKILL_FILL = "#C6DCF2";
	private static final String COLOR_SKILL_STROKE = "#2B5B84";
	private static final String COLOR_GOAL_FILL = "#FFC266";
	private static final String COLOR_GOAL_STROKE = "#B36B00";
	private static final String COLOR_DETECTION_FILL = "#E8DAEF";
	private static final String COLOR_DETECTION_STROKE = "#6C3483";
	private static final String COLOR_STEP_FILL = "#FDF9B4";
	private static final String COLOR_STEP_STROKE = "#5A5522";
	private static final String COLOR_MACRO_ARROW = "#2C3E50";

	private final List<AttackScenarioPetriNet> availablePetriNets;
	private AttackScenarioPetriNet scenarioPetriNet;
	private final Set<Place> vertexPlaceSet = new LinkedHashSet<>();
	private final Map<Place, Vertex> vertexByPlace = new LinkedHashMap<>();
	private final Set<Place> detectionPlaceSet = new LinkedHashSet<>();

	private final List<StepSubNet> stepSubNets = new ArrayList<>();
	private final Map<Place, VertexDetectionSubNet> detectionByVertex = new LinkedHashMap<>();
	private final Map<Place, StepSubNet> stepByInternalPlace = new HashMap<>();
	private final Map<Transition, StepSubNet> stepByInternalTransition = new HashMap<>();

	private final Set<StepSubNet> expandedSteps = new LinkedHashSet<>();
	private boolean showAttackerIdle = false;
	private boolean showVertexDetections = false;
	private int currentOrientation = SwingConstants.WEST;
	private StepSubNet selectedStep;
	private boolean updatingSelector = false;

	private final mxGraph mainGraph;
	private final mxGraphComponent mainComponent;
	private final Map<Object, Place> mainPlaceByCell = new HashMap<>();
	private final Map<Object, Transition> mainTransitionByCell = new HashMap<>();
	private final Map<Object, StepSubNet> mainStepByMacroCell = new HashMap<>();

	private final mxGraph subNetGraph;
	private final mxGraphComponent subNetComponent;
	private final Map<Object, Place> subPlaceByCell = new HashMap<>();
	private final Map<Object, Transition> subTransitionByCell = new HashMap<>();
	private final Map<Object, StepSubNet> subStepByMacroCell = new HashMap<>();

	private final JComboBox<PetriNetOption> scenarioSelector = new JComboBox<>();
	private final JLabel subNetTitleLabel = new JLabel("Sub-Network");
	private final JButton expandStepButton;
	private final JTextArea detailsArea;
	private final JLabel statusBar = new JLabel();

	/**
	 * Builds a hierarchical Petri net viewer panel for a single scenario net.
	 *
	 * @param scenarioPetriNet the mapped scenario Petri net to render
	 */
	public PetriNetViewer(AttackScenarioPetriNet scenarioPetriNet) {
		this(List.of(Objects.requireNonNull(scenarioPetriNet, "scenarioPetriNet must not be null")));
	}

	/**
	 * Builds a hierarchical Petri net viewer panel with a scenario selector populated from
	 * {@code scenarioPetriNets}.
	 *
	 * @param scenarioPetriNets non-empty list of mapped scenario Petri nets to switch between
	 */
	public PetriNetViewer(List<AttackScenarioPetriNet> scenarioPetriNets) {
		super(new BorderLayout(0, 0));
		setBackground(UiTheme.BG_APP);
		Objects.requireNonNull(scenarioPetriNets, "scenarioPetriNets must not be null");
		if (scenarioPetriNets.isEmpty()) {
			throw new IllegalArgumentException("scenarioPetriNets must not be empty");
		}
		List<AttackScenarioPetriNet> validated = new ArrayList<>(scenarioPetriNets.size());
		for (AttackScenarioPetriNet net : scenarioPetriNets) {
			validated.add(Objects.requireNonNull(net, "scenarioPetriNets must not contain null entries"));
		}
		this.availablePetriNets = List.copyOf(validated);
		this.scenarioPetriNet = this.availablePetriNets.get(0);

		this.mainGraph = MxGraphSupport.createReadOnlyGraph();
		this.subNetGraph = MxGraphSupport.createReadOnlyGraph();
		registerStyles(this.mainGraph.getStylesheet());
		registerStyles(this.subNetGraph.getStylesheet());

		this.mainComponent = MxGraphSupport.createGraphComponent(this.mainGraph);
		this.mainComponent.setName("mainGraphComponent");
		this.subNetComponent = MxGraphSupport.createGraphComponent(this.subNetGraph);
		this.subNetComponent.setName("subNetGraphComponent");
		this.subNetTitleLabel.setName("subNetTitleLabel");
		this.detailsArea = MxGraphSupport.createDetailsArea();
		this.detailsArea.setName("detailsArea");
		this.statusBar.setName("statusBar");
		UiTheme.styleStatusBar(this.statusBar);
		this.expandStepButton = UiTheme.createButton(
			"expandStepButton",
			"Expand / Collapse Step",
			UiTheme.ButtonVariant.ACCENT_PETRI,
			this::toggleSelectedStepExpanded
		);
		configureScenarioSelector();

		loadPetriNet(this.scenarioPetriNet);
		installMainMouseListener();
		installSubNetMouseListener();

		JPanel contentWrapper = new JPanel(new BorderLayout());
		contentWrapper.setOpaque(false);
		contentWrapper.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		contentWrapper.add(createMainSplitPane(), BorderLayout.CENTER);

		add(createToolbar(), BorderLayout.NORTH);
		add(contentWrapper, BorderLayout.CENTER);
		add(this.statusBar, BorderLayout.SOUTH);
	}

	/**
	 * Formats a descriptive window title for the given mapped scenario Petri net.
	 *
	 * @param petriNet the displayed scenario Petri net
	 * @return formatted frame title
	 */
	public static String frameTitleFor(AttackScenarioPetriNet petriNet) {
		Objects.requireNonNull(petriNet, "petriNet must not be null");
		return "Petri Net Viewer - "
			+ petriNet.getScenario().getName()
			+ " [" + petriNet.getScenario().getStrategy().getClass().getSimpleName() + "]";
	}

	private void configureScenarioSelector() {
		this.scenarioSelector.setName("petriNetScenarioSelector");
		UiTheme.styleComboBox(this.scenarioSelector, 300);
		this.updatingSelector = true;
		try {
			DefaultComboBoxModel<PetriNetOption> model = new DefaultComboBoxModel<>();
			for (AttackScenarioPetriNet net : this.availablePetriNets) {
				model.addElement(new PetriNetOption(net));
			}
			this.scenarioSelector.setModel(model);
			this.scenarioSelector.setSelectedIndex(0);
		} finally {
			this.updatingSelector = false;
		}
		this.scenarioSelector.addActionListener(_ -> {
			if (this.updatingSelector) {
				return;
			}
			Object item = this.scenarioSelector.getSelectedItem();
			if (item instanceof PetriNetOption option) {
				loadPetriNet(option.petriNet());
			}
		});
	}

	private void loadPetriNet(AttackScenarioPetriNet nextNet) {
		this.scenarioPetriNet = nextNet;
		this.vertexPlaceSet.clear();
		this.vertexPlaceSet.addAll(nextNet.getVertexPlaces().values());
		this.vertexByPlace.clear();
		this.vertexByPlace.putAll(mapVertexByPlace(nextNet));
		this.detectionPlaceSet.clear();
		this.detectionPlaceSet.addAll(nextNet.getDetectionPlaces());

		this.stepSubNets.clear();
		this.detectionByVertex.clear();
		this.stepByInternalPlace.clear();
		this.stepByInternalTransition.clear();
		this.expandedSteps.clear();
		this.selectedStep = null;

		populateTopologyFromDescriptors(nextNet);
		rebuildMainGraph();
		clearSubNetGraph();
		selectInitialStepOrOverview();

		if (SwingUtilities.getWindowAncestor(this) instanceof JFrame frame) {
			frame.setTitle(frameTitleFor(nextNet));
		}
		EventQueue.invokeLater(this::resetZoom);
	}

	private void populateTopologyFromDescriptors(AttackScenarioPetriNet nextNet) {
		for (StepSubNet step : nextNet.getStepSubNets()) {
			this.stepSubNets.add(step);
			for (Place p : step.internalPlaces()) {
				this.stepByInternalPlace.put(p, step);
			}
			for (Transition t : step.internalTransitions()) {
				this.stepByInternalTransition.put(t, step);
			}
		}
		this.detectionByVertex.putAll(nextNet.getVertexDetectionSubNets());
	}

	/**
	 * Opens the Petri net viewer in a maximized Swing window on the Event Dispatch Thread.
	 *
	 * @param scenarioPetriNet the mapped scenario Petri net to display
	 */
	public static void show(AttackScenarioPetriNet scenarioPetriNet) {
		Objects.requireNonNull(scenarioPetriNet, "scenarioPetriNet must not be null");
		EventQueue.invokeLater(() -> {
			PetriNetViewer viewer = new PetriNetViewer(scenarioPetriNet);
			JFrame frame = new JFrame("Petri Net Viewer");
			frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
			frame.setContentPane(viewer);
			frame.setSize(1360, 860);
			frame.setLocationRelativeTo(null);
			frame.setExtendedState(Frame.MAXIMIZED_BOTH);
			frame.setVisible(true);
			EventQueue.invokeLater(viewer::resetZoom);
		});
	}

	/**
	 * Resets zoom and centers both the main Petri net and the active sub-network view.
	 */
	public void resetZoom() {
		MxGraphSupport.fitGraph(this.mainComponent, 24.0);
		MxGraphSupport.fitGraph(this.subNetComponent, 24.0);
	}

	private void expandAllSteps() {
		this.expandedSteps.addAll(this.stepSubNets);
		rebuildMainGraph();
	}

	private void collapseAllSteps() {
		this.expandedSteps.clear();
		rebuildMainGraph();
	}

	private void setShowAttackerIdle(boolean show) {
		this.showAttackerIdle = show;
		rebuildMainGraph();
	}

	private void setShowVertexDetections(boolean show) {
		this.showVertexDetections = show;
		rebuildMainGraph();
	}

	private void setLayoutOrientation(int orientation) {
		this.currentOrientation = orientation;
		MxGraphSupport.applyHierarchicalLayout(this.mainGraph, this.mainComponent, this.currentOrientation, 34, 72, 14);
		MxGraphSupport.fitGraph(this.mainComponent, 24.0);
		updateStatusBar();
	}

	// styles

	private static void registerStyles(mxStylesheet stylesheet) {
		stylesheet.putCellStyle(STYLE_PLACE, placeStyle(COLOR_INTERNAL_FILL, COLOR_INTERNAL_STROKE, 1.5, 0));
		stylesheet.putCellStyle(STYLE_ACCESS_PLACE, placeStyle(COLOR_ACCESS_FILL, COLOR_ACCESS_STROKE, 1.8, 0));
		stylesheet.putCellStyle(STYLE_KNOWLEDGE_PLACE, placeStyle(COLOR_KNOWLEDGE_FILL, COLOR_KNOWLEDGE_STROKE, 1.8, 0));
		stylesheet.putCellStyle(STYLE_SKILL_PLACE, placeStyle(COLOR_SKILL_FILL, COLOR_SKILL_STROKE, 1.8, 0));
		stylesheet.putCellStyle(STYLE_GOAL_PLACE, placeStyle(COLOR_GOAL_FILL, COLOR_GOAL_STROKE, 2.2, mxConstants.FONT_BOLD));
		stylesheet.putCellStyle(STYLE_DETECTION_PLACE, placeStyle(COLOR_DETECTION_FILL, COLOR_DETECTION_STROKE, 1.8, 0));
		stylesheet.putCellStyle(
			STYLE_STEP_MACRO,
			transitionStyle(COLOR_STEP_FILL, COLOR_STEP_STROKE, "#1A1A1A", 1.8, mxConstants.FONT_BOLD, true)
		);
		stylesheet.putCellStyle(
			STYLE_EXP_TRANSITION,
			transitionStyle("#FEF9E7", "#1C2833", "#1C2833", 2.0, 0, false)
		);
		stylesheet.putCellStyle(
			STYLE_IMM_TRANSITION,
			transitionStyle("#2C3E50", "#17202A", "#FFFFFF", 1.5, 0, false)
		);
		stylesheet.putCellStyle(STYLE_MACRO_EDGE, edgeStyle(COLOR_MACRO_ARROW, null, mxConstants.ARROW_CLASSIC, true, false, 1.5));
		stylesheet.putCellStyle(STYLE_NORMAL_EDGE, edgeStyle("#2C3E50", null, mxConstants.ARROW_CLASSIC, true, false, 1.3));
		stylesheet.putCellStyle(
			STYLE_READ_EDGE,
			edgeStyle("#1F618D", mxConstants.ARROW_CLASSIC, mxConstants.ARROW_CLASSIC, true, false, 1.3)
		);
		stylesheet.putCellStyle(STYLE_INHIBITOR_EDGE, edgeStyle("#C0392B", null, mxConstants.ARROW_OVAL, false, false, 1.3));
		stylesheet.putCellStyle(STYLE_UPDATER_EDGE, edgeStyle("#8E44AD", null, mxConstants.ARROW_OPEN, true, true, 1.3));
	}

	private static Map<String, Object> placeStyle(String fill, String stroke, double strokeWidth, int fontStyle) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_SHAPE, SHAPE_PETRI_PLACE);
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
		return style;
	}

	private static Map<String, Object> transitionStyle(
		String fill,
		String stroke,
		String fontColor,
		double strokeWidth,
		int fontStyle,
		boolean rounded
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
		style.put(mxConstants.STYLE_ROUNDED, Boolean.valueOf(rounded));
		style.put(mxConstants.STYLE_WHITE_SPACE, "wrap");
		style.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_CENTER);
		style.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_MIDDLE);
		return style;
	}

	private static Map<String, Object> edgeStyle(
		String stroke,
		String startArrow,
		String endArrow,
		boolean endFill,
		boolean dashed,
		double strokeWidth
	) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_STROKECOLOR, stroke);
		style.put(mxConstants.STYLE_STROKEWIDTH, Double.valueOf(strokeWidth));
		style.put(mxConstants.STYLE_ROUNDED, Boolean.TRUE);
		style.put(mxConstants.STYLE_FONTCOLOR, stroke);
		style.put(mxConstants.STYLE_FONTSIZE, Integer.valueOf(9));
		style.put(mxConstants.STYLE_ENDARROW, endArrow);
		style.put(mxConstants.STYLE_ENDFILL, Integer.valueOf(endFill ? 1 : 0));
		if (startArrow != null) {
			style.put(mxConstants.STYLE_STARTARROW, startArrow);
		}
		if (dashed) {
			style.put(mxConstants.STYLE_DASHED, Boolean.TRUE);
		}
		return style;
	}

	// main graph rendering

	private void rebuildMainGraph() {
		this.mainPlaceByCell.clear();
		this.mainTransitionByCell.clear();
		this.mainStepByMacroCell.clear();

		PetriNet net = this.scenarioPetriNet.getNet();
		Object parent = this.mainGraph.getDefaultParent();
		Map<Place, Object> placeCells = new LinkedHashMap<>();
		Map<Transition, Object> transitionCells = new LinkedHashMap<>();

		this.mainGraph.getModel().beginUpdate();
		try {
			this.mainGraph.removeCells(this.mainGraph.getChildCells(parent));

			for (Place vPlace : sortedPlaces(this.vertexPlaceSet)) {
				boolean showDetBadge = !this.showVertexDetections && this.detectionByVertex.containsKey(vPlace);
				Object cell = insertPlaceVertex(this.mainGraph, parent, vPlace, showDetBadge, this.mainPlaceByCell);
				placeCells.put(vPlace, cell);
			}

			if (this.showAttackerIdle) {
				Place idle = this.scenarioPetriNet.getAttackerIdle();
				placeCells.put(idle, insertPlaceVertex(this.mainGraph, parent, idle, false, this.mainPlaceByCell));
			}

			if (this.showVertexDetections) {
				addVertexDetectionsToMain(parent, net, placeCells, transitionCells);
			}

			for (StepSubNet step : this.stepSubNets) {
				if (this.expandedSteps.contains(step)) {
					addExpandedStepToMain(parent, net, step, placeCells, transitionCells);
				} else {
					addCollapsedStepToMain(parent, step, placeCells);
				}
			}
		} finally {
			this.mainGraph.getModel().endUpdate();
		}

		MxGraphSupport.applyHierarchicalLayout(this.mainGraph, this.mainComponent, this.currentOrientation, 34, 72, 14);
		MxGraphSupport.fitGraph(this.mainComponent, 24.0);
		updateStatusBar();
	}

	private void addVertexDetectionsToMain(
		Object parent,
		PetriNet net,
		Map<Place, Object> placeCells,
		Map<Transition, Object> transitionCells
	) {
		for (VertexDetectionSubNet det : this.detectionByVertex.values()) {
			Object detPlaceCell = insertPlaceVertex(
				this.mainGraph, parent, det.detectedPlace(), false, this.mainPlaceByCell
			);
			placeCells.put(det.detectedPlace(), detPlaceCell);
			Object detTransCell = insertTransitionVertex(
				this.mainGraph, parent, det.detectionTransition(), this.mainTransitionByCell
			);
			transitionCells.put(det.detectionTransition(), detTransCell);
			addTransitionArcs(this.mainGraph, parent, net, det.detectionTransition(), placeCells, transitionCells);
		}
	}

	private void addCollapsedStepToMain(Object parent, StepSubNet step, Map<Place, Object> placeCells) {
		String label = step.name() + "\nw=" + PetriNetDetailsFormatter.formatNumber(step.initialWeight()) + "  [+]";
		Object macroCell = this.mainGraph.insertVertex(parent, null, label, 0, 0, MACRO_WIDTH, MACRO_HEIGHT, STYLE_STEP_MACRO);
		this.mainStepByMacroCell.put(macroCell, step);

		if (this.showAttackerIdle) {
			Object idleCell = placeCells.get(this.scenarioPetriNet.getAttackerIdle());
			if (idleCell != null) {
				this.mainGraph.insertEdge(parent, null, "", idleCell, macroCell, STYLE_MACRO_EDGE);
			}
		}
		for (Place req : step.requires()) {
			Object reqCell = placeCells.get(req);
			if (reqCell != null) {
				this.mainGraph.insertEdge(parent, null, "", reqCell, macroCell, STYLE_MACRO_EDGE);
			}
		}
		for (Place prod : step.produces()) {
			Object prodCell = placeCells.get(prod);
			if (prodCell != null) {
				this.mainGraph.insertEdge(parent, null, "", macroCell, prodCell, STYLE_MACRO_EDGE);
			}
		}
	}

	private void addExpandedStepToMain(
		Object parent,
		PetriNet net,
		StepSubNet step,
		Map<Place, Object> placeCells,
		Map<Transition, Object> transitionCells
	) {
		for (Place internalPlace : step.internalPlaces()) {
			Object cell = insertPlaceVertex(this.mainGraph, parent, internalPlace, false, this.mainPlaceByCell);
			placeCells.put(internalPlace, cell);
		}
		for (Transition internalTransition : step.internalTransitions()) {
			Object cell = insertTransitionVertex(this.mainGraph, parent, internalTransition, this.mainTransitionByCell);
			transitionCells.put(internalTransition, cell);
		}
		for (Transition internalTransition : step.internalTransitions()) {
			addTransitionArcs(this.mainGraph, parent, net, internalTransition, placeCells, transitionCells);
		}
	}

	// sub-network sidebar rendering

	private void selectInitialStepOrOverview() {
		StepSubNet initialStep = findFirstEnabledStep();
		if (initialStep != null) {
			selectStep(initialStep);
		} else {
			this.expandStepButton.setEnabled(false);
			showOverviewDetails();
		}
	}

	private void clearSubNetGraph() {
		this.subPlaceByCell.clear();
		this.subTransitionByCell.clear();
		this.subStepByMacroCell.clear();
		this.subNetTitleLabel.setText("Sub-Network");
		Object parent = this.subNetGraph.getDefaultParent();
		this.subNetGraph.getModel().beginUpdate();
		try {
			this.subNetGraph.removeCells(this.subNetGraph.getChildCells(parent));
		} finally {
			this.subNetGraph.getModel().endUpdate();
		}
	}

	private StepSubNet findFirstEnabledStep() {
		PetriNet net = this.scenarioPetriNet.getNet();
		Marking initial = this.scenarioPetriNet.getInitialMarking();
		for (StepSubNet step : this.stepSubNets) {
			if (net.isEnabled(step.start(), initial)) {
				return step;
			}
		}
		return this.stepSubNets.isEmpty() ? null : this.stepSubNets.get(0);
	}

	private void selectStep(StepSubNet step) {
		this.selectedStep = step;
		this.expandStepButton.setEnabled(true);
		this.subNetTitleLabel.setText("Step Sub-Net: " + step.name() + "  (" + step.internalPlaces().size()
			+ " internal places, " + step.internalTransitions().size() + " transitions)");
		renderStepSubNet(step);
		showStepDetails(step);
	}

	private void selectVertex(Place vertexPlace) {
		this.selectedStep = null;
		this.expandStepButton.setEnabled(false);
		this.subNetTitleLabel.setText("Vertex Context: " + vertexPlace.getName());
		renderVertexSubNet(vertexPlace);
		showPlaceDetails(vertexPlace);
	}

	private void renderStepSubNet(StepSubNet step) {
		this.subPlaceByCell.clear();
		this.subTransitionByCell.clear();
		this.subStepByMacroCell.clear();

		PetriNet net = this.scenarioPetriNet.getNet();
		Object parent = this.subNetGraph.getDefaultParent();
		Map<Place, Object> placeCells = new LinkedHashMap<>();
		Map<Transition, Object> transitionCells = new LinkedHashMap<>();

		this.subNetGraph.getModel().beginUpdate();
		try {
			this.subNetGraph.removeCells(this.subNetGraph.getChildCells(parent));

			Place idle = this.scenarioPetriNet.getAttackerIdle();
			placeCells.put(idle, insertPlaceVertex(this.subNetGraph, parent, idle, false, this.subPlaceByCell));

			for (Place req : step.requires()) {
				placeCells.putIfAbsent(req, insertPlaceVertex(this.subNetGraph, parent, req, false, this.subPlaceByCell));
			}
			for (Place prod : step.produces()) {
				placeCells.putIfAbsent(prod, insertPlaceVertex(this.subNetGraph, parent, prod, false, this.subPlaceByCell));
			}
			for (Place internal : step.internalPlaces()) {
				placeCells.put(internal, insertPlaceVertex(this.subNetGraph, parent, internal, false, this.subPlaceByCell));
			}
			for (Transition t : step.internalTransitions()) {
				transitionCells.put(t, insertTransitionVertex(this.subNetGraph, parent, t, this.subTransitionByCell));
			}
			for (Transition t : step.internalTransitions()) {
				addTransitionArcs(this.subNetGraph, parent, net, t, placeCells, transitionCells);
			}
		} finally {
			this.subNetGraph.getModel().endUpdate();
		}

		MxGraphSupport.applyHierarchicalLayout(this.subNetGraph, this.subNetComponent, SwingConstants.NORTH, 26, 48, 14);
		MxGraphSupport.fitGraph(this.subNetComponent, 24.0);
	}

	private void renderVertexSubNet(Place vertexPlace) {
		this.subPlaceByCell.clear();
		this.subTransitionByCell.clear();
		this.subStepByMacroCell.clear();

		PetriNet net = this.scenarioPetriNet.getNet();
		Object parent = this.subNetGraph.getDefaultParent();
		Map<Place, Object> placeCells = new LinkedHashMap<>();
		Map<Transition, Object> transitionCells = new LinkedHashMap<>();

		this.subNetGraph.getModel().beginUpdate();
		try {
			this.subNetGraph.removeCells(this.subNetGraph.getChildCells(parent));

			Object centerCell = insertPlaceVertex(this.subNetGraph, parent, vertexPlace, false, this.subPlaceByCell);
			placeCells.put(vertexPlace, centerCell);

			VertexDetectionSubNet det = this.detectionByVertex.get(vertexPlace);
			if (det != null) {
				placeCells.put(
					det.detectedPlace(),
					insertPlaceVertex(this.subNetGraph, parent, det.detectedPlace(), false, this.subPlaceByCell)
				);
				transitionCells.put(
					det.detectionTransition(),
					insertTransitionVertex(this.subNetGraph, parent, det.detectionTransition(), this.subTransitionByCell)
				);
				addTransitionArcs(this.subNetGraph, parent, net, det.detectionTransition(), placeCells, transitionCells);
			}

			for (StepSubNet step : this.stepSubNets) {
				boolean requiresVertex = step.requires().contains(vertexPlace);
				boolean producesVertex = step.produces().contains(vertexPlace);
				if (!requiresVertex && !producesVertex) {
					continue;
				}
				String label = step.name() + "\nw=" + PetriNetDetailsFormatter.formatNumber(step.initialWeight());
				Object macroCell = this.subNetGraph.insertVertex(
					parent, null, label, 0, 0, MACRO_WIDTH, MACRO_HEIGHT, STYLE_STEP_MACRO
				);
				this.subStepByMacroCell.put(macroCell, step);
				if (requiresVertex) {
					this.subNetGraph.insertEdge(parent, null, "", centerCell, macroCell, STYLE_MACRO_EDGE);
				}
				if (producesVertex) {
					this.subNetGraph.insertEdge(parent, null, "", macroCell, centerCell, STYLE_MACRO_EDGE);
				}
			}
		} finally {
			this.subNetGraph.getModel().endUpdate();
		}

		MxGraphSupport.applyHierarchicalLayout(this.subNetGraph, this.subNetComponent, SwingConstants.WEST, 26, 56, 14);
		MxGraphSupport.fitGraph(this.subNetComponent, 24.0);
	}

	// shared cell & arc helpers

	private Object insertPlaceVertex(
		mxGraph targetGraph,
		Object parent,
		Place place,
		boolean showDetectionBadge,
		Map<Object, Place> registry
	) {
		int tokens = this.scenarioPetriNet.getInitialMarking().getTokens(place);
		String baseStyle = resolvePlaceStyle(place);
		String style = tokens > 0 ? baseStyle + ";" + STYLE_KEY_TOKENS + "=" + tokens : baseStyle;
		String label = showDetectionBadge ? place.getName() + "\ndet" : place.getName();
		Object cell = targetGraph.insertVertex(parent, null, label, 0, 0, PLACE_SIZE, PLACE_SIZE, style);
		registry.put(cell, place);
		return cell;
	}

	private String resolvePlaceStyle(Place place) {
		Vertex vertex = this.vertexByPlace.get(place);
		if (vertex != null) {
			return switch (vertex) {
				case Access _ -> STYLE_ACCESS_PLACE;
				case Knowledge _ -> STYLE_KNOWLEDGE_PLACE;
				case Skill _ -> STYLE_SKILL_PLACE;
				case Goal _ -> STYLE_GOAL_PLACE;
				default -> STYLE_PLACE;
			};
		}
		if (this.detectionPlaceSet.contains(place)) {
			return STYLE_DETECTION_PLACE;
		}
		return STYLE_PLACE;
	}

	private Object insertTransitionVertex(
		mxGraph targetGraph,
		Object parent,
		Transition transition,
		Map<Object, Transition> registry
	) {
		String style = PetriNetDetailsFormatter.isImmediate(transition) ? STYLE_IMM_TRANSITION : STYLE_EXP_TRANSITION;
		String label = PetriNetDetailsFormatter.formatTransitionLabel(transition, this.scenarioPetriNet.getInitialMarking());
		Object cell = targetGraph.insertVertex(
			parent, null, label, 0, 0, TRANSITION_WIDTH, TRANSITION_HEIGHT, style
		);
		registry.put(cell, transition);
		return cell;
	}

	private static void addTransitionArcs(
		mxGraph targetGraph,
		Object parent,
		PetriNet net,
		Transition transition,
		Map<Place, Object> placeCells,
		Map<Transition, Object> transitionCells
	) {
		Object tCell = transitionCells.get(transition);
		if (tCell == null) {
			return;
		}
		Map<Place, Postcondition> postByPlace = new LinkedHashMap<>();
		for (Postcondition post : net.getPostconditions(transition)) {
			postByPlace.put(post.getPlace(), post);
		}

		for (Precondition pre : net.getPreconditions(transition)) {
			Place p = pre.getPlace();
			Object pCell = placeCells.get(p);
			Postcondition matchingPost = postByPlace.get(p);
			if (pCell == null) {
				if (matchingPost != null && matchingPost.getMultiplicity() == pre.getMultiplicity()) {
					postByPlace.remove(p);
				}
				continue;
			}
			if (matchingPost != null && matchingPost.getMultiplicity() == pre.getMultiplicity()) {
				String label = pre.getMultiplicity() > 1 ? "read x" + pre.getMultiplicity() : "";
				targetGraph.insertEdge(parent, null, label, pCell, tCell, STYLE_READ_EDGE);
				postByPlace.remove(p);
			} else {
				String label = pre.getMultiplicity() > 1 ? String.valueOf(pre.getMultiplicity()) : "";
				targetGraph.insertEdge(parent, null, label, pCell, tCell, STYLE_NORMAL_EDGE);
			}
		}

		for (Postcondition post : postByPlace.values()) {
			Object pCell = placeCells.get(post.getPlace());
			if (pCell != null) {
				String label = post.getMultiplicity() > 1 ? String.valueOf(post.getMultiplicity()) : "";
				targetGraph.insertEdge(parent, null, label, tCell, pCell, STYLE_NORMAL_EDGE);
			}
		}

		for (InhibitorArc inhibitor : net.getInhibitorArcs(transition)) {
			Object pCell = placeCells.get(inhibitor.getPlace());
			if (pCell != null) {
				String label = inhibitor.getMultiplicity() > 1 ? String.valueOf(inhibitor.getMultiplicity()) : "";
				targetGraph.insertEdge(parent, null, label, pCell, tCell, STYLE_INHIBITOR_EDGE);
			}
		}

		for (Map.Entry<Place, Integer> entry : PetriNetDetailsFormatter.probePostUpdater(net, transition).entrySet()) {
			Object pCell = placeCells.get(entry.getKey());
			if (pCell != null) {
				targetGraph.insertEdge(parent, null, "=" + entry.getValue(), tCell, pCell, STYLE_UPDATER_EDGE);
			}
		}
	}

	// UI layout & controls

	private JPanel createToolbar() {
		JPanel container = UiTheme.createToolbarPanel();

		JPanel scenarioRow = UiTheme.createToolbarRow(8);
		scenarioRow.add(new JLabel("Scenario:"));
		scenarioRow.add(this.scenarioSelector);
		scenarioRow.add(UiTheme.createToolbarSeparator());
		scenarioRow.add(UiTheme.createCompactButton("collapseAllButton", "Collapse All Steps", UiTheme.ButtonVariant.SECONDARY, this::collapseAllSteps));
		scenarioRow.add(UiTheme.createCompactButton("expandAllButton", "Expand All Steps", UiTheme.ButtonVariant.SECONDARY, this::expandAllSteps));
		scenarioRow.add(this.expandStepButton);

		JPanel viewRow = UiTheme.createToolbarRow(8);
		viewRow.add(UiTheme.createCompactButton("horizontalLayoutButton", "Horizontal Layout", UiTheme.ButtonVariant.SECONDARY, () -> setLayoutOrientation(SwingConstants.WEST)));
		viewRow.add(UiTheme.createCompactButton("verticalLayoutButton", "Vertical Layout", UiTheme.ButtonVariant.SECONDARY, () -> setLayoutOrientation(SwingConstants.NORTH)));
		viewRow.add(createCheckBox("showAttackerIdleCheckBox", "Show AttackerIdle", this.showAttackerIdle, arg0 -> setShowAttackerIdle(arg0)));
		viewRow.add(createCheckBox("showVertexDetectionsCheckBox", "Show Vertex Detections", this.showVertexDetections, arg0 -> setShowVertexDetections(arg0)));
		viewRow.add(UiTheme.createCompactButton("resetZoomButton", "Reset Zoom", UiTheme.ButtonVariant.SECONDARY, this::resetZoom));

		JPanel legendRow = UiTheme.createToolbarRow(12);
		legendRow.add(MxGraphSupport.legendItem(
			MxGraphSupport.stepBoxSwatch(COLOR_STEP_FILL, COLOR_STEP_STROKE),
			"Attack Step (click: sub-net, double-click: expand)",
			5
		));
		legendRow.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(COLOR_ACCESS_FILL, COLOR_ACCESS_STROKE), "Access", 5));
		legendRow.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(COLOR_KNOWLEDGE_FILL, COLOR_KNOWLEDGE_STROKE), "Knowledge", 5));
		legendRow.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(COLOR_SKILL_FILL, COLOR_SKILL_STROKE), "Skill", 5));
		legendRow.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(COLOR_GOAL_FILL, COLOR_GOAL_STROKE), "Goal", 5));
		legendRow.add(MxGraphSupport.legendItem(MxGraphSupport.circleSwatch(COLOR_DETECTION_FILL, COLOR_DETECTION_STROKE), "Detection", 5));
		legendRow.add(MxGraphSupport.legendItem(
			MxGraphSupport.circleSwatch(COLOR_INTERNAL_FILL, COLOR_INTERNAL_STROKE, false, false, true),
			"Initial Marking (Token)",
			5
		));

		container.add(scenarioRow);
		container.add(viewRow);
		container.add(legendRow);
		return container;
	}

	private static JCheckBox createCheckBox(String name, String text, boolean initial, Consumer<Boolean> onToggle) {
		JCheckBox box = new JCheckBox(text, initial);
		box.setName(name);
		UiTheme.styleCheckBox(box);
		box.addActionListener(_ -> onToggle.accept(Boolean.valueOf(box.isSelected())));
		return box;
	}

	private JSplitPane createMainSplitPane() {
		JPanel mainCard = UiTheme.createCard("Main Petri Net", this.mainComponent);
		JPanel sidebar = createSidebar();
		JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainCard, sidebar);
		splitPane.setResizeWeight(1.0);
		UiTheme.styleSplitPane(splitPane);
		return splitPane;
	}

	private JPanel createSidebar() {
		JPanel sidebar = new JPanel(new BorderLayout());
		sidebar.setOpaque(false);
		sidebar.setPreferredSize(new Dimension(470, 720));

		JButton fitSubNetBtn = UiTheme.createCompactButton("fitSubNetButton", "Fit", UiTheme.ButtonVariant.SECONDARY, () -> MxGraphSupport.fitGraph(this.subNetComponent, 24.0));
		JPanel subNetCard = UiTheme.createCard(this.subNetTitleLabel, fitSubNetBtn, this.subNetComponent);
		subNetCard.setPreferredSize(new Dimension(460, 350));

		JPanel detailsAndOutline = createDetailsAndOutlinePanel();
		JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, subNetCard, detailsAndOutline);
		verticalSplit.setResizeWeight(0.55);
		UiTheme.styleSplitPane(verticalSplit);

		sidebar.add(verticalSplit, BorderLayout.CENTER);
		return sidebar;
	}

	private JPanel createDetailsAndOutlinePanel() {
		JPanel detailsCard = UiTheme.createCard(
			"Selected Element",
			UiTheme.styleScrollPane(new JScrollPane(this.detailsArea))
		);

		mxGraphOutline outline = new mxGraphOutline(this.mainComponent);
		outline.setPreferredSize(new Dimension(450, 130));
		outline.setBorder(BorderFactory.createEmptyBorder());
		outline.setBackground(UiTheme.BG_SURFACE);

		JPanel bottomButtons = new JPanel(new GridLayout(1, 3, 6, 0));
		bottomButtons.setBackground(UiTheme.BG_HEADER);
		bottomButtons.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_GRID),
			BorderFactory.createEmptyBorder(6, 6, 6, 6)
		));
		bottomButtons.add(UiTheme.createCompactButton("zoomInButton", "Zoom In", UiTheme.ButtonVariant.SECONDARY, this.mainComponent::zoomIn));
		bottomButtons.add(UiTheme.createCompactButton("zoomOutButton", "Zoom Out", UiTheme.ButtonVariant.SECONDARY, this.mainComponent::zoomOut));
		bottomButtons.add(UiTheme.createCompactButton("fitMainGraphButton", "Fit", UiTheme.ButtonVariant.SECONDARY, () -> MxGraphSupport.fitGraph(this.mainComponent, 24.0)));

		JPanel outlineContent = new JPanel(new BorderLayout());
		outlineContent.setBackground(UiTheme.BG_SURFACE);
		outlineContent.add(outline, BorderLayout.CENTER);
		outlineContent.add(bottomButtons, BorderLayout.SOUTH);
		JPanel outlineCard = UiTheme.createCard("Main Graph Overview", outlineContent);

		JPanel panel = new JPanel(new BorderLayout(0, 8));
		panel.setOpaque(false);
		panel.add(detailsCard, BorderLayout.CENTER);
		panel.add(outlineCard, BorderLayout.SOUTH);
		return panel;
	}

	private void toggleSelectedStepExpanded() {
		if (this.selectedStep == null) {
			return;
		}
		toggleStepExpanded(this.selectedStep);
	}

	private void toggleStepExpanded(StepSubNet step) {
		if (!this.expandedSteps.add(step)) {
			this.expandedSteps.remove(step);
		}
		rebuildMainGraph();
		selectStep(step);
	}

	// mouse interaction

	private void installMainMouseListener() {
		this.mainComponent.getGraphControl().addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				Object cell = PetriNetViewer.this.mainComponent.getCellAt(e.getX(), e.getY());
				if (cell == null) {
					PetriNetViewer.this.selectedStep = null;
					PetriNetViewer.this.expandStepButton.setEnabled(false);
					showOverviewDetails();
					return;
				}
				StepSubNet macroStep = PetriNetViewer.this.mainStepByMacroCell.get(cell);
				if (macroStep != null) {
					if (e.getClickCount() >= 2) {
						toggleStepExpanded(macroStep);
					} else {
						selectStep(macroStep);
					}
					return;
				}
				Place place = PetriNetViewer.this.mainPlaceByCell.get(cell);
				if (place != null) {
					handleMainPlaceClick(place, e.getClickCount());
					return;
				}
				Transition transition = PetriNetViewer.this.mainTransitionByCell.get(cell);
				if (transition != null) {
					handleMainTransitionClick(transition, e.getClickCount());
					return;
				}
				describeEdgeCell(cell);
			}
		});
	}

	private void handleMainPlaceClick(Place place, int clickCount) {
		StepSubNet owningStep = this.stepByInternalPlace.get(place);
		if (owningStep != null) {
			if (clickCount >= 2) {
				toggleStepExpanded(owningStep);
				return;
			}
			this.selectedStep = owningStep;
			this.expandStepButton.setEnabled(true);
			this.subNetTitleLabel.setText("Step Sub-Net: " + owningStep.name());
			renderStepSubNet(owningStep);
			showPlaceDetails(place);
			return;
		}
		if (this.vertexPlaceSet.contains(place)) {
			selectVertex(place);
			return;
		}
		this.selectedStep = null;
		this.expandStepButton.setEnabled(false);
		showPlaceDetails(place);
	}

	private void handleMainTransitionClick(Transition transition, int clickCount) {
		StepSubNet owningStep = this.stepByInternalTransition.get(transition);
		if (owningStep != null) {
			if (clickCount >= 2) {
				toggleStepExpanded(owningStep);
				return;
			}
			this.selectedStep = owningStep;
			this.expandStepButton.setEnabled(true);
			this.subNetTitleLabel.setText("Step Sub-Net: " + owningStep.name());
			renderStepSubNet(owningStep);
		} else {
			this.selectedStep = null;
			this.expandStepButton.setEnabled(false);
		}
		showTransitionDetails(transition);
	}

	private void installSubNetMouseListener() {
		this.subNetComponent.getGraphControl().addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				Object cell = PetriNetViewer.this.subNetComponent.getCellAt(e.getX(), e.getY());
				if (cell == null) {
					return;
				}
				StepSubNet macroStep = PetriNetViewer.this.subStepByMacroCell.get(cell);
				if (macroStep != null) {
					selectStep(macroStep);
					return;
				}
				Place place = PetriNetViewer.this.subPlaceByCell.get(cell);
				if (place != null) {
					showPlaceDetails(place);
					return;
				}
				Transition transition = PetriNetViewer.this.subTransitionByCell.get(cell);
				if (transition != null) {
					showTransitionDetails(transition);
					return;
				}
				describeEdgeCell(cell);
			}
		});
	}

	private void describeEdgeCell(Object cell) {
		if (cell instanceof mxCell mx && mx.isEdge()) {
			Object sourceValue = mx.getSource() != null ? mx.getSource().getValue() : "?";
			Object targetValue = mx.getTarget() != null ? mx.getTarget().getValue() : "?";
			Object edgeValue = mx.getValue();
			this.detailsArea.setText("Edge: " + sourceValue + " -> " + targetValue
				+ (edgeValue != null && !edgeValue.toString().isEmpty()
					? "\nLabel: " + edgeValue
					: ""));
			this.detailsArea.setCaretPosition(0);
		}
	}

	// details formatting

	private void showOverviewDetails() {
		this.detailsArea.setText(PetriNetDetailsFormatter.formatOverview(
			this.scenarioPetriNet, this.stepSubNets.size(), this.expandedSteps.size(), this.vertexPlaceSet.size()
		));
		this.detailsArea.setCaretPosition(0);
	}

	private void showStepDetails(StepSubNet step) {
		this.detailsArea.setText(PetriNetDetailsFormatter.formatStep(this.scenarioPetriNet, step));
		this.detailsArea.setCaretPosition(0);
	}

	private void showPlaceDetails(Place place) {
		this.detailsArea.setText(PetriNetDetailsFormatter.formatPlace(
			this.scenarioPetriNet, place, this.vertexByPlace, this.vertexPlaceSet, this.detectionPlaceSet, this.stepByInternalPlace
		));
		this.detailsArea.setCaretPosition(0);
	}

	private void showTransitionDetails(Transition transition) {
		this.detailsArea.setText(PetriNetDetailsFormatter.formatTransition(this.scenarioPetriNet, transition));
		this.detailsArea.setCaretPosition(0);
	}

	private void updateStatusBar() {
		PetriNet net = this.scenarioPetriNet.getNet();
		String layoutLabel = this.currentOrientation == SwingConstants.WEST
			? "Horizontal (Left -> Right)"
			: "Vertical (Top -> Bottom)";
		this.statusBar.setText(
			"Layout: " + layoutLabel
				+ "  |  Macro view: " + this.vertexPlaceSet.size() + " vertices, "
				+ (this.stepSubNets.size() - this.expandedSteps.size()) + " collapsed / "
				+ this.expandedSteps.size() + " expanded steps"
				+ "  |  Full net: " + net.getPlaces().size() + " places, "
				+ net.getTransitions().size() + " transitions"
		);
	}

	private static Map<Place, Vertex> mapVertexByPlace(AttackScenarioPetriNet scenarioPetriNet) {
		Map<Place, Vertex> mapping = new LinkedHashMap<>();
		for (Vertex vertex : scenarioPetriNet.getScenario().getGraph().getVertices()) {
			scenarioPetriNet.getVertexPlace(vertex.getUuid()).ifPresent(place -> mapping.put(place, vertex));
		}
		return mapping;
	}

	@SuppressWarnings("null")
	private static List<Place> sortedPlaces(Collection<Place> input) {
		List<Place> places = new ArrayList<>(input);
		places.sort(Comparator.comparing(Place::getName));
		return places;
	}

	private record PetriNetOption(AttackScenarioPetriNet petriNet) {
		@Override
		public String toString() {
			return this.petriNet.getScenario().getName()
				+ " [" + this.petriNet.getScenario().getStrategy().getClass().getSimpleName() + "]";
		}
	}
}
