package practice;

import model.*;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;

/**
 * Writes every submitted practice test to practice_log.txt (questions, the student's answers,
 * correct answers, AI explanations, score and SPM grade) and reads back earlier questions so the
 * AI is asked not to repeat them.
 *
 * Block format:  === PRACTICE TEST === / Time / Student: name (id N) / Chapter: CODE chapter N - title /
 *                Settings / Result / then for each question: "Q1: text", options, answers, explanation.
 */
public class PracticeLog {
    public static final String FILE = "practice_log.txt";

    public static String block(User u, Chapter ch, String courseTitle, String difficulty, int minutes, int usedSeconds,
                               QuizQuestion[] qs, int[] picked, int correct, int percent, String[] grade, boolean auto) {
        String nl = System.lineSeparator();
        StringBuilder sb = new StringBuilder();
        sb.append("=== PRACTICE TEST ===").append(nl);
        sb.append("Time: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date())).append(nl);
        sb.append("Student: ").append(u.getFullName()).append(" (id ").append(u.getId()).append(")").append(nl);
        sb.append("Chapter: ").append(ch.getCourseCode()).append(" chapter ").append(ch.getNumber()).append(" - ")
          .append(ch.getTitle()).append(" (").append(courseTitle).append(")").append(nl);
        sb.append("Settings: ").append(qs.length).append(" questions, ").append(difficulty).append(", ")
          .append(minutes).append(" min limit, used ").append(usedSeconds / 60).append(" min ").append(usedSeconds % 60)
          .append(" s").append(auto ? " (time ran out, auto-submitted)" : "").append(nl);
        sb.append("Result: ").append(correct).append("/").append(qs.length).append(" = ").append(percent)
          .append("% - SPM grade ").append(grade[0]).append(" (").append(grade[1]).append(")").append(nl);
        for (int i = 0; i < qs.length; i++) {
            QuizQuestion q = qs[i];
            sb.append("Q").append(i + 1).append(": ").append(q.getText()).append(nl);
            for (int k = 0; k < 4; k++) sb.append("   ").append(QuizQuestion.letter(k)).append(") ").append(q.getOption(k)).append(nl);
            sb.append("   Student answer: ").append(picked[i] < 0 ? "(no answer)" : "" + QuizQuestion.letter(picked[i])).append(nl);
            sb.append("   Correct answer: ").append(QuizQuestion.letter(q.getCorrect())).append(nl);
            sb.append("   Result: ").append(picked[i] == q.getCorrect() ? "CORRECT" : "INCORRECT").append(nl);
            sb.append("   Explanation: ").append(q.getExplanation().replace('\n', ' ')).append(nl);
        }
        sb.append(nl);
        return sb.toString();
    }

    /** Appends a block to the log file. Returns false if the file could not be written. */
    public static synchronized boolean append(String block) {
        try (PrintWriter w = new PrintWriter(new OutputStreamWriter(new FileOutputStream(FILE, true), "UTF-8"))) {
            w.print(block);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** The most recent question texts this student already got for this chapter (up to `limit`). */
    public static synchronized String[] recentQuestions(int userId, String courseCode, int chapterNo, int limit) {
        File f = new File(FILE);
        String[] all = new String[64];
        int n = 0;
        if (!f.exists()) return new String[0];
        boolean idOk = false, chOk = false;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("=== PRACTICE TEST")) {
                    idOk = false;
                    chOk = false;
                } else if (line.startsWith("Student: ")) {
                    idOk = line.endsWith("(id " + userId + ")");
                } else if (line.startsWith("Chapter: ")) {
                    chOk = line.startsWith("Chapter: " + courseCode + " chapter " + chapterNo + " - ");
                } else if (idOk && chOk && line.length() > 3 && line.charAt(0) == 'Q' && Character.isDigit(line.charAt(1))) {
                    int c = line.indexOf(": ");
                    if (c > 0) {
                        if (n == all.length) all = Arrays.copyOf(all, n * 2);
                        all[n++] = line.substring(c + 2).trim();
                    }
                }
            }
        } catch (IOException e) {
            return new String[0];
        }
        int from = Math.max(0, n - limit);
        return Arrays.copyOfRange(all, from, n);
    }
}
