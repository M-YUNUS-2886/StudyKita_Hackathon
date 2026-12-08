package model;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Abstract parent of the student's personal study-plan tasks (inheritance + polymorphism).
 * Subclasses give their own study tip, type name and extra value.
 */
public abstract class StudyItem {
    protected int id;
    protected int ownerId;
    protected String courseCode;
    protected String topic;
    protected String note;          // e.g. "Chapter 2"
    protected int durationMinutes;
    protected boolean completed;
    protected String dueDate;       // planned day, yyyy-MM-dd
    protected String completedDate; // yyyy-MM-dd or "-"

    public StudyItem(int id, int ownerId, String courseCode, String topic, String note, int durationMinutes,
                     boolean completed, String dueDate, String completedDate) {
        if (topic == null || topic.trim().isEmpty()) throw new IllegalArgumentException("Task name cannot be empty.");
        if (durationMinutes <= 0) throw new IllegalArgumentException("Duration must be positive.");
        try {
            LocalDate.parse(dueDate.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Date must look like 2026-12-31.");
        }
        this.id = id;
        this.ownerId = ownerId;
        this.courseCode = courseCode.trim().toUpperCase();
        this.topic = topic.trim();
        this.note = (note == null || note.trim().isEmpty()) ? "-" : note.trim();
        this.durationMinutes = durationMinutes;
        this.completed = completed;
        this.dueDate = dueDate.trim();
        this.completedDate = (completedDate == null || completedDate.isEmpty()) ? "-" : completedDate;
    }

    public int getId() { return id; }
    public int getOwnerId() { return ownerId; }
    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public String getNote() { return note; }
    public int getDurationMinutes() { return durationMinutes; }
    public boolean isCompleted() { return completed; }
    public LocalDate getDue() { return LocalDate.parse(dueDate); }
    public String getCompletedDate() { return completedDate; }

    public void markCompleted(String date) { this.completed = true; this.completedDate = date; }
    public void markIncomplete() { this.completed = false; this.completedDate = "-"; }

    /** Each subclass returns advice that suits its kind of study. */
    public abstract String getStudyTip();
    /** READING or PRACTICE. */
    public abstract String getType();
    /** Pages (reading) or questions (practice). */
    public abstract int getExtraValue();

    /** type|id|ownerId|code|topic|note|minutes|completed|extra|dueDate|completedDate */
    public String toFileString() {
        return getType() + "|" + id + "|" + ownerId + "|" + courseCode + "|" + topic + "|" + note + "|"
                + durationMinutes + "|" + completed + "|" + getExtraValue() + "|" + dueDate + "|" + completedDate;
    }

    @Override
    public String toString() {
        return "#" + id + " [" + getType() + "] " + courseCode + " - " + topic + (completed ? " [DONE]" : " [PENDING]");
    }
}
