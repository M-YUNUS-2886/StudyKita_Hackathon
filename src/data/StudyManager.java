package data;

import model.*;

import java.time.LocalDate;
import java.util.Arrays;

/**
 * Holds ALL application data in PLAIN ARRAYS, each with its own int counter.
 * Searching, adding, listing, completing and deleting (shifting items left) use loops.
 * Arrays.copyOf is used only to make an array bigger when it is full.
 */
public class StudyManager {
    private User[] users = new User[16];            private int userCount = 0;
    private Course[] courses = new Course[16];      private int courseCount = 0;
    private Chapter[] chapters = new Chapter[64];   private int chapterCount = 0;
    private Homework[] homework = new Homework[32]; private int homeworkCount = 0;
    private Submission[] subs = new Submission[64]; private int subCount = 0;
    private StudyItem[] items = new StudyItem[64];  private int itemCount = 0;
    private Friendship[] friends = new Friendship[32]; private int friendCount = 0;
    private ChatGroup[] groups = new ChatGroup[16]; private int groupCount = 0;
    private ChatMessage[] messages = new ChatMessage[128]; private int messageCount = 0;
    private Enrollment[] enrollments = new Enrollment[64]; private int enrollCount = 0;

    // ================= users =================
    public boolean addUser(User u) {
        if (findUserById(u.getId()) != null || findUserByUsername(u.getUsername()) != null) return false;
        if (userCount == users.length) users = Arrays.copyOf(users, userCount * 2);
        users[userCount++] = u;
        return true;
    }
    public User findUserById(int id) {
        for (int i = 0; i < userCount; i++) if (users[i].getId() == id) return users[i];
        return null;
    }
    public User findUserByUsername(String name) {
        for (int i = 0; i < userCount; i++) if (users[i].getUsername().equalsIgnoreCase(name.trim())) return users[i];
        return null;
    }
    public int nextUserId() {
        int max = 0;
        for (int i = 0; i < userCount; i++) if (users[i].getId() > max) max = users[i].getId();
        return max + 1;
    }
    public int getUserCount() { return userCount; }
    public User getUser(int i) { return users[i]; }
    public int studentCount() {
        int n = 0;
        for (int i = 0; i < userCount; i++) if (users[i].isStudent()) n++;
        return n;
    }

    // ================= enrollments (who can access a class) =================
    /** Adds a student to a class. Returns false for unknown class/student, a teacher id, or a duplicate. */
    public boolean enroll(String code, int studentId) {
        User u = findUserById(studentId);
        Course course = findCourse(code);
        if (u == null || !u.isStudent() || course == null || isEnrolled(code, studentId)) return false;
        if (!u.getFormLevel().equals(course.getForm())) return false;     // only students of the same form
        if (enrollCount == enrollments.length) enrollments = Arrays.copyOf(enrollments, enrollCount * 2);
        enrollments[enrollCount++] = new Enrollment(code, studentId);
        return true;
    }
    public boolean isEnrolled(String code, int studentId) {
        for (int i = 0; i < enrollCount; i++) {
            if (enrollments[i].getStudentId() == studentId && enrollments[i].getCourseCode().equalsIgnoreCase(code)) return true;
        }
        return false;
    }
    public int enrolledCount(String code) {
        int n = 0;
        for (int i = 0; i < enrollCount; i++) if (enrollments[i].getCourseCode().equalsIgnoreCase(code)) n++;
        return n;
    }
    public User[] enrolledStudents(String code) {
        User[] out = new User[enrolledCount(code)];
        int k = 0;
        for (int i = 0; i < enrollCount; i++) {
            if (enrollments[i].getCourseCode().equalsIgnoreCase(code)) out[k++] = findUserById(enrollments[i].getStudentId());
        }
        return out;
    }
    /** Replaces the whole student list of a class (used by Add / Edit class). */
    public void setEnrollments(String code, int[] ids, int count) {
        removeEnrollmentsOf(code);
        for (int k = 0; k < count; k++) enroll(code, ids[k]);
    }
    private void removeEnrollmentsOf(String code) {
        int i = 0;
        while (i < enrollCount) {
            if (enrollments[i].getCourseCode().equalsIgnoreCase(code)) {
                for (int k = i; k < enrollCount - 1; k++) enrollments[k] = enrollments[k + 1];
                enrollments[--enrollCount] = null;
            } else i++;
        }
    }
    public int getEnrollmentCount() { return enrollCount; }
    public Enrollment getEnrollment(int i) { return enrollments[i]; }

    // ================= courses & chapters =================
    public boolean addCourse(Course c) {
        if (findCourse(c.getCode()) != null) return false;
        if (courseCount == courses.length) courses = Arrays.copyOf(courses, courseCount * 2);
        courses[courseCount++] = c;
        return true;
    }
    public Course findCourse(String code) {
        for (int i = 0; i < courseCount; i++) if (courses[i].getCode().equalsIgnoreCase(code.trim())) return courses[i];
        return null;
    }
    public int getCourseCount() { return courseCount; }
    public Course getCourse(int i) { return courses[i]; }

    /** Deletes a course and everything that belongs to it (chapters, homework, submissions, tasks). */
    public boolean deleteCourse(String code) {
        int idx = -1;
        for (int i = 0; i < courseCount; i++) if (courses[i].getCode().equalsIgnoreCase(code)) { idx = i; break; }
        if (idx == -1) return false;
        for (int i = idx; i < courseCount - 1; i++) courses[i] = courses[i + 1];
        courses[--courseCount] = null;
        removeEnrollmentsOf(code);

        int i = 0;
        while (i < chapterCount) {
            if (chapters[i].getCourseCode().equalsIgnoreCase(code)) {
                for (int k = i; k < chapterCount - 1; k++) chapters[k] = chapters[k + 1];
                chapters[--chapterCount] = null;
            } else i++;
        }
        i = 0;
        while (i < homeworkCount) {
            if (homework[i].getCourseCode().equalsIgnoreCase(code)) deleteHomework(homework[i].getId());
            else i++;
        }
        i = 0;
        while (i < itemCount) {
            if (items[i].getCourseCode().equalsIgnoreCase(code)) removeItemAt(i);
            else i++;
        }
        return true;
    }

    public void addChapter(Chapter c) {
        if (chapterCount == chapters.length) chapters = Arrays.copyOf(chapters, chapterCount * 2);
        chapters[chapterCount++] = c;
    }
    public int chapterCountFor(String code) {
        int n = 0;
        for (int i = 0; i < chapterCount; i++) if (chapters[i].getCourseCode().equalsIgnoreCase(code)) n++;
        return n;
    }
    /** Chapters of one course, in file order. */
    public Chapter[] chaptersOf(String code) {
        Chapter[] out = new Chapter[chapterCountFor(code)];
        int k = 0;
        for (int i = 0; i < chapterCount; i++) if (chapters[i].getCourseCode().equalsIgnoreCase(code)) out[k++] = chapters[i];
        return out;
    }
    public Chapter findChapter(String code, int number) {
        for (int i = 0; i < chapterCount; i++) {
            if (chapters[i].getCourseCode().equalsIgnoreCase(code) && chapters[i].getNumber() == number) return chapters[i];
        }
        return null;
    }
    public int getChapterCount() { return chapterCount; }
    public Chapter getChapter(int i) { return chapters[i]; }

    // ================= homework & submissions =================
    public void addHomework(Homework h) {
        if (homeworkCount == homework.length) homework = Arrays.copyOf(homework, homeworkCount * 2);
        homework[homeworkCount++] = h;
    }
    public int nextHomeworkId() {
        int max = 0;
        for (int i = 0; i < homeworkCount; i++) if (homework[i].getId() > max) max = homework[i].getId();
        return max + 1;
    }
    public Homework findHomework(int id) {
        for (int i = 0; i < homeworkCount; i++) if (homework[i].getId() == id) return homework[i];
        return null;
    }
    public int getHomeworkCount() { return homeworkCount; }
    public Homework getHomework(int i) { return homework[i]; }
    public int homeworkCountFor(String code) {
        int n = 0;
        for (int i = 0; i < homeworkCount; i++) if (homework[i].getCourseCode().equalsIgnoreCase(code)) n++;
        return n;
    }

    public boolean deleteHomework(int id) {
        int idx = -1;
        for (int i = 0; i < homeworkCount; i++) if (homework[i].getId() == id) { idx = i; break; }
        if (idx == -1) return false;
        for (int i = idx; i < homeworkCount - 1; i++) homework[i] = homework[i + 1];
        homework[--homeworkCount] = null;
        int i = 0;                                   // remove its submissions
        while (i < subCount) {
            if (subs[i].getHomeworkId() == id) {
                for (int k = i; k < subCount - 1; k++) subs[k] = subs[k + 1];
                subs[--subCount] = null;
            } else i++;
        }
        return true;
    }

    public Submission findSubmission(int homeworkId, int studentId) {
        for (int i = 0; i < subCount; i++) {
            if (subs[i].getHomeworkId() == homeworkId && subs[i].getStudentId() == studentId) return subs[i];
        }
        return null;
    }
    public int getSubmissionCount() { return subCount; }
    public Submission getSubmission(int i) { return subs[i]; }

    private Submission getOrCreateSubmission(int homeworkId, int studentId) {
        Submission s = findSubmission(homeworkId, studentId);
        if (s == null) {
            if (subCount == subs.length) subs = Arrays.copyOf(subs, subCount * 2);
            s = new Submission(homeworkId, studentId, "-", false, "-");
            subs[subCount++] = s;
        }
        return s;
    }
    /** Attaches (or replaces) the proof file name; use "-" to remove it. */
    public void saveProof(int homeworkId, int studentId, String proof) {
        getOrCreateSubmission(homeworkId, studentId).setProof(proof);
    }
    public void submit(int homeworkId, int studentId, String date) {
        getOrCreateSubmission(homeworkId, studentId).submit(date);
    }
    public boolean isSubmitted(int homeworkId, int studentId) {
        Submission s = findSubmission(homeworkId, studentId);
        return s != null && s.isSubmitted();
    }
    public int submittedCount(int homeworkId) {
        int n = 0;
        for (int i = 0; i < subCount; i++) if (subs[i].getHomeworkId() == homeworkId && subs[i].isSubmitted()) n++;
        return n;
    }

    // ================= personal study tasks =================
    public void addItem(StudyItem it) {
        if (itemCount == items.length) items = Arrays.copyOf(items, itemCount * 2);
        items[itemCount++] = it;
    }
    public int nextItemId() {
        int max = 0;
        for (int i = 0; i < itemCount; i++) if (items[i].getId() > max) max = items[i].getId();
        return max + 1;
    }
    public StudyItem findItem(int id, int ownerId) {
        for (int i = 0; i < itemCount; i++) if (items[i].getId() == id && items[i].getOwnerId() == ownerId) return items[i];
        return null;
    }
    public boolean markComplete(int id, int ownerId, String date) {
        StudyItem it = findItem(id, ownerId);
        if (it == null) return false;
        it.markCompleted(date);
        return true;
    }
    public boolean markIncomplete(int id, int ownerId) {
        StudyItem it = findItem(id, ownerId);
        if (it == null) return false;
        it.markIncomplete();
        return true;
    }
    public boolean deleteItem(int id, int ownerId) {
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getId() == id && items[i].getOwnerId() == ownerId) { removeItemAt(i); return true; }
        }
        return false;
    }
    private void removeItemAt(int index) {
        for (int i = index; i < itemCount - 1; i++) items[i] = items[i + 1];
        items[--itemCount] = null;
    }
    public int getItemCount() { return itemCount; }
    public StudyItem getItem(int i) { return items[i]; }

    public int minutesOnDate(int ownerId, String date) {
        int sum = 0;
        for (int i = 0; i < itemCount; i++) {
            if (items[i].getOwnerId() == ownerId && items[i].isCompleted()
                    && items[i].getCompletedDate().equals(date)) sum += items[i].getDurationMinutes();
        }
        return sum;
    }
    /** Consecutive days (ending today or yesterday) with at least one completed task. */
    public int streak(int ownerId, LocalDate today) {
        LocalDate d = today;
        if (minutesOnDate(ownerId, d.toString()) == 0) d = d.minusDays(1);
        int days = 0;
        while (minutesOnDate(ownerId, d.toString()) > 0) { days++; d = d.minusDays(1); }
        return days;
    }
    public int completedCount(int ownerId) {
        int n = 0;
        for (int i = 0; i < itemCount; i++) if (items[i].getOwnerId() == ownerId && items[i].isCompleted()) n++;
        return n;
    }
    public int totalCount(int ownerId) {
        int n = 0;
        for (int i = 0; i < itemCount; i++) if (items[i].getOwnerId() == ownerId) n++;
        return n;
    }

    // ================= friends =================
    /** Returns false if already friends, same person, or either id is unknown. */
    public boolean addFriendship(int a, int b) {
        if (a == b || findUserById(a) == null || findUserById(b) == null || areFriends(a, b)) return false;
        if (friendCount == friends.length) friends = Arrays.copyOf(friends, friendCount * 2);
        friends[friendCount++] = new Friendship(a, b);
        return true;
    }
    public boolean areFriends(int a, int b) {
        for (int i = 0; i < friendCount; i++) if (friends[i].connects(a, b)) return true;
        return false;
    }
    public int getFriendshipCount() { return friendCount; }
    public Friendship getFriendship(int i) { return friends[i]; }
    public User[] friendsOf(int userId) {
        int n = 0;
        for (int i = 0; i < friendCount; i++) if (friends[i].involves(userId)) n++;
        User[] out = new User[n];
        int k = 0;
        for (int i = 0; i < friendCount; i++) {
            if (friends[i].involves(userId)) out[k++] = findUserById(friends[i].otherThan(userId));
        }
        return out;
    }

    // ================= groups & messages =================
    public void addGroup(ChatGroup g) {
        if (groupCount == groups.length) groups = Arrays.copyOf(groups, groupCount * 2);
        groups[groupCount++] = g;
    }
    public int nextGroupId() {
        int max = 0;
        for (int i = 0; i < groupCount; i++) if (groups[i].getId() > max) max = groups[i].getId();
        return max + 1;
    }
    public int getGroupCount() { return groupCount; }
    public ChatGroup getGroup(int i) { return groups[i]; }
    public ChatGroup[] groupsOf(int userId) {
        int n = 0;
        for (int i = 0; i < groupCount; i++) if (groups[i].hasMember(userId)) n++;
        ChatGroup[] out = new ChatGroup[n];
        int k = 0;
        for (int i = 0; i < groupCount; i++) if (groups[i].hasMember(userId)) out[k++] = groups[i];
        return out;
    }

    public void addMessage(ChatMessage m) {
        if (messageCount == messages.length) messages = Arrays.copyOf(messages, messageCount * 2);
        messages[messageCount++] = m;
    }
    public int getMessageCount() { return messageCount; }
    public ChatMessage getMessage(int i) { return messages[i]; }
    public ChatMessage[] messagesFor(String key) {
        int n = 0;
        for (int i = 0; i < messageCount; i++) if (messages[i].getChatKey().equals(key)) n++;
        ChatMessage[] out = new ChatMessage[n];
        int k = 0;
        for (int i = 0; i < messageCount; i++) if (messages[i].getChatKey().equals(key)) out[k++] = messages[i];
        return out;
    }

    // ================= report =================
    /** Readable report: a student sees their own work, a teacher sees their classes and all students. */
    public String buildReport(User viewer) {
        String nl = System.lineSeparator();
        StringBuilder sb = new StringBuilder();
        sb.append("===== STUDYKITA REPORT =====").append(nl);
        sb.append("For: ").append(viewer.getFullName()).append(" (").append(viewer.getRole()).append(")  ")
          .append(LocalDate.now()).append(nl).append(nl);
        if (viewer.isTeacher()) {
            for (int c = 0; c < courseCount; c++) {
                if (courses[c].getTeacherId() != viewer.getId()) continue;
                sb.append("Class: ").append(courses[c]).append(nl);
                for (int h = 0; h < homeworkCount; h++) {
                    if (!homework[h].getCourseCode().equals(courses[c].getCode())) continue;
                    sb.append("  Homework '").append(homework[h].getTitle()).append("' due ").append(homework[h].getDue())
                      .append(": ").append(submittedCount(homework[h].getId())).append("/").append(enrolledCount(courses[c].getCode()))
                      .append(" submitted").append(nl);
                }
                sb.append(nl);
            }
        }
        for (int u = 0; u < userCount; u++) {
            User s = users[u];
            if (!s.isStudent() || (viewer.isStudent() && s.getId() != viewer.getId())) continue;
            sb.append("Student: ").append(s.getFullName()).append(" - ").append(completedCount(s.getId()))
              .append("/").append(totalCount(s.getId())).append(" tasks done, streak ")
              .append(streak(s.getId(), LocalDate.now())).append(" days").append(nl);
            for (int i = 0; i < itemCount; i++) {
                if (items[i].getOwnerId() == s.getId()) sb.append("    - ").append(items[i]).append(nl);
            }
            sb.append(nl);
        }
        return sb.toString();
    }
}
