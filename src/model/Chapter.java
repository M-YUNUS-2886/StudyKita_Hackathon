package model;

/**
 * A chapter inside a course. A teacher can attach lecture slides (PDF); the AI summary of
 * those slides is stored here so students can read it.
 * File (chapters.txt): courseCode|number|title|slidesFile|summary   (new lines in the summary are saved as &#10;)
 */
public class Chapter {
    private String courseCode;
    private int number;
    private String title;
    private String slidesFile = "-";   // stored PDF path or "-"
    private String summary = "-";      // AI summary or "-"

    public Chapter(String courseCode, int number, String title) {
        if (title == null || title.trim().isEmpty()) throw new IllegalArgumentException("Chapter title is required.");
        this.courseCode = courseCode.trim().toUpperCase();
        this.number = number;
        this.title = title.trim();
    }

    public String getCourseCode() { return courseCode; }
    public int getNumber() { return number; }
    public String getTitle() { return title; }
    public String getSlidesFile() { return slidesFile; }
    public String getSummary() { return summary; }
    public boolean hasSlides() { return !slidesFile.equals("-"); }
    public boolean hasSummary() { return !summary.equals("-"); }

    public void setSlidesFile(String path) {
        this.slidesFile = (path == null || path.trim().isEmpty()) ? "-" : path.replace('|', '_').trim();
    }

    public void setSummary(String text) {
        String t = text == null ? "" : text.replace('|', '/').replace("\r", "").trim();
        this.summary = t.isEmpty() ? "-" : t;
    }

    public String toFileString() {
        return courseCode + "|" + number + "|" + title + "|" + slidesFile + "|" + summary.replace("\n", "&#10;");
    }

    public static Chapter fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length < 3 || p.length > 5) throw new IllegalArgumentException("Bad chapter line: " + line);
        try {
            Chapter c = new Chapter(p[0], Integer.parseInt(p[1].trim()), p[2]);
            if (p.length >= 4) c.setSlidesFile(p[3]);
            if (p.length == 5) c.setSummary(p[4].replace("&#10;", "\n"));
            return c;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad chapter number: " + line);
        }
    }
}
