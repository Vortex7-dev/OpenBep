package bep.hax.util;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Shared request for the 9b9t ground timer bypass.
 * Any active module can ask for x4; TimerMixin applies it only on the ground and keeps 1.0 in the air.
 */
public final class GroundTimer {
    public static final double X4 = 4.0;
    private static final Set<Object> requests = Collections.newSetFromMap(new IdentityHashMap<>());

    private GroundTimer() {
    }

    public static synchronized void set(Object owner, boolean active) {
        if (active) {
            requests.add(owner);
        } else {
            requests.remove(owner);
        }
    }

    public static synchronized void release(Object owner) {
        requests.remove(owner);
    }

    public static synchronized boolean isRequested() {
        return !requests.isEmpty();
    }
}
