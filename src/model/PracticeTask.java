package model;

/** Practice task: problem sets, quizzes, exercises. Extra value = questions. */
public class PracticeTask extends StudyItem {
    private int questions;

    public PracticeTask(int id, int ownerId, String courseCode, String topic, String note, int minutes,
                        boolean completed, String dueDate, String completedDate, int questions) {
        super(id, ownerId, courseCode, topic, note, minutes, completed, dueDate, completedDate);
        this.questions = Math.max(questions, 0);
    }

    @Override public String getType() { return "PRACTICE"; }
    @Override public int getExtraValue() { return questions; }

    @Override
    public String getStudyTip() {
        return "Set a timer and attempt the questions without looking at notes first, then review mistakes.";
    }
}
