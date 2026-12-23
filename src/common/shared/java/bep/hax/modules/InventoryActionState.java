package bep.hax.modules;

final class InventoryActionState {
    private Object owner;
    private boolean clicked;
    private boolean moved;
    private int teleportReplies;

    InventoryActionState() {
    }

    synchronized boolean acquire(Object candidate) {
        if (this.owner != null && this.owner != candidate) {
            return false;
        } else {
            this.owner = candidate;
            return true;
        }
    }

    synchronized void release(Object candidate) {
        if (this.owner == candidate) {
            this.owner = null;
        }
    }

    synchronized boolean owned() {
        return this.owner != null;
    }

    synchronized boolean canClick(Object candidate) {
        return this.owner == candidate && !this.clicked;
    }

    synchronized boolean clickedBy(Object candidate) {
        return this.owner == candidate && this.clicked;
    }

    synchronized void click() {
        this.clicked = true;
    }

    synchronized void movement() {
        if (this.teleportReplies > 0) {
            this.teleportReplies--;
        } else {
            this.clicked = false;
            this.moved = true;
        }
    }

    synchronized void teleportAccepted() {
        this.teleportReplies++;
    }

    synchronized void tickEnd() {
        if (!this.moved) {
            this.clicked = false;
        }

        this.moved = false;
    }

    synchronized void reset() {
        this.owner = null;
        this.clicked = this.moved = false;
        this.teleportReplies = 0;
    }
}
