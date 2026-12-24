package bep.hax.modules.macro;

import bep.hax.modules.InventoryAutomation;

final class MacroGuiSession {
    private final MacroGuiSession.PlayerInventory inventory;
    private Object menu;
    private boolean owned;
    private boolean touched;

    MacroGuiSession(MacroGuiSession.PlayerInventory inventory) {
        this.inventory = inventory;
    }

    static MacroGuiSession shared() {
        return new MacroGuiSession(new MacroGuiSession.PlayerInventory() {
            @Override
            public boolean acquire(Object owner) {
                return InventoryAutomation.get().acquire(owner);
            }

            @Override
            public void release(Object owner) {
                InventoryAutomation.get().release(owner);
            }

            @Override
            public boolean reserve(Object owner) {
                return InventoryAutomation.get().reserve(owner);
            }
        });
    }

    MacroGuiSession.Gate prepare(Object liveMenu, boolean cursorEmpty, boolean cursorExpected, boolean busy) {
        if (liveMenu != this.menu) {
            this.end();
            this.menu = liveMenu;
        }

        if (!this.touched && !cursorEmpty) {
            return MacroGuiSession.Gate.CURSOR_NOT_EMPTY;
        } else if (this.touched && !cursorExpected) {
            return MacroGuiSession.Gate.CURSOR_CHANGED;
        } else if (busy) {
            return MacroGuiSession.Gate.WAIT;
        } else {
            if (!this.owned) {
                if (!this.inventory.acquire(this)) {
                    return MacroGuiSession.Gate.WAIT;
                }

                this.owned = true;
            }

            return this.inventory.reserve(this) ? MacroGuiSession.Gate.READY : MacroGuiSession.Gate.WAIT;
        }
    }

    void dispatched(Object liveMenu, boolean closed) {
        if (!closed && liveMenu == this.menu) {
            this.touched = true;
        } else {
            this.end();
        }
    }

    void tick(Object liveMenu) {
        if (this.menu != null && this.menu != liveMenu) {
            this.end();
        }
    }

    void end() {
        if (this.owned) {
            this.inventory.release(this);
        }

        this.owned = this.touched = false;
        this.menu = null;
    }

    static enum Gate {
        READY,
        WAIT,
        CURSOR_NOT_EMPTY,
        CURSOR_CHANGED;

        private Gate() {
        }
    }

    interface PlayerInventory {
        boolean acquire(Object owner);

        void release(Object owner);

        boolean reserve(Object owner);
    }
}
