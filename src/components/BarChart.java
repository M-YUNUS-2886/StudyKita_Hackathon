package components;

import javax.swing.JComponent;
import java.awt.*;

/** Custom-painted weekly "study rhythm" chart (Mon-Sun), today's bar highlighted. */
public class BarChart extends JComponent {
    private static final int GOAL_PER_DAY = 120;   // 14 hours per week = 120 min per day
    private final int[] minutes;
    private final int todayIndex;

    public BarChart(int[] minutes, int todayIndex) {
        this.minutes = minutes;
        this.todayIndex = todayIndex;
        setPreferredSize(new Dimension(300, 130));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        String[] days = {"M", "T", "W", "T", "F", "S", "S"};
        int n = 7, gap = 10, labelH = 18;
        int chartH = getHeight() - labelH;
        int bw = (getWidth() - gap * (n - 1)) / n;
        g2.setFont(Theme.font(Font.PLAIN, 10));
        FontMetrics fm = g2.getFontMetrics();
        for (int i = 0; i < n; i++) {
            int x = i * (bw + gap);
            g2.setColor(Theme.BAR_EMPTY);
            g2.fillRoundRect(x, 0, bw, chartH, 10, 10);
            double frac = Math.min(1.0, minutes[i] / (double) GOAL_PER_DAY);
            int fh = (int) (chartH * frac);
            if (minutes[i] > 0 && fh < 6) fh = 6;
            if (fh > 0) {
                g2.setColor(i == todayIndex ? Theme.BAR_DARK : Theme.BAR_LIGHT);
                g2.fillRoundRect(x, chartH - fh, bw, fh, 10, 10);
            }
            g2.setColor(Theme.MUTED);
            g2.drawString(days[i], x + (bw - fm.stringWidth(days[i])) / 2, getHeight() - 4);
        }
        g2.dispose();
    }
}
