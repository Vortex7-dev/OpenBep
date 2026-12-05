package bep.hax.gui.theme;

import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.panels.PanelsModulesScreen;
import bep.hax.gui.theme.panels.PanelsStyle;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Defaults;
import bep.hax.gui.theme.style.Rgba;
import bep.hax.gui.theme.style.Skin;
import bep.hax.gui.theme.widgets.WBepAccount;
import bep.hax.gui.theme.widgets.WBepButton;
import bep.hax.gui.theme.widgets.WBepCheckbox;
import bep.hax.gui.theme.widgets.WBepChip;
import bep.hax.gui.theme.widgets.WBepConfirmedButton;
import bep.hax.gui.theme.widgets.WBepConfirmedMinus;
import bep.hax.gui.theme.widgets.WBepDropdown;
import bep.hax.gui.theme.widgets.WBepFavorite;
import bep.hax.gui.theme.widgets.WBepHorizontalSeparator;
import bep.hax.gui.theme.widgets.WBepLabel;
import bep.hax.gui.theme.widgets.WBepMinus;
import bep.hax.gui.theme.widgets.WBepModule;
import bep.hax.gui.theme.widgets.WBepMultiLabel;
import bep.hax.gui.theme.widgets.WBepPlus;
import bep.hax.gui.theme.widgets.WBepQuad;
import bep.hax.gui.theme.widgets.WBepSection;
import bep.hax.gui.theme.widgets.WBepSlider;
import bep.hax.gui.theme.widgets.WBepTextBox;
import bep.hax.gui.theme.widgets.WBepTooltip;
import bep.hax.gui.theme.widgets.WBepTopBar;
import bep.hax.gui.theme.widgets.WBepTriangle;
import bep.hax.gui.theme.widgets.WBepVerticalSeparator;
import bep.hax.gui.theme.widgets.WBepView;
import bep.hax.gui.theme.widgets.WBepWindow;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.renderer.packer.GuiTexture;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.utils.AlignmentX;
import meteordevelopment.meteorclient.gui.utils.CharFilter;
import meteordevelopment.meteorclient.gui.widgets.WAccount;
import meteordevelopment.meteorclient.gui.widgets.WHorizontalSeparator;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WQuad;
import meteordevelopment.meteorclient.gui.widgets.WTooltip;
import meteordevelopment.meteorclient.gui.widgets.WTopBar;
import meteordevelopment.meteorclient.gui.widgets.WVerticalSeparator;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.gui.widgets.input.WDropdown;
import meteordevelopment.meteorclient.gui.widgets.input.WSlider;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox.Renderer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WConfirmedButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WConfirmedMinus;
import meteordevelopment.meteorclient.gui.widgets.pressable.WFavorite;
import meteordevelopment.meteorclient.gui.widgets.pressable.WMinus;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPlus;
import meteordevelopment.meteorclient.gui.widgets.pressable.WTriangle;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.DoubleSetting.Builder;
import meteordevelopment.meteorclient.systems.accounts.Account;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

public class BepGuiTheme extends BepStyledTheme {
    public static final String NAME = "BepHax";
    private static final double MAX_RADIUS = 12.0;
    private static final double MAX_WINDOW_RADIUS = 20.0;
    private static final double MAX_WINDOW_RADIUS_UNITS = 16.0;
    protected final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup sgColors = this.settings.createGroup("Colors");
    private final SettingGroup sgText = this.settings.createGroup("Text");
    private final SettingGroup sgBackground = this.settings.createGroup("Background");
    private final SettingGroup sgOutline = this.settings.createGroup("Outline");
    private final SettingGroup sgSeparator = this.settings.createGroup("Separator");
    private final SettingGroup sgScrollbar = this.settings.createGroup("Scrollbar");
    private final SettingGroup sgSlider = this.settings.createGroup("Slider");
    private final SettingGroup sgStarscript = this.settings.createGroup("Starscript");
    public final Setting<Double> scale = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("scale")).description("Scale of the GUI."))
                    .defaultValue(1.0)
                    .min(0.75)
                    .sliderRange(0.75, 4.0)
                    .onSliderRelease()
                    .onChanged(v -> {
                        if (BepPlatform.screen() instanceof WidgetScreen widgetScreen) {
                            widgetScreen.invalidate();
                        }
                    }))
                .build()
        );
    public final Setting<Integer> cornerRadius = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("corner-radius"))
                        .description("How rounded windows and controls are. 0 is fully square."))
                    .defaultValue(this.style.defaults.cornerRadius))
                .min(0)
                .sliderRange(0, 12)
                .build()
        );
    public final Setting<Boolean> windowShadow = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("window-shadow"))
                            .description("Soft shadow under every window."))
                        .defaultValue(this.style.defaults.windowShadow))
                    .visible(() -> this.style.geo.shadowBlur > 0.0))
                .build()
        );
    public final Setting<AlignmentX> moduleAlignment = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("module-alignment"))
                        .description("How module titles are aligned."))
                    .defaultValue(AlignmentX.Left))
                .build()
        );
    public final Setting<BepGuiTheme.ActiveIndicator> activeIndicator = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("active-indicator"))
                        .description("How an enabled module is marked in its row."))
                    .defaultValue(indicator(this.style.defaults)))
                .build()
        );
    public final Setting<Boolean> showKeybinds = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-keybinds"))
                        .description("Show a module's bind at the end of its row."))
                    .defaultValue(true))
                .build()
        );
    public final Setting<Boolean> categoryIcons = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("category-icons"))
                        .description("Adds item icons to module categories."))
                    .defaultValue(this.style.defaults.categoryIcons))
                .build()
        );
    public final Setting<Boolean> modulesHelpText = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("modules-help-text"))
                        .description("Toggle help text in the modules screen."))
                    .defaultValue(false))
                .build()
        );
    public final Setting<Boolean> hideHUD = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("hide-HUD"))
                            .description("Hide HUD when in GUI."))
                        .defaultValue(false))
                    .onChanged(v -> {
                        if (BepPlatform.screen() instanceof WidgetScreen) {
                            BepPlatform.hideHud(v);
                        }
                    }))
                .build()
        );
    public final Setting<BepGuiTheme.Animations> animations = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("animations"))
                        .description("How much the GUI animates. Reduced keeps fades and drops movement."))
                    .defaultValue(this.style.defaults.reducedMotion ? BepGuiTheme.Animations.Reduced : BepGuiTheme.Animations.Full))
                .build()
        );
    public final Setting<Double> animationSpeed = this.sgGeneral
        .add(
            ((Builder)((Builder)new Builder().name("animation-speed")).description("Speed multiplier of GUI animations."))
                .defaultValue(1.0)
                .min(0.5)
                .max(2.0)
                .sliderRange(0.5, 2.0)
                .build()
        );
    public final Setting<Boolean> lowPower = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("low-power"))
                        .description("Draws the GUI flat and without animations while the game window is unfocused."))
                    .defaultValue(true))
                .build()
        );
    public final Setting<Integer> backdropDim = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("backdrop-dim"))
                        .description("How much the world is darkened behind the GUI, in percent."))
                    .defaultValue(this.style.defaults.backdropDim))
                .min(0)
                .max(80)
                .sliderRange(0, 80)
                .build()
        );
    public final Setting<SettingColor> accentColor = this.color("accent", "Main color of the GUI.", sc(this.style.palette.accent));
    public final Setting<SettingColor> accentSecondaryColor = this.color(
        "accent-secondary", "Second color of accent gradients.", sc(this.style.palette.accent2)
    );
    public final Setting<SettingColor> checkboxColor = this.color("checkbox", "Color of a switched-on checkbox.", sc(this.style.palette.checkOn));
    public final Setting<SettingColor> checkboxOffColor = this.color("checkbox-off", "Color of a switched-off checkbox.", sc(this.style.palette.checkOff));
    public final Setting<SettingColor> plusColor = this.color("plus", "Color of plus button.", sc(this.style.palette.plus));
    public final Setting<SettingColor> minusColor = this.color("minus", "Color of minus button.", sc(this.style.palette.minus));
    public final Setting<SettingColor> favoriteColor = this.color("favorite", "Color of checked favorite button.", sc(this.style.palette.favorite));
    public final Setting<SettingColor> textColor = this.color(this.sgText, "text", "Color of text.", sc(this.style.palette.text));
    public final Setting<SettingColor> textSecondaryColor = this.color(
        this.sgText, "text-secondary-text", "Color of secondary text.", sc(this.style.palette.textDim)
    );
    public final Setting<SettingColor> textHighlightColor = this.color(
        this.sgText, "text-highlight", "Color of text highlighting.", sc(this.style.palette.textHighlight)
    );
    public final Setting<SettingColor> titleTextColor = this.color(this.sgText, "title-text", "Color of title text.", sc(this.style.palette.title));
    public final Setting<SettingColor> loggedInColor = this.color(
        this.sgText, "logged-in-text", "Color of logged in account name.", sc(this.style.palette.loggedIn)
    );
    public final Setting<SettingColor> placeholderColor = this.color(
        this.sgText, "placeholder", "Color of placeholder text.", sc(this.style.palette.placeholder)
    );
    public final Setting<SettingColor> windowBackground = this.color(
        this.sgBackground, "window-background", "Body color of windows.", sc(this.style.palette.window)
    );
    public final Setting<SettingColor> headerBackground = this.color(
        this.sgBackground, "header-background", "Color of window headers, the tab bar and tooltips.", sc(this.style.palette.header)
    );
    public final BepGuiTheme.StateColors widgetBackground = new BepGuiTheme.StateColors(
        this.sgBackground, "background", sc(this.style.palette.control), sc(this.style.palette.controlHover), sc(this.style.palette.controlPress)
    );
    public final Setting<SettingColor> moduleHovered = this.color(
        this.sgBackground, "module-hovered", "Color of a module row under the mouse.", sc(this.style.palette.rowHover)
    );
    public final Setting<SettingColor> moduleActive = this.color(
        this.sgBackground, "module-active", "Color of an enabled module row.", sc(this.style.palette.rowActive)
    );
    public final Setting<SettingColor> shadowColor = this.sgBackground
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name("shadow-color"))
                        .description("Color of window shadows."))
                    .defaultValue(sc(this.style.palette.shadow))
                    .visible(() -> this.style.geo.shadowBlur > 0.0))
                .build()
        );
    public final BepGuiTheme.StateColors outlineColor = new BepGuiTheme.StateColors(
        this.sgOutline,
        "outline",
        sc(this.style.palette.outline),
        sc(this.style.palette.outlineHover),
        sc(this.style.palette.outlinePress),
        () -> this.style.skin.control == Skin.Control.Outlined
    );
    public final Setting<SettingColor> separatorText = this.color(
        this.sgSeparator, "separator-text", "Color of separator text.", sc(this.style.palette.sepText)
    );
    public final Setting<SettingColor> separatorCenter = this.color(
        this.sgSeparator, "separator-center", "Center color of separators.", sc(this.style.palette.sepCenter)
    );
    public final Setting<SettingColor> separatorEdges = this.color(
        this.sgSeparator, "separator-edges", "Color of separator edges.", sc(this.style.palette.sepEdge)
    );
    public final BepGuiTheme.StateColors scrollbarColor = new BepGuiTheme.StateColors(
        this.sgScrollbar, "scrollbar", sc(this.style.palette.scrollbar), sc(this.style.palette.scrollbarHover), sc(this.style.palette.scrollbarPress)
    );
    public final BepGuiTheme.StateColors sliderHandle = new BepGuiTheme.StateColors(
        this.sgSlider, "slider-handle", sc(this.style.palette.handle), sc(this.style.palette.handleHover), sc(this.style.palette.handlePress)
    );
    public final Setting<SettingColor> sliderLeft = this.color(this.sgSlider, "slider-left", "Color of slider left part.", sc(this.style.palette.sliderLeft));
    public final Setting<SettingColor> sliderRight = this.color(
        this.sgSlider, "slider-right", "Color of slider right part.", sc(this.style.palette.sliderRight)
    );
    private final Setting<SettingColor> starscriptText = this.color(
        this.sgStarscript, "starscript-text", "Color of text in Starscript code.", sc(this.style.palette.ssText)
    );
    private final Setting<SettingColor> starscriptBraces = this.color(
        this.sgStarscript, "starscript-braces", "Color of braces in Starscript code.", sc(this.style.palette.ssBraces)
    );
    private final Setting<SettingColor> starscriptParenthesis = this.color(
        this.sgStarscript, "starscript-parenthesis", "Color of parenthesis in Starscript code.", sc(this.style.palette.ssParenthesis)
    );
    private final Setting<SettingColor> starscriptDots = this.color(
        this.sgStarscript, "starscript-dots", "Color of dots in starscript code.", sc(this.style.palette.ssDots)
    );
    private final Setting<SettingColor> starscriptCommas = this.color(
        this.sgStarscript, "starscript-commas", "Color of commas in starscript code.", sc(this.style.palette.ssCommas)
    );
    private final Setting<SettingColor> starscriptOperators = this.color(
        this.sgStarscript, "starscript-operators", "Color of operators in Starscript code.", sc(this.style.palette.ssOperators)
    );
    private final Setting<SettingColor> starscriptStrings = this.color(
        this.sgStarscript, "starscript-strings", "Color of strings in Starscript code.", sc(this.style.palette.ssStrings)
    );
    private final Setting<SettingColor> starscriptNumbers = this.color(
        this.sgStarscript, "starscript-numbers", "Color of numbers in Starscript code.", sc(this.style.palette.ssNumbers)
    );
    private final Setting<SettingColor> starscriptKeywords = this.color(
        this.sgStarscript, "starscript-keywords", "Color of keywords in Starscript code.", sc(this.style.palette.ssKeywords)
    );
    private final Setting<SettingColor> starscriptAccessedObjects = this.color(
        this.sgStarscript, "starscript-accessed-objects", "Color of accessed objects (before a dot) in Starscript code.", sc(this.style.palette.ssAccessed)
    );

    public BepGuiTheme() {
        this("BepHax", PanelsStyle.create());
    }

    protected BepGuiTheme(String name, BepStyle style) {
        super(name, style);
        this.settingsFactory = new BepSettingsFactory(this);
    }

    private static SettingColor sc(Rgba c) {
        return new SettingColor(c.r(), c.g(), c.b(), c.a());
    }

    private static BepGuiTheme.ActiveIndicator indicator(Defaults defaults) {
        if (defaults.indicatorBar && defaults.indicatorDot) {
            return BepGuiTheme.ActiveIndicator.Both;
        } else {
            return defaults.indicatorBar ? BepGuiTheme.ActiveIndicator.Bar : BepGuiTheme.ActiveIndicator.Dot;
        }
    }

    private Setting<SettingColor> color(SettingGroup sg, String name, String description, SettingColor color) {
        return this.color(sg, name, description, color, null);
    }

    private Setting<SettingColor> color(SettingGroup sg, String name, String description, SettingColor color, IVisible visible) {
        return sg.add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                            .name(name + "-color"))
                        .description(description))
                    .defaultValue(color)
                    .visible(visible))
                .build()
        );
    }

    private Setting<SettingColor> color(String name, String description, SettingColor color) {
        return this.color(this.sgColors, name, description, color);
    }

    public void beforeRender() {
        super.beforeRender();
        this.motion.frame(System.nanoTime(), this.mode(), (Double)this.animationSpeed.get(), BepPlatform.windowActive(), (Boolean)this.lowPower.get());
        this.session.baseAlpha = BepPlatform.screenAlpha();
        this.tones.faded = this.session.baseAlpha < 1.0;
        this.resolveTones();
    }

    private Motion.Mode mode() {
        return switch ((BepGuiTheme.Animations)this.animations.get()) {
            case Full -> Motion.Mode.Full;
            case Reduced -> Motion.Mode.Reduced;
            case Off -> Motion.Mode.Off;
        };
    }

    private void resolveTones() {
        this.tones.accent.set((Color)this.accentColor.get());
        this.tones.accent2.set((Color)this.accentSecondaryColor.get());
        this.tones.checkOn.set((Color)this.checkboxColor.get());
        this.tones.checkOff.set((Color)this.checkboxOffColor.get());
        this.tones.plus.set((Color)this.plusColor.get());
        this.tones.minus.set((Color)this.minusColor.get());
        this.tones.favorite.set((Color)this.favoriteColor.get());
        this.tones.text.set((Color)this.textColor.get());
        this.tones.textDim.set((Color)this.textSecondaryColor.get());
        this.tones.textHighlight.set((Color)this.textHighlightColor.get());
        this.tones.title.set((Color)this.titleTextColor.get());
        this.tones.loggedIn.set((Color)this.loggedInColor.get());
        this.tones.placeholder.set((Color)this.placeholderColor.get());
        this.tones.window.set((Color)this.windowBackground.get());
        this.tones.header.set((Color)this.headerBackground.get());
        this.tones.control.set((Color)this.widgetBackground.normal.get());
        this.tones.controlHover.set((Color)this.widgetBackground.hovered.get());
        this.tones.controlPress.set((Color)this.widgetBackground.pressed.get());
        this.tones.rowHover.set((Color)this.moduleHovered.get());
        this.tones.rowActive.set((Color)this.moduleActive.get());
        this.tones.shadow.set((Color)this.shadowColor.get());
        this.tones.outline.set((Color)this.outlineColor.normal.get());
        this.tones.outlineHover.set((Color)this.outlineColor.hovered.get());
        this.tones.outlinePress.set((Color)this.outlineColor.pressed.get());
        this.tones.sepText.set((Color)this.separatorText.get());
        this.tones.sepCenter.set((Color)this.separatorCenter.get());
        this.tones.sepEdge.set((Color)this.separatorEdges.get());
        this.tones.scrollbar.set((Color)this.scrollbarColor.normal.get());
        this.tones.scrollbarHover.set((Color)this.scrollbarColor.hovered.get());
        this.tones.scrollbarPress.set((Color)this.scrollbarColor.pressed.get());
        this.tones.handle.set((Color)this.sliderHandle.normal.get());
        this.tones.handleHover.set((Color)this.sliderHandle.hovered.get());
        this.tones.handlePress.set((Color)this.sliderHandle.pressed.get());
        this.tones.sliderLeft.set((Color)this.sliderLeft.get());
        this.tones.sliderRight.set((Color)this.sliderRight.get());
        this.tones.flat = this.flat();
        this.tones.derive(this.style, (Integer)this.backdropDim.get());
    }

    public void backdrop(GuiRenderer renderer) {
        if (this.tones.scrim.a > 0 && this.session.backdropFrame != this.motion.frameId()) {
            this.session.backdropFrame = this.motion.frameId();
            renderer.quad(0.0, 0.0, Utils.getWindowWidth(), Utils.getWindowHeight(), this.tones.scrim);
        }
    }

    public boolean flat() {
        return this.motion.lowDetail();
    }

    public double hairline() {
        return BepRender.hairline(this.scale(1.0));
    }

    public double pad() {
        return this.scale(this.style.geo.pad);
    }

    public double radius() {
        return this.flat() ? 0.0 : Math.min(BepRender.snap(this.scale(((Integer)this.cornerRadius.get()).intValue())), 12.0);
    }

    public double smallRadius() {
        return Math.min(this.radius(), BepRender.snap(this.scale(this.style.geo.smallRadiusCap)));
    }

    public double windowRadius() {
        if (this.flat()) {
            return 0.0;
        } else {
            double units = Math.min(((Integer)this.cornerRadius.get()).intValue() * this.style.geo.windowRadiusK, 16.0);
            return Math.min(BepRender.snap(this.scale(units)), 20.0);
        }
    }

    public WWindow window(WWidget icon, String title) {
        return (WWindow)this.w(new WBepWindow(icon, title));
    }

    public WLabel label(String text, boolean title, double maxWidth) {
        return maxWidth == 0.0 && !text.contains("\n") ? (WLabel)this.w(new WBepLabel(text, title)) : (WLabel)this.w(new WBepMultiLabel(text, title, maxWidth));
    }

    public WHorizontalSeparator horizontalSeparator(String text) {
        return (WHorizontalSeparator)this.w(new WBepHorizontalSeparator(text));
    }

    public WVerticalSeparator verticalSeparator() {
        return (WVerticalSeparator)this.w(new WBepVerticalSeparator());
    }

    protected WButton button(String text, GuiTexture texture) {
        return (WButton)this.w(new WBepButton(text, texture));
    }

    protected WConfirmedButton confirmedButton(String text, String confirmText, GuiTexture texture) {
        return (WConfirmedButton)this.w(new WBepConfirmedButton(text, confirmText, texture));
    }

    public WMinus minus() {
        return (WMinus)this.w(new WBepMinus());
    }

    public WConfirmedMinus confirmedMinus() {
        return (WConfirmedMinus)this.w(new WBepConfirmedMinus());
    }

    public WPlus plus() {
        return (WPlus)this.w(new WBepPlus());
    }

    public WCheckbox checkbox(boolean checked) {
        return (WCheckbox)this.w(new WBepCheckbox(checked));
    }

    public WSlider slider(double value, double min, double max) {
        return (WSlider)this.w(new WBepSlider(value, min, max));
    }

    public WTextBox textBox(String text, String placeholder, CharFilter filter, Class<? extends Renderer> renderer) {
        return (WTextBox)this.w(new WBepTextBox(text, placeholder, filter, renderer));
    }

    public <T> WDropdown<T> dropdown(T[] values, T value) {
        return (WDropdown<T>)this.w(new WBepDropdown(values, value));
    }

    public WTriangle triangle() {
        return (WTriangle)this.w(new WBepTriangle());
    }

    public WTooltip tooltip(String text) {
        return (WTooltip)this.w(new WBepTooltip(text));
    }

    public WView view() {
        return (WView)this.w(new WBepView());
    }

    public WSection section(String title, boolean expanded, WWidget headerWidget) {
        return (WSection)this.w(new WBepSection(title, expanded, headerWidget));
    }

    public WAccount account(WidgetScreen screen, Account<?> account) {
        return (WAccount)this.w(new WBepAccount(screen, account));
    }

    public WWidget module(Module module, String title) {
        return this.w(new WBepModule(module, title));
    }

    public WQuad quad(Color color) {
        return (WQuad)this.w(new WBepQuad(color));
    }

    public WTopBar topBar() {
        this.session.enterPage(this.motion, BepPlatform.screen() == null);
        return (WTopBar)this.w(new WBepTopBar());
    }

    public WFavorite favorite(boolean checked) {
        return (WFavorite)this.w(new WBepFavorite(checked));
    }

    public WBepChip chip(String text) {
        return (WBepChip)this.w(new WBepChip(text));
    }

    public WBepChip chip(String text, ItemStack icon) {
        return (WBepChip)this.w(new WBepChip(text, icon));
    }

    public TabScreen modulesScreen() {
        return new PanelsModulesScreen(this);
    }

    public boolean isModulesScreen(Screen screen) {
        return screen instanceof BepModulesScreen;
    }

    public Color textColor() {
        return (Color)this.textColor.get();
    }

    public Color textSecondaryColor() {
        return (Color)this.textSecondaryColor.get();
    }

    public Color starscriptTextColor() {
        return (Color)this.starscriptText.get();
    }

    public Color starscriptBraceColor() {
        return (Color)this.starscriptBraces.get();
    }

    public Color starscriptParenthesisColor() {
        return (Color)this.starscriptParenthesis.get();
    }

    public Color starscriptDotColor() {
        return (Color)this.starscriptDots.get();
    }

    public Color starscriptCommaColor() {
        return (Color)this.starscriptCommas.get();
    }

    public Color starscriptOperatorColor() {
        return (Color)this.starscriptOperators.get();
    }

    public Color starscriptStringColor() {
        return (Color)this.starscriptStrings.get();
    }

    public Color starscriptNumberColor() {
        return (Color)this.starscriptNumbers.get();
    }

    public Color starscriptKeywordColor() {
        return (Color)this.starscriptKeywords.get();
    }

    public Color starscriptAccessedObjectColor() {
        return (Color)this.starscriptAccessedObjects.get();
    }

    public TextRenderer textRenderer() {
        return TextRenderer.get();
    }

    public double scale(double value) {
        return value * (Double)this.scale.get();
    }

    public boolean categoryIcons() {
        return (Boolean)this.categoryIcons.get();
    }

    public boolean modulesHelpText() {
        return (Boolean)this.modulesHelpText.get();
    }

    public boolean hideHUD() {
        return (Boolean)this.hideHUD.get();
    }

    public static enum ActiveIndicator {
        Bar,
        Dot,
        Both;

        private ActiveIndicator() {
        }
    }

    public static enum Animations {
        Full,
        Reduced,
        Off;

        private Animations() {
        }
    }

    public class StateColors {
        private final Setting<SettingColor> normal;
        private final Setting<SettingColor> hovered;
        private final Setting<SettingColor> pressed;

        public StateColors(SettingGroup sg, String name, SettingColor c1, SettingColor c2, SettingColor c3) {
            this(sg, name, c1, c2, c3, null);
        }

        public StateColors(SettingGroup sg, String name, SettingColor c1, SettingColor c2, SettingColor c3, IVisible hoveredVisible) {
            this.normal = BepGuiTheme.this.color(sg, name, "Color of " + name + ".", c1);
            this.hovered = BepGuiTheme.this.color(sg, "hovered-" + name, "Color of " + name + " when hovered.", c2, hoveredVisible);
            this.pressed = BepGuiTheme.this.color(sg, "pressed-" + name, "Color of " + name + " when pressed.", c3);
        }
    }
}
