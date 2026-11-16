package qesm.project.petrinet;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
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

import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.model.mxCell;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.swing.mxGraphOutline;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxStylesheet;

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

	private static final String STYLE_PLACE = "place";
	private static final String STYLE_MARKED_PLACE = "markedPlace";
	private static final String STYLE_GOAL_PLACE = "goalPlace";
	private static final String STYLE_DETECTION_PLACE = "detectionPlace";
	private static final String STYLE_STEP_MACRO = "stepMacro";
	private static final String STYLE_EXP_TRANSITION = "expTransition";
	private static final String STYLE_IMM_TRANSITION = "immTransition";
	private static final String STYLE_NORMAL_EDGE = "normalEdge";
	private static final String STYLE_READ_EDGE = "readEdge";
	private static final String STYLE_INHIBITOR_EDGE = "inhibitorEdge";
	private static final String STYLE_UPDATER_EDGE = "updaterEdge";

	private final AttackScenarioPetriNet scenarioPetriNet;
	private final Set<Place> vertexPlaceSet;
	private final Set<Place> detectionPlaceSet;
	private final Set<String> goalPlaceNames;

	private final List<StepSubNet> stepSubNets = new ArrayList<>();
	private final Map<Place, VertexDetectionSubNet> detectionByVertex = new LinkedHashMap<>();
	private final Map<Place, StepSubNet> stepByInternalPlace = new HashMap<>();
	private final Map<Transition, StepSubNet> stepByInternalTransition = new HashMap<>();

	private final Set<StepSubNet> expandedSteps = new LinkedHashSet<>();
	private boolean showAttackerIdle = false;
	private boolean showVertexDetections = false;
	private int currentOrientation = SwingConstants.WEST;
	private StepSubNet selectedStep;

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

	private final JLabel subNetTitleLabel = new JLabel("Sub-Network");
	private final JButton expandStepButton;
	private final JTextArea detailsArea;
	private final JLabel statusBar = new JLabel();

	/**
	 * Builds a hierarchical Petri net viewer panel for the given scenario net.
	 *
	 * @param scenarioPetriNet the mapped scenario Petri net to render
	 */
	public PetriNetViewer(AttackScenarioPetriNet scenarioPetriNet) {
		super(new BorderLayout(8, 8));
		this.scenarioPetriNet = Objects.requireNonNull(scenarioPetriNet, "scenarioPetriNet must not be null");
		this.vertexPlaceSet = new LinkedHashSet<>(scenarioPetriNet.getVertexPlaces().values());
		this.detectionPlaceSet = new LinkedHashSet<>(scenarioPetriNet.getDetectionPlaces());
		this.goalPlaceNames = extractGoalPlaceNames(scenarioPetriNet.getGoalCondition(), this.vertexPlaceSet);

		extractTopology();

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
		this.expandStepButton = createButton("expandStepButton", "Expand / Collapse Step", this::toggleSelectedStepExpanded);

		rebuildMainGraph();
		installMainMouseListener();
		installSubNetMouseListener();

		add(createToolbar(), BorderLayout.NORTH);
		add(createMainSplitPane(), BorderLayout.CENTER);
		add(this.statusBar, BorderLayout.SOUTH);

		selectInitialStepOrOverview();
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
		stylesheet.putCellStyle(STYLE_PLACE, placeStyle("#FFFFFF", "#2E4057", 1.5, 0));
		stylesheet.putCellStyle(STYLE_MARKED_PLACE, placeStyle("#D5F5E3", "#1E8449", 2.5, mxConstants.FONT_BOLD));
		stylesheet.putCellStyle(STYLE_GOAL_PLACE, placeStyle("#FCF3CF", "#B7950B", 2.2, mxConstants.FONT_BOLD));
		stylesheet.putCellStyle(STYLE_DETECTION_PLACE, placeStyle("#FADBD8", "#C0392B", 1.8, 0));
		stylesheet.putCellStyle(
			STYLE_STEP_MACRO,
			transitionStyle("#1B4F72", "#154360", "#FFFFFF", 2.0, mxConstants.FONT_BOLD, true)
		);
		stylesheet.putCellStyle(
			STYLE_EXP_TRANSITION,
			transitionStyle("#FEF9E7", "#1C2833", "#1C2833", 2.0, 0, false)
		);
		stylesheet.putCellStyle(
			STYLE_IMM_TRANSITION,
			transitionStyle("#2C3E50", "#17202A", "#FFFFFF", 1.5, 0, false)
		);
		stylesheet.putCellStyle(STYLE_NORMAL_EDGE, edgeStyle("#2C3E50", null, mxConstants.ARROW_CLASSIC, true, false));
		stylesheet.putCellStyle(
			STYLE_READ_EDGE,
			edgeStyle("#1F618D", mxConstants.ARROW_CLASSIC, mxConstants.ARROW_CLASSIC, true, false)
		);
		stylesheet.putCellStyle(STYLE_INHIBITOR_EDGE, edgeStyle("#C0392B", null, mxConstants.ARROW_OVAL, false, false));
		stylesheet.putCellStyle(STYLE_UPDATER_EDGE, edgeStyle("#8E44AD", null, mxConstants.ARROW_OPEN, true, true));
	}

	private static Map<String, Object> placeStyle(String fill, String stroke, double strokeWidth, int fontStyle) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_ELLIPSE);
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
		boolean dashed
	) {
		Map<String, Object> style = new HashMap<>();
		style.put(mxConstants.STYLE_STROKECOLOR, stroke);
		style.put(mxConstants.STYLE_STROKEWIDTH, Double.valueOf(1.3));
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
				mainGraph.insertEdge(parent, null, "", idleCell, macroCell, STYLE_READ_EDGE);
			}
		}
		for (Place req : step.requires()) {
			Object reqCell = placeCells.get(req);
			if (reqCell != null) {
				mainGraph.insertEdge(parent, null, "", reqCell, macroCell, STYLE_READ_EDGE);
			}
		}
		for (Place prod : step.produces()) {
			Object prodCell = placeCells.get(prod);
			if (prodCell != null) {
				mainGraph.insertEdge(parent, null, "=1", macroCell, prodCell, STYLE_UPDATER_EDGE);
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
					subNetGraph.insertEdge(parent, null, "", centerCell, macroCell, STYLE_READ_EDGE);
				}
				if (producesVertex) {
					subNetGraph.insertEdge(parent, null, "=1", macroCell, centerCell, STYLE_UPDATER_EDGE);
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
		boolean isGoal = goalPlaceNames.contains(place.getName());
		String style = resolvePlaceStyle(place, tokens, isGoal);
		String label = formatPlaceLabel(place.getName(), tokens, isGoal, showDetectionBadge);
		Object cell = targetGraph.insertVertex(parent, null, label, 0, 0, PLACE_SIZE, PLACE_SIZE, style);
		registry.put(cell, place);
		return cell;
	}

	private String resolvePlaceStyle(Place place, int tokens, boolean isGoal) {
		if (tokens > 0) {
			return STYLE_MARKED_PLACE;
		}
		if (isGoal) {
			return STYLE_GOAL_PLACE;
		}
		if (detectionPlaceSet.contains(place)) {
			return STYLE_DETECTION_PLACE;
		}
		return STYLE_PLACE;
	}

	private static String formatPlaceLabel(
		String name,
		int tokens,
		boolean isGoal,
		boolean showDetectionBadge
	) {
		StringBuilder sb = new StringBuilder(name);
		List<String> tags = new ArrayList<>();
		if (tokens == 1) {
			tags.add("●");
		} else if (tokens > 1) {
			tags.add("● x" + tokens);
		}
		if (isGoal) {
			tags.add("Goal");
		}
		if (showDetectionBadge) {
			tags.add("det");
		}
		if (!tags.isEmpty()) {
			sb.append('\n').append(String.join(" ", tags));
		}
		return sb.toString();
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
		JPanel container = new JPanel();
		container.setLayout(new BoxLayout(container, BoxLayout.Y_AXIS));
		container.setBorder(BorderFactory.createEmptyBorder(4, 8, 2, 8));

		JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
		controls.add(createButton("horizontalLayoutButton", "Horizontal Layout", () -> setLayoutOrientation(SwingConstants.WEST)));
		controls.add(createButton("verticalLayoutButton", "Vertical Layout", () -> setLayoutOrientation(SwingConstants.NORTH)));
		controls.add(createButton("collapseAllButton", "Collapse All Steps", this::collapseAllSteps));
		controls.add(createButton("expandAllButton", "Expand All Steps", this::expandAllSteps));
		controls.add(expandStepButton);
		controls.add(createCheckBox("showAttackerIdleCheckBox", "Show AttackerIdle", showAttackerIdle, selected -> setShowAttackerIdle(selected)));
		controls.add(createCheckBox("showVertexDetectionsCheckBox", "Show Vertex Detections", showVertexDetections, selected -> setShowVertexDetections(selected)));
		controls.add(createButton("zoomInButton", "Zoom In", mainComponent::zoomIn));
		controls.add(createButton("zoomOutButton", "Zoom Out", mainComponent::zoomOut));
		controls.add(createButton("resetZoomButton", "Reset Zoom", this::resetZoom));

		JPanel legendRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
		legendRow.add(new JLabel(
			"<html>"
				+ "<span style='color:#1B4F72;'><b>[Step Box]</b></span>: Collapsed Step (click = view sub-net, double-click = expand inline) &nbsp;|&nbsp; "
				+ "<span style='color:#1E8449;'>&#9679; Green</span>: Marked &nbsp;|&nbsp; "
				+ "<span style='color:#B7950B;'>&#9679; Gold</span>: Goal &nbsp;|&nbsp; "
				+ "<span style='color:#C0392B;'>&#9679; Red</span>: Detection &nbsp;|&nbsp; "
				+ "<span style='color:#1F618D;'>&#8596; Blue</span>: Read &nbsp;|&nbsp; "
				+ "<span style='color:#8E44AD;'>&#8674; Purple</span>: =1 Update"
				+ "</html>"
		));

		container.add(controls);
		container.add(legendRow);
		return container;
	}

	private static JButton createButton(String name, String text, Runnable action) {
		JButton button = new JButton(text);
		button.setName(name);
		button.addActionListener(_ -> action.run());
		return button;
	}

	private static JCheckBox createCheckBox(String name, String text, boolean initial, Consumer<Boolean> onToggle) {
		JCheckBox box = new JCheckBox(text, initial);
		box.setName(name);
		box.addActionListener(_ -> onToggle.accept(Boolean.valueOf(box.isSelected())));
		return box;
	}

	private JSplitPane createMainSplitPane() {
		JPanel sidebar = createSidebar();
		JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainComponent, sidebar);
		splitPane.setResizeWeight(1.0);
		splitPane.setOneTouchExpandable(true);
		return splitPane;
	}

	private JPanel createSidebar() {
		JPanel sidebar = new JPanel(new BorderLayout());
		sidebar.setPreferredSize(new Dimension(470, 720));
		sidebar.setBorder(BorderFactory.createEmptyBorder(2, 4, 4, 8));

		JPanel subNetPanel = new JPanel(new BorderLayout(4, 4));
		subNetPanel.setBorder(BorderFactory.createTitledBorder("Sub-Network View"));
		JPanel subNetHeader = new JPanel(new BorderLayout(4, 0));
		subNetHeader.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
		subNetHeader.add(subNetTitleLabel, BorderLayout.CENTER);
		subNetHeader.add(createButton("fitSubNetButton", "Fit", () -> fitGraph(subNetComponent)), BorderLayout.EAST);
		subNetPanel.add(subNetHeader, BorderLayout.NORTH);
		subNetPanel.add(subNetComponent, BorderLayout.CENTER);
		subNetPanel.setPreferredSize(new Dimension(460, 350));

		JPanel detailsAndOutline = createDetailsAndOutlinePanel();
		JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, subNetPanel, detailsAndOutline);
		verticalSplit.setResizeWeight(0.55);
		verticalSplit.setOneTouchExpandable(true);

		sidebar.add(verticalSplit, BorderLayout.CENTER);
		return sidebar;
	}

	private JPanel createDetailsAndOutlinePanel() {
		JPanel panel = new JPanel(new BorderLayout(4, 6));

		JScrollPane detailsScroll = new JScrollPane(detailsArea);
		detailsScroll.setBorder(BorderFactory.createTitledBorder("Selected Element"));

		mxGraphOutline outline = new mxGraphOutline(mainComponent);
		outline.setPreferredSize(new Dimension(450, 140));
		outline.setBorder(BorderFactory.createTitledBorder("Main Graph Overview"));

		JPanel bottomPanel = new JPanel(new BorderLayout(4, 4));
		JPanel quickButtons = new JPanel(new GridLayout(1, 2, 4, 4));
		quickButtons.add(createButton("netOverviewButton", "Net Overview", () -> {
			selectedStep = null;
			expandStepButton.setEnabled(false);
			showOverviewDetails();
		}));
		quickButtons.add(createButton("fitMainGraphButton", "Fit Main Graph", () -> fitGraph(mainComponent)));
		bottomPanel.add(outline, BorderLayout.CENTER);
		bottomPanel.add(quickButtons, BorderLayout.SOUTH);

		panel.add(detailsScroll, BorderLayout.CENTER);
		panel.add(bottomPanel, BorderLayout.SOUTH);
		return panel;
	}

	private static JTextArea createDetailsArea() {
		JTextArea area = new JTextArea();
		area.setEditable(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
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
		sb.append("Click a blue Step box to inspect its sub-network on the top right.\n");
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
		if (goalPlaceNames.contains(place.getName())) {
			return "Attack graph GOAL vertex place";
		}
		if (detectionPlaceSet.contains(place)) {
			return "Detection flag place";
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
		statusBar.setBorder(BorderFactory.createEmptyBorder(0, 8, 6, 8));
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
