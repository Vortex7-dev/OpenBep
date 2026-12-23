package bep.hax.modules.macro;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

record MacroMenuIdentity(int session, String screenClass, String handlerClass, String title, int slots, String source) {
    boolean matches(MacroMenuIdentity other) {
        return other != null
            && this.source != null
            && this.source.equals(other.source)
            && Objects.equals(this.screenClass, other.screenClass)
            && Objects.equals(this.handlerClass, other.handlerClass)
            && Objects.equals(this.title, other.title)
            && this.slots == other.slots;
    }

    static final class Bindings {
        private final Map<Integer, Object> menus = new HashMap<>();

        Bindings() {
        }

        boolean accepts(MacroMenuIdentity recorded, MacroMenuIdentity actual, Object menu) {
            if (recorded != null && menu != null && recorded.matches(actual)) {
                Object bound = this.menus.get(recorded.session);
                if (bound != null) {
                    return bound == menu;
                } else if (this.menus.containsValue(menu)) {
                    return false;
                } else {
                    this.menus.put(recorded.session, menu);
                    return true;
                }
            } else {
                return false;
            }
        }

        boolean wasBound(MacroMenuIdentity recorded) {
            return recorded != null && this.menus.containsKey(recorded.session);
        }

        void clear() {
            this.menus.clear();
        }
    }

    static final class Opening {
        private String source;
        private int pending;
        private int ticks;

        Opening() {
        }

        void arm(String source) {
            this.source = this.pending > 0 && !Objects.equals(this.source, source) ? null : source;
            this.pending++;
            this.ticks = 0;
        }

        void tick() {
            if (this.pending > 0 && ++this.ticks > 100) {
                this.clear();
            }
        }

        String consume() {
            String result = this.source;
            if (result == null || --this.pending <= 0) {
                this.clear();
            }

            return result;
        }

        void clear() {
            this.source = null;
            this.pending = 0;
            this.ticks = 0;
        }
    }
}
