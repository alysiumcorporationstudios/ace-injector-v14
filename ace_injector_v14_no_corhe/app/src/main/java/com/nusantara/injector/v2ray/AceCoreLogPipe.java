package com.nusantara.injector.v2ray;

import com.nusantara.mdevz.logger.SkStatus;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * ACE: pipes the Xray core's own log into the app log screen.
 *
 * The runtime config's {@code log.error} field is pointed at a file inside
 * the app's files dir (see AceV2RayBridge); the core (running in the copied
 * service) writes its error/warning log there. This class tails that file
 * while the tunnel is up and logs every new line into SkStatus, so the user
 * SEES WHY there is no internet ("failed to dial WebSocket: bad status 404",
 * "tls: handshake failure", "i/o timeout", "invalid user" ...).
 *
 * Privacy: every line is truncated and, when "Hide addresses" (redact_logs)
 * is on, run through SkStatus.redactSensitive — which strips UUIDs, IPv4
 * addresses, domains and key=value credentials BEFORE the line enters the
 * log buffer. Lines that match a known failure pattern are additionally
 * recorded as a plain-word reason hint for the connectivity probe.
 */
public final class AceCoreLogPipe {

    private static final long POLL_MS = 400;
    private static final int MAX_LINE = 1000;
    private static final int MAX_LINES_PER_POLL = 200;

    private volatile Thread worker;
    private volatile File file;
    private volatile long offset;
    private volatile String reasonHint = null;
    private volatile String reasonHintRaw = null;

    private AceCoreLogPipe() {
    }

    /** New pipe session: everything before fileSize is ignored (old runs). */
    public static AceCoreLogPipe start(File logFile) {
        AceCoreLogPipe pipe = new AceCoreLogPipe();
        pipe.file = logFile;
        pipe.offset = logFile.isFile() ? logFile.length() : 0;
        pipe.reasonHint = null;
        Thread t = new Thread(pipe::loop, "ace-xray-logpipe");
        t.setDaemon(true);
        t.start();
        pipe.worker = t;
        return pipe;
    }

    public void stop() {
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
    }

    /** Plain-word reason recorded from the core log since start, or null. */
    public String getReasonHint() {
        return reasonHint;
    }

    /** Raw (already redacted) core log line behind {@link #getReasonHint()}. */
    public String getReasonHintRaw() {
        return reasonHintRaw;
    }

    private void loop() {
        while (worker != null && !Thread.currentThread().isInterrupted()) {
            try {
                tailOnce();
            } catch (Exception ignored) {
                // File temporarily unreadable — retry next poll.
            }
            try {
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void tailOnce() throws IOException {
        File f = file;
        if (f == null || !f.isFile()) return;
        long len = f.length();
        if (len < offset) {
            // Truncated/rotated since the last poll: start over.
            offset = 0;
        }
        if (len == offset) return;

        int lines = 0;
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            raf.seek(offset);
            while (lines < MAX_LINES_PER_POLL) {
                String line = raf.readLine();
                if (line == null) break;
                offset = raf.getFilePointer();
                if (line.isEmpty()) continue;
                lines++;
                if (line.length() > MAX_LINE) {
                    line = line.substring(0, MAX_LINE) + "…";
                }
                // Decode any \r the readLine left; core writes plain lines.
                // Skip noisy metrics-only lines entirely.
                if (isNoise(line)) continue;

                String hint = AceCoreErrorMapper.mapToPlainWords(line);
                if (hint != null && reasonHint == null) {
                    reasonHint = hint;
                    reasonHintRaw = redact(line);
                }
                // ACE: "Hide addresses" on -> redact BEFORE the line enters
                // the log buffer (uuids / ips / domains / credentials).
                SkStatus.logInfo("Xray: " + redact(line));
            }
        }
    }

    private static String redact(String line) {
        try {
            return SkStatus.isRedactionEnabled() ? SkStatus.redactSensitive(line) : line;
        } catch (Throwable t) {
            return line;
        }
    }

    /** Periodic flush noise we never want in the log view. */
    private static boolean isNoise(String line) {
        return line.contains("app/proxyman/outbound: failed to flush")
                || line.contains("duplicated connection");
    }
}
