package bep.hax.serverlist.gui;

import bep.hax.serverlist.ServerFolder;
import bep.hax.serverlist.ServerOrganizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;

public class EditFolderScreen extends WindowScreen {
    private final ServerFolder folder;
    private final boolean isNew;
    private final Runnable onClose;
    private WTextBox nameInput;
    private String selectedParentId = null;

    public EditFolderScreen(GuiTheme theme, ServerFolder folder, Runnable onClose) {
        this(theme, folder, null, onClose);
    }

    public EditFolderScreen(GuiTheme theme, ServerFolder folder, String initialParentId, Runnable onClose) {
        super(theme, folder == null ? "New Folder" : "Edit Folder");
        this.folder = folder;
        this.isNew = folder == null;
        this.onClose = onClose;
        if (folder != null) {
            this.selectedParentId = folder.getParentId();
        } else if (initialParentId != null) {
            this.selectedParentId = initialParentId;
        }
    }

    public void initWidgets() {
        WTable table = (WTable)this.add(this.theme.table()).expandX().minWidth(300.0).widget();
        table.add(this.theme.label("Name:"));
        this.nameInput = (WTextBox)table.add(this.theme.textBox(this.isNew ? "" : this.folder.getName(), "Folder name")).minWidth(200.0).expandX().widget();
        table.row();
        table.add(this.theme.label("Parent Folder:"));
        List<String> parentOptions = new ArrayList<>();
        List<ServerFolder> parentFolders = new ArrayList<>();
        parentOptions.add("None (Root)");
        ServerOrganizer organizer = ServerOrganizer.get();

        for (ServerFolder f : organizer.getFolders()) {
            if (this.isNew || !f.getId().equals(this.folder.getId()) && !this.isChildOf(f.getId(), this.folder.getId())) {
                parentOptions.add(f.getName());
                parentFolders.add(f);
            }
        }

        String[] options = parentOptions.toArray(new String[0]);
        int currentIndex = 0;
        if (this.selectedParentId != null) {
            for (int i = 0; i < parentFolders.size(); i++) {
                if (parentFolders.get(i).getId().equals(this.selectedParentId)) {
                    currentIndex = i + 1;
                    break;
                }
            }
        }

        int[] selectedIndex = new int[]{currentIndex};
        WButton parentButton = (WButton)table.add(this.theme.button(options[selectedIndex[0]])).minWidth(200.0).expandX().widget();
        parentButton.action = () -> {
            selectedIndex[0] = (selectedIndex[0] + 1) % options.length;
            parentButton.set(options[selectedIndex[0]]);
            if (selectedIndex[0] == 0) {
                this.selectedParentId = null;
            } else {
                this.selectedParentId = parentFolders.get(selectedIndex[0] - 1).getId();
            }
        };
        table.row();
        this.add(this.theme.horizontalSeparator()).expandX();
        WButton save = (WButton)this.add(this.theme.button(this.isNew ? "Create" : "Save")).expandX().widget();
        save.action = () -> {
            String name = this.nameInput.get().trim();
            if (!name.isEmpty()) {
                if (!this.isNew
                    && this.selectedParentId != null
                    && (this.selectedParentId.equals(this.folder.getId()) || this.isChildOf(this.selectedParentId, this.folder.getId()))) {
                    this.selectedParentId = null;
                }

                if (this.isNew) {
                    ServerOrganizer.get().createFolder(name, this.selectedParentId);
                } else {
                    this.folder.setName(name);
                    this.folder.setParentId(this.selectedParentId);
                    ServerOrganizer.get().save();
                }

                this.onClose();
            }
        };
        this.enterAction = save.action;
    }

    private boolean isChildOf(String folderId, String potentialParentId) {
        ServerOrganizer organizer = ServerOrganizer.get();
        ServerFolder folder = organizer.getFolder(folderId);

        for (Set<String> visited = new HashSet<>();
            folder != null && folder.getParentId() != null && visited.add(folder.getId());
            folder = organizer.getFolder(folder.getParentId())
        ) {
            if (folder.getParentId().equals(potentialParentId)) {
                return true;
            }
        }

        return false;
    }

    protected void onClosed() {
        if (this.onClose != null) {
            this.onClose.run();
        }
    }
}
