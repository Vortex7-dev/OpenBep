package bep.hax.serverlist.gui;

import bep.hax.mixin.accessor.MultiplayerScreenAccessor;
import bep.hax.serverlist.ServerFolder;
import bep.hax.serverlist.ServerOrganizer;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Util;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.option.ServerList;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerServerListWidget.Entry;
import org.jetbrains.annotations.NotNull;

public class BepFolderEntry extends Entry {
    private long lastClick;
    private int lastX;
    private int lastY;
    private static final Identifier JOIN_TEXTURE = Identifier.of("server_list/join");
    private static final Identifier JOIN_HIGHLIGHTED_TEXTURE = Identifier.of("server_list/join_highlighted");
    private static final Identifier MOVE_UP_TEXTURE = Identifier.of("server_list/move_up");
    private static final Identifier MOVE_UP_HIGHLIGHTED_TEXTURE = Identifier.of("server_list/move_up_highlighted");
    private static final Identifier MOVE_DOWN_TEXTURE = Identifier.of("server_list/move_down");
    private static final Identifier MOVE_DOWN_HIGHLIGHTED_TEXTURE = Identifier.of("server_list/move_down_highlighted");
    private final MinecraftClient client;
    private final MultiplayerScreen screen;
    private final ServerFolder folder;
    @NotNull
    private final List<Entry> entries = new ArrayList<>();
    private String infoText;

    public BepFolderEntry(MultiplayerScreen screen, ServerFolder folder) {
        this.client = MinecraftClient.getInstance();
        this.screen = screen;
        this.folder = folder;
    }

    public ServerFolder getFolder() {
        return this.folder;
    }

    public void addEntry(Entry entry) {
        this.entries.add(entry);
    }

    private String getInfoText() {
        if (this.infoText == null) {
            int serverCount = this.getTotalServerCount();
            int subfolderCount = this.getSubfolderCount();
            StringBuilder infoBuilder = new StringBuilder();
            infoBuilder.append(Lang.tr("Folder"));
            if (serverCount > 0 || subfolderCount > 0) {
                infoBuilder.append(" (");
                if (subfolderCount > 0) {
                    infoBuilder.append(subfolderCount > 1 ? Lang.f("%s folders", subfolderCount) : Lang.f("%s folder", subfolderCount));
                    if (serverCount > 0) {
                        infoBuilder.append(", ");
                    }
                }

                if (serverCount > 0) {
                    infoBuilder.append(serverCount > 1 ? Lang.f("%s servers", serverCount) : Lang.f("%s server", serverCount));
                }

                infoBuilder.append(")");
            }

            this.infoText = infoBuilder.toString();
        }

        return this.infoText;
    }

    public int getTotalServerCount() {
        ServerOrganizer organizer = ServerOrganizer.get();
        ServerList servers = this.screen.getServerList();
        if (organizer != null && servers != null) {
            Map<String, Integer> listed = new HashMap<>();

            for (int i = 0; i < servers.size(); i++) {
                ServerInfo info = servers.get(i);
                if (info != null) {
                    listed.merge(info.address.toLowerCase(), 1, Integer::sum);
                }
            }

            return this.countServersRecursive(organizer, this.folder.getId(), listed);
        } else {
            return this.entries.size();
        }
    }

    private int countServersRecursive(ServerOrganizer organizer, String folderId, Map<String, Integer> listed) {
        int count = 0;

        for (String address : organizer.getServersInFolder(folderId)) {
            count += listed.getOrDefault(address.toLowerCase(), 0);
        }

        for (ServerFolder child : organizer.getChildFolders(folderId)) {
            count += this.countServersRecursive(organizer, child.getId(), listed);
        }

        return count;
    }

    public int getSubfolderCount() {
        ServerOrganizer organizer = ServerOrganizer.get();
        return organizer == null ? 0 : organizer.getChildFolders(this.folder.getId()).size();
    }

    protected boolean isOfSameType(Entry entry) {
        return entry instanceof BepFolderEntry other && other.folder.getId().equals(this.folder.getId());
    }

    public void connect() {
        this.navigateInto();
    }

    public void navigateInto() {
        if (this.screen instanceof MultiplayerScreenAccessor accessor && accessor.getServerListWidget() instanceof BepServerListWidgetAccessor widgetAccessor) {
            widgetAccessor.bep$setCurrentFolder(this.folder);
        }
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((modifiers & 1) != 0
            && this.screen instanceof MultiplayerScreenAccessor accessor
            && accessor.getServerListWidget() instanceof BepServerListWidgetAccessor widgetAccessor) {
            int index = widgetAccessor.bep$findFolderIndex(this.folder.getId());
            if (index == -1) {
                return true;
            }

            int size = widgetAccessor.bep$getCurrentEntries().size();
            if (keyCode == 264 && index < size - 1) {
                widgetAccessor.bep$swapEntries(index, index + 1);
                return true;
            }

            if (keyCode == 265 && index > 0) {
                widgetAccessor.bep$swapEntries(index, index - 1);
                return true;
            }
        }

        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    public void render(DrawContext context, int index, int y, int x, int entryWidth, int entryHeight, int mouseX, int mouseY, boolean hovered, float tickDelta) {
        this.lastX = x;
        this.lastY = y;
        int folderIndex = -1;
        int size = 0;
        if (this.screen instanceof MultiplayerScreenAccessor accessor && accessor.getServerListWidget() instanceof BepServerListWidgetAccessor widgetAccessor) {
            folderIndex = widgetAccessor.bep$findFolderIndex(this.folder.getId());
            size = widgetAccessor.bep$getCurrentEntries().size();
        }

        if (!(Boolean)this.client.options.getTouchscreen().getValue() && !hovered) {
            context.fill(x, y, x + 32, y + 32, -12566464);
            context.fill(x + 1, y + 1, x + 31, y + 31, -10461088);
            context.fill(x + 4, y + 4, x + 14, y + 8, -2841228);
            context.fill(x + 4, y + 8, x + 28, y + 26, -2841228);
            context.fill(x + 4, y + 8, x + 28, y + 10, -1521506);
        } else {
            context.fill(x, y, x + 32, y + 32, -1601138544);
            int o = mouseX - x;
            int p = mouseY - y;
            if (o < 32 && o > 16) {
                context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, JOIN_HIGHLIGHTED_TEXTURE, x, y, 32, 32);
            } else {
                context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, JOIN_TEXTURE, x, y, 32, 32);
            }

            if (folderIndex > 0) {
                if (o < 16 && p < 16) {
                    context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, MOVE_UP_HIGHLIGHTED_TEXTURE, x, y, 32, 32);
                } else {
                    context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, MOVE_UP_TEXTURE, x, y, 32, 32);
                }
            }

            if (folderIndex < size - 1) {
                if (o < 16 && p > 16) {
                    context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, MOVE_DOWN_HIGHLIGHTED_TEXTURE, x, y, 32, 32);
                } else {
                    context.drawGuiTexture(RenderPipelines.GUI_TEXTURED, MOVE_DOWN_TEXTURE, x, y, 32, 32);
                }
            }
        }

        String displayName = this.folder.getName();
        context.drawTextWithShadow(this.client.textRenderer, displayName, x + 35, y + 1, -1);
        context.drawTextWithShadow(this.client.textRenderer, this.getInfoText(), x + 35, y + 12, -8355712);
        context.drawTextWithShadow(this.client.textRenderer, Lang.tr("Double-click to open"), x + 35, y + 23, -10461088);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        long now = Util.getMeasuringTimeMs();
        boolean doubled = now - this.lastClick < Element.MAX_DOUBLE_CLICK_INTERVAL;
        this.lastClick = now;
        if (this.screen instanceof MultiplayerScreenAccessor accessor && accessor.getServerListWidget() instanceof BepServerListWidgetAccessor widgetAccessor) {
            int index = widgetAccessor.bep$findFolderIndex(this.folder.getId());
            int size = widgetAccessor.bep$getCurrentEntries().size();
            int x = this.lastX;
            int y = this.lastY;
            double d = mouseX - x;
            double e = mouseY - y;
            if (d <= 32.0) {
                if (d < 32.0 && d > 16.0) {
                    this.navigateInto();
                    return true;
                }

                if (index != -1) {
                    if (d < 16.0 && e < 16.0 && index > 0) {
                        widgetAccessor.bep$swapEntries(index, index - 1);
                        return true;
                    }

                    if (d < 16.0 && e > 16.0 && index < size - 1) {
                        widgetAccessor.bep$swapEntries(index, index + 1);
                        return true;
                    }
                }
            }

            if (doubled) {
                this.navigateInto();
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    public Text getNarration() {
        return Text.literal(Lang.f("Folder: %s, %s servers", this.folder.getName(), this.getTotalServerCount()));
    }
}
