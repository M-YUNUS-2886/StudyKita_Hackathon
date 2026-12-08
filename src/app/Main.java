package app;

import model.*;
import data.*;
import ai.*;
import ui.*;

import javax.swing.*;
import java.time.LocalDate;

/**
 * Starts StudyKita: loads the .txt files into plain arrays, seeds demo data on the
 * first run, opens the window and asks the user to log in. Data is saved on exit.
 */
public class Main {
    public static final String DEMO_PASSWORD = "Study123!";

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception e) {
            // keep default look and feel
        }
        final StudyManager manager = new StudyManager();
        final FileManager files = new FileManager();
        final AIHelper ai = new AIHelper();
        files.loadAll(manager);
        if (manager.getUserCount() == 0) {
            seedDemoData(manager);
            files.saveAll(manager);
        }
        SwingUtilities.invokeLater(() -> {
            AppFrame frame = new AppFrame(manager, files, ai);
            frame.setVisible(true);
            frame.promptLogin();
        });
    }

    // ------------------------------------------------------------------ demo data
    private static void user(StudyManager m, int id, String username, String full, String role) {
        m.addUser(new User(id, username, User.hash(DEMO_PASSWORD), full, role));
    }

    private static void student(StudyManager m, int id, String username, String full, String form) {
        m.addUser(new User(id, username, User.hash(DEMO_PASSWORD), full, User.STUDENT, "-", form));
    }

    private static void teacher(StudyManager m, int id, String username, String full, String field) {
        m.addUser(new User(id, username, User.hash(DEMO_PASSWORD), full, User.TEACHER, field));
    }

    private static void chapters(StudyManager m, String code, String[] titles) {
        for (int i = 0; i < titles.length; i++) m.addChapter(new Chapter(code, i + 1, titles[i]));
    }

    /** daysAgo >= 0 means completed that many days ago; -1 means pending, planned dueOffset days from today. */
    private static void task(StudyManager m, int owner, String code, String topic, String note, int mins,
                             boolean reading, int dueOffset, int daysAgo) {
        LocalDate today = LocalDate.now();
        boolean done = daysAgo >= 0;
        String due = (done ? today.minusDays(daysAgo) : today.plusDays(dueOffset)).toString();
        String doneOn = done ? today.minusDays(daysAgo).toString() : "-";
        int id = m.nextItemId();
        if (reading) m.addItem(new ReadingTask(id, owner, code, topic, note, mins, done, due, doneOn, 10));
        else m.addItem(new PracticeTask(id, owner, code, topic, note, mins, done, due, doneOn, 10));
    }

    private static void chat(StudyManager m, String key, int sender, String time, String text) {
        m.addMessage(new ChatMessage(key, sender, time, text));
    }

    private static void seedDemoData(StudyManager m) {
        LocalDate today = LocalDate.now();
        teacher(m, 1, "syahmi", "Syahmi Akmal", "Mathematics");
        teacher(m, 2, "kavita", "Kavita Devi", "Chemistry");
        teacher(m, 3, "fahmi", "Fahmi Hassan", "Physics");
        user(m, 4, "aisyah", "Nur Aisyah", User.STUDENT);
        user(m, 5, "hana", "Hana", User.STUDENT);
        user(m, 6, "hakim", "Hakim", User.STUDENT);
        user(m, 7, "meilin", "Mei Lin", User.STUDENT);
        user(m, 8, "arjun", "Arjun", User.STUDENT);
        student(m, 9, "danial", "Danial", "Form 5");      // other form: cannot be added to the Form 4 classes

        m.addCourse(new Course("PHY", "Physics", "Form 4", 3, 20));
        m.addCourse(new Course("MATH", "Mathematics", "Form 4", 1, 30));
        m.addCourse(new Course("CHEM", "Chemistry", "Form 4", 2, 20));
        String[] codes = {"PHY", "MATH", "CHEM"};
        for (int c = 0; c < codes.length; c++) {
            for (int s = 4; s <= 8; s++) m.enroll(codes[c], s);
        }
        chapters(m, "PHY", new String[]{"Measurement", "Force and Motion I", "Gravitation", "Heat", "Waves", "Light and Optics"});
        chapters(m, "MATH", new String[]{"Quadratic Functions and Equations", "Number Bases", "Logical Reasoning",
                "Operations on Sets", "Network in Graph Theory", "Linear Inequalities in Two Variables",
                "Graphs of Motion", "Measures of Dispersion", "Probability of Combined Events", "Consumer Mathematics"});
        chapters(m, "CHEM", new String[]{"Introduction to Chemistry", "Matter and the Atomic Structure",
                "The Mole Concept, Chemical Formula and Equation", "The Periodic Table of Elements", "Chemical Bond",
                "Acid, Base and Salt"});

        java.io.File demoSlides = new java.io.File("slides/MATH_ch2_number_bases.pdf");
        if (demoSlides.exists()) m.findChapter("MATH", 2).setSlidesFile("slides/MATH_ch2_number_bases.pdf");
        m.findChapter("MATH", 2).setSummary("Demo summary (sample text, not AI generated):\n"
                + "- A number base says how many digits are used: base 2 uses 0 and 1, base 8 uses 0-7.\n"
                + "- Convert to base 10 by multiplying each digit by a power of the base.\n"
                + "- Convert from base 10 by repeated division and reading the remainders upwards.\n\n"
                + "Key terms: base, place value, remainder, binary.");
        m.addHomework(new Homework(1, "MATH", "Quadratic Equations", "Text Book Pg 19", today.plusDays(4).toString()));
        m.addHomework(new Homework(2, "MATH", "Number Bases", "Text Book Pg 22", today.plusDays(10).toString()));
        m.addHomework(new Homework(3, "PHY", "Measurement Worksheet", "Activity Book Pg 20", today.plusDays(6).toString()));
        m.addHomework(new Homework(4, "CHEM", "Atomic Structure Notes", "Writing", today.plusDays(8).toString()));
        int[] doneHana = {5, 6, 7};
        for (int i = 0; i < doneHana.length; i++) {
            m.saveProof(1, doneHana[i], "answers.pdf");
            m.submit(1, doneHana[i], today.toString());
        }
        m.saveProof(2, 8, "bases.pdf");
        m.submit(2, 8, today.toString());

        // Aisyah: 12 tasks (8 done over a 5 day streak), 3 planned for today
        task(m, 4, "MATH", "Quadratic equations", "Chapter 2", 35, false, 0, -1);
        task(m, 4, "PHY", "Gravitation", "Chapter 3", 30, true, 0, -1);
        task(m, 4, "CHEM", "Chemical Bond", "Chapter 5", 25, false, 0, 0);
        task(m, 4, "MATH", "Number Bases drill", "Chapter 2", 40, false, 3, -1);
        task(m, 4, "CHEM", "Acid, Base and Salt notes", "Chapter 6", 30, true, 5, -1);
        for (int d = 1; d <= 4; d++) task(m, 4, "MATH", "Revision day " + d, "Chapter 1", 75, false, 0, d);
        for (int d = 1; d <= 3; d++) task(m, 4, "PHY", "Notes review " + d, "Chapter 1", 45, true, 0, d);

        int[] ids = {5, 6, 7, 8};
        int[] streaks = {9, 7, 4, 2};
        for (int i = 0; i < ids.length; i++) {
            for (int d = 0; d < streaks[i]; d++) task(m, ids[i], "MATH", "Daily revision", "Chapter 1", 30, true, 0, d);
            m.addFriendship(4, ids[i]);
        }

        m.addGroup(new ChatGroup(1, "Physics Project", new int[]{4, 5, 8}, 3));
        m.addGroup(new ChatGroup(2, "Study Group", new int[]{4, 5, 6, 7, 8}, 5));
        m.addGroup(new ChatGroup(3, "Past Years", new int[]{4, 6, 7}, 3));

        String hana = "dm:4-5";
        chat(m, hana, 5, "4:12 PM", "Hey Aisyah! How are the quadratic equations going?");
        chat(m, hana, 4, "4:13 PM", "I'm okay with factorising, but completing the square still trips me up.");
        chat(m, hana, 5, "4:14 PM", "That one took me a while too. Want to try a couple of examples together?");
        chat(m, hana, 4, "4:15 PM", "Yes please! Are you free at 5? I can bring the practice questions.");
        chat(m, hana, 5, "4:16 PM", "5 works! I'll bring my notes so we can compare steps.");
        String teacher = "dm:1-4";
        chat(m, teacher, 4, "4:12 PM", "Hello teacher! I still don't know much about quadratic equations. Can teacher help me with this?");
        chat(m, teacher, 1, "4:13 PM", "Hi, Aisyah! Yes, I can help you with the quadratics but I am busy at the moment. Later I'll help you.");
        chat(m, teacher, 4, "4:14 PM", "Alright teacher!");
        String proj = "g:1";
        chat(m, proj, 5, "12:32 PM", "Hey guys! When are we going start our rocket prototyping?");
        chat(m, proj, 4, "12:33 PM", "We can start today. Do we have the materials to build this rocket?");
        chat(m, proj, 8, "12:36 PM", "I can buy us the stuffs needed. How about we start building the rocket at 4?");
        chat(m, proj, 5, "12:36 PM", "I'm fine with 4, but I have to make some errands first");
    }
}
