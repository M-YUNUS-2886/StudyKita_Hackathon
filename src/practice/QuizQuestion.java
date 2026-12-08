package practice;

import java.util.Random;

/** One multiple-choice question written by the AI from the teacher's slides (4 options, 1 correct). */
public class QuizQuestion {
    private final String text;
    private final String[] options;
    private final int correct;          // index 0-3 of the right option
    private final String explanation;   // why the answer is correct (from the AI)

    public QuizQuestion(String text, String[] options, int correct, String explanation) {
        if (options == null || options.length != 4) throw new IllegalArgumentException("A question needs 4 options.");
        if (correct < 0 || correct > 3) throw new IllegalArgumentException("Correct answer must be A-D.");
        this.text = text;
        this.options = options;
        this.correct = correct;
        this.explanation = explanation;
    }

    public String getText() { return text; }
    public String getOption(int i) { return options[i]; }
    public int getCorrect() { return correct; }
    public String getExplanation() { return explanation; }
    public static char letter(int i) { return (char) ('A' + i); }

    /** Same question with the options in a random order (so the right answer is not always in one place). */
    public QuizQuestion shuffled(Random rnd) {
        int[] order = {0, 1, 2, 3};
        for (int i = 3; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = order[i]; order[i] = order[j]; order[j] = t;
        }
        String[] o = new String[4];
        int newCorrect = 0;
        for (int i = 0; i < 4; i++) {
            o[i] = options[order[i]];
            if (order[i] == correct) newCorrect = i;
        }
        return new QuizQuestion(text, o, newCorrect, explanation);
    }
}
