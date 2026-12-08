package model;

/**
 * A subject taught to a form, e.g. "Mathematics Form 4".
 * File (courses.txt): code|title|form|teacherId|targetHours
 */
public class Course {
    private String code;
    private String title;
    private String form;
    private int teacherId;
    private int targetHours;

    public Course(String code, String title, String form, int teacherId, int targetHours) {
        if (code == null || code.trim().isEmpty() || title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("Class code and subject name are required.");
        }
        if (targetHours <= 0) throw new IllegalArgumentException("Target hours must be positive.");
        this.code = code.trim().toUpperCase();
        this.title = title.trim();
        this.form = (form == null || form.trim().isEmpty()) ? "Form 4" : form.trim();
        this.teacherId = teacherId;
        this.targetHours = targetHours;
    }

    public String getCode() { return code; }
    public String getTitle() { return title; }
    public String getForm() { return form; }
    public int getTeacherId() { return teacherId; }
    public int getTargetHours() { return targetHours; }
    public void setTitle(String t) {
        if (t == null || t.trim().isEmpty()) throw new IllegalArgumentException("Subject name is required.");
        this.title = t.trim();
    }
    public void setForm(String f) { if (f != null && !f.trim().isEmpty()) this.form = f.trim(); }
    public void setTargetHours(int h) {
        if (h <= 0) throw new IllegalArgumentException("Target hours must be positive.");
        this.targetHours = h;
    }

    public String toFileString() {
        return code + "|" + title + "|" + form + "|" + teacherId + "|" + targetHours;
    }

    public static Course fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length != 5 && p.length != 6) throw new IllegalArgumentException("Bad course line: " + line);
        try {
            return new Course(p[0], p[1], p[2], Integer.parseInt(p[3].trim()), Integer.parseInt(p[4].trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad number in course line: " + line);
        }
    }

    @Override
    public String toString() { return title + " " + form; }
}
