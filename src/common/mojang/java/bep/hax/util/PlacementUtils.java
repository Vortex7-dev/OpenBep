package bep.hax.util;

import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.util.printer.AirPlaceExecutor;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.properties.Property;

public class PlacementUtils {
    private static final double REACH = 4.5;
    private static final List<Block> RESISTANT_BLOCKS = Arrays.asList(
        Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.ENDER_CHEST, Blocks.RESPAWN_ANCHOR, Blocks.ENCHANTING_TABLE, Blocks.ANVIL
    );

    private static final List<String> FACE_PROPERTIES = Arrays.asList(
        "facing", "axis", "half", "type", "rotation", "face", "attachment", "hinge", "hanging", "orientation", "vertical_direction"
    );

    public PlacementUtils() {
    }

    public static FindItemResult findResistantBlock() {
        for (Block block : RESISTANT_BLOCKS) {
            FindItemResult result = InvUtils.findInHotbar(new Item[]{block.asItem()});
            if (result.found()) {
                return result;
            }
        }

        return InvUtils.findInHotbar(itemStack -> false);
    }

    public static boolean placeBlock(BlockPos pos, boolean rotate, boolean swing, boolean strictDirection) {
        FindItemResult block = findResistantBlock();
        return !block.found() ? false : placeBlock(pos, block, rotate, swing, strictDirection);
    }

    public static boolean placeBlock(BlockPos pos, FindItemResult block, boolean rotate, boolean swing, boolean strictDirection) {
        boolean strict = strictDirection || !BepSettings.allowAirPlace();
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && block.found() && canPlace(pos, strict)) {
            ItemStack stack = block.isOffhand()
                ? MeteorClient.mc.player.getOffhandItem()
                : MeteorClient.mc.player.getInventory().getItem(block.slot());
            if (stack.getItem() instanceof BlockItem item) {
                BlockHitResult hit = getSupportHit(pos, 4.5, item.getBlock());
                if (hit == null) {
                    if (strict) {
                        return false;
                    }

                    hit = getAirPlaceHit(pos, 4.5);
                    if (hit == null) {
                        return false;
                    }
                }

                InteractionHand hand = block.isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                if (hand == InteractionHand.MAIN_HAND && !SwapManager.getInstance().hold(PlacementUtils.class, block.slot(), 35, BepSettings.silentSwap(), 2)) {
                    return false;
                } else {
                    BlockState predicted = item.getBlock().defaultBlockState();
                    BlockHitResult placeHit = hit;
                    ItemStack expected = stack.copy();
                    LocalPlayer player = MeteorClient.mc.player;
                    ClientLevel level = MeteorClient.mc.level;
                    ClientPacketListener connection = MeteorClient.mc.getConnection();
                    BooleanSupplier send = () -> {
                        if (MeteorClient.mc.player == player && MeteorClient.mc.level == level && MeteorClient.mc.getConnection() == connection) {
                            SwapManager swaps = SwapManager.getInstance();
                            ItemStack actual = hand == InteractionHand.OFF_HAND
                                ? MeteorClient.mc.player.getOffhandItem()
                                : (
                                    swaps.isHolding(PlacementUtils.class) && swaps.getServerSlot() == block.slot()
                                        ? MeteorClient.mc.player.getInventory().getItem(block.slot())
                                        : ItemStack.EMPTY
                                );
                            if (actual.isEmpty() || !ItemStack.isSameItemSameComponents(expected, actual)) {
                                return false;
                            } else if (!placeHit.isInside()) {
                                return AirPlaceExecutor.silentPlace(placeHit, pos, predicted, hand, swing);
                            } else if (hand == InteractionHand.OFF_HAND) {
                                BlockHitResult wireHit = new BlockHitResult(placeHit.getLocation(), placeHit.getDirection(), placeHit.getBlockPos(), false);
                                return AirPlaceExecutor.silentPlace(wireHit, pos, predicted, hand, swing);
                            } else {
                                return AirPlaceExecutor.airPlace(placeHit, predicted);
                            }
                        } else {
                            return false;
                        }
                    };
                    if (!rotate) {
                        return send.getAsBoolean();
                    } else {
                        Rotations.rotate(Rotations.getYaw(hit.getLocation()), Rotations.getPitch(hit.getLocation()), 50, send::getAsBoolean);
                        return true;
                    }
                }
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    public static BlockHitResult getAirPlaceHit(BlockPos pos, double reach) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            double minX = pos.getX();
            double minY = pos.getY();
            double minZ = pos.getZ();
            double maxX = minX + 1.0;
            double maxY = minY + 1.0;
            double maxZ = minZ + 1.0;
            double inset = 0.3;
            double reachSq = reach * reach;
            BlockHitResult best = null;
            double bestDist = Double.MAX_VALUE;

            for (Direction side : Direction.values()) {
                boolean visible;
                Vec3 point;
                switch (side) {
                    case DOWN:
                        visible = eye.y < minY;
                        point = new Vec3(clamp(eye.x, minX + inset, maxX - inset), minY, clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    case UP:
                        visible = eye.y > maxY;
                        point = new Vec3(clamp(eye.x, minX + inset, maxX - inset), maxY, clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    case NORTH:
                        visible = eye.z < minZ;
                        point = new Vec3(clamp(eye.x, minX + inset, maxX - inset), clamp(eye.y, minY + inset, maxY - inset), minZ);
                        break;
                    case SOUTH:
                        visible = eye.z > maxZ;
                        point = new Vec3(clamp(eye.x, minX + inset, maxX - inset), clamp(eye.y, minY + inset, maxY - inset), maxZ);
                        break;
                    case WEST:
                        visible = eye.x < minX;
                        point = new Vec3(minX, clamp(eye.y, minY + inset, maxY - inset), clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    case EAST:
                        visible = eye.x > maxX;
                        point = new Vec3(maxX, clamp(eye.y, minY + inset, maxY - inset), clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    default:
                        visible = false;
                        point = null;
                }

                if (visible) {
                    double dist = eye.distanceToSqr(point);
                    if (!(dist > reachSq) && dist < bestDist) {
                        bestDist = dist;
                        best = new BlockHitResult(point, side, pos, true);
                    }
                }
            }

            return best;
        } else {
            return null;
        }
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }

    public static BlockHitResult getSupportHit(BlockPos pos, double reach) {
        return getSupportHit(pos, reach, null);
    }

    /**
     * @param placed the block about to be placed. The held-look preference stands down for a block
     *     whose placed state depends on the clicked face, and for a null block we do not know
     */
    public static BlockHitResult getSupportHit(BlockPos pos, double reach, Block placed) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            BlockHitResult best = null;
            double bestDist = Double.MAX_VALUE;
            BlockHitResult bestAimed = null;
            double bestAimedDist = Double.MAX_VALUE;
            BlockHitResult bestSeen = null;
            double bestSeenDist = Double.MAX_VALUE;
            boolean preferSeen = BepSettings.placeOnHeldLook() && faceIndependent(placed);
            RotationUtils rot = RotationUtils.getInstance();

            List<Direction> strictAllowed = StrictDirection.getMode() == StrictDirection.Mode.OFF ? null : StrictDirection.allowed(pos);

            for (Direction dir : Direction.values()) {
                Direction side = dir.getOpposite();
                if (strictAllowed != null && !strictAllowed.contains(side)) {
                    continue;
                }

                BlockPos neighbor = pos.relative(dir);
                BlockState state = MeteorClient.mc.level.getBlockState(neighbor);
                if (!state.canBeReplaced()
                    && !clickTriggersAction(state.getBlock())
                    && !state.getCollisionShape(MeteorClient.mc.level, neighbor).isEmpty()) {
                    Vec3 normal = Vec3.atLowerCornerOf(side.getUnitVec3i());
                    Vec3 hitVec = Vec3.atCenterOf(neighbor).add(normal.scale(0.5));
                    if (!(eye.subtract(hitVec).dot(normal) <= 0.0)) {
                        double dist = eye.distanceToSqr(hitVec);
                        if (!(dist > reach * reach)) {
                            BlockHitResult hit = new BlockHitResult(hitVec, side, neighbor, false);
                            if (dist < bestDist) {
                                bestDist = dist;
                                best = hit;
                            }

                            if (preferSeen) {
                                float[] aim = RotationUtils.getRotationsTo(eye, hitVec);
                                boolean onAim = Math.abs(Mth.wrapDegrees(aim[0] - rot.getServerYaw())) <= RotationUtils.DEFAULT_ALIGN_EPS
                                    && Math.abs(aim[1] - rot.getServerPitch()) <= RotationUtils.DEFAULT_ALIGN_EPS;
                                if (onAim) {
                                    if (dist < bestAimedDist) {
                                        bestAimedDist = dist;
                                        bestAimed = hit;
                                    }
                                } else if (dist < bestSeenDist && GrimUtils.sentAimHitsBlock(neighbor, reach)) {
                                    bestSeenDist = dist;
                                    bestSeen = hit;
                                }
                            }
                        }
                    }
                }
            }

            return bestAimed != null ? bestAimed : bestSeen != null ? bestSeen : best;
        } else {
            return null;
        }
    }

    static boolean faceIndependent(Block placed) {
        if (placed == null || placed instanceof TorchBlock) {
            return false;
        }

        for (Property<?> property : placed.defaultBlockState().getProperties()) {
            if (FACE_PROPERTIES.contains(property.getName())) {
                return false;
            }
        }

        return true;
    }

    public static boolean clickTriggersAction(Block block) {
        return BlockUtils.isClickable(block)
            || block instanceof RespawnAnchorBlock
            || block instanceof DragonEggBlock
            || block instanceof CakeBlock
            || block instanceof CandleCakeBlock
            || block instanceof FlowerPotBlock
            || block instanceof ComposterBlock
            || block instanceof AbstractCauldronBlock
            || block instanceof DiodeBlock
            || block instanceof LeverBlock
            || block instanceof SweetBerryBushBlock
            || block instanceof CaveVines;
    }

    public static BlockHitResult getBlockHit(BlockPos pos, double reach) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null) {
            Vec3 eye = MeteorClient.mc.player.getEyePosition();
            VoxelShape shape = MeteorClient.mc.level.getBlockState(pos).getShape(MeteorClient.mc.level, pos);
            return getBlockHit(shape, pos, eye, reach);
        } else {
            return null;
        }
    }

    static BlockHitResult getBlockHit(VoxelShape shape, BlockPos pos, Vec3 eye, double reach) {
        BlockHitResult best = null;
        double bestDist = reach * reach;

        for (AABB box : shape.toAabbs()) {
            Vec3 center = box.getCenter().add(Vec3.atLowerCornerOf(pos));
            BlockHitResult hit = shape.clip(eye, center, pos);
            if (hit != null) {
                double dist = eye.distanceToSqr(hit.getLocation());
                if (dist <= bestDist) {
                    bestDist = dist;
                    best = hit;
                }
            }
        }

        return best;
    }

    public static boolean isBreakFaceVisible(BlockPos pos, Direction face) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.level != null && face != null) {
            BlockState state = MeteorClient.mc.level.getBlockState(pos);
            if (!MeteorClient.mc.player.isPassenger() && !state.is(Blocks.REDSTONE_WIRE)) {
                double minEye = Double.MAX_VALUE;
                double maxEye = -Double.MAX_VALUE;

                for (double height : GrimUtils.getPossibleEyeHeights(MeteorClient.mc.player)) {
                    minEye = Math.min(minEye, height);
                    maxEye = Math.max(maxEye, height);
                }

                return isBreakFaceVisible(
                    state.getShape(MeteorClient.mc.level, pos),
                    MeteorClient.mc.player.position().subtract(Vec3.atLowerCornerOf(pos)),
                    minEye,
                    maxEye,
                    face
                );
            } else {
                return true;
            }
        } else {
            return false;
        }
    }

    static boolean isBreakFaceVisible(VoxelShape shape, Vec3 feet, double minEye, double maxEye, Direction face) {
        double minX = 0.0;
        double minY = 0.0;
        double minZ = 0.0;
        double maxX = 1.0;
        double maxY = 1.0;
        double maxZ = 1.0;

        for (AABB box : shape.toAabbs()) {
            minX = Math.max(minX, box.minX);
            minY = Math.max(minY, box.minY);
            minZ = Math.max(minZ, box.minZ);
            maxX = Math.min(maxX, box.maxX);
            maxY = Math.min(maxY, box.maxY);
            maxZ = Math.min(maxZ, box.maxZ);
        }

        double eyeMinY = feet.y + minEye;
        double eyeMaxY = feet.y + maxEye;
        if (feet.x - 1.0E-7 > minX
            && feet.x + 1.0E-7 < maxX
            && feet.z - 1.0E-7 > minZ
            && feet.z + 1.0E-7 < maxZ
            && eyeMaxY - 1.0E-7 > minY
            && eyeMinY + 1.0E-7 < maxY) {
            return true;
        } else {
            return switch (face) {
                case DOWN -> eyeMinY <= minY;
                case UP -> eyeMaxY >= maxY;
                case NORTH -> feet.z <= minZ;
                case SOUTH -> feet.z >= maxZ;
                case WEST -> feet.x <= minX;
                case EAST -> feet.x >= maxX;
                default -> throw new MatchException(null, null);
            };
        }
    }

    public static boolean canPlace(BlockPos pos, boolean strictDirection) {
        if (!MeteorClient.mc.level.getBlockState(pos).canBeReplaced()) {
            return false;
        } else {
            return !MeteorClient.mc.level.isUnobstructed(Blocks.OBSIDIAN.defaultBlockState(), pos, CollisionContext.empty())
                ? false
                : !strictDirection || getPlaceSide(pos) != null;
        }
    }

    public static Direction getPlaceSide(BlockPos pos) {
        if (!MeteorClient.mc.level.getBlockState(pos.below()).canBeReplaced()) {
            return Direction.DOWN;
        } else {
            for (Direction side : Plane.HORIZONTAL) {
                BlockPos neighbor = pos.relative(side);
                if (!MeteorClient.mc.level.getBlockState(neighbor).canBeReplaced()) {
                    return side;
                }
            }

            return !MeteorClient.mc.level.getBlockState(pos.above()).canBeReplaced() ? Direction.UP : null;
        }
    }

    public static int getEnderPearlSlot() {
        if (MeteorClient.mc.player == null) {
            return -1;
        } else {
            FindItemResult held = InvUtils.findInHotbar(new Item[]{Items.ENDER_PEARL});
            if (held.found()) {
                return held.slot();
            } else {
                for (int i = 9; i < 36; i++) {
                    ItemStack stack = MeteorClient.mc.player.getInventory().getItem(i);
                    if (stack.getItem() == Items.ENDER_PEARL) {
                        return i;
                    }
                }

                return -1;
            }
        }
    }
}
