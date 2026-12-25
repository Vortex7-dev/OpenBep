package bep.hax.modules.livemessage.gui;

import bep.hax.modules.livemessage.LiveMessage;
import bep.hax.modules.livemessage.irc.IrcWindow;
import bep.hax.modules.livemessage.util.LiveProfileCache;
import bep.hax.modules.livemessage.util.LivemessageUtil;
import bep.hax.util.FadeAnimator;
import bep.hax.util.Lang;
import bep.hax.util.WordFilter;
import com.google.gson.Gson;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.text.Text;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.Element;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.toast.SystemToast.Type;

public class LivemessageGui extends Screen {
    public static List<UUID> chats = new CopyOnWriteArrayList<>();
    public static List<UUID> recentChats = new CopyOnWriteArrayList<>();
    public static Map<UUID, Integer> unreadMessages = new ConcurrentHashMap<>();
    public static List<LiveWindow> liveWindows = new CopyOnWriteArrayList<>();
    private static LiveWindow lastActiveChatWindow = null;
    public static double scl = 1.0;
    public static int screenHeight = 600;
    public static int screenWidth = 800;
    private LiveWindow activeWindow = null;
    public static float currentFadeAlpha = 1.0F;
    private final FadeAnimator fade = new FadeAnimator();
    private boolean closing = false;

    public LivemessageGui() {
        super(Text.literal("Livemessage"));
        if (this.client != null) {
            this.setScl();
        }
    }

    public static void loadBuddies() {
        chats.clear();
        File folder = LivemessageUtil.MESSAGES_FOLDER.toFile();
        File[] listOfFiles = folder.listFiles();
        if (listOfFiles != null) {
            for (File file : listOfFiles) {
                if (file.isFile() && file.getName().length() == 42 && file.getName().endsWith(".jsonl")) {
                    try {
                        chats.add(UUID.fromString(file.getName().substring(0, 36)));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }

        Collections.sort(chats);
    }

    public void setScl() {
        double guiScale = (Double)LiveMessage.INSTANCE.guiScale.get();
        scl = 1.0 / guiScale;
        screenHeight = (int)(this.client.getWindow().getScaledHeight() / guiScale);
        screenWidth = (int)(this.client.getWindow().getScaledWidth() / guiScale);
    }

    protected void init() {
        this.setScl();
        loadBuddies();
        if (liveWindows.isEmpty()) {
            liveWindows.add(new ManeWindow());
        }

        this.restoreLastActiveChatWindow();
    }

    public void removed() {
        this.activeWindow = null;
        this.saveLastActiveChatWindow();

        for (LiveWindow window : liveWindows) {
            if (window instanceof ChatWindow chatWindow) {
                if (chatWindow.inputField != null) {
                    chatWindow.inputField.setFocused(false);
                }
            } else if (window instanceof ManeWindow) {
                if (ManeWindow.searchField != null) {
                    ManeWindow.searchField.setFocused(false);
                }
            } else if (window instanceof IrcWindow ircWindow && ircWindow.inputField != null) {
                ircWindow.inputField.setFocused(false);
            }
        }

        super.removed();
    }

    private void saveLastActiveChatWindow() {
        if (!liveWindows.isEmpty()) {
            LiveWindow topWindow = liveWindows.get(liveWindows.size() - 1);
            if (topWindow instanceof ChatWindow || topWindow instanceof IrcWindow) {
                lastActiveChatWindow = topWindow;
            }
        }
    }

    private void restoreLastActiveChatWindow() {
        if (lastActiveChatWindow != null && liveWindows.contains(lastActiveChatWindow)) {
            liveWindows.get(liveWindows.size() - 1).deactivateWindow();
            liveWindows.remove(lastActiveChatWindow);
            liveWindows.add(lastActiveChatWindow);
            lastActiveChatWindow.activateWindow();
            if (lastActiveChatWindow instanceof ChatWindow chatWindow) {
                if (chatWindow.inputField != null) {
                    chatWindow.inputField.setFocused(true);
                }
            } else if (lastActiveChatWindow instanceof IrcWindow ircWindow && ircWindow.inputField != null) {
                ircWindow.inputField.setFocused(true);
            }
        }
    }

    public static void openChatWindow(UUID uuid) {
        if (uuid != null) {
            liveWindows.get(liveWindows.size() - 1).deactivateWindow();

            for (LiveWindow liveWindow : liveWindows) {
                if (liveWindow instanceof ChatWindow chatWindow && chatWindow.liveProfile.uuid.equals(uuid)) {
                    chatWindow.activateWindow();
                    liveWindows.removeIf(it -> it == chatWindow);
                    liveWindows.add(chatWindow);
                    return;
                }
            }

            addChatWindow(new ChatWindow(uuid));
        }
    }

    private static void addChatWindow(ChatWindow chatWindow) {
        if (chatWindow.valid) {
            liveWindows.add(chatWindow);
        } else {
            liveWindows.get(liveWindows.size() - 1).activateWindow();
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        liveWindows.get(liveWindows.size() - 1).mouseWheel((int)verticalAmount);
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (this.activeWindow != null) {
            int virtualX = (int)(mouseX / (Double)LiveMessage.INSTANCE.guiScale.get());
            int virtualY = (int)(mouseY / (Double)LiveMessage.INSTANCE.guiScale.get());
            this.activeWindow.handleMouseDrag(virtualX, virtualY);
        }

        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    public void mouseMoved(double mouseX, double mouseY) {
        if (!liveWindows.isEmpty()) {
            int virtualX = (int)(mouseX / (Double)LiveMessage.INSTANCE.guiScale.get());
            int virtualY = (int)(mouseY / (Double)LiveMessage.INSTANCE.guiScale.get());
            liveWindows.get(liveWindows.size() - 1).mouseMove(virtualX, virtualY);
        }

        super.mouseMoved(mouseX, mouseY);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!liveWindows.isEmpty()) {
            double guiScale = (Double)LiveMessage.INSTANCE.guiScale.get();
            int virtualX = (int)(mouseX / guiScale);
            int virtualY = (int)(mouseY / guiScale);
            LiveWindow clickedWindow = null;

            for (int i = liveWindows.size() - 1; i >= 0; i--) {
                LiveWindow liveWindow = liveWindows.get(i);
                if (liveWindow.mouseInWindow(virtualX, virtualY)) {
                    clickedWindow = liveWindow;
                    if (i != liveWindows.size() - 1) {
                        liveWindows.get(liveWindows.size() - 1).deactivateWindow();
                        liveWindow.activateWindow();
                        liveWindows.remove(i);
                        liveWindows.add(liveWindow);
                    }
                    break;
                }
            }

            if (clickedWindow != null) {
                this.activeWindow = clickedWindow;
                this.activeWindow.mouseClicked(virtualX, virtualY, button);
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.activeWindow != null) {
            int virtualX = (int)(mouseX / (Double)LiveMessage.INSTANCE.guiScale.get());
            int virtualY = (int)(mouseY / (Double)LiveMessage.INSTANCE.guiScale.get());
            this.activeWindow.mouseReleased(virtualX, virtualY, button);
            this.activeWindow = null;
        }

        return super.mouseReleased(mouseX, mouseY, button);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!liveWindows.isEmpty()) {
            LiveWindow activeWindow = liveWindows.get(liveWindows.size() - 1);
            activeWindow.handleKeyInput(keyCode, modifiers);
            activeWindow.keyTyped('\u0000', keyCode);
        }

        if (this.isAnyTextFieldFocused()) {
            return keyCode == 256 ? super.keyPressed(keyCode, scanCode, modifiers) : true;
        } else {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    public boolean charTyped(char chr, int modifiers) {
        if (!liveWindows.isEmpty()) {
            LiveWindow activeWindow = liveWindows.get(liveWindows.size() - 1);
            activeWindow.handleCharInput(chr);
            activeWindow.keyTyped(chr, 0);
        }

        return this.isAnyTextFieldFocused() ? true : super.charTyped(chr, modifiers);
    }

    public static boolean newMessage(String username, String message, boolean sentByMe) {
        LiveProfileCache.LiveProfile profile = LiveProfileCache.getLiveprofileFromName(username);
        if (profile == null) {
            return false;
        } else {
            UUID uuid = profile.uuid;
            boolean doHide = false;
            if (uuid != null) {
                try {
                    Gson gson = new Gson();
                    FileWriter fw = new FileWriter(LivemessageUtil.MESSAGES_FOLDER.resolve(uuid.toString() + ".jsonl").toFile(), true);
                    BufferedWriter bw = new BufferedWriter(fw);
                    bw.write(
                        gson.toJson(new ChatWindow.ChatMessage(message, sentByMe, System.currentTimeMillis(), MinecraftClient.getInstance().player.getUuid()))
                    );
                    bw.newLine();
                    bw.close();
                } catch (Exception writeError) {
                    LiveMessage.LOG.error("Failed to write message to history file for UUID: {}", uuid, writeError);
                }

                if (!chats.contains(uuid)) {
                    chats.add(uuid);
                    Collections.sort(chats);
                }

                recentChats.remove(uuid);
                recentChats.add(0, uuid);
                if (recentChats.size() > 10) {
                    recentChats.remove(recentChats.size() - 1);
                }

                if (!WordFilter.drops(WordFilter.Surface.DIRECT_MESSAGES, message)) {
                    if (!sentByMe) {
                        unreadMessages.put(uuid, unreadMessages.getOrDefault(uuid, 0) + 1);
                        if ((Boolean)LiveMessage.INSTANCE.toastsEnabled.get()) {
                            MinecraftClient mc = MinecraftClient.getInstance();
                            ToastManager toastManager = mc.getToastManager();
                            toastManager.add(
                                new SystemToast(
                                    Type.NARRATOR_TOGGLE,
                                    Text.literal(Lang.f("DM from %s", username)),
                                    Text.literal(WordFilter.apply(WordFilter.Surface.DIRECT_MESSAGES, message))
                                )
                            );
                        }

                        if ((Boolean)LiveMessage.INSTANCE.soundsEnabled.get()) {
                            MinecraftClient.getInstance().player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0F, 1.0F);
                        }
                    } else if ((Boolean)LiveMessage.INSTANCE.readOnReply.get()) {
                        unreadMessages.put(uuid, 0);
                    }
                }

                if ((Boolean)LiveMessage.INSTANCE.hideMessages.get()) {
                    doHide = true;
                }
            }

            for (LiveWindow liveWindow : liveWindows) {
                if (liveWindow instanceof ChatWindow chatWindow && username.equals(chatWindow.liveProfile.username)) {
                    chatWindow.chatHistory.add(new ChatWindow.ChatMessage(message, sentByMe, System.currentTimeMillis()));
                    int excess = chatWindow.chatHistory.size() - 500;
                    if (excess > 0) {
                        chatWindow.chatHistory.subList(0, excess).clear();
                        chatWindow.chatScrollPosition = Math.clamp((long)(chatWindow.chatScrollPosition - excess), 0, chatWindow.chatHistory.size() - 1);
                    }
                    break;
                }
            }

            return doHide;
        }
    }

    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        if (LiveMessage.INSTANCE != null && (Boolean)LiveMessage.INSTANCE.enableBlur.get()) {
            super.renderBackground(context, mouseX, mouseY, delta);
        }
    }

    public void close() {
        boolean fadeEnabled = LiveMessage.INSTANCE != null && (Boolean)LiveMessage.INSTANCE.fadeAnimation.get();
        if (fadeEnabled && !this.closing && currentFadeAlpha > 0.001F) {
            this.closing = true;
        } else {
            super.close();
        }
    }

    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        boolean fadeEnabled = LiveMessage.INSTANCE != null && (Boolean)LiveMessage.INSTANCE.fadeAnimation.get();
        double fadeDur = LiveMessage.INSTANCE != null ? (Double)LiveMessage.INSTANCE.fadeDuration.get() : 0.2;
        this.fade.update(!this.closing, fadeDur, fadeEnabled);
        currentFadeAlpha = fadeEnabled ? this.fade.alpha() : 1.0F;
        if (!this.closing || fadeEnabled && !(this.fade.alpha() <= 0.001F)) {
            float reverseGuiScale = (float)(1.0 / scl);
            if (LiveMessage.INSTANCE != null && (Boolean)LiveMessage.INSTANCE.enableBlur.get()) {
                boolean shouldDrawBlur = false;
                int blurAlpha = 0;

                for (LiveWindow liveWindow : liveWindows) {
                    if (liveWindow instanceof ChatWindow chatWindow) {
                        if (chatWindow.shouldDrawBlur()) {
                            shouldDrawBlur = true;
                            blurAlpha = chatWindow.getBlurAlpha();
                            break;
                        }
                    } else if (liveWindow instanceof ManeWindow maneWindow && maneWindow.shouldDrawBlur()) {
                        shouldDrawBlur = true;
                        blurAlpha = maneWindow.getBlurAlpha();
                        break;
                    }
                }

                if (shouldDrawBlur) {
                    context.fill(0, 0, this.width, this.height, GuiUtil.fade(GuiUtil.getRGBA(0, 0, 0, blurAlpha)));
                }
            }

            context.getMatrices().scale(reverseGuiScale, reverseGuiScale, 1.0F);

            for (LiveWindow liveWindowx : liveWindows) {
                liveWindowx.preDrawWindow(context);
                liveWindowx.drawTextFields(context);
            }

            context.getMatrices().scale((float)scl, (float)scl, 1.0F);
        } else {
            this.closing = false;
            currentFadeAlpha = 1.0F;
            super.close();
        }
    }

    public boolean shouldPause() {
        return false;
    }

    public Element getFocused() {
        TextFieldWidget focused = this.getFocusedTextField();
        return (Element)(focused != null ? focused : super.getFocused());
    }

    private TextFieldWidget getFocusedTextField() {
        for (LiveWindow window : liveWindows) {
            if (window instanceof ChatWindow chatWindow) {
                if (chatWindow.inputField != null && chatWindow.inputField.isFocused()) {
                    return chatWindow.inputField;
                }
            } else if (window instanceof ManeWindow) {
                if (ManeWindow.searchField != null && ManeWindow.searchField.isFocused()) {
                    return ManeWindow.searchField;
                }
            } else if (window instanceof IrcWindow ircWindow && ircWindow.inputField != null && ircWindow.inputField.isFocused()) {
                return ircWindow.inputField;
            }
        }

        return null;
    }

    public boolean isAnyTextFieldFocused() {
        return this.getFocusedTextField() != null;
    }
}
