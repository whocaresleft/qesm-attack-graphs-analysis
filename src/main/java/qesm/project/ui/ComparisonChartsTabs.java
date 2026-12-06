package qesm.project.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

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

import qesm.project.analysis.ScenarioAnalysisResult;

/**
 * Encapsulates the transient JFreeChart tabs (comparison metric curves + detection breakdown)
 * displayed by {@link ScenarioComparisonViewer}.
 */
final class ComparisonChartsTabs {

	private record ChartMetricSpec(
		String tabTitle,
		String chartTitle,
		String rangeAxisLabel,
		boolean probabilityAxis,
		Function<@NonNull ScenarioAnalysisResult, double[]> curveExtractor
	) {}

	private record MetricTab(ChartMetricSpec spec, XYSeriesCollection dataset, JFreeChart chart) {}

	private record BreakdownRunOption(ScenarioAnalysisResult result) {
		@Override
		public String toString() {
			return this.result.getScenario().getName() + " [" + this.result.getStrategyName() + "]";
		}
	}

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

	private static final List<@NonNull ChartMetricSpec> METRIC_SPECS = List.of(
		new ChartMetricSpec(
			"P(Goal Reached)",
			"Goal Reach Probability P(Goal Reached at t)",
			"Probability",
			true,
			ScenarioAnalysisResult::getGoalProbabilityCurve
		),
		new ChartMetricSpec(
			"P(Detected)",
			"Detection Probability P(Detected at t)",
			"Probability",
			true,
			ScenarioAnalysisResult::getDetectedProbabilityCurve
		),
		new ChartMetricSpec(
			"P(In Progress)",
			"In-Progress Probability P(In Progress at t)",
			"Probability",
			true,
			ScenarioAnalysisResult::getInProgressProbabilityCurve
		),
		new ChartMetricSpec(
			"Expected Goal Value",
			"Expected Goal Value E[Value(t)]",
			"Expected Value",
			false,
			ScenarioAnalysisResult::getExpectedValueCurve
		)
	);

	private final JTabbedPane tabbedPane = new JTabbedPane();
	private final List<MetricTab> metricTabs;
	private final DefaultTableXYDataset detectionBreakdownDataset = new DefaultTableXYDataset();
	private final JComboBox<BreakdownRunOption> detectionBreakdownRunSelector = new JComboBox<>();
	private final JCheckBox detectionBreakdownStackedCheckBox = new JCheckBox("Stacked Area", true);
	private final JLabel detectionBreakdownSummaryLabel = new JLabel();
	private final JFreeChart detectionBreakdownChart;
	private boolean updatingBreakdownSelector = false;

	ComparisonChartsTabs() {
		this.tabbedPane.setName("chartsTabbedPane");
		this.metricTabs = METRIC_SPECS.stream().map(this::createMetricTab).toList();
		for (MetricTab tab : this.metricTabs) {
			this.tabbedPane.addTab(tab.spec().tabTitle(), new ChartPanel(tab.chart()));
		}

		this.detectionBreakdownChart = createMetricChart(
			"Detection Breakdown by Cause",
			"Probability",
			this.detectionBreakdownDataset,
			true
		);
		applyDetectionBreakdownRenderer();
		this.tabbedPane.addTab("Detection Breakdown", createDetectionBreakdownTabPanel());
	}

	JTabbedPane getComponent() {
		return this.tabbedPane;
	}

	void displayResults(List<ScenarioAnalysisResult> results) {
		for (MetricTab tab : this.metricTabs) {
			tab.dataset().removeAllSeries();
		}
		this.detectionBreakdownDataset.removeAllSeries();

		Set<String> usedSeriesKeys = new HashSet<>();
		for (ScenarioAnalysisResult result : results) {
			if (!result.hasTimeSeries()) {
				continue;
			}
			String baseSeriesKey = result.getScenario().getName() + " (" + result.getStrategyName() + ")";
			String seriesKey = uniqueSeriesKey(baseSeriesKey, usedSeriesKeys);
			double[] timePoints = result.getTimePoints();
			for (MetricTab tab : this.metricTabs) {
				addCurveSeries(tab.dataset(), seriesKey, timePoints, tab.spec().curveExtractor().apply(result));
			}
		}

		styleAllCharts();
		populateDetectionBreakdownSelector(results);
	}

	void clear() {
		for (MetricTab tab : this.metricTabs) {
			tab.dataset().removeAllSeries();
		}
		this.detectionBreakdownDataset.removeAllSeries();
		this.updatingBreakdownSelector = true;
		try {
			this.detectionBreakdownRunSelector.setModel(new DefaultComboBoxModel<>());
			this.detectionBreakdownRunSelector.setEnabled(false);
		} finally {
			this.updatingBreakdownSelector = false;
		}
		this.detectionBreakdownSummaryLabel.setText("");
		this.detectionBreakdownChart.setTitle("Detection Breakdown by Cause");
	}

	private MetricTab createMetricTab(ChartMetricSpec spec) {
		XYSeriesCollection dataset = new XYSeriesCollection();
		JFreeChart chart = createMetricChart(spec.chartTitle(), spec.rangeAxisLabel(), dataset, spec.probabilityAxis());
		return new MetricTab(spec, dataset, chart);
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
		if (result.hasTimeSeries()) {
			addTableCurveSeries(this.detectionBreakdownDataset, "Vertex Sensor Detection", result.getTimePoints(), result.getVertexDetectedProbabilityCurve());
			addTableCurveSeries(this.detectionBreakdownDataset, "Step Ongoing Detection", result.getTimePoints(), result.getStepOngoingDetectedProbabilityCurve());
			addTableCurveSeries(this.detectionBreakdownDataset, "Step Failure Detection", result.getTimePoints(), result.getStepFailureDetectedProbabilityCurve());
		}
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

	private void populateDetectionBreakdownSelector(List<ScenarioAnalysisResult> results) {
		this.updatingBreakdownSelector = true;
		try {
			DefaultComboBoxModel<BreakdownRunOption> model = new DefaultComboBoxModel<>();
			int preferredIndex = 0;
			boolean foundTimed = false;
			for (int i = 0; i < results.size(); i++) {
				ScenarioAnalysisResult result = results.get(i);
				model.addElement(new BreakdownRunOption(result));
				if (!foundTimed && result.hasTimeSeries()) {
					preferredIndex = i;
					foundTimed = true;
				}
			}
			this.detectionBreakdownRunSelector.setModel(model);
			boolean hasResults = !results.isEmpty();
			this.detectionBreakdownRunSelector.setEnabled(hasResults);
			if (hasResults) {
				this.detectionBreakdownRunSelector.setSelectedIndex(preferredIndex);
				renderDetectionBreakdownFor(results.get(preferredIndex));
			}
		} finally {
			this.updatingBreakdownSelector = false;
		}
	}

	int getPrimaryChartSeriesCount(int tabIndex) {
		return this.metricTabs.get(tabIndex).dataset().getSeriesCount();
	}

	int getDetectionBreakdownSeriesCount() {
		return this.detectionBreakdownDataset.getSeriesCount();
	}

	String getDetectionBreakdownSummaryText() {
		return this.detectionBreakdownSummaryLabel.getText();
	}

	private void styleAllCharts() {
		BasicStroke stroke = new BasicStroke(2.2f);
		for (MetricTab tab : this.metricTabs) {
			XYPlot plot = tab.chart().getXYPlot();
			XYItemRenderer renderer = plot.getRenderer();
			int seriesCount = plot.getSeriesCount();
			for (int i = 0; i < seriesCount; i++) {
				renderer.setSeriesStroke(i, stroke);
				renderer.setSeriesPaint(i, SERIES_COLORS[i % SERIES_COLORS.length]);
			}
		}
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
}
