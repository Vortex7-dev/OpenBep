package bep.hax.serverlist.gui;

import org.jetbrains.annotations.Nullable;

public interface BepFolderNavigation {
    @Nullable
    default String bep$getCurrentFolderId() {
        return null;
    }

    default void bep$setCurrentFolderId(@Nullable String folderId) {
    }

    default void bep$updateWidgetPositions() {
    }
}
