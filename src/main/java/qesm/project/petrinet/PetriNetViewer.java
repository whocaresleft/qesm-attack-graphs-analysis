package qesm.project.petrinet;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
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
import javax.swing.Icon;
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

import org.oristool.models.pn.PostUpdater;
import org.oristool.models.pn.Priority;
import org.oristool.models.stpn.trees.StochasticTransitionFeature;
import org.oristool.petrinet.EnablingFunction;
import org.oristool.petrinet.InhibitorArc;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.PetriNet;
import org.oristool.petrinet.Place;
import org.oristool.petrinet.Postcondition;
import org.oristool.petrinet.Precondition;
import org.oristool.petrinet.Transition;
import org.oristool.petrinet.TransitionFeature;

import com.mxgraph.canvas.mxGraphics2DCanvas;
import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.model.mxCell;
import com.mxgraph.shape.mxEllipseShape;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.swing.mxGraphOutline;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.util.mxUtils;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxStylesheet;

import qesm.project.common.UiTheme;
import qesm.project.graph.vertex.Access;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Knowledge;
import qesm.project.graph.vertex.Skill;
import qesm.project.graph.vertex.Vertex;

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

	static final String SHAPE_PETRI_PLACE = "petriPlace";
	static final String STYLE_KEY_TOKENS = "tokens";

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

	static {
		mxGraphics2DCanvas.putShape(SHAPE_PETRI_PLACE, new PetriPlaceShape());
	}

	private final List<AttackScenarioPetriNet> availablePetriNets;
	private AttackScenarioPetriNet scenarioPetriNet;
	private final Set<Place> vertexPlaceSet = new LinkedHashSet<>();
	private final Map<Place, Vertex> vertexByPlace = new LinkedHashMap<>();
	private final Set<Place> detectionPlaceSet = new LinkedHashSet<>();
	private final Set<String> goalPlaceNames = new LinkedHashSet<>();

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

		this.mainGraph = createReadOnlyGraph();
		this.subNetGraph = createReadOnlyGraph();
		registerStyles(this.mainGraph.getStylesheet());
		registerStyles(this.subNetGraph.getStylesheet());

		this.mainComponent = createGraphComponent(this.mainGraph);
		this.mainComponent.setName("mainGraphComponent");
		this.subNetComponent = createGraphComponent(this.subNetGraph);
		this.subNetComponent.setName("subNetGraphComponent");
		this.subNetTitleLabel.setName("subNetTitleLabel");
		this.detailsArea = createDetailsArea();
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
		this.goalPlaceNames.clear();
		this.goalPlaceNames.addAll(extractGoalPlaceNames(nextNet.getGoalCondition(), this.vertexPlaceSet));

		this.stepSubNets.clear();
		this.detectionByVertex.clear();
		this.stepByInternalPlace.clear();
		this.stepByInternalTransition.clear();
		this.expandedSteps.clear();
		this.selectedStep = null;

		extractTopology();
		rebuildMainGraph();
		clearSubNetGraph();
		selectInitialStepOrOverview();

		if (SwingUtilities.getWindowAncestor(this) instanceof JFrame frame) {
			frame.setTitle(frameTitleFor(nextNet));
		}
		EventQueue.invokeLater(this::resetZoom);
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
		fitGraph(mainComponent);
		fitGraph(subNetComponent);
	}

	private void expandAllSteps() {
		expandedSteps.addAll(stepSubNets);
		rebuildMainGraph();
	}

	private void collapseAllSteps() {
		expandedSteps.clear();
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
		currentOrientation = orientation;
		applyLayout(mainGraph, mainComponent, currentOrientation, 34, 72);
		fitGraph(mainComponent);
		updateStatusBar();
	}

	// ---------------------------------------------------------------- topology extraction

	private void extractTopology() {
		PetriNet net = scenarioPetriNet.getNet();
		Place attackerIdle = scenarioPetriNet.getAttackerIdle();
		Set<Transition> startTransitions = new LinkedHashSet<>();

		for (Transition transition : sortedTransitions(net)) {
			if (net.getPrecondition(attackerIdle, transition) != null) {
				startTransitions.add(transition);
				StepSubNet step = extractStepSubNet(net, attackerIdle, transition);
				stepSubNets.add(step);
				for (Place p : step.internalPlaces()) {
					stepByInternalPlace.put(p, step);
				}
				for (Transition t : step.internalTransitions()) {
					stepByInternalTransition.put(t, step);
				}
			}
		}

		for (Place vertexPlace : sortedPlaces(vertexPlaceSet)) {
			for (Transition transition : sortedTransitions(net)) {
				if (startTransitions.contains(transition) || net.getPrecondition(vertexPlace, transition) == null) {
					continue;
				}
				Place detectedPlace = findPostPlaceNotIn(net, transition, vertexPlaceSet);
				if (detectedPlace != null && detectionPlaceSet.contains(detectedPlace)) {
					detectionByVertex.put(vertexPlace, new VertexDetectionSubNet(vertexPlace, transition, detectedPlace));
					break;
				}
			}
		}
	}

	private StepSubNet extractStepSubNet(PetriNet net, Place attackerIdle, Transition start) {
		String rawName = start.getName();
		String stepName = rawName.endsWith("_start")
			? rawName.substring(0, rawName.length() - "_start".length())
			: rawName;

		Set<Place> requiresSet = new LinkedHashSet<>();
		for (Precondition pre : net.getPreconditions(start)) {
			if (!pre.getPlace().equals(attackerIdle)) {
				requiresSet.add(pre.getPlace());
			}
		}
		List<Place> requires = sortedPlaces(requiresSet);

		Place ongoing = findPostPlaceNotIn(net, start, requiresSet);
		Transition execution = null;
		Transition detection = null;
		Place ended = null;
		Place detectedPlace = null;

		if (ongoing != null) {
			for (Transition consumer : sortedTransitions(net)) {
				if (net.getPrecondition(ongoing, consumer) == null) {
					continue;
				}
				if (net.getPostcondition(consumer, attackerIdle) != null) {
					detection = consumer;
					for (Place p : probePostUpdater(net, consumer).keySet()) {
						if (detectionPlaceSet.contains(p)) {
							detectedPlace = p;
						}
					}
				} else {
					execution = consumer;
					ended = findPostPlaceNotIn(net, consumer, Set.of(attackerIdle));
				}
			}
		}

		List<Transition> outcomes = new ArrayList<>();
		Set<Place> producesSet = new LinkedHashSet<>();
		Place detectedAtFailurePlace = null;
		if (ended != null) {
			for (Transition outcome : sortedTransitions(net)) {
				if (net.getPrecondition(ended, outcome) == null) {
					continue;
				}
				outcomes.add(outcome);
				for (Place target : probePostUpdater(net, outcome).keySet()) {
					if (vertexPlaceSet.contains(target)) {
						producesSet.add(target);
					} else if (detectionPlaceSet.contains(target)) {
						detectedAtFailurePlace = target;
					}
				}
			}
		}

		List<Place> internalPlaces = new ArrayList<>();
		if (ongoing != null) {
			internalPlaces.add(ongoing);
		}
		if (ended != null) {
			internalPlaces.add(ended);
		}
		if (detectedPlace != null) {
			internalPlaces.add(detectedPlace);
		}
		if (detectedAtFailurePlace != null) {
			internalPlaces.add(detectedAtFailurePlace);
		}

		List<Transition> internalTransitions = new ArrayList<>();
		internalTransitions.add(start);
		if (execution != null) {
			internalTransitions.add(execution);
		}
		if (detection != null) {
			internalTransitions.add(detection);
		}
		internalTransitions.addAll(outcomes);

		double weight = initialWeightOf(start, scenarioPetriNet.getInitialMarking());
		return new StepSubNet(
			stepName,
			weight,
			start,
			execution,
			detection,
			ongoing,
			ended,
			detectedPlace,
			detectedAtFailurePlace,
			requires,
			sortedPlaces(producesSet),
			List.copyOf(outcomes),
			List.copyOf(internalPlaces),
			List.copyOf(internalTransitions)
		);
	}

	private static Place findPostPlaceNotIn(PetriNet net, Transition transition, Set<Place> excluded) {
		for (Postcondition post : net.getPostconditions(transition)) {
			Place candidate = post.getPlace();
			if (!excluded.contains(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- styles & graph setup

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

	// ---------------------------------------------------------------- main graph rendering

	private void rebuildMainGraph() {
		mainPlaceByCell.clear();
		mainTransitionByCell.clear();
		mainStepByMacroCell.clear();

		PetriNet net = scenarioPetriNet.getNet();
		Object parent = mainGraph.getDefaultParent();
		Map<Place, Object> placeCells = new LinkedHashMap<>();
		Map<Transition, Object> transitionCells = new LinkedHashMap<>();

		mainGraph.getModel().beginUpdate();
		try {
			mainGraph.removeCells(mainGraph.getChildCells(parent));

			for (Place vPlace : sortedPlaces(vertexPlaceSet)) {
				boolean showDetBadge = !showVertexDetections && detectionByVertex.containsKey(vPlace);
				Object cell = insertPlaceVertex(mainGraph, parent, vPlace, showDetBadge, mainPlaceByCell);
				placeCells.put(vPlace, cell);
			}

			if (showAttackerIdle) {
				Place idle = scenarioPetriNet.getAttackerIdle();
				placeCells.put(idle, insertPlaceVertex(mainGraph, parent, idle, false, mainPlaceByCell));
			}

			if (showVertexDetections) {
				addVertexDetectionsToMain(parent, net, placeCells, transitionCells);
			}

			for (StepSubNet step : stepSubNets) {
				if (expandedSteps.contains(step)) {
					addExpandedStepToMain(parent, net, step, placeCells, transitionCells);
				} else {
					addCollapsedStepToMain(parent, step, placeCells);
				}
			}
		} finally {
			mainGraph.getModel().endUpdate();
		}

		applyLayout(mainGraph, mainComponent, currentOrientation, 34, 72);
		fitGraph(mainComponent);
		updateStatusBar();
	}

	private void addVertexDetectionsToMain(
		Object parent,
		PetriNet net,
		Map<Place, Object> placeCells,
		Map<Transition, Object> transitionCells
	) {
		for (VertexDetectionSubNet det : detectionByVertex.values()) {
			Object detPlaceCell = insertPlaceVertex(
				mainGraph, parent, det.detectedPlace(), false, mainPlaceByCell
			);
			placeCells.put(det.detectedPlace(), detPlaceCell);
			Object detTransCell = insertTransitionVertex(
				mainGraph, parent, det.detectionTransition(), mainTransitionByCell
			);
			transitionCells.put(det.detectionTransition(), detTransCell);
			addTransitionArcs(mainGraph, parent, net, det.detectionTransition(), placeCells, transitionCells);
		}
	}

	private void addCollapsedStepToMain(Object parent, StepSubNet step, Map<Place, Object> placeCells) {
		String label = step.name() + "\nw=" + formatNumber(step.initialWeight()) + "  [+]";
		Object macroCell = mainGraph.insertVertex(parent, null, label, 0, 0, MACRO_WIDTH, MACRO_HEIGHT, STYLE_STEP_MACRO);
		mainStepByMacroCell.put(macroCell, step);

		if (showAttackerIdle) {
			Object idleCell = placeCells.get(scenarioPetriNet.getAttackerIdle());
			if (idleCell != null) {
				mainGraph.insertEdge(parent, null, "", idleCell, macroCell, STYLE_MACRO_EDGE);
			}
		}
		for (Place req : step.requires()) {
			Object reqCell = placeCells.get(req);
			if (reqCell != null) {
				mainGraph.insertEdge(parent, null, "", reqCell, macroCell, STYLE_MACRO_EDGE);
			}
		}
		for (Place prod : step.produces()) {
			Object prodCell = placeCells.get(prod);
			if (prodCell != null) {
				mainGraph.insertEdge(parent, null, "", macroCell, prodCell, STYLE_MACRO_EDGE);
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
			Object cell = insertPlaceVertex(mainGraph, parent, internalPlace, false, mainPlaceByCell);
			placeCells.put(internalPlace, cell);
		}
		for (Transition internalTransition : step.internalTransitions()) {
			Object cell = insertTransitionVertex(mainGraph, parent, internalTransition, mainTransitionByCell);
			transitionCells.put(internalTransition, cell);
		}
		for (Transition internalTransition : step.internalTransitions()) {
			addTransitionArcs(mainGraph, parent, net, internalTransition, placeCells, transitionCells);
		}
	}

	// ---------------------------------------------------------------- sub-network sidebar rendering

	private void selectInitialStepOrOverview() {
		StepSubNet initialStep = findFirstEnabledStep();
		if (initialStep != null) {
			selectStep(initialStep);
		} else {
			expandStepButton.setEnabled(false);
			showOverviewDetails();
		}
	}

	private void clearSubNetGraph() {
		subPlaceByCell.clear();
		subTransitionByCell.clear();
		subStepByMacroCell.clear();
		subNetTitleLabel.setText("Sub-Network");
		Object parent = subNetGraph.getDefaultParent();
		subNetGraph.getModel().beginUpdate();
		try {
			subNetGraph.removeCells(subNetGraph.getChildCells(parent));
		} finally {
			subNetGraph.getModel().endUpdate();
		}
	}

	private StepSubNet findFirstEnabledStep() {
		PetriNet net = scenarioPetriNet.getNet();
		Marking initial = scenarioPetriNet.getInitialMarking();
		for (StepSubNet step : stepSubNets) {
			if (net.isEnabled(step.start(), initial)) {
				return step;
			}
		}
		return stepSubNets.isEmpty() ? null : stepSubNets.get(0);
	}

	private void selectStep(StepSubNet step) {
		selectedStep = step;
		expandStepButton.setEnabled(true);
		subNetTitleLabel.setText("Step Sub-Net: " + step.name() + "  (" + step.internalPlaces().size()
			+ " internal places, " + step.internalTransitions().size() + " transitions)");
		renderStepSubNet(step);
		showStepDetails(step);
	}

	private void selectVertex(Place vertexPlace) {
		selectedStep = null;
		expandStepButton.setEnabled(false);
		subNetTitleLabel.setText("Vertex Context: " + vertexPlace.getName());
		renderVertexSubNet(vertexPlace);
		showPlaceDetails(vertexPlace);
	}

	private void renderStepSubNet(StepSubNet step) {
		subPlaceByCell.clear();
		subTransitionByCell.clear();
		subStepByMacroCell.clear();

		PetriNet net = scenarioPetriNet.getNet();
		Object parent = subNetGraph.getDefaultParent();
		Map<Place, Object> placeCells = new LinkedHashMap<>();
		Map<Transition, Object> transitionCells = new LinkedHashMap<>();

		subNetGraph.getModel().beginUpdate();
		try {
			subNetGraph.removeCells(subNetGraph.getChildCells(parent));

			Place idle = scenarioPetriNet.getAttackerIdle();
			placeCells.put(idle, insertPlaceVertex(subNetGraph, parent, idle, false, subPlaceByCell));

			for (Place req : step.requires()) {
				placeCells.putIfAbsent(req, insertPlaceVertex(subNetGraph, parent, req, false, subPlaceByCell));
			}
			for (Place prod : step.produces()) {
				placeCells.putIfAbsent(prod, insertPlaceVertex(subNetGraph, parent, prod, false, subPlaceByCell));
			}
			for (Place internal : step.internalPlaces()) {
				placeCells.put(internal, insertPlaceVertex(subNetGraph, parent, internal, false, subPlaceByCell));
			}
			for (Transition t : step.internalTransitions()) {
				transitionCells.put(t, insertTransitionVertex(subNetGraph, parent, t, subTransitionByCell));
			}
			for (Transition t : step.internalTransitions()) {
				addTransitionArcs(subNetGraph, parent, net, t, placeCells, transitionCells);
			}
		} finally {
			subNetGraph.getModel().endUpdate();
		}

		applyLayout(subNetGraph, subNetComponent, SwingConstants.NORTH, 26, 48);
		fitGraph(subNetComponent);
	}

	private void renderVertexSubNet(Place vertexPlace) {
		subPlaceByCell.clear();
		subTransitionByCell.clear();
		subStepByMacroCell.clear();

		PetriNet net = scenarioPetriNet.getNet();
		Object parent = subNetGraph.getDefaultParent();
		Map<Place, Object> placeCells = new LinkedHashMap<>();
		Map<Transition, Object> transitionCells = new LinkedHashMap<>();

		subNetGraph.getModel().beginUpdate();
		try {
			subNetGraph.removeCells(subNetGraph.getChildCells(parent));

			Object centerCell = insertPlaceVertex(subNetGraph, parent, vertexPlace, false, subPlaceByCell);
			placeCells.put(vertexPlace, centerCell);

			VertexDetectionSubNet det = detectionByVertex.get(vertexPlace);
			if (det != null) {
				placeCells.put(
					det.detectedPlace(),
					insertPlaceVertex(subNetGraph, parent, det.detectedPlace(), false, subPlaceByCell)
				);
				transitionCells.put(
					det.detectionTransition(),
					insertTransitionVertex(subNetGraph, parent, det.detectionTransition(), subTransitionByCell)
				);
				addTransitionArcs(subNetGraph, parent, net, det.detectionTransition(), placeCells, transitionCells);
			}

			for (StepSubNet step : stepSubNets) {
				boolean requiresVertex = step.requires().contains(vertexPlace);
				boolean producesVertex = step.produces().contains(vertexPlace);
				if (!requiresVertex && !producesVertex) {
					continue;
				}
				String label = step.name() + "\nw=" + formatNumber(step.initialWeight());
				Object macroCell = subNetGraph.insertVertex(
					parent, null, label, 0, 0, MACRO_WIDTH, MACRO_HEIGHT, STYLE_STEP_MACRO
				);
				subStepByMacroCell.put(macroCell, step);
				if (requiresVertex) {
					subNetGraph.insertEdge(parent, null, "", centerCell, macroCell, STYLE_MACRO_EDGE);
				}
				if (producesVertex) {
					subNetGraph.insertEdge(parent, null, "", macroCell, centerCell, STYLE_MACRO_EDGE);
				}
			}
		} finally {
			subNetGraph.getModel().endUpdate();
		}

		applyLayout(subNetGraph, subNetComponent, SwingConstants.WEST, 26, 56);
		fitGraph(subNetComponent);
	}

	// ---------------------------------------------------------------- shared cell & arc helpers

	private Object insertPlaceVertex(
		mxGraph targetGraph,
		Object parent,
		Place place,
		boolean showDetectionBadge,
		Map<Object, Place> registry
	) {
		int tokens = scenarioPetriNet.getInitialMarking().getTokens(place);
		String baseStyle = resolvePlaceStyle(place);
		String style = tokens > 0 ? baseStyle + ";" + STYLE_KEY_TOKENS + "=" + tokens : baseStyle;
		String label = formatPlaceLabel(place.getName(), showDetectionBadge);
		Object cell = targetGraph.insertVertex(parent, null, label, 0, 0, PLACE_SIZE, PLACE_SIZE, style);
		registry.put(cell, place);
		return cell;
	}

	private String resolvePlaceStyle(Place place) {
		Vertex vertex = vertexByPlace.get(place);
		if (vertex != null) {
			return switch (vertex) {
				case Access _ -> STYLE_ACCESS_PLACE;
				case Knowledge _ -> STYLE_KNOWLEDGE_PLACE;
				case Skill _ -> STYLE_SKILL_PLACE;
				case Goal _ -> STYLE_GOAL_PLACE;
				default -> STYLE_PLACE;
			};
		}
		if (detectionPlaceSet.contains(place)) {
			return STYLE_DETECTION_PLACE;
		}
		if (goalPlaceNames.contains(place.getName())) {
			return STYLE_GOAL_PLACE;
		}
		return STYLE_PLACE;
	}

	private static String formatPlaceLabel(String name, boolean showDetectionBadge) {
		return showDetectionBadge ? name + "\ndet" : name;
	}

	private Object insertTransitionVertex(
		mxGraph targetGraph,
		Object parent,
		Transition transition,
		Map<Object, Transition> registry
	) {
		String style = isImmediate(transition) ? STYLE_IMM_TRANSITION : STYLE_EXP_TRANSITION;
		String label = formatTransitionLabel(transition, scenarioPetriNet.getInitialMarking());
		Object cell = targetGraph.insertVertex(
			parent, null, label, 0, 0, TRANSITION_WIDTH, TRANSITION_HEIGHT, style
		);
		registry.put(cell, transition);
		return cell;
	}

	private static String formatTransitionLabel(Transition transition, Marking marking) {
		StochasticTransitionFeature stf = findStochasticFeature(transition);
		if (stf != null && stf.isIMM()) {
			double weight = stf.weight().evaluate(marking);
			return transition.getName() + "\nw=" + formatNumber(weight);
		}
		return transition.getName();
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

		for (Map.Entry<Place, Integer> entry : probePostUpdater(net, transition).entrySet()) {
			Object pCell = placeCells.get(entry.getKey());
			if (pCell != null) {
				targetGraph.insertEdge(parent, null, "=" + entry.getValue(), tCell, pCell, STYLE_UPDATER_EDGE);
			}
		}
	}

	private static Map<Place, Integer> probePostUpdater(PetriNet net, Transition transition) {
		Map<Place, Integer> updates = new LinkedHashMap<>();
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof PostUpdater updater) {
				Marking probe = new Marking();
				updater.update(probe, net, transition);
				for (String targetName : probe.getNonEmptyPlacesNames()) {
					Place targetPlace = net.getPlace(targetName);
					if (targetPlace != null) {
						updates.put(targetPlace, Integer.valueOf(probe.getTokens(targetPlace)));
					}
				}
			}
		}
		return updates;
	}

	// ---------------------------------------------------------------- UI layout & controls

	private JPanel createToolbar() {
		JPanel container = UiTheme.createToolbarPanel();

		JPanel scenarioRow = UiTheme.createToolbarRow(8);
		scenarioRow.add(new JLabel("Scenario:"));
		scenarioRow.add(scenarioSelector);
		scenarioRow.add(UiTheme.createToolbarSeparator());
		scenarioRow.add(UiTheme.createCompactButton("collapseAllButton", "Collapse All Steps", UiTheme.ButtonVariant.SECONDARY, this::collapseAllSteps));
		scenarioRow.add(UiTheme.createCompactButton("expandAllButton", "Expand All Steps", UiTheme.ButtonVariant.SECONDARY, this::expandAllSteps));
		scenarioRow.add(expandStepButton);

		JPanel viewRow = UiTheme.createToolbarRow(8);
		viewRow.add(UiTheme.createCompactButton("horizontalLayoutButton", "Horizontal Layout", UiTheme.ButtonVariant.SECONDARY, () -> setLayoutOrientation(SwingConstants.WEST)));
		viewRow.add(UiTheme.createCompactButton("verticalLayoutButton", "Vertical Layout", UiTheme.ButtonVariant.SECONDARY, () -> setLayoutOrientation(SwingConstants.NORTH)));
		viewRow.add(createCheckBox("showAttackerIdleCheckBox", "Show AttackerIdle", showAttackerIdle, selected -> setShowAttackerIdle(selected)));
		viewRow.add(createCheckBox("showVertexDetectionsCheckBox", "Show Vertex Detections", showVertexDetections, selected -> setShowVertexDetections(selected)));
		viewRow.add(UiTheme.createCompactButton("resetZoomButton", "Reset Zoom", UiTheme.ButtonVariant.SECONDARY, this::resetZoom));

		JPanel legendRow = UiTheme.createToolbarRow(12);
		legendRow.add(legendItem(
			LegendSwatchIcon.stepBox(COLOR_STEP_FILL, COLOR_STEP_STROKE),
			"Attack Step (click: sub-net, double-click: expand)"
		));
		legendRow.add(legendItem(
			LegendSwatchIcon.circle(COLOR_ACCESS_FILL, COLOR_ACCESS_STROKE),
			"Access"
		));
		legendRow.add(legendItem(
			LegendSwatchIcon.circle(COLOR_KNOWLEDGE_FILL, COLOR_KNOWLEDGE_STROKE),
			"Knowledge"
		));
		legendRow.add(legendItem(
			LegendSwatchIcon.circle(COLOR_SKILL_FILL, COLOR_SKILL_STROKE),
			"Skill"
		));
		legendRow.add(legendItem(
			LegendSwatchIcon.circle(COLOR_GOAL_FILL, COLOR_GOAL_STROKE),
			"Goal"
		));
		legendRow.add(legendItem(
			LegendSwatchIcon.circle(COLOR_DETECTION_FILL, COLOR_DETECTION_STROKE),
			"Detection"
		));
		legendRow.add(legendItem(
			LegendSwatchIcon.tokenCircle(COLOR_INTERNAL_FILL, COLOR_INTERNAL_STROKE),
			"Initial Marking (Token)"
		));

		container.add(scenarioRow);
		container.add(viewRow);
		container.add(legendRow);
		return container;
	}

	private static JLabel legendItem(Icon icon, String text) {
		JLabel label = new JLabel(text, icon, SwingConstants.LEFT);
		label.setForeground(UiTheme.TEXT_SECONDARY);
		label.setIconTextGap(5);
		return label;
	}

	private static JCheckBox createCheckBox(String name, String text, boolean initial, Consumer<Boolean> onToggle) {
		JCheckBox box = new JCheckBox(text, initial);
		box.setName(name);
		UiTheme.styleCheckBox(box);
		box.addActionListener(_ -> onToggle.accept(Boolean.valueOf(box.isSelected())));
		return box;
	}

	private JSplitPane createMainSplitPane() {
		JPanel mainCard = UiTheme.createCard("Main Petri Net", mainComponent);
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

		JButton fitSubNetBtn = UiTheme.createCompactButton("fitSubNetButton", "Fit", UiTheme.ButtonVariant.SECONDARY, () -> fitGraph(subNetComponent));
		JPanel subNetCard = UiTheme.createCard(subNetTitleLabel, fitSubNetBtn, subNetComponent);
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
			UiTheme.styleScrollPane(new JScrollPane(detailsArea))
		);

		mxGraphOutline outline = new mxGraphOutline(mainComponent);
		outline.setPreferredSize(new Dimension(450, 130));
		outline.setBorder(BorderFactory.createEmptyBorder());
		outline.setBackground(UiTheme.BG_SURFACE);

		JPanel bottomButtons = new JPanel(new GridLayout(1, 3, 6, 0));
		bottomButtons.setBackground(UiTheme.BG_HEADER);
		bottomButtons.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_GRID),
			BorderFactory.createEmptyBorder(6, 6, 6, 6)
		));
		bottomButtons.add(UiTheme.createCompactButton("zoomInButton", "Zoom In", UiTheme.ButtonVariant.SECONDARY, mainComponent::zoomIn));
		bottomButtons.add(UiTheme.createCompactButton("zoomOutButton", "Zoom Out", UiTheme.ButtonVariant.SECONDARY, mainComponent::zoomOut));
		bottomButtons.add(UiTheme.createCompactButton("fitMainGraphButton", "Fit", UiTheme.ButtonVariant.SECONDARY, () -> fitGraph(mainComponent)));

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

	private static JTextArea createDetailsArea() {
		JTextArea area = new JTextArea();
		area.setEditable(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		UiTheme.styleTextArea(area);
		return area;
	}

	private static void applyLayout(
		mxGraph targetGraph,
		mxGraphComponent component,
		int orientation,
		double intraSpacing,
		double interRankSpacing
	) {
		mxHierarchicalLayout layout = new mxHierarchicalLayout(targetGraph, orientation);
		layout.setIntraCellSpacing(intraSpacing);
		layout.setInterRankCellSpacing(interRankSpacing);
		layout.setParallelEdgeSpacing(14);
		targetGraph.getModel().beginUpdate();
		try {
			layout.execute(targetGraph.getDefaultParent());
		} finally {
			targetGraph.getModel().endUpdate();
		}
		component.refresh();
	}

	private static void fitGraph(mxGraphComponent component) {
		component.zoomActual();
		mxRectangle bounds = component.getGraph().getGraphBounds();
		int viewWidth = component.getViewport().getWidth();
		int viewHeight = component.getViewport().getHeight();
		if (bounds != null && bounds.getWidth() > 0 && bounds.getHeight() > 0 && viewWidth > 40 && viewHeight > 40) {
			double scale = Math.min(
				1.0,
				Math.min((viewWidth - 24.0) / bounds.getWidth(), (viewHeight - 24.0) / bounds.getHeight())
			);
			component.zoomTo(Math.max(0.25, scale), true);
		}
		component.zoomAndCenter();
	}

	private void toggleSelectedStepExpanded() {
		if (selectedStep == null) {
			return;
		}
		toggleStepExpanded(selectedStep);
	}

	private void toggleStepExpanded(StepSubNet step) {
		if (!expandedSteps.add(step)) {
			expandedSteps.remove(step);
		}
		rebuildMainGraph();
		selectStep(step);
	}

	// ---------------------------------------------------------------- mouse interaction

	private void installMainMouseListener() {
		mainComponent.getGraphControl().addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				Object cell = mainComponent.getCellAt(e.getX(), e.getY());
				if (cell == null) {
					selectedStep = null;
					expandStepButton.setEnabled(false);
					showOverviewDetails();
					return;
				}
				StepSubNet macroStep = mainStepByMacroCell.get(cell);
				if (macroStep != null) {
					if (e.getClickCount() >= 2) {
						toggleStepExpanded(macroStep);
					} else {
						selectStep(macroStep);
					}
					return;
				}
				Place place = mainPlaceByCell.get(cell);
				if (place != null) {
					handleMainPlaceClick(place, e.getClickCount());
					return;
				}
				Transition transition = mainTransitionByCell.get(cell);
				if (transition != null) {
					handleMainTransitionClick(transition, e.getClickCount());
					return;
				}
				describeEdgeCell(cell);
			}
		});
	}

	private void handleMainPlaceClick(Place place, int clickCount) {
		StepSubNet owningStep = stepByInternalPlace.get(place);
		if (owningStep != null) {
			if (clickCount >= 2) {
				toggleStepExpanded(owningStep);
				return;
			}
			selectedStep = owningStep;
			expandStepButton.setEnabled(true);
			subNetTitleLabel.setText("Step Sub-Net: " + owningStep.name());
			renderStepSubNet(owningStep);
			showPlaceDetails(place);
			return;
		}
		if (vertexPlaceSet.contains(place)) {
			selectVertex(place);
			return;
		}
		selectedStep = null;
		expandStepButton.setEnabled(false);
		showPlaceDetails(place);
	}

	private void handleMainTransitionClick(Transition transition, int clickCount) {
		StepSubNet owningStep = stepByInternalTransition.get(transition);
		if (owningStep != null) {
			if (clickCount >= 2) {
				toggleStepExpanded(owningStep);
				return;
			}
			selectedStep = owningStep;
			expandStepButton.setEnabled(true);
			subNetTitleLabel.setText("Step Sub-Net: " + owningStep.name());
			renderStepSubNet(owningStep);
		} else {
			selectedStep = null;
			expandStepButton.setEnabled(false);
		}
		showTransitionDetails(transition);
	}

	private void installSubNetMouseListener() {
		subNetComponent.getGraphControl().addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				Object cell = subNetComponent.getCellAt(e.getX(), e.getY());
				if (cell == null) {
					return;
				}
				StepSubNet macroStep = subStepByMacroCell.get(cell);
				if (macroStep != null) {
					selectStep(macroStep);
					return;
				}
				Place place = subPlaceByCell.get(cell);
				if (place != null) {
					showPlaceDetails(place);
					return;
				}
				Transition transition = subTransitionByCell.get(cell);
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
			detailsArea.setText("Edge: " + sourceValue + " -> " + targetValue
				+ (edgeValue != null && !edgeValue.toString().isEmpty()
					? "\nLabel: " + edgeValue
					: ""));
			detailsArea.setCaretPosition(0);
		}
	}

	// ---------------------------------------------------------------- details formatting

	private void showOverviewDetails() {
		PetriNet net = scenarioPetriNet.getNet();
		StringBuilder sb = new StringBuilder();
		sb.append("High-Level Attack Petri Net\n");
		sb.append("Click a Step box to inspect its sub-network on the top right.\n");
		sb.append("Double-click a Step box to expand/collapse it inline.\n\n");
		sb.append("Steps (collapsed sub-nets): ").append(stepSubNets.size())
			.append(" (expanded: ").append(expandedSteps.size()).append(")\n");
		sb.append("Vertex places: ").append(vertexPlaceSet.size()).append('\n');
		sb.append("Full SIRIO net: ").append(net.getPlaces().size()).append(" places, ")
			.append(net.getTransitions().size()).append(" transitions\n\n");
		sb.append("Goal condition: ").append(scenarioPetriNet.getGoalCondition()).append('\n');
		sb.append("Fail condition: ").append(scenarioPetriNet.getFailCondition().orElse("<none>")).append('\n');
		detailsArea.setText(sb.toString());
		detailsArea.setCaretPosition(0);
	}

	private void showStepDetails(StepSubNet step) {
		PetriNet net = scenarioPetriNet.getNet();
		StringBuilder sb = new StringBuilder();
		sb.append("STEP SUB-NET: ").append(step.name()).append('\n');
		sb.append("Start transition: ").append(step.start().getName())
			.append(" (IMM, initial w=").append(formatNumber(step.initialWeight())).append(")\n");

		appendTransitionSummary(sb, step.start());

		sb.append("\nRequires (vertex read arcs):\n");
		if (step.requires().isEmpty()) {
			sb.append("  <none>\n");
		} else {
			for (Place req : step.requires()) {
				sb.append("  - ").append(req.getName()).append('\n');
			}
		}

		if (step.execution() != null) {
			sb.append("\nExecution: ").append(step.execution().getName()).append('\n');
			appendTransitionSummary(sb, step.execution());
		}

		if (step.detection() != null) {
			sb.append("\nStep Detection: ").append(step.detection().getName()).append('\n');
			appendTransitionSummary(sb, step.detection());
			if (step.detectedPlace() != null) {
				sb.append("  Detected place: ").append(step.detectedPlace().getName()).append('\n');
			}
		}

		sb.append("\nOutcomes:\n");
		for (Transition outcome : step.outcomes()) {
			sb.append("  * ").append(outcome.getName())
				.append(" (p=").append(formatNumber(initialWeightOf(outcome, scenarioPetriNet.getInitialMarking()))).append(")\n");
			Map<Place, Integer> updates = probePostUpdater(net, outcome);
			for (Place target : updates.keySet()) {
				sb.append("      sets ").append(target.getName()).append(" = ").append(updates.get(target)).append('\n');
			}
		}

		detailsArea.setText(sb.toString());
		detailsArea.setCaretPosition(0);
	}

	private void showPlaceDetails(Place place) {
		PetriNet net = scenarioPetriNet.getNet();
		int tokens = scenarioPetriNet.getInitialMarking().getTokens(place);
		StringBuilder sb = new StringBuilder();
		sb.append("PLACE: ").append(place.getName()).append('\n');
		sb.append("Role: ").append(describePlaceRole(place)).append('\n');
		sb.append("Initial tokens: ").append(tokens).append('\n');
		List<Transition> transitions = sortedTransitions(net);
		sb.append("\nIncoming postconditions:\n");
		for (Transition t : transitions) {
			Postcondition post = net.getPostcondition(t, place);
			if (post != null) {
				sb.append("  <- ").append(t.getName())
					.append(" (x").append(post.getMultiplicity()).append(")\n");
			}
		}
		sb.append("\nOutgoing preconditions:\n");
		for (Transition t : transitions) {
			Precondition pre = net.getPrecondition(place, t);
			if (pre != null) {
				sb.append("  -> ").append(t.getName())
					.append(" (x").append(pre.getMultiplicity()).append(")\n");
			}
		}
		sb.append("\nInhibitor arcs:\n");
		for (Transition t : transitions) {
			InhibitorArc inh = net.getInhibitorArc(place, t);
			if (inh != null) {
				sb.append("  -o ").append(t.getName())
					.append(" (x").append(inh.getMultiplicity()).append(")\n");
			}
		}
		detailsArea.setText(sb.toString());
		detailsArea.setCaretPosition(0);
	}

	private void showTransitionDetails(Transition transition) {
		PetriNet net = scenarioPetriNet.getNet();
		StringBuilder sb = new StringBuilder();
		sb.append("TRANSITION: ").append(transition.getName()).append('\n');
		appendTransitionSummary(sb, transition);

		sb.append("\nPreconditions:\n");
		for (Precondition pre : net.getPreconditions(transition)) {
			sb.append("  <- ").append(pre.getPlace().getName())
				.append(" (x").append(pre.getMultiplicity()).append(")\n");
		}
		sb.append("\nPostconditions:\n");
		for (Postcondition post : net.getPostconditions(transition)) {
			sb.append("  -> ").append(post.getPlace().getName())
				.append(" (x").append(post.getMultiplicity()).append(")\n");
		}
		sb.append("\nInhibitor arcs:\n");
		for (InhibitorArc inh : net.getInhibitorArcs(transition)) {
			sb.append("  -o ").append(inh.getPlace().getName())
				.append(" (x").append(inh.getMultiplicity()).append(")\n");
		}
		detailsArea.setText(sb.toString());
		detailsArea.setCaretPosition(0);
	}

	private void appendTransitionSummary(StringBuilder sb, Transition transition) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof StochasticTransitionFeature stf) {
				sb.append("  Timing: ").append(stf.isIMM() ? "Immediate (IMM)" : "Exponential / Timed").append('\n');
				if (stf.isIMM()) {
					sb.append("  Weight expr: ").append(stf.weight()).append('\n');
					sb.append("  Initial weight: ")
						.append(formatNumber(stf.weight().evaluate(scenarioPetriNet.getInitialMarking())))
						.append('\n');
				} else {
					sb.append("  Density: ").append(stf.density()).append('\n');
				}
			} else if (feature instanceof Priority priority) {
				sb.append("  Priority: ").append(priority.value()).append('\n');
			} else if (feature instanceof EnablingFunction enabling) {
				sb.append("  Enabling: ").append(enabling.getMarkingCondition()).append('\n');
			} else if (feature instanceof PostUpdater updater) {
				sb.append("  PostUpdater: ").append(updater).append('\n');
			}
		}
	}

	private String describePlaceRole(Place place) {
		if (place.equals(scenarioPetriNet.getAttackerIdle())) {
			return "AttackerIdle control place";
		}
		Vertex vertex = vertexByPlace.get(place);
		if (vertex instanceof Goal || goalPlaceNames.contains(place.getName())) {
			return "Attack graph GOAL vertex place";
		}
		if (detectionPlaceSet.contains(place)) {
			return "Detection flag place";
		}
		if (vertex instanceof Access) {
			return "Attack graph vertex place (Access)";
		}
		if (vertex instanceof Knowledge) {
			return "Attack graph vertex place (Knowledge)";
		}
		if (vertex instanceof Skill) {
			return "Attack graph vertex place (Skill)";
		}
		if (vertexPlaceSet.contains(place)) {
			return "Attack graph vertex place";
		}
		StepSubNet owningStep = stepByInternalPlace.get(place);
		if (owningStep != null) {
			return "Step internal place (" + owningStep.name() + ")";
		}
		return "Auxiliary place";
	}

	private void updateStatusBar() {
		PetriNet net = scenarioPetriNet.getNet();
		String layoutLabel = currentOrientation == SwingConstants.WEST
			? "Horizontal (Left -> Right)"
			: "Vertical (Top -> Bottom)";
		statusBar.setText(
			"Layout: " + layoutLabel
				+ "  |  Macro view: " + vertexPlaceSet.size() + " vertices, "
				+ (stepSubNets.size() - expandedSteps.size()) + " collapsed / "
				+ expandedSteps.size() + " expanded steps"
				+ "  |  Full net: " + net.getPlaces().size() + " places, "
				+ net.getTransitions().size() + " transitions"
		);
	}

	// ---------------------------------------------------------------- small utilities

	private static Map<Place, Vertex> mapVertexByPlace(AttackScenarioPetriNet scenarioPetriNet) {
		Map<Place, Vertex> mapping = new LinkedHashMap<>();
		for (Vertex vertex : scenarioPetriNet.getScenario().getGraph().getVertices()) {
			scenarioPetriNet.getVertexPlace(vertex.getUuid()).ifPresent(place -> mapping.put(place, vertex));
		}
		return mapping;
	}

	private static Set<String> extractGoalPlaceNames(String goalCondition, Set<Place> vertexPlaces) {
		Set<String> tokens = new LinkedHashSet<>(Arrays.asList(goalCondition.split("[|&()>!=\\s]+")));
		Set<String> goals = new LinkedHashSet<>();
		for (Place place : vertexPlaces) {
			if (tokens.contains(place.getName())) {
				goals.add(place.getName());
			}
		}
		return goals;
	}

	private static boolean isImmediate(Transition transition) {
		StochasticTransitionFeature stf = findStochasticFeature(transition);
		return stf != null && stf.isIMM();
	}

	private static double initialWeightOf(Transition transition, Marking marking) {
		StochasticTransitionFeature stf = findStochasticFeature(transition);
		return stf != null && stf.isIMM() ? stf.weight().evaluate(marking) : 1.0;
	}

	private static StochasticTransitionFeature findStochasticFeature(Transition transition) {
		for (TransitionFeature feature : transition.getFeatures()) {
			if (feature instanceof StochasticTransitionFeature stf) {
				return stf;
			}
		}
		return null;
	}

	private static List<Place> sortedPlaces(Collection<Place> input) {
		List<Place> places = new ArrayList<>(input);
		places.sort(Comparator.comparing(p -> p.getName()));
		return places;
	}

	private static List<Transition> sortedTransitions(PetriNet net) {
		List<Transition> transitions = new ArrayList<>(net.getTransitions());
		transitions.sort(Comparator.comparing(t -> t.getName()));
		return transitions;
	}

	private static String formatNumber(double value) {
		if (Math.abs(value - Math.rint(value)) < 1e-9) {
			return String.valueOf(Math.round(value));
		}
		return String.format("%.3f", Double.valueOf(value));
	}

	/**
	 * Custom ellipse place shape that renders initial marking tokens prominently centered inside the place circle.
	 */
	private static final class PetriPlaceShape extends mxEllipseShape {

		private static final Color TOKEN_COLOR = new Color(0x1A, 0x1A, 0x1A);

		@Override
		public void paintShape(mxGraphics2DCanvas canvas, mxCellState state) {
			super.paintShape(canvas, state);
			int tokens = mxUtils.getInt(state.getStyle(), STYLE_KEY_TOKENS, 0);
			if (tokens <= 0) {
				return;
			}
			Graphics2D g = canvas.getGraphics();
			if (g == null) {
				return;
			}
			Color oldColor = g.getColor();
			Font oldFont = g.getFont();
			Object oldAA = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
			try {
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				double minDim = Math.min(state.getWidth(), state.getHeight());
				double cx = state.getCenterX();
				double cy = state.getCenterY();
				g.setColor(TOKEN_COLOR);
				if (tokens == 1) {
					double dotSize = Math.max(4.0, minDim * 0.24);
					g.fill(new Ellipse2D.Double(cx - dotSize / 2.0, cy - dotSize / 2.0, dotSize, dotSize));
				} else {
					double dotSize = Math.max(7.0, minDim * 0.38);
					g.fill(new Ellipse2D.Double(cx - dotSize / 2.0, cy - dotSize / 2.0, dotSize, dotSize));
					String text = String.valueOf(tokens);
					Font font = oldFont.deriveFont(Font.BOLD, (float) Math.max(7.0, dotSize * 0.55));
					g.setFont(font);
					g.setColor(Color.WHITE);
					FontMetrics fm = g.getFontMetrics();
					float textX = (float) (cx - fm.stringWidth(text) / 2.0);
					float textY = (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0);
					g.drawString(text, textX, textY);
				}
			} finally {
				g.setColor(oldColor);
				g.setFont(oldFont);
				if (oldAA != null) {
					g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
				}
			}
		}
	}

	private static final class LegendSwatchIcon implements Icon {

		private final boolean stepBox;
		private final boolean drawToken;
		private final Color fill;
		private final Color stroke;
		private final int width;
		private final int height;

		private LegendSwatchIcon(boolean stepBox, boolean drawToken, Color fill, Color stroke, int width, int height) {
			this.stepBox = stepBox;
			this.drawToken = drawToken;
			this.fill = fill;
			this.stroke = stroke;
			this.width = width;
			this.height = height;
		}

		static LegendSwatchIcon circle(String fillHex, String strokeHex) {
			return new LegendSwatchIcon(false, false, Color.decode(fillHex), Color.decode(strokeHex), 14, 14);
		}

		static LegendSwatchIcon tokenCircle(String fillHex, String strokeHex) {
			return new LegendSwatchIcon(false, true, Color.decode(fillHex), Color.decode(strokeHex), 14, 14);
		}

		static LegendSwatchIcon stepBox(String fillHex, String strokeHex) {
			return new LegendSwatchIcon(true, false, Color.decode(fillHex), Color.decode(strokeHex), 18, 12);
		}

		@Override
		public void paintIcon(Component c, Graphics graphics, int x, int y) {
			if (!(graphics instanceof Graphics2D g)) {
				return;
			}
			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				if (stepBox) {
					RoundRectangle2D rect = new RoundRectangle2D.Double(x + 1.0, y + 1.0, width - 2.0, height - 2.0, 4.0, 4.0);
					g2.setColor(fill);
					g2.fill(rect);
					g2.setColor(stroke);
					g2.setStroke(new BasicStroke(1.3f));
					g2.draw(rect);
				} else {
					Ellipse2D circle = new Ellipse2D.Double(x + 1.0, y + 1.0, width - 2.0, height - 2.0);
					g2.setColor(fill);
					g2.fill(circle);
					g2.setColor(stroke);
					g2.setStroke(new BasicStroke(1.3f));
					g2.draw(circle);
					if (drawToken) {
						double dotSize = 4.5;
						double cx = x + width / 2.0;
						double cy = y + height / 2.0;
						g2.setColor(PetriPlaceShape.TOKEN_COLOR);
						g2.fill(new Ellipse2D.Double(cx - dotSize / 2.0, cy - dotSize / 2.0, dotSize, dotSize));
					}
				}
			} finally {
				g2.dispose();
			}
		}

		@Override
		public int getIconWidth() {
			return width;
		}

		@Override
		public int getIconHeight() {
			return height;
		}
	}

	private record PetriNetOption(AttackScenarioPetriNet petriNet) {
		@Override
		public String toString() {
			return petriNet.getScenario().getName()
				+ " [" + petriNet.getScenario().getStrategy().getClass().getSimpleName() + "]";
		}
	}

	private record VertexDetectionSubNet(Place vertexPlace, Transition detectionTransition, Place detectedPlace) {}

	private record StepSubNet(
		String name,
		double initialWeight,
		Transition start,
		Transition execution,
		Transition detection,
		Place ongoing,
		Place ended,
		Place detectedPlace,
		Place detectedAtFailurePlace,
		List<Place> requires,
		List<Place> produces,
		List<Transition> outcomes,
		List<Place> internalPlaces,
		List<Transition> internalTransitions
	) {}
}
