package qesm.project.common;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;

/**
 * Shared visual design tokens and Swing styling helpers for consistent, modern cards, buttons,
 * tables, split panes, and toolbars across all application windows.
 */
public final class UiTheme {

	public static final Color BG_APP = new Color(0xF1, 0xF5, 0xF9);
	public static final Color BG_SURFACE = Color.WHITE;
	public static final Color BG_HEADER = new Color(0xF8, 0xFA, 0xFC);
	public static final Color BG_ZEBRA = new Color(0xF8, 0xFA, 0xFC);
	public static final Color BORDER_SUBTLE = new Color(0xD8, 0xDE, 0xE9);
	public static final Color BORDER_INPUT = new Color(0xCB, 0xD5, 0xE1);
	public static final Color BORDER_GRID = new Color(0xE2, 0xE8, 0xF0);
	public static final Color TEXT_PRIMARY = new Color(0x0F, 0x17, 0x2A);
	public static final Color TEXT_SECONDARY = new Color(0x33, 0x41, 0x55);
	public static final Color TEXT_MUTED = new Color(0x64, 0x74, 0x8B);
	public static final Color SELECTION_BG = new Color(0xDB, 0xEA, 0xFE);
	public static final Color SELECTION_FG = new Color(0x1E, 0x3A, 0x8A);

	private UiTheme() {}

	/** Semantic button visual roles for clear hierarchy across toolbars and cards. */
	public enum ButtonVariant {
		PRIMARY(
			new Color(0x25, 0x63, 0xEB),
			new Color(0x1D, 0x4E, 0xD8),
			new Color(0x1E, 0x40, 0xAF),
			new Color(0x93, 0xC5, 0xFD),
			null,
			Color.WHITE,
			Color.WHITE,
			Font.BOLD,
			0f
		),
		ACCENT_PETRI(
			new Color(0xEE, 0xF2, 0xFF),
			new Color(0xE0, 0xE7, 0xFF),
			new Color(0xC7, 0xD2, 0xFE),
			new Color(0xF1, 0xF5, 0xF9),
			new Color(0x4F, 0x46, 0xE5),
			new Color(0x37, 0x30, 0xA3),
			TEXT_MUTED,
			Font.BOLD,
			1.3f
		),
		ACCENT_CRITICAL(
			new Color(0xFF, 0xF1, 0xF2),
			new Color(0xFF, 0xE4, 0xE6),
			new Color(0xFE, 0xCD, 0xD3),
			new Color(0xF1, 0xF5, 0xF9),
			new Color(0xE1, 0x1D, 0x48),
			new Color(0x9F, 0x12, 0x39),
			TEXT_MUTED,
			Font.BOLD,
			1.3f
		),
		SECONDARY(
			BG_SURFACE,
			BG_APP,
			new Color(0xE2, 0xE8, 0xF0),
			BG_HEADER,
			BORDER_INPUT,
			TEXT_SECONDARY,
			TEXT_MUTED,
			Font.PLAIN,
			1.0f
		);

		private final Color fill;
		private final Color hoverFill;
		private final Color pressedFill;
		private final Color disabledFill;
		private final Color stroke;
		private final Color foreground;
		private final Color disabledForeground;
		private final int fontStyle;
		private final float strokeWidth;

		ButtonVariant(
			Color fill,
			Color hoverFill,
			Color pressedFill,
			Color disabledFill,
			Color stroke,
			Color foreground,
			Color disabledForeground,
			int fontStyle,
			float strokeWidth
		) {
			this.fill = fill;
			this.hoverFill = hoverFill;
			this.pressedFill = pressedFill;
			this.disabledFill = disabledFill;
			this.stroke = stroke;
			this.foreground = foreground;
			this.disabledForeground = disabledForeground;
			this.fontStyle = fontStyle;
			this.strokeWidth = strokeWidth;
		}
	}

	/**
	 * Creates a styled button wired to {@code action}.
	 */
	public static JButton createButton(String name, String text, ButtonVariant variant, Runnable action) {
		return buildButton(name, text, variant, ButtonSize.REGULAR, null, action);
	}

	/**
	 * Creates a compact styled button wired to {@code action}.
	 */
	public static JButton createCompactButton(String name, String text, ButtonVariant variant, Runnable action) {
		return buildButton(name, text, variant, ButtonSize.COMPACT, null, action);
	}

	/**
	 * Creates a prominent hero action button (larger typography, taller padding, optional icon)
	 * wired to {@code action}.
	 */
	public static JButton createHeroButton(
		String name,
		String text,
		ButtonVariant variant,
		Icon icon,
		Runnable action
	) {
		return buildButton(name, text, variant, ButtonSize.HERO, icon, action);
	}

	/**
	 * Creates a crisp anti-aliased vector play triangle icon.
	 */
	public static Icon createPlayIcon(int size, Color color) {
		return new PlayTriangleIcon(size, color);
	}

	private static JButton buildButton(
		String name,
		String text,
		ButtonVariant variant,
		ButtonSize size,
		Icon icon,
		Runnable action
	) {
		StyledButton button = new StyledButton(text, variant, size, icon);
		button.setName(name);
		button.addActionListener(_ -> action.run());
		return button;
	}

	/**
	 * Creates a white top toolbar container with a subtle bottom divider.
	 */
	public static JPanel createToolbarPanel() {
		JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBackground(BG_SURFACE);
		panel.setOpaque(true);
		panel.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_INPUT),
			BorderFactory.createEmptyBorder(6, 10, 6, 10)
		));
		return panel;
	}

	/**
	 * Creates a transparent horizontal toolbar row.
	 */
	public static JPanel createToolbarRow(int hgap) {
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, hgap, 3));
		row.setOpaque(false);
		return row;
	}

	/**
	 * Creates a crisp 1px vertical divider with consistent spacing across look-and-feels.
	 */
	public static JComponent createToolbarSeparator() {
		return new ToolbarDivider();
	}

	/**
	 * Wraps {@code content} inside a white bordered card with a clean header strip.
	 */
	public static JPanel createCard(String title, JComponent content) {
		return createCard(createCardTitleLabel(title), null, content);
	}

	/**
	 * Wraps {@code content} inside a card with a title label and trailing header control.
	 */
	public static JPanel createCard(String title, JComponent headerTrailing, JComponent content) {
		return createCard(createCardTitleLabel(title), headerTrailing, content);
	}

	/**
	 * Wraps {@code content} inside a card using an externally managed header title {@link JLabel}.
	 */
	public static JPanel createCard(JLabel titleLabel, JComponent headerTrailing, JComponent content) {
		styleCardTitleLabel(titleLabel);

		JPanel header = new JPanel(new BorderLayout(8, 0));
		header.setBackground(BG_HEADER);
		header.setOpaque(true);
		header.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_GRID),
			BorderFactory.createEmptyBorder(6, 10, 6, 10)
		));
		header.add(titleLabel, BorderLayout.CENTER);
		if (headerTrailing != null) {
			header.add(headerTrailing, BorderLayout.EAST);
		}

		JPanel card = new JPanel(new BorderLayout());
		card.setBackground(BG_SURFACE);
		card.setOpaque(true);
		card.setBorder(BorderFactory.createLineBorder(BORDER_SUBTLE, 1));
		card.add(header, BorderLayout.NORTH);
		card.add(content, BorderLayout.CENTER);
		return card;
	}

	/**
	 * Styles a {@link JSplitPane} cleanly and removes one-touch collapse arrows.
	 */
	public static void styleSplitPane(JSplitPane splitPane) {
		splitPane.setOneTouchExpandable(false);
		splitPane.setDividerSize(6);
		splitPane.setBorder(BorderFactory.createEmptyBorder());
		splitPane.setBackground(BG_APP);
		splitPane.setContinuousLayout(true);
	}

	/**
	 * Styles a single-line text field with crisp border and inner padding.
	 */
	public static void styleTextField(JTextField field) {
		field.setBackground(field.isEditable() ? BG_SURFACE : BG_HEADER);
		field.setForeground(TEXT_PRIMARY);
		field.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(BORDER_INPUT, 1),
			BorderFactory.createEmptyBorder(4, 8, 4, 8)
		));
	}

	/**
	 * Removes nested scroll pane chrome when embedded inside a card.
	 */
	public static JScrollPane styleScrollPane(JScrollPane scrollPane) {
		scrollPane.setBorder(BorderFactory.createEmptyBorder());
		scrollPane.getViewport().setBackground(BG_SURFACE);
		return scrollPane;
	}

	/**
	 * Applies modern table styling (row height, horizontal gridlines, zebra rows, padded header).
	 */
	public static void styleTable(JTable table) {
		table.setRowHeight(26);
		table.setShowVerticalLines(false);
		table.setShowHorizontalLines(true);
		table.setGridColor(BORDER_GRID);
		table.setIntercellSpacing(new Dimension(0, 1));
		table.setBackground(BG_SURFACE);
		table.setForeground(TEXT_PRIMARY);
		table.setSelectionBackground(SELECTION_BG);
		table.setSelectionForeground(SELECTION_FG);
		table.setFillsViewportHeight(true);
		table.getTableHeader().setReorderingAllowed(false);

		JTableHeader header = table.getTableHeader();
		header.setBackground(BG_HEADER);
		header.setForeground(TEXT_SECONDARY);
		header.setFont(header.getFont().deriveFont(Font.BOLD, 12f));
		header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_INPUT));
		header.setPreferredSize(new Dimension(header.getPreferredSize().width, 28));

		table.setDefaultRenderer(Object.class, new ZebraTableCellRenderer());
	}

	/**
	 * Applies proportional padding and readable font to read-only detail text areas.
	 */
	public static void styleTextArea(JTextArea area) {
		area.setBackground(BG_SURFACE);
		area.setForeground(TEXT_PRIMARY);
		area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
		area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
	}

	/**
	 * Styles the bottom status bar across windows.
	 */
	public static void styleStatusBar(JLabel statusBar) {
		statusBar.setOpaque(true);
		statusBar.setBackground(BG_HEADER);
		statusBar.setForeground(TEXT_MUTED);
		statusBar.setFont(statusBar.getFont().deriveFont(Font.PLAIN, 12f));
		statusBar.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_GRID),
			BorderFactory.createEmptyBorder(6, 12, 6, 12)
		));
	}

	/**
	 * Styles toolbar checkboxes for transparent surface alignment.
	 */
	public static void styleCheckBox(JCheckBox box) {
		box.setOpaque(false);
		box.setFocusPainted(false);
		box.setForeground(TEXT_SECONDARY);
	}

	/**
	 * Styles combo boxes inside toolbars with a uniform width and height.
	 */
	public static void styleComboBox(JComboBox<?> combo, int width) {
		combo.setPreferredSize(new Dimension(width, 28));
		combo.setBackground(BG_SURFACE);
		combo.setForeground(TEXT_PRIMARY);
	}

	private static JLabel createCardTitleLabel(String title) {
		JLabel label = new JLabel(title);
		styleCardTitleLabel(label);
		return label;
	}

	private static void styleCardTitleLabel(JLabel label) {
		label.setForeground(TEXT_PRIMARY);
		label.setFont(label.getFont().deriveFont(Font.BOLD, 12.5f));
	}

	private enum ButtonSize {
		COMPACT(12f, 7.5, 4, 10, 4, 10),
		REGULAR(12f, 8.0, 6, 14, 6, 14),
		HERO(13.5f, 9.0, 10, 18, 10, 18);

		private final float fontSize;
		private final double arc;
		private final int padTop;
		private final int padLeft;
		private final int padBottom;
		private final int padRight;

		ButtonSize(float fontSize, double arc, int padTop, int padLeft, int padBottom, int padRight) {
			this.fontSize = fontSize;
			this.arc = arc;
			this.padTop = padTop;
			this.padLeft = padLeft;
			this.padBottom = padBottom;
			this.padRight = padRight;
		}
	}

	@SuppressWarnings("serial")
	private static final class ToolbarDivider extends JComponent {

		private static final Dimension DIVIDER_SIZE = new Dimension(9, 22);

		ToolbarDivider() {
			setOpaque(false);
			setPreferredSize(DIVIDER_SIZE);
			setMinimumSize(DIVIDER_SIZE);
			setMaximumSize(DIVIDER_SIZE);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g2 = (Graphics2D) graphics.create();
			try {
				g2.setColor(BORDER_INPUT);
				int x = getWidth() / 2;
				g2.drawLine(x, 2, x, getHeight() - 3);
			} finally {
				g2.dispose();
			}
		}
	}

	private static final class PlayTriangleIcon implements Icon {

		private final int size;
		private final Color color;

		PlayTriangleIcon(int size, Color color) {
			this.size = size;
			this.color = color;
		}

		@Override
		public int getIconWidth() {
			return this.size;
		}

		@Override
		public int getIconHeight() {
			return this.size;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y) {
			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				Path2D triangle = new Path2D.Double();
				triangle.moveTo(x + this.size * 0.18, y + this.size * 0.12);
				triangle.lineTo(x + this.size * 0.88, y + this.size * 0.50);
				triangle.lineTo(x + this.size * 0.18, y + this.size * 0.88);
				triangle.closePath();
				g2.setColor(this.color);
				g2.fill(triangle);
			} finally {
				g2.dispose();
			}
		}
	}

	@SuppressWarnings("serial")
	private static final class StyledButton extends JButton {

		private final ButtonVariant variant;
		private final ButtonSize buttonSize;

		StyledButton(String text, ButtonVariant variant, ButtonSize buttonSize, Icon icon) {
			super(text);
			this.variant = variant;
			this.buttonSize = buttonSize;
			setContentAreaFilled(false);
			setBorderPainted(false);
			setFocusPainted(false);
			setOpaque(false);
			setRolloverEnabled(true);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setFont(getFont().deriveFont(variant.fontStyle, buttonSize.fontSize));
			setForeground(variant.foreground);
			setBorder(BorderFactory.createEmptyBorder(
				buttonSize.padTop,
				buttonSize.padLeft,
				buttonSize.padBottom,
				buttonSize.padRight
			));
			if (icon != null) {
				setIcon(icon);
				setIconTextGap(9);
			}
		}

		@Override
		public void setEnabled(boolean enabled) {
			super.setEnabled(enabled);
			setForeground(enabled ? this.variant.foreground : this.variant.disabledForeground);
		}

		@Override
		protected void paintComponent(Graphics graphics) {
			Graphics2D g2 = (Graphics2D) graphics.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				int w = getWidth();
				int h = getHeight();
				double inset = this.variant.strokeWidth > 0f ? 0.75 : 0.0;
				RoundRectangle2D shape = new RoundRectangle2D.Double(
					inset,
					inset,
					Math.max(1.0, w - 2.0 * inset),
					Math.max(1.0, h - 2.0 * inset),
					this.buttonSize.arc,
					this.buttonSize.arc
				);
				Color fillColor;
				if (!isEnabled()) {
					fillColor = this.variant.disabledFill;
				} else if (getModel().isPressed()) {
					fillColor = this.variant.pressedFill;
				} else if (getModel().isRollover()) {
					fillColor = this.variant.hoverFill;
				} else {
					fillColor = this.variant.fill;
				}
				g2.setColor(fillColor);
				g2.fill(shape);

				if (this.variant.stroke != null) {
					g2.setColor(isEnabled() ? this.variant.stroke : BORDER_INPUT);
					g2.setStroke(new BasicStroke(this.variant.strokeWidth));
					g2.draw(shape);
				}
			} finally {
				g2.dispose();
			}
			super.paintComponent(graphics);
		}
	}

	@SuppressWarnings("serial")
	private static final class ZebraTableCellRenderer extends DefaultTableCellRenderer {

		@Override
		public Component getTableCellRendererComponent(
			JTable table,
			Object value,
			boolean isSelected,
			boolean hasFocus,
			int row,
			int column
		) {
			super.getTableCellRendererComponent(table, value, isSelected, false, row, column);
			setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
			if (isSelected) {
				setBackground(SELECTION_BG);
				setForeground(SELECTION_FG);
			} else {
				setBackground(row % 2 == 0 ? BG_SURFACE : BG_ZEBRA);
				setForeground(TEXT_PRIMARY);
			}
			return this;
		}
	}
}
