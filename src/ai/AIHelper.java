package ai;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * The ONLY class that talks to the AI service.
 * Reads config.txt (API_KEY, API_URL, MODEL), sends the prompt with HttpURLConnection,
 * builds/parses JSON with String methods only, logs each reply to ai_log.txt and throws
 * AIServiceException on any problem.
 *
 * Two request styles are supported and chosen from API_URL:
 *  - URL contains "anthropic"  -> Anthropic Messages style, POST {API_URL}/v1/messages (ILMU uses this)
 *  - anything else             -> OpenAI chat-completions style, POST {API_URL}
 */
public class AIHelper {
    private static final String CONFIG_FILE = "config.txt";
    private static final String LOG_FILE = "ai_log.txt";

    private String apiKey = "";
    private String apiUrl = "https://api.ilmu.ai/anthropic";
    private String model = "ilmu-glm-5.3";

    public AIHelper() {
        loadConfig();
    }

    /** Reads KEY=VALUE lines from config.txt. A missing file leaves the key empty. */
    private void loadConfig() {
        File f = new File(CONFIG_FILE);
        if (!f.exists()) return;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                int eq = line.indexOf('=');
                if (line.startsWith("#") || eq < 1) continue;
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (key.equals("API_KEY")) apiKey = value;
                else if (key.equals("API_URL") && !value.isEmpty()) apiUrl = value;
                else if (key.equals("MODEL") && !value.isEmpty()) model = value;
            }
        } catch (IOException e) {
            // leave key empty; ask() will report the problem
        }
    }

    private boolean anthropicStyle() {
        return apiUrl.toLowerCase().contains("anthropic");
    }

    /** Full URL to call, adding /v1/messages for Anthropic-style base URLs. */
    private String endpoint() {
        String u = apiUrl;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (anthropicStyle() && !u.endsWith("/v1/messages")) u = u + "/v1/messages";
        return u;
    }

    /** Sends a prompt and returns the AI's text reply (default reply length). */
    public String ask(String prompt) throws AIServiceException {
        return ask(prompt, 1500);
    }

    /** Sends a prompt and returns the AI's text reply, allowing up to maxTokens tokens in the answer. */
    public String ask(String prompt, int maxTokens) throws AIServiceException {
        if (apiKey.isEmpty() || apiKey.equals("YOUR_API_KEY_HERE")) {
            throw new AIServiceException("No API key found. Add API_KEY to config.txt.");
        }
        HttpURLConnection conn = null;
        try {
            String body = "{\"model\":\"" + escape(model) + "\",\"max_tokens\":" + maxTokens + ","
                    + "\"messages\":[{\"role\":\"user\",\"content\":\"" + escape(prompt) + "\"}]}";

            conn = (HttpURLConnection) new URL(endpoint()).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(120000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            if (anthropicStyle()) {
                conn.setRequestProperty("x-api-key", apiKey);
                conn.setRequestProperty("anthropic-version", "2023-06-01");
            }
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            if (code >= 400) {
                String err = "";
                InputStream es = conn.getErrorStream();
                if (es != null) err = readAll(es);
                if (err.length() > 200) err = err.substring(0, 200);
                throw new AIServiceException("AI service returned HTTP " + code + " from " + endpoint()
                        + (err.isEmpty() ? "." : " - " + err.trim()));
            }
            String reply = extractReply(readAll(conn.getInputStream()));
            if (reply == null || reply.trim().isEmpty()) {
                throw new AIServiceException("AI reply could not be read.");
            }
            logReply(reply);
            return reply;
        } catch (IOException e) {
            throw new AIServiceException("Network problem: " + e.getMessage(), e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String readAll(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    /** Escapes text so it is safe inside a JSON string. */
    private String escape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') sb.append("\\\"");
            else if (c == '\\') sb.append("\\\\");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else sb.append(c);
        }
        return sb.toString();
    }

    /**
     * Anthropic style: the answer is in {"type":"text","text":"..."}; OpenAI style: "content":"...".
     * Uses indexOf/substring only.
     */
    private String extractReply(String json) {
        String r;
        if (anthropicStyle()) {
            r = findStringValue(json, "\"text\"");
            if (r == null) r = findStringValue(json, "\"content\"");
        } else {
            r = findStringValue(json, "\"content\"");
            if (r == null) r = findStringValue(json, "\"text\"");
        }
        return r;
    }

    /** Locates key, skips ':' and spaces, and decodes the JSON string that follows. */
    private String findStringValue(String json, String key) {
        int from = 0;
        while (true) {
            int k = json.indexOf(key, from);
            if (k == -1) return null;
            int pos = k + key.length();
            while (pos < json.length() && (json.charAt(pos) == ' ' || json.charAt(pos) == ':'
                    || json.charAt(pos) == '\n')) pos++;
            if (pos < json.length() && json.charAt(pos) == '"') {
                return decodeString(json, pos + 1);
            }
            from = k + key.length();
        }
    }

    /** Reads characters until the closing quote, decoding JSON escapes. */
    private String decodeString(String json, int start) {
        StringBuilder sb = new StringBuilder();
        int i = start;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '"') break;
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(i + 1);
                if (n == 'n') sb.append('\n');
                else if (n == 't') sb.append('\t');
                else if (n == 'r') sb.append('\r');
                else if (n == 'u' && i + 5 < json.length()) {
                    try {
                        sb.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                        i += 4;
                    } catch (NumberFormatException e) { sb.append('?'); }
                } else sb.append(n);
                i += 2;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    /** Appends the reply to ai_log.txt with a timestamp. */
    private void logReply(String reply) {
        try (PrintWriter w = new PrintWriter(new FileWriter(LOG_FILE, true))) {
            String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            w.println("[" + time + "] " + reply.replace('\n', ' '));
        } catch (IOException e) {
            // logging failure must not break the app
        }
    }
}
