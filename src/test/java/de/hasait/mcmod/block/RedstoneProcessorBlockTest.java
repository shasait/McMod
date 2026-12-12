package de.hasait.mcmod.block;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RedstoneProcessorBlockTest {

    private static final BlockPos POS = new BlockPos(10, 20, 30);

    private RedstoneProcessorBlock block;
    private Level level;
    private RedstoneProcessorBlockEntity blockEntity;
    private Map<Direction, Integer> outputs;

    @BeforeAll
    static void bootstrapMinecraft() {
        MinecraftTestBootstrap.bootstrap();
    }

    @BeforeEach
    void setUp() {
        level = mock(Level.class);
        block = mock(RedstoneProcessorBlock.class, CALLS_REAL_METHODS);
        blockEntity = mock(RedstoneProcessorBlockEntity.class);
        outputs = new EnumMap<>(Direction.class);

        when(level.getBlockEntity(POS)).thenReturn(blockEntity);
        when(blockEntity.getOutputSignal(any(Direction.class))).thenAnswer(invocation -> outputs.getOrDefault(invocation.getArgument(0), 0));
    }

    @Test
    void emitsWeakAndDirectSignalsFromAllAssignedFaces() {
        outputs.put(Direction.NORTH, 3);
        outputs.put(Direction.EAST, 6);
        outputs.put(Direction.SOUTH, 9);
        outputs.put(Direction.WEST, 12);
        outputs.put(Direction.UP, 13);
        outputs.put(Direction.DOWN, 14);
        BlockState state = block.defaultBlockState();

        for (Direction side : Direction.values()) {
            int signal = outputs.get(side);
            assertEquals(signal, block.getSignal(state, level, POS, side.getOpposite()));
            assertEquals(signal, block.getDirectSignal(state, level, POS, side.getOpposite()));
        }
    }

    @Test
    void emitsNoSignalWhenTheBlockEntityIsMissing() {
        when(level.getBlockEntity(POS)).thenReturn(null);
        BlockState state = block.defaultBlockState();

        assertEquals(0, block.getSignal(state, level, POS, Direction.WEST));
        assertEquals(0, block.getDirectSignal(state, level, POS, Direction.WEST));
    }

    @Test
    void processorDoesNotForwardAnAdjacentInputSignalThroughVanillaConduction() {
        BlockPos inputPos = POS.relative(Direction.NORTH);
        BlockState inputState = mock(BlockState.class);
        when(inputState.getDirectSignal(any(BlockGetter.class), eq(inputPos), any(Direction.class))).thenReturn(15);
        Level nonConductiveLevel = createSignalLevel(Map.of(
                POS, processorState(false),
                inputPos, inputState
        ));
        Level conductiveLevel = createSignalLevel(Map.of(
                POS, processorState(true),
                inputPos, inputState
        ));

        assertEquals(0, nonConductiveLevel.getSignal(POS, Direction.EAST));
        assertEquals(15, conductiveLevel.getSignal(POS, Direction.EAST));
    }

    @Test
    void adjacentSolidBlockStillConductsProcessorStrongPower() {
        outputs.put(Direction.EAST, 15);
        BlockPos solidPos = POS.relative(Direction.EAST);
        Level signalLevel = createSignalLevel(Map.of(
                POS, processorState(false),
                solidPos, Blocks.STONE.defaultBlockState()
        ));

        assertEquals(15, signalLevel.getSignal(solidPos, Direction.NORTH));
    }

    private Level createSignalLevel(Map<BlockPos, BlockState> states) {
        Level signalLevel = mock(Level.class, CALLS_REAL_METHODS);
        doAnswer(invocation -> states.getOrDefault(invocation.getArgument(0), Blocks.AIR.defaultBlockState()))
                .when(signalLevel).getBlockState(any(BlockPos.class));
        doReturn(blockEntity).when(signalLevel).getBlockEntity(POS);
        return signalLevel;
    }

    private BlockState processorState(boolean isRedstoneConductor) {
        BlockState state = mock(BlockState.class);
        when(state.getSignal(any(BlockGetter.class), eq(POS), any(Direction.class))).thenAnswer(invocation ->
                block.getSignal(state, invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)));
        when(state.getDirectSignal(any(BlockGetter.class), eq(POS), any(Direction.class))).thenAnswer(invocation ->
                block.getDirectSignal(state, invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)));
        when(state.isRedstoneConductor(any(BlockGetter.class), eq(POS))).thenReturn(isRedstoneConductor);
        return state;
    }
}