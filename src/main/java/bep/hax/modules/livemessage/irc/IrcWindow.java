package bep.hax.modules.livemessage.irc;

import bep.hax.modules.livemessage.LiveMessage;
import bep.hax.modules.livemessage.gui.GuiUtil;
import bep.hax.modules.livemessage.gui.LiveWindow;
import bep.hax.modules.livemessage.gui.LivemessageGui;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

public class IrcWindow extends LiveWindow {
    private static IrcWindow instance;
    private final IrcClient ircClient;
    private final List<IrcMessage> messages = new CopyOnWriteArrayList<>();
    private final List<IrcUser> sortedUsers = new CopyOnWriteArrayList<>();
    private boolean initialJoinComplete = false;
    private int historyMessageCount = 0;
    private boolean connectionLost = false;
    private static final int MAX_HISTORY_MESSAGES = 20;
    public EditBox inputField;
    private static final int USER_LIST_WIDTH = 120;
    private final int chatBoxY = titlebarHeight + 16;
    private final int chatBoxX = 5;
    private final int footer = 20;
    private int chatScrollPosition = 0;
    private int lastChatMaxLines = -1;
    private int userScrollPosition = 0;
    private boolean chatScrollDragging = false;
    private boolean userScrollDragging = false;
    private int scrollBarWidth = 8;
    private IrcUser selectedUser = null;
    private boolean showModMenu = false;
    private int modMenuX;
    private int modMenuY;
    private String statusMessage = "Disconnected";
    private int statusColor = -43691;

    public IrcWindow() {
        instance = this;
        this.title = "IRC";
        this.w = 550;
        this.h = 350;
        this.minw = 400;
        this.minh = 250;
        this.closeButton = true;
        this.ircClient = new IrcClient();
        this.setupIrcCallbacks();
        this.inputField = new EditBox(this.mc.font, 9, this.h - 16, this.w - 18 - 120, 12, Component.literal(""));
        this.inputField.setMaxLength(450);
        this.inputField.setBordered(false);
        this.inputField.setFocused(true);
        this.inputField.setValue("");
        this.inputField.setTextColor(-1);
        this.inputField.setTextColorUneditable(-8355712);
        this.initButtons();
    }

    public static IrcWindow getInstance() {
        return instance;
    }

    public static IrcWindow getOrCreate() {
        boolean isNew = instance == null || !LivemessageGui.liveWindows.contains(instance);
        if (isNew) {
            instance = new IrcWindow();
        }

        return instance;
    }

    private void setupIrcCallbacks() {
        this.ircClient.setOnMessage(msg -> {
            LiveMessage.LOG.debug("IrcWindow received message: {} (total: {})", msg.getContent(), this.messages.size() + 1);
            if (!msg.isJoinLeaveMessage() || IrcConfig.showJoinLeaveMessages()) {
                if (!this.initialJoinComplete) {
                    this.historyMessageCount++;
                    if (this.historyMessageCount > 20 && !this.messages.isEmpty()) {
                        this.messages.remove(0);
                    }
                }

                boolean wasAtBottom = this.chatScrollPosition >= this.getMaxChatScroll();
                this.appendMessage(msg);
                if (wasAtBottom || msg.isSentByMe()) {
                    this.scrollChatToBottom();
                }

                if ((msg.getType() == IrcMessage.Type.CHAT || msg.getType() == IrcMessage.Type.ACTION) && !msg.isSentByMe() && this.initialJoinComplete) {
                    String myNick = this.ircClient.getNickname();
                    if (myNick != null && msg.getContent().toLowerCase().contains(myNick.toLowerCase())) {
                        this.handleMentionNotification(msg);
                    }
                }

                LiveMessage.LOG.debug("IrcWindow scroll: pos={}, size={}, auto={}", new Object[]{this.chatScrollPosition, this.messages.size(), wasAtBottom});
            }
        });
        this.ircClient.setOnUserListUpdate(userList -> {
            this.sortedUsers.clear();
            this.sortedUsers.addAll(userList.getSortedUsers());
            if (!this.initialJoinComplete) {
                this.initialJoinComplete = true;
            }

            this.updateTitle();
        });
        this.ircClient.setOnConnectionChange(connected -> {
            if (!connected) {
                this.connectionLost = true;
            } else if (this.connectionLost) {
                this.connectionLost = false;
                this.initialJoinComplete = false;
                this.historyMessageCount = 0;
                this.messages.clear();
                this.sortedUsers.clear();
                this.chatScrollPosition = 0;
                this.userScrollPosition = 0;
            }

            if (connected) {
                this.statusMessage = "Connecting...";
                this.statusColor = -171;
            } else {
                this.statusMessage = "Disconnected";
                this.statusColor = -43691;
            }

            if (this.ircClient.isAuthenticated()) {
                this.statusMessage = "Connected";
                this.statusColor = -11141291;
            }

            this.updateTitle();
        });
        this.ircClient.setOnError(error -> {
            this.appendMessage(IrcMessage.errorMessage(error));
            this.statusMessage = "Error";
            this.statusColor = -43691;
        });
        this.ircClient.setOnClearChat(() -> {
            this.messages.clear();
            this.chatScrollPosition = 0;
            this.appendMessage(IrcMessage.systemMessage(Lang.tr("Chat was cleared by a moderator")));
        });
    }

    private void appendMessage(IrcMessage msg) {
        this.messages.add(msg);

        while (this.messages.size() > 500) {
            this.messages.remove(0);
            if (this.chatScrollPosition > 0) {
                this.chatScrollPosition--;
            }
        }
    }

    private void handleMentionNotification(IrcMessage msg) {
        if (IrcConfig.hasToastNotifications()) {
            Minecraft mc = Minecraft.getInstance();
            ToastManager toastManager = mc.gui.toastManager();
            String senderName = msg.getSender() != null ? msg.getSender().getNickname() : "IRC";
            toastManager.addToast(
                new SystemToast(
                    SystemToastId.NARRATOR_TOGGLE, Component.literal(Lang.f("IRC Mention from %s", senderName)), Component.literal(msg.getContent())
                )
            );
        }

        if (IrcConfig.hasSoundNotifications()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F, 1.0F);
            }
        }
    }

    private void updateTitle() {
        String channel = this.ircClient.getChannel();
        int userCount = this.sortedUsers.size();
        if (this.ircClient.isConnected() && this.ircClient.isAuthenticated()) {
            this.title = "IRC - " + (channel != null ? channel : "?") + " (" + userCount + ")";
        } else {
            this.title = "IRC - " + Lang.tr(this.statusMessage);
        }
    }

    private void initButtons() {
        this.liveButtons.add(new LiveWindow.LiveButton(0, 200, titlebarHeight + 2, 65, 11, true, "Connect", "Connect to IRC", () -> {
            if (this.ircClient.isConnected()) {
                this.disconnect();
            } else {
                this.connectToIrc();
            }
        }));
    }

    public void connectToIrc() {
        String serverUrl = IrcConfig.getServerUrl();
        String nickname = IrcConfig.getNickname();
        String channel = IrcConfig.getChannel();
        if (IrcConfig.isOfficialServer()) {
            String email = IrcConfig.getOfficialEmail();
            String password = IrcConfig.getOfficialPassword();
            if (email == null || email.isEmpty() || password == null || password.isEmpty()) {
                this.appendMessage(IrcMessage.errorMessage(Lang.tr("No credentials found. Please log in to BepHax first.")));
                return;
            }

            this.ircClient.connectOfficial(serverUrl, email, password, nickname, channel);
        } else {
            String serverPassword = IrcConfig.getServerPassword();
            String channelPassword = IrcConfig.getChannelPassword();
            this.ircClient.connectCustom(serverUrl, nickname, channel, serverPassword, channelPassword);
        }

        this.initialJoinComplete = false;
        this.historyMessageCount = 0;
        this.connectionLost = false;
        this.messages.clear();
        this.sortedUsers.clear();
        this.chatScrollPosition = 0;
        this.statusMessage = "Connecting...";
        this.statusColor = -171;
        this.updateButtonText();
    }

    public void disconnect() {
        this.ircClient.disconnect();
        this.messages.clear();
        this.sortedUsers.clear();
        this.chatScrollPosition = 0;
        this.userScrollPosition = 0;
        this.initialJoinComplete = false;
        this.historyMessageCount = 0;
        this.connectionLost = false;
        this.statusMessage = "Disconnected";
        this.statusColor = -43691;
        this.updateButtonText();
        this.updateTitle();
    }

    private void updateButtonText() {
        for (LiveWindow.LiveButton btn : this.liveButtons) {
            if (btn.id == 0) {
                btn.btnText = this.ircClient.isConnected() ? "Disconnect" : "Connect";
            }
        }
    }

    @Override
    public void keyTyped(char typedChar, int keyCode) {
        if (this.showModMenu) {
            this.showModMenu = false;
        } else {
            if (keyCode == 257 || keyCode == 335) {
                String text = this.inputField.getValue().trim();
                if (!text.isEmpty()) {
                    if (text.startsWith("/")) {
                        this.handleCommand(text.substring(1));
                    } else {
                        this.ircClient.sendMessage(text);
                    }

                    this.inputField.setValue("");
                }
            } else if (keyCode == 266) {
                this.chatScrollPosition = Math.max(0, this.chatScrollPosition - 10);
            } else if (keyCode == 267) {
                this.chatScrollPosition = Math.min(this.getMaxChatScroll(), this.chatScrollPosition + 10);
            } else {
                if (keyCode != 0 && this.lastKeyInput != null) {
                    this.inputField.keyPressed(this.lastKeyInput);
                }

                if (typedChar != 0 && this.lastCharInput != null) {
                    this.inputField.charTyped(this.lastCharInput);
                }
            }

            super.keyTyped(typedChar, keyCode);
        }
    }

    private void handleCommand(String cmd) {
        String[] parts = cmd.split(" ", 2);
        String command = parts[0].toLowerCase();
        String args = parts.length > 1 ? parts[1] : "";
        switch (command) {
            case "me":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand("PRIVMSG " + this.ircClient.getChannel() + args);
                }
                break;
            case "nick":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand("NICK " + args);
                }
                break;
            case "kick":
                if (!args.isEmpty()) {
                    String[] kickParts = args.split(" ", 2);
                    String reason = kickParts.length > 1 ? kickParts[1] : "Kicked";
                    this.ircClient.sendCommand("KICK " + this.ircClient.getChannel() + " " + kickParts[0] + " :" + reason);
                }
                break;
            case "ban":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " +b " + args.trim());
                }
                break;
            case "unban":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " -b " + args.trim());
                }
                break;
            case "mod":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " +m " + args.trim());
                }
                break;
            case "demod":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " -m " + args.trim());
                }
                break;
            case "clear":
                this.ircClient.sendCommand("PRIVMSG " + this.ircClient.getChannel() + " :!clear");
                break;
            case "help":
                this.ircClient.sendCommand("HELP");
                break;
            case "quit":
                this.ircClient.disconnect();
                break;
            case "raw":
                if (!args.isEmpty()) {
                    this.ircClient.sendCommand(args);
                }
                break;
            default:
                this.appendMessage(IrcMessage.errorMessage(Lang.f("Unknown command: /%s - try /help", command)));
        }
    }

    @Override
    public void mouseWheel(int mWheelState) {
        int userListX = this.w - 120 - 5;
        boolean inUserList = this.lastMouseX > this.x + userListX && this.lastMouseX < this.x + this.w - 5;
        boolean shift = com.mojang.blaze3d.platform.InputConstants.isKeyDown(this.mc.getWindow().handle(), 340);
        int scrollAmount = shift ? 10 : 1;
        if (inUserList) {
            int maxUserScroll = this.getMaxUserScroll();
            if (mWheelState < 0) {
                this.userScrollPosition = Math.min(this.userScrollPosition + scrollAmount, maxUserScroll);
            } else {
                this.userScrollPosition = Math.max(0, this.userScrollPosition - scrollAmount);
            }
        } else {
            int maxChatScroll = this.getMaxChatScroll();
            if (mWheelState < 0) {
                this.chatScrollPosition = Math.min(this.chatScrollPosition + scrollAmount, maxChatScroll);
            } else {
                this.chatScrollPosition = Math.max(0, this.chatScrollPosition - scrollAmount);
            }
        }

        super.mouseWheel(mWheelState);
    }

    private int getChatMaxLines() {
        int chatHeight = this.h - this.chatBoxY - 20 - 5;
        return Math.max(1, (chatHeight - 6) / 12);
    }

    private int getMaxChatScroll() {
        return this.chatBottomIndex(this.getChatMaxLines());
    }

    private int chatBottomIndex(int maxLines) {
        int width = this.w - 120 - 15 - this.scrollBarWidth - 6;
        int rows = 0;

        for (int i = this.messages.size() - 1; i >= 0; i--) {
            rows += this.chatRows(this.messages.get(i), width);
            if (rows > maxLines) {
                return Math.min(i + 1, this.messages.size() - 1);
            }
        }

        return 0;
    }

    private int chatRows(IrcMessage msg, int width) {
        int timeWidth = this.getTextWidth("[" + msg.getFormattedTime() + "] ");
        int senderWidth = this.getTextWidth(this.chatSender(msg));
        String content = msg.getContent();
        boolean isTrimmed = false;
        int rows = 0;

        while (true) {
            int maxContentWidth = width - timeWidth - (isTrimmed ? 0 : senderWidth) - 5;
            rows++;
            if (maxContentWidth <= 10) {
                return rows;
            }

            String trimmed = this.fontRenderer.plainSubstrByWidth(content, maxContentWidth);
            if (content.equals(trimmed) || trimmed.isEmpty()) {
                return rows;
            }

            content = content.substring(trimmed.length());
            isTrimmed = true;
        }
    }

    private String chatSender(IrcMessage msg) {
        return switch (msg.getType()) {
            case SYSTEM -> "*** ";
            case NOTICE -> Lang.tr("[Notice] ");
            case ERROR -> Lang.tr("[Error] ");
            case ACTION -> "* " + (msg.getSender() != null ? msg.getSender().getNickname() : "???") + " ";
            default -> msg.getSender() != null ? "<" + msg.getSender().getDisplayName() + "> " : "";
        };
    }

    private int getUserMaxLines() {
        int chatHeight = this.h - this.chatBoxY - 20 - 5;
        return Math.max(1, (chatHeight - 22) / 12);
    }

    private int getMaxUserScroll() {
        return Math.max(0, this.sortedUsers.size() - this.getUserMaxLines());
    }

    private void scrollChatToBottom() {
        this.chatScrollPosition = this.getMaxChatScroll();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        if (!this.showModMenu) {
            int chatHeight = this.h - this.chatBoxY - 20 - 5;
            int chatWidth = this.w - 120 - 15 - this.scrollBarWidth;
            int chatScrollbarX = 5 + chatWidth;
            int userListX = this.w - 120 - 5;
            int userScrollbarX = userListX + 120 - this.scrollBarWidth;
            if (mouseButton == 0 && this.mouseInRect(chatScrollbarX, this.chatBoxY, this.scrollBarWidth, chatHeight, mouseX, mouseY)) {
                this.chatScrollDragging = true;
                int maxScroll = this.getMaxChatScroll();
                if (maxScroll > 0) {
                    int relY = mouseY - this.y - this.chatBoxY;
                    float scrollRatio = (float)relY / chatHeight;
                    this.chatScrollPosition = (int)(scrollRatio * maxScroll);
                    this.chatScrollPosition = Mth.clamp(this.chatScrollPosition, 0, maxScroll);
                }
            } else if (mouseButton == 0 && this.mouseInRect(userScrollbarX, this.chatBoxY, this.scrollBarWidth, chatHeight, mouseX, mouseY)) {
                this.userScrollDragging = true;
                int maxScroll = this.getMaxUserScroll();
                if (maxScroll > 0) {
                    int relY = mouseY - this.y - this.chatBoxY;
                    float scrollRatio = (float)relY / chatHeight;
                    this.userScrollPosition = (int)(scrollRatio * maxScroll);
                    this.userScrollPosition = Mth.clamp(this.userScrollPosition, 0, maxScroll);
                }
            } else {
                for (LiveWindow.LiveButton btn : this.liveButtons) {
                    if (btn.isMouseOver()) {
                        btn.action.run();
                        return;
                    }
                }

                int inputFieldY = this.h - 20 + 2;
                int inputWidth = this.w - 120 - 15;
                if (this.mouseInRect(5, inputFieldY, inputWidth, 14, mouseX, mouseY)) {
                    this.inputField.setFocused(true);
                } else {
                    this.inputField.setFocused(false);
                }

                int userListY = this.chatBoxY;
                int userListHeight = this.h - this.chatBoxY - 20 - 5;
                if (mouseButton == 1 && this.mouseInRect(userListX, userListY, 120, userListHeight, mouseX, mouseY)) {
                    int relY = mouseY - this.y - (userListY + 3 + 12 + 2);
                    int clickedIndex = relY >= 0 ? this.userScrollPosition + relY / 12 : -1;
                    if (clickedIndex >= 0 && clickedIndex < this.sortedUsers.size() && this.getModOptions().length > 0) {
                        this.selectedUser = this.sortedUsers.get(clickedIndex);
                        this.showModMenu = true;
                        this.modMenuX = mouseX;
                        this.modMenuY = mouseY;
                        return;
                    }
                }

                super.mouseClicked(mouseX, mouseY, mouseButton);
            }
        } else {
            if (this.selectedUser != null) {
                int itemHeight = 14;
                String[] options = this.getModOptions();
                int menuWidth = 80;
                int menuHeight = (options.length + 1) * itemHeight + 4;
                int menuX = Math.min(this.modMenuX - this.x, this.w - menuWidth);
                int menuY = Math.min(this.modMenuY - this.y, this.h - menuHeight);

                for (int i = 0; i < options.length; i++) {
                    if (this.mouseInRect(menuX, menuY + (i + 1) * itemHeight, menuWidth, itemHeight, mouseX, mouseY)) {
                        this.executeModOption(options[i], this.selectedUser);
                        break;
                    }
                }
            }

            this.showModMenu = false;
            this.selectedUser = null;
        }
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY, int state) {
        this.chatScrollDragging = false;
        this.userScrollDragging = false;
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    public void mouseMove(int mouseX, int mouseY) {
        super.mouseMove(mouseX, mouseY);
        if (this.chatScrollDragging || this.userScrollDragging) {
            int chatHeight = this.h - this.chatBoxY - 20 - 5;
            int relY = mouseY - this.y - this.chatBoxY;
            float scrollRatio = Mth.clamp((float)relY / chatHeight, 0.0F, 1.0F);
            if (this.chatScrollDragging) {
                int maxScroll = this.getMaxChatScroll();
                this.chatScrollPosition = (int)(scrollRatio * maxScroll);
                this.chatScrollPosition = Mth.clamp(this.chatScrollPosition, 0, maxScroll);
            } else if (this.userScrollDragging) {
                int maxScroll = this.getMaxUserScroll();
                this.userScrollPosition = (int)(scrollRatio * maxScroll);
                this.userScrollPosition = Mth.clamp(this.userScrollPosition, 0, maxScroll);
            }
        }
    }

    private String[] getModOptions() {
        List<String> options = new ArrayList<>();
        if (IrcConfig.isOfficialServer()) {
            IrcUser self = this.ircClient.getUserList().getUser(this.ircClient.getNickname());
            boolean canMod = self != null && self.getRole().canModerate();
            boolean isOwner = self != null && self.getRole() == IrcUser.Role.OWNER;
            if (canMod) {
                options.add("Kick");
                options.add("Ban");
            }

            if (isOwner) {
                options.add("Mod");
                options.add("Demod");
            }
        }

        return options.toArray(new String[0]);
    }

    private void executeModOption(String option, IrcUser user) {
        String var3 = option.toLowerCase();
        switch (var3) {
            case "kick":
                this.ircClient.sendCommand("KICK " + this.ircClient.getChannel() + " " + user.getNickname() + " :Kicked");
                break;
            case "ban":
                this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " +b " + user.getNickname());
                break;
            case "mod":
                this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " +m " + user.getNickname());
                break;
            case "demod":
                this.ircClient.sendCommand("MODE " + this.ircClient.getChannel() + " -m " + user.getNickname());
        }
    }

    @Override
    public void preDrawWindow(GuiGraphicsExtractor context) {
        super.preDrawWindow(context);
        int maxLines = this.getChatMaxLines();
        if (this.lastChatMaxLines != -1 && maxLines != this.lastChatMaxLines && this.chatScrollPosition >= this.chatBottomIndex(this.lastChatMaxLines)) {
            this.scrollChatToBottom();
        }

        this.lastChatMaxLines = maxLines;
        context.pose().translate(this.x, this.y);
        int statusX = 5;
        int statusY = titlebarHeight + 5;
        context.fill(statusX, statusY, statusX + 6, statusY + 6, GuiUtil.fade(this.statusColor));
        this.updateButtonText();
        int chatWidth = this.w - 120 - 15 - this.scrollBarWidth;
        int chatHeight = this.h - this.chatBoxY - 20 - 5;
        GuiUtil.drawRect(context, 5, this.chatBoxY, chatWidth + this.scrollBarWidth, chatHeight, GuiUtil.getSingleRGB(24));
        this.drawChatMessages(context, 8, this.chatBoxY + 3, chatWidth - 6, chatHeight - 6);
        this.drawScrollbar(
            context,
            5 + chatWidth,
            this.chatBoxY + 2,
            this.scrollBarWidth - 2,
            chatHeight - 4,
            this.chatScrollPosition,
            this.getMaxChatScroll(),
            this.messages.size(),
            this.getChatMaxLines(),
            this.chatScrollDragging
        );
        int userListX = this.w - 120 - 5;
        GuiUtil.drawRect(context, userListX, this.chatBoxY, 120, chatHeight, GuiUtil.getSingleRGB(28));
        this.drawUserList(context, userListX + 3, this.chatBoxY + 3, 120 - this.scrollBarWidth - 4, chatHeight - 6);
        this.drawScrollbar(
            context,
            userListX + 120 - this.scrollBarWidth,
            this.chatBoxY + 2,
            this.scrollBarWidth - 2,
            chatHeight - 4,
            this.userScrollPosition,
            this.getMaxUserScroll(),
            this.sortedUsers.size(),
            this.getUserMaxLines(),
            this.userScrollDragging
        );
        int inputFieldY = this.h - 20 + 2;
        GuiUtil.drawRect(context, 5, inputFieldY, chatWidth + this.scrollBarWidth, 14, GuiUtil.getSingleRGB(48));
        this.drawRectOutline(context, 5, inputFieldY, chatWidth + this.scrollBarWidth, 14, GuiUtil.getSingleRGB(64));

        for (LiveWindow.LiveButton btn : this.liveButtons) {
            btn.draw(context);
        }

        if (this.showModMenu && this.selectedUser != null) {
            this.drawModMenu(context);
        }

        for (LiveWindow.LiveButton btn : this.liveButtons) {
            btn.drawTooltips(context);
        }

        context.pose().translate(-this.x, -this.y);
    }

    private void drawScrollbar(
        GuiGraphicsExtractor context, int x, int y, int width, int height, int scrollPos, int maxScroll, int totalItems, int visibleItems, boolean dragging
    ) {
        context.fill(x, y, x + width, y + height, GuiUtil.fade(GuiUtil.getSingleRGB(16)));
        if (totalItems > visibleItems && maxScroll > 0) {
            float viewRatio = (float)visibleItems / totalItems;
            int thumbHeight = Math.max(20, (int)(height * viewRatio));
            float scrollRatio = (float)scrollPos / maxScroll;
            int thumbY = y + (int)((height - thumbHeight) * scrollRatio);
            thumbY = Mth.clamp(thumbY, y, y + height - thumbHeight);
            int thumbColor = GuiUtil.getSingleRGB(80);
            int mouseRelX = this.lastMouseX - this.x;
            int mouseRelY = this.lastMouseY - this.y;
            if (dragging || mouseRelX >= x && mouseRelX <= x + width && mouseRelY >= thumbY && mouseRelY <= thumbY + thumbHeight) {
                thumbColor = GuiUtil.getSingleRGB(120);
            }

            context.fill(x + 1, thumbY, x + width - 1, thumbY + thumbHeight, GuiUtil.fade(thumbColor));
        } else {
            context.fill(x + 1, y + 1, x + width - 1, y + height - 1, GuiUtil.fade(GuiUtil.getSingleRGB(64)));
        }
    }

    private void drawChatMessages(GuiGraphicsExtractor context, int x, int y, int width, int height) {
        if (this.messages.isEmpty()) {
            this.drawText(context, Lang.tr("No messages yet. Type to chat!"), x, y, GuiUtil.getSingleRGB(96), false);
        } else {
            int lineHeight = 12;
            int drawHeight = 0;
            boolean autoScrollToBottom = true;
            int bottomLimit = height - lineHeight;

            for (int i = this.chatScrollPosition; i < this.messages.size(); i++) {
                IrcMessage msg = this.messages.get(i);
                boolean isTrimmed = false;
                String time = "[" + msg.getFormattedTime() + "] ";
                int timeWidth = this.getTextWidth(time);
                String sender = this.chatSender(msg);

                int senderColor = switch (msg.getType()) {
                    case SYSTEM -> -7829368;
                    case NOTICE -> -22016;
                    case ERROR -> -43691;
                    case ACTION -> -3372852;
                    default -> {
                        if (msg.getSender() != null) {
                            yield msg.isSentByMe() ? -11141121 : msg.getSender().getNameColor();
                        } else {
                            yield -1;
                        }
                    }
                };
                int senderWidth = this.getTextWidth(sender);
                String content = msg.getContent();
                int contentColor = msg.getMessageColor();

                while (true) {
                    if (drawHeight * lineHeight > bottomLimit) {
                        autoScrollToBottom = false;
                        break;
                    }

                    if (!isTrimmed) {
                        this.drawText(context, time, x, y + drawHeight * lineHeight, GuiUtil.getSingleRGB(96), false);
                        if (!sender.isEmpty()) {
                            this.drawText(context, sender, x + timeWidth, y + drawHeight * lineHeight, senderColor, false);
                        }
                    }

                    int contentX = x + timeWidth + (isTrimmed ? 0 : senderWidth);
                    int maxContentWidth = width - timeWidth - (isTrimmed ? 0 : senderWidth) - 5;
                    if (maxContentWidth <= 10) {
                        this.drawText(
                            context,
                            this.fontRenderer.plainSubstrByWidth(content, Math.max(1, x + width - 5 - contentX)),
                            contentX,
                            y + drawHeight * lineHeight,
                            contentColor,
                            false
                        );
                        drawHeight++;
                        break;
                    }

                    String trimmed = this.fontRenderer.plainSubstrByWidth(content, maxContentWidth);
                    this.drawText(context, trimmed, contentX, y + drawHeight * lineHeight, contentColor, false);
                    drawHeight++;
                    if (content.equals(trimmed)) {
                        break;
                    }

                    content = content.substring(trimmed.length());
                    isTrimmed = true;
                }

                if (!autoScrollToBottom) {
                    break;
                }
            }
        }
    }

    private void drawUserList(GuiGraphicsExtractor context, int x, int y, int width, int height) {
        this.drawText(context, Lang.f("Users (%s)", this.sortedUsers.size()), x, y, GuiUtil.getSingleRGB(180), false);
        int lineHeight = 12;
        int startY = y + lineHeight + 2;
        int maxUsers = this.getUserMaxLines();
        int hoveredIndex = -1;
        if (this.lastMouseX > this.x + x - 3 && this.lastMouseX < this.x + x + width + 3) {
            int relY = this.lastMouseY - this.y - startY;
            if (relY >= 0) {
                hoveredIndex = this.userScrollPosition + relY / lineHeight;
            }
        }

        int drawY = startY;

        for (int i = this.userScrollPosition; i < this.sortedUsers.size() && i < this.userScrollPosition + maxUsers; i++) {
            IrcUser user = this.sortedUsers.get(i);
            if (i == hoveredIndex) {
                context.fill(x - 2, drawY - 1, x + width + 2, drawY + lineHeight - 1, GuiUtil.fade(GuiUtil.getSingleRGB(48)));
            }

            String prefix = user.getRole().prefix;
            int prefixWidth = 0;
            if (!prefix.isEmpty()) {
                this.drawText(context, prefix, x, drawY, user.getRole().color | 0xFF000000, false);
                prefixWidth = this.getTextWidth(prefix);
            }

            int nameX = x + prefixWidth;
            int nameColor = user.getNickname().equalsIgnoreCase(this.ircClient.getNickname())
                ? -11141121
                : (user.getRole() == IrcUser.Role.NORMAL ? -5592406 : user.getNameColor());
            String away = Lang.tr(" (away)");
            int awayWidth = user.isAway() ? this.getTextWidth(away) : 0;
            String displayName = this.fontRenderer.plainSubstrByWidth(user.getNickname(), Math.max(1, width - prefixWidth - awayWidth - 2));
            this.drawText(context, displayName, nameX, drawY, nameColor, false);
            if (user.isAway()) {
                this.drawText(context, away, nameX + this.getTextWidth(displayName), drawY, GuiUtil.getSingleRGB(96), false);
            }

            drawY += lineHeight;
        }
    }

    private void drawModMenu(GuiGraphicsExtractor context) {
        if (this.selectedUser != null) {
            String[] options = this.getModOptions();
            int itemHeight = 14;
            int menuWidth = 80;
            int menuHeight = (options.length + 1) * itemHeight + 4;
            int menuX = Math.min(this.modMenuX - this.x, this.w - menuWidth);
            int menuY = Math.min(this.modMenuY - this.y, this.h - menuHeight);
            GuiUtil.drawRect(context, menuX - 1, menuY - 1, menuWidth + 2, menuHeight + 2, GuiUtil.getSingleRGB(200));
            GuiUtil.drawRect(context, menuX, menuY, menuWidth, menuHeight, GuiUtil.getSingleRGB(32));
            String header = this.selectedUser.getNickname();
            if (header.length() > 10) {
                header = header.substring(0, 10) + "...";
            }

            this.drawText(context, header, menuX + 4, menuY + 2, this.selectedUser.getNameColor(), false);
            int optY = menuY + itemHeight;

            for (String opt : options) {
                boolean hovered = this.lastMouseX >= this.x + menuX
                    && this.lastMouseX <= this.x + menuX + menuWidth
                    && this.lastMouseY >= this.y + optY
                    && this.lastMouseY <= this.y + optY + itemHeight;
                if (hovered) {
                    context.fill(menuX + 1, optY, menuX + menuWidth - 1, optY + itemHeight, GuiUtil.fade(GuiUtil.getSingleRGB(64)));
                }

                int color = opt.equalsIgnoreCase("ban") ? -43691 : (opt.equalsIgnoreCase("kick") ? -22016 : -1);
                this.drawText(context, Lang.tr(opt), menuX + 6, optY + 2, color, false);
                optY += itemHeight;
            }
        }
    }

    @Override
    public void drawTextFields(GuiGraphicsExtractor context) {
        if (!(LivemessageGui.currentFadeAlpha < 0.999F)) {
            context.pose().translate(this.x, this.y);
            int inputFieldY = this.h - 20 + 4;
            this.inputField.setX(8);
            this.inputField.setY(inputFieldY);
            this.inputField.setWidth(this.w - 120 - 20);
            this.inputField.extractWidgetRenderState(context, this.lastMouseX - this.x, this.lastMouseY - this.y, 0.0F);
            context.pose().translate(-this.x, -this.y);
        }
    }

    @Override
    public void deactivateWindow() {
        super.deactivateWindow();
        if (this.inputField != null) {
            this.inputField.setFocused(false);
        }
    }

    @Override
    public void activateWindow() {
        super.activateWindow();
        if (this.inputField != null) {
            this.inputField.setFocused(true);
        }
    }

    public IrcClient getIrcClient() {
        return this.ircClient;
    }

    @Override
    protected void onClose() {
        this.cleanup();
    }

    public void cleanup() {
        if (this.ircClient != null) {
            this.ircClient.shutdown();
        }

        if (instance == this) {
            instance = null;
        }
    }
}
