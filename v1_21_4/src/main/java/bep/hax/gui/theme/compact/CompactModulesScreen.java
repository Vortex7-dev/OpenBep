package bep.hax.gui.theme.compact;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepModulesScreen;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.layout.ModuleIndex;
import bep.hax.gui.theme.layout.StateCodec;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

public class CompactModulesScreen extends BepModulesScreen {
    static final String FAVORITES = "favorites";
    private final CompactTheme compact;
    private final List<String> open;
    private final List<Module> titleHits = new ArrayList<>();
    private final List<Module> settingHits = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();
    private List<Module> shownFavorites = List.of();
    private WCompactColumn column;
    private boolean filled;

    public CompactModulesScreen(CompactTheme theme) {
        super(theme);
        this.compact = theme;
        this.open = StateCodec.split((String)theme.openCategories.get());
    }

    @Override
    protected void build() {
        this.column = (WCompactColumn)this.add(new WCompactColumn(this, this.compact)).widget();
        this.column.search.action = this::fill;
        this.column.search.setFocused(true);
    }

    @Override
    protected void refresh() {
        if (!this.filled) {
            this.filled = true;
            this.fill();
        } else {
            if (this.column.search.get().isEmpty() && !ModuleIndex.favorites().equals(this.shownFavorites)) {
                this.rebuild();
            }
        }
    }

    @Override
    protected void focusSearch() {
        this.column.search.setFocused(true);
        this.column.search.setCursorMax();
    }

    double helpWidth() {
        return this.help == null ? 0.0 : this.help.width;
    }

    private void fill() {
        String text = this.column.search.get();
        WView list = this.column.list();
        if (text.isEmpty()) {
            this.tree(list);
        } else {
            ModuleIndex.search(text, this.titleHits, this.titles, this.settingHits);
            if (!this.titleHits.isEmpty()) {
                list.add(this.theme.horizontalSeparator("Modules")).expandX().padHorizontal(6.0).padVertical(3.0);

                for (int i = 0; i < this.titleHits.size(); i++) {
                    list.add(((BepGuiTheme)this.theme).module(this.titleHits.get(i), this.titles.get(i))).expandX();
                }
            }

            if (!this.settingHits.isEmpty()) {
                list.add(this.theme.horizontalSeparator("Settings")).expandX().padHorizontal(6.0).padVertical(3.0);

                for (Module module : this.settingHits) {
                    list.add(((BepGuiTheme)this.theme).module(module, module.title)).expandX();
                }
            }
        }
    }

    private void rebuild() {
        WView list = this.column.view();
        list.clear();
        this.tree(list);
    }

    private void tree(WView list) {
        boolean icons = this.theme.categoryIcons();
        this.shownFavorites = ModuleIndex.favorites();
        if (!this.shownFavorites.isEmpty()) {
            this.fold(list, "favorites", "Favorites", icons ? BepPlatform.stack(Items.NETHER_STAR) : null, this.shownFavorites);
        }

        for (Category category : ModuleIndex.categories()) {
            this.fold(list, category.name, category.name, icons ? BepPlatform.icon(category) : null, ModuleIndex.modules(category));
        }
    }

    private void fold(WView list, String key, String text, ItemStack icon, List<Module> modules) {
        boolean expanded = this.open.contains(key);
        WCompactHeader header = new WCompactHeader(text, icon, modules, expanded);
        header.action = () -> this.toggle(key);
        list.add(header).expandX();
        if (expanded) {
            for (Module module : modules) {
                list.add(((BepGuiTheme)this.theme).module(module, module.title)).expandX();
            }
        }
    }

    private void toggle(String key) {
        CompactLayout.toggle(this.open, key, (Boolean)this.compact.singleOpen.get());
        this.compact.openCategories.set(StateCodec.join(this.open));
        this.rebuild();
    }
}
