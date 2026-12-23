package bep.hax.gui.theme.layout;

import bep.hax.gui.theme.BepPlatform;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;

public final class ModuleIndex {
    private static final Comparator<Module> BY_NAME = (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name);
    private static final Comparator<Module> BY_TITLE = (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title);

    private ModuleIndex() {
    }

    public static List<Category> categories() {
        List<Category> categories = new ArrayList<>();

        for (Category category : Modules.loopCategories()) {
            if (!modules(category).isEmpty()) {
                categories.add(category);
            }
        }

        return categories;
    }

    public static List<Module> modules(Category category) {
        List<Module> hidden = (List<Module>)Config.get().hiddenModules.get();
        List<Module> modules = new ArrayList<>();

        for (Module module : Modules.get().getGroup(category)) {
            if (!hidden.contains(module)) {
                modules.add(module);
            }
        }

        return modules;
    }

    public static List<Module> favorites() {
        List<Module> modules = new ArrayList<>();

        for (Module module : Modules.get().getAll()) {
            if (module.favorite) {
                modules.add(module);
            }
        }

        modules.sort(BY_NAME);
        return modules;
    }

    public static List<Module> active() {
        List<Module> hidden = (List<Module>)Config.get().hiddenModules.get();
        List<Module> modules = new ArrayList<>();

        for (Module module : Modules.get().getAll()) {
            if (module.isActive() && !hidden.contains(module)) {
                modules.add(module);
            }
        }

        modules.sort(BY_TITLE);
        return modules;
    }

    public static List<Module> all() {
        List<Module> hidden = (List<Module>)Config.get().hiddenModules.get();
        List<Module> modules = new ArrayList<>();

        for (Module module : Modules.get().getAll()) {
            if (!hidden.contains(module)) {
                modules.add(module);
            }
        }

        modules.sort(BY_TITLE);
        return modules;
    }

    public static void search(String text, List<Module> titleHits, List<String> titles, List<Module> settingHits) {
        titleHits.clear();
        titles.clear();
        settingHits.clear();
        int cap = (Integer)Config.get().moduleSearchCount.get();
        BepPlatform.searchTitles(text, (modulex, title) -> {
            if (titleHits.size() < cap) {
                titleHits.add(modulex);
                titles.add(title);
            }
        });

        for (Module module : Modules.get().searchSettingTitles(text)) {
            if (settingHits.size() >= cap) {
                break;
            }

            settingHits.add(module);
        }
    }

    public static Module byName(String name) {
        for (Module module : Modules.get().getAll()) {
            if (module.name.equals(name)) {
                return module;
            }
        }

        return null;
    }
}
