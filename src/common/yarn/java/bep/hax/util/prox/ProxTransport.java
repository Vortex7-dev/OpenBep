package bep.hax.util.prox;

import bep.hax.util.LogUtil;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.network.packet.s2c.play.BlockBreakingProgressS2CPacket;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;

public class ProxTransport {
    public static final BlockPos[] ALL_OFFSETS = createAllOffsets();
    private static final Map<BlockPos, Integer> OFFSET_LOOKUP = createOffsetLookup();
    private static final int PDU_BITS = MathHelper.floor(Math.log(ALL_OFFSETS.length) / Math.log(2.0));
    private static final int MAX_USABLE_PDU = 1 << PDU_BITS;
    private static final int[] MAGIC_PDUS = new int[]{ALL_OFFSETS.length - 1, ALL_OFFSETS.length - 19};
    private static final int PACKET_ID_BITS = 6;
    public static final int MAX_PACKET_BYTES = 2048;
    private static final int MAX_DISPATCHES_PER_SECOND = 20;
    private static final long READER_STALE_MS = 3000L;
    private static final int MAX_READERS = 128;
    private static final int MAX_PENDING_BURSTS = 8;
    private static ProxTransport instance;
    private final Map<Integer, List<ProxTransport.Handler>> handlers = new ConcurrentHashMap<>();
    private final Map<Integer, ProxTransport.Reader> readers = new HashMap<>();
    private final ArrayDeque<List<Integer>> pending = new ArrayDeque<>();
    private final ProxTransport.DigMirror digs = new ProxTransport.DigMirror();
    private Object digLevel;
    private boolean flushing;
    private Object readerLevel;
    private int cleanupTicks = 0;

    private ProxTransport() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    public static ProxTransport getInstance() {
        if (instance == null) {
            instance = new ProxTransport();
        }

        return instance;
    }

    public static int pack(int vendorId, int packetId) {
        return vendorId << 6 | packetId;
    }

    public void register(int vendorId, int packetId, ProxTransport.Handler handler) {
        this.handlers.computeIfAbsent(pack(vendorId, packetId), k -> new CopyOnWriteArrayList<>()).add(handler);
    }

    public void unregister(int vendorId, int packetId, ProxTransport.Handler handler) {
        int packed = pack(vendorId, packetId);
        List<ProxTransport.Handler> list = this.handlers.get(packed);
        if (list != null) {
            list.remove(handler);
            if (list.isEmpty()) {
                this.handlers.remove(packed, list);
            }
        }
    }

    public int send(int vendorId, int packetId, byte[] data) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.getNetworkHandler() != null) {
            if (data == null || data.length > 2048) {
                return -1;
            } else if (this.pending.size() >= 8) {
                return -1;
            } else {
                List<Integer> pdus = encode(vendorId, packetId, data);
                this.pending.add(pdus);
                return pdus.size();
            }
        } else {
            return -1;
        }
    }

    public void flush() {
        if (!this.pending.isEmpty()) {
            if (MeteorClient.mc.player != null && MeteorClient.mc.getNetworkHandler() != null) {
                if (!this.digs.open() && (MeteorClient.mc.interactionManager == null || !MeteorClient.mc.interactionManager.isBreakingBlock())) {
                    Vec3d eye = MeteorClient.mc.player.getEyePos();
                    BlockPos eyeBase = new BlockPos(
                        MathHelper.floor(eye.x), MathHelper.floor(eye.y), MathHelper.floor(eye.z)
                    );
                    this.flushing = true;

                    try {
                        for (List<Integer> pdus : this.pending) {
                            for (int pdu : pdus) {
                                BlockPos pos = eyeBase.add(ALL_OFFSETS[pdu]);
                                MeteorClient.mc.player.networkHandler.sendPacket(new PlayerActionC2SPacket(Action.ABORT_DESTROY_BLOCK, pos, Direction.DOWN));
                            }
                        }
                    } finally {
                        this.flushing = false;
                    }

                    this.pending.clear();
                }
            } else {
                this.pending.clear();
            }
        }
    }

    @EventHandler
    private void onSent(Sent event) {
        if (event.packet instanceof PlayerActionC2SPacket packet) {
            if (!MeteorClient.mc.isOnThread()) {
                MeteorClient.mc.execute(() -> this.onSent(event));
            } else if (!this.flushing
                && MeteorClient.mc.world != null
                && MeteorClient.mc.player != null
                && MeteorClient.mc.getNetworkHandler() != null
                && event.connection == MeteorClient.mc.getNetworkHandler().getConnection()) {
                switch (packet.getAction()) {
                    case START_DESTROY_BLOCK:
                        BlockState state = MeteorClient.mc.world.getBlockState(packet.getPos());
                        this.digs
                            .start(
                                state.isAir()
                                    || state.calcBlockBreakingDelta(MeteorClient.mc.player, MeteorClient.mc.world, packet.getPos()) >= 1.0F
                            );
                        break;
                    case STOP_DESTROY_BLOCK:
                    case ABORT_DESTROY_BLOCK:
                        this.digs.close();
                        break;
                    default:
                        return;
                }

                this.digLevel = MeteorClient.mc.world;
            }
        }
    }

    public static int packetCount(int dataLength) {
        int bits = (5 + dataLength) * 8;
        return MAGIC_PDUS.length + (bits + PDU_BITS - 1) / PDU_BITS;
    }

    private static List<Integer> encode(int vendorId, int packetId, byte[] data) {
        int length = 2 + data.length;
        byte[] framed = new byte[5 + data.length];
        framed[0] = (byte)(length >> 16 & 0xFF);
        framed[1] = (byte)(length >> 8 & 0xFF);
        framed[2] = (byte)(length & 0xFF);
        int packed = pack(vendorId, packetId);
        framed[3] = (byte)(packed >> 8 & 0xFF);
        framed[4] = (byte)(packed & 0xFF);
        System.arraycopy(data, 0, framed, 5, data.length);
        ArrayList<Integer> pdus = new ArrayList<>(packetCount(data.length));

        for (int magic : MAGIC_PDUS) {
            pdus.add(magic);
        }

        int current = 0;
        int currentBits = 0;

        for (byte b : framed) {
            for (int i = 0; i < 8; i++) {
                current |= (b >>> i & 1) << currentBits;
                if (++currentBits == PDU_BITS) {
                    pdus.add(current);
                    current = 0;
                    currentBits = 0;
                }
            }
        }

        if (currentBits > 0) {
            pdus.add(current);
        }

        return pdus;
    }

    @EventHandler
    private void onPacketReceive(Receive event) {
        if (!this.handlers.isEmpty()) {
            if (event.packet instanceof BlockBreakingProgressS2CPacket packet) {
                if (packet.getProgress() == 255) {
                    int senderId = packet.getEntityId();
                    BlockPos pos = packet.getPos();
                    ClientWorld level = MeteorClient.mc.world;
                    MeteorClient.mc.execute(() -> {
                        if (MeteorClient.mc.world == level) {
                            this.handleAbort(senderId, pos);
                        }
                    });
                }
            }
        }
    }

    private void handleAbort(int senderId, BlockPos pos) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            if (this.readerLevel != MeteorClient.mc.world) {
                this.readers.clear();
                this.readerLevel = MeteorClient.mc.world;
            }

            if (senderId != MeteorClient.mc.player.getId()) {
                Entity entity = MeteorClient.mc.world.getEntityById(senderId);
                if (entity instanceof PlayerEntity) {
                    if (this.readers.size() < 128 || this.readers.containsKey(senderId)) {
                        this.readers.computeIfAbsent(senderId, k -> new ProxTransport.Reader()).handle(senderId, pos);
                    }
                }
            }
        }
    }

    @EventHandler
    private void onTick(Post event) {
        if (this.digLevel != MeteorClient.mc.world) {
            this.digs.close();
            this.digLevel = MeteorClient.mc.world;
        }

        this.digs.tick();
        if (!this.readers.isEmpty()) {
            if (++this.cleanupTicks >= 40) {
                this.cleanupTicks = 0;
                long now = System.currentTimeMillis();
                this.readers.entrySet().removeIf(e -> {
                    if (now - e.getValue().lastReceivedAt > 6000L) {
                        return true;
                    } else {
                        Entity entity = MeteorClient.mc.world != null ? MeteorClient.mc.world.getEntityById(e.getKey()) : null;
                        return !(entity instanceof PlayerEntity) || entity.isRemoved();
                    }
                });
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (!MeteorClient.mc.isOnThread()) {
            MeteorClient.mc.execute(() -> this.onGameLeft(event));
        } else {
            this.readers.clear();
            this.pending.clear();
            this.digs.close();
            this.readerLevel = null;
            this.digLevel = null;
        }
    }

    private void dispatch(int senderId, int packedId, byte[] data) {
        List<ProxTransport.Handler> list = this.handlers.get(packedId);
        if (list != null && !list.isEmpty()) {
            if ((MeteorClient.mc.world != null ? MeteorClient.mc.world.getEntityById(senderId) : null) instanceof PlayerEntity sender) {
                for (ProxTransport.Handler handler : list) {
                    try {
                        handler.onReceived(sender, data);
                    } catch (Exception error) {
                        LogUtil.error("ProxTransport handler failed: " + error);
                    }
                }
            }
        }
    }

    private static BlockPos[] createAllOffsets() {
        List<Vec3d> origins = new ArrayList<>();

        for (int x = 0; x <= 1; x++) {
            for (int y = 0; y <= 1; y++) {
                for (int z = 0; z <= 1; z++) {
                    origins.add(new Vec3d(x, y, z));
                }
            }
        }

        int[] axis = new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6};
        List<BlockPos> offsets = new ArrayList<>();

        for (int x : axis) {
            for (int y : axis) {
                for (int z : axis) {
                    BlockPos offset = new BlockPos(x, y, z);
                    Vec3d center = Vec3d.ofCenter(offset);
                    boolean insideAll = true;

                    for (Vec3d origin : origins) {
                        if (origin.squaredDistanceTo(center) > 36.0) {
                            insideAll = false;
                            break;
                        }
                    }

                    if (insideAll) {
                        offsets.add(offset);
                    }
                }
            }
        }

        return offsets.toArray(new BlockPos[0]);
    }

    private static Map<BlockPos, Integer> createOffsetLookup() {
        Map<BlockPos, Integer> map = new HashMap<>();

        for (int i = 0; i < ALL_OFFSETS.length; i++) {
            map.put(ALL_OFFSETS[i], i);
        }

        return map;
    }

    static final class DigMirror {
        static final int IDLE_TICKS = 100;
        private boolean open;
        private int idleTicks;

        DigMirror() {
        }

        void start(boolean instant) {
            this.open = !instant;
            this.idleTicks = 0;
        }

        void close() {
            this.open = false;
            this.idleTicks = 0;
        }

        void tick() {
            if (this.open && ++this.idleTicks >= 100) {
                this.close();
            }
        }

        boolean open() {
            return this.open;
        }
    }

    public interface Handler {
        void onReceived(PlayerEntity player, byte[] payload);
    }

    private class Reader {
        private static final int PHASE_IDLE = 0;
        private static final int PHASE_MAGIC1 = 1;
        private static final int PHASE_DATA = 2;
        private int phase = 0;
        private BlockPos eyeBase = null;
        private long lastReceivedAt = -1L;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private int currentByte = 0;
        private int currentBits = 0;
        private int expectedLength = -1;
        private int packedId = -1;
        private int dispatchWindowStart = 0;
        private int dispatchCount = 0;

        private Reader() {
        }

        void handle(int senderId, BlockPos pos) {
            long now = System.currentTimeMillis();
            if (this.lastReceivedAt != -1L && now - this.lastReceivedAt > 3000L) {
                this.reset();
            }

            this.lastReceivedAt = now;
            if (this.phase == 1) {
                if (this.pduAt(pos) == ProxTransport.MAGIC_PDUS[1]) {
                    this.phase = 2;
                    this.resetData();
                    return;
                }

                this.phase = 0;
            }

            if (this.phase == 0) {
                this.eyeBase = pos.subtract(ProxTransport.ALL_OFFSETS[ProxTransport.MAGIC_PDUS[0]]);
                this.phase = 1;
            } else {
                int pdu = this.pduAt(pos);
                if (pdu != -1) {
                    if (pdu >= ProxTransport.MAX_USABLE_PDU) {
                        this.reset();
                    } else {
                        this.readPdu(pdu);
                        byte[] buf = null;
                        if (this.expectedLength == -1 && this.bytes.size() >= 3) {
                            buf = this.bytes.toByteArray();
                            this.expectedLength = (buf[0] & 255) << 16 | (buf[1] & 255) << 8 | buf[2] & 255;
                            if (this.expectedLength < 2 || this.expectedLength > 2050) {
                                this.reset();
                                return;
                            }
                        }

                        if (this.expectedLength != -1 && this.packedId == -1 && this.bytes.size() >= 5) {
                            if (buf == null) {
                                buf = this.bytes.toByteArray();
                            }

                            this.packedId = (buf[3] & 255) << 8 | buf[4] & 255;
                        }

                        if (this.expectedLength != -1 && this.packedId != -1 && this.bytes.size() >= 3 + this.expectedLength) {
                            if (buf == null) {
                                buf = this.bytes.toByteArray();
                            }

                            byte[] data = Arrays.copyOfRange(buf, 5, 3 + this.expectedLength);
                            int id = this.packedId;
                            this.reset();
                            if (this.allowDispatch()) {
                                ProxTransport.this.dispatch(senderId, id, data);
                            }
                        }
                    }
                }
            }
        }

        private boolean allowDispatch() {
            int second = (int)(System.currentTimeMillis() / 1000L);
            if (second != this.dispatchWindowStart) {
                this.dispatchWindowStart = second;
                this.dispatchCount = 0;
            }

            return ++this.dispatchCount <= 20;
        }

        private void readPdu(int pdu) {
            for (int i = 0; i < ProxTransport.PDU_BITS; i++) {
                this.currentByte = this.currentByte | (pdu >>> i & 1) << this.currentBits;
                if (++this.currentBits == 8) {
                    this.bytes.write(this.currentByte);
                    this.currentByte = 0;
                    this.currentBits = 0;
                }
            }
        }

        private int pduAt(BlockPos pos) {
            if (this.eyeBase == null) {
                return -1;
            } else {
                Integer index = ProxTransport.OFFSET_LOOKUP.get(pos.subtract(this.eyeBase));
                return index == null ? -1 : index;
            }
        }

        private void resetData() {
            this.bytes.reset();
            this.currentByte = 0;
            this.currentBits = 0;
            this.expectedLength = -1;
            this.packedId = -1;
        }

        private void reset() {
            this.phase = 0;
            this.eyeBase = null;
            this.resetData();
        }
    }
}
