package components;

import java.awt.*;

/**
 * Lays a row of cells out in columns whose widths are a fixed share of the row's width.
 * Unlike GridBagLayout, the column widths do NOT depend on what each cell contains, so every
 * row (and the header row) that uses the same weights gets exactly the same column positions.
 */
public class WeightedRowLayout implements LayoutManager {
    private final double[] weights;
    private final Insets cell;

    public WeightedRowLayout(double[] weights, Insets cellInsets) {
        this.weights = weights.clone();
        this.cell = cellInsets;
    }

    @Override public void addLayoutComponent(String name, Component c) { }
    @Override public void removeLayoutComponent(Component c) { }

    @Override
    public Dimension preferredLayoutSize(Container p) {
        int w = 0, h = 0;
        for (Component c : p.getComponents()) {
            Dimension d = c.getPreferredSize();
            w += d.width + cell.left + cell.right;
            h = Math.max(h, d.height);
        }
        Insets in = p.getInsets();
        return new Dimension(w + in.left + in.right, h + cell.top + cell.bottom + in.top + in.bottom);
    }

    @Override
    public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }

    @Override
    public void layoutContainer(Container p) {
        Component[] cs = p.getComponents();
        Insets in = p.getInsets();
        int total = p.getWidth() - in.left - in.right;
        int height = p.getHeight() - in.top - in.bottom;
        double sum = 0;
        for (int i = 0; i < cs.length && i < weights.length; i++) sum += weights[i];
        if (sum <= 0) return;
        double x = in.left;
        for (int i = 0; i < cs.length && i < weights.length; i++) {
            double colW = total * weights[i] / sum;
            int left = (int) Math.round(x);
            int right = (int) Math.round(x + colW);
            int w = Math.max(0, right - left - cell.left - cell.right);
            int ph = cs[i].getPreferredSize().height;
            int h = Math.min(ph, Math.max(0, height - cell.top - cell.bottom));
            int y = in.top + cell.top + Math.max(0, (height - cell.top - cell.bottom - h) / 2);
            cs[i].setBounds(left + cell.left, y, w, h);
            x += colW;
        }
    }
}
