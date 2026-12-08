package components;

import javax.swing.JPanel;
import java.awt.*;

/** A JPanel with rounded corners and a thin border, used for every card. */
public class RoundPanel extends JPanel {
    private final Color fill;
    private final int arc;
    private Color borderColor = Theme.BORDER;

    public RoundPanel(Color fill, int arc) {
        this.fill = fill;
        this.arc = arc;
        setOpaque(false);
    }

    /** Removes the thin outline (used on dark backgrounds). */
    public RoundPanel noBorder() {
        borderColor = null;
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(fill);
        g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
        if (borderColor != null) {
            g2.setColor(borderColor);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
        }
        g2.dispose();
        super.paintComponent(g);
    }
}
