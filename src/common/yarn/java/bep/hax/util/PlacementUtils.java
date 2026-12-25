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
import net.minecraft.util.Hand;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.block.CakeBlock;
import net.minecraft.block.AbstractCauldronBlock;
import net.minecraft.block.AbstractRedstoneGateBlock;
import net.minecraft.block.DragonEggBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Direction;
import net.minecraft.block.FlowerPotBlock;
import net.minecraft.util.math.Box;
import net.minecraft.block.LeverBlock;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.ComposterBlock;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.block.CandleCakeBlock;
import net.minecraft.block.CaveVines;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Direction.Type;
import net.minecraft.block.TorchBlock;
import net.minecraft.state.property.Property;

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
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && block.found() && canPlace(pos, strict)) {
            ItemStack stack = block.isOffhand()
                ? MeteorClient.mc.player.getOffHandStack()
                : MeteorClient.mc.player.getInventory().getStack(block.slot());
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

                Hand hand = block.isOffhand() ? Hand.OFF_HAND : Hand.MAIN_HAND;
                if (hand == Hand.MAIN_HAND && !SwapManager.getInstance().hold(PlacementUtils.class, block.slot(), 35, BepSettings.silentSwap(), 2)) {
                    return false;
                } else {
                    BlockState predicted = item.getBlock().getDefaultState();
                    BlockHitResult placeHit = hit;
                    ItemStack expected = stack.copy();
                    ClientPlayerEntity player = MeteorClient.mc.player;
                    ClientWorld level = MeteorClient.mc.world;
                    ClientPlayNetworkHandler connection = MeteorClient.mc.getNetworkHandler();
                    BooleanSupplier send = () -> {
                        if (MeteorClient.mc.player == player && MeteorClient.mc.world == level && MeteorClient.mc.getNetworkHandler() == connection) {
                            SwapManager swaps = SwapManager.getInstance();
                            ItemStack actual = hand == Hand.OFF_HAND
                                ? MeteorClient.mc.player.getOffHandStack()
                                : (
                                    swaps.isHolding(PlacementUtils.class) && swaps.getServerSlot() == block.slot()
                                        ? MeteorClient.mc.player.getInventory().getStack(block.slot())
                                        : ItemStack.EMPTY
                                );
                            if (actual.isEmpty() || !ItemStack.areItemsAndComponentsEqual(expected, actual)) {
                                return false;
                            } else if (!placeHit.isInsideBlock()) {
                                return AirPlaceExecutor.silentPlace(placeHit, pos, predicted, hand, swing);
                            } else if (hand == Hand.OFF_HAND) {
                                BlockHitResult wireHit = new BlockHitResult(placeHit.getPos(), placeHit.getSide(), placeHit.getBlockPos(), false);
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
                        Rotations.rotate(Rotations.getYaw(hit.getPos()), Rotations.getPitch(hit.getPos()), 50, send::getAsBoolean);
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
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            Vec3d eye = MeteorClient.mc.player.getEyePos();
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
                Vec3d point;
                switch (side) {
                    case DOWN:
                        visible = eye.y < minY;
                        point = new Vec3d(clamp(eye.x, minX + inset, maxX - inset), minY, clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    case UP:
                        visible = eye.y > maxY;
                        point = new Vec3d(clamp(eye.x, minX + inset, maxX - inset), maxY, clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    case NORTH:
                        visible = eye.z < minZ;
                        point = new Vec3d(clamp(eye.x, minX + inset, maxX - inset), clamp(eye.y, minY + inset, maxY - inset), minZ);
                        break;
                    case SOUTH:
                        visible = eye.z > maxZ;
                        point = new Vec3d(clamp(eye.x, minX + inset, maxX - inset), clamp(eye.y, minY + inset, maxY - inset), maxZ);
                        break;
                    case WEST:
                        visible = eye.x < minX;
                        point = new Vec3d(minX, clamp(eye.y, minY + inset, maxY - inset), clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    case EAST:
                        visible = eye.x > maxX;
                        point = new Vec3d(maxX, clamp(eye.y, minY + inset, maxY - inset), clamp(eye.z, minZ + inset, maxZ - inset));
                        break;
                    default:
                        visible = false;
                        point = null;
                }

                if (visible) {
                    double dist = eye.squaredDistanceTo(point);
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
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            Vec3d eye = MeteorClient.mc.player.getEyePos();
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

                BlockPos neighbor = pos.offset(dir);
                BlockState state = MeteorClient.mc.world.getBlockState(neighbor);
                if (!state.isReplaceable()
                    && !clickTriggersAction(state.getBlock())
                    && !state.getCollisionShape(MeteorClient.mc.world, neighbor).isEmpty()) {
                    Vec3d normal = Vec3d.of(side.getVector());
                    Vec3d hitVec = Vec3d.ofCenter(neighbor).add(normal.multiply(0.5));
                    if (!(eye.subtract(hitVec).dotProduct(normal) <= 0.0)) {
                        double dist = eye.squaredDistanceTo(hitVec);
                        if (!(dist > reach * reach)) {
                            BlockHitResult hit = new BlockHitResult(hitVec, side, neighbor, false);
                            if (dist < bestDist) {
                                bestDist = dist;
                                best = hit;
                            }

                            if (preferSeen) {
                                float[] aim = RotationUtils.getRotationsTo(eye, hitVec);
                                boolean onAim = Math.abs(MathHelper.wrapDegrees(aim[0] - rot.getServerYaw())) <= RotationUtils.DEFAULT_ALIGN_EPS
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

        for (Property<?> property : placed.getDefaultState().getProperties()) {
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
            || block instanceof AbstractRedstoneGateBlock
            || block instanceof LeverBlock
            || block instanceof SweetBerryBushBlock
            || block instanceof CaveVines;
    }

    public static BlockHitResult getBlockHit(BlockPos pos, double reach) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            Vec3d eye = MeteorClient.mc.player.getEyePos();
            VoxelShape shape = MeteorClient.mc.world.getBlockState(pos).getOutlineShape(MeteorClient.mc.world, pos);
            return getBlockHit(shape, pos, eye, reach);
        } else {
            return null;
        }
    }

    static BlockHitResult getBlockHit(VoxelShape shape, BlockPos pos, Vec3d eye, double reach) {
        BlockHitResult best = null;
        double bestDist = reach * reach;

        for (Box box : shape.getBoundingBoxes()) {
            Vec3d center = box.getCenter().add(Vec3d.of(pos));
            BlockHitResult hit = shape.raycast(eye, center, pos);
            if (hit != null) {
                double dist = eye.squaredDistanceTo(hit.getPos());
                if (dist <= bestDist) {
                    bestDist = dist;
                    best = hit;
                }
            }
        }

        return best;
    }

    public static boolean isBreakFaceVisible(BlockPos pos, Direction face) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null && face != null) {
            BlockState state = MeteorClient.mc.world.getBlockState(pos);
            if (!MeteorClient.mc.player.hasVehicle() && !state.isOf(Blocks.REDSTONE_WIRE)) {
                double minEye = Double.MAX_VALUE;
                double maxEye = -Double.MAX_VALUE;

                for (double height : GrimUtils.getPossibleEyeHeights(MeteorClient.mc.player)) {
                    minEye = Math.min(minEye, height);
                    maxEye = Math.max(maxEye, height);
                }

                return isBreakFaceVisible(
                    state.getOutlineShape(MeteorClient.mc.world, pos),
                    BepCompat.pos(MeteorClient.mc.player).subtract(Vec3d.of(pos)),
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

    static boolean isBreakFaceVisible(VoxelShape shape, Vec3d feet, double minEye, double maxEye, Direction face) {
        double minX = 0.0;
        double minY = 0.0;
        double minZ = 0.0;
        double maxX = 1.0;
        double maxY = 1.0;
        double maxZ = 1.0;

        for (Box box : shape.getBoundingBoxes()) {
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
        if (!MeteorClient.mc.world.getBlockState(pos).isReplaceable()) {
            return false;
        } else {
            return !MeteorClient.mc.world.canPlace(Blocks.OBSIDIAN.getDefaultState(), pos, ShapeContext.absent())
                ? false
                : !strictDirection || getPlaceSide(pos) != null;
        }
    }

    public static Direction getPlaceSide(BlockPos pos) {
        if (!MeteorClient.mc.world.getBlockState(pos.down()).isReplaceable()) {
            return Direction.DOWN;
        } else {
            for (Direction side : Type.HORIZONTAL) {
                BlockPos neighbor = pos.offset(side);
                if (!MeteorClient.mc.world.getBlockState(neighbor).isReplaceable()) {
                    return side;
                }
            }

            return !MeteorClient.mc.world.getBlockState(pos.up()).isReplaceable() ? Direction.UP : null;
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
                    ItemStack stack = MeteorClient.mc.player.getInventory().getStack(i);
                    if (stack.getItem() == Items.ENDER_PEARL) {
                        return i;
                    }
                }

                return -1;
            }
        }
    }
}
