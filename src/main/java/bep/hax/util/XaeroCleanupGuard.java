package bep.hax.util;

import bep.hax.Bep;
import java.util.Map.Entry;
import xaero.map.WorldMap;

public final class XaeroCleanupGuard {
    private static final long TIMEOUT_NANOS = 15000000000L;
    private static volatile long startNanos;
    private static volatile boolean reported;

    private XaeroCleanupGuard() {
    }

    public static void begin() {
        startNanos = System.nanoTime();
        reported = false;
    }

    public static void end() {
        startNanos = 0L;
    }

    public static boolean expired() {
        long start = startNanos;
        if (start != 0L && System.nanoTime() - start >= 15000000000L) {
            if (!reported) {
                reported = true;
                Bep.LOG.warn("Xaero world map session cleanup waited {} s for the map processor; abandoning the wait.{}", 15L, stalledThreads());
            }

            return true;
        } else {
            return false;
        }
    }

    private static String stalledThreads() {
        StringBuilder sb = new StringBuilder();
        Throwable crash = WorldMap.crashHandler == null ? null : WorldMap.crashHandler.getCrashedBy();
        if (crash != null) {
            sb.append("\nmap processor crash: ").append(crash);
        }

        Thread runner = WorldMap.mapRunnerThread;
        sb.append("\nmap runner thread: ").append(runner == null ? "none" : runner.getName() + " alive=" + runner.isAlive() + " state=" + runner.getState());

        for (Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            Thread t = e.getKey();
            if (t == runner || t.getName().startsWith("XaeroPlus")) {
                sb.append("\n\"").append(t.getName()).append("\" ").append(t.getState());

                for (StackTraceElement frame : e.getValue()) {
                    sb.append("\n    at ").append(frame);
                }
            }
        }

        return sb.toString();
    }
}
