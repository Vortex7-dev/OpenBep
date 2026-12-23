package bep.hax.gui.theme.panels;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepModulesScreen;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.layout.ModuleIndex;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.utils.WindowConfig;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class PanelsModulesScreen extends BepModulesScreen {
    private static final double GAP = 8.0;
    private static final double MIN_ROWS = 5.0;
    private final List<Module> titleHits = new ArrayList<>();
    private final List<Module> settingHits = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();
    private PanelsModulesScreen.WPanelsController controller;
    private WWindow searchWindow;
    private WTextBox searchTextBox;

    public PanelsModulesScreen(BepGuiTheme theme) {
        super(theme);
    }

    @Override
    protected void build() {
        this.controller = (PanelsModulesScreen.WPanelsController)this.add(new PanelsModulesScreen.WPanelsController()).top().widget();
    }

    @Override
    protected void refresh() {
        if (this.controller != null) {
            this.controller.refresh();
        }
    }

    @Override
    protected void focusSearch() {
        this.searchWindow.setExpanded(true);
        this.searchTextBox.setFocused(true);
        this.searchTextBox.setCursorMax();
    }

    private double rowGap() {
        return this.bepTheme.style.geo.rowGap;
    }

    private Cell<WWindow> panel(WContainer c, WWindow w, ItemStack icon) {
        w.padding = 4.0;
        w.spacing = 0.0;
        if (this.theme.categoryIcons()) {
            w.beforeHeaderInit = header -> header.add(this.theme.item(icon)).pad(2.0).padLeft(6.0);
        }

        Cell<WWindow> cell = c.add(w);
        w.view.scrollOnlyWhenMouseOver = true;
        w.view.hasScrollBar = false;
        w.view.spacing = this.rowGap();
        return cell;
    }

    private WWindow createCategory(WContainer c, Category category, List<Module> modules) {
        WWindow w = this.theme.window(category.name);
        w.id = category.name;
        this.panel(c, w, BepPlatform.icon(category));

        for (Module module : modules) {
            w.add(this.theme.module(module)).expandX();
        }

        return w;
    }

    private void createSearchW(WContainer w, String text) {
        if (!text.isEmpty()) {
            ModuleIndex.search(text, this.titleHits, this.titles, this.settingHits);
            if (!this.titleHits.isEmpty()) {
                WSection section = (WSection)w.add(this.theme.section("Modules")).expandX().widget();
                section.spacing = this.rowGap();

                for (int i = 0; i < this.titleHits.size(); i++) {
                    section.add(this.theme.module(this.titleHits.get(i), this.titles.get(i))).expandX();
                }
            }

            if (!this.settingHits.isEmpty()) {
                WSection section = (WSection)w.add(this.theme.section("Settings")).expandX().widget();
                section.spacing = this.rowGap();

                for (Module module : this.settingHits) {
                    section.add(this.theme.module(module)).expandX();
                }
            }
        }
    }

    private WWindow createSearch(WContainer c) {
        WWindow w = this.theme.window("Search");
        w.id = "search";
        this.searchWindow = w;
        this.panel(c, w, BepPlatform.stack(Items.COMPASS));
        w.view.maxHeight = w.view.maxHeight - this.theme.scale(20.0);
        WVerticalList l = this.theme.verticalList();
        WTextBox text = (WTextBox)w.add(this.theme.textBox("", "Search modules...")).minWidth(160.0).expandX().widget();
        text.setFocused(true);
        this.searchTextBox = text;
        text.action = () -> {
            l.clear();
            this.createSearchW(l, text.get());
        };
        w.add(l).expandX();
        this.createSearchW(l, text.get());
        return w;
    }

    private Cell<WWindow> createFavorites(WContainer c) {
        if (ModuleIndex.favorites().isEmpty()) {
            return null;
        } else {
            WWindow w = this.theme.window("Favorites");
            w.id = "favorites";
            Cell<WWindow> cell = this.panel(c, w, BepPlatform.stack(Items.NETHER_STAR));
            this.createFavoritesW(w);
            return cell;
        }
    }

    private boolean createFavoritesW(WWindow w) {
        List<Module> modules = ModuleIndex.favorites();

        for (Module module : modules) {
            w.add(this.theme.module(module)).expandX();
        }

        return !modules.isEmpty();
    }

    private static final class Panel {
        final WWindow window;
        final double ownLimit;
        double cap = Double.POSITIVE_INFINITY;

        Panel(WWindow window) {
            this.window = window;
            this.ownLimit = window.view.maxHeight;
        }

        void limit() {
            this.window.view.maxHeight = Math.min(this.ownLimit, this.cap);
        }
    }

    private class WPanelsController extends WContainer {
        private final List<PanelsModulesScreen.Panel> panels = new ArrayList<>();
        private final PanelFlow.Plan plan = new PanelFlow.Plan();
        private Cell<WWindow> favorites;
        private double[] widths = new double[0];
        private double[] heights = new double[0];
        private double[] headers = new double[0];
        private boolean[] saved = new boolean[0];

        private WPanelsController() {
        }

        public void init() {
            for (Category category : ModuleIndex.categories()) {
                this.panels.add(new PanelsModulesScreen.Panel(PanelsModulesScreen.this.createCategory(this, category, ModuleIndex.modules(category))));
            }

            this.panels.add(new PanelsModulesScreen.Panel(PanelsModulesScreen.this.createSearch(this)));
        }

        void refresh() {
            if (this.favorites == null) {
                this.favorites = PanelsModulesScreen.this.createFavorites(this);
                if (this.favorites != null) {
                    this.panels.add(new PanelsModulesScreen.Panel((WWindow)this.favorites.widget()));
                }
            } else {
                WWindow window = (WWindow)this.favorites.widget();
                window.clear();
                if (!PanelsModulesScreen.this.createFavoritesW(window)) {
                    this.remove(this.favorites);
                    this.panels.removeIf(panel -> panel.window == window);
                    this.favorites = null;
                }
            }
        }

        public void calculateSize() {
            for (PanelsModulesScreen.Panel panel : this.panels) {
                panel.limit();
            }

            super.calculateSize();
            if (this.plan()) {
                for (PanelsModulesScreen.Panel panel : this.panels) {
                    panel.limit();
                }

                super.calculateSize();
            }
        }

        private boolean plan() {
            int count = this.panels.size();
            if (this.widths.length != count) {
                this.widths = new double[count];
                this.heights = new double[count];
                this.headers = new double[count];
                this.saved = new boolean[count];
            }

            for (int i = 0; i < count; i++) {
                WWindow window = this.panels.get(i).window;
                WindowConfig config = this.theme.getWindowConfig(window.id);
                this.widths[i] = window.width;
                this.heights[i] = window.height;
                this.headers[i] = window.height - window.view.height;
                this.saved[i] = config.x != -1.0 || config.y != -1.0;
            }

            double row = this.theme.scale(PanelsModulesScreen.this.bepTheme.style.geo.rowPad) * 2.0 + this.theme.textHeight();
            double minBody = 5.0 * row + 4.0 * this.theme.scale(PanelsModulesScreen.this.rowGap());
            PanelFlow.plan(
                this.widths,
                this.heights,
                this.headers,
                this.saved,
                Utils.getWindowWidth(),
                Utils.getWindowHeight() - PanelsModulesScreen.this.bottomReserve(),
                PanelsModulesScreen.this.bepTheme.session.barThickness,
                this.theme.scale(8.0),
                minBody,
                this.plan
            );
            boolean changed = false;

            for (int i = 0; i < count; i++) {
                PanelsModulesScreen.Panel panel = this.panels.get(i);
                if (panel.cap != this.plan.maxBody[i]) {
                    panel.cap = this.plan.maxBody[i];
                    changed = true;
                }
            }

            return changed;
        }

        protected void onCalculateWidgetPositions() {
            double gap = this.theme.scale(8.0);

            for (int i = 0; i < this.cells.size(); i++) {
                Cell<?> cell = (Cell<?>)this.cells.get(i);
                WWidget widget = cell.widget();
                boolean flowed = !Double.isNaN(this.plan.x[i]);
                cell.x = flowed ? this.plan.x[i] : gap;
                cell.y = flowed ? this.plan.y[i] : PanelsModulesScreen.this.bepTheme.session.barThickness + gap;
                cell.width = widget.width;
                cell.height = widget.height;
                cell.alignWidget();
            }
        }
    }
}
