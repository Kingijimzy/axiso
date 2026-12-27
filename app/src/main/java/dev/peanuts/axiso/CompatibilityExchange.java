package dev.peanuts.axiso;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Community report exchange: shares compatibility reports as a file and takes reports from another player's file
 * (Axiso 2.0, Compatibility Network). There is no Axiso server: a file goes from phone to phone by any app the player
 * uses. The confidence rule stays: a report from a file is at most {@link Confidence#COMMUNITY_TESTED}; only a run
 * measured and input-tested on this phone makes a {@link Confidence#VERIFIED} record. Pure Java: Axiso3JvmTest drives it.
 */
public final class CompatibilityExchange {
    /** The largest file the exchange reads: a report file is a few kilobytes */
    public static final long MAX_BYTES = 2L * 1024 * 1024;

    private CompatibilityExchange() {}

    /** A copy of the book's records for sharing: only the given game (null or empty: every game) */
    public static CompatibilityBook forSharing(CompatibilityBook book, String gameKey) {
        if (book == null) throw new IllegalArgumentException("book is null");
        CompatibilityBook out = new CompatibilityBook();
        for (CompatibilityRecord r : book.search(gameKey == null ? "" : gameKey, "")) out.add(copy(r, r.status));
        return out;
    }

    /**
     * Takes the records of another player's file into the book, as community reports. A VERIFIED record from a file
     * becomes COMMUNITY_TESTED when it carries its evidence, else EXPERIMENTAL; a COMMUNITY_TESTED record without
     * evidence becomes EXPERIMENTAL. A row already in the book with the same key, status, device and average FPS is
     * skipped. Returns how many records were added. Throws IOException when the file is not an Axiso compatibility file.
     */
    public static int importFile(Path file, CompatibilityBook book) throws IOException {
        if (file == null) throw new IllegalArgumentException("file is null");
        if (book == null) throw new IllegalArgumentException("book is null");
        long size = Files.size(file);
        if (size > MAX_BYTES) throw new IOException("the file is too large to be a compatibility report: " + size + " bytes");
        CompatibilityBook in = CompatibilityBook.load(file);
        return merge(in, book);
    }

    /** Takes every record of in into book under the import rule; returns how many were added */
    public static int merge(CompatibilityBook in, CompatibilityBook book) {
        if (in == null) throw new IllegalArgumentException("in is null");
        if (book == null) throw new IllegalArgumentException("book is null");
        int added = 0;
        for (CompatibilityRecord r : in.all()) {
            CompatibilityRecord c = copy(r, importedStatus(r));
            if (same(book, c)) continue;
            book.add(c);
            added++;
        }
        return added;
    }

    /** The status a record from another player's file may have here */
    static Confidence importedStatus(CompatibilityRecord r) {
        if (r.status == Confidence.VERIFIED) return r.hasEvidence() ? Confidence.COMMUNITY_TESTED : Confidence.EXPERIMENTAL;
        if (r.status == Confidence.COMMUNITY_TESTED && !r.hasEvidence()) return Confidence.EXPERIMENTAL;
        return r.status == null ? Confidence.UNTESTED : r.status;
    }

    private static boolean same(CompatibilityBook book, CompatibilityRecord c) {
        for (CompatibilityRecord x : book.all()) {
            if (x.key().equals(c.key()) && x.status == c.status && x.avgFps == c.avgFps
                    && (x.deviceModel == null ? "" : x.deviceModel).equals(c.deviceModel == null ? "" : c.deviceModel)) return true;
        }
        return false;
    }

    private static CompatibilityRecord copy(CompatibilityRecord r, Confidence status) {
        CompatibilityRecord c = new CompatibilityRecord();
        c.gameKey = r.gameKey;
        c.gameVersion = r.gameVersion;
        c.platform = r.platform;
        c.deviceModel = r.deviceModel;
        c.soc = r.soc;
        c.gpu = r.gpu;
        c.driver = r.driver;
        c.androidApi = r.androidApi;
        c.ramMb = r.ramMb;
        c.graphics = r.graphics;
        c.avgFps = r.avgFps;
        c.frameTimeP99Ms = r.frameTimeP99Ms;
        c.tempC = r.tempC;
        c.launchPassed = r.launchPassed;
        c.tester = r.tester;
        c.issues = r.issues;
        c.status = status;
        return c;
    }
}
