package components;

import javax.swing.JButton;
import java.awt.*;

/** A flat button with rounded corners and a changeable fill colour. */
public class RoundButton extends JButton {
    private Color fill;

    public RoundButton(String text, Color fill, Color textColor) {
        super(text);
        this.fill = fill;
        setForeground(textColor);
        setFont(Theme.font(Font.BOLD, 11));
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setMargin(new Insets(6, 12, 6, 12));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public void setFill(Color c) {
        this.fill = c;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(isEnabled() ? fill : Theme.BAR_EMPTY);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
        g2.dispose();
        super.paintComponent(g);
    }
}
