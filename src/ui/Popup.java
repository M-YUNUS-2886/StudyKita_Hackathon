package ui;

import components.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;

/**
 * Styled pop-up windows that match the Log In / Register dialog: white card, big centred
 * title, grey input fields and rounded lime buttons. Every message, confirmation, input,
 * form and list in the app is shown through this class.
 */
public class Popup extends JDialog {

    /** Runs when the first (main) button is pressed; return an error text to keep the pop-up open, or null. */
    public interface Check {
        String run();
    }

    private int result = -1;
    private final JLabel error = new JLabel(" ", SwingConstants.CENTER);

    private Popup(Window owner, String title, JComponent body, String[] buttons, final Check check) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        JPanel p = new JPanel(new BorderLayout(0, 14));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(24, 40, 24, 40));

        JLabel t = new JLabel(title, SwingConstants.CENTER);
        t.setFont(Theme.font(Font.BOLD, 26));
        t.setForeground(Color.BLACK);
        p.add(t, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        center.add(body, BorderLayout.CENTER);
        error.setForeground(new Color(0xB03A2E));
        error.setFont(Theme.font(Font.PLAIN, 11));
        center.add(error, BorderLayout.SOUTH);
        p.add(center, BorderLayout.CENTER);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        bar.setOpaque(false);
        for (int i = 0; i < buttons.length; i++) {
            final int idx = i;
            boolean danger = buttons[i].startsWith("Delete");
            Color fill = danger ? new Color(0xF6D5D0) : (i == 0 ? Theme.LIME : new Color(0xE8E8E8));
            Color fg = danger ? new Color(0x8A2B20) : Theme.SIDEBAR;
            RoundButton b = new RoundButton(buttons[i], fill, fg);
            b.setFont(Theme.font(Font.BOLD, 12));
            b.setMargin(new Insets(8, 22, 8, 22));
            b.addActionListener(e -> {
                if (idx == 0 && check != null) {
                    String err = check.run();
                    if (err != null) {
                        error.setText("<html><div style='width:320px;text-align:center'>" + err + "</div></html>");
                        pack();
                        return;
                    }
                }
                result = idx;
                dispose();
            });
            if (i == 0) getRootPane().setDefaultButton(b);
            bar.add(b);
        }
        p.add(bar, BorderLayout.SOUTH);
        setContentPane(p);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        setResizable(false);
        pack();
        setLocationRelativeTo(owner);
    }

    private static Window windowOf(Component c) {
        if (c instanceof Window) return (Window) c;
        return c == null ? null : SwingUtilities.getWindowAncestor(c);
    }

    // ------------------------------------------------------------------ building blocks
    /** Grey rounded-look text field like the login fields. */
    public static JTextField field(String text) {
        JTextField f = new JTextField(text);
        f.setBackground(new Color(0xE8E8E8));
        f.setBorder(new EmptyBorder(8, 10, 8, 10));
        f.setPreferredSize(new Dimension(300, 34));
        return f;
    }

    public static void styleCombo(JComboBox<?> c) {
        c.setBackground(new Color(0xE8E8E8));
        c.setPreferredSize(new Dimension(300, 34));
    }

    public static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.PLAIN, 11));
        l.setForeground(Theme.TEXT);
        return l;
    }

    /** Label (left) + component (right) rows, like the login form. */
    public static JPanel rows(String[] labels, JComponent[] comps) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        for (int i = 0; i < labels.length; i++) {
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(6, 6, 6, 6);
            g.anchor = GridBagConstraints.WEST;
            g.gridy = i;
            g.gridx = 0;
            p.add(label(labels[i]), g);
            g.gridx = 1;
            p.add(comps[i], g);
        }
        return p;
    }

    /** Styled right-click / "..." menu. */
    public static JPopupMenu menu() {
        JPopupMenu m = new JPopupMenu();
        m.setBackground(Color.WHITE);
        m.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        return m;
    }

    public static JMenuItem item(String text) {
        JMenuItem i = new JMenuItem(text);
        i.setBackground(Color.WHITE);
        i.setForeground(Theme.TEXT);
        i.setFont(Theme.font(Font.PLAIN, 12));
        i.setBorder(new EmptyBorder(6, 14, 6, 14));
        return i;
    }

    // ------------------------------------------------------------------ ready-made pop-ups
    /** Shows custom content with the given buttons; returns the index pressed (-1 if closed). */
    public static int choice(Component owner, String title, JComponent body, String[] buttons, Check check) {
        Popup p = new Popup(windowOf(owner), title, body, buttons, check);
        p.setVisible(true);
        return p.result;
    }

    private static JComponent text(String t) {
        JLabel l = new JLabel("<html><div style='width:320px;text-align:center'>" + t + "</div></html>", SwingConstants.CENTER);
        l.setFont(Theme.font(Font.PLAIN, 13));
        l.setForeground(Theme.TEXT);
        return l;
    }

    public static void message(Component owner, String title, String text) {
        choice(owner, title, text(text), new String[]{"OK"}, null);
    }

    public static boolean confirm(Component owner, String title, String text, String yes) {
        return choice(owner, title, text(text), new String[]{yes, "Cancel"}, null) == 0;
    }

    /** Asks for one line of text; returns null if cancelled or empty. */
    public static String input(Component owner, String title, String prompt) {
        JTextField f = field("");
        JPanel body = rows(new String[]{prompt}, new JComponent[]{f});
        if (choice(owner, title, body, new String[]{"OK", "Cancel"}, null) != 0) return null;
        String s = f.getText().trim();
        return s.isEmpty() ? null : s;
    }

    /** Form with an OK button that stays open while the check returns an error. */
    public static boolean form(Component owner, String title, JComponent body, String ok, Check check) {
        return choice(owner, title, body, new String[]{ok, "Cancel"}, check) == 0;
    }

    /** Non-blocking "please wait" pop-up in the same style. Call dispose() on it when the work is done. */
    public static JDialog busy(Component owner, String title, String text) {
        JDialog d = new JDialog(windowOf(owner), title, Dialog.ModalityType.MODELESS);
        d.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        JPanel p = new JPanel(new BorderLayout(0, 14));
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(24, 40, 24, 40));
        JLabel t = new JLabel(title, SwingConstants.CENTER);
        t.setFont(Theme.font(Font.BOLD, 26));
        p.add(t, BorderLayout.NORTH);
        p.add(text(text), BorderLayout.CENTER);
        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(true);
        bar.setForeground(Theme.BAR_DARK);
        p.add(bar, BorderLayout.SOUTH);
        d.setContentPane(p);
        d.setResizable(false);
        d.pack();
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
        return d;
    }

    public static void list(Component owner, String title, String[] lines) {
        JList<String> list = new JList<>(lines);
        list.setFont(Theme.font(Font.PLAIN, 12));
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(380, 220));
        choice(owner, title, sp, new String[]{"Close"}, null);
    }
}
