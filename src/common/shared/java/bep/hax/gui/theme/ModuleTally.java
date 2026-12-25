package bep.hax.gui.theme;

import java.util.List;
import java.util.function.ToDoubleFunction;
import meteordevelopment.meteorclient.systems.modules.Module;

// The "active/total" counter the compact and rail headers show. It only recomputes the text and
// its width when the active count changed.
public final class ModuleTally {
    private int counted = -1;
    private String text = "";
    private double width;

    public void reset() {
        this.counted = -1;
    }

    public String text(List<Module> modules, ToDoubleFunction<String> textWidth) {
        int count = 0;

        for (int i = 0; i < modules.size(); i++) {
            if (modules.get(i).isActive()) {
                count++;
            }
        }

        if (count != this.counted) {
            this.counted = count;
            this.text = count + "/" + modules.size();
            this.width = textWidth.applyAsDouble(this.text);
        }

        return this.text;
    }

    public double width() {
        return this.width;
    }
}
