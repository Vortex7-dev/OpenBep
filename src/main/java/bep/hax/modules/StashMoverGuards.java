package bep.hax.modules;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class StashMoverGuards {
    private StashMoverGuards() {
    }

    static boolean menuMatches(boolean dispatched, boolean freshMenu, boolean shownMenu, int rows, int expectedSlots) {
        return dispatched && freshMenu && shownMenu && expectedSlots > 0 && rows * 9 == expectedSlots;
    }

    static boolean baritoneBusy(boolean pathing, boolean calculating, boolean goalActive) {
        return pathing || calculating || goalActive;
    }

    static final class InventoryLock {
        private boolean held;
        private boolean saved;

        InventoryLock() {
        }

        void acquire(BooleanSupplier get, Consumer<Boolean> set) {
            if (!this.held) {
                this.saved = get.getAsBoolean();
                this.held = true;
            }

            set.accept(false);
        }

        boolean reassert(BooleanSupplier get, Consumer<Boolean> set) {
            if (this.held && get.getAsBoolean()) {
                this.saved = true;
                set.accept(false);
                return true;
            } else {
                return false;
            }
        }

        void release(Consumer<Boolean> set) {
            if (this.held) {
                this.held = false;
                set.accept(this.saved);
            }
        }

        boolean held() {
            return this.held;
        }
    }
}
