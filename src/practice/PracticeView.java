package practice;

import model.*;
import data.*;
import ai.*;
import ui.*;
import ui.Popup;
import components.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.util.Random;
import java.util.concurrent.ExecutionException;

/**
 * The Practice area a student opens from a chapter on "My subjects".
 * Pages (all shown in the main frame): menu -> test setup -> timed test -> result and review,
 * and the flashcards. Questions and cards are written by the AI (through AIHelper) from the slides
 * the teacher imported. Every submitted test is written to practice_log.txt.
 */
public class PracticeView {
    private final JFrame owner;
    private final AIHelper ai;
    private final StudyManager manager;
    private final User user;
    private final Runnable refresh;
    private final Random rnd = new Random();

    private Chapter chapter = null;
    private String view = "menu";                    // menu | setup | test | result | cards

    // test settings (kept while the student moves between pages)
    private int qCount = 5;
    private int minutes = 15;
    private String difficulty = "Medium";

    // running / finished test
    private QuizQuestion[] quiz = new QuizQuestion[0];
    private int[] picked = new int[0];
    private javax.swing.Timer timer;
    private int totalSeconds, secondsLeft, usedSeconds, correct, percent;
    private String[] gradeInfo = {"", ""};
    private boolean autoSubmitted;
    private JLabel timeLabel;

    // flashcards
    private Flashcard[] cards = new Flashcard[0];
    private int cardIndex = 0;
    private boolean flipped = false;

    public PracticeView(JFrame owner, AIHelper ai, StudyManager manager, User user, Runnable refresh) {
        this.owner = owner;
        this.ai = ai;
        this.manager = manager;
        this.user = user;
        this.refresh = refresh;
    }

    public boolean isOpen() { return chapter != null; }
    public boolean testRunning() { return chapter != null && view.equals("test"); }

    public void open(Chapter c) {
        stopTimer();
        chapter = c;
        view = "menu";
        refresh.run();
    }

    public void close() {
        stopTimer();
        chapter = null;
        view = "menu";
    }

    public JComponent build() {
        switch (view) {
            case "setup": return setupPage();
            case "test": return testPage();
            case "result": return resultPage();
            case "cards": return cardsPage();
            default: return menuPage();
        }
    }

    // =====================================================================
    // small UI helpers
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

    private JPanel flow(JComponent... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        p.setOpaque(false);
        for (int i = 0; i < cs.length; i++) p.add(cs[i]);
        return p;
    }

    private RoundPanel card(Color fill) {
        RoundPanel c = new RoundPanel(fill, 18);
        c.setLayout(new BorderLayout());
        c.setBorder(new EmptyBorder(16, 18, 16, 18));
        return c;
    }

    private String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private String wrapHtml(String text, int width, String style) {
        return "<html><div style='width:" + width + "px;" + style + "'>" + esc(text) + "</div></html>";
    }

    private String clock(int seconds) {
        seconds = Math.max(0, seconds);
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private String hoursMinutes(int mins) {
        return mins >= 60 ? (mins / 60) + " h " + (mins % 60 == 0 ? "" : (mins % 60) + " min") : mins + " min";
    }

    private String courseTitle() {
        Course c = manager.findCourse(chapter.getCourseCode());
        return c == null ? chapter.getCourseCode() : c.getTitle();
    }

    private JPanel header(String small, String big, String backText, Runnable back) {
        JPanel p = vbox();
        RoundButton b = new RoundButton(backText, Theme.PAGE, Theme.TEXT);
        b.addActionListener(e -> back.run());
        p.add(left(flow(b)));
        p.add(Box.createVerticalStrut(10));
        p.add(left(label(small, Font.PLAIN, 11, Theme.MUTED)));
        p.add(left(label(big, Font.BOLD, 26, Theme.SIDEBAR)));
        p.add(Box.createVerticalStrut(14));
        return p;
    }

    private JPanel page() {
        JPanel p = vbox();
        p.setBorder(new EmptyBorder(22, 28, 28, 28));
        return p;
    }

    private void goMenu() {
        stopTimer();
        view = "menu";
        refresh.run();
    }

    private void leaveToSubjects() {
        close();
        refresh.run();
    }

    // =====================================================================
    // menu
    // =====================================================================
    private JComponent menuPage() {
        JPanel p = page();
        p.add(header(courseTitle() + " \u2022 Chapter " + chapter.getNumber(), "Practice: " + chapter.getTitle(),
                "<  Back to subjects", this::leaveToSubjects));
        if (!chapter.hasSlides()) {
            RoundPanel c = card(Color.WHITE);
            c.add(label("Your teacher has not imported slides for this chapter yet, so practice is not available.",
                    Font.PLAIN, 13, Theme.MUTED), BorderLayout.CENTER);
            p.add(left(c));
            return p;
        }
        JPanel row = new JPanel(new GridLayout(1, 2, 16, 0));
        row.setOpaque(false);

        RoundPanel test = card(Color.WHITE);
        JPanel t = vbox();
        t.add(left(label("Multiple-choice test", Font.BOLD, 18, Theme.SIDEBAR)));
        t.add(Box.createVerticalStrut(6));
        t.add(left(new JLabel(wrapHtml("Choose how many questions (up to 20), the difficulty and the time (up to 1 h 15 min). "
                + "The AI writes new questions from your teacher's slides every time.", 300, "font-size:12px;color:#7A857E"))));
        t.add(Box.createVerticalStrut(14));
        RoundButton start = new RoundButton("Set up a test", Theme.BAR_DARK, Color.WHITE);
        start.addActionListener(e -> {
            view = "setup";
            refresh.run();
        });
        t.add(left(flow(start)));
        test.add(t, BorderLayout.CENTER);
        row.add(test);

        RoundPanel fc = card(Color.WHITE);
        JPanel f = vbox();
        f.add(left(label("Flashcards", Font.BOLD, 18, Theme.SIDEBAR)));
        f.add(Box.createVerticalStrut(6));
        f.add(left(new JLabel(wrapHtml("See the meaning of a term, then click the card to flip it and reveal the term. "
                + "Every card comes only from your teacher's slides.", 300, "font-size:12px;color:#7A857E"))));
        f.add(Box.createVerticalStrut(14));
        RoundButton go = new RoundButton("Start flashcards", Theme.LIME, Theme.SIDEBAR);
        go.addActionListener(e -> generateCards());
        f.add(left(flow(go)));
        fc.add(f, BorderLayout.CENTER);
        row.add(fc);
        p.add(left(row));
        return p;
    }

    // =====================================================================
    // setup
    // =====================================================================
    private JComponent setupPage() {
        JPanel p = page();
        p.add(header(courseTitle() + " \u2022 Chapter " + chapter.getNumber(), "Set up your test",
                "<  Back", this::goMenu));
        final JSpinner qs = new JSpinner(new SpinnerNumberModel(qCount, 1, PracticeHelper.MAX_QUESTIONS, 1));
        final JSpinner mins = new JSpinner(new SpinnerNumberModel(minutes, 1, PracticeHelper.MAX_MINUTES, 1));
        final JComboBox<String> diff = new JComboBox<>(PracticeHelper.DIFFICULTIES);
        diff.setSelectedItem(difficulty);
        final JLabel timeText = label(hoursMinutes(minutes), Font.PLAIN, 11, Theme.MUTED);
        qs.setPreferredSize(new Dimension(110, 32));
        mins.setPreferredSize(new Dimension(110, 32));
        diff.setPreferredSize(new Dimension(160, 32));
        qs.addChangeListener(e -> qCount = (Integer) qs.getValue());
        mins.addChangeListener(e -> {
            minutes = (Integer) mins.getValue();
            timeText.setText(hoursMinutes(minutes));
        });
        diff.addActionListener(e -> difficulty = (String) diff.getSelectedItem());

        RoundPanel c = card(Color.WHITE);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        String[] names = {"Number of questions (1 - 20)", "Difficulty", "Time limit in minutes (1 - 75)"};
        JComponent[] comps = {qs, diff, flow(mins, timeText)};
        for (int i = 0; i < 3; i++) {
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(8, 6, 8, 16);
            g.anchor = GridBagConstraints.WEST;
            g.gridy = i;
            g.gridx = 0;
            form.add(label(names[i], Font.PLAIN, 12, Theme.TEXT), g);
            g.gridx = 1;
            form.add(comps[i], g);
        }
        c.add(form, BorderLayout.CENTER);
        JPanel south = flow();
        RoundButton start = new RoundButton("Start test", Theme.BAR_DARK, Color.WHITE);
        start.addActionListener(e -> {
            qCount = (Integer) qs.getValue();
            minutes = (Integer) mins.getValue();
            difficulty = (String) diff.getSelectedItem();
            generateTest();
        });
        south.add(start);
        RoundButton cancel = new RoundButton("Cancel", Theme.PAGE, Theme.TEXT);
        cancel.addActionListener(e -> goMenu());
        south.add(cancel);
        south.setBorder(new EmptyBorder(10, 0, 0, 0));
        c.add(south, BorderLayout.SOUTH);
        p.add(left(c));
        return p;
    }

    // =====================================================================
    // AI calls (background threads)
    // =====================================================================
    private String loadMaterial(Chapter ch) throws IOException {
        String text = PdfText.extract(new File(ch.getSlidesFile()));
        if (text.trim().length() < 40) throw new IllegalStateException("NOMATERIAL");
        return text;
    }

    private String explain(Throwable cause) {
        if (cause instanceof AIServiceException) {
            return "The AI is unavailable (" + cause.getMessage() + "). Please try again later.";
        } else if (cause instanceof IllegalStateException && "NOMATERIAL".equals(cause.getMessage())) {
            return "No readable text was found in this chapter's slides (they may be scanned images).";
        } else if (cause instanceof IllegalStateException) {
            return "The AI reply could not be turned into usable content. Please try again.";
        } else if (cause instanceof IOException) {
            return "The slides could not be read: " + cause.getMessage();
        }
        return "Something went wrong: " + (cause == null ? "unknown error" : cause.getMessage());
    }

    private void generateTest() {
        final Chapter ch = chapter;
        final int n = qCount;
        final String diff = difficulty;
        final int seed = 100000 + rnd.nextInt(900000);
        final String[] previous = PracticeLog.recentQuestions(user.getId(), ch.getCourseCode(), ch.getNumber(), 25);
        final JDialog busy = Popup.busy(owner, "Creating Test", "The AI is writing " + n + " " + diff.toLowerCase()
                + " question" + (n == 1 ? "" : "s") + " from the slides...");
        new SwingWorker<QuizQuestion[], Void>() {
            @Override
            protected QuizQuestion[] doInBackground() throws Exception {
                String material = loadMaterial(ch);
                String reply = ai.ask(PracticeHelper.quizPrompt(ch.getTitle(), material, n, diff, previous, previous.length, seed),
                        Math.min(8000, 1500 + 260 * n));
                QuizQuestion[] qs = PracticeHelper.parseQuiz(reply, n, previous, previous.length, rnd);
                if (qs.length == 0) throw new IllegalStateException("PARSE");
                return qs;
            }

            @Override
            protected void done() {
                busy.dispose();
                try {
                    quiz = get();
                    picked = new int[quiz.length];
                    for (int i = 0; i < picked.length; i++) picked[i] = -1;
                    totalSeconds = minutes * 60;
                    secondsLeft = totalSeconds;
                    view = "test";
                    startTimer();
                    refresh.run();
                    if (quiz.length < n) {
                        Popup.message(owner, "Test Ready", "The AI wrote " + quiz.length + " of the " + n
                                + " questions you asked for. Good luck!");
                    }
                } catch (ExecutionException ex) {
                    Popup.message(owner, "Test Not Created", explain(ex.getCause()));
                } catch (InterruptedException ex) {
                    Popup.message(owner, "Test Not Created", "The request was interrupted.");
                }
            }
        }.execute();
    }

    private void generateCards() {
        final Chapter ch = chapter;
        final int seed = 100000 + rnd.nextInt(900000);
        final JDialog busy = Popup.busy(owner, "Making Flashcards", "The AI is picking terms from the slides...");
        new SwingWorker<Flashcard[], Void>() {
            @Override
            protected Flashcard[] doInBackground() throws Exception {
                String material = loadMaterial(ch);
                String reply = ai.ask(PracticeHelper.cardsPrompt(ch.getTitle(), material, seed), 3000);
                Flashcard[] fc = PracticeHelper.parseCards(reply, material, rnd);
                if (fc.length == 0) throw new IllegalStateException("PARSE");
                return fc;
            }

            @Override
            protected void done() {
                busy.dispose();
                try {
                    cards = get();
                    cardIndex = 0;
                    flipped = false;
                    view = "cards";
                    refresh.run();
                } catch (ExecutionException ex) {
                    Popup.message(owner, "No Flashcards", explain(ex.getCause()));
                } catch (InterruptedException ex) {
                    Popup.message(owner, "No Flashcards", "The request was interrupted.");
                }
            }
        }.execute();
    }

    // =====================================================================
    // the timed test
    // =====================================================================
    private void startTimer() {
        stopTimer();
        timer = new javax.swing.Timer(1000, e -> tick());
        timer.start();
    }

    private void stopTimer() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
    }

    private void tick() {
        secondsLeft--;
        updateTimeLabel();
        if (secondsLeft <= 0) submit(true);
    }

    private void updateTimeLabel() {
        if (timeLabel == null) return;
        timeLabel.setText(clock(secondsLeft));
        timeLabel.setForeground(secondsLeft <= 60 ? new Color(0xB03A2E) : Theme.SIDEBAR);
    }

    private JComponent testPage() {
        JPanel p = page();
        RoundPanel bar = card(Color.WHITE);
        bar.setLayout(new BorderLayout(12, 0));
        JPanel info = vbox();
        info.add(left(label(chapter.getTitle(), Font.BOLD, 16, Theme.TEXT)));
        info.add(left(label(quiz.length + " questions \u2022 " + difficulty + " \u2022 " + hoursMinutes(minutes) + " limit",
                Font.PLAIN, 11, Theme.MUTED)));
        bar.add(info, BorderLayout.WEST);
        timeLabel = label(clock(secondsLeft), Font.BOLD, 30, Theme.SIDEBAR);
        updateTimeLabel();
        JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        east.setOpaque(false);
        east.add(label("Time left", Font.PLAIN, 11, Theme.MUTED));
        east.add(timeLabel);
        RoundButton submitTop = new RoundButton("Submit test", Theme.BAR_DARK, Color.WHITE);
        submitTop.addActionListener(e -> submit(false));
        east.add(submitTop);
        bar.add(east, BorderLayout.EAST);
        p.add(left(bar));
        p.add(Box.createVerticalStrut(14));

        for (int i = 0; i < quiz.length; i++) {
            final int qi = i;
            RoundPanel c = card(Color.WHITE);
            JPanel in = vbox();
            in.add(left(new JLabel(wrapHtml("Q" + (i + 1) + ". " + quiz[i].getText(), 640, "font-size:13px;font-weight:bold;color:#1B2B22"))));
            in.add(Box.createVerticalStrut(8));
            ButtonGroup group = new ButtonGroup();
            for (int k = 0; k < 4; k++) {
                final int ki = k;
                JRadioButton rb = new JRadioButton(wrapHtml(QuizQuestion.letter(k) + ".  " + quiz[i].getOption(k), 600,
                        "font-size:12px;color:#1B2B22"));
                rb.setOpaque(false);
                rb.setSelected(picked[i] == k);
                rb.addActionListener(e -> picked[qi] = ki);
                group.add(rb);
                in.add(left(rb));
            }
            c.add(in, BorderLayout.CENTER);
            p.add(left(c));
            p.add(Box.createVerticalStrut(10));
        }
        RoundButton submit = new RoundButton("Submit test", Theme.BAR_DARK, Color.WHITE);
        submit.addActionListener(e -> submit(false));
        p.add(left(flow(submit)));
        return p;
    }

    private void submit(boolean auto) {
        if (!view.equals("test")) return;
        if (!auto) {
            int unanswered = 0;
            for (int i = 0; i < picked.length; i++) if (picked[i] < 0) unanswered++;
            if (unanswered > 0 && !Popup.confirm(owner, "Submit Test", unanswered + " question"
                    + (unanswered == 1 ? " is" : "s are") + " unanswered. Submit anyway?", "Submit")) return;
        }
        stopTimer();
        autoSubmitted = auto;
        usedSeconds = Math.max(0, totalSeconds - Math.max(secondsLeft, 0));
        correct = 0;
        for (int i = 0; i < quiz.length; i++) if (picked[i] == quiz[i].getCorrect()) correct++;
        percent = (int) Math.round(correct * 100.0 / quiz.length);
        gradeInfo = PracticeHelper.grade(percent);
        boolean logged = PracticeLog.append(PracticeLog.block(user, chapter, courseTitle(), difficulty, minutes, usedSeconds,
                quiz, picked, correct, percent, gradeInfo, auto));
        view = "result";
        refresh.run();
        if (auto) Popup.message(owner, "Time's Up", "The time limit ended, so your test was submitted automatically.");
        if (!logged) Popup.message(owner, "Log Problem", "The result could not be written to " + PracticeLog.FILE + ".");
    }

    // =====================================================================
    // result and review
    // =====================================================================
    private JComponent resultPage() {
        JPanel p = page();
        p.add(header(courseTitle() + " \u2022 Chapter " + chapter.getNumber(), "Test result", "<  Back to subjects",
                this::leaveToSubjects));

        RoundPanel sum = card(Color.WHITE);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 28, 0));
        row.setOpaque(false);
        JPanel score = vbox();
        score.add(left(label(percent + "%", Font.BOLD, 44, Theme.SIDEBAR)));
        score.add(left(label(correct + " of " + quiz.length + " correct", Font.PLAIN, 12, Theme.MUTED)));
        row.add(score);
        RoundPanel grade = new RoundPanel(Theme.BAR_DARK, 16).noBorder();
        grade.setLayout(new GridBagLayout());
        grade.setBorder(new EmptyBorder(10, 22, 10, 22));
        JPanel gv = vbox();
        JLabel g1 = label(gradeInfo[0], Font.BOLD, 34, Theme.LIME);
        g1.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel g2 = label(gradeInfo[1], Font.PLAIN, 11, Color.WHITE);
        g2.setAlignmentX(Component.CENTER_ALIGNMENT);
        gv.add(g1);
        gv.add(g2);
        grade.add(gv);
        row.add(grade);
        JPanel meta = vbox();
        meta.add(left(label("Malaysian SPM grade", Font.BOLD, 12, Theme.TEXT)));
        meta.add(left(label(difficulty + " \u2022 " + quiz.length + " questions", Font.PLAIN, 11, Theme.MUTED)));
        meta.add(left(label("Time used " + clock(usedSeconds) + " of " + hoursMinutes(minutes)
                + (autoSubmitted ? " (auto-submitted)" : ""), Font.PLAIN, 11, Theme.MUTED)));
        meta.add(left(label("Saved to " + PracticeLog.FILE, Font.PLAIN, 10, Theme.MUTED)));
        row.add(meta);
        sum.add(row, BorderLayout.CENTER);

        JPanel table = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        table.setOpaque(false);
        int mine = PracticeHelper.gradeIndex(percent);
        for (int i = 0; i < PracticeHelper.gradeCount(); i++) {
            RoundPanel chip = new RoundPanel(i == mine ? Theme.BAR_DARK : Theme.PAGE, 10).noBorder();
            chip.setLayout(new BorderLayout());
            chip.setBorder(new EmptyBorder(4, 8, 4, 8));
            Color fg = i == mine ? Color.WHITE : Theme.TEXT;
            JLabel a = label(PracticeHelper.gradeName(i) + "  " + PracticeHelper.gradeRange(i) + "%", Font.BOLD, 10, fg);
            chip.add(a, BorderLayout.NORTH);
            chip.add(label(PracticeHelper.gradeMeaning(i), Font.PLAIN, 9, i == mine ? Theme.LIME : Theme.MUTED), BorderLayout.SOUTH);
            table.add(chip);
        }
        table.setBorder(new EmptyBorder(10, 0, 0, 0));
        sum.add(table, BorderLayout.SOUTH);
        p.add(left(sum));
        p.add(Box.createVerticalStrut(12));

        JPanel actions = flow();
        RoundButton again = new RoundButton("Take a new test", Theme.BAR_DARK, Color.WHITE);
        again.addActionListener(e -> {
            view = "setup";
            refresh.run();
        });
        RoundButton menu = new RoundButton("Practice menu", Theme.PAGE, Theme.TEXT);
        menu.addActionListener(e -> goMenu());
        actions.add(again);
        actions.add(menu);
        p.add(left(actions));
        p.add(Box.createVerticalStrut(16));
        p.add(left(label("Review", Font.BOLD, 20, Theme.SIDEBAR)));
        p.add(Box.createVerticalStrut(8));

        for (int i = 0; i < quiz.length; i++) {
            QuizQuestion q = quiz[i];
            boolean right = picked[i] == q.getCorrect();
            RoundPanel c = card(right ? new Color(0xEAF5E1) : new Color(0xFBE9E6));
            JPanel in = vbox();
            in.add(left(new JLabel(wrapHtml((right ? "\u2713  " : "\u2717  ") + "Q" + (i + 1) + ". " + q.getText(), 640,
                    "font-size:13px;font-weight:bold;color:" + (right ? "#1E6B34" : "#8A2B20")))));
            in.add(Box.createVerticalStrut(6));
            for (int k = 0; k < 4; k++) {
                String tag = "";
                String color = "#1B2B22";
                if (k == q.getCorrect()) { tag = "   \u2713 correct answer"; color = "#1E6B34"; }
                if (k == picked[i] && k != q.getCorrect()) { tag = "   \u2717 your answer"; color = "#8A2B20"; }
                if (k == picked[i] && k == q.getCorrect()) tag = "   \u2713 your answer (correct)";
                in.add(left(new JLabel(wrapHtml(QuizQuestion.letter(k) + ".  " + q.getOption(k) + tag, 640,
                        "font-size:12px;color:" + color + (tag.isEmpty() ? "" : ";font-weight:bold")))));
            }
            if (picked[i] < 0) in.add(left(label("You did not answer this question.", Font.PLAIN, 11, new Color(0x8A2B20))));
            in.add(Box.createVerticalStrut(8));
            in.add(left(new JLabel(wrapHtml("Why: " + q.getExplanation(), 640, "font-size:12px;color:#1B2B22;font-style:italic"))));
            c.add(in, BorderLayout.CENTER);
            p.add(left(c));
            p.add(Box.createVerticalStrut(10));
        }
        return p;
    }

    // =====================================================================
    // flashcards
    // =====================================================================
    private JComponent cardsPage() {
        JPanel p = page();
        p.add(header(courseTitle() + " \u2022 Chapter " + chapter.getNumber(), "Flashcards: " + chapter.getTitle(),
                "<  Practice menu", this::goMenu));
        Flashcard fc = cards[cardIndex];
        p.add(left(label("Card " + (cardIndex + 1) + " of " + cards.length, Font.PLAIN, 12, Theme.MUTED)));
        p.add(Box.createVerticalStrut(8));

        RoundPanel face = new RoundPanel(flipped ? Theme.SIDEBAR : Color.WHITE, 24);
        face.setLayout(new GridBagLayout());
        face.setPreferredSize(new Dimension(680, 280));
        face.setMaximumSize(new Dimension(Integer.MAX_VALUE, 280));
        JLabel text;
        if (flipped) {
            text = new JLabel("<html><div style='text-align:center;width:520px'><span style='font-size:11px;color:#B7C9BC'>TERM</span>"
                    + "<br><br><span style='font-size:30px;font-weight:bold;color:#DDEB9D'>" + esc(fc.getTerm()) + "</span></div></html>");
        } else {
            text = new JLabel("<html><div style='text-align:center;width:520px'><span style='font-size:11px;color:#7A857E'>MEANING</span>"
                    + "<br><br><span style='font-size:20px;color:#1B2B22'>" + esc(fc.getMeaning()) + "</span></div></html>");
        }
        face.add(text);
        face.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        face.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                flipped = !flipped;
                refresh.run();
            }
        });
        p.add(left(face));
        p.add(Box.createVerticalStrut(8));
        p.add(left(label(flipped ? "Click the card to see the meaning again." : "Which term is this? Click the card to flip it.",
                Font.PLAIN, 11, Theme.MUTED)));
        p.add(Box.createVerticalStrut(12));

        JPanel nav = flow();
        RoundButton prev = new RoundButton("<  Previous", Theme.PAGE, Theme.TEXT);
        prev.addActionListener(e -> {
            cardIndex = (cardIndex - 1 + cards.length) % cards.length;
            flipped = false;
            refresh.run();
        });
        RoundButton next = new RoundButton("Next  >", Theme.BAR_DARK, Color.WHITE);
        next.addActionListener(e -> {
            cardIndex = (cardIndex + 1) % cards.length;
            flipped = false;
            refresh.run();
        });
        RoundButton shuffle = new RoundButton("Shuffle", Theme.PAGE, Theme.TEXT);
        shuffle.addActionListener(e -> {
            for (int i = cards.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                Flashcard t = cards[i]; cards[i] = cards[j]; cards[j] = t;
            }
            cardIndex = 0;
            flipped = false;
            refresh.run();
        });
        RoundButton fresh = new RoundButton("New cards from the AI", Theme.LIME, Theme.SIDEBAR);
        fresh.addActionListener(e -> generateCards());
        nav.add(prev);
        nav.add(next);
        nav.add(shuffle);
        nav.add(fresh);
        p.add(left(nav));
        return p;
    }
}
