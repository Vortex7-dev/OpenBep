package bep.hax.gui.theme.command;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Glide;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.systems.modules.Module;

public class WCommandList extends WContainer implements BepWidget {
    private static final double SIDE = 12.0;
    private static final double PULSE_SECONDS = 0.22;
    private static final double PLATE = 38.0;
    private static final double PLATE_PULSE = 90.0;
    private final CommandModulesScreen screen;
    private final CommandModel model = new CommandModel();
    private final List<WCommandList.Entry> entries = new ArrayList<>();
    private boolean[] selectable = new boolean[0];
    private int builtTop = -1;
    private int builtEnd = -1;
    private double rowH;
    private final Glide glide = new Glide();
    private final Touch thumb = new Touch();
    private double pulse = 1.0;
    private double wheel;

    WCommandList(CommandModulesScreen screen) {
        this.screen = screen;
    }

    public void show(List<WCommandList.Entry> list, boolean keep) {
        WCommandList.Entry before = keep ? this.selectedEntry() : null;
        int keepIndex = keep ? this.model.selected() : -1;
        int top = keep ? this.model.top() : 0;
        this.entries.clear();
        this.entries.addAll(list);
        int count = this.entries.size();
        if (this.selectable.length < count) {
            this.selectable = new boolean[count];
        }

        int sameModule = -1;
        int sameGroup = -1;

        for (int i = 0; i < count; i++) {
            WCommandList.Entry entry = this.entries.get(i);
            this.selectable[i] = entry.module != null;
            if (before != null && entry.module == before.module) {
                if (sameModule < 0) {
                    sameModule = i;
                }

                if (sameGroup < 0 && entry.section.equals(before.section)) {
                    sameGroup = i;
                }
            }
        }

        if (sameGroup >= 0) {
            keepIndex = sameGroup;
        } else if (sameModule >= 0) {
            keepIndex = sameModule;
        }

        this.model.fill(this.selectable, count, keepIndex, top);
        if (!keep) {
            this.glide.reset();
        }

        this.rebuild();
    }

    void fit(int rows, double rowH) {
        this.rowH = rowH;
        this.model.rows(rows);
        this.sync();
    }

    double rowHeight() {
        return this.rowH;
    }

    public void advance(int step) {
        this.model.advance(step);
        this.sync();
    }

    public boolean reveal() {
        if (!this.model.reveal()) {
            return false;
        } else {
            this.sync();
            return true;
        }
    }

    void point(int index) {
        this.model.select(index);
    }

    boolean selected(int index) {
        return this.model.selected() == index;
    }

    public Module selectedModule() {
        WCommandList.Entry entry = this.selectedEntry();
        return entry == null ? null : entry.module;
    }

    private WCommandList.Entry selectedEntry() {
        int index = this.model.selected();
        return index >= 0 && index < this.entries.size() ? this.entries.get(index) : null;
    }

    public void pulse() {
        this.pulse = 0.0;
    }

    private void sync() {
        if (this.model.top() != this.builtTop || this.model.end() != this.builtEnd) {
            this.rebuild();
        }
    }

    private void rebuild() {
        BepGuiTheme theme = this.theme();
        this.clear();
        this.builtTop = this.model.top();
        this.builtEnd = this.model.end();

        for (int i = this.builtTop; i < this.builtEnd; i++) {
            WCommandList.Entry entry = this.entries.get(i);
            if (entry.module == null) {
                this.add(theme.horizontalSeparator(entry.text)).expandWidgetX();
            } else {
                WCommandRow row = new WCommandRow(this, i, entry.module, entry.text, entry.from, entry.to);
                Module module = entry.module;
                row.action = () -> this.screen.used(module);
                this.add(row).expandWidgetX();
            }
        }
    }

    protected void onCalculateSize() {
        this.width = 0.0;
        this.height = this.model.rows() * this.rowH;
    }

    protected void onCalculateWidgetPositions() {
        double side = BepRender.snap(this.theme.scale(12.0));

        for (int k = 0; k < this.cells.size(); k++) {
            Cell<?> cell = (Cell<?>)this.cells.get(k);
            boolean title = !(cell.widget() instanceof WCommandRow);
            cell.x = title ? this.x + side : this.x;
            cell.y = this.y + k * this.rowH;
            cell.width = title ? this.width - 2.0 * side : this.width;
            cell.height = this.rowH;
            cell.alignWidget();
        }
    }

    public boolean onMouseScrolled(double amount) {
        if (this.mouseOver && this.model.count() > this.model.rows()) {
            this.wheel -= amount * 3.0;
            int rows = (int)this.wheel;
            this.wheel -= rows;
            if (rows != 0) {
                this.model.scroll(rows);
                this.sync();
            }

            return true;
        } else {
            return false;
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        MotionSpec spec = st.motion;
        Motion m = theme.motion;
        BepRender.QuadSink s = this.sink(renderer);
        this.pulse = Ease.ramp(this.pulse, 1.0, m.fadeDt(), 0.22);
        int selected = this.model.selected();
        if (selected >= this.model.top() && selected < this.model.end()) {
            double from = (selected - this.model.top()) * this.rowH;
            this.glide.to(from, from + this.rowH, m.moveDt(), spec.glideLead, spec.glideTrail, spec.glideZeta);
            double plate = 38.0 + 52.0 * Math.sin(Math.PI * this.pulse);
            BepPaint.selection(
                s, theme.tones, this.x, this.y + this.glide.a(), this.width, this.glide.b() - this.glide.a(), theme.smallRadius(), theme.scale(1.0), 1.0, plate
            );
        } else {
            this.glide.reset();
        }

        int count = this.model.count();
        int rows = this.model.rows();
        if (count > rows && rows > 0) {
            double w = BepRender.hairline(theme.scale(st.geo.scrollThumb));
            double h = Math.max(BepRender.snap(this.height * rows / count), 2.0 * w);
            double ty = this.y + BepRender.snap((this.height - h) * this.model.top() / (count - rows));
            double tx = this.x + this.width + BepRender.snap((theme.scale(8.0) - w) / 2.0);
            BepPaint.scrollThumb(s, st, theme.tones, tx, ty, w, h, this.thumb);
        }
    }

    public static final class Entry {
        final Module module;
        final String text;
        final int from;
        final int to;
        final String section;

        private Entry(Module module, String text, int from, int to, String section) {
            this.module = module;
            this.text = text;
            this.from = from;
            this.to = to;
            this.section = section;
        }

        public static WCommandList.Entry row(Module module, String text, int from, int to, String section) {
            return new WCommandList.Entry(module, text, from, to, section);
        }

        public static WCommandList.Entry title(String text, String section) {
            return new WCommandList.Entry(null, text, 0, 0, section);
        }
    }
}
