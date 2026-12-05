package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.FadeAnimator;
import bep.hax.util.Lang;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.meteor.MouseScrollEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.KeybindSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.gui.DrawContext;

public class WheelPicker extends Module {
    static final int MAX_PAGES = 6;
    static final int MIN_SLOTS = 2;
    static final int MAX_SLOTS = 12;
    static final String PAGE_GROUP = "Page ";
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final SettingGroup[] sgPages = this.createPageGroups();
    private final SettingGroup sgSpam = this.settings.createGroup("Spam Protection");
    private final SettingGroup sgRender = this.settings.createGroup("Render");
    private final Setting<Keybind> activationKey = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("activation-key")).description("Key to activate the wheel picker."))
                    .defaultValue(Keybind.fromKey(86)))
                .build()
        );
    private final Setting<Integer> pages = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("pages"))
                        .description("How many pages the wheel has. Scroll while the wheel is open to change page."))
                    .defaultValue(1))
                .min(1)
                .max(6)
                .sliderRange(1, 6)
                .build()
        );
    private final Setting<Boolean> rememberPage = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("remember-page"))
                            .description("Open the wheel on the page you used last instead of the first page."))
                        .defaultValue(false))
                    .visible(() -> (Integer)this.pages.get() > 1))
                .build()
        );
    private final Setting<Boolean> clickToRun = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("click-to-run"))
                        .description("Left click runs the slot you aim at and keeps the wheel open, so one hold can run several actions."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> wheelRadius = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("wheel-radius"))
                        .description("Radius of the wheel in pixels."))
                    .defaultValue(200))
                .min(60)
                .max(500)
                .sliderRange(60, 500)
                .build()
        );
    private final Setting<Integer> wheelX = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("wheel-x-offset"))
                        .description("X offset from center of screen (negative = left, positive = right)."))
                    .defaultValue(0))
                .min(-500)
                .max(500)
                .sliderRange(-500, 500)
                .build()
        );
    private final Setting<Integer> wheelY = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("wheel-y-offset"))
                        .description("Y offset from center of screen (negative = up, positive = down)."))
                    .defaultValue(0))
                .min(-500)
                .max(500)
                .sliderRange(-500, 500)
                .build()
        );
    private final WheelPicker.PageConfig[] pageConfigs = new WheelPicker.PageConfig[6];
    private final Setting<Boolean> spamProtection = this.sgSpam
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("spam-protection"))
                        .description("Enable spam protection for messages."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Integer> messageDelay = this.sgSpam
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("message-delay"))
                            .description("Minimum delay between messages in milliseconds."))
                        .defaultValue(100))
                    .min(100)
                    .max(5000)
                    .sliderRange(100, 5000)
                    .visible(this.spamProtection::get))
                .build()
        );
    private final Setting<Boolean> insertRandomBrackets = this.sgSpam
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("insert-random-brackets"))
                            .description("Insert random text within [] brackets to bypass spam filters."))
                        .defaultValue(true))
                    .visible(this.spamProtection::get))
                .build()
        );
    private final Setting<SettingColor> backgroundColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("background-color"))
                    .description("Background color of wheel sections."))
                .defaultValue(new SettingColor(40, 40, 40, 120))
                .build()
        );
    private final Setting<SettingColor> selectedColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("selected-color"))
                    .description("Color of the selected section."))
                .defaultValue(new SettingColor(100, 200, 255, 160))
                .build()
        );
    private final Setting<SettingColor> textColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("text-color"))
                    .description("Text color for labels."))
                .defaultValue(new SettingColor(255, 255, 255, 255))
                .build()
        );
    private final Setting<SettingColor> moduleActiveColor = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("module-active-color"))
                    .description("Text color for active modules."))
                .defaultValue(new SettingColor(100, 255, 100, 255))
                .build()
        );
    private final Setting<Double> textScale = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("text-scale"))
                    .description("Scale of the text labels."))
                .defaultValue(2.0)
                .min(0.1)
                .max(5.0)
                .sliderRange(0.1, 3.0)
                .build()
        );
    private final Setting<Double> iconScale = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("icon-scale"))
                    .description("Scale of the item icons."))
                .defaultValue(2.0)
                .min(0.1)
                .max(5.0)
                .sliderRange(0.1, 3.0)
                .build()
        );
    private final Setting<Boolean> showIcons = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-icons"))
                        .description("Show item icons on the wheel."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showText = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-text"))
                        .description("Show text labels on the wheel."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> sliceDividers = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("slice-dividers"))
                        .description("Draw a line between the slots."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> showDetails = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-details"))
                        .description("Show what the slot you aim at does above the wheel."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> fadeAnimation = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("fade-animation"))
                        .description("Smoothly fade the wheel in and out instead of snapping when you open/close it."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> fadeDuration = this.sgRender
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                            .name("fade-duration"))
                        .description("How long the fade in/out takes, in seconds."))
                    .defaultValue(0.15)
                    .min(0.0)
                    .sliderRange(0.0, 1.0)
                    .visible(this.fadeAnimation::get))
                .build()
        );
    private final FadeAnimator fade = new FadeAnimator();
    private static boolean wheelActive = false;
    private int page = 0;
    private int selectedSlot = -1;
    private int ranPage = -1;
    private int ranSlot = -1;
    private double scrollRemainder = 0.0;
    private final ArrayDeque<WheelPicker.SlotConfig> pendingActions = new ArrayDeque<>();
    private long lastMessageTime = 0L;
    private double cursorX = 0.0;
    private double cursorY = 0.0;
    private double lastRawX = 0.0;
    private double lastRawY = 0.0;
    private long lastModuleCacheUpdate = 0L;
    private static final long MODULE_CACHE_INTERVAL = 100L;
    private static final String RANDOM_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final double DEAD_ZONE = 20.0;
    private static final int BORDER_WIDTH = 2;
    private static final int INFO_GAP = 6;
    private static final int HOTBAR_HEIGHT = 24;
    private static final int MAX_DETAIL_LENGTH = 48;
    private static final double EDGE_EPSILON = 1.0E-9;

    public static boolean isWheelOpen() {
        return wheelActive || EmoteWheel.isWheelOpen();
    }

    public static void onWheelClick(int button) {
        if (wheelActive && button == 0) {
            WheelPicker wheel = (WheelPicker)Modules.get().get(WheelPicker.class);
            if (wheel != null && (Boolean)wheel.clickToRun.get() && wheel.selectedSlot >= 0) {
                wheel.pendingActions.add(wheel.pageConfigs[wheel.page].slots[wheel.selectedSlot]);
                wheel.ranPage = wheel.page;
                wheel.ranSlot = wheel.selectedSlot;
            }
        }
    }

    public WheelPicker() {
        super(Bep.CATEGORY, "wheel-picker", "GTA-style wheel menu for quick macros and actions.");

        for (int i = 0; i < 6; i++) {
            this.pageConfigs[i] = new WheelPicker.PageConfig(i);
        }
    }

    private SettingGroup[] createPageGroups() {
        SettingGroup[] groups = new SettingGroup[6];

        for (int i = 0; i < 6; i++) {
            groups[i] = this.settings.createGroup("Page " + (i + 1));
        }

        return groups;
    }

    public Module fromTag(NbtCompound tag) {
        WheelPicker.LegacySlots.migrate(tag);
        return super.fromTag(tag);
    }

    public void onActivate() {
        wheelActive = false;
        this.selectedSlot = -1;
        this.ranSlot = -1;
        this.pendingActions.clear();
        this.cursorX = 0.0;
        this.cursorY = 0.0;
        this.fade.update(false, 0.0, false);
    }

    public void onDeactivate() {
        wheelActive = false;
        this.selectedSlot = -1;
        this.ranSlot = -1;
        this.pendingActions.clear();
        this.cursorX = 0.0;
        this.cursorY = 0.0;
        this.fade.update(false, 0.0, false);
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null) {
            WheelPicker.SlotConfig pending = this.pendingActions.poll();
            if (pending != null) {
                this.executeSlotAction(pending);
            }

            if (this.mc.currentScreen != null) {
                wheelActive = false;
            } else {
                boolean keyPressed = ((Keybind)this.activationKey.get()).isPressed();
                if (keyPressed && !wheelActive) {
                    wheelActive = true;
                    this.selectedSlot = -1;
                    this.ranSlot = -1;
                    this.scrollRemainder = 0.0;
                    if (!(Boolean)this.rememberPage.get() || this.page >= this.pageCount()) {
                        this.setPage(0);
                    }

                    this.resetCursor();
                    KeyBinding.unpressAll();
                } else if (!keyPressed && wheelActive) {
                    if (this.selectedSlot >= 0 && this.selectedSlot < this.slotCount() && (this.ranSlot != this.selectedSlot || this.ranPage != this.page)) {
                        this.pendingActions.add(this.pageConfigs[this.page].slots[this.selectedSlot]);
                    }

                    wheelActive = false;
                }

                if (wheelActive) {
                    this.updateCursor();
                }
            }
        }
    }

    @EventHandler(
        priority = 100
    )
    private void onMouseScroll(MouseScrollEvent event) {
        if (wheelActive) {
            event.cancel();
            if (this.pageCount() > 1) {
                if (this.scrollRemainder != 0.0 && Math.signum(event.value) != Math.signum(this.scrollRemainder)) {
                    this.scrollRemainder = 0.0;
                }

                this.scrollRemainder = this.scrollRemainder + event.value;
                int notches = (int)this.scrollRemainder;
                if (notches != 0) {
                    this.scrollRemainder -= notches;
                    this.setPage(Math.floorMod(this.page - notches, this.pageCount()));
                }
            }
        }
    }

    private int pageCount() {
        return (Integer)this.pages.get();
    }

    private int slotCount() {
        return (Integer)this.pageConfigs[this.page].slotCount.get();
    }

    private void setPage(int newPage) {
        this.page = newPage;
        this.selectedSlot = -1;
        this.ranSlot = -1;
        this.lastModuleCacheUpdate = 0L;
    }

    private void resetCursor() {
        this.cursorX = 0.0;
        this.cursorY = 0.0;
        this.lastRawX = this.mc.mouse.getX();
        this.lastRawY = this.mc.mouse.getY();
    }

    private void updateCursor() {
        double rawX = this.mc.mouse.getX();
        double rawY = this.mc.mouse.getY();
        int screenWidth = this.mc.getWindow().getWidth();
        int screenHeight = this.mc.getWindow().getHeight();
        if (screenWidth > 0 && screenHeight > 0) {
            this.cursorX = this.cursorX + (rawX - this.lastRawX) * this.mc.getWindow().getScaledWidth() / screenWidth;
            this.cursorY = this.cursorY + (rawY - this.lastRawY) * this.mc.getWindow().getScaledHeight() / screenHeight;
        }

        this.lastRawX = rawX;
        this.lastRawY = rawY;
        double distance = Math.sqrt(this.cursorX * this.cursorX + this.cursorY * this.cursorY);
        double radius = ((Integer)this.wheelRadius.get()).intValue() * this.fitScale();
        if (distance > radius) {
            this.cursorX = this.cursorX / distance * radius;
            this.cursorY = this.cursorY / distance * radius;
        }

        this.selectedSlot = WheelPicker.Layout.slotAt(this.cursorX, this.cursorY, this.slotCount());
        if (this.selectedSlot != this.ranSlot || this.page != this.ranPage) {
            this.ranSlot = -1;
        }
    }

    private float fitScale() {
        int width = this.mc.getWindow().getScaledWidth();
        int height = this.mc.getWindow().getScaledHeight();
        int centerX = width / 2 + (Integer)this.wheelX.get();
        int centerY = height / 2 + (Integer)this.wheelY.get();
        double line = 9.0F * this.infoScale() + 6.0F;
        double above = centerY - (this.showDetails.get() ? line : 0.0);
        double below = height - centerY - (this.pageCount() > 1 ? line + 24.0 : 0.0);
        return WheelPicker.Layout.fit((Integer)this.wheelRadius.get(), Math.min(centerX, width - centerX), Math.min(above, below));
    }

    private float infoScale() {
        return Math.max(1.0F, ((Double)this.textScale.get()).floatValue() / 2.0F);
    }

    private void executeSlotAction(WheelPicker.SlotConfig slot) {
        WheelPicker.MacroAction action = (WheelPicker.MacroAction)slot.action.get();
        if (action != WheelPicker.MacroAction.NONE) {
            this.lastModuleCacheUpdate = 0L;
            switch (action) {
                case TOGGLE_MODULE:
                    String moduleNames = (String)slot.moduleName.get();
                    if (!moduleNames.isEmpty()) {
                        String[] names = moduleNames.split(",");
                        List<Module> validModules = new ArrayList<>();
                        int enabledCount = 0;

                        for (String name : names) {
                            String trimmedName = name.trim();
                            if (!trimmedName.isEmpty()) {
                                Module module = Modules.get().get(trimmedName);
                                if (module != null) {
                                    validModules.add(module);
                                    if (module.isActive()) {
                                        enabledCount++;
                                    }
                                } else {
                                    this.warning("Module not found: %s", new Object[]{trimmedName});
                                }
                            }
                        }

                        if (!validModules.isEmpty()) {
                            boolean targetState = enabledCount <= validModules.size() / 2;
                            StringBuilder result = new StringBuilder();

                            for (Module module : validModules) {
                                if (module.isActive() != targetState) {
                                    module.toggle();
                                    module.sendToggledMsg();
                                }

                                if (result.length() > 0) {
                                    result.append(", ");
                                }

                                result.append(module.name);
                            }

                            this.info(String.format("%s: %s", result.toString(), Lang.tr(targetState ? "\u00a7aENABLED" : "\u00a7cDISABLED")), new Object[0]);
                        }
                    }
                    break;
                case SEND_MESSAGE:
                    String message = (String)slot.message.get();
                    if (!message.isEmpty()) {
                        this.sendMessageWithProtection(message);
                    }
                    break;
                case RUN_COMMAND:
                    String command = (String)slot.command.get();
                    if (!command.isEmpty()) {
                        if (this.mc.player.networkHandler == null) {
                            return;
                        }

                        String restriction = ChatInteraction.get().restriction(true);
                        if (restriction != null) {
                            this.warning("%s", new Object[]{Lang.tr(restriction)});
                            return;
                        }

                        if ((Boolean)this.spamProtection.get()) {
                            command = this.applyRandomPlaceholderOnly(command);
                        }

                        this.mc.player.networkHandler.sendChatCommand(command);
                    }
            }
        }
    }

    private void sendMessageWithProtection(String message) {
        if (this.mc.player.networkHandler != null) {
            String restriction = ChatInteraction.get().restriction(false);
            if (restriction != null) {
                this.warning("%s", new Object[]{Lang.tr(restriction)});
            } else {
                if ((Boolean)this.spamProtection.get()) {
                    long currentTime = System.currentTimeMillis();
                    if (currentTime - this.lastMessageTime < ((Integer)this.messageDelay.get()).intValue()) {
                        this.warning("Message blocked by spam protection.", new Object[0]);
                        return;
                    }

                    this.lastMessageTime = currentTime;
                    message = this.applyRandomSubstitution(message);
                    String[] invisibleChars = new String[]{"\u200b", "\u200c", "\u200d"};
                    message = message + invisibleChars[ThreadLocalRandom.current().nextInt(invisibleChars.length)];
                }

                this.mc.player.networkHandler.sendChatMessage(message);
            }
        }
    }

    private String applyRandomPlaceholderOnly(String text) {
        ThreadLocalRandom random = ThreadLocalRandom.current();

        while (text.contains("[RANDOM]")) {
            String randomString = this.generateRandomString(5 + random.nextInt(4));
            text = text.replaceFirst("\\[RANDOM\\]", randomString);
        }

        return text;
    }

    private String applyRandomSubstitution(String text) {
        ThreadLocalRandom random = ThreadLocalRandom.current();

        while (text.contains("[RANDOM]")) {
            String randomString = this.generateRandomString(5 + random.nextInt(4));
            text = text.replaceFirst("\\[RANDOM\\]", randomString);
        }

        if ((Boolean)this.insertRandomBrackets.get()) {
            StringBuilder result = new StringBuilder();
            int lastEnd = 0;

            for (int bracketStart = text.indexOf(91); bracketStart != -1; bracketStart = text.indexOf(91, lastEnd)) {
                int bracketEnd = text.indexOf(93, bracketStart);
                if (bracketEnd == -1) {
                    break;
                }

                result.append(text.substring(lastEnd, bracketStart));
                String randomString = this.generateRandomString(3 + random.nextInt(3));
                result.append("[").append(randomString).append("]");
                lastEnd = bracketEnd + 1;
            }

            result.append(text.substring(lastEnd));
            text = result.toString();
        }

        return text;
    }

    private String generateRandomString(int length) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        StringBuilder sb = new StringBuilder(length);

        for (int i = 0; i < length; i++) {
            sb.append(
                "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
                    .charAt(random.nextInt("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".length()))
            );
        }

        return sb.toString();
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        this.fade.update(wheelActive, (Double)this.fadeDuration.get(), (Boolean)this.fadeAnimation.get());
        if (wheelActive || this.fade.rendering()) {
            if (wheelActive) {
                this.updateCursor();
            }

            DrawContext context = event.drawContext;
            int scaledWidth = this.mc.getWindow().getScaledWidth();
            int scaledHeight = this.mc.getWindow().getScaledHeight();
            int centerX = scaledWidth / 2 + (Integer)this.wheelX.get();
            int centerY = scaledHeight / 2 + (Integer)this.wheelY.get();
            float fit = this.fitScale();
            this.renderWheel(context, centerX, centerY, Math.round(((Integer)this.wheelRadius.get()).intValue() * fit), fit);
        }
    }

    private void renderWheel(DrawContext context, int centerX, int centerY, int radius, float fit) {
        this.updateModuleCache();
        WheelPicker.PageConfig config = this.pageConfigs[this.page];
        int slotCount = (Integer)config.slotCount.get();
        int background = this.fade.apply(((SettingColor)this.backgroundColor.get()).getPacked());
        int border = this.fade.apply(-1879048192);
        this.drawFilledCircle(context, centerX, centerY, radius, background);
        if (this.selectedSlot >= 0 && this.selectedSlot < slotCount) {
            this.drawWheelSection(context, centerX, centerY, radius, this.selectedSlot, slotCount);
        }

        if ((Boolean)this.sliceDividers.get()) {
            for (int i = 0; i < slotCount; i++) {
                double edgeAngle = Math.toRadians((i + 0.5) * 360.0 / slotCount - 90.0);
                this.drawDivider(context, centerX, centerY, edgeAngle, 21, radius - 2 - 1, border);
            }
        }

        this.drawRing(context, centerX, centerY, radius, radius - 2, border);
        this.drawRing(context, centerX, centerY, 20, 18, border);
        float labelScale = fit * WheelPicker.Layout.density(slotCount);

        for (int i = 0; i < slotCount; i++) {
            this.drawSectionLabel(context, centerX, centerY, radius, i, slotCount, config.slots[i], labelScale);
        }

        this.drawInfoLines(context, centerX, centerY, radius, config, slotCount);
        this.drawCursor(context, centerX, centerY);
    }

    private void drawInfoLines(DrawContext context, int centerX, int centerY, int radius, WheelPicker.PageConfig config, int slotCount) {
        float scale = this.infoScale();
        int color = this.fade.apply(((SettingColor)this.textColor.get()).getPacked());
        if (this.pageCount() > 1) {
            String name = (String)config.name.get();
            String label = name.isEmpty()
                ? Lang.f("Page %s/%s (scroll)", this.page + 1, this.pageCount())
                : name + " " + (this.page + 1) + "/" + this.pageCount();
            this.drawInfoLine(context, label, centerX, centerY + radius + 6, scale, color);
        }

        if ((Boolean)this.showDetails.get() && this.selectedSlot >= 0 && this.selectedSlot < slotCount) {
            String detail = this.getSlotDetail(config.slots[this.selectedSlot]);
            if (!detail.isEmpty()) {
                this.drawInfoLine(context, detail, centerX, centerY - radius - 6 - (int)(9.0F * scale), scale, color);
            }
        }
    }

    private void drawInfoLine(DrawContext context, String text, int x, int y, float scale, int packedColor) {
        int textWidth = this.mc.textRenderer.getWidth(text);
        context.getMatrices().pushMatrix();
        context.getMatrices().translate(x, y);
        context.getMatrices().scale(scale, scale);
        context.drawText(this.mc.textRenderer, text, -textWidth / 2, 0, packedColor, true);
        context.getMatrices().popMatrix();
    }

    private void drawCursor(DrawContext context, int centerX, int centerY) {
        int x = centerX + (int)Math.round(this.cursorX);
        int y = centerY + (int)Math.round(this.cursorY);
        this.drawFilledCircle(context, x, y, 4, this.fade.apply(-16777216));
        this.drawFilledCircle(context, x, y, 2, this.fade.apply(((SettingColor)this.textColor.get()).getPacked()));
    }

    private void drawFilledCircle(DrawContext context, int centerX, int centerY, int radius, int packedColor) {
        int radiusSq = radius * radius;
        int runX = -1;
        int runTop = 0;

        for (int y = -radius; y <= radius; y++) {
            int xMax = (int)Math.sqrt(radiusSq - y * y);
            if (xMax != runX) {
                if (runX >= 0) {
                    context.fill(centerX - runX, centerY + runTop, centerX + runX + 1, centerY + y, packedColor);
                }

                runX = xMax;
                runTop = y;
            }
        }

        if (runX >= 0) {
            context.fill(centerX - runX, centerY + runTop, centerX + runX + 1, centerY + radius + 1, packedColor);
        }
    }

    private void drawRing(DrawContext context, int centerX, int centerY, int outerRadius, int innerRadius, int packedColor) {
        int outerSq = outerRadius * outerRadius;
        int innerSq = innerRadius * innerRadius;
        int runOuter = 0;
        int runInner = 0;
        int runTop = 0;

        for (int y = -outerRadius; y <= outerRadius; y++) {
            int ySq = y * y;
            int xOuter = (int)Math.sqrt(outerSq - ySq);
            int xInner = ySq < innerSq ? (int)Math.sqrt(innerSq - ySq) : 0;
            if (xOuter != runOuter || xInner != runInner) {
                this.fillRingRun(context, centerX, centerY, runOuter, runInner, runTop, y, packedColor);
                runOuter = xOuter;
                runInner = xInner;
                runTop = y;
            }
        }

        this.fillRingRun(context, centerX, centerY, runOuter, runInner, runTop, outerRadius + 1, packedColor);
    }

    private void fillRingRun(DrawContext context, int centerX, int centerY, int xOuter, int xInner, int top, int bottom, int packedColor) {
        if (xOuter > 0) {
            if (xInner <= 0) {
                context.fill(centerX - xOuter, centerY + top, centerX + xOuter + 1, centerY + bottom, packedColor);
            } else {
                context.fill(centerX - xOuter, centerY + top, centerX - xInner, centerY + bottom, packedColor);
                context.fill(centerX + xInner + 1, centerY + top, centerX + xOuter + 1, centerY + bottom, packedColor);
            }
        }
    }

    private void drawWheelSection(DrawContext context, int centerX, int centerY, int radius, int sectionIndex, int slotCount) {
        double sliceAngle = (Math.PI * 2) / slotCount;
        double startAngle = sectionIndex * sliceAngle - (Math.PI / 2) - sliceAngle / 2.0;
        double endAngle = startAngle + sliceAngle;
        int packedColor = this.fade.apply(((SettingColor)this.selectedColor.get()).getPacked());
        double startNx = -Math.sin(startAngle);
        double startNy = Math.cos(startAngle);
        double endNx = Math.sin(endAngle);
        double endNy = -Math.cos(endAngle);
        int radiusSq = radius * radius;
        int innerSq = 400;

        for (int y = -radius; y <= radius; y++) {
            int ySq = y * y;
            int xMax = (int)Math.sqrt(radiusSq - ySq);
            if (xMax > 0) {
                double lo = -xMax;
                double hi = xMax;
                if (startNx > 1.0E-9) {
                    lo = Math.max(lo, -startNy * y / startNx);
                } else if (startNx < -1.0E-9) {
                    hi = Math.min(hi, -startNy * y / startNx);
                } else if (startNy * y < 0.0) {
                    continue;
                }

                if (endNx > 1.0E-9) {
                    lo = Math.max(lo, -endNy * y / endNx);
                } else if (endNx < -1.0E-9) {
                    hi = Math.min(hi, -endNy * y / endNx);
                } else if (endNy * y < 0.0) {
                    continue;
                }

                int xa = Math.max(-xMax, (int)Math.ceil(lo - 1.0E-9));
                int xb = Math.min(xMax, (int)Math.floor(hi + 1.0E-9));
                if (xa <= xb) {
                    int xInner = ySq < innerSq ? (int)Math.sqrt(innerSq - ySq) : 0;
                    if (xInner > 0 && xa <= xInner && xb >= -xInner) {
                        if (xa <= -xInner - 1) {
                            context.fill(centerX + xa, centerY + y, centerX - xInner, centerY + y + 1, packedColor);
                        }

                        if (xb >= xInner + 1) {
                            context.fill(centerX + xInner + 1, centerY + y, centerX + xb + 1, centerY + y + 1, packedColor);
                        }
                    } else {
                        context.fill(centerX + xa, centerY + y, centerX + xb + 1, centerY + y + 1, packedColor);
                    }
                }
            }
        }
    }

    private void drawDivider(DrawContext context, int centerX, int centerY, double angle, int from, int to, int packedColor) {
        if (to > from) {
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            boolean steep = Math.abs(dy) > Math.abs(dx);
            double major = steep ? dy : dx;
            double slope = (steep ? dx : dy) / major;
            int start = (int)Math.round(major * from);
            int end = (int)Math.round(major * to);
            int step = end >= start ? 1 : -1;
            int runStart = start;
            int runMinor = (int)Math.round(start * slope);
            int a = start + step;

            while (true) {
                boolean done = a == end + step;
                int minor = done ? runMinor : (int)Math.round(a * slope);
                if (done || minor != runMinor) {
                    int lo = Math.min(runStart, a - step);
                    int hi = Math.max(runStart, a - step);
                    if (steep) {
                        context.fill(centerX + runMinor, centerY + lo, centerX + runMinor + 1, centerY + hi + 1, packedColor);
                    } else {
                        context.fill(centerX + lo, centerY + runMinor, centerX + hi + 1, centerY + runMinor + 1, packedColor);
                    }

                    if (done) {
                        return;
                    }

                    runStart = a;
                    runMinor = minor;
                }

                a += step;
            }
        }
    }

    private void updateModuleCache() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - this.lastModuleCacheUpdate >= 100L) {
            this.lastModuleCacheUpdate = currentTime;
            WheelPicker.PageConfig config = this.pageConfigs[this.page];
            int slotCount = (Integer)config.slotCount.get();

            for (int i = 0; i < slotCount; i++) {
                config.slots[i].refreshCache();
            }
        }
    }

    private void drawSectionLabel(
        DrawContext context, int centerX, int centerY, int radius, int sectionIndex, int slotCount, WheelPicker.SlotConfig slot, float scale
    ) {
        double midAngle = Math.toRadians(sectionIndex * 360.0 / slotCount - 90.0);
        int labelRadius = radius * 2 / 3;
        int labelX = centerX + (int)(Math.cos(midAngle) * labelRadius);
        int labelY = centerY + (int)(Math.sin(midAngle) * labelRadius);
        boolean isModuleActive = slot.majorityActive;
        ItemStack icon = slot.iconStack;
        String label = this.showText.get() ? this.getSlotLabel(slot) : "";
        boolean hasIcon = (Boolean)this.showIcons.get() && icon != null;
        boolean hasText = !label.isEmpty();
        if (hasIcon || hasText) {
            float iconScaleValue = ((Double)this.iconScale.get()).floatValue() * scale;
            float textScaleValue = ((Double)this.textScale.get()).floatValue() * scale;
            int spacing = 2;
            if (slotCount > 8) {
                int rim = radius - 2;
                double iconLineY = labelY - centerY - (hasText ? (9.0F * textScaleValue + spacing) / 2.0F : 0.0F);
                if (hasIcon) {
                    iconScaleValue = WheelPicker.Layout.shrinkToRoom(
                        iconScaleValue, 16, WheelPicker.Layout.lineRoom(labelX - centerX, iconLineY, sectionIndex, slotCount, 20.0, rim)
                    );
                }

                double textLineY = labelY - centerY + (hasIcon ? (16.0F * iconScaleValue + spacing) / 2.0F : 0.0F);
                if (hasText) {
                    textScaleValue = WheelPicker.Layout.shrinkToRoom(
                        textScaleValue,
                        this.mc.textRenderer.getWidth(label),
                        WheelPicker.Layout.lineRoom(labelX - centerX, textLineY, sectionIndex, slotCount, 20.0, rim)
                    );
                }
            }

            int iconSize = (int)(16.0F * iconScaleValue);
            int textHeight = (int)(9.0F * textScaleValue);
            int totalHeight = 0;
            if (hasIcon) {
                totalHeight += iconSize;
            }

            if (hasIcon && hasText) {
                totalHeight += spacing;
            }

            if (hasText) {
                totalHeight += textHeight;
            }

            int currentY = labelY - totalHeight / 2;
            if (hasIcon) {
                context.getMatrices().pushMatrix();
                context.getMatrices().translate(labelX, currentY);
                context.getMatrices().scale(iconScaleValue, iconScaleValue);
                context.drawItem(icon, -8, 0);
                context.getMatrices().popMatrix();
                currentY += iconSize + spacing;
            }

            if (hasText) {
                Color textColor = isModuleActive ? (Color)this.moduleActiveColor.get() : (Color)this.textColor.get();
                int textWidth = this.mc.textRenderer.getWidth(label);
                context.getMatrices().pushMatrix();
                context.getMatrices().translate(labelX, currentY);
                context.getMatrices().scale(textScaleValue, textScaleValue);
                context.drawText(this.mc.textRenderer, label, -textWidth / 2, 0, this.fade.apply(textColor.getPacked()), false);
                context.getMatrices().popMatrix();
            }
        }
    }

    private String getSlotLabel(WheelPicker.SlotConfig slot) {
        WheelPicker.MacroAction action = (WheelPicker.MacroAction)slot.action.get();
        if (action == WheelPicker.MacroAction.NONE) {
            return "";
        } else {
            String custom = (String)slot.customText.get();
            if (!custom.isEmpty()) {
                return custom;
            } else {
                switch (action) {
                    case TOGGLE_MODULE:
                        String moduleStr = (String)slot.moduleName.get();
                        if (moduleStr.isEmpty()) {
                            return "";
                        } else {
                            if (!slot.modules.isEmpty()) {
                                int total = slot.modules.size();
                                int active = slot.activeCount;
                                String state = total > 1 ? " (" + active + "/" + total + ")" : (slot.majorityActive ? " \u2713" : "");
                                String displayName;
                                if (total > 1) {
                                    displayName = Lang.f("%s modules", total);
                                } else {
                                    String firstModule = slot.modules.get(0).name;
                                    displayName = firstModule.length() > 8 ? firstModule.substring(0, 8) : firstModule;
                                }

                                return displayName + state;
                            }

                            return moduleStr.length() > 10 ? moduleStr.substring(0, 8) + ".." : moduleStr;
                        }
                    case SEND_MESSAGE:
                        String msg = (String)slot.message.get();
                        return msg.isEmpty() ? "" : (msg.length() > 10 ? msg.substring(0, 8) + ".." : msg);
                    case RUN_COMMAND:
                        String cmd = (String)slot.command.get();
                        return cmd.isEmpty() ? "" : "/" + (cmd.length() > 9 ? cmd.substring(0, 7) + ".." : cmd);
                    default:
                        return "";
                }
            }
        }
    }

    private String getSlotDetail(WheelPicker.SlotConfig slot) {
        WheelPicker.MacroAction action = (WheelPicker.MacroAction)slot.action.get();
        String detail;
        switch (action) {
            case TOGGLE_MODULE:
                detail = (String)slot.moduleName.get();
                break;
            case SEND_MESSAGE:
                detail = (String)slot.message.get();
                break;
            case RUN_COMMAND:
                detail = ((String)slot.command.get()).isEmpty() ? "" : "/" + (String)slot.command.get();
                break;
            default:
                return "";
        }

        if (detail.isEmpty()) {
            return "";
        } else {
            if (detail.length() > 48) {
                detail = detail.substring(0, 46) + "..";
            }

            return Lang.tr(action.toString()) + ": " + detail;
        }
    }

    static final class Layout {
        private static final double SCREEN_MARGIN = 2.0;
        private static final double MIN_RADIUS = 40.0;
        private static final double LABEL_PADDING = 6.0;
        private static final float MIN_LABEL_SCALE = 0.5F;

        private Layout() {
        }

        static int slotAt(double x, double y, int slots) {
            if (Math.sqrt(x * x + y * y) < 20.0) {
                return -1;
            } else {
                double slice = 360.0 / slots;
                double degrees = Math.toDegrees(Math.atan2(y, x));
                if (degrees < 0.0) {
                    degrees += 360.0;
                }

                degrees = (degrees + 90.0) % 360.0;
                return (int)((degrees + slice / 2.0) / slice) % slots;
            }
        }

        static float density(int slots) {
            return slots <= 8 ? 1.0F : (float)(Math.sin(Math.PI / slots) / Math.sin(Math.PI / 8));
        }

        static double lineRoom(double x, double y, int slot, int slots, double innerRadius, double outerRadius) {
            if (Math.abs(y) >= outerRadius) {
                return 0.0;
            } else {
                double reach = Math.sqrt(outerRadius * outerRadius - y * y);
                double left = -reach;
                double right = reach;
                if (Math.abs(y) < innerRadius) {
                    double hub = Math.sqrt(innerRadius * innerRadius - y * y);
                    if (x >= 0.0) {
                        left = Math.max(left, hub);
                    } else {
                        right = Math.min(reach, -hub);
                    }
                }

                double mid = slot * 2 * Math.PI / slots - (Math.PI / 2);
                double half = Math.PI / slots;
                double off = Math.atan2(y, x) - mid;
                if (Math.abs(Math.atan2(Math.sin(off), Math.cos(off))) > half + 1.0E-9) {
                    return 0.0;
                } else {
                    for (int side = -1; side <= 1; side += 2) {
                        double edge = mid + side * half;
                        double sin = Math.sin(edge);
                        if (!(Math.abs(sin) < 1.0E-9) && !(y / sin <= 0.0)) {
                            double edgeX = y / sin * Math.cos(edge);
                            if (edgeX < x) {
                                left = Math.max(left, edgeX);
                            } else {
                                right = Math.min(right, edgeX);
                            }
                        }
                    }

                    return Math.max(0.0, 2.0 * Math.min(x - left, right - x));
                }
            }
        }

        static float shrinkToRoom(float scale, int width, double room) {
            return width <= 0 ? scale : Math.min(scale, Math.max(0.5F, (float)((room - 6.0) / width)));
        }

        static float fit(int radius, double roomX, double roomY) {
            double room = Math.min(roomX, roomY) - 2.0;
            return (float)Math.max(Math.min(1.0, 40.0 / radius), Math.min(1.0, room / radius));
        }
    }

    static final class LegacySlots {
        private static final String GROUP = "Slot Actions";
        private static final String[] KEYS = new String[]{"top", "topright", "right", "bottomright", "bottom", "bottomleft", "left", "topleft"};

        private LegacySlots() {
        }

        static void migrate(NbtCompound moduleTag) {
            if (moduleTag.get("settings") instanceof NbtCompound settingsTag) {
                NbtCompound var9 = null;

                for (NbtElement tag : settingsTag.getListOrEmpty("groups")) {
                    if (tag instanceof NbtCompound group) {
                        String name = group.getString("name", "");
                        if (name.equals("Page 1")) {
                            return;
                        }

                        if (name.equals("Slot Actions")) {
                            var9 = group;
                        }
                    }
                }

                if (var9 != null) {
                    var9.putString("name", "Page 1");

                    for (NbtElement tagx : var9.getListOrEmpty("settings")) {
                        if (tagx instanceof NbtCompound setting) {
                            String namex = setting.getString("name", "");
                            int dash = namex.indexOf(45);
                            if (dash >= 0) {
                                for (int i = 0; i < KEYS.length; i++) {
                                    if (namex.substring(0, dash).equals(KEYS[i])) {
                                        setting.putString("name", "slot-" + (i + 1) + namex.substring(dash));
                                        break;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    public static enum MacroAction {
        NONE("None"),
        TOGGLE_MODULE("Toggle Module"),
        SEND_MESSAGE("Send Message"),
        RUN_COMMAND("Run Command");

        private final String name;

        private MacroAction(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    private class PageConfig {
        public final Setting<String> name;
        public final Setting<Integer> slotCount;
        public final WheelPicker.SlotConfig[] slots = new WheelPicker.SlotConfig[12];

        public PageConfig(int page) {
            SettingGroup group = WheelPicker.this.sgPages[page];
            this.name = group.add(
                ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                    .name("page-name"))
                                .description("Name shown with the page number under the wheel (leave empty for none)."))
                            .defaultValue(""))
                        .visible(() -> page < (Integer)WheelPicker.this.pages.get() && (Integer)WheelPicker.this.pages.get() > 1))
                    .build()
            );
            this.slotCount = group.add(
                ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                    .name("slots"))
                                .description("How many slots this page has. Slot 1 is at the top, the others follow clockwise."))
                            .defaultValue(8))
                        .min(2)
                        .max(12)
                        .sliderRange(2, 12)
                        .visible(() -> page < (Integer)WheelPicker.this.pages.get()))
                    .build()
            );

            for (int i = 0; i < 12; i++) {
                int index = i;
                this.slots[i] = WheelPicker.this.new SlotConfig(
                    group, index, () -> page < (Integer)WheelPicker.this.pages.get() && index < (Integer)this.slotCount.get()
                );
            }
        }
    }

    private class SlotConfig {
        public final Setting<WheelPicker.MacroAction> action;
        public final Setting<String> moduleName;
        public final Setting<String> message;
        public final Setting<String> command;
        public final Setting<String> customText;
        public final Setting<Item> icon;
        public final List<Module> modules = new ArrayList<>();
        public int activeCount;
        public boolean majorityActive;
        public ItemStack iconStack;

        public SlotConfig(SettingGroup group, int index, IVisible shown) {
            String key = "slot-" + (index + 1);
            this.action = group.add(
                ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                                    .name(key + "-action"))
                                .description("What this slot does."))
                            .defaultValue(WheelPicker.MacroAction.NONE))
                        .visible(shown))
                    .build()
            );
            this.icon = group.add(
                ((meteordevelopment.meteorclient.settings.ItemSetting.Builder)((meteordevelopment.meteorclient.settings.ItemSetting.Builder)((meteordevelopment.meteorclient.settings.ItemSetting.Builder)((meteordevelopment.meteorclient.settings.ItemSetting.Builder)new meteordevelopment.meteorclient.settings.ItemSetting.Builder()
                                    .name(key + "-icon"))
                                .description("Item shown as the icon of this slot."))
                            .defaultValue(Items.AIR))
                        .visible(() -> shown.isVisible() && this.action.get() != WheelPicker.MacroAction.NONE))
                    .build()
            );
            this.customText = group.add(
                ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                    .name(key + "-custom-text"))
                                .description("Custom display text for this slot (leave empty for auto)."))
                            .defaultValue(""))
                        .visible(() -> shown.isVisible() && this.action.get() != WheelPicker.MacroAction.NONE))
                    .build()
            );
            this.moduleName = group.add(
                ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                    .name(key + "-module"))
                                .description("Module name(s) to toggle (comma-separated for multiple, toggles based on majority state)."))
                            .defaultValue(""))
                        .visible(() -> shown.isVisible() && this.action.get() == WheelPicker.MacroAction.TOGGLE_MODULE))
                    .build()
            );
            this.message = group.add(
                ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                    .name(key + "-message"))
                                .description("Message to send (use [] or [RANDOM] for random text)."))
                            .defaultValue(""))
                        .visible(() -> shown.isVisible() && this.action.get() == WheelPicker.MacroAction.SEND_MESSAGE))
                    .build()
            );
            this.command = group.add(
                ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                                    .name(key + "-command"))
                                .description("Command to run (without /)."))
                            .defaultValue(""))
                        .visible(() -> shown.isVisible() && this.action.get() == WheelPicker.MacroAction.RUN_COMMAND))
                    .build()
            );
        }

        public void refreshCache() {
            Item iconItem = (Item)this.icon.get();
            this.iconStack = iconItem == Items.AIR ? null : new ItemStack(iconItem);
            this.modules.clear();
            this.activeCount = 0;
            if (this.action.get() == WheelPicker.MacroAction.TOGGLE_MODULE) {
                for (String name : ((String)this.moduleName.get()).split(",")) {
                    String trimmedName = name.trim();
                    if (!trimmedName.isEmpty()) {
                        Module module = Modules.get().get(trimmedName);
                        if (module != null) {
                            this.modules.add(module);
                            if (module.isActive()) {
                                this.activeCount++;
                            }
                        }
                    }
                }
            }

            this.majorityActive = !this.modules.isEmpty() && this.activeCount > this.modules.size() / 2;
        }
    }
}
