package minichat_ok.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.TitledBorder;
import javax.swing.plaf.basic.BasicButtonUI;

/**
 * Bảng màu và tiện ích giao diện đồng bộ cho cả Client và Server
 * (tông cam ấm chủ đạo {@code #F97316}, 100% Java Swing thuần).
 */
public final class UiTheme {

    /** Màu chủ đạo cam ấm (#F97316). */
    public static final Color PRIMARY = new Color(0xF9, 0x73, 0x16);
    public static final Color PRIMARY_HOVER = new Color(0xEA, 0x58, 0x0C);
    public static final Color PRIMARY_LIGHT = new Color(0xFF, 0xED, 0xD5);
    public static final Color PRIMARY_SOFT = new Color(0xFF, 0xF7, 0xED);
    public static final Color PRIMARY_BORDER = new Color(0xFD, 0xBA, 0x74);
    public static final Color PRIMARY_DARK = new Color(0x9A, 0x34, 0x12);

    /** Nền và đường viền tổng thể. */
    public static final Color BG_APP = new Color(0xFA, 0xF8, 0xF5);
    public static final Color BG_CARD = Color.WHITE;
    public static final Color BORDER_WARM = new Color(0xE7, 0xDF, 0xD5);

    /** Màu chữ và trạng thái. */
    public static final Color TEXT_PRIMARY = new Color(0x1F, 0x29, 0x37);
    public static final Color TEXT_MUTED = new Color(0x6B, 0x72, 0x80);
    public static final Color SENDER_OTHER = new Color(0x0F, 0x76, 0x6E);

    public static final Color SUCCESS = new Color(0x16, 0xA3, 0x4A);
    public static final Color SUCCESS_HOVER = new Color(0x15, 0x80, 0x3D);
    public static final Color DANGER = new Color(0xDC, 0x26, 0x26);
    public static final Color DANGER_HOVER = new Color(0xB9, 0x1C, 0x1C);
    public static final Color WAIT = new Color(0xD9, 0x77, 0x06);

    private static final Color SECONDARY_BG = new Color(0xFF, 0xF7, 0xED);
    private static final Color SECONDARY_HOVER = new Color(0xFF, 0xED, 0xD5);
    private static final Color DISABLED_BG = new Color(0xE5, 0xE7, 0xEB);
    private static final Color DISABLED_FG = new Color(0x9C, 0xA3, 0xAF);
    private static final Color DISABLED_BORDER = new Color(0xD1, 0xD5, 0xDB);

    public static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font UI_BOLD_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font TITLE_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 12);

    private UiTheme() {
        // Lớp tiện ích tĩnh.
    }

    /**
     * Thiết lập các thuộc tính màu mặc định cho Swing trước khi khởi tạo cửa sổ.
     */
    public static void applyGlobalDefaults() {
        UIManager.put("Panel.background", BG_APP);
        UIManager.put("OptionPane.background", BG_APP);
        UIManager.put("TabbedPane.background", BG_APP);
        UIManager.put("TabbedPane.selected", PRIMARY_LIGHT);
        UIManager.put("TabbedPane.contentAreaColor", BG_APP);
        UIManager.put("SplitPane.background", BG_APP);
    }

    public static void stylePanel(JPanel panel) {
        panel.setBackground(BG_APP);
    }

    public static void styleCardPanel(JPanel panel, String title) {
        panel.setBackground(BG_APP);
        panel.setBorder(titledBorder(title));
    }

    public static void styleTabs(JTabbedPane tabs) {
        tabs.setBackground(BG_APP);
        tabs.setForeground(PRIMARY_DARK);
        tabs.setFont(UI_BOLD_FONT);
    }

    public static void styleSplitPane(JSplitPane split) {
        split.setBackground(BG_APP);
        split.setBorder(null);
    }

    public static TitledBorder titledBorder(String title) {
        return BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PRIMARY_BORDER, 1),
                title, TitledBorder.LEFT, TitledBorder.TOP, TITLE_FONT, PRIMARY_DARK);
    }

    public static void styleScrollPane(JScrollPane scroll, String title) {
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBackground(BG_CARD);
        scroll.setBorder(titledBorder(title));
    }

    public static void styleFlatScrollPane(JScrollPane scroll) {
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_WARM, 1));
    }

    public static void styleTextField(JTextField field) {
        field.setBackground(BG_CARD);
        field.setForeground(TEXT_PRIMARY);
        field.setCaretColor(PRIMARY_HOVER);
        field.setFont(UI_FONT);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_WARM, 1),
                BorderFactory.createEmptyBorder(4, 7, 4, 7)));
    }

    public static void styleHeaderBanner(JLabel label) {
        label.setOpaque(true);
        label.setBackground(PRIMARY_SOFT);
        label.setForeground(PRIMARY_DARK);
        label.setFont(UI_BOLD_FONT);
        label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PRIMARY_BORDER, 1),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
    }

    public static void styleList(JList<?> list) {
        styleList(list, createDefaultListRenderer());
    }

    public static void styleList(JList<?> list, ListCellRenderer<Object> renderer) {
        list.setBackground(BG_CARD);
        list.setForeground(TEXT_PRIMARY);
        list.setSelectionBackground(PRIMARY_LIGHT);
        list.setSelectionForeground(PRIMARY_DARK);
        list.setFont(UI_FONT);
        if (renderer != null) {
            list.setCellRenderer(renderer);
        }
    }

    public static void applyListCellColors(JComponent component, boolean isSelected) {
        component.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        if (isSelected) {
            component.setBackground(PRIMARY_LIGHT);
            component.setForeground(PRIMARY_DARK);
        } else {
            component.setBackground(BG_CARD);
            component.setForeground(TEXT_PRIMARY);
        }
    }

    private static ListCellRenderer<Object> createDefaultListRenderer() {
        return new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                applyListCellColors(this, isSelected);
                setFont(isSelected ? UI_BOLD_FONT : UI_FONT);
                return this;
            }
        };
    }

    public static void stylePrimaryButton(AbstractButton button) {
        styleButton(button, PRIMARY, PRIMARY_HOVER, Color.WHITE, PRIMARY_HOVER, true);
    }

    public static void styleSuccessButton(AbstractButton button) {
        styleButton(button, SUCCESS, SUCCESS_HOVER, Color.WHITE, SUCCESS_HOVER, true);
    }

    public static void styleDangerButton(AbstractButton button) {
        styleButton(button, DANGER, DANGER_HOVER, Color.WHITE, DANGER_HOVER, true);
    }

    public static void styleSecondaryButton(AbstractButton button) {
        styleButton(button, SECONDARY_BG, SECONDARY_HOVER, PRIMARY_DARK, PRIMARY_BORDER, false);
    }

    private static void styleButton(AbstractButton button, Color bg, Color hoverBg,
            Color fg, Color borderColor, boolean bold) {
        button.setUI(new BasicButtonUI());
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.setFont(bold ? UI_BOLD_FONT : UI_FONT);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        Border enabledBorder = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, 1),
                BorderFactory.createEmptyBorder(5, 12, 5, 12));
        Border disabledBorder = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DISABLED_BORDER, 1),
                BorderFactory.createEmptyBorder(5, 12, 5, 12));

        final boolean[] hovering = {false};
        Runnable refresh = () -> {
            if (button.isEnabled()) {
                button.setBackground(hovering[0] ? hoverBg : bg);
                button.setForeground(fg);
                button.setBorder(enabledBorder);
            } else {
                button.setBackground(DISABLED_BG);
                button.setForeground(DISABLED_FG);
                button.setBorder(disabledBorder);
            }
        };
        refresh.run();

        button.addPropertyChangeListener("enabled", evt -> refresh.run());
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hovering[0] = true;
                refresh.run();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovering[0] = false;
                refresh.run();
            }
        });
    }
}
