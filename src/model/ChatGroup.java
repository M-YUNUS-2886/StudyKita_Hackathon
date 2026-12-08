package model;

/** A group chat. Members are kept in a plain int array. File (groups.txt): id|name|memberId,memberId,... */
public class ChatGroup {
    private int id;
    private String name;
    private int[] members;
    private int memberCount;

    public ChatGroup(int id, String name, int[] memberIds, int count) {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Group name is required.");
        this.id = id;
        this.name = name.trim();
        this.members = new int[count];
        for (int i = 0; i < count; i++) this.members[i] = memberIds[i];
        this.memberCount = count;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public int getMemberCount() { return memberCount; }
    public int getMember(int i) { return members[i]; }

    public boolean hasMember(int userId) {
        for (int i = 0; i < memberCount; i++) if (members[i] == userId) return true;
        return false;
    }

    public String toFileString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < memberCount; i++) {
            if (i > 0) sb.append(',');
            sb.append(members[i]);
        }
        return id + "|" + name + "|" + sb;
    }

    public static ChatGroup fromFileString(String line) {
        String[] p = line.split("\\|");
        if (p.length != 3) throw new IllegalArgumentException("Bad group line: " + line);
        try {
            String[] ids = p[2].split(",");
            int[] m = new int[ids.length];
            for (int i = 0; i < ids.length; i++) m[i] = Integer.parseInt(ids[i].trim());
            return new ChatGroup(Integer.parseInt(p[0].trim()), p[1], m, m.length);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad group ids: " + line);
        }
    }
}
