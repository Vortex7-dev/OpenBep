package bep.hax.modules.stashsorter;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;

public class StashSorterSelectionHandler {
    private static StashSorterSelectionHandler INSTANCE;
    private boolean selectionClickArmed = true;

    public StashSorterSelectionHandler() {
    }

    public static void init() {
        if (INSTANCE == null) {
            INSTANCE = new StashSorterSelectionHandler();
            MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onInteractBlock(InteractBlockEvent event) {
        StashSorter module = (StashSorter)Modules.get().get(StashSorter.class);
        if (module != null && module.isSelecting()) {
            event.cancel();
            if (event.hand == InteractionHand.MAIN_HAND && this.selectionClickArmed) {
                this.selectionClickArmed = false;
                module.handleBlockSelection(event.result.getBlockPos());
            }
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onStartBreakingBlock(StartBreakingBlockEvent event) {
        StashSorter module = (StashSorter)Modules.get().get(StashSorter.class);
        if (module != null && module.isSelecting()) {
            event.cancel();
            if (this.selectionClickArmed) {
                this.selectionClickArmed = false;
                module.handleBlockSelection(event.blockPos);
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        StashSorter module = (StashSorter)Modules.get().get(StashSorter.class);
        if (module != null) {
            module.cancelSelection();
        }

        this.selectionClickArmed = true;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            StashSorter module = (StashSorter)Modules.get().get(StashSorter.class);
            if (module != null) {
                if (!module.isSelecting()) {
                    this.selectionClickArmed = true;
                } else {
                    if (!MeteorClient.mc.options.keyAttack.isDown() && !MeteorClient.mc.options.keyUse.isDown()) {
                        this.selectionClickArmed = true;
                    }

                    if (MeteorClient.mc.options.keyInventory.consumeClick()) {
                        module.cancelSelection();
                        ChatUtils.info("Area selection cancelled", new Object[0]);
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            StashSorter module = (StashSorter)Modules.get().get(StashSorter.class);
            if (module != null) {
                module.renderWorld(event);
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            StashSorter module = (StashSorter)Modules.get().get(StashSorter.class);
            if (module != null) {
                module.renderOverlayLabels(event);
            }
        }
    }
}
