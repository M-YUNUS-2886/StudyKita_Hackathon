package model;

/** A mutual friendship between two students. File (friends.txt): userA|userB */
public class Friendship {
    private int userA;
    private int userB;

    public Friendship(int userA, int userB) {
        this.userA = userA;
        this.userB = userB;
    }

    public boolean involves(int id) { return userA == id || userB == id; }
    public boolean connects(int a, int b) { return (userA == a && userB == b) || (userA == b && userB == a); }
    public int connectsFirst() { return userA; }
    public int connectsSecond() { return userB; }
    public int otherThan(int id) { return userA == id ? userB : userA; }

    public String toFileString() { return userA + "|" + userB; }

    public static Friendship fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length != 2) throw new IllegalArgumentException("Bad friend line: " + line);
        try {
            return new Friendship(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad friend ids: " + line);
        }
    }
}
