package bep.hax.gui.theme.rail;

import bep.hax.gui.theme.BepModulesScreen;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.layout.ModuleIndex;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class RailModulesScreen extends BepModulesScreen {
    static final String FAVORITES = "favorites";
    static final String ACTIVE = "active";
    private final RailTheme rail;
    private final List<WRailCategory> entries = new ArrayList<>();
    private final List<Module> titleHits = new ArrayList<>();
    private final List<Module> settingHits = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();
    private WRailFrame frame;
    private WRailCategory selected;

    public RailModulesScreen(RailTheme theme) {
        super(theme);
        this.rail = theme;
    }

    @Override
    protected void build() {
        this.frame = (WRailFrame)this.add(new WRailFrame(this)).widget();
        this.frame.search.action = this::fill;
        this.frame.search.setFocused(true);
    }

    @Override
    protected void refresh() {
        WRailCategory previous = this.selected;
        this.buildEntries();
        this.selected = this.entry(previous != null ? previous.key : (String)this.rail.lastCategory.get());
        if (previous != null && previous.key.equals(this.selected.key) && !this.selected.key.equals("favorites") && !this.selected.key.equals("active")) {
            this.present();
        } else {
            this.fill();
        }
    }

    @Override
    protected void focusSearch() {
        this.frame.search.setFocused(true);
        this.frame.search.setCursorMax();
    }

    private void buildEntries() {
        this.entries.clear();
        this.frame.entries.clear();
        boolean icons = this.theme.categoryIcons();
        List<Module> favorites = ModuleIndex.favorites();
        if (!favorites.isEmpty()) {
            this.addEntry("favorites", null, "Favorites", icons ? BepPlatform.stack(Items.NETHER_STAR) : null, favorites);
        }

        this.addEntry("active", null, "Active", icons ? BepPlatform.stack(Items.REDSTONE_TORCH) : null, ModuleIndex.all());

        for (Category category : ModuleIndex.categories()) {
            this.addEntry(category.name, category, category.name, icons ? BepPlatform.icon(category) : null, ModuleIndex.modules(category));
        }
    }

    private void addEntry(String key, Category category, String text, ItemStack icon, List<Module> modules) {
        WRailCategory entry = new WRailCategory(key, category, text, icon, modules);
        entry.select = () -> this.choose(entry);
        this.frame.entries.add(entry).expandX();
        this.entries.add(entry);
    }

    private WRailCategory entry(String key) {
        WRailCategory active = null;
        WRailCategory firstCategory = null;

        for (WRailCategory entry : this.entries) {
            if (entry.key.equals(key)) {
                return entry;
            }

            if (entry.category == null && entry.key.equals("active")) {
                active = entry;
            }

            if (entry.category != null && firstCategory == null) {
                firstCategory = entry;
            }
        }

        return firstCategory != null ? firstCategory : active;
    }

    private void choose(WRailCategory entry) {
        boolean searching = !this.frame.search.get().isEmpty();
        if (entry != this.selected || searching) {
            this.selected = entry;
            this.rail.lastCategory.set(entry.key);
            if (searching) {
                this.frame.search.set("");
            }

            this.bepTheme.session.enterList(this.bepTheme.motion);
            this.fill();
        }
    }

    private List<Module> modulesOf(WRailCategory entry) {
        if (entry.category != null) {
            return ModuleIndex.modules(entry.category);
        } else {
            return entry.key.equals("favorites") ? ModuleIndex.favorites() : ModuleIndex.active();
        }
    }

    private void present() {
        if (!this.frame.search.get().isEmpty()) {
            this.frame.mark(null);
        } else {
            this.frame.mark(this.selected);
            this.frame.heading(this.selected.heading(), this.selected, null);
        }
    }

    private void fill() {
        String text = this.frame.search.get();
        boolean described = (Boolean)this.rail.moduleDescriptions.get();
        WView rows = this.frame.rows();
        this.present();
        if (text.isEmpty()) {
            List<Module> modules = this.modulesOf(this.selected);

            for (int i = 0; i < modules.size(); i++) {
                Module module = modules.get(i);
                rows.add(new WRailModule(module, module.title, described, i)).expandX();
            }
        } else {
            ModuleIndex.search(text, this.titleHits, this.titles, this.settingHits);
            this.frame.heading(Lang.ui("Search"), null, null);
            int order = 0;
            if (!this.titleHits.isEmpty()) {
                rows.add(this.theme.horizontalSeparator("Modules")).expandX();

                for (int i = 0; i < this.titleHits.size(); i++) {
                    rows.add(new WRailModule(this.titleHits.get(i), this.titles.get(i), described, order++)).expandX();
                }
            }

            if (!this.settingHits.isEmpty()) {
                rows.add(this.theme.horizontalSeparator("Settings")).expandX();

                for (Module module : this.settingHits) {
                    rows.add(new WRailModule(module, module.title, described, order++)).expandX();
                }
            }
        }
    }
}
