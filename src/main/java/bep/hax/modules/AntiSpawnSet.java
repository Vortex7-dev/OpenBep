package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.Lang;
import bep.hax.util.MsgUtil;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class AntiSpawnSet extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> blockBeds = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("block-beds")).description("Prevents setting spawn on beds.")).defaultValue(true)).build());
    private final Setting<Boolean> blockAnchors = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("block-anchors")).description("Prevents setting spawn on respawn anchors.")).defaultValue(true))
                .build()
        );
    private final Setting<Boolean> notify = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("notify")).description("Sends a chat message when a spawn set attempt is blocked."))
                    .defaultValue(true))
                .build()
        );

    public AntiSpawnSet() {
        super(Bep.CATEGORY, "anti-spawn-set", "Prevents setting your spawn point on beds or respawn anchors.");
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (this.mc.player != null && this.mc.level != null) {
            InteractionHand hand = this.mc.player.getMainHandItem().isEmpty() ? InteractionHand.MAIN_HAND : event.hand;
            if (this.blocksInteraction(event.result, hand, this.mc.player.getMainHandItem(), this.mc.player.getOffhandItem())) {
                event.cancel();
            }
        }
    }

    public boolean blocksInteraction(BlockHitResult hit, InteractionHand hand, ItemStack mainHand, ItemStack offhand) {
        if (this.isActive() && this.mc.player != null && this.mc.level != null && hand == InteractionHand.MAIN_HAND) {
            if (ScaffoldPlacementRules.suppressesBlockUse(this.mc.player.isSecondaryUseActive(), mainHand.isEmpty(), offhand.isEmpty())) {
                return false;
            } else {
                BlockPos pos = hit.getBlockPos();
                BlockState state = this.mc.level.getBlockState(pos);
                if ((Boolean)this.blockBeds.get() && state.getBlock() instanceof BedBlock) {
                    if ((Boolean)this.notify.get()) {
                        MsgUtil.sendModuleMsg(Lang.tr("Blocked bed spawn set."), this.name);
                    }

                    return true;
                } else if ((Boolean)this.blockAnchors.get()
                    && state.getBlock() instanceof RespawnAnchorBlock
                    && ScaffoldPlacementRules.anchorMaySetSpawn(
                        (Integer)state.getValue(RespawnAnchorBlock.CHARGE),
                        mainHand.is(Items.GLOWSTONE),
                        offhand.is(Items.GLOWSTONE)
                    )) {
                    if ((Boolean)this.notify.get()) {
                        MsgUtil.sendModuleMsg(Lang.tr("Blocked respawn anchor interaction."), this.name);
                    }

                    return true;
                } else {
                    return false;
                }
            }
        } else {
            return false;
        }
    }
}
