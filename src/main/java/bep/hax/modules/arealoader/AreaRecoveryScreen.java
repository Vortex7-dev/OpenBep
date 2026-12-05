package bep.hax.modules.arealoader;

import bep.hax.modules.arealoader.modes.Rectangle;
import bep.hax.modules.arealoader.modes.Spiral;
import bep.hax.modules.arealoader.modes.SpiralCircle;
import bep.hax.modules.arealoader.modes.ZigZag;
import bep.hax.util.Lang;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WDropdown;
import meteordevelopment.meteorclient.gui.widgets.input.WIntEdit;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.core.BlockPos;

public class AreaRecoveryScreen extends WindowScreen {
    private static final double TEXT_WIDTH = 320.0;
    private static final Color OK_COLOR = new Color(85, 255, 85);
    private static final Color WARN_COLOR = new Color(255, 170, 0);
    private static final Color BAD_COLOR = new Color(255, 85, 85);
    private static final String GAP_TOOLTIP = "Chunks between passes. It has to be the value the original run used, or nothing lines up.";
    private static final int GAP_MIN = 1;
    private static final int GAP_MAX = 100;
    private static final int LEG_MIN = 100;
    private static final int LEG_MAX = 100000;
    private static final int ROW_MIN = 16;
    private static final int ROW_MAX = 1000;
    private final AreaLoader searchArea;
    private AreaLoaderModes mode;
    private int originX;
    private int originZ;
    private int endX;
    private int endZ;
    private int resumeX;
    private int resumeZ;
    private int gap;
    private int zigzagLeg;
    private int zigzagRow;
    private AreaRecoveryScreen.CardinalDirection heading = AreaRecoveryScreen.CardinalDirection.SOUTH;
    private String status;
    private Color statusColor;
    private WTextBox originXBox;
    private WTextBox originZBox;
    private WTextBox endXBox;
    private WTextBox endZBox;
    private WTextBox resumeXBox;
    private WTextBox resumeZBox;
    private WIntEdit gapEdit;
    private WIntEdit zigzagLegEdit;
    private WIntEdit zigzagRowEdit;
    private WDropdown<AreaRecoveryScreen.CardinalDirection> headingDropdown;
    private WLabel statusLabel;

    public AreaRecoveryScreen(GuiTheme theme, AreaLoader searchArea) {
        super(theme, "Area Recovery");
        this.searchArea = searchArea;
        this.mode = (AreaLoaderModes)searchArea.chunkLoadMode.get();
        this.gap = (Integer)searchArea.rowGap.get();
        this.zigzagLeg = (Integer)searchArea.zigzagLegLength.get();
        this.zigzagRow = (Integer)searchArea.zigzagRowGap.get();
        if (MeteorClient.mc.player != null) {
            this.resumeX = MeteorClient.mc.player.getBlockX();
            this.resumeZ = MeteorClient.mc.player.getBlockZ();
        }

        this.loadOrigin();
    }

    public void initWidgets() {
        this.originXBox = this.originZBox = this.endXBox = this.endZBox = this.resumeXBox = this.resumeZBox = null;
        this.gapEdit = this.zigzagLegEdit = this.zigzagRowEdit = null;
        this.headingDropdown = null;
        WHorizontalList modeRow = (WHorizontalList)this.add(this.theme.horizontalList()).expandX().widget();
        modeRow.add(this.theme.label("Mode:"));
        WDropdown<AreaLoaderModes> modeDropdown = (WDropdown<AreaLoaderModes>)modeRow.add(this.theme.dropdown(this.mode)).expandX().widget();
        modeDropdown.action = () -> {
            this.pull();
            this.mode = (AreaLoaderModes)modeDropdown.get();
            this.loadOrigin();
            this.taskAfterRender = this::reload;
        };
        ((WLabel)this.add(this.theme.label(this.hint(), 320.0)).expandX().widget()).color = this.theme.textSecondaryColor();
        this.add(this.theme.horizontalSeparator("Coordinates")).expandX();
        WTable coords = (WTable)this.add(this.theme.table()).expandX().widget();
        WTextBox[] origin = this.coordRow(coords, "Origin", this.originTooltip(), this.originX, this.originZ);
        this.originXBox = origin[0];
        this.originZBox = origin[1];
        coords.row();
        if (this.mode == AreaLoaderModes.Rectangle) {
            WTextBox[] end = this.coordRow(coords, "End", "The corner opposite the origin. The rectangle is the box between the two.", this.endX, this.endZ);
            this.endXBox = end[0];
            this.endZBox = end[1];
            coords.row();
        }

        WTextBox[] resume = this.coordRow(
            coords, "Resume", "Where the pattern picks back up. Your own position is normally what you want.", this.resumeX, this.resumeZ
        );
        this.resumeXBox = resume[0];
        this.resumeZBox = resume[1];
        coords.row();
        WButton useMe = (WButton)this.add(this.theme.button("Use my position")).widget();
        useMe.tooltip = "Copy your current position into Resume.";
        useMe.action = () -> {
            if (MeteorClient.mc.player == null) {
                this.setStatus("Not in a world, so there is no position to copy.", WARN_COLOR);
            } else {
                this.resumeX = MeteorClient.mc.player.getBlockX();
                this.resumeZ = MeteorClient.mc.player.getBlockZ();
                this.resumeXBox.set(String.valueOf(this.resumeX));
                this.resumeZBox.set(String.valueOf(this.resumeZ));
                this.setStatus(Lang.f("Resume set to your position, %d %d.", this.resumeX, this.resumeZ), null);
            }
        };
        this.add(this.theme.horizontalSeparator("Pattern")).expandX();
        WTable pattern = (WTable)this.add(this.theme.table()).expandX().widget();
        if (this.mode == AreaLoaderModes.ZigZag) {
            this.zigzagLegEdit = this.paramRow(
                pattern, "Leg length", "Blocks flown before each turn. Has to match the original run.", this.theme.intEdit(this.zigzagLeg, 100, 100000, false)
            );
            this.zigzagRowEdit = this.paramRow(
                pattern, "Row gap", "Blocks stepped sideways between legs. Has to match the original run.", this.theme.intEdit(this.zigzagRow, 16, 1000, false)
            );
            ((WLabel)pattern.add(this.theme.label("Heading")).widget()).tooltip = "The direction the long legs run along.";
            this.headingDropdown = (WDropdown<AreaRecoveryScreen.CardinalDirection>)pattern.add(this.theme.dropdown(this.heading)).expandCellX().widget();
            this.headingDropdown.tooltip = "The direction the long legs run along.";
            pattern.row();
        } else {
            this.gapEdit = this.paramRow(
                pattern,
                "Path gap",
                "Chunks between passes. It has to be the value the original run used, or nothing lines up.",
                this.theme.intEdit(this.gap, 1, 100, false)
            );
        }

        this.add(this.theme.horizontalSeparator()).expandX();
        this.statusLabel = (WLabel)this.add(this.theme.label(this.status, 320.0)).expandX().widget();
        this.statusLabel.color = this.statusColor != null ? this.statusColor : this.theme.textSecondaryColor();
        WHorizontalList checkRow = (WHorizontalList)this.add(this.theme.horizontalList()).expandX().widget();
        WButton check = (WButton)checkRow.add(this.theme.button("Check")).expandX().widget();
        check.tooltip = "Say how far Resume is from the pattern. Changes nothing.";
        check.action = this::onCheck;
        WButton snap = (WButton)checkRow.add(this.theme.button("Snap to path")).expandX().widget();
        snap.tooltip = "Pull the Resume coordinates onto the nearest point of the pattern.";
        snap.action = this::onSnap;
        WHorizontalList saveRow = (WHorizontalList)this.add(this.theme.horizontalList()).expandX().widget();
        WButton save = (WButton)saveRow.add(this.theme.button("Save & close")).expandX().widget();
        save.tooltip = "Write the recovery state and close. AreaLoader is switched off first so it cannot overwrite it: fly to Resume, then switch it back on.";
        save.action = this::onSave;
        if (this.isSpiral()) {
            WButton saveCorner = (WButton)saveRow.add(this.theme.button("Save at next corner")).expandX().widget();
            saveCorner.tooltip = this.mode == AreaLoaderModes.SpiralCircle
                ? "Resume at the next quarter turn of the loop instead of where you are. The circle has no corners, so that is the equivalent landmark."
                : "Resume at the end of the leg you are on, already turned onto the next one.";
            saveCorner.action = this::onSaveAtCorner;
        }

        WButton cancel = (WButton)saveRow.add(this.theme.button("Cancel")).expandX().widget();
        cancel.action = this::onClose;
    }

    private WTextBox[] coordRow(WTable table, String name, String tooltip, int x, int z) {
        ((WLabel)table.add(this.theme.label(name)).widget()).tooltip = tooltip;
        ((WLabel)table.add(this.theme.label("X")).widget()).color = this.theme.textSecondaryColor();
        WTextBox xBox = (WTextBox)table.add(this.theme.textBox(String.valueOf(x), this::filterNumeric)).expandCellX().widget();
        xBox.minWidth = 55.0;
        xBox.tooltip = tooltip;
        ((WLabel)table.add(this.theme.label("Z")).widget()).color = this.theme.textSecondaryColor();
        WTextBox zBox = (WTextBox)table.add(this.theme.textBox(String.valueOf(z), this::filterNumeric)).expandCellX().widget();
        zBox.minWidth = 55.0;
        zBox.tooltip = tooltip;
        return new WTextBox[]{xBox, zBox};
    }

    private WIntEdit paramRow(WTable table, String name, String tooltip, WIntEdit edit) {
        ((WLabel)table.add(this.theme.label(name)).widget()).tooltip = tooltip;
        ((WIntEdit)table.add(edit).expandCellX().widget()).tooltip = tooltip;
        table.row();
        return edit;
    }

    private boolean isSpiral() {
        return this.mode == AreaLoaderModes.Spiral || this.mode == AreaLoaderModes.SpiralCircle;
    }

    private String hint() {
        return switch (this.mode) {
            case Spiral -> "Origin is the first corner the spiral was started from, Resume is where you want to carry on. The path gap has to match the run you are recovering.";
            case SpiralCircle -> "Origin is the centre the circle spiral grew out of. The loop you are on is worked out from your distance to it, so origin and path gap have to be exact.";
            case Rectangle -> "Origin and End are the two opposite corners of the rectangle, Resume is anywhere inside it.";
            case ZigZag -> "Origin is where the zigzag started. Leg length, row gap and heading have to match the original run.";
        };
    }

    private String originTooltip() {
        return switch (this.mode) {
            case Spiral -> "The first corner of the spiral, not where you are now.";
            case SpiralCircle -> "The centre the circle spiral was started from.";
            case Rectangle -> "The corner the rectangle was started from.";
            case ZigZag -> "The position the zigzag was started from.";
        };
    }

    private void loadOrigin() {
        JsonObject saved = this.newMode(this.mode).readSavedJson();
        BlockPos origin = this.isSpiral() ? this.readPos(saved, "spiralOrigin") : null;
        if (origin == null) {
            origin = this.readPos(saved, "initialPos");
        }

        BlockPos end = this.readPos(saved, "targetPos");
        if (this.mode == AreaLoaderModes.Rectangle) {
            if (origin == null) {
                origin = (BlockPos)this.searchArea.startPos.get();
            }

            if (end == null) {
                end = (BlockPos)this.searchArea.targetPos.get();
            }
        }

        this.originX = origin != null ? origin.getX() : 0;
        this.originZ = origin != null ? origin.getZ() : 0;
        this.endX = end != null ? end.getX() : 0;
        this.endZ = end != null ? end.getZ() : 0;
        if (origin != null) {
            this.setStatus(Lang.f("Origin filled in from the saved %s run. Check it before saving.", Lang.value(this.mode)), null);
        } else {
            this.setStatus(Lang.f("No saved %s run here, so fill the origin in yourself.", Lang.value(this.mode)), WARN_COLOR);
        }
    }

    private BlockPos readPos(JsonObject saved, String key) {
        if (saved == null) {
            return null;
        } else {
            JsonElement element = saved.get(key);
            if (element != null && !element.isJsonNull()) {
                try {
                    return (BlockPos)AreaLoaderMode.GSON.fromJson(element, BlockPos.class);
                } catch (Exception var5) {
                    return null;
                }
            } else {
                return null;
            }
        }
    }

    private AreaLoaderMode newMode(AreaLoaderModes type) {
        return (AreaLoaderMode)(switch (type) {
            case Spiral -> new Spiral();
            case SpiralCircle -> new SpiralCircle();
            case Rectangle -> new Rectangle();
            case ZigZag -> new ZigZag();
        });
    }

    private void setStatus(String text, Color color) {
        this.status = text;
        this.statusColor = color;
        if (this.statusLabel != null) {
            this.statusLabel.set(text);
            this.statusLabel.color = color != null ? color : this.theme.textSecondaryColor();
        }
    }

    private boolean filterNumeric(String text, char c) {
        return Character.isDigit(c) || c == '-' && text.isEmpty();
    }

    private int parseCoord(WTextBox textBox, int defaultValue) {
        try {
            String text = textBox.get().trim();
            return !text.isEmpty() && !text.equals("-") ? Integer.parseInt(text) : defaultValue;
        } catch (NumberFormatException var4) {
            return defaultValue;
        }
    }

    private void pull() {
        if (this.originXBox != null) {
            this.originX = this.parseCoord(this.originXBox, this.originX);
        }

        if (this.originZBox != null) {
            this.originZ = this.parseCoord(this.originZBox, this.originZ);
        }

        if (this.endXBox != null) {
            this.endX = this.parseCoord(this.endXBox, this.endX);
        }

        if (this.endZBox != null) {
            this.endZ = this.parseCoord(this.endZBox, this.endZ);
        }

        if (this.resumeXBox != null) {
            this.resumeX = this.parseCoord(this.resumeXBox, this.resumeX);
        }

        if (this.resumeZBox != null) {
            this.resumeZ = this.parseCoord(this.resumeZBox, this.resumeZ);
        }

        if (this.gapEdit != null) {
            this.gap = this.clamped(this.gapEdit, 1, 100);
        }

        if (this.zigzagLegEdit != null) {
            this.zigzagLeg = this.clamped(this.zigzagLegEdit, 100, 100000);
        }

        if (this.zigzagRowEdit != null) {
            this.zigzagRow = this.clamped(this.zigzagRowEdit, 16, 1000);
        }

        if (this.headingDropdown != null) {
            this.heading = (AreaRecoveryScreen.CardinalDirection)this.headingDropdown.get();
        }
    }

    private int clamped(WIntEdit edit, int min, int max) {
        int value = Math.max(min, Math.min(max, edit.get()));
        if (value != edit.get()) {
            edit.set(value);
        }

        return value;
    }

    private int blockGap() {
        return 16 * this.gap;
    }

    private void onCheck() {
        this.pull();
        switch (this.mode) {
            case Spiral:
                Spiral spiral = new Spiral();
                this.reportOffPath(
                    spiral.snapToNearestCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap()),
                    spiral.snapToNextCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap())
                );
                break;
            case SpiralCircle:
                SpiralCircle circle = new SpiralCircle();
                this.reportOffPath(
                    circle.snapToNearestCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap()),
                    circle.snapToNextCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap())
                );
                break;
            case Rectangle:
                this.checkRectangle();
                break;
            case ZigZag:
                this.checkZigZag();
        }
    }

    private void reportOffPath(int[] projected, int[] corner) {
        if (projected == null) {
            this.setStatus("Could not work the path out. Check the origin and the path gap.", BAD_COLOR);
        } else {
            double off = Math.hypot(projected[0] - this.resumeX, projected[1] - this.resumeZ);
            String next = corner != null ? Lang.f(" Next corner at %d %d.", corner[0], corner[1]) : "";
            if (off <= this.blockGap() / 2.0) {
                this.setStatus(Lang.f("On the path, %.0f blocks off.%s", off, next), OK_COLOR);
            } else if (off <= this.blockGap() * 2.0) {
                this.setStatus(Lang.f("%.0f blocks off the path: close enough to save, it snaps you on.%s", off, next), WARN_COLOR);
            } else {
                this.setStatus(Lang.f("%.0f blocks off the path, too far to save. The origin or the path gap is wrong.", off), BAD_COLOR);
            }
        }
    }

    private void checkRectangle() {
        int minX = Math.min(this.originX, this.endX);
        int maxX = Math.max(this.originX, this.endX);
        int minZ = Math.min(this.originZ, this.endZ);
        int maxZ = Math.max(this.originZ, this.endZ);
        boolean inside = this.resumeX >= minX - this.blockGap()
            && this.resumeX <= maxX + this.blockGap()
            && this.resumeZ >= minZ - this.blockGap()
            && this.resumeZ <= maxZ + this.blockGap();
        if (!inside) {
            this.setStatus(Lang.f("Outside the rectangle X %d to %d, Z %d to %d.", minX, maxX, minZ, maxZ), BAD_COLOR);
        } else {
            boolean goingPositiveZ = this.originZ < this.endZ;
            int zProgress = goingPositiveZ ? this.resumeZ - this.originZ : this.originZ - this.resumeZ;
            int rowIndex = zProgress / this.blockGap();
            int rowZ = this.originZ + (goingPositiveZ ? 1 : -1) * rowIndex * this.blockGap();
            boolean headingEast = this.originX < this.endX == (rowIndex % 2 == 0);
            this.setStatus(
                Lang.f("Inside the rectangle, row %d at Z %d, heading %s.", rowIndex, rowZ, headingEast ? Lang.tr("east") : Lang.tr("west")), OK_COLOR
            );
        }
    }

    private void checkZigZag() {
        boolean mainIsNS = this.mainIsNorthSouth();
        int mainProgress = mainIsNS ? Math.abs(this.resumeZ - this.originZ) : Math.abs(this.resumeX - this.originX);
        int sideProgress = mainIsNS ? Math.abs(this.resumeX - this.originX) : Math.abs(this.resumeZ - this.originZ);
        int legsCompleted = sideProgress / this.zigzagRow;
        int intoLeg = mainProgress % this.zigzagLeg;
        this.setStatus(
            Lang.f("About %d legs done, %d of %d blocks into this one, heading %s.", legsCompleted, intoLeg, this.zigzagLeg, Lang.value(this.heading)),
            OK_COLOR
        );
    }

    private boolean mainIsNorthSouth() {
        float yaw = AreaLoaderMode.normalizeYaw(this.heading.yaw);
        return yaw >= 315.0F || yaw < 45.0F || yaw >= 135.0F && yaw < 225.0F;
    }

    private void onSnap() {
        this.pull();

        int[] snapped = switch (this.mode) {
            case Spiral -> new Spiral().snapToNearestCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap());
            case SpiralCircle -> new SpiralCircle().snapToNearestCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap());
            case Rectangle -> this.snapRectangle();
            case ZigZag -> this.snapZigZag();
        };
        if (snapped == null) {
            this.setStatus("Could not work the path out. Check the origin and the path gap.", BAD_COLOR);
        } else {
            double moved = Math.hypot(snapped[0] - this.resumeX, snapped[1] - this.resumeZ);
            this.resumeX = snapped[0];
            this.resumeZ = snapped[1];
            this.resumeXBox.set(String.valueOf(this.resumeX));
            this.resumeZBox.set(String.valueOf(this.resumeZ));
            this.setStatus(Lang.f("Resume moved %.0f blocks onto the path, to %d %d.", moved, this.resumeX, this.resumeZ), OK_COLOR);
        }
    }

    private int[] snapRectangle() {
        boolean goingPositiveZ = this.originZ < this.endZ;
        int zProgress = goingPositiveZ ? this.resumeZ - this.originZ : this.originZ - this.resumeZ;
        int rowIndex = Math.round((float)zProgress / this.blockGap());
        int snappedZ = this.originZ + (goingPositiveZ ? 1 : -1) * rowIndex * this.blockGap();
        int snappedX = Math.max(Math.min(this.originX, this.endX), Math.min(Math.max(this.originX, this.endX), this.resumeX));
        return new int[]{snappedX, snappedZ};
    }

    private int[] snapZigZag() {
        if (this.mainIsNorthSouth()) {
            int rows = Math.round((float)(this.resumeX - this.originX) / this.zigzagRow);
            return new int[]{this.originX + rows * this.zigzagRow, this.resumeZ};
        } else {
            int rows = Math.round((float)(this.resumeZ - this.originZ) / this.zigzagRow);
            return new int[]{this.resumeX, this.originZ + rows * this.zigzagRow};
        }
    }

    private void onSave() {
        this.pull();
        boolean wasActive = this.disableModuleForApply();

        boolean saved = switch (this.mode) {
            case Spiral -> new Spiral().validateManualCoordinates(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap(), true);
            case SpiralCircle -> new SpiralCircle().validateManualCoordinates(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap(), true);
            case Rectangle -> this.saveRectangle();
            case ZigZag -> this.saveZigZag();
        };
        if (!saved) {
            this.setStatus(Lang.tr("Nothing was saved, the reason is in chat.") + (wasActive ? Lang.tr(" AreaLoader was switched off.") : ""), BAD_COLOR);
        } else {
            this.persistSettings();
            ChatUtils.info("Recovery state saved. Go to %d %d and enable AreaLoader.", new Object[]{this.resumeX, this.resumeZ});
            this.onClose();
        }
    }

    private void onSaveAtCorner() {
        this.pull();
        boolean wasActive = this.disableModuleForApply();
        int[] corner = this.mode == AreaLoaderModes.SpiralCircle
            ? new SpiralCircle().snapToNextCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap())
            : new Spiral().snapToNextCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap());
        boolean saved = this.mode == AreaLoaderModes.SpiralCircle
            ? new SpiralCircle().applyFromNextCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap())
            : new Spiral().applyFromNextCorner(this.originX, this.originZ, this.resumeX, this.resumeZ, this.blockGap());
        if (!saved) {
            this.setStatus(Lang.tr("Nothing was saved, the reason is in chat.") + (wasActive ? Lang.tr(" AreaLoader was switched off.") : ""), BAD_COLOR);
        } else {
            this.persistSettings();
            if (corner != null) {
                ChatUtils.info("Recovery state saved. Go to %d %d and enable AreaLoader.", new Object[]{corner[0], corner[1]});
            } else {
                ChatUtils.info("Recovery state saved. Go to the corner and enable AreaLoader.", new Object[0]);
            }

            this.onClose();
        }
    }

    private void persistSettings() {
        this.searchArea.chunkLoadMode.set(this.mode);
        if (this.mode == AreaLoaderModes.ZigZag) {
            this.searchArea.zigzagLegLength.set(this.zigzagLeg);
            this.searchArea.zigzagRowGap.set(this.zigzagRow);
        } else {
            this.searchArea.rowGap.set(this.gap);
        }

        if (this.mode == AreaLoaderModes.Rectangle) {
            this.searchArea.startPos.set(new BlockPos(this.originX, 64, this.originZ));
            this.searchArea.targetPos.set(new BlockPos(this.endX, 64, this.endZ));
        }
    }

    private boolean disableModuleForApply() {
        if (!this.searchArea.isActive()) {
            return false;
        } else {
            this.searchArea.toggle();
            return true;
        }
    }

    private boolean saveRectangle() {
        boolean goingPositiveZ = this.originZ < this.endZ;
        int zProgress = goingPositiveZ ? this.resumeZ - this.originZ : this.originZ - this.resumeZ;
        int rowIndex = Math.round((float)zProgress / this.blockGap());
        int lastCompleteRowZ = this.originZ + (goingPositiveZ ? 1 : -1) * rowIndex * this.blockGap();
        boolean headingEast = this.originX < this.endX == (rowIndex % 2 == 0);
        int rowEndX = headingEast ? Math.max(this.originX, this.endX) : Math.min(this.originX, this.endX);
        boolean atRowEnd = Math.abs(this.resumeX - rowEndX) < this.blockGap() / 2;
        boolean mainPath = !atRowEnd;
        float yaw = atRowEnd ? (goingPositiveZ ? 0.0F : 180.0F) : (headingEast ? -90.0F : 90.0F);
        Rectangle.PathingDataRectangle pd = new Rectangle.PathingDataRectangle(
            new BlockPos(this.originX, 64, this.originZ),
            new BlockPos(this.endX, 64, this.endZ),
            new BlockPos(this.resumeX, 64, this.resumeZ),
            yaw,
            mainPath,
            lastCompleteRowZ
        );
        return new Rectangle().writeState(pd);
    }

    private boolean saveZigZag() {
        float mainYaw = this.heading.yaw;
        int sideProgress = this.mainIsNorthSouth() ? Math.abs(this.resumeX - this.originX) : Math.abs(this.resumeZ - this.originZ);
        int legsCompleted = sideProgress / this.zigzagRow;
        boolean goingForward = legsCompleted % 2 == 0;
        ZigZag.PathingDataZigZag pd = new ZigZag.PathingDataZigZag(
            new BlockPos(this.originX, 64, this.originZ),
            new BlockPos(this.resumeX, 64, this.resumeZ),
            goingForward ? mainYaw : AreaLoaderMode.normalizeYaw(mainYaw + 180.0F),
            mainYaw,
            AreaLoaderMode.normalizeYaw(mainYaw + 90.0F),
            goingForward,
            true,
            legsCompleted
        );
        pd.legStartPos = ZigZag.legStart(
            pd.initialPos, mainYaw, AreaLoaderMode.normalizeYaw(mainYaw + 90.0F), legsCompleted, goingForward, this.zigzagLeg, this.zigzagRow
        );
        return new ZigZag().writeState(pd);
    }

    public static enum CardinalDirection {
        NORTH(180.0F, "North (-Z)"),
        SOUTH(0.0F, "South (+Z)"),
        EAST(270.0F, "East (+X)"),
        WEST(90.0F, "West (-X)");

        public final float yaw;
        private final String title;

        private CardinalDirection(float yaw, String title) {
            this.yaw = yaw;
            this.title = title;
        }

        @Override
        public String toString() {
            return this.title;
        }
    }
}
