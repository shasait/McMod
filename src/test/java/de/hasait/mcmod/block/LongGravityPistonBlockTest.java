package de.hasait.mcmod.block;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LongGravityPistonBlockTest {
    private static final BlockPos BASE = new BlockPos(0, 64, 0);
    private final Map<BlockPos, BlockState> blocks = new HashMap<>();
    private ServerLevel level;
    private static LongGravityPistonBlock piston;
    private static LongGravityPistonHeadBlock head;
    private int c1; // redstone connector for piston expansion
    private int c2; // redstone connector for piston gravity
    private final Map<Direction, Integer> signals = new HashMap<>();

    private static BlockBehaviour.Properties properties(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("mcmod", name)));
    }

    @BeforeAll
    static void bootstrap() throws ReflectiveOperationException {
        MinecraftTestBootstrap.bootstrap();
        var frozen = MappedRegistry.class.getDeclaredField("frozen");
        var intrusive = MappedRegistry.class.getDeclaredField("unregisteredIntrusiveHolders");
        frozen.setAccessible(true);
        intrusive.setAccessible(true);
        frozen.setBoolean(BuiltInRegistries.BLOCK, false);
        intrusive.set(BuiltInRegistries.BLOCK, new java.util.IdentityHashMap<>());
        head = Registry.register(BuiltInRegistries.BLOCK, Identifier.fromNamespaceAndPath("mcmod", "test_long_head"),
                new LongGravityPistonHeadBlock(properties("test_long_head")));
        piston = Registry.register(BuiltInRegistries.BLOCK, Identifier.fromNamespaceAndPath("mcmod", "test_long_base"),
                new LongGravityPistonBlock(properties("test_long_base")) {
                    @Override
                    protected Block headBlock() {
                        return head;
                    }
                });
        frozen.setBoolean(BuiltInRegistries.BLOCK, true);
        intrusive.set(BuiltInRegistries.BLOCK, null);
    }

    @BeforeEach
    void setUp() {
        level = mock(ServerLevel.class);
        when(level.getWorldBorder()).thenReturn(new WorldBorder());
        when(level.hasChunkAt(any(BlockPos.class))).thenReturn(true);
        when(level.getMinY()).thenReturn(-64);
        when(level.getMaxY()).thenReturn(319);
        when(level.getBlockState(any(BlockPos.class))).thenAnswer(call -> blocks.getOrDefault(call.getArgument(0), Blocks.AIR.defaultBlockState()));
        when(level.setBlock(any(BlockPos.class), any(BlockState.class), anyInt())).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            BlockState state = call.getArgument(1);
            BlockState old = blocks.put(pos, state);
            if (old != null && old.getBlock() != state.getBlock() && (call.<Integer>getArgument(2) & 1) != 0) {
                old.affectNeighborsAfterRemoval(level, pos, false);
            }
            return true;
        });
        when(level.destroyBlock(any(BlockPos.class), org.mockito.ArgumentMatchers.anyBoolean())).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            BlockState old = blocks.put(pos, Blocks.AIR.defaultBlockState());
            if (old != null) old.affectNeighborsAfterRemoval(level, pos, false);
            return true;
        });
        when(level.getSignal(any(BlockPos.class), any(Direction.class))).thenAnswer(call -> {
            Direction direction = call.getArgument(1);
            Direction facing = blocks.get(BASE).getValue(LongGravityPistonBlock.FACING);
            Direction extensionSide = facing.getAxis() == Direction.Axis.Y ? Direction.NORTH : Direction.UP;
            return signals.getOrDefault(direction, direction == extensionSide ? c1 : direction == facing.getOpposite() ? c2 : 0);
        });
        blocks.put(BASE, piston.defaultBlockState().setValue(LongGravityPistonBlock.FACING, Direction.NORTH));
    }

    private void tick() {
        piston.tick(blocks.get(BASE), level, BASE, RandomSource.create(1));
    }

    @Test
    void extendedBaseExposesAdjacentFaces() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        stone.initCache();
        piston.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        for (Direction facing : Direction.values()) {
            BlockState retracted = piston.defaultBlockState().setValue(LongGravityPistonBlock.FACING, facing);
            for (Direction side : Direction.values()) {
                assertFalse(Block.shouldRenderFace(stone, retracted, side.getOpposite()));
                for (int length = 1; length <= LongGravityPistonBlock.MAX_LENGTH; length++) {
                    BlockState extended = retracted.setValue(LongGravityPistonBlock.LENGTH, length);
                    assertEquals(side != facing.getOpposite(), Block.shouldRenderFace(stone, extended, side.getOpposite()),
                            "facing=" + facing + ", side=" + side + ", length=" + length);
                }
            }
        }
    }

    @Test
    void maximumLengthMatchesSignalAndPreservesPushCapacity() {
        assertEquals(java.util.List.of(0, 1, 2, 3, 4, 5), LongGravityPistonBlock.LENGTH.getPossibleValues().stream().sorted().toList());
        assertEquals(java.util.List.of(1, 2, 3, 4, 5), LongGravityPistonHeadBlock.DISTANCE.getPossibleValues().stream().sorted().toList());
        for (int i = 1; i <= 45; i++) blocks.put(BASE.north(i), Blocks.STONE.defaultBlockState());
        c1 = 15;
        for (int i = 0; i < 6; i++) tick();
        assertEquals(5, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        assertTrue(blocks.get(BASE.north(50)).is(Blocks.STONE));
    }

    @Test
    void destroyingAnyPartRemovesTheWholePiston() {
        for (Direction facing : Direction.values()) {
            for (int removed = 0; removed <= 3; removed++) {
                blocks.clear();
                blocks.put(BASE, piston.defaultBlockState().setValue(LongGravityPistonBlock.FACING, facing));
                c1 = 9;
                for (int i = 0; i < 3; i++) tick();
                BlockPos pos = BASE.relative(facing, removed);
                BlockState state = blocks.put(pos, Blocks.AIR.defaultBlockState());
                state.affectNeighborsAfterRemoval(level, pos, false);
                for (int i = 0; i <= 3; i++) {
                    assertTrue(level.getBlockState(BASE.relative(facing, i)).isAir(), facing + " removed " + removed + " part " + i);
                }
            }
        }
    }

    @Test
    void missingSegmentDestroysBaseWhenItBecomesAvailable() {
        c1 = 9;
        for (int i = 0; i < 3; i++) tick();
        blocks.remove(BASE.north(2));
        tick();
        assertTrue(level.getBlockState(BASE).isAir());
        assertTrue(level.getBlockState(BASE.north()).isAir());
        assertTrue(level.getBlockState(BASE.north(3)).isAir());
    }

    @Test
    void removingBaseLeavesUnrelatedBlocksUntouched() {
        c1 = 9;
        for (int i = 0; i < 3; i++) tick();
        blocks.put(BASE.north(2), Blocks.STONE.defaultBlockState());
        level.destroyBlock(BASE, true);
        assertTrue(level.getBlockState(BASE.north(2)).is(Blocks.STONE));
        assertTrue(level.getBlockState(BASE.north()).isAir());
        assertTrue(level.getBlockState(BASE.north(3)).isAir());
    }

    @Test
    void extensionReadsAllSidesExceptBackAndUsesMaximum() {
        for (Direction facing : Direction.values()) {
            for (Direction side : Direction.values()) {
                blocks.clear();
                signals.clear();
                blocks.put(BASE, piston.defaultBlockState().setValue(LongGravityPistonBlock.FACING, facing));
                signals.put(side, 6);
                tick();
                tick();
                assertEquals(side == facing.getOpposite() ? 0 : 2,
                        blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH), facing + " " + side);
            }
        }
    }

    @Test
    void backSignalAloneControlsGravityForEveryFacing() {
        for (Direction facing : Direction.values()) {
            blocks.clear();
            signals.clear();
            blocks.put(BASE, piston.defaultBlockState().setValue(LongGravityPistonBlock.FACING, facing));
            c1 = 6;
            tick();
            tick();
            blocks.put(BASE.relative(facing, 3), Blocks.IRON_BLOCK.defaultBlockState());
            c1 = 0;
            signals.put(facing.getOpposite(), 3);
            tick();
            assertEquals(1, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH), facing.toString());
            assertTrue(blocks.get(BASE.relative(facing, 2)).is(Blocks.IRON_BLOCK), facing.toString());
        }
    }

    @Test
    void strongestExtensionInputWinsOverOtherSides() {
        signals.put(Direction.NORTH, 3);
        signals.put(Direction.UP, 9);
        signals.put(Direction.EAST, 6);
        signals.put(Direction.SOUTH, 15);
        for (int i = 0; i < 4; i++) tick();
        assertEquals(3, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
    }

    @Test
    void outsideWorldInputDoesNotBlockMovement() {
        when(level.isOutsideBuildHeight(BASE.above())).thenReturn(true);
        signals.put(Direction.EAST, 3);
        tick();
        assertEquals(1, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        verify(level, never()).getSignal(BASE.above(), Direction.UP);
    }

    @Test
    void placementFacesOppositeNearestLookingDirection() {
        BlockPlaceContext context = mock(BlockPlaceContext.class);
        for (Direction direction : Direction.values()) {
            when(context.getNearestLookingDirection()).thenReturn(direction);
            assertEquals(direction.getOpposite(), piston.getStateForPlacement(context).getValue(LongGravityPistonBlock.FACING));
        }
    }

    @Test
    void extendsOnePerThreeSignalLevelsAndPushesWithoutCopying() {
        c1 = 9;
        BlockPos first = BASE.north();
        blocks.put(first, Blocks.STONE.defaultBlockState());
        for (int i = 0; i < 3; i++) tick();
        assertEquals(3, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        assertTrue(blocks.get(BASE.north(4)).is(Blocks.STONE));
        assertEquals(1, blocks.values().stream().filter(s -> s.is(Blocks.STONE)).count());
        assertTrue(blocks.get(BASE.north(3)).getValue(LongGravityPistonHeadBlock.TIP));
        assertFalse(blocks.get(BASE.north(2)).getValue(LongGravityPistonHeadBlock.TIP));
    }

    @Test
    void retractsAllMovableBlocksInRangeWithoutGaps() {
        c1 = 9;
        for (int i = 0; i < 3; i++) tick();
        blocks.put(BASE.north(4), Blocks.DIRT.defaultBlockState());
        blocks.put(BASE.north(6), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(BASE.north(7), Blocks.STONE.defaultBlockState());
        blocks.put(BASE.north(9), Blocks.COBBLESTONE.defaultBlockState());
        c1 = 0;
        c2 = 15;
        tick();
        assertTrue(blocks.get(BASE.north(3)).is(Blocks.DIRT));
        assertTrue(blocks.get(BASE.north(4)).is(Blocks.IRON_BLOCK));
        assertTrue(blocks.get(BASE.north(6)).isAir());
        assertTrue(blocks.get(BASE.north(5)).is(Blocks.STONE));
        assertTrue(blocks.get(BASE.north(7)).isAir());
        assertTrue(blocks.get(BASE.north(9)).is(Blocks.COBBLESTONE));
        assertEquals(2, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
    }

    @Test
    void nonIronBlocksAloneAreAttracted() {
        c1 = 3;
        tick();
        blocks.put(BASE.north(2), Blocks.STONE.defaultBlockState());
        blocks.put(BASE.north(4), Blocks.DIRT.defaultBlockState());
        c1 = 0;
        c2 = 9;
        tick();
        assertEquals(0, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        assertTrue(blocks.get(BASE.north(1)).is(Blocks.STONE));
        assertTrue(blocks.get(BASE.north(2)).is(Blocks.DIRT));
        assertTrue(blocks.get(BASE.north(4)).isAir());
    }

    @Test
    void ironOutsideRangeIsNotAttracted() {
        c1 = 3;
        tick();
        blocks.put(BASE.north(3), Blocks.IRON_BLOCK.defaultBlockState());
        c1 = 0;
        c2 = 3;
        tick();
        assertEquals(0, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        assertTrue(blocks.get(BASE.north(3)).is(Blocks.IRON_BLOCK));
    }

    @Test
    void multipleIronBlocksCollectBlocksBetweenThem() {
        c1 = 3;
        tick();
        blocks.put(BASE.north(2), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(BASE.north(4), Blocks.DIRT.defaultBlockState());
        blocks.put(BASE.north(6), Blocks.IRON_BLOCK.defaultBlockState());
        c1 = 0;
        c2 = 15;
        tick();
        assertTrue(blocks.get(BASE.north(1)).is(Blocks.IRON_BLOCK));
        assertTrue(blocks.get(BASE.north(2)).is(Blocks.DIRT));
        assertTrue(blocks.get(BASE.north(3)).is(Blocks.IRON_BLOCK));
        assertTrue(blocks.get(BASE.north(6)).isAir());
    }

    @Test
    void extensionDoesNotPushBlocksAcrossAir() {
        c1 = 3;
        c2 = 9;
        blocks.put(BASE.north(1), Blocks.DIRT.defaultBlockState());
        blocks.put(BASE.north(3), Blocks.STONE.defaultBlockState());
        blocks.put(BASE.north(4), Blocks.COBBLESTONE.defaultBlockState());
        tick();
        assertTrue(blocks.get(BASE.north(2)).is(Blocks.DIRT));
        assertTrue(blocks.get(BASE.north(3)).is(Blocks.STONE));
        assertTrue(blocks.get(BASE.north(4)).is(Blocks.COBBLESTONE));
        assertEquals(1, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
    }

    @Test
    void immovableBlockBlocksRetractionButNotExtensionAcrossAir() {
        c1 = 3;
        c2 = 9;
        blocks.put(BASE.north(1), Blocks.STONE.defaultBlockState());
        blocks.put(BASE.north(3), Blocks.OBSIDIAN.defaultBlockState());
        tick();
        assertEquals(1, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        assertTrue(blocks.get(BASE.north(2)).is(Blocks.STONE));
        c1 = 0;
        tick();
        assertEquals(1, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        assertTrue(blocks.get(BASE.north(2)).is(Blocks.STONE));
    }

    @Test
    void gravitySignalBelowThreeDoesNotPull() {
        c1 = 3;
        tick();
        blocks.put(BASE.north(2), Blocks.STONE.defaultBlockState());
        c1 = 0;
        c2 = 0;
        tick();
        assertTrue(blocks.get(BASE.north()).isAir());
        assertTrue(blocks.get(BASE.north(2)).is(Blocks.STONE));
        assertEquals(0, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
    }

    @Test
    void immovableAndUnloadedPositionsPreventExtension() {
        c1 = 3;
        blocks.put(BASE.north(), Blocks.OBSIDIAN.defaultBlockState());
        tick();
        assertEquals(0, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        blocks.remove(BASE.north());
        when(level.hasChunkAt(BASE.north())).thenReturn(false);
        clearInvocations(level);
        tick();
        assertEquals(0, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
        verify(level, never()).getBlockState(BASE.north());
    }

    @Test
    void rangeIsClamped() {
        // below expected range
        assertEquals(0, LongGravityPistonBlock.range(-1));
        // expected range
        assertEquals(0, LongGravityPistonBlock.range(0));
        assertEquals(1, LongGravityPistonBlock.range(1));
        assertEquals(1, LongGravityPistonBlock.range(2));
        assertEquals(1, LongGravityPistonBlock.range(3));
        assertEquals(2, LongGravityPistonBlock.range(4));
        assertEquals(2, LongGravityPistonBlock.range(5));
        assertEquals(2, LongGravityPistonBlock.range(6));
        assertEquals(3, LongGravityPistonBlock.range(7));
        assertEquals(3, LongGravityPistonBlock.range(8));
        assertEquals(3, LongGravityPistonBlock.range(9));
        assertEquals(4, LongGravityPistonBlock.range(10));
        assertEquals(4, LongGravityPistonBlock.range(11));
        assertEquals(4, LongGravityPistonBlock.range(12));
        assertEquals(5, LongGravityPistonBlock.range(13));
        assertEquals(5, LongGravityPistonBlock.range(14));
        assertEquals(5, LongGravityPistonBlock.range(15));
        // above expected range
        assertEquals(5, LongGravityPistonBlock.range(16));
    }

    @Test
    void everyHorizontalFacingReachesMaximumLength() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            blocks.clear();
            blocks.put(BASE, piston.defaultBlockState().setValue(LongGravityPistonBlock.FACING, facing));
            c1 = 15;
            for (int i = 0; i < 6; i++) tick();
            assertEquals(5, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
            assertEquals(facing, blocks.get(BASE.relative(facing, 5)).getValue(LongGravityPistonHeadBlock.FACING));
        }
    }

    @Test
    void orphanedSegmentIsRemovedAndUnloadedBaseIsNotRead() {
        BlockPos segment = BASE.north();
        BlockState part = head.defaultBlockState().setValue(LongGravityPistonHeadBlock.DISTANCE, 1);
        blocks.put(segment, part);
        blocks.remove(BASE);
        when(level.hasChunkAt(BASE)).thenReturn(false);
        head.tick(part, level, segment, RandomSource.create(1));
        assertSame(part, blocks.get(segment));
        verify(level, never()).getBlockState(BASE);
        when(level.hasChunkAt(BASE)).thenReturn(true);
        head.tick(part, level, segment, RandomSource.create(1));
        assertTrue(blocks.get(segment).isAir());
    }

    @Test
    void unloadedGravityRangeDefersRetraction() {
        c1 = 3;
        tick();
        c1 = 0;
        c2 = 3;
        when(level.hasChunkAt(BASE.north(2))).thenReturn(false);
        tick();
        assertEquals(1, blocks.get(BASE).getValue(LongGravityPistonBlock.LENGTH));
    }
}