package bep.hax.util;

import bep.hax.BaritoneSupport;
import bep.hax.Bep;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.Supplier;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.meteor.CustomFontChangedEvent;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;

public final class Lang {
    public static final List<String> CATALOGS = List.of("es_es", "pt_br", "ru_ru", "de_de", "fr_fr", "pl_pl", "zh_cn", "ja_jp", "tr_tr", "uk_ua");
    private static volatile Map<String, String> catalog = Map.of();
    private static String catalogCode;
    private static volatile boolean enabled = true;
    private static int verbatim;
    private static volatile Set<String> moduleTitles = Set.of();
    private static volatile boolean vanillaFont;

    private Lang() {
    }

    public static String tr(String en) {
        if (en == null) {
            return null;
        } else {
            String t = catalog.get(en);
            return t != null ? t : en;
        }
    }

    public static String ui(String en) {
        return en != null && verbatim <= 0 && !moduleTitles.contains(en) ? tr(en) : en;
    }

    public static <T> T verbatim(Supplier<T> build) {
        verbatim++;

        Object result;
        try {
            result = build.get();
        } finally {
            verbatim--;
        }

        return (T)result;
    }

    public static String value(Object value) {
        return value(value, value.toString());
    }

    public static String value(Object value, String text) {
        if (value instanceof Lang.Keyed keyed) {
            String t = catalog.get(keyed.langKey());
            return t != null ? t : text;
        } else {
            return value instanceof Enum ? tr(text) : text;
        }
    }

    public static String f(String template, Object... args) {
        String t = tr(template);
        if (t != template) {
            try {
                return String.format(t, args);
            } catch (IllegalFormatException ignored) {
            }
        }

        return String.format(template, args);
    }

    public static boolean vanillaFont() {
        return vanillaFont;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
        reload();
    }

    public static synchronized void reload() {
        String code = enabled && BaritoneSupport.isPresent() ? catalogFor(selectedLanguage()) : null;
        Map<String, String> loaded = Objects.equals(code, catalogCode) ? catalog : (code == null ? Map.of() : load(code));
        catalogCode = code;
        Set<String> titles = new HashSet<>();
        if (Modules.get() != null) {
            for (Module module : Modules.get().getAll()) {
                titles.add(module.title);
            }
        }

        moduleTitles = Set.copyOf(titles);
        boolean wasVanilla = vanillaFont;
        catalog = loaded;
        vanillaFont = needsVanillaFont(loaded);
        if (vanillaFont != wasVanilla) {
            MeteorClient.EVENT_BUS.post(CustomFontChangedEvent.get());
            if (MeteorClient.mc != null && MeteorClient.mc.currentScreen instanceof WidgetScreen screen) {
                screen.invalidate();
            }
        }
    }

    private static String selectedLanguage() {
        return MeteorClient.mc != null && MeteorClient.mc.getLanguageManager() != null ? MeteorClient.mc.getLanguageManager().getLanguage() : "en_us";
    }

    static String catalogFor(String language) {
        if (language == null) {
            return null;
        } else {
            String code = language.toLowerCase(Locale.ROOT);
            if (CATALOGS.contains(code)) {
                return code;
            } else {
                int sep = code.indexOf(95);
                String family = (sep < 0 ? code : code.substring(0, sep)) + "_";

                for (String catalog : CATALOGS) {
                    if (catalog.startsWith(family)) {
                        return catalog;
                    }
                }

                return null;
            }
        }
    }

    private static Map<String, String> load(String code) {
        String path = "/assets/bephax/i18n/" + code + ".json";

        try {
            Map translations;
            try (InputStream in = Lang.class.getResourceAsStream(path)) {
                if (in == null) {
                    Bep.LOG.warn("[Lang] {} not found", path);
                    return Map.of();
                }

                Type type = (new TypeToken<Map<String, String>>() {}).getType();
                Map<String, String> raw = (Map<String, String>)new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type);
                if (raw == null) {
                    return Map.of();
                }

                translations = accept(raw);
            }

            return translations;
        } catch (Exception loadError) {
            Bep.LOG.error("[Lang] failed to load {}", path, loadError);
            return Map.of();
        }
    }

    private static Map<String, String> accept(Map<String, String> raw) {
        Map<String, String> out = new HashMap<>(raw.size() * 2);

        for (Entry<String, String> e : raw.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                out.put(e.getKey(), Normalizer.normalize(e.getValue(), Form.NFC));
            }
        }

        return Map.copyOf(out);
    }

    static boolean needsVanillaFont(Map<String, String> catalog) {
        for (Entry<String, String> e : catalog.entrySet()) {
            String value = e.getValue();
            int i = 0;

            while (i < value.length()) {
                int cp = value.codePointAt(i);
                i += Character.charCount(cp);
                if (!baked(cp) && e.getKey().indexOf(cp) < 0) {
                    return true;
                }
            }
        }

        return false;
    }

    public static boolean baked(int cp) {
        return cp < 32 || cp <= 126 || cp >= 160 && cp <= 383 || cp >= 880 && cp <= 1279 || cp == 8734;
    }

    public interface Keyed {
        String langKey();
    }
}
