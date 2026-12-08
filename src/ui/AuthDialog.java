package ui;

import model.*;
import data.*;
import components.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Log In / Register dialog. Registration checks the username (2-15 characters) and the
 * password (at least 4 characters with a number, a letter and a special character).
 */
public class AuthDialog extends JDialog {
    private final StudyManager manager;
    private final FileManager files;
    private final boolean register;
    private User result = null;
    private boolean switchMode = false;
    private String role = User.STUDENT;

    private final JTextField username = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JTextField fullName = new JTextField();
    private final JTextField fieldOfStudy = new JTextField();
    private JLabel fieldLabel;
    private JLabel fieldHint;
    private JLabel formLabel;
    private final JComboBox<String> formBox = new JComboBox<>(User.FORMS);
    private final JLabel error = new JLabel(" ");

    /** Shows the dialog (switching between log in and register on request). Returns the user or null. */
    public static User show(Frame owner, StudyManager m, FileManager f, boolean startWithRegister) {
        boolean reg = startWithRegister;
        while (true) {
            AuthDialog d = new AuthDialog(owner, m, f, reg);
            d.setVisible(true);
            if (d.result != null) return d.result;
            if (d.switchMode) reg = !reg;
            else return null;
        }
    }

    private AuthDialog(Frame owner, StudyManager m, FileManager f, boolean register) {
        super(owner, register ? "Register" : "Log In", true);
        this.manager = m;
        this.files = f;
        this.register = register;
        buildUi();
        setResizable(false);
        pack();
        setLocationRelativeTo(owner);
    }

    private JLabel lbl(String t, int style, int size, Color c) {
        JLabel l = new JLabel(t);
        l.setFont(Theme.font(style, size));
        l.setForeground(c);
        return l;
    }

    private void styleField(JTextField f) {
        f.setBackground(new Color(0xE8E8E8));
        f.setBorder(new EmptyBorder(8, 10, 8, 10));
        f.setPreferredSize(new Dimension(300, 34));
    }

    private void buildUi() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(Color.WHITE);
        p.setBorder(new EmptyBorder(24, 40, 24, 40));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        int row = 0;

        g.gridx = 0; g.gridy = row++; g.gridwidth = 2; g.anchor = GridBagConstraints.CENTER;
        p.add(lbl(register ? "Register" : "Log In", Font.BOLD, 30, Color.BLACK), g);
        g.gridwidth = 1; g.anchor = GridBagConstraints.WEST;

        if (register) {
            g.gridx = 0; g.gridy = row;
            p.add(lbl("Register as...", Font.PLAIN, 11, Theme.TEXT), g);
            final RoundButton student = new RoundButton("Student", Color.WHITE, Theme.TEXT);
            final RoundButton teacher = new RoundButton("Teacher", new Color(0xE8E8E8), Theme.TEXT);
            student.addActionListener(e -> { role = User.STUDENT; student.setFill(Color.WHITE); teacher.setFill(new Color(0xE8E8E8)); showTeacherFields(false); });
            teacher.addActionListener(e -> { role = User.TEACHER; teacher.setFill(Color.WHITE); student.setFill(new Color(0xE8E8E8)); showTeacherFields(true); });
            RoundPanel seg = new RoundPanel(new Color(0xE8E8E8), 12);
            seg.setLayout(new GridLayout(1, 2, 4, 0));
            seg.setBorder(new EmptyBorder(3, 3, 3, 3));
            seg.add(student);
            seg.add(teacher);
            g.gridx = 1; g.gridy = row++;
            p.add(seg, g);
        }

        g.gridx = 0; g.gridy = row;
        p.add(lbl("Username", Font.PLAIN, 11, Theme.TEXT), g);
        styleField(username);
        g.gridx = 1; g.gridy = row++;
        p.add(username, g);
        if (register) {
            g.gridx = 1; g.gridy = row++;
            p.add(lbl("Usernames must be between 2 - 15 characters", Font.PLAIN, 9, Theme.MUTED), g);
        }

        g.gridx = 0; g.gridy = row;
        p.add(lbl("Password", Font.PLAIN, 11, Theme.TEXT), g);
        styleField(password);
        g.gridx = 1; g.gridy = row++;
        p.add(password, g);
        if (register) {
            g.gridx = 1; g.gridy = row++;
            p.add(new JLabel("<html><span style='font-size:9px;color:#7A857E'>Password must be at least 4 characters<br>"
                    + "Password must have at least 1 number, 1 letter and 1 special character (!, @, #, $, %, etc.)</span></html>"), g);

            g.gridx = 0; g.gridy = row;
            p.add(lbl("Full Name", Font.PLAIN, 11, Theme.TEXT), g);
            styleField(fullName);
            g.gridx = 1; g.gridy = row++;
            p.add(fullName, g);

            fieldLabel = lbl("Field of Study", Font.PLAIN, 11, Theme.TEXT);
            g.gridx = 0; g.gridy = row;
            p.add(fieldLabel, g);
            styleField(fieldOfStudy);
            g.gridx = 1; g.gridy = row++;
            p.add(fieldOfStudy, g);
            fieldHint = lbl("Teachers only, e.g. Mathematics, Physics", Font.PLAIN, 9, Theme.MUTED);
            g.gridx = 1; g.gridy = row++;
            p.add(fieldHint, g);

            formLabel = lbl("Level of Study", Font.PLAIN, 11, Theme.TEXT);
            g.gridx = 0; g.gridy = row;
            p.add(formLabel, g);
            formBox.setSelectedItem("Form 4");
            formBox.setBackground(new Color(0xE8E8E8));
            formBox.setPreferredSize(new Dimension(300, 34));
            g.gridx = 1; g.gridy = row++;
            p.add(formBox, g);
            showTeacherFields(false);
        }

        error.setForeground(new Color(0xB03A2E));
        error.setFont(Theme.font(Font.PLAIN, 10));
        g.gridx = 0; g.gridy = row++; g.gridwidth = 2; g.anchor = GridBagConstraints.CENTER;
        p.add(error, g);

        RoundButton go = new RoundButton(register ? "Register" : "Log in", Theme.LIME, Theme.SIDEBAR);
        go.addActionListener(e -> submit());
        getRootPane().setDefaultButton(go);
        g.gridy = row++;
        p.add(go, g);

        String q = register ? "Already have an account? Log in " : "Don't have an account? Register ";
        JLabel link = new JLabel("<html><span style='font-size:10px'>" + q + "<u>here</u></span></html>");
        link.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        link.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                switchMode = true;
                dispose();
            }
        });
        g.gridy = row++;
        p.add(link, g);
        setContentPane(p);
    }

    /** Shows the Field of Study input only while "Teacher" is selected. */
    private void showTeacherFields(boolean show) {
        fieldLabel.setVisible(show);
        fieldOfStudy.setVisible(show);
        fieldHint.setVisible(show);
        formLabel.setVisible(!show);
        formBox.setVisible(!show);
        pack();
    }

    private void submit() {
        String u = username.getText().trim();
        String pw = new String(password.getPassword());
        if (!register) {
            User found = manager.findUserByUsername(u);
            if (found == null || !found.checkPassword(pw)) {
                error.setText("Invalid username or password.");
                return;
            }
            result = found;
            dispose();
            return;
        }
        String problem = User.validateUsername(u);
        if (problem == null) problem = User.validatePassword(pw);
        String name = fullName.getText().replace('|', '/').trim();
        if (problem == null && name.isEmpty()) problem = "Please enter your full name.";
        String field = fieldOfStudy.getText().replace('|', '/').trim();
        if (problem == null && role.equals(User.TEACHER) && (field.isEmpty() || field.length() > 30)) {
            problem = "Teachers must enter a field of study (up to 30 characters).";
        }
        if (problem == null && manager.findUserByUsername(u) != null) problem = "That username is already taken.";
        if (problem != null) {
            error.setText(problem);
            pack();
            return;
        }
        User created = new User(manager.nextUserId(), u, User.hash(pw), name, role,
                role.equals(User.TEACHER) ? field : "-",
                role.equals(User.TEACHER) ? "-" : (String) formBox.getSelectedItem());
        manager.addUser(created);
        files.saveAll(manager);
        result = created;
        dispose();
    }
}
