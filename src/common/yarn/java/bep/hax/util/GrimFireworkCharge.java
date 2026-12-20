package bep.hax.util;

import bep.hax.mixin.accessor.FireworkRocketEntityAccessor;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.System;
import meteordevelopment.meteorclient.systems.Systems;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.World;
import net.minecraft.network.packet.s2c.play.EntitiesDestroyS2CPacket;
import net.minecraft.registry.RegistryKey;

public class GrimFireworkCharge extends System<GrimFireworkCharge> {
    private RegistryKey<World> lastDimension;
    private boolean fireworkLastTick;
    private int fireworkIdLastTick = -1;
    private boolean charged;
    private int staleRocketId = -1;

    public GrimFireworkCharge() {
        super("grim-firework-charge");
    }

    public static GrimFireworkCharge get() {
        return (GrimFireworkCharge)Systems.get(GrimFireworkCharge.class);
    }

    public boolean isCharged() {
        return this.charged;
    }

    public int staleRocketId() {
        return this.staleRocketId;
    }

    public void reset() {
        this.charged = false;
        this.staleRocketId = -1;
        this.fireworkLastTick = false;
        this.fireworkIdLastTick = -1;
        this.lastDimension = null;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            RegistryKey<World> dim = MeteorClient.mc.world.getRegistryKey();
            boolean worldChanged = this.lastDimension != null && !dim.equals(this.lastDimension);
            if (worldChanged && this.fireworkLastTick) {
                this.charged = true;
                this.staleRocketId = this.fireworkIdLastTick;
            }

            FireworkRocketEntity attached = MeteorClient.mc.player.isGliding() ? this.findAttachedRocket() : null;
            this.fireworkLastTick = attached != null;
            this.fireworkIdLastTick = attached == null ? -1 : attached.getId();
            this.lastDimension = dim;
        } else {
            this.lastDimension = null;
            this.fireworkLastTick = false;
            this.fireworkIdLastTick = -1;
        }
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (this.charged && !event.isCancelled()) {
            if (event.packet instanceof EntitiesDestroyS2CPacket destroy && destroy.getEntityIds().contains(this.staleRocketId)) {
                this.charged = false;
                this.staleRocketId = -1;
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.reset();
    }

    private FireworkRocketEntity findAttachedRocket() {
        for (Entity entity : MeteorClient.mc.world.getEntities()) {
            if (entity instanceof FireworkRocketEntity firework
                && firework.isAlive()
                && ((FireworkRocketEntityAccessor)firework).getAttachedToEntity() == MeteorClient.mc.player) {
                return firework;
            }
        }

        return null;
    }
}
