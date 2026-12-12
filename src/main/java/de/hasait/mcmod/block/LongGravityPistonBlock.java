package de.hasait.mcmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import de.hasait.mcmod.McMod;

public class LongGravityPistonBlock extends DirectionalBlock {
    public static final int MAX_LENGTH = 5;
    private static final int MAX_PUSH_BLOCKS = 45;
    public static final IntegerProperty LENGTH = IntegerProperty.create("length", 0, MAX_LENGTH);

    public LongGravityPistonBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LENGTH, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LENGTH);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        if (state.getValue(LENGTH) == 0) return Shapes.block();
        return switch (state.getValue(FACING)) {
            case DOWN -> box(0, 4, 0, 16, 16, 16);
            case UP -> box(0, 0, 0, 16, 12, 16);
            case NORTH -> box(0, 0, 4, 16, 16, 16);
            case SOUTH -> box(0, 0, 0, 16, 16, 12);
            case WEST -> box(4, 0, 0, 16, 16, 16);
            case EAST -> box(0, 0, 0, 12, 16, 16);
        };
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        if (!level.isClientSide()) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source, Orientation orientation, boolean moving) {
        if (!level.isClientSide()) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moving) {
        Direction facing = state.getValue(FACING);
        for (int i = 1; i <= state.getValue(LENGTH); i++) {
            BlockPos segment = pos.relative(facing, i);
            if (!available(level, segment)) continue;
            BlockState part = level.getBlockState(segment);
            if (part.getBlock() instanceof LongGravityPistonHeadBlock
                    && part.getValue(LongGravityPistonHeadBlock.FACING) == facing
                    && part.getValue(LongGravityPistonHeadBlock.DISTANCE) == i) {
                level.setBlock(segment, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    static int range(int signal) {
        return (Math.clamp(signal, 0, 15) + 2) / 3;
    }

    static boolean available(Level level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
    }

    static boolean movable(Level level, BlockPos pos, BlockState state, Direction direction, Direction pistonFacing) {
        return !state.hasBlockEntity() && !(state.getBlock() instanceof LongGravityPistonBlock)
                && !(state.getBlock() instanceof LongGravityPistonHeadBlock)
                && PistonBaseBlock.isPushable(state, level, pos, direction, false, pistonFacing);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Direction facing = state.getValue(FACING);
        int length = state.getValue(LENGTH);
        for (int i = 1; i <= length; i++) {
            BlockPos segment = pos.relative(facing, i);
            if (!available(level, segment)) {
                level.scheduleTick(pos, this, 20);
                return;
            }
            BlockState part = level.getBlockState(segment);
            if (!(part.getBlock() instanceof LongGravityPistonHeadBlock)
                    || part.getValue(LongGravityPistonHeadBlock.FACING) != facing
                    || part.getValue(LongGravityPistonHeadBlock.DISTANCE) != i) {
                level.destroyBlock(pos, true);
                return;
            }
        }
        int extensionSignal = 0;
        int gravitySignal = 0;
        for (Direction side : Direction.values()) {
            BlockPos neighbor = pos.relative(side);
            if (level.isOutsideBuildHeight(neighbor) || !level.getWorldBorder().isWithinBounds(neighbor)) continue;
            if (!level.hasChunkAt(neighbor)) {
                level.scheduleTick(pos, this, 20);
                return;
            }
            int signal = level.getSignal(neighbor, side);
            if (side == facing.getOpposite()) gravitySignal = signal;
            else extensionSignal = Math.max(extensionSignal, signal);
        }
        int target = range(extensionSignal);
        int gravityRange = range(gravitySignal);
        if (length < target) {
            if (extend(level, pos, state, facing, length)) level.scheduleTick(pos, this, 1);
            else level.scheduleTick(pos, this, 20);
        } else if (length > target) {
            if (retract(level, pos, state, facing, length, gravityRange)) level.scheduleTick(pos, this, 1);
            else level.scheduleTick(pos, this, 20);
        }
    }

    protected Block headBlock() {
        return BuiltInRegistries.BLOCK.getValue(McMod.id("long_gravity_piston_head"));
    }

    private boolean extend(ServerLevel level, BlockPos pos, BlockState state, Direction facing, int length) {
        Block head = headBlock();
        if (!(head instanceof LongGravityPistonHeadBlock)) return false;
        BlockPos first = pos.relative(facing, length + 1);
        int count = 0;
        while (true) {
            BlockPos current = first.relative(facing, count);
            if (!available(level, current)) return false;
            BlockState block = level.getBlockState(current);
            if (block.isAir()) break;
            if (count == MAX_PUSH_BLOCKS || !movable(level, current, block, facing, facing)) return false;
            count++;
        }
        for (int i = count - 1; i >= 0; i--) {
            BlockPos from = first.relative(facing, i);
            if (!level.getBlockState(from).isAir() && !move(level, from, from.relative(facing))) return false;
        }
        if (length > 0) {
            BlockPos previous = pos.relative(facing, length);
            level.setBlock(previous, level.getBlockState(previous).setValue(LongGravityPistonHeadBlock.TIP, false), 3);
        }
        level.setBlock(first, head.defaultBlockState().setValue(LongGravityPistonHeadBlock.FACING, facing)
                .setValue(LongGravityPistonHeadBlock.DISTANCE, length + 1).setValue(LongGravityPistonHeadBlock.TIP, true), 3);
        level.setBlock(pos, state.setValue(LENGTH, length + 1), 3);
        return true;
    }

    private boolean retract(ServerLevel level, BlockPos pos, BlockState state, Direction facing, int length, int gravityRange) {
        BlockPos tip = pos.relative(facing, length);
        int pullRange = 0;
        for (int i = 1; i <= gravityRange; i++) {
            BlockPos candidate = tip.relative(facing, i);
            if (level.isOutsideBuildHeight(candidate) || !level.getWorldBorder().isWithinBounds(candidate)) break;
            if (!level.hasChunkAt(candidate)) return false;
            BlockState block = level.getBlockState(candidate);
            if (!block.isAir() && !movable(level, candidate, block, facing.getOpposite(), facing)) return false;
            pullRange = i;
        }
        level.setBlock(pos, state.setValue(LENGTH, length - 1), 3);
        level.setBlock(tip, Blocks.AIR.defaultBlockState(), 3);
        if (length > 1) {
            BlockPos previous = tip.relative(facing.getOpposite());
            level.setBlock(previous, level.getBlockState(previous).setValue(LongGravityPistonHeadBlock.TIP, true), 3);
        }
        int destination = 0;
        for (int i = 1; i <= pullRange; i++) {
            BlockPos from = tip.relative(facing, i);
            if (!level.getBlockState(from).isAir()) {
                if (!move(level, from, tip.relative(facing, destination))) return false;
                destination++;
            }
        }
        return true;
    }

    private static boolean move(Level level, BlockPos from, BlockPos to) {
        if (!level.getBlockState(to).isAir()) return false;
        BlockState moved = level.getBlockState(from);
        if (!level.setBlock(from, Blocks.AIR.defaultBlockState(), 2)) return false;
        if (level.setBlock(to, moved, 3)) {
            level.updateNeighborsAt(from, moved.getBlock());
            return true;
        }
        level.setBlock(from, moved, 3);
        return false;
    }
}