package music;

import model.*;
import ui.*;
import ui.Popup;
import components.*;

import com.sun.net.httpserver.HttpServer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Sidebar Spotify card + mini-player.
 *
 * Before an import it shows the "paste a playlist link" card. After an import it becomes a
 * mini-player: what is playing, a progress bar, previous / play-pause / next, and a Songs button
 * that lists the playlist (double-click or "Play selected" jumps to a song).
 *
 * How it works: the app does NOT play audio itself. It logs in to Spotify once (browser login,
 * PKCE, no client secret) and remote-controls the Spotify app the student already has open on
 * this computer or phone, using the Spotify Web API "Player" endpoints (needs Spotify Premium).
 *
 * Needs SPOTIFY_CLIENT_ID in config.txt (see README). JSON is read with String methods only and
 * all data lives in plain arrays, like the rest of the project.
 */
public class SpotifyPlayer {
    // package-private so a test can point them at a fake server
    static String apiBase = "https://api.spotify.com/v1";
    static String authBase = "https://accounts.spotify.com";
    static Consumer<String> opener = SpotifyPlayer::openInBrowser;

    private static final String CONFIG_FILE = "config.txt";
    private static final String STATE_FILE = "spotify_token.txt";   // refresh token + last playlist link
    private static final String SCOPES = "user-read-playback-state user-modify-playback-state "
            + "user-read-currently-playing playlist-read-private playlist-read-collaborative";
    private static final int MAX_TRACKS = 500;
    private static final Color SOFT = new Color(0xB7C9BC);

    private final Component owner;
    private String clientId = "";
    private int port = 8888;

    // ---- login state
    private volatile String accessToken = "";
    private volatile String refreshToken = "";
    private volatile long expiresAt = 0;

    // ---- playlist (plain arrays)
    private volatile String playlistId = "";
    private volatile String playlistLink = "";
    private String playlistName = "";
    private String[] trackNames = new String[0];
    private String[] trackArtists = new String[0];
    private String[] trackUris = new String[0];
    private int[] trackMs = new int[0];
    private volatile int trackCount = 0;

    // ---- what is playing now
    private volatile boolean playing = false;
    private volatile String nowTitle = "";
    private volatile String nowArtist = "";
    private volatile String nowUri = "";
    private volatile String contextUri = "";
    private volatile int progressMs = 0;
    private volatile int durationMs = 0;

    // ---- threading
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "spotify-io");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean pollQueued = new AtomicBoolean(false);
    private final javax.swing.Timer ticker;
    private int tickCount = 0;
    private boolean playerView = false;

    // ---- UI
    private RoundPanel card;
    private JPanel importPanel;
    private JPanel playerPanel;
    private JTextField linkField;
    private RoundButton importBtn;
    private JLabel importStatus;
    private JLabel playlistLbl;
    private JLabel titleLbl;
    private JLabel artistLbl;
    private JLabel playerStatus;
    private IconBtn playBtn;
    private ProgressLine progress;

    private interface IoTask {
        void run() throws IOException;
    }

    /** An HTTP error from Spotify. */
    private static class ApiError extends IOException {
        final int code;
        final String reason;

        ApiError(int code, String body) {
            super("Spotify HTTP " + code);
            this.code = code;
            String err = topValue(body, "error");
            String r = err == null ? null : str(topValue(err, "reason"));
            this.reason = r == null ? "" : r;
        }
    }

    public SpotifyPlayer(Component owner) {
        this.owner = owner;
        loadConfig();
        loadState();
        buildUi();
        ticker = new javax.swing.Timer(1000, e -> tick());
        ticker.start();

        String id = parsePlaylistId(playlistLink);
        if (!clientId.isEmpty() && !refreshToken.isEmpty() && id != null) {
            playlistId = id;                         // remembered from last time: reconnect quietly
            showPlayerView();
            playlistLbl.setText("Spotify playlist");
            titleLbl.setText("Reconnecting...");
            artistLbl.setText(" ");
            startConnect(playlistLink, id);
        } else {
            showImportView();
        }
    }

    public JComponent getComponent() {
        return card;
    }

    // =====================================================================
    // config + saved state
    // =====================================================================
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
                if (key.equals("SPOTIFY_CLIENT_ID") && !value.isEmpty() && !value.startsWith("YOUR_")) clientId = value;
                else if (key.equals("SPOTIFY_REDIRECT_PORT")) {
                    try { port = Integer.parseInt(value); } catch (NumberFormatException e) { /* keep default */ }
                }
            }
        } catch (IOException e) {
            // no config: the card explains how to set it up
        }
    }

    private void loadState() {
        File f = new File(STATE_FILE);
        if (!f.exists()) return;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String a = br.readLine();
            String b = br.readLine();
            if (a != null) refreshToken = a.trim();
            if (b != null) playlistLink = b.trim();
        } catch (IOException e) {
            // start fresh
        }
    }

    private synchronized void saveState() {
        try (PrintWriter w = new PrintWriter(new FileWriter(STATE_FILE))) {
            w.println(refreshToken);
            w.println(playlistLink);
        } catch (IOException e) {
            // not fatal: the student just logs in again next time
        }
    }

    // =====================================================================
    // UI
    // =====================================================================
    private void buildUi() {
        card = new RoundPanel(Theme.SIDEBAR_CARD, 16) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        card.noBorder();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // ---------- before import
        importPanel = column();
        importPanel.add(label("Spotify playlist", Font.BOLD, 12, Color.WHITE));
        importPanel.add(Box.createVerticalStrut(8));
        importPanel.add(label("Paste a Spotify playlist link", Font.PLAIN, 10, SOFT));
        importPanel.add(Box.createVerticalStrut(4));
        linkField = new AppFrame.HintField("open.spotify.com/...");
        linkField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        linkField.setAlignmentX(Component.LEFT_ALIGNMENT);
        importPanel.add(linkField);
        importPanel.add(Box.createVerticalStrut(8));
        importBtn = new RoundButton("Import playlist", Theme.LIME, Theme.SIDEBAR);
        importBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        importBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        importBtn.addActionListener(e -> importLink(linkField.getText()));
        importPanel.add(importBtn);
        importStatus = label(" ", Font.PLAIN, 9, SOFT);
        importPanel.add(Box.createVerticalStrut(4));
        importPanel.add(importStatus);

        // ---------- mini-player
        playerPanel = column();
        JPanel head = new JPanel(new BorderLayout(6, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        playlistLbl = label("Spotify playlist", Font.BOLD, 11, Color.WHITE);
        head.add(playlistLbl, BorderLayout.CENTER);
        RoundButton change = new RoundButton("Change", Theme.SIDEBAR, Color.WHITE);
        change.setFont(Theme.font(Font.PLAIN, 9));
        change.setMargin(new Insets(2, 8, 2, 8));
        change.addActionListener(e -> {
            setStatus(" ");
            showImportView();
        });
        head.add(change, BorderLayout.EAST);
        playerPanel.add(head);
        playerPanel.add(Box.createVerticalStrut(8));

        titleLbl = label("Nothing playing", Font.BOLD, 12, Color.WHITE);
        playerPanel.add(titleLbl);
        artistLbl = label("Press play to start", Font.PLAIN, 10, SOFT);
        playerPanel.add(artistLbl);
        playerPanel.add(Box.createVerticalStrut(8));

        progress = new ProgressLine();
        progress.setAlignmentX(Component.LEFT_ALIGNMENT);
        playerPanel.add(progress);
        playerPanel.add(Box.createVerticalStrut(8));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.X_AXIS));
        controls.setOpaque(false);
        controls.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        IconBtn prev = new IconBtn(IconBtn.PREV, 28);
        prev.setToolTipText("Previous song");
        prev.addActionListener(e -> skip(false));
        playBtn = new IconBtn(IconBtn.PLAY, 36);
        playBtn.setToolTipText("Play / pause");
        playBtn.addActionListener(e -> togglePlay());
        IconBtn next = new IconBtn(IconBtn.NEXT, 28);
        next.setToolTipText("Next song");
        next.addActionListener(e -> skip(true));
        RoundButton songs = new RoundButton("Songs", Theme.SIDEBAR, Color.WHITE);
        songs.setFont(Theme.font(Font.BOLD, 10));
        songs.setMargin(new Insets(5, 10, 5, 10));
        songs.addActionListener(e -> showSongs());
        controls.add(prev);
        controls.add(Box.createHorizontalStrut(6));
        controls.add(playBtn);
        controls.add(Box.createHorizontalStrut(6));
        controls.add(next);
        controls.add(Box.createHorizontalGlue());
        controls.add(songs);
        playerPanel.add(controls);
        playerStatus = label(" ", Font.PLAIN, 9, SOFT);
        playerPanel.add(Box.createVerticalStrut(6));
        playerPanel.add(playerStatus);
    }

    private JPanel column() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private JLabel label(String text, int style, int size, Color color) {
        // full card width, so a long title is cut with "..." instead of being clipped
        JLabel l = new JLabel(text) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        l.setFont(Theme.font(style, size));
        l.setForeground(color);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void showImportView() {
        playerView = false;
        card.removeAll();
        card.add(importPanel);
        importBtn.setEnabled(true);
        card.revalidate();
        card.repaint();
    }

    private void showPlayerView() {
        playerView = true;
        card.removeAll();
        card.add(playerPanel);
        card.revalidate();
        card.repaint();
    }

    /** Short message under the card; safe to call from any thread. */
    private void setStatus(final String msg) {
        SwingUtilities.invokeLater(() -> {
            String html = "<html><div style='width:165px'>" + (msg.trim().isEmpty() ? "&nbsp;" : escapeHtml(msg)) + "</div></html>";
            importStatus.setText(html);
            playerStatus.setText(html);
            card.revalidate();
            card.repaint();
        });
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Draws what is playing; safe to call from any thread. */
    private void refreshNowPlaying() {
        final String t = nowTitle.isEmpty() ? "Nothing playing" : nowTitle;
        final String a = nowTitle.isEmpty() ? "Press play to start" : (nowArtist.isEmpty() ? " " : nowArtist);
        final boolean p = playing;
        SwingUtilities.invokeLater(() -> {
            titleLbl.setText(t);
            artistLbl.setText(a);
            titleLbl.setToolTipText(t);
            playBtn.setPausing(p);
            progress.repaint();
        });
    }

    /** Called once a second on the Swing thread: moves the progress bar and polls every 4 s. */
    private void tick() {
        if (!playerView) return;
        if (playing && durationMs > 0) {
            progressMs = Math.min(durationMs, progressMs + 1000);
            progress.repaint();
        }
        tickCount++;
        if (tickCount % 4 == 0) schedulePoll();
    }

    // =====================================================================
    // import + login
    // =====================================================================
    private void importLink(String raw) {
        String link = raw == null ? "" : raw.trim();
        String id = parsePlaylistId(link);
        if (id == null) {
            Popup.message(owner, "Spotify", "Please paste a Spotify playlist link, for example "
                    + "open.spotify.com/playlist/...");
            return;
        }
        if (clientId.isEmpty()) {
            Popup.message(owner, "Spotify", "The mini-player needs a Spotify Client ID. Add SPOTIFY_CLIENT_ID to "
                    + "config.txt (see the README). Opening the playlist in your browser for now.");
            opener.accept("https://open.spotify.com/playlist/" + id);
            return;
        }
        importBtn.setEnabled(false);
        setStatus("Connecting to Spotify...");
        startConnect(link, id);
    }

    private void startConnect(final String link, final String id) {
        Thread t = new Thread(() -> {
            try {
                boolean ok;
                try {
                    ensureToken();
                    ok = true;
                } catch (IOException e) {
                    ok = false;
                }
                if (!ok) {
                    setStatus("Log in to Spotify in the browser window that just opened...");
                    authorize();
                }
                loadPlaylist(id, link);
            } catch (ApiError e) {
                connectFailed(describe(e));
            } catch (IOException e) {
                connectFailed(e.getMessage() == null ? "Could not reach Spotify." : e.getMessage());
            }
        }, "spotify-connect");
        t.setDaemon(true);
        t.start();
    }

    private void connectFailed(final String msg) {
        SwingUtilities.invokeLater(() -> showImportView());
        setStatus(msg);
    }

    /** Browser login with PKCE: a tiny local web server catches the redirect. */
    private void authorize() throws IOException {
        String verifier = randomText(48);
        String challenge = base64Url(sha256(verifier));
        String state = randomText(12);
        String redirect = redirectUri();
        final String[] result = new String[3];            // code, error, state
        final CountDownLatch latch = new CountDownLatch(1);

        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
        } catch (IOException e) {
            throw new IOException("Port " + port + " is busy. Close the program using it or set SPOTIFY_REDIRECT_PORT in config.txt.");
        }
        server.createContext("/callback", ex -> {
            String q = ex.getRequestURI().getRawQuery();
            result[0] = queryParam(q, "code");
            result[1] = queryParam(q, "error");
            result[2] = queryParam(q, "state");
            String msg = result[0] != null ? "StudyKita is connected to Spotify. You can close this tab and go back to the app."
                    : "Spotify login was cancelled. You can close this tab.";
            byte[] page = ("<html><body style='font-family:sans-serif;text-align:center;margin-top:80px;color:#1B4332'>"
                    + "<h2>" + msg + "</h2></body></html>").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, page.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(page);
            }
            latch.countDown();
        });
        server.start();
        try {
            String url = authBase + "/authorize?response_type=code&client_id=" + enc(clientId)
                    + "&scope=" + enc(SCOPES) + "&redirect_uri=" + enc(redirect) + "&state=" + state
                    + "&code_challenge_method=S256&code_challenge=" + challenge;
            opener.accept(url);
            boolean got;
            try {
                got = latch.await(180, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Spotify login was interrupted.");
            }
            if (!got) throw new IOException("Spotify login timed out. Try Import again.");
        } finally {
            server.stop(0);
        }
        if (result[0] == null) throw new IOException("Spotify login was cancelled.");
        if (!state.equals(result[2])) throw new IOException("Spotify login could not be verified. Try again.");

        String res = postForm(authBase + "/api/token", "grant_type=authorization_code&code=" + enc(result[0])
                + "&redirect_uri=" + enc(redirect) + "&client_id=" + enc(clientId) + "&code_verifier=" + verifier);
        applyTokens(res);
    }

    private String redirectUri() {
        return "http://127.0.0.1:" + port + "/callback";
    }

    private synchronized void ensureToken() throws IOException {
        if (!accessToken.isEmpty() && System.currentTimeMillis() < expiresAt) return;
        if (refreshToken.isEmpty()) throw new IOException("Not connected to Spotify.");
        String res;
        try {
            res = postForm(authBase + "/api/token", "grant_type=refresh_token&refresh_token=" + enc(refreshToken)
                    + "&client_id=" + enc(clientId));
        } catch (ApiError e) {
            if (e.code == 400 || e.code == 401) {
                refreshToken = "";
                accessToken = "";
                saveState();
                throw new IOException("Spotify login expired. Import the playlist again.");
            }
            throw e;
        }
        applyTokens(res);
    }

    private void applyTokens(String json) throws IOException {
        String at = str(topValue(json, "access_token"));
        if (at == null) throw new IOException("Spotify did not return a login token.");
        accessToken = at;
        int secs = toInt(topValue(json, "expires_in"));
        expiresAt = System.currentTimeMillis() + Math.max(60, secs - 60) * 1000L;
        String rt = str(topValue(json, "refresh_token"));
        if (rt != null) refreshToken = rt;
        saveState();
    }

    // =====================================================================
    // playlist
    // =====================================================================
    private void loadPlaylist(String id, String link) throws IOException {
        String name = "Spotify playlist";
        try {
            String meta = call("GET", "/playlists/" + id + "?fields=name", null);
            String n = str(topValue(meta, "name"));
            if (n != null && !n.trim().isEmpty()) name = n;
        } catch (ApiError e) {
            if (e.code != 404) throw e;                    // 404: private / Spotify-made list; playback may still work
        }

        String[] names = new String[0], artists = new String[0], uris = new String[0];
        int[] ms = new int[0];
        int n = 0;
        int offset = 0;
        while (offset < MAX_TRACKS) {
            String page;
            try {
                page = call("GET", "/playlists/" + id + "/items?limit=100&offset=" + offset, null);
            } catch (ApiError e) {
                if (offset == 0 && (e.code == 403 || e.code == 404)) break;   // list not available for this playlist
                if (offset == 0) throw e;
                break;
            }
            String[] els = elements(topValue(page, "items"));
            for (int i = 0; i < els.length; i++) {
                String item = topValue(els[i], "item");               // Feb 2026 name
                if (item == null || item.equals("null")) item = topValue(els[i], "track");   // older name
                if (item == null || item.equals("null") || !item.startsWith("{")) continue;
                String uri = str(topValue(item, "uri"));
                String title = str(topValue(item, "name"));
                if (uri == null || title == null || uri.startsWith("spotify:local")) continue;
                if (n == names.length) {
                    int cap = Math.max(16, n * 2);
                    names = Arrays.copyOf(names, cap);
                    artists = Arrays.copyOf(artists, cap);
                    uris = Arrays.copyOf(uris, cap);
                    ms = Arrays.copyOf(ms, cap);
                }
                names[n] = title;
                artists[n] = artistOf(item);
                uris[n] = uri;
                ms[n] = toInt(topValue(item, "duration_ms"));
                n++;
            }
            String next = str(topValue(page, "next"));
            if (next == null || els.length == 0) break;
            offset += 100;
        }

        playlistName = name;
        trackNames = Arrays.copyOf(names, n);
        trackArtists = Arrays.copyOf(artists, n);
        trackUris = Arrays.copyOf(uris, n);
        trackMs = Arrays.copyOf(ms, n);
        trackCount = n;
        playlistId = id;
        playlistLink = link;
        saveState();

        final String shownName = name;
        final String note = n > 0 ? n + " songs" : "Press play, then tap Songs to see what is up next.";
        SwingUtilities.invokeLater(() -> {
            playlistLbl.setText(shownName);
            playlistLbl.setToolTipText(shownName);
            showPlayerView();
        });
        setStatus(note);
        pollOnce();
    }

    /** Pulls the playlist id out of a link such as https://open.spotify.com/playlist/ID?si=... or spotify:playlist:ID. */
    static String parsePlaylistId(String link) {
        if (link == null) return null;
        String s = link.trim();
        int k = s.indexOf("playlist/");
        if (k < 0) k = s.indexOf("playlist:");
        if (k < 0) return null;
        int i = k + 9;
        int j = i;
        while (j < s.length() && Character.isLetterOrDigit(s.charAt(j))) j++;
        return j - i >= 10 ? s.substring(i, j) : null;
    }

    // =====================================================================
    // playback
    // =====================================================================
    private void togglePlay() {
        final boolean wasPlaying = playing;
        final boolean ours = ("spotify:playlist:" + playlistId).equals(contextUri);
        playing = !wasPlaying;                 // show the new icon straight away
        playBtn.setPausing(playing);
        async(() -> {
            try {
                if (wasPlaying) call("PUT", "/me/player/pause", null);
                else if (ours) startPlayback(null);
                else startPlayback("{\"context_uri\":\"spotify:playlist:" + playlistId + "\"}");
                setStatus(" ");
            } catch (ApiError e) {
                playing = wasPlaying;
                report(e);
            }
            pause(500);
            pollOnce();
        });
    }

    private void skip(final boolean forward) {
        async(() -> {
            try {
                call("POST", forward ? "/me/player/next" : "/me/player/previous", null);
                setStatus(" ");
            } catch (ApiError e) {
                report(e);
            }
            pause(600);
            pollOnce();
        });
    }

    private void playTrack(final String uri) {
        async(() -> {
            try {
                startPlayback("{\"context_uri\":\"spotify:playlist:" + playlistId + "\",\"offset\":{\"uri\":\"" + uri + "\"}}");
                setStatus(" ");
            } catch (ApiError e) {
                report(e);
            }
            pause(600);
            pollOnce();
        });
    }

    /** Starts / resumes playback; if Spotify has no active device yet, uses the first one it can see. */
    private void startPlayback(String body) throws IOException {
        try {
            call("PUT", "/me/player/play", body);
        } catch (ApiError e) {
            if (e.code != 404) throw e;
            String dev = firstDeviceId();
            if (dev == null) throw e;
            call("PUT", "/me/player/play?device_id=" + enc(dev), body);
        }
    }

    private String firstDeviceId() throws IOException {
        String[] devs = elements(topValue(call("GET", "/me/player/devices", null), "devices"));
        String first = null;
        for (int i = 0; i < devs.length; i++) {
            String id = str(topValue(devs[i], "id"));
            if (id == null) continue;
            if ("true".equals(topValue(devs[i], "is_active"))) return id;
            if (first == null) first = id;
        }
        return first;
    }

    private void schedulePoll() {
        if (!pollQueued.compareAndSet(false, true)) return;
        io.execute(() -> {
            try {
                pollOnce();
            } catch (ApiError e) {
                if (e.code == 401 || e.code == 403) setStatus(describe(e));
            } catch (IOException e) {
                // ignore: the next poll tries again
            } finally {
                pollQueued.set(false);
            }
        });
    }

    /** Reads what Spotify is playing right now. */
    private void pollOnce() throws IOException {
        String body = call("GET", "/me/player?additional_types=track,episode", null);
        String item = body.trim().isEmpty() ? null : topValue(body, "item");
        if (item == null || item.equals("null") || !item.startsWith("{")) {
            nowTitle = "";
            nowArtist = "";
            nowUri = "";
            progressMs = 0;
            durationMs = 0;
            playing = false;
            String ctxIdle = body.trim().isEmpty() ? null : topValue(body, "context");
            contextUri = contextOf(ctxIdle);
            refreshNowPlaying();
            return;
        }
        nowTitle = nz(str(topValue(item, "name")));
        nowArtist = artistOf(item);
        nowUri = nz(str(topValue(item, "uri")));
        durationMs = toInt(topValue(item, "duration_ms"));
        progressMs = toInt(topValue(body, "progress_ms"));
        playing = "true".equals(topValue(body, "is_playing"));
        contextUri = contextOf(topValue(body, "context"));
        refreshNowPlaying();
    }

    private static String contextOf(String ctx) {
        if (ctx == null || ctx.equals("null") || !ctx.startsWith("{")) return "";
        return nz(str(topValue(ctx, "uri")));
    }

    /** Artist names of a track, or the show name for a podcast episode. */
    private static String artistOf(String item) {
        String[] arr = elements(topValue(item, "artists"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            String n = str(topValue(arr[i], "name"));
            if (n == null) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(n);
        }
        if (sb.length() == 0) {
            String show = topValue(item, "show");
            if (show != null && show.startsWith("{")) return nz(str(topValue(show, "name")));
        }
        return sb.toString();
    }

    // =====================================================================
    // song list
    // =====================================================================
    private void showSongs() {
        if (trackCount > 0) {
            String[] lines = new String[trackCount];
            for (int i = 0; i < trackCount; i++) {
                lines[i] = (i + 1) + ". " + trackNames[i] + (trackArtists[i].isEmpty() ? "" : " - " + trackArtists[i])
                        + "  (" + clock(trackMs[i]) + ")";
            }
            openSongDialog("Playlist songs", lines, Arrays.copyOf(trackUris, trackCount));
            return;
        }
        // Spotify only returns song lists for playlists you own, so show the play queue instead
        setStatus("Loading the queue...");
        async(() -> {
            String body = call("GET", "/me/player/queue", null);
            String[] lines = new String[0];
            String[] uris = new String[0];
            int n = 0;
            String cur = topValue(body, "currently_playing");
            String[] q = elements(topValue(body, "queue"));
            String[] all = new String[q.length + 1];
            int m = 0;
            if (cur != null && cur.startsWith("{")) all[m++] = cur;
            for (int i = 0; i < q.length; i++) all[m++] = q[i];
            lines = new String[m];
            uris = new String[m];
            for (int i = 0; i < m; i++) {
                String t = str(topValue(all[i], "name"));
                String u = str(topValue(all[i], "uri"));
                if (t == null || u == null) continue;
                String a = artistOf(all[i]);
                lines[n] = (n + 1) + ". " + t + (a.isEmpty() ? "" : " - " + a);
                uris[n] = u;
                n++;
            }
            final String[] fl = Arrays.copyOf(lines, n);
            final String[] fu = Arrays.copyOf(uris, n);
            setStatus(" ");
            SwingUtilities.invokeLater(() -> {
                if (fl.length == 0) {
                    setStatus("Nothing in the queue yet. Press play first.");
                } else {
                    openSongDialog("Up next", fl, fu);
                }
            });
        });
    }

    private void openSongDialog(String title, String[] lines, String[] uris) {
        final JList<String> list = new JList<>(lines);
        list.setFont(Theme.font(Font.PLAIN, 12));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        for (int i = 0; i < uris.length; i++) {
            if (uris[i].equals(nowUri)) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                break;
            }
        }
        final int[] chosen = {-1};
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && list.getSelectedIndex() >= 0) {
                    chosen[0] = list.getSelectedIndex();
                    Window w = SwingUtilities.getWindowAncestor(list);
                    if (w != null) w.dispose();
                }
            }
        });
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(440, 300));
        int r = Popup.choice(owner, title, sp, new String[]{"Play selected", "Close"}, null);
        if (r == 0 && list.getSelectedIndex() >= 0) chosen[0] = list.getSelectedIndex();
        if (chosen[0] >= 0) playTrack(uris[chosen[0]]);
    }

    private static String clock(int ms) {
        int s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    // =====================================================================
    // errors + threading helpers
    // =====================================================================
    private void async(final IoTask task) {
        io.execute(() -> {
            try {
                task.run();
            } catch (ApiError e) {
                report(e);
            } catch (IOException e) {
                setStatus(e.getMessage() == null ? "Could not reach Spotify." : e.getMessage());
            }
        });
    }

    private void report(ApiError e) {
        if (e.code == 403 && e.reason.equals("UNKNOWN")) return;   // e.g. "already paused": harmless
        setStatus(describe(e));
    }

    private String describe(ApiError e) {
        if (e.reason.equals("NO_ACTIVE_DEVICE") || e.code == 404)
            return "No Spotify device found. Open Spotify on this computer or your phone, then try again.";
        if (e.reason.equals("PREMIUM_REQUIRED")) return "Spotify Premium is needed to control playback.";
        if (e.code == 401) return "Spotify login expired. Import the playlist again.";
        if (e.code == 403) return "Spotify refused access. If your Spotify app is in development mode, add your account under User Management.";
        if (e.code == 429) return "Spotify is busy. Try again in a moment.";
        return "Spotify error (" + e.code + ").";
    }

    private static void pause(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // =====================================================================
    // HTTP
    // =====================================================================
    /** Calls the Spotify Web API. Returns the body ("" for 204). Retries once after refreshing the token. */
    private String call(String method, String path, String body) throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            ensureToken();
            HttpURLConnection c = null;
            try {
                String url = path.startsWith("http") ? path : apiBase + path;
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestMethod(method);
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("Authorization", "Bearer " + accessToken);
                if (!method.equals("GET")) {
                    c.setDoOutput(true);
                    if (body != null) c.setRequestProperty("Content-Type", "application/json");
                    try (OutputStream os = c.getOutputStream()) {
                        if (body != null) os.write(body.getBytes(StandardCharsets.UTF_8));
                    }
                }
                int code = c.getResponseCode();
                String text = readBody(code >= 400 ? c.getErrorStream() : c.getInputStream());
                if (code == 401 && attempt == 0) {
                    expiresAt = 0;                      // token rejected: refresh it and try once more
                    continue;
                }
                if (code >= 400) throw new ApiError(code, text);
                return text;
            } finally {
                if (c != null) c.disconnect();
            }
        }
        throw new ApiError(401, "");
    }

    private String postForm(String url, String form) throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream os = c.getOutputStream()) {
                os.write(form.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            String text = readBody(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code >= 400) throw new ApiError(code, "{\"error\":{\"reason\":\"" + (code == 400 ? "BAD_REQUEST" : "AUTH") + "\"}}");
            return text;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readBody(InputStream in) throws IOException {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    private static void openInBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(new URI(url));
            else System.out.println("Open this link in a browser: " + url);
        } catch (Exception e) {
            System.out.println("Open this link in a browser: " + url);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String queryParam(String query, String key) {
        if (query == null) return null;
        String[] parts = query.split("&");
        for (int i = 0; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            if (eq > 0 && parts[i].substring(0, eq).equals(key)) {
                return URLDecoder.decode(parts[i].substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static String randomText(int bytes) {
        byte[] b = new byte[bytes];
        new SecureRandom().nextBytes(b);
        return base64Url(b);
    }

    private static String base64Url(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static byte[] sha256(String s) throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            throw new IOException("SHA-256 is not available.");
        }
    }

    // =====================================================================
    // tiny JSON reader (String methods + arrays only)
    // =====================================================================
    private static int skipWs(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    /** Index of the closing quote of the string that opens at 'open'. */
    private static int stringEnd(String s, int open) {
        int i = open + 1;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\') i += 2;
            else if (c == '"') return i;
            else i++;
        }
        return s.length();
    }

    /** Index just after the { } or [ ] block that opens at 'open'. */
    private static int matchEnd(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') i = stringEnd(s, i);
            else if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') {
                depth--;
                if (depth == 0) return i + 1;
            }
        }
        return s.length();
    }

    /** Index just after the JSON value that starts at i. */
    private static int valueEnd(String s, int i) {
        char c = s.charAt(i);
        if (c == '"') return Math.min(s.length(), stringEnd(s, i) + 1);
        if (c == '{' || c == '[') return matchEnd(s, i);
        int j = i;
        while (j < s.length() && ",}] \n\r\t".indexOf(s.charAt(j)) < 0) j++;
        return j;
    }

    /** Raw text of the value stored under 'key' at the top level of the object 'obj' (null if absent). */
    static String topValue(String obj, String key) {
        if (obj == null) return null;
        int i = obj.indexOf('{');
        if (i < 0) return null;
        i++;
        while (i < obj.length()) {
            i = skipWs(obj, i);
            if (i >= obj.length()) return null;
            char c = obj.charAt(i);
            if (c == ',') { i++; continue; }
            if (c != '"') return null;
            int ke = stringEnd(obj, i);
            String k = decode(obj.substring(i + 1, Math.min(ke, obj.length())));
            i = skipWs(obj, ke + 1);
            if (i >= obj.length() || obj.charAt(i) != ':') return null;
            i = skipWs(obj, i + 1);
            if (i >= obj.length()) return null;
            int ve = valueEnd(obj, i);
            if (k.equals(key)) return obj.substring(i, ve);
            i = ve;
        }
        return null;
    }

    /** Raw text of each element of the array 'arr'. */
    static String[] elements(String arr) {
        if (arr == null) return new String[0];
        int i = arr.indexOf('[');
        if (i != 0 && !(arr.trim().startsWith("["))) return new String[0];
        i = arr.indexOf('[') + 1;
        String[] out = new String[8];
        int n = 0;
        while (i < arr.length()) {
            i = skipWs(arr, i);
            if (i >= arr.length() || arr.charAt(i) == ']') break;
            if (arr.charAt(i) == ',') { i++; continue; }
            int ve = valueEnd(arr, i);
            if (n == out.length) out = Arrays.copyOf(out, n * 2);
            out[n++] = arr.substring(i, ve);
            i = ve;
        }
        return Arrays.copyOf(out, n);
    }

    /** Turns raw JSON text into a Java string; null for JSON null or a missing value. */
    static String str(String raw) {
        if (raw == null) return null;
        String r = raw.trim();
        if (r.equals("null")) return null;
        if (r.startsWith("\"")) return decode(r.substring(1, Math.max(1, stringEnd(r, 0))));
        return r;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static int toInt(String raw) {
        String s = str(raw);
        if (s == null) return 0;
        try {
            return (int) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String decode(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(i + 1);
                if (n == 'n') sb.append('\n');
                else if (n == 't') sb.append('\t');
                else if (n == 'r') sb.append('\r');
                else if (n == 'u' && i + 6 <= s.length()) {
                    try {
                        sb.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                        i += 4;
                    } catch (NumberFormatException e) {
                        sb.append('?');
                    }
                } else sb.append(n);
                i += 2;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    // =====================================================================
    // small custom-painted controls
    // =====================================================================
    /** Round icon button: previous, play / pause, next. */
    private static class IconBtn extends JButton {
        static final int PREV = 0, PLAY = 1, NEXT = 2;
        private final int kind;
        private boolean pausing = false;      // PLAY button: true shows the pause icon

        IconBtn(int kind, int size) {
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        void setPausing(boolean p) {
            pausing = p;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
            int u = Math.round(w * 0.2f);
            if (kind == PLAY) {
                g2.setColor(Theme.LIME);
                g2.fillOval(0, 0, w - 1, h - 1);
                g2.setColor(Theme.SIDEBAR);
            } else {
                g2.setColor(Color.WHITE);
            }
            if (kind == PREV) {
                g2.fillRect(cx - u, cy - u, 2, 2 * u);
                g2.fillPolygon(new int[]{cx + u, cx + u, cx - u + 3}, new int[]{cy - u, cy + u, cy}, 3);
            } else if (kind == NEXT) {
                g2.fillPolygon(new int[]{cx - u, cx - u, cx + u - 3}, new int[]{cy - u, cy + u, cy}, 3);
                g2.fillRect(cx + u - 2, cy - u, 2, 2 * u);
            } else if (pausing) {
                g2.fillRect(cx - u + 1, cy - u, 3, 2 * u);
                g2.fillRect(cx + u - 4, cy - u, 3, 2 * u);
            } else {
                g2.fillPolygon(new int[]{cx - u + 2, cx - u + 2, cx + u + 2}, new int[]{cy - u - 1, cy + u + 1, cy}, 3);
            }
            g2.dispose();
        }
    }

    /** Thin song progress bar. */
    private class ProgressLine extends JComponent {
        ProgressLine() {
            setPreferredSize(new Dimension(10, 6));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 6));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = 4, y = (getHeight() - h) / 2;
            g2.setColor(Theme.SIDEBAR);
            g2.fillRoundRect(0, y, w, h, h, h);
            if (durationMs > 0) {
                int fill = (int) ((long) w * Math.min(progressMs, durationMs) / durationMs);
                g2.setColor(Theme.LIME);
                g2.fillRoundRect(0, y, Math.max(fill, 0), h, h, h);
            }
            g2.dispose();
        }
    }

    // ---- accessors for tests
    int trackCountForTest() { return trackCount; }
    String nowTitleForTest() { return nowTitle; }
    boolean playingForTest() { return playing; }
    String playlistNameForTest() { return playlistName; }
    void importForTest(String link) { importLink(link); }
    void togglePlayForTest() { togglePlay(); }
    void skipForTest(boolean fwd) { skip(fwd); }
    void pollForTest() throws IOException { pollOnce(); }
}
