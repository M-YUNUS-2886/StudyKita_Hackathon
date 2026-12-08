package model;

/** A student's membership of a class. File (enrollments.txt): courseCode|studentId */
public class Enrollment {
    private String courseCode;
    private int studentId;

    public Enrollment(String courseCode, int studentId) {
        this.courseCode = courseCode.trim().toUpperCase();
        this.studentId = studentId;
    }

    public String getCourseCode() { return courseCode; }
    public int getStudentId() { return studentId; }

    public String toFileString() { return courseCode + "|" + studentId; }

    public static Enrollment fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length != 2) throw new IllegalArgumentException("Bad enrollment line: " + line);
        try {
            return new Enrollment(p[0], Integer.parseInt(p[1].trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad student id: " + line);
        }
    }
}
