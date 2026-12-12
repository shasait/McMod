package de.hasait.mcmod.block;

import de.hasait.mcmod.McMod;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.Set;

public final class ModBlocks {
    public static final Identifier DEFENSE_TORCH_ID = McMod.id("defense_torch");
    public static final ResourceKey<Block> DEFENSE_TORCH_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, DEFENSE_TORCH_ID);
    public static final ResourceKey<Block> DEFENSE_WALL_TORCH_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, McMod.id("defense_wall_torch"));
    public static final ResourceKey<Item> DEFENSE_TORCH_ITEM_KEY = ResourceKey.create(Registries.ITEM, DEFENSE_TORCH_ID);
    public static final DefenseTorchBlock DEFENSE_TORCH = Registry.register(BuiltInRegistries.BLOCK, DEFENSE_TORCH_BLOCK_KEY,
            new DefenseTorchBlock(BlockBehaviour.Properties.of().setId(DEFENSE_TORCH_BLOCK_KEY)
                    .noCollision().instabreak().sound(SoundType.WOOD).lightLevel(state -> 14)));
    public static final DefenseTorchBlock.Wall DEFENSE_WALL_TORCH = Registry.register(BuiltInRegistries.BLOCK, DEFENSE_WALL_TORCH_BLOCK_KEY,
            new DefenseTorchBlock.Wall(BlockBehaviour.Properties.of().setId(DEFENSE_WALL_TORCH_BLOCK_KEY)
                    .noCollision().instabreak().sound(SoundType.WOOD).lightLevel(state -> 14)));
    public static final Item DEFENSE_TORCH_ITEM = Registry.register(BuiltInRegistries.ITEM, DEFENSE_TORCH_ITEM_KEY,
            new StandingAndWallBlockItem(DEFENSE_TORCH, DEFENSE_WALL_TORCH, Direction.DOWN,
                    new Item.Properties().useBlockDescriptionPrefix().setId(DEFENSE_TORCH_ITEM_KEY)));
    public static final Identifier LONG_GRAVITY_PISTON_ID = McMod.id("long_gravity_piston");
    public static final ResourceKey<Block> LONG_GRAVITY_PISTON_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, LONG_GRAVITY_PISTON_ID);
    public static final ResourceKey<Item> LONG_GRAVITY_PISTON_ITEM_KEY = ResourceKey.create(Registries.ITEM, LONG_GRAVITY_PISTON_ID);
    public static final ResourceKey<Block> LONG_GRAVITY_PISTON_HEAD_KEY = ResourceKey.create(Registries.BLOCK, McMod.id("long_gravity_piston_head"));

    public static final LongGravityPistonBlock LONG_GRAVITY_PISTON = Registry.register(
            BuiltInRegistries.BLOCK, LONG_GRAVITY_PISTON_BLOCK_KEY,
            new LongGravityPistonBlock(BlockBehaviour.Properties.of().setId(LONG_GRAVITY_PISTON_BLOCK_KEY)
                    .strength(1.5F).sound(SoundType.STONE).isRedstoneConductor((state, world, pos) -> false))
    );
    public static final LongGravityPistonHeadBlock LONG_GRAVITY_PISTON_HEAD = Registry.register(
            BuiltInRegistries.BLOCK, LONG_GRAVITY_PISTON_HEAD_KEY,
            new LongGravityPistonHeadBlock(BlockBehaviour.Properties.of().setId(LONG_GRAVITY_PISTON_HEAD_KEY)
                    .strength(-1.0F, 3600000.0F).noOcclusion())
    );
    public static final Item LONG_GRAVITY_PISTON_ITEM = Registry.register(
            BuiltInRegistries.ITEM, LONG_GRAVITY_PISTON_ITEM_KEY,
            new BlockItem(LONG_GRAVITY_PISTON, new Item.Properties().useBlockDescriptionPrefix().setId(LONG_GRAVITY_PISTON_ITEM_KEY))
    );
    public static final Identifier REDSTONE_PROCESSOR_ID = McMod.id("redstone_processor");
    public static final ResourceKey<Block> REDSTONE_PROCESSOR_BLOCK_KEY = ResourceKey.create(
            Registries.BLOCK,
            REDSTONE_PROCESSOR_ID
    );
    public static final ResourceKey<Item> REDSTONE_PROCESSOR_ITEM_KEY = ResourceKey.create(
            Registries.ITEM,
            REDSTONE_PROCESSOR_ID
    );

    public static final RedstoneProcessorBlock REDSTONE_PROCESSOR = Registry.register(
            BuiltInRegistries.BLOCK,
            REDSTONE_PROCESSOR_BLOCK_KEY,
            new RedstoneProcessorBlock(BlockBehaviour.Properties.of()
                    .setId(REDSTONE_PROCESSOR_BLOCK_KEY)
                    .mapColor(MapColor.COLOR_RED)
                    .strength(2.0F, 6.0F)
                    .sound(SoundType.METAL)
                    .isRedstoneConductor((state, world, pos) -> false))
    );

    public static final Item REDSTONE_PROCESSOR_ITEM = Registry.register(
            BuiltInRegistries.ITEM,
            REDSTONE_PROCESSOR_ITEM_KEY,
            new BlockItem(REDSTONE_PROCESSOR, new Item.Properties()
                    .useBlockDescriptionPrefix()
                    .setId(REDSTONE_PROCESSOR_ITEM_KEY))
    );

    public static final BlockEntityType<RedstoneProcessorBlockEntity> REDSTONE_PROCESSOR_BLOCK_ENTITY =
            Registry.register(
                    BuiltInRegistries.BLOCK_ENTITY_TYPE,
                    REDSTONE_PROCESSOR_ID,
                    new BlockEntityType<>(RedstoneProcessorBlockEntity::new, Set.of(REDSTONE_PROCESSOR))
            );

    private ModBlocks() {
    }

    public static void register() {
        ResourceKey<CreativeModeTab> redstoneTab = ResourceKey.create(
                Registries.CREATIVE_MODE_TAB,
                Identifier.withDefaultNamespace("redstone_blocks")
        );
        CreativeModeTabEvents.modifyOutputEvent(redstoneTab).register(entries -> {
            entries.accept(REDSTONE_PROCESSOR_ITEM);
            entries.accept(LONG_GRAVITY_PISTON_ITEM);
            entries.accept(DEFENSE_TORCH_ITEM);
        });
    }
}
