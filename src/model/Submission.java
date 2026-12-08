package model;

/**
 * A student's work on one homework: an imported proof file and whether it was sent.
 * File (submissions.txt): homeworkId|studentId|proof|submitted|date
 */
public class Submission {
    private int homeworkId;
    private int studentId;
    private String proof;        // file name or "-"
    private boolean submitted;
    private String date;         // submission date or "-"

    public Submission(int homeworkId, int studentId, String proof, boolean submitted, String date) {
        this.homeworkId = homeworkId;
        this.studentId = studentId;
        this.proof = (proof == null || proof.isEmpty()) ? "-" : proof.replace('|', '/');
        this.submitted = submitted;
        this.date = (date == null || date.isEmpty()) ? "-" : date;
    }

    public int getHomeworkId() { return homeworkId; }
    public int getStudentId() { return studentId; }
    public String getProof() { return proof; }
    public boolean isSubmitted() { return submitted; }
    public String getDate() { return date; }
    public void setProof(String p) { this.proof = (p == null || p.isEmpty()) ? "-" : p.replace('|', '/'); }
    public void submit(String d) { this.submitted = true; this.date = d; }

    public String toFileString() {
        return homeworkId + "|" + studentId + "|" + proof + "|" + submitted + "|" + date;
    }

    public static Submission fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length != 5) throw new IllegalArgumentException("Bad submission line: " + line);
        try {
            return new Submission(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), p[2],
                    Boolean.parseBoolean(p[3].trim()), p[4]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad submission ids: " + line);
        }
    }
}
