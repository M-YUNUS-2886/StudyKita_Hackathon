package practice;

import model.*;
import ai.*;

import java.util.Arrays;
import java.util.Random;

/**
 * Text logic for the Practice feature: builds the prompts sent through AIHelper, parses the AI's
 * plain-text replies into questions / flashcards (String methods only) and works out the
 * Malaysian SPM grade for a percentage mark.
 */
public class PracticeHelper {
    public static final String[] DIFFICULTIES = {"Easy", "Medium", "Hard"};
    public static final int MAX_QUESTIONS = 20;
    public static final int MAX_MINUTES = 75;          // 1 hour 15 minutes

    // ------------------------------------------------------------------ prompts
    public static String quizPrompt(String chapterTitle, String material, int n, String difficulty,
                                    String[] previous, int prevCount, int seed) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are a teacher writing a multiple-choice test for Malaysian secondary school students.\n");
        sb.append("Chapter: ").append(chapterTitle).append("\n");
        sb.append("Use ONLY the lecture material below. Write exactly ").append(n).append(" questions. ");
        sb.append("Difficulty: ").append(difficulty).append(" (");
        if (difficulty.equals("Easy")) sb.append("recall of facts and definitions");
        else if (difficulty.equals("Medium")) sb.append("understanding and simple application");
        else sb.append("multi-step reasoning, with tricky but fair wrong options");
        sb.append("). Each question has exactly 4 options and exactly 1 correct option. ");
        sb.append("Cover different parts of the material and vary the question styles. ");
        sb.append("Variation code ").append(seed).append(": use it to choose different parts and wording than any other test.\n");
        if (prevCount > 0) {
            sb.append("Do NOT repeat or rephrase these earlier questions:\n");
            for (int i = 0; i < prevCount; i++) {
                String p = previous[i];
                sb.append("- ").append(p.length() > 140 ? p.substring(0, 140) : p).append("\n");
            }
        }
        sb.append("\nWrite the answer in this exact plain-text format, with no markdown and no other text:\n");
        sb.append("Q: the question\nA) option\nB) option\nC) option\nD) option\nANSWER: one letter A-D\n");
        sb.append("WHY: one or two sentences explaining why that option is correct, based on the material\n###\n");
        sb.append("\nLecture material:\n").append(material);
        return sb.toString();
    }

    public static String cardsPrompt(String chapterTitle, String material, int seed) {
        return "You are making flashcards for students from a teacher's lecture slides.\n"
                + "Chapter: " + chapterTitle + "\n"
                + "Use ONLY terms that appear in the lecture material below, and take each meaning from the material "
                + "(copy or lightly shorten the material's own wording). Do NOT add outside knowledge. "
                + "Write between 6 and 12 cards (fewer if the material defines fewer terms). "
                + "Variation code " + seed + ": start from different parts of the material than other runs.\n"
                + "Write the answer in this exact plain-text format, with no markdown and no other text:\n"
                + "TERM: the term\nMEANING: its meaning from the material\n###\n"
                + "\nLecture material:\n" + material;
    }

    // ------------------------------------------------------------------ parsing helpers
    private static String cleanLine(String line) {
        String t = line.replace("**", "").replace("`", "").trim();
        while (t.startsWith("#")) t = t.substring(1).trim();
        if (t.startsWith("- ") || t.startsWith("* ")) t = t.substring(2).trim();
        return t;
    }

    private static boolean startsWithIgnoreCase(String s, String prefix) {
        return s.length() >= prefix.length() && s.substring(0, prefix.length()).equalsIgnoreCase(prefix);
    }

    private static String afterColon(String t) {
        int c = t.indexOf(':');
        if (c < 0) c = t.indexOf(')');
        return c < 0 ? t.trim() : t.substring(c + 1).trim();
    }

    /** "Q: ...", "Q1: ...", "Q2. ...", "Question 3: ..." */
    private static boolean isQuestionStart(String t) {
        String u = t.toUpperCase();
        int i;
        if (u.startsWith("QUESTION")) i = 8;
        else if (u.startsWith("Q")) i = 1;
        else return false;
        while (i < u.length() && u.charAt(i) == ' ') i++;
        while (i < u.length() && Character.isDigit(u.charAt(i))) i++;
        while (i < u.length() && u.charAt(i) == ' ') i++;
        return i < u.length() && (u.charAt(i) == ':' || u.charAt(i) == '.' || u.charAt(i) == ')');
    }

    private static String questionText(String t) {
        String u = t.toUpperCase();
        int i = u.startsWith("QUESTION") ? 8 : 1;
        while (i < t.length() && (t.charAt(i) == ' ' || Character.isDigit(t.charAt(i)))) i++;
        return i < t.length() ? t.substring(i + 1).trim() : "";
    }

    /** 0-3 if the line starts with "A)" "B." "c:" etc., otherwise -1. */
    private static int optionIndex(String t) {
        if (t.length() < 3) return -1;
        char c = Character.toUpperCase(t.charAt(0));
        char d = t.charAt(1);
        if (c >= 'A' && c <= 'D' && (d == ')' || d == '.' || d == ':')) return c - 'A';
        return -1;
    }

    /** Finds a stand-alone A-D letter near the start of "B", "B) 1011", "Option C". */
    private static int answerIndex(String s) {
        for (int i = 0; i < s.length() && i < 14; i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'D') {
                boolean leftOk = i == 0 || !Character.isLetter(s.charAt(i - 1));
                boolean rightOk = i + 1 >= s.length() || !Character.isLetter(s.charAt(i + 1));
                if (leftOk && rightOk) return c - 'A';
            }
        }
        return -1;
    }

    static String normalize(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) sb.append(Character.toLowerCase(s.charAt(i)));
        return sb.toString();
    }

    private static boolean isEmpty(String s) { return s == null || s.trim().isEmpty(); }

    // ------------------------------------------------------------------ quiz parsing
    /**
     * Turns the AI's reply into at most `max` valid questions. Malformed questions and questions that
     * repeat an earlier one are dropped; options are shuffled and the question order is shuffled.
     */
    public static QuizQuestion[] parseQuiz(String reply, int max, String[] previous, int prevCount, Random rnd) {
        String[] lines = reply.replace("\r", "").split("\n");
        QuizQuestion[] found = new QuizQuestion[lines.length / 4 + 2];
        int n = 0;
        String q = null, why = null;
        String[] opt = new String[4];
        int ans = -1, last = 0;                         // last: 1 = question, 2-5 = options, 6 = why
        for (int li = 0; li <= lines.length; li++) {
            String t = li < lines.length ? cleanLine(lines[li]) : "###";
            if (t.isEmpty()) continue;
            boolean boundary = t.equals("###") || t.startsWith("---") || (li < lines.length && isQuestionStart(t));
            if (boundary) {
                QuizQuestion built = build(q, opt, ans, why);
                if (built != null && !duplicate(built, found, n, previous, prevCount)) found[n++] = built;
                q = null; why = null; ans = -1; last = 0;
                opt = new String[4];
                if (t.equals("###") || t.startsWith("---")) continue;
                q = questionText(t);
                last = 1;
                continue;
            }
            if (q == null) continue;
            int oi = optionIndex(t);
            if (oi >= 0) { opt[oi] = t.substring(2).trim(); last = 2 + oi; continue; }
            if (startsWithIgnoreCase(t, "ANSWER") || startsWithIgnoreCase(t, "CORRECT")) {
                ans = answerIndex(afterColon(t));
                last = 0;
                continue;
            }
            if (startsWithIgnoreCase(t, "WHY") || startsWithIgnoreCase(t, "EXPLANATION") || startsWithIgnoreCase(t, "REASON")) {
                why = afterColon(t);
                last = 6;
                continue;
            }
            if (last == 1) q += " " + t;
            else if (last >= 2 && last <= 5) opt[last - 2] = (opt[last - 2] == null ? "" : opt[last - 2] + " ") + t;
            else if (last == 6) why = (why == null ? "" : why + " ") + t;
        }
        // shuffle question order, keep up to max, shuffle each question's options
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            QuizQuestion tmp = found[i]; found[i] = found[j]; found[j] = tmp;
        }
        int keep = Math.min(max, n);
        QuizQuestion[] out = new QuizQuestion[keep];
        for (int i = 0; i < keep; i++) out[i] = found[i].shuffled(rnd);
        return out;
    }

    private static QuizQuestion build(String q, String[] opt, int ans, String why) {
        if (isEmpty(q) || ans < 0) return null;
        for (int i = 0; i < 4; i++) if (isEmpty(opt[i])) return null;
        return new QuizQuestion(q.trim(), Arrays.copyOf(opt, 4), ans,
                isEmpty(why) ? "See the lecture slides for this point." : why.trim());
    }

    private static boolean duplicate(QuizQuestion q, QuizQuestion[] found, int n, String[] previous, int prevCount) {
        String key = normalize(q.getText());
        for (int i = 0; i < n; i++) if (normalize(found[i].getText()).equals(key)) return true;
        for (int i = 0; i < prevCount; i++) if (normalize(previous[i]).equals(key)) return true;
        return false;
    }

    // ------------------------------------------------------------------ flashcard parsing
    /** Parses TERM / MEANING pairs and keeps only cards whose term really appears in the material. */
    public static Flashcard[] parseCards(String reply, String material, Random rnd) {
        String[] lines = reply.replace("\r", "").split("\n");
        Flashcard[] found = new Flashcard[lines.length / 2 + 2];
        int n = 0;
        String term = null, meaning = null;
        int last = 0;                                   // 1 = term, 2 = meaning
        String mat = normalize(material);
        for (int li = 0; li <= lines.length; li++) {
            String t = li < lines.length ? cleanLine(lines[li]) : "###";
            if (t.isEmpty()) continue;
            boolean newTerm = li < lines.length && startsWithIgnoreCase(t, "TERM");
            if (t.equals("###") || t.startsWith("---") || newTerm) {
                if (!isEmpty(term) && !isEmpty(meaning)) {
                    String key = normalize(term);
                    boolean inMaterial = key.length() >= 2 && mat.contains(key);
                    boolean dup = false;
                    for (int i = 0; i < n; i++) if (normalize(found[i].getTerm()).equals(key)) dup = true;
                    if (inMaterial && !dup) found[n++] = new Flashcard(term.trim(), meaning.trim());
                }
                term = null; meaning = null; last = 0;
                if (!newTerm) continue;
            }
            if (newTerm) { term = afterColon(t); last = 1; continue; }
            if (startsWithIgnoreCase(t, "MEANING") || startsWithIgnoreCase(t, "DEFINITION")) {
                meaning = afterColon(t);
                last = 2;
                continue;
            }
            if (last == 2 && meaning != null) meaning += " " + t;
            else if (last == 1 && term != null) term += " " + t;
        }
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            Flashcard tmp = found[i]; found[i] = found[j]; found[j] = tmp;
        }
        return Arrays.copyOf(found, n);
    }

    // ------------------------------------------------------------------ Malaysian SPM grades
    private static final int[] FROM = {90, 80, 70, 65, 60, 55, 50, 45, 40, 0};
    private static final int[] TO = {100, 89, 79, 69, 64, 59, 54, 49, 44, 39};
    private static final String[] GRADE = {"A+", "A", "A-", "B+", "B", "C+", "C", "D", "E", "G"};
    private static final String[] MEANING = {"Cemerlang Tertinggi", "Cemerlang Tinggi", "Cemerlang", "Kepujian Tertinggi",
            "Kepujian Tinggi", "Kepujian Atas", "Kepujian", "Lulus Atas", "Lulus", "Gagal"};

    public static int gradeCount() { return GRADE.length; }
    public static String gradeName(int i) { return GRADE[i]; }
    public static String gradeMeaning(int i) { return MEANING[i]; }
    public static String gradeRange(int i) { return FROM[i] + "-" + TO[i]; }

    /** Index into the grade table for a percentage (0 = A+ ... 9 = G). */
    public static int gradeIndex(int percent) {
        for (int i = 0; i < GRADE.length; i++) if (percent >= FROM[i]) return i;
        return GRADE.length - 1;
    }

    /** {grade, meaning} for a percentage, e.g. {"A-", "Cemerlang"}. */
    public static String[] grade(int percent) {
        int i = gradeIndex(percent);
        return new String[]{GRADE[i], MEANING[i]};
    }
}
