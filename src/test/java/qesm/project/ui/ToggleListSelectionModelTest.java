package qesm.project.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import qesm.project.ui.ScenarioComparisonViewer.ToggleListSelectionModel;

class ToggleListSelectionModelTest {

	@Test
	void programmaticSelectionRemainsIdempotentWhileAdjustingClickToggles() {
		ToggleListSelectionModel model = new ToggleListSelectionModel();

		// Programmatic call (isAdjusting == false): repeated setSelectionInterval(0, 0) keeps index 0 selected
		model.setSelectionInterval(0, 0);
		assertThat(model.isSelectedIndex(0)).isTrue();
		model.setSelectionInterval(0, 0);
		assertThat(model.isSelectedIndex(0)).isTrue();

		// User click gesture (isAdjusting == true): toggles index 0 off, ignores duplicate within gesture
		model.setValueIsAdjusting(true);
		model.setSelectionInterval(0, 0);
		model.setSelectionInterval(0, 0);
		model.setValueIsAdjusting(false);
		assertThat(model.isSelectedIndex(0)).isFalse();

		// Next user click gesture toggles index 0 back on without clearing index 2
		model.addSelectionInterval(2, 2);
		model.setValueIsAdjusting(true);
		model.setSelectionInterval(0, 0);
		model.setValueIsAdjusting(false);
		assertThat(model.isSelectedIndex(0)).isTrue();
		assertThat(model.isSelectedIndex(2)).isTrue();
	}
}
