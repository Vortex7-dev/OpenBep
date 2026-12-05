package bep.hax.util;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class AutoLogTrigger {
    private final String name;
    private final BooleanSupplier enabled;
    private final BooleanSupplier smart;
    private final Supplier<String> reason;
    private final BooleanSupplier rearm;
    private boolean armed = true;

    public AutoLogTrigger(String name, BooleanSupplier enabled, BooleanSupplier smart, Supplier<String> reason) {
        this(name, enabled, smart, reason, null);
    }

    public AutoLogTrigger(String name, BooleanSupplier enabled, BooleanSupplier smart, Supplier<String> reason, BooleanSupplier rearm) {
        this.name = name;
        this.enabled = enabled;
        this.smart = smart;
        this.reason = reason;
        this.rearm = rearm;
    }

    public String name() {
        return this.name;
    }

    public boolean isArmed() {
        return this.armed;
    }

    public String poll() {
        if (!this.enabled.getAsBoolean()) {
            return null;
        } else {
            return this.smart.getAsBoolean() && !this.armed ? null : this.reason.get();
        }
    }

    public void disarm() {
        if (this.smart.getAsBoolean()) {
            this.armed = false;
        }
    }

    public boolean tryRearm() {
        if (this.armed) {
            return false;
        } else if (!this.enabled.getAsBoolean()) {
            this.armed = true;
            return false;
        } else if (this.rearm != null ? !this.rearm.getAsBoolean() : this.reason.get() != null) {
            return false;
        } else {
            this.armed = true;
            return true;
        }
    }

    public void forceRearm() {
        this.armed = true;
    }
}
