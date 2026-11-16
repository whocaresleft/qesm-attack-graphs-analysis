package qesm.project;

import java.awt.EventQueue;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import org.oristool.models.gspn.GSPNTransient;
import org.oristool.models.stpn.RewardRate;
import org.oristool.models.stpn.TransientSolution;
import org.oristool.models.stpn.TransientSolutionViewer;
import org.oristool.petrinet.Marking;
import org.oristool.petrinet.MarkingCondition;
import org.oristool.petrinet.PetriNet;
import org.oristool.util.Pair;

import qesm.project.graph.AttackGraph;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.AttackScenarioPetriNetMapper;
import qesm.project.petrinet.PetriNetViewer;
import qesm.project.scenario.AttackScenario;
import qesm.project.xml.graph.AttackGraphXmlLoader;
import qesm.project.xml.graph.AttackGraphXmlMapper;
import qesm.project.xml.graph.dto.AttackGraphXml;
import qesm.project.xml.scenario.AttackScenarioXmlLoader;
import qesm.project.xml.scenario.AttackScenarioXmlMapper;
import qesm.project.xml.scenario.dto.AttackScenarioXml;

public final class AdvisePipelineMain {

	private static final String GRAPH_RESOURCE = "/examples/advise-attack-graph.xml";
	private static final String SCENARIO_RESOURCE = "/examples/advise-attack-scenario.xml";
	private static final double TIME_STEP = 0.5;

	private AdvisePipelineMain() {}

	public static void main(String[] args) {
		Path graphXmlPath = resourcePath(GRAPH_RESOURCE);
		Path scenarioXmlPath = resourcePath(SCENARIO_RESOURCE);

		// 1. XML -> DTOs
		AttackGraphXml graphXml = AttackGraphXmlLoader.get().load(graphXmlPath);
		AttackScenarioXml scenarioXml = AttackScenarioXmlLoader.get().load(scenarioXmlPath);

		// 2. DTOs -> Domain Objects (AttackGraph & AttackScenario with Random strategy)
		AttackGraph graph = AttackGraphXmlMapper.get().toAttackGraph(graphXml);
		AttackScenario scenario = AttackScenarioXmlMapper.get().toAttackScenario(scenarioXml, graph);

		// 3. Domain Objects -> SIRIO GSPN (AttackScenarioPetriNet)
		AttackScenarioPetriNet scenarioPetriNet = AttackScenarioPetriNetMapper.get().map(scenario);
		PetriNet net = scenarioPetriNet.getNet();
		Marking initialMarking = scenarioPetriNet.getInitialMarking();

		printPipelineSummary(graph, scenario, scenarioPetriNet, net, initialMarking);

		// 4. Transient Analysis with SIRIO GSPNTransient
		Pair<Map<Marking, Integer>, double[][]> rawResult = GSPNTransient.builder()
			.timePoints(0.0, scenario.getTimeBound(), TIME_STEP)
			.stopOn(scenarioPetriNet.getStopMarkingCondition())
			.build()
			.compute(net, initialMarking);

		printTransientSummary(scenario, scenarioPetriNet, rawResult);

		if (!Arrays.asList(args).contains("--no-gui")) {
			PetriNetViewer.show(scenarioPetriNet);
			openTransientViewer(scenarioPetriNet, initialMarking, rawResult);
		}
	}

	private static void printPipelineSummary(
		AttackGraph graph,
		AttackScenario scenario,
		AttackScenarioPetriNet scenarioPetriNet,
		PetriNet net,
		Marking initialMarking
	) {
		System.out.println("=== 1. Domain Model Loaded from XML ===");
		System.out.println("AttackGraph    : " + graph.getName() + " (" + graph.getVertices().size() + " vertices, " + graph.getSteps().size() + " steps)");
		System.out.println("AttackScenario : " + scenario.getName());
		System.out.println("Strategy       : " + scenario.getStrategy().getClass().getSimpleName());
		System.out.println("Goals Required : " + scenario.getGoalsRequired() + " (timeBound = " + scenario.getTimeBound() + ")");
		System.out.println();

		System.out.println("=== 2. Translated SIRIO Petri Net ===");
		System.out.println("Total Places      : " + net.getPlaces().size());
		System.out.println("Total Transitions : " + net.getTransitions().size());
		System.out.println("Initial Marking   : " + initialMarking);
		System.out.println("Enabled at t=0    : " + net.getEnabledTransitions(initialMarking).stream().map(transition -> transition.getName()).sorted().toList());
		System.out.println("Goal Condition    : " + scenarioPetriNet.getGoalCondition());
		System.out.println("Fail Condition    : " + scenarioPetriNet.getFailCondition().orElse("NONE"));
		System.out.println("Stop Condition    : " + scenarioPetriNet.getStopCondition());
		System.out.println();
	}

	private static void printTransientSummary(
		AttackScenario scenario,
		AttackScenarioPetriNet scenarioPetriNet,
		Pair<Map<Marking, Integer>, double[][]> rawResult
	) {
		MarkingCondition goalReached = MarkingCondition.fromString(scenarioPetriNet.getGoalCondition());
		MarkingCondition detected = scenarioPetriNet.getFailCondition()
			.map(MarkingCondition::fromString)
			.orElse(MarkingCondition.NONE);

		double[][] probabilities = rawResult.second();
		int lastSample = probabilities.length - 1;
		double goalProb = 0.0;
		double detectedProb = 0.0;

		for (Map.Entry<Marking, Integer> entry : rawResult.first().entrySet()) {
			double stateProb = probabilities[lastSample][entry.getValue()];
			if (goalReached.evaluate(entry.getKey())) {
				goalProb += stateProb;
			}
			if (detected.evaluate(entry.getKey())) {
				detectedProb += stateProb;
			}
		}

		System.out.println("=== 3. Transient Analysis Results (at t = " + scenario.getTimeBound() + ") ===");
		System.out.println("Reachable Markings        : " + rawResult.first().size());
		System.out.printf("P(Goal Reached by t=%.1f) : %.6f%n", scenario.getTimeBound(), goalProb);
		System.out.printf("P(Detected by t=%.1f)     : %.6f%n", scenario.getTimeBound(), detectedProb);
	}

	private static void openTransientViewer(
		AttackScenarioPetriNet scenarioPetriNet,
		Marking initialMarking,
		Pair<Map<Marking, Integer>, double[][]> rawResult
	) {
		TransientSolution<Marking, Marking> solution = TransientSolution.fromArray(
			rawResult.second(),
			TIME_STEP,
			rawResult.first(),
			initialMarking
		);
		String rewardsExpr = "If(" + scenarioPetriNet.getGoalCondition() + ",1,0);"
			+ scenarioPetriNet.getFailCondition().map(fail -> "If(" + fail + ",1,0)").orElse("0");
		TransientSolution<Marking, RewardRate> rewards = TransientSolution.computeRewards(false, solution, rewardsExpr);
		EventQueue.invokeLater(() -> new TransientSolutionViewer(rewards));
	}

	private static Path resourcePath(String resource) {
		try {
			URL url = AdvisePipelineMain.class.getResource(resource);
			if (url == null) {
				throw new IllegalArgumentException("Missing resource: " + resource);
			}
			return Path.of(url.toURI());
		} catch (URISyntaxException e) {
			throw new IllegalStateException(e);
		}
	}
}
