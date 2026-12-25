package bep.hax.modules.macro;

import bep.hax.util.BepCompat;
import bep.hax.util.ContainerGeometry;
import bep.hax.util.InventoryManager;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;

final class MacroMenuTracker {
    private AbstractContainerMenu menu;
    private MacroMenuIdentity identity;
    private final MacroMenuIdentity.Opening opening = new MacroMenuIdentity.Opening();
    private int session;
    private String lastEntitySource;
    private int lastEntityAge = -1;

    MacroMenuTracker() {
    }

    static boolean affectsMenu(Packet<?> packet) {
        return packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundInteractPacket interact && !((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)interact).isAttackPacket()
            || packet instanceof ServerboundContainerClosePacket
            || packet instanceof ServerboundContainerClickPacket
            || packet instanceof ServerboundContainerButtonClickPacket
            || packet instanceof ServerboundRenameItemPacket
            || packet instanceof ServerboundSelectTradePacket;
    }

    void tick() {
        this.opening.tick();
    }

    void onSent(Packet<?> packet) {
        if (packet instanceof ServerboundContainerClosePacket) {
            this.clear();
        } else if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            String source;
            if (packet instanceof ServerboundUseItemOnPacket use) {
                BlockPos hit = BepCompat.hitResult(use).getBlockPos();
                BlockState state = MeteorClient.mc.level.getBlockState(hit);
                if (state.getMenuProvider(MeteorClient.mc.level, hit) == null && !(state.getBlock() instanceof EnderChestBlock)) {
                    return;
                }

                BlockPos pos = ContainerGeometry.canonical(MeteorClient.mc.level, hit);
                source = MeteorClient.mc.level.dimension().identifier()
                    + ":block:"
                    + pos.getX()
                    + ":"
                    + pos.getY()
                    + ":"
                    + pos.getZ();
            } else {
                if (!(packet instanceof ServerboundInteractPacket interact)) {
                    return;
                }

                if (((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)interact).isAttackPacket()) {
                    return;
                }

                Entity entity = MeteorClient.mc.level.getEntity(((InventoryManager.IPlayerInteractEntityC2SPacket)(Object)interact).getTargetEntityId());
                source = entity == null ? null : MeteorClient.mc.level.dimension().identifier() + ":entity:" + entity.getStringUUID();
                if (source != null && source.equals(this.lastEntitySource) && MeteorClient.mc.player.tickCount == this.lastEntityAge) {
                    return;
                }

                this.lastEntitySource = source;
                this.lastEntityAge = MeteorClient.mc.player.tickCount;
            }

            this.opening.arm(source);
        }
    }

    void onScreen(Screen screen) {
        if (screen instanceof AbstractContainerScreen<?> container && MeteorClient.mc.player != null) {
            AbstractContainerMenu opened = container.getMenu();
            if (opened != this.menu) {
                String pendingSource = this.opening.consume();
                String source = opened == MeteorClient.mc.player.inventoryMenu ? "player-inventory" : pendingSource;
                this.menu = opened;
                this.identity = new MacroMenuIdentity(
                    ++this.session,
                    screen.getClass().getSimpleName(),
                    this.menu.getClass().getSimpleName(),
                    screen.getTitle().getString(),
                    this.menu.slots.size(),
                    source
                );
            }
        } else {
            this.clear();
        }
    }

    MacroMenuIdentity current() {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.gui.screen() instanceof AbstractContainerScreen<?> screen
            && screen.getMenu() == MeteorClient.mc.player.containerMenu) {
            if (screen.getMenu() != this.menu) {
                this.onScreen(screen);
            }

            return this.identity;
        } else {
            return null;
        }
    }

    void clear() {
        this.menu = null;
        this.identity = null;
        this.opening.clear();
    }
}
