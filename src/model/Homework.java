package model;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Homework given by a teacher to a course. File (homework.txt): id|courseCode|title|resource|dueDate */
public class Homework {
    private int id;
    private String courseCode;
    private String title;
    private String resource;   // e.g. "Text Book Pg 19"
    private String dueDate;    // yyyy-MM-dd

    public Homework(int id, String courseCode, String title, String resource, String dueDate) {
        if (title == null || title.trim().isEmpty()) throw new IllegalArgumentException("Homework title is required.");
        try {
            LocalDate.parse(dueDate.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Due date must look like 2026-12-31.");
        }
        this.id = id;
        this.courseCode = courseCode.trim().toUpperCase();
        this.title = title.trim();
        this.resource = (resource == null || resource.trim().isEmpty()) ? "-" : resource.trim();
        this.dueDate = dueDate.trim();
    }

    public int getId() { return id; }
    public String getCourseCode() { return courseCode; }
    public String getTitle() { return title; }
    public String getResource() { return resource; }
    public LocalDate getDue() { return LocalDate.parse(dueDate); }

    public String toFileString() {
        return id + "|" + courseCode + "|" + title + "|" + resource + "|" + dueDate;
    }

    public static Homework fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length != 5) throw new IllegalArgumentException("Bad homework line: " + line);
        try {
            return new Homework(Integer.parseInt(p[0].trim()), p[1], p[2], p[3], p[4]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad homework id: " + line);
        }
    }
}
