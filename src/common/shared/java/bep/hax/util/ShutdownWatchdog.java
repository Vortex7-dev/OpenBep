package bep.hax.util;

import bep.hax.Bep;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map.Entry;
import net.fabricmc.loader.api.FabricLoader;

public final class ShutdownWatchdog {
    private static final long TIMEOUT_MILLIS = 60000L;
    private static final int EXIT_CODE = 70;

    private ShutdownWatchdog() {
    }

    public static void install() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Thread watchdog = new Thread(ShutdownWatchdog::watch, "BepHax-ShutdownWatchdog");
            watchdog.setDaemon(true);
            watchdog.start();
        }, "BepHax-ShutdownWatchdogHook"));
    }

    private static void watch() {
        try {
            Thread.sleep(60000L);
        } catch (InterruptedException ignored) {
            return;
        }

        String dump = threadDump();
        Path out = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("bephax-shutdown-hang.txt");
        String where = out.toString();

        try {
            Files.createDirectories(out.getParent());
            Files.writeString(out, dump, StandardCharsets.UTF_8);
        } catch (IOException ioError) {
            where = "stderr only (" + ioError + ")";
        }

        Bep.LOG.error("Shutdown still running after {} s; thread dump in {}; halting the JVM", 60L, where);
        System.err.println("BepHax shutdown watchdog: JVM still alive 60 s into shutdown, halting\n" + dump);
        Runtime.getRuntime().halt(70);
    }

    private static String threadDump() {
        StringBuilder sb = new StringBuilder();

        for (Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            Thread t = e.getKey();
            if (t != Thread.currentThread()) {
                sb.append('"').append(t.getName()).append("\" ").append(t.getState()).append(t.isDaemon() ? " daemon" : "").append('\n');

                for (StackTraceElement frame : e.getValue()) {
                    sb.append("    at ").append(frame).append('\n');
                }

                sb.append('\n');
            }
        }

        return sb.toString();
    }
}
