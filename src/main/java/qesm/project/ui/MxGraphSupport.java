package qesm.project.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;

import com.mxgraph.canvas.mxGraphics2DCanvas;
import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.shape.mxEllipseShape;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.util.mxUtils;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;

/**
 * Shared JGraphX setup, layout, zoom, custom place shape, and legend swatch helpers
 * used across {@link PetriNetViewer} and {@link CriticalPointAnalysisPanel}.
 */
final class MxGraphSupport {

	static final String SHAPE_PETRI_PLACE = "petriPlace";
	static final String SHAPE_CRITICAL_PLACE = "criticalPlace";
	static final String STYLE_KEY_TOKENS = "tokens";
	static final String STYLE_KEY_DOUBLE_RING = "doubleRing";
	static final Color TOKEN_COLOR = new Color(0x1A, 0x1A, 0x1A);

	static {
		TokenRingEllipseShape shape = new TokenRingEllipseShape();
		mxGraphics2DCanvas.putShape(SHAPE_PETRI_PLACE, shape);
		mxGraphics2DCanvas.putShape(SHAPE_CRITICAL_PLACE, shape);
	}

	private MxGraphSupport() {}

	static mxGraph createReadOnlyGraph() {
		mxGraph g = new mxGraph();
		g.setCellsEditable(false);
		g.setCellsResizable(false);
		g.setCellsDisconnectable(false);
		g.setDisconnectOnMove(false);
		g.setAllowDanglingEdges(false);
		return g;
	}

	static mxGraphComponent createGraphComponent(mxGraph graph) {
		mxGraphComponent component = new mxGraphComponent(graph);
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

	static void applyHierarchicalLayout(
		mxGraph targetGraph,
		mxGraphComponent component,
		int orientation,
		double intraSpacing,
		double interRankSpacing,
		double parallelEdgeSpacing
	) {
		mxHierarchicalLayout layout = new mxHierarchicalLayout(targetGraph, orientation);
		layout.setIntraCellSpacing(intraSpacing);
		layout.setInterRankCellSpacing(interRankSpacing);
		layout.setParallelEdgeSpacing(parallelEdgeSpacing);
		targetGraph.getModel().beginUpdate();
		try {
			layout.execute(targetGraph.getDefaultParent());
		} finally {
			targetGraph.getModel().endUpdate();
		}
		component.refresh();
	}

	static void fitGraph(mxGraphComponent component, double margin) {
		component.zoomActual();
		mxRectangle bounds = component.getGraph().getGraphBounds();
		int viewWidth = component.getViewport().getWidth();
		int viewHeight = component.getViewport().getHeight();
		if (bounds != null && bounds.getWidth() > 0 && bounds.getHeight() > 0 && viewWidth > 40 && viewHeight > 40) {
			double scale = Math.min(
				1.0,
				Math.min((viewWidth - margin) / bounds.getWidth(), (viewHeight - margin) / bounds.getHeight())
			);
			component.zoomTo(Math.max(0.25, scale), true);
		}
		component.zoomAndCenter();
	}

	static JTextArea createDetailsArea() {
		JTextArea area = new JTextArea();
		area.setEditable(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		UiTheme.styleTextArea(area);
		return area;
	}

	static JLabel legendItem(Icon icon, String text, int gap) {
		JLabel label = new JLabel(text, icon, SwingConstants.LEFT);
		label.setForeground(UiTheme.TEXT_SECONDARY);
		label.setIconTextGap(gap);
		return label;
	}

	static Icon circleSwatch(String fillHex, String strokeHex) {
		return circleSwatch(fillHex, strokeHex, false, false, false);
	}

	static Icon circleSwatch(
		String fillHex,
		String strokeHex,
		boolean dashed,
		boolean doubleRing,
		boolean token
	) {
		return new LegendSwatchIcon(false, dashed, doubleRing, token, Color.decode(fillHex), Color.decode(strokeHex), 14, 14);
	}

	static Icon stepBoxSwatch(String fillHex, String strokeHex) {
		return new LegendSwatchIcon(true, false, false, false, Color.decode(fillHex), Color.decode(strokeHex), 18, 12);
	}

	/**
	 * Custom ellipse place shape supporting centered token dots/counts and optional double-ring outlines.
	 */
	private static final class TokenRingEllipseShape extends mxEllipseShape {

		@Override
		public void paintShape(mxGraphics2DCanvas canvas, mxCellState state) {
			super.paintShape(canvas, state);
			boolean doubleRing = mxUtils.isTrue(state.getStyle(), STYLE_KEY_DOUBLE_RING, false);
			int tokens = mxUtils.getInt(state.getStyle(), STYLE_KEY_TOKENS, 0);
			if (!doubleRing && tokens <= 0) {
				return;
			}
			Graphics2D g = canvas.getGraphics();
			if (g == null) {
				return;
			}
			Color oldColor = g.getColor();
			Stroke oldStroke = g.getStroke();
			Font oldFont = g.getFont();
			Object oldAA = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
			try {
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				double minDim = Math.min(state.getWidth(), state.getHeight());
				if (doubleRing) {
					double inset = Math.max(3.5, minDim * 0.11);
					Color strokeColor = mxUtils.getColor(state.getStyle(), mxConstants.STYLE_STROKECOLOR, Color.DARK_GRAY);
					g.setColor(strokeColor);
					double scale = state.getView() != null ? state.getView().getScale() : 1.0;
					g.setStroke(new BasicStroke((float) Math.max(1.0, scale * 1.4)));
					g.draw(new Ellipse2D.Double(
						state.getX() + inset,
						state.getY() + inset,
						Math.max(2.0, state.getWidth() - 2.0 * inset),
						Math.max(2.0, state.getHeight() - 2.0 * inset)
					));
				}
				if (tokens > 0) {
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
				}
			} finally {
				g.setColor(oldColor);
				g.setStroke(oldStroke);
				g.setFont(oldFont);
				if (oldAA != null) {
					g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
				}
			}
		}
	}

	private static final class LegendSwatchIcon implements Icon {

		private final boolean stepBox;
		private final boolean dashed;
		private final boolean doubleRing;
		private final boolean token;
		private final Color fill;
		private final Color stroke;
		private final int width;
		private final int height;

		private LegendSwatchIcon(
			boolean stepBox,
			boolean dashed,
			boolean doubleRing,
			boolean token,
			Color fill,
			Color stroke,
			int width,
			int height
		) {
			this.stepBox = stepBox;
			this.dashed = dashed;
			this.doubleRing = doubleRing;
			this.token = token;
			this.fill = fill;
			this.stroke = stroke;
			this.width = width;
			this.height = height;
		}

		@Override
		public void paintIcon(Component c, Graphics graphics, int x, int y) {
			if (!(graphics instanceof Graphics2D g)) {
				return;
			}
			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				if (this.stepBox) {
					RoundRectangle2D rect = new RoundRectangle2D.Double(
						x + 1.0, y + 1.0, this.width - 2.0, this.height - 2.0, 4.0, 4.0
					);
					g2.setColor(this.fill);
					g2.fill(rect);
					g2.setColor(this.stroke);
					g2.setStroke(new BasicStroke(1.3f));
					g2.draw(rect);
				} else {
					Ellipse2D outer = new Ellipse2D.Double(x + 1.0, y + 1.0, this.width - 2.0, this.height - 2.0);
					g2.setColor(this.fill);
					g2.fill(outer);
					g2.setColor(this.stroke);
					if (this.dashed) {
						g2.setStroke(new BasicStroke(
							1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] { 2.5f, 2.0f }, 0f
						));
					} else {
						g2.setStroke(new BasicStroke(1.3f));
					}
					g2.draw(outer);
					if (this.doubleRing) {
						g2.setStroke(new BasicStroke(1.0f));
						g2.draw(new Ellipse2D.Double(x + 3.2, y + 3.2, this.width - 6.4, this.height - 6.4));
					}
					if (this.token) {
						double dot = 4.5;
						double cx = x + this.width / 2.0;
						double cy = y + this.height / 2.0;
						g2.setColor(TOKEN_COLOR);
						g2.fill(new Ellipse2D.Double(cx - dot / 2.0, cy - dot / 2.0, dot, dot));
					}
				}
			} finally {
				g2.dispose();
			}
		}

		@Override
		public int getIconWidth() {
			return this.width;
		}

		@Override
		public int getIconHeight() {
			return this.height;
		}
	}
}
