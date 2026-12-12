package de.hasait.mcmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;

public class LongGravityPistonHeadBlock extends DirectionalBlock {
    public static final IntegerProperty DISTANCE = IntegerProperty.create("distance", 1, LongGravityPistonBlock.MAX_LENGTH);
    public static final BooleanProperty TIP = BooleanProperty.create("tip");

    public LongGravityPistonHeadBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DISTANCE, 1).setValue(TIP, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, DISTANCE, TIP);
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
        int distance = state.getValue(DISTANCE);
        BlockPos basePos = pos.relative(facing.getOpposite(), distance);
        if (!LongGravityPistonBlock.available(level, basePos)) return;
        BlockState base = level.getBlockState(basePos);
        if (base.getBlock() instanceof LongGravityPistonBlock && base.getValue(FACING) == facing
                && base.getValue(LongGravityPistonBlock.LENGTH) >= distance) {
            level.destroyBlock(basePos, true);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Direction facing = state.getValue(FACING);
        int distance = state.getValue(DISTANCE);
        BlockPos basePos = pos.relative(facing.getOpposite(), distance);
        if (!LongGravityPistonBlock.available(level, basePos)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        BlockState base = level.getBlockState(basePos);
        if (!(base.getBlock() instanceof LongGravityPistonBlock) || base.getValue(FACING) != facing
                || base.getValue(LongGravityPistonBlock.LENGTH) < distance) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            return;
        }
        level.scheduleTick(basePos, base.getBlock(), 1);
        level.scheduleTick(pos, this, 40);
    }
}