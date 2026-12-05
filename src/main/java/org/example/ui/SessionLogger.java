package org.example.ui;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Appends one line per completed request to a per-session .txt file, mirroring what the main table
 * shows (time · method · status · host/path · duration · size · flags). Always-on and tail-able.
 * Full-fidelity dumps (headers + bodies) are a separate concern — see {@link HarExporter}.
 *
 * <p>Writes happen on proxy (virtual) threads, so appends are synchronized and flushed per line:
 * even a hard kill keeps what was already captured.
 */
public final class SessionLogger implements RequestLogManager.RequestLogListener {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private static final SessionLogger INSTANCE = new SessionLogger();

    /** Ids already written, so a re-fired update doesn't duplicate a line. */
    private final Set<String> written = ConcurrentHashMap.newKeySet();
    private BufferedWriter writer;
    private File logFile;
    private boolean started;

    private SessionLogger() {
    }

    public static SessionLogger getInstance() {
        return INSTANCE;
    }

    /** Base dir for app data (shared with {@link Settings}). */
    static File baseDir() {
        return new File(System.getProperty("user.home"), ".league-of-legends-mitm");
    }

    static File logsDir() {
        return new File(baseDir(), "logs");
    }

    /** Opens a fresh per-session file under the default logs dir and starts recording. Best-effort. */
    public synchronized void start() {
        start(logsDir());
    }

    /** Opens a fresh per-session file in {@code dir} (test hook). Idempotent. */
    synchronized void start(File dir) {
        if (started) {
            return;
        }
        started = true;
        try {
            if (!dir.exists() && !dir.mkdirs()) {
                System.err.println("[SessionLogger] Could not create log dir " + dir);
                return;
            }
            logFile = new File(dir, "mitm-log-" + FILE_STAMP.format(now()) + ".txt");
            writer = Files.newBufferedWriter(logFile.toPath(), StandardCharsets.UTF_8);
            writer.write("# league-of-legends-mitm — log de sessão iniciado em " + new java.util.Date() + "\n");
            writer.write("# hora     #seq  método status host/path · duração · tamanho · flags\n\n");
            writer.flush();
            RequestLogManager.getInstance().addListener(this);
            Runtime.getRuntime().addShutdownHook(new Thread(this::close, "SessionLogger-Close"));
            System.out.println("[SessionLogger] Recording session log to: " + logFile.getAbsolutePath());
        } catch (IOException e) {
            System.err.println("[SessionLogger] Could not open log file: " + e.getMessage());
            writer = null;
        }
    }

    /** The current session's log file, or null if logging didn't start. */
    public synchronized File getLogFile() {
        return logFile;
    }

    @Override
    public void onRequestAdded(RequestLog log) {
        // Wait for completion (status/duration/size) before writing the line.
    }

    @Override
    public void onRequestUpdated(RequestLog log) {
        if (log.getStatusCode() == -1) {
            return; // still pending
        }
        if (!written.add(log.getId())) {
            return; // already logged
        }
        append(formatLine(log) + "\n");
    }

    @Override
    public void onLogsCleared() {
        written.clear();
        append("──────── log limpo ────────\n");
    }

    private synchronized void append(String text) {
        if (writer == null) {
            return;
        }
        try {
            writer.write(text);
            writer.flush(); // survive a hard kill
        } catch (IOException e) {
            System.err.println("[SessionLogger] Write failed: " + e.getMessage());
        }
    }

    public synchronized void close() {
        if (writer == null) {
            return;
        }
        try {
            writer.flush();
            writer.close();
        } catch (IOException ignored) {
            // best-effort
        } finally {
            writer = null;
        }
    }

    /** One table-style line for a request. Package-visible for tests. */
    static String formatLine(RequestLog log) {
        int status = log.getStatusCode();
        String statusStr = status == -1 ? "..." : String.valueOf(status);
        long dur = log.getDurationMs();
        String durStr = dur < 0 ? "-" : Theme.formatDuration(dur);
        long size = log.getResponseSize();
        String sizeStr = size < 0 ? "-" : Theme.formatSize(size);
        String flags = flagLetters(log.getFlags());

        String base = String.format("%s  #%-4d %-6s %-4s %s%s  ·  %s  ·  %s",
                TIME.format(Instant.ofEpochMilli(log.getTimestamp()).atZone(ZoneId.systemDefault())),
                log.getSequence(),
                log.getMethod(),
                statusStr,
                log.getHost(),
                log.getPath(),
                durStr,
                sizeStr);
        return flags.isEmpty() ? base : base + "  ·  " + flags;
    }

    private static String flagLetters(int flags) {
        List<RequestFlags.Marker> markers = RequestFlags.markers(flags);
        if (markers.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < markers.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(markers.get(i).letter());
        }
        return sb.append(']').toString();
    }

    private static java.time.ZonedDateTime now() {
        return Instant.now().atZone(ZoneId.systemDefault());
    }
}
