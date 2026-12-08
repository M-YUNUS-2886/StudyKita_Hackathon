package data;

import model.*;
import ai.*;

import java.io.*;
import java.util.Arrays;

/**
 * Reads and writes every .txt data file and exports reports.
 *
 * FILE FORMATS ('|' separated, one record per line):
 *   users.txt        id|username|passwordHash(SHA-256)|fullName|role|fieldOfStudy|formLevel   role = STUDENT / TEACHER
 *   courses.txt      code|title|form|teacherId|targetHours
 *   enrollments.txt  courseCode|studentId   (students who can access a class)
 *   chapters.txt     courseCode|number|title|slidesFile|aiSummary   (slide PDFs are copied into slides/)
 *   homework.txt     id|courseCode|title|resource|dueDate
 *   submissions.txt  homeworkId|studentId|proofFileName|submitted|date
 *   study_items.txt  type|id|ownerId|courseCode|topic|note|minutes|completed|extra|dueDate|completedDate
 *                    type = READING (extra = pages) or PRACTICE (extra = questions)
 *   friends.txt      userA|userB
 *   groups.txt       id|name|memberId,memberId,...
 *   messages.txt     chatKey|senderId|time|text        chatKey = dm:smallerId-largerId or g:groupId
 *   study_report.txt generated report      ai_log.txt  AI replies (written by AIHelper)
 */
public class FileManager {
    public static final String SLIDES_DIR = "slides", SUBMISSIONS_DIR = "submissions";
    public static final String USERS = "users.txt", COURSES = "courses.txt", CHAPTERS = "chapters.txt",
            HOMEWORK = "homework.txt", SUBS = "submissions.txt", ITEMS = "study_items.txt",
            FRIENDS = "friends.txt", GROUPS = "groups.txt", MESSAGES = "messages.txt", ENROLLMENTS = "enrollments.txt",
            REPORT_FILE = "study_report.txt";

    /** Loads every file; missing files are skipped and bad lines are reported then ignored. */
    public void loadAll(StudyManager m) {
        String[] f = {USERS, COURSES, CHAPTERS, HOMEWORK, SUBS, ITEMS, FRIENDS, GROUPS, MESSAGES, ENROLLMENTS};
        for (int kind = 0; kind < f.length; kind++) {
            String[] lines = readLines(f[kind]);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].trim().isEmpty()) continue;
                try {
                    parseInto(kind, lines[i], m);
                } catch (IllegalArgumentException e) {
                    System.out.println("Skipped bad line in " + f[kind] + ": " + e.getMessage());
                }
            }
        }
    }

    private void parseInto(int kind, String line, StudyManager m) {
        switch (kind) {
            case 0: m.addUser(User.fromFileString(line)); break;
            case 1: m.addCourse(Course.fromFileString(line)); break;
            case 2: m.addChapter(Chapter.fromFileString(line)); break;
            case 3: m.addHomework(Homework.fromFileString(line)); break;
            case 4: {
                Submission s = Submission.fromFileString(line);
                m.saveProof(s.getHomeworkId(), s.getStudentId(), s.getProof());
                if (s.isSubmitted()) m.submit(s.getHomeworkId(), s.getStudentId(), s.getDate());
                break;
            }
            case 5: m.addItem(parseItem(line)); break;
            case 6: {
                Friendship fr = Friendship.fromFileString(line);
                m.addFriendship(fr.connectsFirst(), fr.connectsSecond());
                break;
            }
            case 7: m.addGroup(ChatGroup.fromFileString(line)); break;
            case 8: m.addMessage(ChatMessage.fromFileString(line)); break;
            default: {
                Enrollment en = Enrollment.fromFileString(line);
                m.enroll(en.getCourseCode(), en.getStudentId());
            }
        }
    }

    private StudyItem parseItem(String line) {
        String[] p = line.split("\\|");
        if (p.length != 11) throw new IllegalArgumentException("Bad item line: " + line);
        try {
            int id = Integer.parseInt(p[1].trim());
            int owner = Integer.parseInt(p[2].trim());
            int minutes = Integer.parseInt(p[6].trim());
            boolean done = Boolean.parseBoolean(p[7].trim());
            int extra = Integer.parseInt(p[8].trim());
            if (p[0].equals("READING")) return new ReadingTask(id, owner, p[3], p[4], p[5], minutes, done, p[9], p[10], extra);
            if (p[0].equals("PRACTICE")) return new PracticeTask(id, owner, p[3], p[4], p[5], minutes, done, p[9], p[10], extra);
            throw new IllegalArgumentException("Unknown item type: " + p[0]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad number in line: " + line);
        }
    }

    private String[] readLines(String file) {
        String[] out = new String[32];
        int n = 0;
        File f = new File(file);
        if (!f.exists()) return new String[0];
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (n == out.length) out = Arrays.copyOf(out, n * 2);
                out[n++] = line;
            }
        } catch (IOException e) {
            System.out.println("Could not read " + file + ": " + e.getMessage());
        }
        return Arrays.copyOf(out, n);
    }

    private PrintWriter open(String file) throws IOException {
        return new PrintWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"));
    }

    /** Saves every array back to its .txt file. */
    public void saveAll(StudyManager m) {
        try (PrintWriter w = open(USERS)) {
            for (int i = 0; i < m.getUserCount(); i++) w.println(m.getUser(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save users: " + e.getMessage()); }
        try (PrintWriter w = open(COURSES)) {
            for (int i = 0; i < m.getCourseCount(); i++) w.println(m.getCourse(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save courses: " + e.getMessage()); }
        try (PrintWriter w = open(CHAPTERS)) {
            for (int i = 0; i < m.getChapterCount(); i++) w.println(m.getChapter(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save chapters: " + e.getMessage()); }
        try (PrintWriter w = open(HOMEWORK)) {
            for (int i = 0; i < m.getHomeworkCount(); i++) w.println(m.getHomework(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save homework: " + e.getMessage()); }
        try (PrintWriter w = open(SUBS)) {
            for (int i = 0; i < m.getSubmissionCount(); i++) w.println(m.getSubmission(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save submissions: " + e.getMessage()); }
        try (PrintWriter w = open(ITEMS)) {
            for (int i = 0; i < m.getItemCount(); i++) w.println(m.getItem(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save tasks: " + e.getMessage()); }
        try (PrintWriter w = open(FRIENDS)) {
            for (int i = 0; i < m.getFriendshipCount(); i++) w.println(m.getFriendship(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save friends: " + e.getMessage()); }
        try (PrintWriter w = open(GROUPS)) {
            for (int i = 0; i < m.getGroupCount(); i++) w.println(m.getGroup(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save groups: " + e.getMessage()); }
        try (PrintWriter w = open(ENROLLMENTS)) {
            for (int i = 0; i < m.getEnrollmentCount(); i++) w.println(m.getEnrollment(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save enrollments: " + e.getMessage()); }
        try (PrintWriter w = open(MESSAGES)) {
            for (int i = 0; i < m.getMessageCount(); i++) w.println(m.getMessage(i).toFileString());
        } catch (IOException e) { System.out.println("Could not save messages: " + e.getMessage()); }
    }

    /** Copies a chapter's lecture-slides PDF into the slides/ folder and returns the stored relative path. */
    public String storeSlides(String courseCode, int chapterNo, File src) throws IOException {
        File dir = new File(SLIDES_DIR);
        if (!dir.exists()) dir.mkdirs();
        String safe = src.getName().replace('|', '_').replace(' ', '_');
        File dst = new File(dir, courseCode + "_ch" + chapterNo + "_" + safe);
        if (!dst.getCanonicalPath().equals(src.getCanonicalPath())) {
            java.nio.file.Files.copy(src.toPath(), dst.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return SLIDES_DIR + "/" + dst.getName();
    }

        /** Copies a student's homework proof file into submissions/ and returns the stored relative path. */
    public String storeSubmission(int homeworkId, int studentId, File src) throws IOException {
        File dir = new File(SUBMISSIONS_DIR);
        if (!dir.exists()) dir.mkdirs();
        String safe = src.getName().replace('|', '_').replace(' ', '_');
        File dst = new File(dir, homeworkId + "_" + studentId + "_" + safe);
        if (!dst.getCanonicalPath().equals(src.getCanonicalPath())) {
            java.nio.file.Files.copy(src.toPath(), dst.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return SUBMISSIONS_DIR + "/" + dst.getName();
    }
    
    /** Writes report text to study_report.txt. */
    public boolean exportReport(String text) {
        try (PrintWriter w = open(REPORT_FILE)) {
            w.print(text);
            return true;
        } catch (IOException e) {
            System.out.println("Could not write report: " + e.getMessage());
            return false;
        }
    }
}
