package qesm.project.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.function.Supplier;

import org.jspecify.annotations.NonNull;

import qesm.project.scenario.strategy.AttackStrategy;

/**
 * Descriptor pairing an {@link AttackStrategy} implementation type with its display label
 * and instantiation supplier, avoiding reflective no-arg constructor assumptions.
 */
public record StrategyOption(
	Class<? extends AttackStrategy> strategyClass,
	String label,
	Supplier<AttackStrategy> factory
) {

	public StrategyOption {
		Objects.requireNonNull(strategyClass, "strategyClass must not be null");
		Objects.requireNonNull(label, "label must not be null");
		Objects.requireNonNull(factory, "factory must not be null");
	}

	public static List<StrategyOption> loadAvailableStrategies() {
		List<StrategyOption> options = new ArrayList<>();
		for (ServiceLoader.Provider<@NonNull AttackStrategy> provider : ServiceLoader.load(AttackStrategy.class).stream().toList()) {
			Class<? extends AttackStrategy> type = provider.type();
			options.add(new StrategyOption(type, type.getSimpleName(), provider::get));
		}
		return List.copyOf(options);
	}

	public static StrategyOption fromInstance(AttackStrategy strategy) {
		Objects.requireNonNull(strategy, "strategy must not be null");
		Class<? extends AttackStrategy> type = strategy.getClass();
		return new StrategyOption(type, type.getSimpleName(), () -> strategy);
	}

	public AttackStrategy instantiate() {
		return this.factory.get();
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (!(obj instanceof StrategyOption other)) {
			return false;
		}
		return this.strategyClass.equals(other.strategyClass);
	}

	@Override
	public int hashCode() {
		return this.strategyClass.hashCode();
	}
}
