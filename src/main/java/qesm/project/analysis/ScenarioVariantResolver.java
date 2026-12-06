package qesm.project.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import qesm.project.graph.AttackGraph;
import qesm.project.graph.vertex.Goal;
import qesm.project.graph.vertex.Vertex;
import qesm.project.petrinet.AttackScenarioPetriNet;
import qesm.project.petrinet.ScenarioPetriNetMapper;
import qesm.project.scenario.AttackScenario;
import qesm.project.scenario.AttackScenarioBuilder;
import qesm.project.scenario.failcondition.FailCondition;
import qesm.project.scenario.goalcombination.GoalCombination;
import qesm.project.scenario.strategy.AttackStrategy;

/**
 * Resolves deduplicated {@link AttackScenario} variants across selected scenarios and strategies,
 * and caches mapped {@link AttackScenarioPetriNet}s and {@link ScenarioAnalysisResult}s.
 */
public final class ScenarioVariantResolver {

	public record PetriNetCacheKey(UUID scenarioUuid, Class<? extends AttackStrategy> strategyClass) {}

	public record TargetScenarioEntry(AttackScenario scenario, PetriNetCacheKey cacheKey) {}

	public record AnalysisCacheKey(PetriNetCacheKey scenarioKey, double timeBound, double timeStep) {}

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

	private final Map<Class<? extends AttackStrategy>, StrategyOption> registeredStrategies = new LinkedHashMap<>();
	private final Map<PetriNetCacheKey, AttackScenarioPetriNet> cachedPetriNets = new LinkedHashMap<>();
	private final Map<AnalysisCacheKey, ScenarioAnalysisResult> cachedAnalysisResults = new LinkedHashMap<>();

	public void registerStrategies(Collection<StrategyOption> options) {
		Objects.requireNonNull(options, "options must not be null");
		for (StrategyOption option : options) {
			this.registeredStrategies.putIfAbsent(option.strategyClass(), option);
		}
	}

	public boolean registerStrategyFromInstance(AttackStrategy strategy) {
		StrategyOption option = StrategyOption.fromInstance(strategy);
		return this.registeredStrategies.putIfAbsent(option.strategyClass(), option) == null;
	}

	public List<StrategyOption> getRegisteredStrategies() {
		return List.copyOf(this.registeredStrategies.values());
	}

	public void clearCaches() {
		this.cachedPetriNets.clear();
		this.cachedAnalysisResults.clear();
	}

	public List<TargetScenarioEntry> buildTargetScenarios(
		List<AttackScenario> selectedScenarios,
		Collection<? extends Class<? extends AttackStrategy>> selectedStrategies
	) {
		Set<Class<? extends AttackStrategy>> selectedStrategySet = new LinkedHashSet<>(selectedStrategies);
		Map<AttackScenarioSignature, Set<Class<? extends AttackStrategy>>> seenBySignature = new HashMap<>();
		List<TargetScenarioEntry> targets = new ArrayList<>();

		// Pass 1: keep selected scenarios whose own strategy is among the selected strategies
		for (AttackScenario scenario : selectedScenarios) {
			Class<? extends AttackStrategy> ownStrategyClass = scenario.getStrategy().getClass();
			registerStrategyFromInstance(scenario.getStrategy());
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

	public List<AttackScenarioPetriNet> getOrMapPetriNets(
		List<TargetScenarioEntry> targets,
		ScenarioPetriNetMapper mapper
	) {
		List<AttackScenarioPetriNet> petriNets = new ArrayList<>(targets.size());
		for (TargetScenarioEntry target : targets) {
			AttackScenario scenario = target.scenario();
			AttackScenarioPetriNet net = this.cachedPetriNets.computeIfAbsent(
				target.cacheKey(),
				_ -> mapper.map(scenario)
			);
			petriNets.add(net);
		}
		return petriNets;
	}

	public List<ScenarioAnalysisResult> getOrAnalyzeResults(
		List<TargetScenarioEntry> targets,
		double timeStep,
		ScenarioAnalyzer analyzer
	) {
		List<ScenarioAnalysisResult> results = new ArrayList<>(targets.size());
		for (TargetScenarioEntry target : targets) {
			AttackScenario scenario = target.scenario();
			AnalysisCacheKey analysisKey = new AnalysisCacheKey(
				target.cacheKey(),
				scenario.getTimeBound(),
				effectiveTimeStep(scenario.getTimeBound(), timeStep)
			);
			ScenarioAnalysisResult result = this.cachedAnalysisResults.computeIfAbsent(
				analysisKey,
				_ -> analyzer.analyze(scenario, timeStep)
			);
			this.cachedPetriNets.putIfAbsent(target.cacheKey(), result.getPetriNet());
			results.add(result);
		}
		return results;
	}

	public void cacheResults(
		List<ScenarioAnalysisResult> results,
		List<PetriNetCacheKey> cacheKeys,
		double timeStep
	) {
		for (int idx = 0; idx < results.size(); idx++) {
			ScenarioAnalysisResult result = results.get(idx);
			PetriNetCacheKey cacheKey = cacheKeys.get(idx);
			this.cachedPetriNets.put(cacheKey, result.getPetriNet());
			this.cachedAnalysisResults.put(
				new AnalysisCacheKey(cacheKey, result.getTimeBound(), effectiveTimeStep(result.getTimeBound(), timeStep)),
				result
			);
		}
	}

	private static double effectiveTimeStep(double timeBound, double timeStep) {
		return Double.isInfinite(timeBound) ? 0.0 : timeStep;
	}

	private AttackStrategy instantiateStrategy(Class<? extends AttackStrategy> strategyClass) {
		StrategyOption option = this.registeredStrategies.get(strategyClass);
		if (option != null) {
			return option.instantiate();
		}
		throw new IllegalStateException("No strategy factory registered for " + strategyClass.getSimpleName());
	}
}
