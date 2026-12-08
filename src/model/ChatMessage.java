package model;

/** One chat message. File (messages.txt): chatKey|senderId|time|text   (chatKey = dm:1-4 or g:2) */
public class ChatMessage {
    private String chatKey;
    private int senderId;
    private String time;
    private String text;

    public ChatMessage(String chatKey, int senderId, String time, String text) {
        if (text == null || text.trim().isEmpty()) throw new IllegalArgumentException("Message is empty.");
        this.chatKey = chatKey;
        this.senderId = senderId;
        this.time = time.replace('|', '/');
        this.text = text.replace('|', '/').replace('\n', ' ').trim();
    }

    public String getChatKey() { return chatKey; }
    public int getSenderId() { return senderId; }
    public String getTime() { return time; }
    public String getText() { return text; }

    public String toFileString() { return chatKey + "|" + senderId + "|" + time + "|" + text; }

    public static ChatMessage fromFileString(String line) {
        String[] p = line.split("\\|", 4);
        if (p.length != 4) throw new IllegalArgumentException("Bad message line: " + line);
        try {
            return new ChatMessage(p[0], Integer.parseInt(p[1].trim()), p[2], p[3]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad sender id: " + line);
        }
    }
}
