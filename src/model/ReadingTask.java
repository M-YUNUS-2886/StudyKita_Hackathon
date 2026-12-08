package model;

/** Reading / notes-review task. Extra value = pages. */
public class ReadingTask extends StudyItem {
    private int pages;

    public ReadingTask(int id, int ownerId, String courseCode, String topic, String note, int minutes,
                       boolean completed, String dueDate, String completedDate, int pages) {
        super(id, ownerId, courseCode, topic, note, minutes, completed, dueDate, completedDate);
        this.pages = Math.max(pages, 0);
    }

    @Override public String getType() { return "READING"; }
    @Override public int getExtraValue() { return pages; }

    @Override
    public String getStudyTip() {
        return "Read in short blocks, then close the book and write a summary from memory (active recall).";
    }
}
