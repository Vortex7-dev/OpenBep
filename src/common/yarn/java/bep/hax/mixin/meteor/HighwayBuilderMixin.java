package bep.hax.mixin.meteor;

import bep.hax.accessor.IHighwayBuilder;
import bep.hax.modules.BepMine;
import bep.hax.util.BaritoneHelper;
import bep.hax.util.BepCompat;
import bep.hax.util.HighwayBaritoneDriver;
import bep.hax.util.HighwayBuilderConfigHolder;
import bep.hax.util.HighwayCentering;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.lang.reflect.Field;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.HighwayBuilder;
import meteordevelopment.meteorclient.systems.modules.world.HighwayBuilder.DoubleMineBlock;
import meteordevelopment.meteorclient.utils.misc.HorizontalDirection;
import meteordevelopment.meteorclient.utils.misc.MBlockPos;
import meteordevelopment.meteorclient.utils.player.CustomPlayerInput;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.Hand;
import net.minecraft.world.GameMode;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {HighwayBuilder.class},
    remap = false
)
public abstract class HighwayBuilderMixin implements IHighwayBuilder {
    @Shadow
    public Vec3d start;
    @Shadow
    private HorizontalDirection dir;
    @Shadow
    private boolean suspended;
    @Shadow
    private SettingGroup sgPaving;
    @Shadow
    private int placeTimer;
    @Shadow
    private CustomPlayerInput input;
    @Shadow
    private Input prevInput;
    @Shadow
    @Final
    private Setting<Integer> width;
    @Shadow
    public DoubleMineBlock normalMining;
    @Shadow
    public DoubleMineBlock packetMining;
    @Unique
    private boolean bephax$onPath = false;
    @Unique
    private boolean bephax$pavingPlace = false;
    @Unique
    private boolean bephax$advancing = false;
    @Unique
    private boolean bephax$centerOrReLevel = false;
    @Unique
    private boolean bephax$baritoneEngaged = false;
    @Unique
    private int bephax$headX;
    @Unique
    private int bephax$headY;
    @Unique
    private int bephax$headZ;
    @Unique
    private Setting<Boolean> bephax$baritoneMovement;
    @Unique
    private boolean bephax$stateTicked;
    @Unique
    private CustomPlayerInput bephax$steeredInput;
    @Unique
    private PlayerInput bephax$beforeSteering;
    @Unique
    private PlayerInput bephax$steeredKeys;
    @Unique
    private ClientPlayerEntity bephax$inputOwner;
    @Unique
    private boolean bephax$inputParked;

    public HighwayBuilderMixin() {
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$addPavingSettings(CallbackInfo ci) {
        Setting<Boolean> grimAirPlace = this.sgPaving
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("grim-air-place"))
                            .description(
                                "Place paving blocks with smooth Grim-safe rotation, the shared air-place recipe and per-block confirmation. Off, or with allow-air-place off in the BepHax tab, uses Meteor's placement."
                            ))
                        .defaultValue(true))
                    .build()
            );
        HighwayBuilderConfigHolder.setGrimAirPlaceSetting(grimAirPlace);
        this.bephax$baritoneMovement = ((Module)(Object)this)
            .settings
            .getDefaultGroup()
            .add(
                ((Builder)((Builder)((Builder)new Builder().name("baritone-movement"))
                            .description(
                                "Walk the highway with Baritone instead of Meteor's rigid input movement: follows the centerline and re-paths after knockback. Needs Baritone."
                            ))
                        .defaultValue(true))
                    .build()
            );
        this.bephax$widenWidth();
    }

    @Unique
    private void bephax$widenWidth() {
        if (this.width instanceof IntSetting is) {
            try {
                Field maxF = IntSetting.class.getField("max");
                Field sliderMaxF = IntSetting.class.getField("sliderMax");
                maxF.setAccessible(true);
                sliderMaxF.setAccessible(true);
                maxF.setInt(is, 8);
                sliderMaxF.setInt(is, 8);
            } catch (ReflectiveOperationException var4) {
            }
        }
    }

    @Inject(
        method = {"getWidthLeft"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$widthLeft(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue((Integer)this.width.get() / 2);
    }

    @Inject(
        method = {"getWidthRight"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$widthRight(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(((Integer)this.width.get() - 1) / 2);
    }

    @Inject(
        method = {"onTick"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$gateToSurvival(Pre event, CallbackInfo ci) {
        this.bephax$restoreSteering();
        this.bephax$stateTicked = false;
        if (MeteorClient.mc.player == null || MeteorClient.mc.world == null || MeteorClient.mc.interactionManager == null) {
            this.bephax$pause();
            ci.cancel();
        } else if (!MeteorClient.mc.player.isAlive() && !this.suspended && this.dir != null) {
            ((Module)(Object)this).warning("You died, disabling.", new Object[0]);
            ((Module)(Object)this).toggle();
            ci.cancel();
        } else {
            this.bephax$followPlayer();
            if (MeteorClient.mc.player.isAlive() && MeteorClient.mc.interactionManager.getCurrentGameMode() == GameMode.SURVIVAL) {
                this.bephax$unparkInput();
            } else {
                this.bephax$pause();
                this.bephax$parkInput();
                ci.cancel();
            }
        }
    }

    @Unique
    private void bephax$pause() {
        this.normalMining = null;
        this.packetMining = null;
        if (this.input != null) {
            this.input.stop();
        }

        this.bephax$pauseBaritone();
    }

    @Unique
    private void bephax$followPlayer() {
        ClientPlayerEntity previous = this.bephax$inputOwner;
        this.bephax$inputOwner = MeteorClient.mc.player;
        if (previous != null && previous != MeteorClient.mc.player && !this.suspended && this.input != null) {
            this.bephax$pauseBaritone();
            this.bephax$inputParked = false;
            MeteorClient.mc.player.input = this.input;
        }
    }

    @Unique
    private void bephax$parkInput() {
        if (this.input != null && this.prevInput != null && MeteorClient.mc.player.input == this.input) {
            MeteorClient.mc.player.input = this.prevInput;
            this.bephax$inputParked = true;
        }
    }

    @Unique
    private void bephax$unparkInput() {
        if (this.bephax$inputParked) {
            this.bephax$inputParked = false;
            if (!this.suspended && this.input != null && MeteorClient.mc.player.input == this.prevInput) {
                MeteorClient.mc.player.input = this.input;
            }
        }
    }

    @Inject(
        method = {"onTick"},
        at = {@At(
            value = "INVOKE",
            target = "Lmeteordevelopment/meteorclient/systems/modules/world/HighwayBuilder$State;tick(Lmeteordevelopment/meteorclient/systems/modules/world/HighwayBuilder;)V"
        )},
        require = 1
    )
    private void bephax$beforeStateTick(Pre event, CallbackInfo ci) {
        this.bephax$stateTicked = true;
    }

    @Inject(
        method = {"error"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$preventErrorToggleRecursion(String message, Object[] args, CallbackInfo ci) {
        if (!((Module)(Object)this).isActive()) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"setState(Lmeteordevelopment/meteorclient/systems/modules/world/HighwayBuilder$State;Lmeteordevelopment/meteorclient/systems/modules/world/HighwayBuilder$State;)V"},
        at = {@At("HEAD")}
    )
    private void bephax$trackPathState(@Coerce Enum<?> newState, @Coerce Enum<?> lastState, CallbackInfo ci) {
        String name = newState.name();
        this.bephax$onPath = bephax$isForwardState(name);
        this.bephax$pavingPlace = bephax$isPavingState(name);
        this.bephax$advancing = name.equals("Forward");
        this.bephax$centerOrReLevel = name.equals("Center") || name.equals("ReLevel");
    }

    @Override
    public boolean bephax$isPavingPlace() {
        return this.bephax$pavingPlace;
    }

    @Override
    public void bephax$stallPlacement(int ticks) {
        if (this.placeTimer < ticks) {
            this.placeTimer = ticks;
        }
    }

    @Override
    public boolean bephax$shouldLockLine() {
        return this.bephax$onPath && this.start != null && this.dir != null;
    }

    @Override
    public void bephax$snapToLine(MBlockPos pos) {
        if (this.start != null && this.dir != null) {
            int laneX = MathHelper.floor(this.start.x);
            int laneZ = MathHelper.floor(this.start.z);
            if (!this.dir.diagonal) {
                if (this.dir.offsetX == 0) {
                    pos.x = laneX;
                } else {
                    pos.z = laneZ;
                }
            } else {
                int dx = this.dir.offsetX;
                int dz = this.dir.offsetZ;
                int t = Math.round(((pos.x - laneX) * dx + (pos.z - laneZ) * dz) / 2.0F);
                pos.x = laneX + t * dx;
                pos.z = laneZ + t * dz;
            }
        }
    }

    @WrapWithCondition(
        method = {"tickDoubleMine"},
        at = {@At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;swingHand(Lnet/minecraft/util/Hand;)V",
            remap = true
        )}
    )
    private boolean bephax$skipSwingWhileDelegating(ClientPlayerEntity player, Hand hand) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        return bepMine == null || !bepMine.canDelegateMining();
    }

    @Inject(
        method = {"onTick"},
        at = {@At("RETURN")},
        require = 1
    )
    private void bephax$keepOnLine(Pre event, CallbackInfo ci) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            if (!this.bephax$stateTicked) {
                this.bephax$pauseBaritone();
            } else if (this.bephax$baritoneMovement != null && (Boolean)this.bephax$baritoneMovement.get() && BaritoneHelper.isAvailable()) {
                this.bephax$driveWithBaritone();
            } else {
                if (BaritoneHelper.isAvailable()) {
                    HighwayBaritoneDriver.disengage();
                }

                if (this.bephax$baritoneEngaged) {
                    if (this.input != null) {
                        MeteorClient.mc.player.input = this.input;
                    }

                    this.bephax$baritoneEngaged = false;
                }

                if (!this.suspended
                    && this.bephax$onPath
                    && !this.bephax$centerOrReLevel
                    && this.start != null
                    && this.dir != null
                    && this.input != null
                    && MeteorClient.mc.player.input == this.input) {
                    Vec3d p = BepCompat.pos(MeteorClient.mc.player);
                    Vec3d v = MeteorClient.mc.player.getVelocity();
                    double laneX = Math.floor(this.start.x) + 0.5;
                    double laneZ = Math.floor(this.start.z) + 0.5;
                    HighwayCentering.Keys keys = HighwayCentering.steer(
                        this.dir.offsetX,
                        this.dir.offsetZ,
                        p.x,
                        p.z,
                        v.x,
                        v.z,
                        laneX,
                        laneZ,
                        MeteorClient.mc.player.getYaw(),
                        this.bephax$advancing
                    );
                    if (keys != null) {
                        this.bephax$steeredInput = this.input;
                        this.bephax$beforeSteering = this.input.playerInput;
                        this.input.forward(keys.forward() > 0);
                        this.input.backward(keys.forward() < 0);
                        this.input.left(keys.sideways() > 0);
                        this.input.right(keys.sideways() < 0);
                        this.input.sprint(false);
                        this.input.sneak(true);
                        this.bephax$steeredKeys = this.input.playerInput;
                    }
                }
            }
        }
    }

    @Unique
    private void bephax$driveWithBaritone() {
        boolean drivable = !this.suspended && this.bephax$onPath && !this.bephax$centerOrReLevel && this.start != null && this.dir != null;
        if (!drivable) {
            this.bephax$pauseBaritone();
        } else {
            double px = MeteorClient.mc.player.getX();
            double pz = MeteorClient.mc.player.getZ();
            int laneX = MathHelper.floor(this.start.x);
            int laneZ = MathHelper.floor(this.start.z);
            int hx;
            int hz;
            if (!this.dir.diagonal) {
                if (this.dir.offsetX == 0) {
                    hx = laneX;
                    hz = MathHelper.floor(pz);
                } else {
                    hx = MathHelper.floor(px);
                    hz = laneZ;
                }
            } else {
                int dx = this.dir.offsetX;
                int dz = this.dir.offsetZ;
                int t = Math.round(((MathHelper.floor(px) - laneX) * dx + (MathHelper.floor(pz) - laneZ) * dz) / 2.0F);
                hx = laneX + t * dx;
                hz = laneZ + t * dz;
            }

            if (this.bephax$advancing || !this.bephax$baritoneEngaged) {
                this.bephax$headX = hx;
                this.bephax$headZ = hz;
                this.bephax$headY = MathHelper.floor(MeteorClient.mc.player.getY());
            }

            this.bephax$baritoneEngaged = true;
            if (this.input != null) {
                this.input.stop();
            }

            HighwayBaritoneDriver.drive(
                this.dir.offsetX, this.dir.offsetZ, this.bephax$advancing, this.bephax$headX, this.bephax$headY, this.bephax$headZ, px, pz
            );
        }
    }

    @Inject(
        method = {"onDeactivate"},
        at = {@At("HEAD")}
    )
    private void bephax$baritoneDeactivate(CallbackInfo ci) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        if (bepMine != null) {
            bepMine.cancelMining(this);
        }

        this.bephax$restoreSteering();
        this.bephax$inputOwner = null;
        this.bephax$inputParked = false;
        if (BaritoneHelper.isAvailable()) {
            HighwayBaritoneDriver.disengage();
        }

        this.bephax$baritoneEngaged = false;
    }

    @Inject(
        method = {"onGameLeave"},
        at = {@At("HEAD")},
        require = 1
    )
    private void bephax$leaveHighwayWorld(GameLeftEvent event, CallbackInfo ci) {
        BepMine bepMine = (BepMine)Modules.get().get(BepMine.class);
        if (bepMine != null) {
            bepMine.cancelMining(this);
        }

        this.bephax$restoreSteering();
        this.bephax$inputOwner = null;
        this.bephax$inputParked = false;
        if (this.input != null) {
            this.input.stop();
        }

        if (BaritoneHelper.isAvailable()) {
            HighwayBaritoneDriver.disengage();
        }

        this.bephax$baritoneEngaged = false;
    }

    @Unique
    private void bephax$pauseBaritone() {
        if (this.bephax$baritoneEngaged) {
            if (BaritoneHelper.isAvailable()) {
                HighwayBaritoneDriver.pause();
            }

            if (MeteorClient.mc.player != null && this.input != null) {
                MeteorClient.mc.player.input = this.input;
            }

            this.bephax$baritoneEngaged = false;
        }
    }

    @Unique
    private void bephax$restoreSteering() {
        if (this.bephax$steeredInput != null && this.bephax$steeredInput.playerInput == this.bephax$steeredKeys) {
            this.bephax$steeredInput.playerInput = this.bephax$beforeSteering;
        }

        this.bephax$steeredInput = null;
        this.bephax$beforeSteering = null;
        this.bephax$steeredKeys = null;
    }

    @Unique
    private static boolean bephax$isForwardState(String name) {
        return switch (name) {
            case "Center", "Forward", "MineFront", "MineFloor", "MineRailings", "MineAboveRailings", "FillLiquids", "PlaceFloor", "PlaceRailings", "PlaceCornerBlock", "ReLevel", "DefuseCrystalTraps" -> true;
            default -> false;
        };
    }

    @Unique
    private static boolean bephax$isPavingState(String name) {
        return switch (name) {
            case "FillLiquids", "PlaceFloor", "PlaceRailings", "PlaceCornerBlock" -> true;
            default -> false;
        };
    }
}
