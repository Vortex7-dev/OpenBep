package bep.hax.gui.theme.cards;

import bep.hax.gui.theme.BepModulesScreen;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.layout.ModuleIndex;
import bep.hax.gui.theme.widgets.WBepChip;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class CardsModulesScreen extends BepModulesScreen {
    static final String ALL = "all";
    static final String FAVORITES = "favorites";
    static final String ACTIVE = "active";
    private final CardsTheme cards;
    private final List<String> keys = new ArrayList<>();
    private final List<WBepChip> chips = new ArrayList<>();
    private final List<Module> titleHits = new ArrayList<>();
    private final List<Module> settingHits = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();
    private WCardsFrame frame;
    private String selected;

    public CardsModulesScreen(CardsTheme theme) {
        super(theme);
        this.cards = theme;
    }

    @Override
    protected void build() {
        this.frame = (WCardsFrame)this.add(new WCardsFrame(this)).widget();
        this.frame.search.action = this::fill;
        this.frame.search.setFocused(true);
    }

    @Override
    protected void refresh() {
        String previous = this.selected;
        this.buildChips();
        this.selected = this.resolve(previous != null ? previous : (String)this.cards.lastCategory.get());
        if (previous != null && previous.equals(this.selected) && !this.selected.equals("favorites") && !this.selected.equals("active")) {
            this.mark();
        } else {
            this.fill();
        }
    }

    @Override
    protected void focusSearch() {
        this.frame.search.setFocused(true);
        this.frame.search.setCursorMax();
    }

    private void buildChips() {
        this.keys.clear();
        this.chips.clear();
        this.frame.clearChips();
        boolean icons = this.theme.categoryIcons();
        this.addChip("all", "All", null);
        if (!ModuleIndex.favorites().isEmpty()) {
            this.addChip("favorites", "Favorites", icons ? BepPlatform.stack(Items.NETHER_STAR) : null);
        }

        this.addChip("active", "Active", icons ? BepPlatform.stack(Items.REDSTONE_TORCH) : null);

        for (Category category : ModuleIndex.categories()) {
            this.addChip(category.name, category.name, icons ? BepPlatform.icon(category) : null);
        }
    }

    private void addChip(String key, String text, ItemStack icon) {
        WBepChip chip = this.frame.chip(text, icon);
        chip.action = () -> this.choose(key);
        this.keys.add(key);
        this.chips.add(chip);
    }

    private String resolve(String key) {
        return this.keys.contains(key) ? key : "all";
    }

    private void choose(String key) {
        boolean searching = !this.frame.search.get().isEmpty();
        if (!key.equals(this.selected) || searching) {
            this.selected = key;
            this.cards.lastCategory.set(key);
            if (searching) {
                this.frame.search.set("");
            }

            this.bepTheme.session.enterList(this.bepTheme.motion);
            this.fill();
        }
    }

    private void mark() {
        String shown = this.frame.search.get().isEmpty() ? this.selected : null;

        for (int i = 0; i < this.chips.size(); i++) {
            this.chips.get(i).selected = this.keys.get(i).equals(shown);
        }
    }

    private void fill() {
        String text = this.frame.search.get();
        boolean described = this.cards.cardSize.get() == CardsTheme.CardSize.Comfortable;
        WCardGrid grid = this.frame.grid(described ? 220.0 : 170.0);
        this.mark();
        if (text.isEmpty()) {
            String selection = this.selected;
            switch (selection) {
                case "all":
                    for (Category category : ModuleIndex.categories()) {
                        grid.add(this.theme.horizontalSeparator(category.name));

                        for (Module module : ModuleIndex.modules(category)) {
                            grid.add(new WModuleCard(module, module.title, described));
                        }
                    }
                    break;
                case "favorites":
                    for (Module module : ModuleIndex.favorites()) {
                        grid.add(new WModuleCard(module, module.title, described));
                    }
                    break;
                case "active":
                    for (Module module : ModuleIndex.active()) {
                        grid.add(new WModuleCard(module, module.title, described));
                    }
                    break;
                default:
                    for (Module module : modulesOf(this.selected)) {
                        grid.add(new WModuleCard(module, module.title, described));
                    }
            }
        } else {
            ModuleIndex.search(text, this.titleHits, this.titles, this.settingHits);
            if (!this.titleHits.isEmpty()) {
                grid.add(this.theme.horizontalSeparator("Modules"));

                for (int i = 0; i < this.titleHits.size(); i++) {
                    grid.add(new WModuleCard(this.titleHits.get(i), this.titles.get(i), described));
                }
            }

            if (!this.settingHits.isEmpty()) {
                grid.add(this.theme.horizontalSeparator("Settings"));

                for (Module module : this.settingHits) {
                    grid.add(new WModuleCard(module, module.title, described));
                }
            }
        }
    }

    private static List<Module> modulesOf(String name) {
        for (Category category : ModuleIndex.categories()) {
            if (category.name.equals(name)) {
                return ModuleIndex.modules(category);
            }
        }

        throw new IllegalStateException("no category named " + name);
    }
}
