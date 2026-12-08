package model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * A student or teacher account. Passwords are stored as SHA-256 hashes.
 * File (users.txt): id|username|passwordHash|fullName|role|fieldOfStudy|formLevel
 */
public class User {
    public static final String STUDENT = "STUDENT";
    public static final String TEACHER = "TEACHER";

    private int id;
    private String username;
    private String passwordHash;
    private String fullName;
    private String role;
    private String fieldOfStudy;   // teachers only, "-" when not set
    private String formLevel;      // students only: Form 1 - Form 5, "-" for teachers

    public static final String[] FORMS = {"Form 1", "Form 2", "Form 3", "Form 4", "Form 5"};

    public User(int id, String username, String passwordHash, String fullName, String role) {
        this(id, username, passwordHash, fullName, role, "-", "Form 4");
    }

    public User(int id, String username, String passwordHash, String fullName, String role, String fieldOfStudy) {
        this(id, username, passwordHash, fullName, role, fieldOfStudy, "Form 4");
    }

    public User(int id, String username, String passwordHash, String fullName, String role, String fieldOfStudy,
                String formLevel) {
        if (username == null || username.trim().isEmpty() || fullName == null || fullName.trim().isEmpty()) {
            throw new IllegalArgumentException("Username and full name are required.");
        }
        if (!STUDENT.equals(role) && !TEACHER.equals(role)) {
            throw new IllegalArgumentException("Role must be STUDENT or TEACHER.");
        }
        this.id = id;
        this.username = username.trim();
        this.passwordHash = passwordHash;
        this.fullName = fullName.trim();
        this.role = role;
        this.fieldOfStudy = (fieldOfStudy == null || fieldOfStudy.trim().isEmpty()) ? "-" : fieldOfStudy.replace('|', '/').trim();
        String f = formLevel == null ? "" : formLevel.trim();
        boolean valid = false;
        for (int i = 0; i < FORMS.length; i++) if (FORMS[i].equals(f)) valid = true;
        this.formLevel = TEACHER.equals(role) ? "-" : (valid ? f : "Form 4");
    }

    public int getId() { return id; }
    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public String getRole() { return role; }
    public String getFieldOfStudy() { return fieldOfStudy; }
    public String getFormLevel() { return formLevel; }
    public boolean hasField() { return !fieldOfStudy.equals("-"); }
    public boolean isStudent() { return STUDENT.equals(role); }
    public boolean isTeacher() { return TEACHER.equals(role); }

    public boolean checkPassword(String password) { return passwordHash.equals(hash(password)); }

    /** First given name (skips prefixes such as Nur / Siti), used in greetings. */
    public String shortName() {
        String[] t = fullName.split("\\s+");
        int i = 0;
        while (i < t.length - 1 && isPrefix(t[i])) i++;
        return t[i];
    }

    private static boolean isPrefix(String s) {
        s = s.toLowerCase();
        return s.equals("nur") || s.equals("nurul") || s.equals("siti") || s.equals("muhammad") || s.equals("mohd");
    }

    /** Name shown in lists: "Teacher Syahmi" for teachers, full name for students. */
    public String displayName() { return isTeacher() ? "Teacher " + shortName() : fullName; }

    public static String hash(String password) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(password.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < b.length; i++) sb.append(String.format("%02x", b[i]));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return password;
        }
    }

    /** Returns an error message, or null when the username is valid. */
    public static String validateUsername(String u) {
        if (u == null || u.length() < 2 || u.length() > 15) return "Username must be between 2 - 15 characters.";
        if (u.contains(" ") || u.contains("|")) return "Username cannot contain spaces or '|'.";
        return null;
    }

    /** Returns an error message, or null when the password is valid (min 4, a number, a letter, a symbol). */
    public static String validatePassword(String p) {
        if (p == null || p.length() < 4) return "Password must be at least 4 characters.";
        boolean digit = false, letter = false, special = false;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (Character.isDigit(c)) digit = true;
            else if (Character.isLetter(c)) letter = true;
            else if (c != '|') special = true;
        }
        if (!digit || !letter || !special) return "Password needs 1 number, 1 letter and 1 special character.";
        return null;
    }

    public String toFileString() {
        return id + "|" + username + "|" + passwordHash + "|" + fullName + "|" + role + "|" + fieldOfStudy + "|" + formLevel;
    }

    public static User fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length < 5 || p.length > 7) throw new IllegalArgumentException("Bad user line: " + line);
        try {
            return new User(Integer.parseInt(p[0].trim()), p[1], p[2], p[3], p[4].trim(), p.length >= 6 ? p[5] : "-",
                    p.length == 7 ? p[6] : "Form 4");
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad user id: " + line);
        }
    }
}
