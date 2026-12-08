package ui;

import model.*;
import data.*;
import ai.*;
import practice.*;
import components.*;
import music.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

/**
 * The StudyKita window. Logged out: "Please Log In" page. Student: dashboard, subjects, study tasks,
 * teachers / friends / group chats. Teacher: dashboard (submissions), classes, students chat.
 * Every page is rebuilt from StudyManager's arrays; changes are saved to the .txt files.
 */
public class AppFrame extends JFrame {
    private static final String[] STUDENT_NAV = {"Dashboard", "My subjects", "Study tasks", "Teachers",
            "Friends", "Group messages"};
    private static final String[] TEACHER_NAV = {"Dashboard", "My Classes", "Students"};
    private static final int WEEKLY_GOAL_HOURS = 14;
    private static final DateTimeFormatter DUE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final StudyManager manager;
    private final FileManager files;
    private final AIHelper ai;
    private User user = null;                       // null while logged out

    private String[] nav = STUDENT_NAV;
    private RoundButton[] navButtons = new RoundButton[0];
    private CardLayout cards = new CardLayout();
    private JPanel pages = new JPanel(cards);
    private String currentPage = STUDENT_NAV[0];
    private String searchText = "";
    private String homeworkTab = "Upcoming";
    private String taskTab = "Today";
    private String selectedChat = null;             // chat key of the open conversation
    private Chapter openChapter = null;             // chapter page shown in the main frame
    private PracticeView practice = null;           // practice tests / flashcards (students only)
    private boolean listExpanded = true;            // chat list drawer open or collapsed
    private JTextField chatInput;
    private final SpotifyPlayer spotify;

    private JTextArea chat;
    private JTextField aiInput;
    private RoundButton aiSend;
    private String transcript = "";

    public AppFrame(StudyManager manager, FileManager files, AIHelper ai) {
        super("StudyKita");
        this.manager = manager;
        this.files = files;
        this.ai = ai;
        this.spotify = new SpotifyPlayer(this);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                files.saveAll(manager);
                System.exit(0);
            }
        });
        setSize(1320, 820);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        rebuildAll();
    }

    // =====================================================================
    // login state
    // =====================================================================
    public void promptLogin() { openAuth(false); }

    private void openAuth(boolean register) {
        User u = AuthDialog.show(this, manager, files, register);
        if (u != null) {
            user = u;
            rebuildAll();
        }
    }

    private void logout() {
        files.saveAll(manager);
        user = null;
        rebuildAll();
    }

    // =====================================================================
    // small helpers
    // =====================================================================
    private JLabel label(String text, int style, int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(style, size));
        l.setForeground(color);
        return l;
    }

    private JPanel vbox() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        return p;
    }

    private <T extends JComponent> T left(T c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private JPanel flow(JComponent c) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        p.setOpaque(false);
        p.add(c);
        return p;
    }

    private void save() { files.saveAll(manager); }
    private void info(String msg) { Popup.message(this, "StudyKita", msg); }
    private String clean(String s) { return s.replace('|', '/').trim(); }
    private boolean isTeacher() { return user != null && user.isTeacher(); }

    private String greeting() {
        int h = LocalTime.now().getHour();
        return h < 12 ? "Good Morning" : (h < 18 ? "Good Afternoon" : "Good Evening");
    }

    private String courseTitle(String code) {
        Course c = manager.findCourse(code);
        return c == null ? code : c.getTitle();
    }

    private String teacherSubtitle(User t) {
        if (t.hasField()) return t.getFieldOfStudy() + " Teacher";
        for (int i = 0; i < manager.getCourseCount(); i++) {
            if (manager.getCourse(i).getTeacherId() == t.getId()) return manager.getCourse(i).getTitle() + " Teacher";
        }
        return "Teacher";
    }

    private String dmKey(int a, int b) { return "dm:" + Math.min(a, b) + "-" + Math.max(a, b); }

    private String dateHeading(LocalDate today) {
        return today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)).toUpperCase();
    }

    private String hoursMinutes(int mins) {
        return mins >= 60 ? (mins / 60) + "h " + (mins % 60 == 0 ? "" : (mins % 60) + "m") : mins + "m";
    }

    /** Text field that shows grey hint text while empty. */
    public static class HintField extends JTextField {
        private final String hint;
        public HintField(String hint) { this.hint = hint; }
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getText().isEmpty() && !isFocusOwner()) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(Theme.MUTED);
                g2.setFont(getFont());
                g2.drawString(hint, getInsets().left, (getHeight() + g2.getFontMetrics().getAscent()) / 2 - 2);
                g2.dispose();
            }
        }
    }

    /** Round avatar with initials; optional ring marks the open chat. */
    private static class Avatar extends JComponent {
        private static final Color[] PASTELS = {new Color(0xF0DFC8), new Color(0xDDEBC0), new Color(0xD7E8DF), new Color(0xE4DDF3)};
        private final String initials;
        private final Color fill;
        private final boolean ring;
        Avatar(String name, int size, boolean ring) {
            String n = name.startsWith("Teacher ") ? name.substring(8) : name;
            String[] w = n.trim().split("\\s+");
            String s = w[0].substring(0, 1).toUpperCase();
            if (w.length > 1) s += w[1].substring(0, 1).toUpperCase();
            this.initials = s;
            this.fill = PASTELS[Math.abs(n.hashCode()) % PASTELS.length];
            this.ring = ring;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
        }
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fillOval(2, 2, getWidth() - 5, getHeight() - 5);
            if (ring) {
                g2.setColor(Theme.LIME);
                g2.setStroke(new BasicStroke(2f));
                g2.drawOval(1, 1, getWidth() - 3, getHeight() - 3);
            }
            g2.setColor(Theme.SIDEBAR);
            g2.setFont(Theme.font(Font.BOLD, Math.max(10, getWidth() / 3)));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(initials, (getWidth() - fm.stringWidth(initials)) / 2,
                    (getHeight() + fm.getAscent()) / 2 - 2);
            g2.dispose();
        }
    }

    /** Scroll-pane body that follows the viewport width so content never scrolls sideways. */
    private static class ScrollBody extends JPanel implements Scrollable {
        ScrollBody() {
            super(new BorderLayout());
            setBackground(Theme.PAGE);
        }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 80; }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private JScrollPane wrap(JComponent content) {
        ScrollBody body = new ScrollBody();
        body.add(content, BorderLayout.NORTH);
        JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    /** Weighted row so headers and rows line up. */
    private JPanel grid(double[] w, JComponent... cs) {
        JPanel r = new JPanel(new WeightedRowLayout(w, new Insets(8, 4, 8, 4)));
        r.setOpaque(false);
        for (int i = 0; i < cs.length; i++) r.add(cs[i]);
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
        return r;
    }
    
    private JComponent separator() {
        JSeparator s = new JSeparator();
        s.setForeground(Theme.BORDER);
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 2));
        return left(s);
    }

    private RoundPanel card() {
        RoundPanel c = new RoundPanel(Color.WHITE, 18);
        c.setLayout(new BorderLayout());
        c.setBorder(new EmptyBorder(16, 18, 16, 18));
        return c;
    }

    private void listDialog(String title, String[] lines) {
        Popup.list(this, title, lines);
    }

    // =====================================================================
    // frame structure
    // =====================================================================
    /** Rebuilds sidebar, top bar, pages and AI panel (after log in / log out). */
    private void rebuildAll() {
        nav = isTeacher() ? TEACHER_NAV : STUDENT_NAV;
        navButtons = new RoundButton[nav.length];
        currentPage = nav[0];
        selectedChat = null;
        openChapter = null;
        if (practice != null) practice.close();
        practice = (user != null && user.isStudent()) ? new PracticeView(this, ai, manager, user, this::refreshAll) : null;
        listExpanded = true;
        searchText = "";
        homeworkTab = "Upcoming";
        taskTab = "Today";
        cards = new CardLayout();
        pages = new JPanel(cards);
        pages.setBackground(Theme.PAGE);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Color.WHITE);
        root.add(buildSidebar(), BorderLayout.WEST);
        JPanel center = new JPanel(new BorderLayout());
        center.setBackground(Color.WHITE);
        center.add(buildTopBar(), BorderLayout.NORTH);
        center.add(pages, BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);
        root.add(buildAiPanel(), BorderLayout.EAST);
        setContentPane(root);
        refreshAll();
        revalidate();
        repaint();
    }

    private void showPage(String name) {
        if (practice != null) practice.close();
        currentPage = name;
        selectedChat = null;
        openChapter = null;
        listExpanded = true;
        refreshAll();
    }

    private void updateNav() {
        for (int i = 0; i < nav.length; i++) {
            boolean sel = nav[i].equals(currentPage);
            navButtons[i].setFill(sel ? Theme.LIME : Theme.SIDEBAR);
            navButtons[i].setForeground(sel ? Theme.SIDEBAR : Color.WHITE);
        }
    }

    /** Rebuilds the page area from the current data. */
    private void refreshAll() {
        pages.removeAll();
        for (int i = 0; i < nav.length; i++) pages.add(buildPage(nav[i]), nav[i]);
        cards.show(pages, currentPage);
        updateNav();
        pages.revalidate();
        pages.repaint();
    }

    private JComponent buildPage(String name) {
        if (user == null) return wrap(buildLoggedOut());
        if (user.isTeacher()) {
            if (name.equals("Dashboard")) return wrap(buildTeacherDashboard());
            if (name.equals("My Classes")) return wrap(openChapter != null ? buildChapterPage() : buildMyClasses());
            return buildChatSection("Students");
        }
        switch (name) {
            case "Dashboard": return wrap(buildStudentDashboard());
            case "My subjects":
                if (practice != null && practice.isOpen()) return wrap(practice.build());
                return wrap(openChapter != null ? buildChapterPage() : buildSubjects());
            case "Study tasks": return wrap(buildStudyTasks());
            case "Teachers": return buildChatSection("Teachers");
            case "Friends": return buildChatSection("Friends");
            case "Group messages": return buildChatSection("Group messages");
            default: return wrap(buildComingSoon(name));
        }
    }

    // =====================================================================
    // sidebar & top bar
    // =====================================================================
    private JComponent buildSidebar() {
        JPanel s = new JPanel();
        s.setLayout(new BoxLayout(s, BoxLayout.Y_AXIS));
        s.setBackground(Theme.SIDEBAR);
        s.setBorder(new EmptyBorder(18, 14, 14, 14));
        s.setPreferredSize(new Dimension(230, 0));

        s.add(left(label("StudyKita", Font.BOLD, 20, Color.WHITE)));
        s.add(left(label("LEARN A LITTLE. GROW A LOT.", Font.PLAIN, 9, new Color(0xB7C9BC))));
        s.add(Box.createVerticalStrut(22));
        s.add(left(label("WORKSPACE", Font.PLAIN, 10, new Color(0xB7C9BC))));
        s.add(Box.createVerticalStrut(6));
        for (int i = 0; i < nav.length; i++) {
            final String name = nav[i];
            RoundButton b = new RoundButton(name, Theme.SIDEBAR, Color.WHITE);
            b.setHorizontalAlignment(SwingConstants.LEFT);
            b.setMargin(new Insets(9, 14, 9, 14));
            b.setFont(Theme.font(Font.PLAIN, 13));
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
            b.setAlignmentX(Component.LEFT_ALIGNMENT);
            b.addActionListener(e -> {
                if (practice != null && practice.testRunning() && !Popup.confirm(this, "Leave Test",
                        "Your test is still running. Leave and lose your answers?", "Leave")) return;
                showPage(name);
            });
            navButtons[i] = b;
            s.add(b);
            s.add(Box.createVerticalStrut(3));
        }
        s.add(Box.createVerticalGlue());
        s.add(left(buildSpotifyCard()));
        s.add(Box.createVerticalStrut(14));
        s.add(left(label(isTeacher() ? "Teacher workspace" : "Student workspace", Font.PLAIN, 11, new Color(0xB7C9BC))));
        s.add(Box.createVerticalStrut(10));
        s.add(left(label("Bug Sprayers FOP Hackathon Project", Font.PLAIN, 12, Color.WHITE)));
        return s;
    }

    private JComponent buildSpotifyCard() {
        return spotify.getComponent();
    }

        private JComponent buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Color.WHITE);
        bar.setBorder(new EmptyBorder(12, 24, 12, 24));

        final JPanel chip = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        chip.setOpaque(false);
        JPanel names = vbox();
        if (user == null) {
            names.add(label("Logged Out", Font.BOLD, 12, Theme.TEXT));
            names.add(label("Please Log In", Font.PLAIN, 10, Theme.MUTED));
        } else {
            names.add(label(user.getFullName(), Font.BOLD, 12, Theme.TEXT));
            names.add(label(user.isTeacher() ? teacherSubtitle(user) : user.getFormLevel() + " student", Font.PLAIN, 10, Theme.MUTED));
        }
        chip.add(names);
        chip.add(label(">", Font.BOLD, 12, Theme.MUTED));
        chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        final JPopupMenu menu = Popup.menu();
        if (user == null) {
            JMenuItem in = Popup.item("Log in");
            in.addActionListener(e -> openAuth(false));
            JMenuItem reg = Popup.item("Register");
            reg.addActionListener(e -> openAuth(true));
            menu.add(in);
            menu.add(reg);
        } else {
            JMenuItem out = Popup.item("Log out");
            out.addActionListener(e -> logout());
            menu.add(out);
        }
        chip.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) { menu.show(chip, 0, chip.getHeight()); }
        });
        bar.add(chip, BorderLayout.EAST);
        return bar;
    }
    // =====================================================================
    // logged-out page
    // =====================================================================
    private JComponent buildLoggedOut() {
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(24, 28, 28, 28));
        p.add(left(label(dateHeading(LocalDate.now()), Font.PLAIN, 11, Theme.MUTED)));
        p.add(Box.createVerticalStrut(10));
        p.add(left(new JLabel("<html><div style='font-family:SansSerif;font-size:34px;font-weight:bold;color:#1B4332'>"
                + "Please Log In / Sign<br>Up to Continue</div></html>")));
        p.add(Box.createVerticalStrut(18));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        btns.setOpaque(false);
        RoundButton in = new RoundButton("Log in", Theme.SIDEBAR, Color.WHITE);
        in.addActionListener(e -> openAuth(false));
        RoundButton reg = new RoundButton("Register", Theme.LIME, Theme.SIDEBAR);
        reg.addActionListener(e -> openAuth(true));
        btns.add(in);
        btns.add(reg);
        p.add(left(btns));
        return p;
    }

    private JComponent buildComingSoon(String title) {
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        p.add(pageHeader(title, "Coming soon in a future version of StudyKita.", null));
        return p;
    }

    private JPanel pageHeader(String title, String subtitle, JComponent action) {
        JPanel h = new JPanel(new BorderLayout());
        h.setOpaque(false);
        JPanel l = vbox();
        l.add(left(label(title, Font.BOLD, 26, Theme.SIDEBAR)));
        l.add(left(label(subtitle, Font.PLAIN, 12, Theme.MUTED)));
        h.add(l, BorderLayout.WEST);
        if (action != null) h.add(action, BorderLayout.EAST);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        h.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        return h;
    }

    private RoundButton exportButton() {
        RoundButton b = new RoundButton("Export report", Color.WHITE, Theme.TEXT);
        b.addActionListener(e -> {
            if (files.exportReport(manager.buildReport(user))) info("Report saved to " + FileManager.REPORT_FILE);
        });
        return b;
    }

    // =====================================================================
    // STUDENT: dashboard
    // =====================================================================
    private JComponent buildStudentDashboard() {
        LocalDate today = LocalDate.now();
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel hl = vbox();
        hl.add(left(label(dateHeading(today), Font.PLAIN, 11, Theme.MUTED)));
        hl.add(Box.createVerticalStrut(6));
        hl.add(left(label(greeting() + ", " + user.shortName(), Font.BOLD, 28, Theme.SIDEBAR)));
        hl.add(left(label("A little progress every day adds up. Let's make today count.", Font.PLAIN, 12, Theme.MUTED)));
        header.add(hl, BorderLayout.WEST);
        JPanel hr = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        hr.setOpaque(false);
        hr.add(exportButton());
        header.add(hr, BorderLayout.EAST);
        p.add(left(header));
        p.add(Box.createVerticalStrut(18));

        JPanel cols = new JPanel(new GridLayout(1, 2, 16, 0));
        cols.setOpaque(false);
        JPanel leftCol = vbox();
        leftCol.add(rhythmCard(today));
        leftCol.add(Box.createVerticalStrut(16));
        leftCol.add(tasksCompletedCard());
        cols.add(leftCol);
        cols.add(streakCard(today));
        p.add(left(cols));
        p.add(Box.createVerticalStrut(24));
        p.add(left(homeworkSection(today)));
        return p;
    }

    private RoundPanel rhythmCard(LocalDate today) {
        int[] mins = new int[7];
        int total = 0;
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1);
        for (int i = 0; i < 7; i++) {
            mins[i] = manager.minutesOnDate(user.getId(), monday.plusDays(i).toString());
            total += mins[i];
        }
        int pct = Math.min(100, total * 100 / (WEEKLY_GOAL_HOURS * 60));
        RoundPanel c = card();
        c.setLayout(new BorderLayout(0, 8));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(label("Your study rhythm", Font.BOLD, 14, Theme.TEXT), BorderLayout.WEST);
        top.add(label("This week", Font.PLAIN, 10, Theme.MUTED), BorderLayout.EAST);
        c.add(top, BorderLayout.NORTH);
        JPanel mid = vbox();
        mid.add(left(new JLabel("<html><b style='font-size:24px;color:#1B4332'>" + String.format("%.1f", total / 60.0)
                + "</b> <span style='color:#7A857E'>/ " + WEEKLY_GOAL_HOURS + " hrs</span></html>")));
        mid.add(left(label(pct + "% of your weekly goal", Font.PLAIN, 11, Theme.MUTED)));
        mid.add(Box.createVerticalStrut(8));
        mid.add(left(label("MINUTES PER DAY", Font.PLAIN, 9, Theme.MUTED)));
        mid.add(Box.createVerticalStrut(4));
        mid.add(left(new BarChart(mins, today.getDayOfWeek().getValue() - 1)));
        c.add(mid, BorderLayout.CENTER);
        return c;
    }

    private RoundPanel tasksCompletedCard() {
        int done = manager.completedCount(user.getId());
        int all = manager.totalCount(user.getId());
        RoundPanel c = card();
        JPanel in = vbox();
        in.add(left(label("Tasks completed", Font.PLAIN, 11, Theme.MUTED)));
        in.add(left(new JLabel("<html><b style='font-size:22px;color:#1B4332'>" + done + " of " + all + "</b></html>")));
        in.add(left(label((all - done) + " more steps forward", Font.PLAIN, 10, Theme.BAR_DARK)));
        c.add(in, BorderLayout.CENTER);
        return c;
    }

    /** Streak + leaderboard of you and your friends (selection sort over plain arrays). */
    private RoundPanel streakCard(LocalDate today) {
        RoundPanel c = card();
        JPanel in = vbox();
        in.add(left(label("Your current streak", Font.PLAIN, 11, Theme.MUTED)));
        in.add(left(new JLabel("<html><b style='font-size:24px;color:#1B4332'>" + manager.streak(user.getId(), today)
                + " days</b></html>")));
        in.add(left(label("Keep your momentum", Font.PLAIN, 10, Theme.BAR_DARK)));
        in.add(Box.createVerticalStrut(14));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(label("Friends leaderboard", Font.BOLD, 13, Theme.TEXT), BorderLayout.WEST);
        head.add(label("STREAK", Font.PLAIN, 9, Theme.MUTED), BorderLayout.EAST);
        in.add(left(head));
        in.add(Box.createVerticalStrut(6));

        User[] fr = manager.friendsOf(user.getId());
        User[] who = new User[fr.length + 1];
        int[] st = new int[who.length];
        who[0] = user;
        for (int i = 0; i < fr.length; i++) who[i + 1] = fr[i];
        for (int i = 0; i < who.length; i++) st[i] = manager.streak(who[i].getId(), today);
        for (int i = 0; i < who.length - 1; i++) {
            int best = i;
            for (int j = i + 1; j < who.length; j++) if (st[j] > st[best]) best = j;
            int ts = st[i]; st[i] = st[best]; st[best] = ts;
            User tu = who[i]; who[i] = who[best]; who[best] = tu;
        }
        for (int i = 0; i < Math.min(5, who.length); i++) {
            boolean me = who[i].getId() == user.getId();
            in.add(left(leaderboardRow(i + 1, me ? "You" : who[i].getFullName(), st[i], me)));
            in.add(Box.createVerticalStrut(4));
        }
        c.add(in, BorderLayout.NORTH);
        return c;
    }

    private JPanel leaderboardRow(int rank, String name, int days, boolean me) {
        RoundPanel r = new RoundPanel(me ? Theme.LIME : Color.WHITE, 10).noBorder();
        r.setLayout(new BorderLayout());
        r.setBorder(new EmptyBorder(5, 8, 5, 10));
        JPanel l = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        l.setOpaque(false);
        RoundPanel chip = new RoundPanel(me ? new Color(0xC9DC7A) : Theme.PAGE, 8).noBorder();
        chip.setLayout(new GridBagLayout());
        chip.add(label("" + rank, Font.BOLD, 10, Theme.TEXT));
        chip.setPreferredSize(new Dimension(22, 22));
        l.add(chip);
        l.add(label(name, me ? Font.BOLD : Font.PLAIN, 12, Theme.TEXT));
        r.add(l, BorderLayout.WEST);
        r.add(label(days + " days", Font.PLAIN, 11, Theme.MUTED), BorderLayout.EAST);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        return r;
    }

    // ---------------- teacher-assigned homework table ----------------
    private boolean homeworkMatchesTab(Homework h, LocalDate today) {
        boolean sent = manager.isSubmitted(h.getId(), user.getId());
        if (homeworkTab.equals("Completed")) return sent;
        if (sent) return false;
        return homeworkTab.equals("Past Due") ? h.getDue().isBefore(today) : !h.getDue().isBefore(today);
    }

    private boolean textMatches(String... parts) {
        if (searchText.isEmpty()) return true;
        for (int i = 0; i < parts.length; i++) if (parts[i].toLowerCase().contains(searchText)) return true;
        return false;
    }

    private JComponent homeworkSection(LocalDate today) {
        JPanel sec = vbox();
        int due = 0;
        for (int i = 0; i < manager.getHomeworkCount(); i++) {
            Homework hw = manager.getHomework(i);
            if (manager.isEnrolled(hw.getCourseCode(), user.getId()) && !manager.isSubmitted(hw.getId(), user.getId())) due++;
        }
        sec.add(left(label("Homework", Font.BOLD, 20, Theme.SIDEBAR)));
        sec.add(left(label(due + " homework due", Font.PLAIN, 11, Theme.MUTED)));
        sec.add(Box.createVerticalStrut(10));

        RoundPanel card = card();
        JPanel in = vbox();
        in.add(left(flow(tabBar(new String[]{"Upcoming", "Completed", "Past Due"}, homeworkTab, true))));
        in.add(Box.createVerticalStrut(10));
        double[] w = {0.40, 0.16, 0.14, 0.16, 0.05};
        in.add(left(grid(w, label("SUBJECT / HOMEWORK", Font.PLAIN, 9, Theme.MUTED), label("PROOF", Font.PLAIN, 9, Theme.MUTED),
                label("SUBMISSION", Font.PLAIN, 9, Theme.MUTED), label("DUE DATE", Font.PLAIN, 9, Theme.MUTED), new JLabel(""))));
        boolean any = false;
        for (int i = 0; i < manager.getHomeworkCount(); i++) {
            Homework h = manager.getHomework(i);
            if (!manager.isEnrolled(h.getCourseCode(), user.getId()) || !homeworkMatchesTab(h, today)
                    || !textMatches(h.getTitle(), courseTitle(h.getCourseCode()))) continue;
            in.add(separator());
            in.add(left(homeworkRow(h, today, w)));
            any = true;
        }
        if (!any) {
            in.add(Box.createVerticalStrut(14));
            in.add(left(label("Nothing here yet.", Font.PLAIN, 12, Theme.MUTED)));
        }
        card.add(in, BorderLayout.CENTER);
        sec.add(left(card));
        return sec;
    }

    /** Segmented tab buttons; homework==true changes homeworkTab, otherwise taskTab. */
    private JComponent tabBar(String[] names, String selected, boolean homework) {
        RoundPanel tabs = new RoundPanel(Theme.PAGE, 12).noBorder();
        tabs.setLayout(new FlowLayout(FlowLayout.LEFT, 4, 4));
        for (int i = 0; i < names.length; i++) {
            final String t = names[i];
            RoundButton b = new RoundButton(t, t.equals(selected) ? Color.WHITE : Theme.PAGE, Theme.TEXT);
            b.addActionListener(e -> {
                if (homework) homeworkTab = t; else taskTab = t;
                refreshAll();
            });
            tabs.add(b);
        }
        return tabs;
    }

    private JPanel homeworkRow(final Homework h, LocalDate today, double[] w) {
        final int sid = user.getId();
        final Submission sub = manager.findSubmission(h.getId(), sid);
        boolean sent = sub != null && sub.isSubmitted();
        String proof = sub == null ? "-" : sub.getProof();

        JPanel subject = vbox();
        subject.add(left(label(h.getTitle(), Font.BOLD, 13, Theme.TEXT)));
        subject.add(left(label(courseTitle(h.getCourseCode()) + " \u2022 " + h.getResource(), Font.PLAIN, 11, Theme.MUTED)));

        JPanel proofCell = vbox();
        if (!sent) {
            RoundButton imp = new RoundButton("Import +", Theme.TEAL, Theme.TEXT);
                        imp.addActionListener(e -> {
                JFileChooser fc = new JFileChooser();
                fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("PDF files", "pdf"));
                if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                    File f = fc.getSelectedFile();
                    try {
                        manager.saveProof(h.getId(), sid, files.storeSubmission(h.getId(), sid, f));
                    } catch (java.io.IOException ex) {
                        info("Could not save the file: " + ex.getMessage());
                        return;
                    }
                    save();
                    refreshAll();
                }
            });
            proofCell.add(left(imp));
        }
        if (!proof.equals("-")) proofCell.add(left(label(proofName(proof), Font.PLAIN, 9, new Color(0x1E8A92))));
        
        JComponent submit;
        if (sent) {
            submit = label("Submitted", Font.PLAIN, 11, Theme.BAR_DARK);
        } else {
            RoundButton send = new RoundButton("Send", Theme.LIME, Theme.SIDEBAR);
            send.addActionListener(e -> {
                Submission s = manager.findSubmission(h.getId(), sid);
                if ((s == null || s.getProof().equals("-"))
                        && !Popup.confirm(this, "Send Homework", "No proof imported. Send anyway?", "Send")) return;
                manager.submit(h.getId(), sid, LocalDate.now().toString());
                save();
                refreshAll();
            });
            submit = send;
        }
        Color dueColor = (!sent && h.getDue().isBefore(today)) ? new Color(0xB03A2E) : Theme.TEXT;
        JLabel due = label(h.getDue().format(DUE_FMT), Font.PLAIN, 11, dueColor);

        final RoundButton more = new RoundButton("...", Color.WHITE, Theme.TEXT);
        final JPopupMenu menu = Popup.menu();
        JMenuItem remove = Popup.item("Remove proof");
        remove.setEnabled(!sent && !proof.equals("-"));
        remove.addActionListener(e -> {
            manager.saveProof(h.getId(), sid, "-");
            save();
            refreshAll();
        });
        menu.add(remove);
        more.addActionListener(e -> menu.show(more, 0, more.getHeight()));
        return grid(w, subject, proofCell, flow(submit), due, flow(more));
    }

    // =====================================================================
    // STUDENT: subjects
    // =====================================================================
    private JComponent buildSubjects() {
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        p.add(left(label(dateHeading(LocalDate.now()), Font.PLAIN, 11, Theme.MUTED)));
        p.add(Box.createVerticalStrut(6));
        p.add(left(label(greeting() + ", " + user.shortName(), Font.BOLD, 28, Theme.SIDEBAR)));
        p.add(left(label("A little progress every day adds up. Let's make today count.", Font.PLAIN, 12, Theme.MUTED)));
        p.add(Box.createVerticalStrut(14));
        JPanel grid = new JPanel(new GridLayout(0, 2, 16, 16));
        grid.setOpaque(false);
        for (int i = 0; i < manager.getCourseCount(); i++) {
            final Course c = manager.getCourse(i);
            if (!manager.isEnrolled(c.getCode(), user.getId()) || !textMatches(c.getTitle(), c.getCode())) continue;
            RoundPanel card = card();
            card.setLayout(new BorderLayout(0, 8));
            JPanel top = vbox();
            top.add(left(label(c.getTitle(), Font.BOLD, 22, Theme.SIDEBAR)));
            User t = manager.findUserById(c.getTeacherId());
            top.add(left(label(t == null ? "No teacher yet" : t.displayName(), Font.PLAIN, 11, Theme.TEXT)));
            card.add(top, BorderLayout.NORTH);
            Chapter[] ch = manager.chaptersOf(c.getCode());
            JPanel tiles = new JPanel(new GridLayout(0, 3, 6, 6));
            tiles.setOpaque(false);
            for (int k = 0; k < Math.min(6, ch.length); k++) {
                RoundPanel tile = new RoundPanel(Theme.SIDEBAR, 8).noBorder();
                tile.setLayout(new BorderLayout());
                tile.setBorder(new EmptyBorder(8, 8, 8, 8));
                tile.add(new JLabel("<html><div style='width:80px;color:white;font-size:9px'><b>" + ch[k].getTitle()
                        + "</b></div></html>"), BorderLayout.CENTER);
                JPanel foot = new JPanel(new BorderLayout(0, 4));
                foot.setOpaque(false);
                foot.add(label(c.getForm() + " Chapter " + ch[k].getNumber(), Font.PLAIN, 8, new Color(0xB7C9BC)), BorderLayout.NORTH);
                RoundButton pr = new RoundButton("Practice", Theme.LIME, Theme.SIDEBAR);
                pr.setFont(Theme.font(Font.BOLD, 9));
                pr.setMargin(new Insets(2, 6, 2, 6));
                final Chapter practiceChap = ch[k];
                pr.addActionListener(e -> startPractice(practiceChap));
                foot.add(pr, BorderLayout.SOUTH);
                tile.add(foot, BorderLayout.SOUTH);
                final Chapter chap = ch[k];
                tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                tile.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        openChapter = chap;
                        refreshAll();
                    }
                });
                tiles.add(tile);
            }
            card.add(tiles, BorderLayout.CENTER);
            RoundButton all = new RoundButton("View All", Theme.SIDEBAR, Color.WHITE);
            all.addActionListener(e -> showChapters(c, false));
            JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            south.setOpaque(false);
            south.add(all);
            card.add(south, BorderLayout.SOUTH);
            grid.add(card);
        }
        if (grid.getComponentCount() % 2 == 1) grid.add(new JLabel(""));
        p.add(left(grid));
        return p;
    }

    /** Lists all chapters of a course; teachers can also add one. */
    private void showChapters(final Course c, boolean canAdd) {
        final Chapter[] ch = manager.chaptersOf(c.getCode());
        String[] lines = new String[ch.length];
        for (int i = 0; i < ch.length; i++) {
            lines[i] = "Chapter " + ch[i].getNumber() + " - " + ch[i].getTitle()
                    + (ch[i].hasSummary() ? "   [AI summary]" : (ch[i].hasSlides() ? "   [slides]" : ""));
        }
        final JList<String> list = new JList<>(lines);
        list.setFont(Theme.font(Font.PLAIN, 12));
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(400, 220));
        String[] buttons = canAdd ? new String[]{"Open chapter", "Add chapter", "Close"} : new String[]{"Open chapter", "Close"};
        Popup.Check check = () -> list.getSelectedIndex() < 0 ? "Select a chapter first." : null;
        int r = Popup.choice(this, c.getTitle() + " Chapters", sp, buttons, check);
        if (r == 0) {
            openChapter = ch[list.getSelectedIndex()];
            refreshAll();
        } else if (canAdd && r == 1) {
            showAddChapterDialog(c);
        }
    }

    /** Add Chapter: title plus optional lecture slides (PDF). Imported slides are summarised by the AI. */
    private void showAddChapterDialog(final Course c) {
        final JTextField title = Popup.field("");
        final File[] picked = {null};
        final JLabel fileLabel = Popup.label("No file chosen (optional)");
        RoundButton imp = new RoundButton("Import PDF", Theme.TEAL, Theme.TEXT);
        imp.addActionListener(e -> {
            File f = choosePdf();
            if (f != null) {
                picked[0] = f;
                fileLabel.setText(f.getName());
            }
        });
        JPanel filePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        filePanel.setOpaque(false);
        filePanel.add(imp);
        filePanel.add(fileLabel);
        JComponent body = Popup.rows(new String[]{"Chapter title", "Lecture slides (PDF)"}, new JComponent[]{title, filePanel});
        Popup.Check check = () -> clean(title.getText()).isEmpty() ? "Chapter title is required." : null;
        if (!Popup.form(this, "Add Chapter", body, "Add chapter", check)) return;
        try {
            Chapter ch = new Chapter(c.getCode(), manager.chapterCountFor(c.getCode()) + 1, clean(title.getText()));
            manager.addChapter(ch);
            if (picked[0] != null) {
                attachSlides(ch, picked[0]);
            } else {
                save();
                refreshAll();
            }
        } catch (IllegalArgumentException ex) {
            info(ex.getMessage());
        }
    }

    private File choosePdf() {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("PDF files", "pdf"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return null;
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase().endsWith(".pdf")) {
            info("Please choose a PDF file.");
            return null;
        }
        return f;
    }

    /** Copies the slides into slides/, saves the chapter, then asks the AI to summarise them. */
    private void attachSlides(Chapter ch, File pdf) {
        try {
            ch.setSlidesFile(files.storeSlides(ch.getCourseCode(), ch.getNumber(), pdf));
        } catch (java.io.IOException ex) {
            save();
            refreshAll();
            info("The chapter was saved, but the PDF could not be copied: " + ex.getMessage());
            return;
        }
        ch.setSummary("");
        save();
        refreshAll();
        summariseChapter(ch);
    }

    /**
     * Reads the chapter's slides (PdfText) and sends the text to AIHelper on a background thread.
     * The summary is saved with the chapter. If the AI is unavailable the slides are kept and the
     * teacher can press "Regenerate summary" later.
     */
    private void summariseChapter(final Chapter ch) {
        final JDialog busy = Popup.busy(this, "Summarising", "The AI is reading the slides for \"" + ch.getTitle() + "\"...");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                String text = PdfText.extract(new File(ch.getSlidesFile()));
                if (text.trim().length() < 40) throw new IllegalStateException("NO_TEXT");
                return ai.ask("You are a teaching assistant for Malaysian Form 4 students. Summarise the lecture slides "
                        + "of the chapter \"" + ch.getTitle() + "\" in simple English. Use 5 to 7 short bullet points "
                        + "starting with '- ', then one line starting with 'Key terms:' listing 3 to 5 terms. "
                        + "Keep it under 200 words.\n\nSlides text:\n" + text);
            }

            @Override
            protected void done() {
                busy.dispose();
                String title, msg;
                try {
                    ch.setSummary(get());
                    title = "Summary Ready";
                    msg = "The AI summary for \"" + ch.getTitle() + "\" is ready. Students can open the chapter to read it.";
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    title = "No Summary";
                    if (cause instanceof AIServiceException) {
                        msg = "The AI is unavailable (" + cause.getMessage() + "). The slides were saved. Open the chapter and press "
                                + "\"Regenerate summary\" when the AI works again.";
                    } else if (cause instanceof IllegalStateException) {
                        msg = "No readable text was found in this PDF (it may be scanned images). The slides were saved without a summary.";
                    } else {
                        msg = "The PDF could not be read: " + (cause == null ? "unknown error" : cause.getMessage());
                    }
                } catch (InterruptedException ex) {
                    title = "No Summary";
                    msg = "The request was interrupted.";
                }
                save();
                refreshAll();
                Popup.message(AppFrame.this, title, msg);
            }
        }.execute();
    }

    /** Opens the Practice menu (test / flashcards) for a chapter in the main frame. */
    private void startPractice(Chapter ch) {
        if (practice == null) return;
        openChapter = null;
        practice.open(ch);
    }

    private void openSlides(Chapter ch) {
        File f = new File(ch.getSlidesFile());
        if (!f.exists()) {
            info("The slides file could not be found: " + ch.getSlidesFile());
            return;
        }
        try {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(f);
            else info("Cannot open files on this computer.");
        } catch (Exception ex) {
            info("Could not open the PDF.");
        }
    }

    /** Turns the AI's plain/markdown text into tidy HTML for a label. */
    private String summaryHtml(String text) {
        String t = text.replace("**", "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        t = t.replaceAll("(?m)^#+\\s*", "").replaceAll("(?m)^[-*]\\s+", "\u2022 ");
        return "<html><div style='width:640px;font-family:SansSerif;font-size:13px;color:#1B2B22'>"
                + t.replace("\n", "<br>") + "</div></html>";
    }

    /** Chapter page in the main frame: what students read after clicking a chapter. */
    private JComponent buildChapterPage() {
        final Chapter ch = openChapter;
        final Course c = manager.findCourse(ch.getCourseCode());
        boolean owner = isTeacher() && c != null && c.getTeacherId() == user.getId();
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        RoundButton back = new RoundButton("<  Back", Theme.PAGE, Theme.TEXT);
        back.addActionListener(e -> {
            openChapter = null;
            refreshAll();
        });
        p.add(left(flow(back)));
        p.add(Box.createVerticalStrut(12));
        p.add(left(label((c == null ? "" : c.getTitle() + " " + c.getForm() + " \u2022 ") + "Chapter " + ch.getNumber(),
                Font.PLAIN, 11, Theme.MUTED)));
        p.add(left(label(ch.getTitle(), Font.BOLD, 28, Theme.SIDEBAR)));
        User t = c == null ? null : manager.findUserById(c.getTeacherId());
        if (t != null) p.add(left(label(t.displayName(), Font.PLAIN, 12, Theme.MUTED)));
        p.add(Box.createVerticalStrut(14));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        if (ch.hasSlides()) {
            RoundButton open = new RoundButton("Open slides (PDF)", Theme.LIME, Theme.SIDEBAR);
            open.addActionListener(e -> openSlides(ch));
            actions.add(open);
        }
        if (practice != null) {
            RoundButton pr = new RoundButton("Practice", Theme.BAR_DARK, Color.WHITE);
            pr.addActionListener(e -> startPractice(ch));
            actions.add(pr);
        }
        if (owner) {
            RoundButton replace = new RoundButton(ch.hasSlides() ? "Replace slides" : "Import slides", Theme.TEAL, Theme.TEXT);
            replace.addActionListener(e -> {
                File f = choosePdf();
                if (f != null) attachSlides(ch, f);
            });
            actions.add(replace);
            if (ch.hasSlides()) {
                RoundButton again = new RoundButton("Regenerate summary", Theme.BAR_DARK, Color.WHITE);
                again.addActionListener(e -> summariseChapter(ch));
                actions.add(again);
            }
        }
        p.add(left(actions));
        p.add(Box.createVerticalStrut(14));

        RoundPanel card = card();
        JPanel in = vbox();
        in.add(left(label("AI summary", Font.BOLD, 16, Theme.TEXT)));
        in.add(left(label("Made by AI from the teacher's slides. Check it against your textbook.", Font.PLAIN, 10, Theme.MUTED)));
        in.add(Box.createVerticalStrut(12));
        if (ch.hasSummary()) {
            in.add(left(new JLabel(summaryHtml(ch.getSummary()))));
        } else {
            in.add(left(label(owner ? "No summary yet. Import the lecture slides (PDF) and the AI will summarise them."
                    : "No summary yet. Your teacher has not added slides for this chapter.", Font.PLAIN, 12, Theme.MUTED)));
        }
        card.add(in, BorderLayout.CENTER);
        p.add(left(card));
        return p;
    }

    // =====================================================================
    // STUDENT: study tasks
    // =====================================================================
    private boolean taskMatchesTab(StudyItem it, LocalDate today) {
        switch (taskTab) {
            case "Today": return it.getDue().equals(today);
            case "Upcoming": return !it.isCompleted() && it.getDue().isAfter(today);
            case "Completed": return it.isCompleted();
            default: return !it.isCompleted() && it.getDue().isBefore(today);
        }
    }

    private JComponent buildStudyTasks() {
        LocalDate today = LocalDate.now();
        int done = manager.completedCount(user.getId());
        int all = manager.totalCount(user.getId());
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        p.add(left(label(dateHeading(today), Font.PLAIN, 11, Theme.MUTED)));
        p.add(Box.createVerticalStrut(6));
        p.add(left(label(done + " of " + all + " Tasks Done", Font.BOLD, 28, Theme.SIDEBAR)));
        p.add(left(label("A little progress every day adds up. Let's make today count.", Font.PLAIN, 12, Theme.MUTED)));
        p.add(Box.createVerticalStrut(18));

        int todayCount = 0, todayMins = 0;
        for (int i = 0; i < manager.getItemCount(); i++) {
            StudyItem it = manager.getItem(i);
            if (it.getOwnerId() == user.getId() && it.getDue().equals(today)) {
                todayCount++;
                todayMins += it.getDurationMinutes();
            }
        }
        RoundButton add = new RoundButton("+  Add task", Theme.BAR_DARK, Color.WHITE);
        add.addActionListener(e -> showAddTaskDialog());
        p.add(pageHeader("Today's study plan", todayCount + " tasks \u2022 " + hoursMinutes(todayMins) + " planned", add));
        p.add(Box.createVerticalStrut(10));

        RoundPanel card = card();
        JPanel in = vbox();
        in.add(left(flow(tabBar(new String[]{"Today", "Upcoming", "Completed", "Past Due"}, taskTab, false))));
        in.add(Box.createVerticalStrut(10));
        double[] w = {0.55, 0.18, 0.18, 0.05};
        in.add(left(grid(w, label("SUBJECT / TASK", Font.PLAIN, 9, Theme.MUTED), label("TYPE", Font.PLAIN, 9, Theme.MUTED),
                label("TIME", Font.PLAIN, 9, Theme.MUTED), new JLabel(""))));
        boolean any = false;
        for (int i = 0; i < manager.getItemCount(); i++) {
            StudyItem it = manager.getItem(i);
            if (it.getOwnerId() != user.getId() || !taskMatchesTab(it, today)
                    || !textMatches(it.getTopic(), courseTitle(it.getCourseCode()))) continue;
            in.add(separator());
            in.add(left(taskRow(it, w)));
            any = true;
        }
        if (!any) {
            in.add(Box.createVerticalStrut(14));
            in.add(left(label("No tasks here.", Font.PLAIN, 12, Theme.MUTED)));
        }
        card.add(in, BorderLayout.CENTER);
        p.add(left(card));
        return p;
    }

    private JPanel taskRow(final StudyItem it, double[] w) {
        final JCheckBox box = new JCheckBox();
        box.setOpaque(false);
        box.setSelected(it.isCompleted());
        box.addActionListener(e -> {
            if (box.isSelected()) manager.markComplete(it.getId(), user.getId(), LocalDate.now().toString());
            else manager.markIncomplete(it.getId(), user.getId());
            save();
            refreshAll();
        });
        String topic = it.isCompleted() ? "<html><strike>" + it.getTopic() + "</strike></html>" : it.getTopic();
        JPanel text = vbox();
        text.add(left(label(topic, Font.BOLD, 13, it.isCompleted() ? Theme.MUTED : Theme.TEXT)));
        text.add(left(label(courseTitle(it.getCourseCode()) + (it.getNote().equals("-") ? "" : " \u2022 " + it.getNote()),
                Font.PLAIN, 11, Theme.MUTED)));
        JPanel subject = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        subject.setOpaque(false);
        subject.add(box);
        subject.add(text);

        boolean reading = it.getType().equals("READING");
        RoundPanel pill = new RoundPanel(reading ? new Color(0xE3E9F7) : new Color(0xFBE9DC), 10).noBorder();
        pill.setLayout(new GridBagLayout());
        pill.add(label(reading ? "Reading" : "Practice", Font.BOLD, 10, reading ? new Color(0x3A56A5) : new Color(0xB4571E)));
        pill.setPreferredSize(new Dimension(70, 24));

        final RoundButton more = new RoundButton("...", Color.WHITE, Theme.TEXT);
        final JPopupMenu menu = Popup.menu();
        JMenuItem tip = Popup.item("Show study tip");
        tip.addActionListener(e -> info(it.getStudyTip()));
        JMenuItem del = Popup.item("Delete task");
        del.addActionListener(e -> {
            if (Popup.confirm(this, "Delete Task", "Delete \"" + it.getTopic() + "\"?", "Delete")) {
                manager.deleteItem(it.getId(), user.getId());
                save();
                refreshAll();
            }
        });
        menu.add(tip);
        menu.add(del);
        more.addActionListener(e -> menu.show(more, 0, more.getHeight()));
        return grid(w, subject, flow(pill), label(it.getDurationMinutes() + " min", Font.PLAIN, 11, Theme.TEXT), flow(more));
    }

    private StudyItem buildTask(JComboBox<String> course, JTextField topic, JTextField note, JTextField due,
                                JTextField mins, JComboBox<String> type, JTextField extra) {
        int m = Integer.parseInt(mins.getText().trim());
        int extraVal = Integer.parseInt(extra.getText().trim());
        String code = (String) course.getSelectedItem();
        int id = manager.nextItemId();
        return type.getSelectedIndex() == 0
                ? new ReadingTask(id, user.getId(), code, clean(topic.getText()), clean(note.getText()), m, false, due.getText(), "-", extraVal)
                : new PracticeTask(id, user.getId(), code, clean(topic.getText()), clean(note.getText()), m, false, due.getText(), "-", extraVal);
    }

    private void showAddTaskDialog() {
        int n = 0;
        for (int i = 0; i < manager.getCourseCount(); i++) if (manager.isEnrolled(manager.getCourse(i).getCode(), user.getId())) n++;
        if (n == 0) {
            info("You are not in any class yet. Ask your teacher to add you to one.");
            return;
        }
        String[] codes = new String[n];
        int k = 0;
        for (int i = 0; i < manager.getCourseCount(); i++) {
            if (manager.isEnrolled(manager.getCourse(i).getCode(), user.getId())) codes[k++] = manager.getCourse(i).getCode();
        }
        final JComboBox<String> course = new JComboBox<>(codes);
        Popup.styleCombo(course);
        final JTextField topic = Popup.field(""), note = Popup.field("Chapter 1"),
                due = Popup.field(LocalDate.now().toString()), mins = Popup.field("30"), extra = Popup.field("10");
        final JComboBox<String> type = new JComboBox<>(new String[]{"Reading (extra = pages)", "Practice (extra = questions)"});
        Popup.styleCombo(type);
        JComponent body = Popup.rows(new String[]{"Subject code", "Task", "Note (e.g. Chapter 2)", "Planned day (yyyy-MM-dd)",
                "Duration (minutes)", "Type", "Pages / questions"},
                new JComponent[]{course, topic, note, due, mins, type, extra});
        Popup.Check check = () -> {
            try {
                buildTask(course, topic, note, due, mins, type, extra);
                return null;
            } catch (NumberFormatException ex) {
                return "Duration and pages/questions must be whole numbers.";
            } catch (IllegalArgumentException ex) {
                return ex.getMessage();
            }
        };
        if (!Popup.form(this, "Add Study Task", body, "Add task", check)) return;
        manager.addItem(buildTask(course, topic, note, due, mins, type, extra));
        save();
        refreshAll();
    }

    // =====================================================================
    // TEACHER: dashboard (student submissions)
    // =====================================================================
    private JComponent buildTeacherDashboard() {
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel hl = vbox();
        hl.add(left(label(dateHeading(LocalDate.now()), Font.PLAIN, 11, Theme.MUTED)));
        hl.add(Box.createVerticalStrut(6));
        hl.add(left(label(greeting() + ", Teacher " + user.shortName(), Font.BOLD, 28, Theme.SIDEBAR)));
        hl.add(left(label("A little progress every day adds up. Let's make today count.", Font.PLAIN, 12, Theme.MUTED)));
        header.add(hl, BorderLayout.WEST);
        JPanel hr = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        hr.setOpaque(false);
        hr.add(exportButton());
        RoundButton give = new RoundButton("+  Give homework", Theme.BAR_DARK, Color.WHITE);
        give.addActionListener(e -> showGiveHomeworkDialog());
        hr.add(give);
        RoundButton sum = new RoundButton("AI class summary", Theme.SIDEBAR, Color.WHITE);
        sum.addActionListener(e -> askAI("Summarise my class progress",
                "You are advising a teacher. In under 120 words, summarise this class's homework submissions "
                        + "and suggest two actions:\n" + manager.buildReport(user)));
        hr.add(sum);
        header.add(hr, BorderLayout.EAST);
        p.add(left(header));
        p.add(Box.createVerticalStrut(18));
        p.add(left(label("Students Submissions", Font.BOLD, 20, Theme.SIDEBAR)));
        p.add(Box.createVerticalStrut(10));

        boolean any = false;
        for (int c = 0; c < manager.getCourseCount(); c++) {
            Course course = manager.getCourse(c);
            if (course.getTeacherId() != user.getId()) continue;
            any = true;
            RoundPanel card = card();
            JPanel in = vbox();
            in.add(left(label(course.toString(), Font.BOLD, 16, Theme.TEXT)));
            in.add(left(label(manager.homeworkCountFor(course.getCode()) + " homework given", Font.PLAIN, 11, Theme.MUTED)));
            in.add(Box.createVerticalStrut(8));
            double[] w = {0.50, 0.20, 0.25, 0.05};
            in.add(left(grid(w, label("SUBJECT / HOMEWORK", Font.PLAIN, 9, Theme.MUTED), label("SUBMITTED", Font.PLAIN, 9, Theme.MUTED),
                    label("DUE DATE", Font.PLAIN, 9, Theme.MUTED), new JLabel(""))));
            for (int i = 0; i < manager.getHomeworkCount(); i++) {
                final Homework h = manager.getHomework(i);
                if (!h.getCourseCode().equals(course.getCode()) || !textMatches(h.getTitle())) continue;
                in.add(separator());
                JPanel subject = vbox();
                subject.add(left(label(h.getTitle(), Font.BOLD, 13, Theme.TEXT)));
                subject.add(left(label(course.getTitle() + " \u2022 " + h.getResource(), Font.PLAIN, 11, Theme.MUTED)));
                final RoundButton more = new RoundButton("...", Color.WHITE, Theme.TEXT);
                final JPopupMenu menu = Popup.menu();
                JMenuItem view = Popup.item("View submissions");
                view.addActionListener(e -> showSubmissions(h));
                JMenuItem del = Popup.item("Delete homework");
                del.addActionListener(e -> {
                    if (Popup.confirm(this, "Delete Homework", "Delete \"" + h.getTitle() + "\" and its submissions?", "Delete")) {
                        manager.deleteHomework(h.getId());
                        save();
                        refreshAll();
                    }
                });
                menu.add(view);
                menu.add(del);
                more.addActionListener(e -> menu.show(more, 0, more.getHeight()));
                in.add(left(grid(w, subject, label(manager.submittedCount(h.getId()) + " / " + manager.enrolledCount(course.getCode()), Font.PLAIN, 12, Theme.TEXT),
                        label(h.getDue().format(DUE_FMT), Font.PLAIN, 11, Theme.TEXT), flow(more))));
            }
            card.add(in, BorderLayout.CENTER);
            p.add(left(card));
            p.add(Box.createVerticalStrut(14));
        }
        if (!any) p.add(left(label("You have no classes yet. Add one under My Classes.", Font.PLAIN, 12, Theme.MUTED)));
        return p;
    }

        private void showSubmissions(Homework h) {
        User[] st = manager.enrolledStudents(h.getCourseCode());
        JPanel list = vbox();
        list.setBackground(Color.WHITE);
        list.setBorder(new EmptyBorder(4, 4, 4, 4));
        if (st.length == 0) list.add(left(label("No students are enrolled in this class.", Font.PLAIN, 12, Theme.MUTED)));
        for (int i = 0; i < st.length; i++) {
            final Submission sub = manager.findSubmission(h.getId(), st[i].getId());
            boolean sent = sub != null && sub.isSubmitted();
            JPanel info = vbox();
            info.add(left(label(st[i].getFullName(), Font.BOLD, 12, Theme.TEXT)));
            info.add(left(label(sent ? "submitted " + sub.getDate() + " (" + proofName(sub.getProof()) + ")" : "not submitted",
                    Font.PLAIN, 10, Theme.MUTED)));
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setOpaque(false);
            row.setBorder(new EmptyBorder(6, 0, 6, 0));
            row.add(info, BorderLayout.CENTER);
            if (sent && !sub.getProof().equals("-")) {
                RoundButton open = new RoundButton("Open PDF", Theme.LIME, Theme.SIDEBAR);
                open.addActionListener(e -> openFile(sub.getProof(), "submitted file"));
                row.add(flow(open), BorderLayout.EAST);
            }
            list.add(row);
            if (i < st.length - 1) list.add(separator());
        }
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(null);
        sp.getViewport().setBackground(Color.WHITE);
        sp.setPreferredSize(new Dimension(440, 260));
        Popup.choice(this, h.getTitle() + " submissions", sp, new String[]{"Close"}, null);
    }

    /** Opens a stored file (e.g. a student's submitted PDF) in the computer's default viewer. */
    private void openFile(String path, String what) {
        File f = new File(path);
        if (!f.exists()) {
            info("The " + what + " could not be found: " + path);
            return;
        }
        try {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(f);
            else info("Cannot open files on this computer.");
        } catch (Exception ex) {
            info("Could not open the file.");
        }
    }

    /** Shows just the original file name of a stored proof (drops the folder and the homework/student id prefix). */
    private static String proofName(String proof) {
        String n = proof.substring(proof.lastIndexOf('/') + 1);
        return n.replaceFirst("^\\d+_\\d+_", "");
    }
    
    // =====================================================================
    // TEACHER: my classes
    // =====================================================================
    private JComponent buildMyClasses() {
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        p.add(left(label(dateHeading(LocalDate.now()), Font.PLAIN, 11, Theme.MUTED)));
        p.add(Box.createVerticalStrut(6));
        p.add(left(label(greeting() + ", Teacher " + user.shortName(), Font.BOLD, 28, Theme.SIDEBAR)));
        p.add(left(label("A little progress every day adds up. Let's make today count.", Font.PLAIN, 12, Theme.MUTED)));
        p.add(Box.createVerticalStrut(12));
        RoundButton add = new RoundButton("+  Add Class", Theme.BAR_DARK, Color.WHITE);
        add.addActionListener(e -> showAddClassDialog());
        p.add(left(flow(add)));
        p.add(Box.createVerticalStrut(14));

        JPanel row = new JPanel(new GridLayout(0, 3, 16, 16));
        row.setOpaque(false);
        int count = 0;
        for (int i = 0; i < manager.getCourseCount(); i++) {
            final Course c = manager.getCourse(i);
            if (c.getTeacherId() != user.getId() || !textMatches(c.getTitle())) continue;
            count++;
            RoundPanel card = card();
            JPanel in = vbox();
            in.add(left(label(c.getTitle(), Font.BOLD, 22, Theme.SIDEBAR)));
            in.add(left(label(c.getForm(), Font.PLAIN, 11, Theme.TEXT)));
            in.add(Box.createVerticalStrut(8));
            in.add(left(statRow("Total Students", manager.enrolledCount(c.getCode()), e -> showStudentList(c))));
            in.add(Box.createVerticalStrut(4));
            in.add(left(statRow("Total Homework", manager.homeworkCountFor(c.getCode()), e -> showHomeworkList(c))));
            in.add(Box.createVerticalStrut(4));
            in.add(left(statRow("Total Chapters", manager.chapterCountFor(c.getCode()), e -> showChapters(c, true))));
            in.add(Box.createVerticalStrut(12));
            RoundButton edit = new RoundButton("Edit Class", Theme.BAR_DARK, Color.WHITE);
            edit.addActionListener(e -> showEditClassDialog(c));
            JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            south.setOpaque(false);
            south.add(edit);
            in.add(left(south));
            card.add(in, BorderLayout.CENTER);
            row.add(card);
        }
        while (count > 0 && count % 3 != 0) { row.add(new JLabel("")); count++; }
        p.add(left(row));
        if (row.getComponentCount() == 0) p.add(left(label("No classes yet. Click Add Class.", Font.PLAIN, 12, Theme.MUTED)));
        return p;
    }

    private JComponent statRow(String title, int value, ActionListener onView) {
        RoundPanel r = new RoundPanel(Theme.SIDEBAR, 8).noBorder();
        r.setLayout(new BorderLayout(8, 0));
        r.setBorder(new EmptyBorder(6, 10, 6, 6));
        r.add(label(title + "   " + value, Font.BOLD, 11, Color.WHITE), BorderLayout.WEST);
        RoundButton view = new RoundButton("View All", Theme.SIDEBAR, Color.WHITE);
        view.setMargin(new Insets(0, 4, 0, 4));
        view.addActionListener(onView);
        r.add(view, BorderLayout.EAST);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        return r;
    }

    private void showStudentList(Course c) {
        User[] st = manager.enrolledStudents(c.getCode());
        String[] lines = new String[st.length];
        for (int i = 0; i < st.length; i++) lines[i] = st[i].getFullName() + " (" + st[i].getUsername() + ")";
        listDialog(c.getTitle() + " students", lines);
    }

    private void showHomeworkList(Course c) {
        String[] lines = new String[manager.homeworkCountFor(c.getCode())];
        int k = 0;
        for (int i = 0; i < manager.getHomeworkCount(); i++) {
            Homework h = manager.getHomework(i);
            if (h.getCourseCode().equals(c.getCode())) {
                lines[k++] = h.getTitle() + " - due " + h.getDue().format(DUE_FMT) + " - " + manager.submittedCount(h.getId()) + " submitted";
            }
        }
        listDialog(c.getTitle() + " homework", lines);
    }

    private void showAddClassDialog() { showClassDialog(null); }

    private void showEditClassDialog(Course c) { showClassDialog(c); }

    /** Add (existing == null) or edit a class: details, lecture-notes PDF and which students can access it. */
    private void showClassDialog(final Course existing) {
        final boolean edit = existing != null;
        final JTextField title = Popup.field(edit ? existing.getTitle() : "");
        final JComboBox<String> formBox = new JComboBox<>(User.FORMS);
        Popup.styleCombo(formBox);
        formBox.setSelectedItem(edit ? existing.getForm() : "Form 4");
        final JTextField code = Popup.field(edit ? existing.getCode() : "");
        code.setEnabled(!edit);
        final JTextField hours = Popup.field(edit ? "" + existing.getTargetHours() : "20");

        // students who can access the class: only students of the selected form are shown
        final int sc = manager.studentCount();
        final User[] students = new User[sc];
        int k = 0;
        for (int i = 0; i < manager.getUserCount(); i++) if (manager.getUser(i).isStudent()) students[k++] = manager.getUser(i);
        final JCheckBox[] boxes = new JCheckBox[sc];
        final JPanel checks = new JPanel();
        checks.setLayout(new BoxLayout(checks, BoxLayout.Y_AXIS));
        checks.setBackground(Color.WHITE);
        final JCheckBox all = new JCheckBox("Select all students in this form");
        all.setOpaque(false);
        final JLabel none = Popup.label("No students are registered in this form yet.");
        checks.add(all);
        checks.add(none);
        for (int i = 0; i < sc; i++) {
            boxes[i] = new JCheckBox(students[i].getFullName() + " (" + students[i].getUsername() + ")");
            boxes[i].setOpaque(false);
            boxes[i].setSelected(edit && manager.isEnrolled(existing.getCode(), students[i].getId()));
            checks.add(boxes[i]);
        }
        final Runnable showMatching = () -> {
            String f = (String) formBox.getSelectedItem();
            int shown = 0;
            for (int i = 0; i < sc; i++) {
                boolean match = students[i].getFormLevel().equals(f);
                boxes[i].setVisible(match);
                if (!match) boxes[i].setSelected(false);
                if (match) shown++;
            }
            all.setVisible(shown > 0);
            none.setVisible(shown == 0);
            all.setSelected(false);
            checks.revalidate();
            checks.repaint();
        };
        formBox.addActionListener(e -> showMatching.run());
        all.addActionListener(e -> {
            String f = (String) formBox.getSelectedItem();
            for (int i = 0; i < sc; i++) if (students[i].getFormLevel().equals(f)) boxes[i].setSelected(all.isSelected());
        });
        showMatching.run();
        // showMatching clears the "select all" box only; keep the edit-mode ticks for the matching form
        JScrollPane checkScroll = new JScrollPane(checks);
        checkScroll.setPreferredSize(new Dimension(300, 120));

        JComponent body = Popup.rows(new String[]{"Subject name", "Form", "Class code", "Target study hours", "Students in class"},
                new JComponent[]{title, formBox, code, hours, checkScroll});

        Popup.Check check = () -> {
            try {
                String problem = null;
                int h = Integer.parseInt(hours.getText().trim());
                if (edit) {
                    if (clean(title.getText()).isEmpty()) problem = "Subject name is required.";
                    if (h <= 0) problem = "Target hours must be positive.";
                } else {
                    new Course(clean(code.getText()), clean(title.getText()), (String) formBox.getSelectedItem(), user.getId(), h);
                    if (manager.findCourse(clean(code.getText())) != null) problem = "That class code already exists.";
                }
                return problem;
            } catch (NumberFormatException ex) {
                return "Target hours must be a whole number.";
            } catch (IllegalArgumentException ex) {
                return ex.getMessage();
            }
        };
        String[] buttons = edit ? new String[]{"Save", "Delete class", "Cancel"} : new String[]{"Add class", "Cancel"};
        int r = Popup.choice(this, edit ? "Edit Class" : "Add Class", body, buttons, check);

        if (edit && r == 1) {
            if (Popup.confirm(this, "Delete Class", "Delete " + existing + " with all its homework, chapters and tasks?", "Delete class")) {
                manager.deleteCourse(existing.getCode());
                save();
                refreshAll();
            }
            return;
        }
        if (r != 0) return;
        try {
            Course c;
            String chosenForm = (String) formBox.getSelectedItem();
            if (edit) {
                c = existing;
                c.setTitle(clean(title.getText()));
                c.setForm(chosenForm);
                c.setTargetHours(Integer.parseInt(hours.getText().trim()));
            } else {
                c = new Course(clean(code.getText()), clean(title.getText()), chosenForm, user.getId(),
                        Integer.parseInt(hours.getText().trim()));
                manager.addCourse(c);
            }
            int[] ids = new int[sc];
            int n = 0;
            for (int i = 0; i < sc; i++) {
                if (boxes[i].isSelected() && students[i].getFormLevel().equals(chosenForm)) ids[n++] = students[i].getId();
            }
            manager.setEnrollments(c.getCode(), ids, n);
            save();
            refreshAll();
            if (!edit) {
                Popup.message(this, "Class Added", "Next, open My Classes > Total Chapters > View All > Add chapter to import "
                        + "the lecture slides. The AI will summarise them for your students.");
            }
        } catch (IllegalArgumentException ex) {
            info(ex.getMessage());
        }
    }

    private Homework buildHomework(JComboBox<String> cls, JTextField title, JTextField res, JTextField due) {
        return new Homework(manager.nextHomeworkId(), (String) cls.getSelectedItem(),
                clean(title.getText()), clean(res.getText()), due.getText());
    }

    private void showGiveHomeworkDialog() {
        int n = 0;
        for (int i = 0; i < manager.getCourseCount(); i++) if (manager.getCourse(i).getTeacherId() == user.getId()) n++;
        if (n == 0) {
            info("Add a class first.");
            return;
        }
        String[] codes = new String[n];
        int k = 0;
        for (int i = 0; i < manager.getCourseCount(); i++) {
            if (manager.getCourse(i).getTeacherId() == user.getId()) codes[k++] = manager.getCourse(i).getCode();
        }
        final JComboBox<String> cls = new JComboBox<>(codes);
        Popup.styleCombo(cls);
        final JTextField title = Popup.field(""), res = Popup.field("Text Book Pg 1"),
                due = Popup.field(LocalDate.now().plusDays(7).toString());
        JComponent body = Popup.rows(new String[]{"Class", "Homework title", "Resource / pages", "Due date (yyyy-MM-dd)"},
                new JComponent[]{cls, title, res, due});
        Popup.Check check = () -> {
            try {
                buildHomework(cls, title, res, due);
                return null;
            } catch (IllegalArgumentException ex) {
                return ex.getMessage();
            }
        };
        if (!Popup.form(this, "Give Homework", body, "Give homework", check)) return;
        manager.addHomework(buildHomework(cls, title, res, due));
        save();
        refreshAll();
    }

    // =====================================================================
    // CHAT SECTIONS: Teachers / Friends / Group messages / Students
    // =====================================================================
    private JComponent buildChatSection(String section) {
        LocalDate today = LocalDate.now();
        boolean groups = section.equals("Group messages");
        int cap = manager.getUserCount() + manager.getGroupCount() + 1;
        String[] keys = new String[cap], titles = new String[cap], subs = new String[cap], heads = new String[cap];
        int n = 0;
        if (section.equals("Friends")) {
            User[] fr = manager.friendsOf(user.getId());
            for (int i = 0; i < fr.length; i++, n++) {
                keys[n] = dmKey(user.getId(), fr[i].getId());
                titles[n] = fr[i].getFullName();
                subs[n] = manager.streak(fr[i].getId(), today) + "-day study streak";
                heads[n] = subs[n];
            }
        } else if (groups) {
            ChatGroup[] gs = manager.groupsOf(user.getId());
            for (int i = 0; i < gs.length; i++, n++) {
                keys[n] = "g:" + gs[i].getId();
                titles[n] = gs[i].getName();
                subs[n] = gs[i].getMemberCount() + " People";
                StringBuilder names = new StringBuilder();
                for (int k = 0; k < gs[i].getMemberCount(); k++) {
                    User mem = manager.findUserById(gs[i].getMember(k));
                    if (mem == null) continue;
                    if (names.length() > 0) names.append(", ");
                    names.append(mem.getId() == user.getId() ? "You" : mem.getFullName());
                }
                heads[n] = names.toString();
            }
        } else {
            boolean wantTeachers = section.equals("Teachers");
            for (int i = 0; i < manager.getUserCount(); i++) {
                User u = manager.getUser(i);
                if (u.getId() == user.getId() || u.isTeacher() != wantTeachers) continue;
                keys[n] = dmKey(user.getId(), u.getId());
                titles[n] = u.displayName();
                subs[n] = wantTeachers ? teacherSubtitle(u) : u.getFormLevel() + " Student";
                heads[n] = subs[n];
                n++;
            }
        }
        // search box filters the list
        int shown = 0;
        String[] k2 = new String[n], t2 = new String[n], s2 = new String[n], h2 = new String[n];
        for (int i = 0; i < n; i++) {
            if (!textMatches(titles[i])) continue;
            k2[shown] = keys[i]; t2[shown] = titles[i]; s2[shown] = subs[i]; h2[shown] = heads[i];
            shown++;
        }
        int selIdx = -1;
        for (int i = 0; i < shown; i++) if (k2[i].equals(selectedChat)) selIdx = i;

        String listTitle = section.equals("Group messages") ? "Groups" : section;
        String countText = shown + (groups ? " Groups" : section.equals("Friends") ? " friends"
                : section.equals("Teachers") ? " teachers" : " students");
        boolean canAdd = section.equals("Friends") || groups;
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.PAGE);
        boolean expanded = listExpanded;
        root.add(chatList(listTitle, countText, canAdd, groups, expanded, k2, t2, s2, shown, selIdx), BorderLayout.WEST);
        if (selIdx >= 0) {
            root.add(chatPanel(k2[selIdx], t2[selIdx], h2[selIdx], groups ? "Group message" : "Direct message"), BorderLayout.CENTER);
        } else {
            JPanel empty = new JPanel(new GridBagLayout());
            empty.setBackground(Theme.PAGE);
            empty.add(label(shown == 0 ? "Nobody here yet." : "Pick a conversation to start chatting.", Font.PLAIN, 13, Theme.MUTED));
            root.add(empty, BorderLayout.CENTER);
        }
        return root;
    }

    private JComponent chatList(String title, String count, boolean canAdd, final boolean groups, boolean expanded,
                                final String[] keys, String[] titles, String[] subs, int n, int selIdx) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(Theme.SIDEBAR_DARK);
        p.setBorder(new EmptyBorder(16, expanded ? 16 : 10, 16, expanded ? 16 : 10));
        p.setPreferredSize(new Dimension(expanded ? 270 : 76, 0));

        RoundButton toggle = new RoundButton(expanded ? "<" : ">", Theme.SIDEBAR_CARD, Color.WHITE);
        toggle.addActionListener(e -> {
            listExpanded = !expanded;
            refreshAll();
        });
        if (expanded) {
            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            head.add(label(title, Font.BOLD, 22, Color.WHITE), BorderLayout.WEST);
            head.add(toggle, BorderLayout.EAST);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);
            head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            p.add(head);
            p.add(left(label(count, Font.PLAIN, 11, new Color(0xB7C9BC))));
            p.add(Box.createVerticalStrut(12));
        } else {
            toggle.setAlignmentX(Component.CENTER_ALIGNMENT);
            p.add(toggle);
            p.add(Box.createVerticalStrut(10));
        }
        if (canAdd) {
            RoundButton add = new RoundButton(expanded ? "+   " + (groups ? "Create Group" : "Add Friend") : "+", Theme.LIME, Theme.SIDEBAR);
            add.addActionListener(e -> { if (groups) showCreateGroupDialog(); else showAddFriendDialog(); });
            add.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            add.setAlignmentX(expanded ? Component.LEFT_ALIGNMENT : Component.CENTER_ALIGNMENT);
            p.add(add);
            p.add(Box.createVerticalStrut(10));
        }
        for (int i = 0; i < n; i++) {
            final String key = keys[i];
            boolean sel = i == selIdx;
            JPanel row = new JPanel(new FlowLayout(expanded ? FlowLayout.LEFT : FlowLayout.CENTER, 10, 6));
            row.setOpaque(sel);
            row.setBackground(Theme.SIDEBAR_CARD);
            row.add(new Avatar(titles[i], expanded ? 38 : 40, sel));
            if (expanded) {
                JPanel t = vbox();
                t.add(label(titles[i], Font.BOLD, 12, Color.WHITE));
                t.add(label(subs[i], Font.PLAIN, 10, new Color(0xB7C9BC)));
                row.add(t);
            }
            row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            row.setAlignmentX(expanded ? Component.LEFT_ALIGNMENT : Component.CENTER_ALIGNMENT);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            row.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    selectedChat = key;
                    listExpanded = false;
                    refreshAll();
                }
            });
            p.add(row);
        }
        p.add(Box.createVerticalGlue());
        return p;
    }

    private String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private JComponent chatPanel(final String key, String title, String sub, String pillText) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.PAGE);

        JPanel h = new JPanel(new BorderLayout(12, 0));
        h.setBackground(Color.WHITE);
        h.setBorder(new EmptyBorder(14, 20, 14, 20));
        JPanel hl = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        hl.setOpaque(false);
        hl.add(new Avatar(title, 40, false));
        JPanel tt = vbox();
        tt.add(label(title, Font.BOLD, 15, Theme.TEXT));
        tt.add(label(sub, Font.PLAIN, 11, Theme.MUTED));
        hl.add(tt);
        h.add(hl, BorderLayout.WEST);
        RoundPanel pill = new RoundPanel(new Color(0xE3EDD3), 10).noBorder();
        pill.setLayout(new GridBagLayout());
        pill.add(label(pillText, Font.PLAIN, 10, Theme.BAR_DARK));
        pill.setPreferredSize(new Dimension(110, 24));
        JPanel pr = new JPanel(new GridBagLayout());
        pr.setOpaque(false);
        pr.add(pill);
        h.add(pr, BorderLayout.EAST);
        p.add(h, BorderLayout.NORTH);

        JPanel list = vbox();
        list.setBorder(new EmptyBorder(14, 22, 14, 22));
        JLabel today = label("Today", Font.PLAIN, 10, Theme.MUTED);
        today.setAlignmentX(Component.CENTER_ALIGNMENT);
        list.add(today);
        list.add(Box.createVerticalStrut(12));
        ChatMessage[] msgs = manager.messagesFor(key);
        for (int i = 0; i < msgs.length; i++) {
            boolean mine = msgs[i].getSenderId() == user.getId();
            User sender = manager.findUserById(msgs[i].getSenderId());
            String who = mine ? "You" : (sender == null ? "?" : sender.displayName());
            JPanel col = vbox();
            JLabel meta = label(who + " \u00b7 " + msgs[i].getTime(), Font.PLAIN, 9, Theme.MUTED);
            meta.setAlignmentX(mine ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
            col.add(meta);
            RoundPanel bubble = new RoundPanel(mine ? new Color(0xD6E8C6) : Color.WHITE, 14);
            bubble.setLayout(new BorderLayout());
            bubble.setBorder(new EmptyBorder(8, 12, 8, 12));
            String text = esc(msgs[i].getText());
            bubble.add(new JLabel(msgs[i].getText().length() > 38
                    ? "<html><body style='width:280px'>" + text + "</body></html>" : "<html>" + text + "</html>"), BorderLayout.CENTER);
            bubble.setAlignmentX(mine ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
            col.add(bubble);
            JPanel rowp = new JPanel(new FlowLayout(mine ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
            rowp.setOpaque(false);
            rowp.add(col);
            rowp.setAlignmentX(Component.LEFT_ALIGNMENT);
            rowp.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowp.getPreferredSize().height + 4));
            list.add(rowp);
            list.add(Box.createVerticalStrut(8));
        }
        if (msgs.length == 0) {
            JLabel none = label("No messages yet. Say hi!", Font.PLAIN, 12, Theme.MUTED);
            none.setAlignmentX(Component.CENTER_ALIGNMENT);
            list.add(none);
        }
        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(Theme.PAGE);
        body.add(list, BorderLayout.SOUTH);
        final JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        SwingUtilities.invokeLater(() -> sp.getVerticalScrollBar().setValue(sp.getVerticalScrollBar().getMaximum()));
        p.add(sp, BorderLayout.CENTER);

        JPanel in = new JPanel(new BorderLayout(10, 0));
        in.setBackground(Color.WHITE);
        in.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LIME),
                new EmptyBorder(12, 20, 12, 20)));
        chatInput = new HintField("Message " + title + "...");
        chatInput.setBorder(new EmptyBorder(8, 12, 8, 12));
        chatInput.setBackground(Theme.PAGE);
        RoundButton send = new RoundButton("Send  \u2192", Theme.BAR_DARK, Color.WHITE);
        ActionListener doSend = e -> {
            String text = chatInput.getText().trim();
            if (text.isEmpty()) return;
            manager.addMessage(new ChatMessage(key, user.getId(),
                    LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)), text));
            save();
            refreshAll();
            SwingUtilities.invokeLater(() -> { if (chatInput != null) chatInput.requestFocusInWindow(); });
        };
        chatInput.addActionListener(doSend);
        send.addActionListener(doSend);
        in.add(chatInput, BorderLayout.CENTER);
        in.add(send, BorderLayout.EAST);
        p.add(in, BorderLayout.SOUTH);
        return p;
    }

    private void showAddFriendDialog() {
        String name = Popup.input(this, "Add Friend", "Friend's username");
        if (name == null) return;
        User f = manager.findUserByUsername(name);
        if (f == null || !f.isStudent()) info("No student found with that username.");
        else if (f.getId() == user.getId()) info("You cannot add yourself.");
        else if (!manager.addFriendship(user.getId(), f.getId())) info("You are already friends.");
        else {
            save();
            refreshAll();
        }
    }

    private void showCreateGroupDialog() {
        final User[] fr = manager.friendsOf(user.getId());
        if (fr.length == 0) {
            info("Add some friends first, then you can create a group.");
            return;
        }
        final JTextField name = Popup.field("");
        final JCheckBox[] boxes = new JCheckBox[fr.length];
        JPanel checks = new JPanel();
        checks.setLayout(new BoxLayout(checks, BoxLayout.Y_AXIS));
        checks.setBackground(Color.WHITE);
        for (int i = 0; i < fr.length; i++) {
            boxes[i] = new JCheckBox(fr[i].getFullName());
            boxes[i].setOpaque(false);
            checks.add(boxes[i]);
        }
        JScrollPane sp = new JScrollPane(checks);
        sp.setPreferredSize(new Dimension(300, 110));
        JComponent body = Popup.rows(new String[]{"Group name", "Add friends"}, new JComponent[]{name, sp});
        Popup.Check check = () -> clean(name.getText()).isEmpty() ? "Please enter a group name." : null;
        if (!Popup.form(this, "Create Group", body, "Create group", check)) return;
        int[] ids = new int[fr.length + 1];
        int c = 0;
        ids[c++] = user.getId();
        for (int i = 0; i < fr.length; i++) if (boxes[i].isSelected()) ids[c++] = fr[i].getId();
        ChatGroup g = new ChatGroup(manager.nextGroupId(), clean(name.getText()), ids, c);
        manager.addGroup(g);
        selectedChat = "g:" + g.getId();
        listExpanded = false;
        save();
        refreshAll();
    }

    // =====================================================================
    // AI study buddy
    // =====================================================================
    private JComponent buildAiPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBackground(Theme.SAGE);
        panel.setBorder(new EmptyBorder(18, 18, 18, 18));
        panel.setPreferredSize(new Dimension(320, 0));

        chat = new JTextArea();
        chat.setEditable(false);
        chat.setLineWrap(true);
        chat.setWrapStyleWord(true);
        chat.setOpaque(false);
        chat.setFont(Theme.font(Font.PLAIN, 12));
        chat.setForeground(Theme.TEXT);
        transcript = user == null ? "" : "Hi " + user.shortName() + "! Ask me anything about your subjects.\n\n";
        chat.setText(transcript);
        JScrollPane sp = new JScrollPane(chat);
        sp.setBorder(null);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        panel.add(sp, BorderLayout.CENTER);

        JPanel bottom = vbox();
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        head.setOpaque(false);
        RoundPanel icon = new RoundPanel(Theme.BAR_DARK, 10).noBorder();
        icon.setLayout(new GridBagLayout());
        icon.add(label("AI", Font.BOLD, 11, Color.WHITE));
        icon.setPreferredSize(new Dimension(34, 34));
        head.add(icon);
        JPanel t = vbox();
        t.add(label("Your AI study buddy", Font.BOLD, 13, Theme.TEXT));
        t.add(label("A little guidance, whenever you need.", Font.PLAIN, 10, Theme.MUTED));
        head.add(t);
        bottom.add(left(head));
        bottom.add(Box.createVerticalStrut(12));
        bottom.add(left(new JLabel("<html><b style='font-size:13px;color:#1B2B22'>Stuck on a topic? Let's work through it together.</b></html>")));
        bottom.add(Box.createVerticalStrut(6));
        
        RoundPanel inputBox = new RoundPanel(Color.WHITE, 14);
        inputBox.setLayout(new BorderLayout(6, 0));
        inputBox.setBorder(new EmptyBorder(6, 10, 6, 6));
        aiInput = new HintField("Ask a study question...");
        aiInput.setBorder(null);
        aiInput.addActionListener(e -> sendFromInput());
        aiSend = new RoundButton("Send", Theme.BAR_DARK, Color.WHITE);
        aiSend.addActionListener(e -> sendFromInput());
        inputBox.add(aiInput, BorderLayout.CENTER);
        inputBox.add(aiSend, BorderLayout.EAST);
        inputBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        inputBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottom.add(inputBox);
        bottom.add(Box.createVerticalStrut(8));
        bottom.add(left(new JLabel("<html><span style='font-size:9px;color:#7A857E'>English or Bahasa Melayu \u2022 AI can make mistakes.<br>"
                + "Always check answers with your textbook.</span></html>")));
        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private String studyBuddyPrompt(String question) {
        return "You are a friendly study buddy for a Malaysian " + user.getFormLevel() + " student. Answer in under 120 words. Question: " + question;
    }

    private void sendFromInput() {
        String q = aiInput.getText().trim();
        if (q.isEmpty()) return;
        aiInput.setText("");
        askAI(q, studyBuddyPrompt(q));
    }

    /** Sends a prompt through AIHelper on a background thread; shows a fallback if AIServiceException happens. */
    private void askAI(String shownText, final String prompt) {
        if (user == null) {
            info("Please log in to use the AI study buddy.");
            return;
        }
        transcript += "You: " + shownText + "\n\n";
        chat.setText(transcript + "Study buddy is thinking...");
        aiSend.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return ai.ask(prompt);
            }

            @Override
            protected void done() {
                String reply;
                try {
                    reply = get();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    reply = "(AI is unavailable: " + (cause != null ? cause.getMessage() : "unknown problem") + ")\n" + fallbackTip();
                } catch (InterruptedException ex) {
                    reply = "The request was interrupted.";
                }
                transcript += "Buddy: " + reply + "\n\n";
                chat.setText(transcript);
                chat.setCaretPosition(chat.getDocument().getLength());
                aiSend.setEnabled(true);
            }
        }.execute();
    }

    /** Offline help: the study tip of the user's first pending task. */
    private String fallbackTip() {
        for (int i = 0; i < manager.getItemCount(); i++) {
            StudyItem it = manager.getItem(i);
            if (user != null && it.getOwnerId() == user.getId() && !it.isCompleted()) {
                return "Tip for \"" + it.getTopic() + "\": " + it.getStudyTip();
            }
        }
        return "Tip: study in 25-minute blocks with 5-minute breaks.";
    }
}
