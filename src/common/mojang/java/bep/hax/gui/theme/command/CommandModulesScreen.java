package bep.hax.gui.theme.command;

import bep.hax.gui.theme.BepModulesScreen;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.layout.ModuleIndex;
import bep.hax.gui.theme.layout.StateCodec;
import bep.hax.gui.theme.widgets.WBepChip;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;

public class CommandModulesScreen extends BepModulesScreen {
    static final String ALL = "all";
    static final String FAVORITES = "favorites";
    static final String RECENT = "recent";
    static final String ACTIVE = "active";
    static final String MODULES = "modules";
    static final String SETTINGS = "settings";
    private static final String[] NO_ALIASES = new String[0];
    private final CommandTheme command;
    private final List<String> chipKeys = new ArrayList<>();
    private final List<WBepChip> chips = new ArrayList<>();
    private final List<WCommandList.Entry> entries = new ArrayList<>();
    private final CommandMatcher.Match match = new CommandMatcher.Match();
    private int[] kinds = new int[0];
    private int[] froms = new int[0];
    private int[] tos = new int[0];
    private int[] aliases = new int[0];
    private int[] order = new int[0];
    private WCommandSlab slab;
    private String chip = "all";
    private boolean filled;

    public CommandModulesScreen(CommandTheme theme) {
        super(theme);
        this.command = theme;
    }

    @Override
    protected void build() {
        this.slab = (WCommandSlab)this.add(new WCommandSlab(this, this.command)).widget();
        this.slab.search.action = this::fill;
        this.slab.search.setFocused(true);
    }

    @Override
    protected void refresh() {
        this.buildChips();
        this.fill(this.filled);
        this.filled = true;
    }

    public void mouseMoved(double mouseX, double mouseY) {
        if (BepPlatform.screen() == this) {
            super.mouseMoved(mouseX, mouseY);
        }
    }

    @Override
    protected void focusSearch() {
        this.slab.search.setFocused(true);
        this.slab.search.setCursorMax();
    }

    @Override
    protected boolean onKey(int key, int mods, boolean repeat) {
        if (BepPlatform.ctrlOnly(mods) && this.slab.search.get().isEmpty()) {
            if (key == 67) {
                if (!repeat) {
                    this.toClipboard();
                }

                return true;
            }

            if (key == 86) {
                return repeat || CommandModel.holdsModules(BepPlatform.clipboard()) && this.fromClipboard();
            }
        }

        if (key != 265 && key != 264) {
            boolean enter = key == 257 || key == 335;
            if (!enter && key != 258) {
                return false;
            } else {
                Module module = this.slab.list.selectedModule();
                if (repeat || module == null) {
                    return true;
                } else if (this.slab.list.reveal()) {
                    return true;
                } else {
                    this.used(module);
                    if (enter) {
                        module.toggle();
                        this.slab.list.pulse();
                        if ((Boolean)this.command.closeOnEnter.get()) {
                            this.onClose();
                        }
                    } else {
                        BepPlatform.open(this.theme.moduleScreen(module));
                    }

                    return true;
                }
            }
        } else {
            this.slab.list.advance(key == 264 ? 1 : -1);
            return true;
        }
    }

    void used(Module module) {
        List<String> recent = StateCodec.split((String)this.command.recentModules.get());
        CommandModel.remember(recent, module.name);
        this.command.recentModules.set(StateCodec.join(recent));
    }

    private void buildChips() {
        this.slab.clearChips();
        this.chipKeys.clear();
        this.chips.clear();
        this.addChip("all", "All");
        if (!ModuleIndex.favorites().isEmpty()) {
            this.addChip("favorites", "Favorites");
        }

        this.addChip("active", "Active");

        for (Category category : ModuleIndex.categories()) {
            this.addChip(category.name, category.name);
        }

        if (!this.chipKeys.contains(this.chip)) {
            this.chip = "all";
        }

        this.mark();
    }

    private void addChip(String key, String text) {
        WBepChip widget = this.slab.chip(text);
        widget.action = () -> this.choose(key);
        this.chipKeys.add(key);
        this.chips.add(widget);
    }

    private void mark() {
        for (int i = 0; i < this.chips.size(); i++) {
            this.chips.get(i).selected = this.chipKeys.get(i).equals(this.chip);
        }
    }

    private void choose(String key) {
        if (!key.equals(this.chip)) {
            this.chip = key;
            this.mark();
            this.fill(false);
        }
    }

    private void fill() {
        this.fill(false);
    }

    private void fill(boolean keep) {
        String query = this.slab.search.get().strip();
        List<Module> pool = this.pool();
        this.entries.clear();
        if (!query.isEmpty()) {
            this.search(query, pool);
        } else if (this.chip.equals("all")) {
            this.overview(pool);
        } else {
            this.addGroup(this.chip, null, pool);
        }

        this.slab.list.show(this.entries, keep);
    }

    private List<Module> pool() {
        String chipName = this.chip;

        return switch (chipName) {
            case "all" -> ModuleIndex.all();
            case "favorites" -> ModuleIndex.favorites();
            case "active" -> ModuleIndex.active();
            default -> {
                Iterator categoryIterator = ModuleIndex.categories().iterator();

                Category category;
                do {
                    if (!categoryIterator.hasNext()) {
                        throw new IllegalStateException("no chip for " + this.chip);
                    }

                    category = (Category)categoryIterator.next();
                } while (!category.name.equals(this.chip));

                yield ModuleIndex.modules(category);
            }
        };
    }

    private void overview(List<Module> all) {
        Set<Module> shown = new HashSet<>(all);
        this.addGroup("favorites", "Favorites", ModuleIndex.favorites());
        List<Module> recent = new ArrayList<>();

        for (String name : StateCodec.split((String)this.command.recentModules.get())) {
            Module module = ModuleIndex.byName(name);
            if (module != null && shown.contains(module)) {
                recent.add(module);
            }
        }

        this.addGroup("recent", "Recent", recent);
        this.addGroup("active", "Active", ModuleIndex.active());
        this.addGroup("all", "All", all);
    }

    private void addGroup(String key, String title, List<Module> modules) {
        if (!modules.isEmpty()) {
            if (title != null) {
                this.entries.add(WCommandList.Entry.title(title, key));
            }

            for (Module module : modules) {
                this.entries.add(WCommandList.Entry.row(module, module.title, 0, 0, key));
            }
        }
    }

    private void search(String query, List<Module> pool) {
        int count = pool.size();
        if (this.kinds.length < count) {
            this.kinds = new int[count];
            this.froms = new int[count];
            this.tos = new int[count];
            this.aliases = new int[count];
            this.order = new int[count];
        }

        boolean useAliases = (Boolean)Config.get().moduleAliases.get();

        for (int i = 0; i < count; i++) {
            Module module = pool.get(i);
            CommandMatcher.match(query, module.title, useAliases ? module.aliases : NO_ALIASES, this.match);
            this.kinds[i] = this.match.kind;
            this.froms[i] = this.match.from;
            this.tos[i] = this.match.to;
            this.aliases[i] = this.match.alias;
        }

        int hits = CommandMatcher.rank(this.kinds, count, this.order);
        Set<Module> titled = new HashSet<>();
        if (hits > 0) {
            this.entries.add(WCommandList.Entry.title("Modules", "modules"));
        }

        for (int k = 0; k < hits; k++) {
            int i = this.order[k];
            Module module = pool.get(i);
            titled.add(module);
            if (this.aliases[i] < 0) {
                this.entries.add(WCommandList.Entry.row(module, module.title, this.froms[i], this.tos[i], "modules"));
            } else {
                int aliasStart = module.title.length() + 2;
                this.entries
                    .add(
                        WCommandList.Entry.row(
                            module,
                            module.title + " (" + module.aliases[this.aliases[i]] + ")",
                            this.froms[i] + aliasStart,
                            this.tos[i] + aliasStart,
                            "modules"
                        )
                    );
            }
        }

        Set<Module> inPool = new HashSet<>(pool);
        int cap = (Integer)Config.get().moduleSearchCount.get();
        int settings = 0;

        for (Module module : Modules.get().searchSettingTitles(query)) {
            if (settings >= cap) {
                break;
            }

            if (inPool.contains(module) && !titled.contains(module) && this.settingMatches(query, module)) {
                if (settings == 0) {
                    this.entries.add(WCommandList.Entry.title("Settings", "settings"));
                }

                this.entries.add(WCommandList.Entry.row(module, module.title, 0, 0, "settings"));
                settings++;
            }
        }
    }

    private boolean settingMatches(String query, Module module) {
        for (SettingGroup settingGroup : module.settings) {
            for (Setting<?> setting : settingGroup) {
                CommandMatcher.match(query, setting.title, NO_ALIASES, this.match);
                if (this.match.kind <= 2) {
                    return true;
                }
            }
        }

        return false;
    }
}
