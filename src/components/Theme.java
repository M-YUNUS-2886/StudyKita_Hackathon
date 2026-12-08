package components;

import java.awt.Color;
import java.awt.Font;

/** Shared colours and fonts so every screen matches the StudyKita design. */
public final class Theme {
    public static final Color SIDEBAR = new Color(0x1B4332);
    public static final Color SIDEBAR_DARK = new Color(0x153A2A);
    public static final Color SIDEBAR_CARD = new Color(0x2D5A45);
    public static final Color LIME = new Color(0xDDEB9D);
    public static final Color PAGE = new Color(0xF4F5EF);
    public static final Color SAGE = new Color(0xE8EDDC);
    public static final Color TEXT = new Color(0x1B2B22);
    public static final Color MUTED = new Color(0x7A857E);
    public static final Color BORDER = new Color(0xE3E7DE);
    public static final Color BAR_LIGHT = new Color(0xC5CF9F);
    public static final Color BAR_DARK = new Color(0x2D6A4F);
    public static final Color BAR_EMPTY = new Color(0xF0F1EA);
    public static final Color TEAL = new Color(0x7FE0E6);

    private Theme() { }

    public static Font font(int style, int size) {
        return new Font("SansSerif", style, size);
    }
}
