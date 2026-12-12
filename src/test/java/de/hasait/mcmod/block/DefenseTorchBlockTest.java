package de.hasait.mcmod.block;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.hasait.mcmod.config.McModConfig;
import de.hasait.mcmod.config.McModConfigBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefenseTorchBlockTest {
    private static final BlockPos POS = new BlockPos(10, 20, 30);

    @BeforeAll
    static void bootstrapMinecraft() {
        MinecraftTestBootstrap.bootstrap();
    }

    @Test
    void standingAndWallTorchesScheduleAttacksOnlyOnServerPlacement() {
        ServerLevel level = mock(ServerLevel.class);
        DefenseTorchBlock standing = mock(DefenseTorchBlock.class, CALLS_REAL_METHODS);
        DefenseTorchBlock.Wall wall = mock(DefenseTorchBlock.Wall.class, CALLS_REAL_METHODS);
        BlockState state = mock(BlockState.class);

        standing.onPlace(state, level, POS, Blocks.AIR.defaultBlockState(), false);
        wall.onPlace(state, level, POS, Blocks.AIR.defaultBlockState(), false);
        verify(level).scheduleTick(POS, standing, 5);
        verify(level).scheduleTick(POS, wall, 5);

        when(level.isClientSide()).thenReturn(true);
        standing.onPlace(state, level, POS, Blocks.AIR.defaultBlockState(), false);
        wall.onPlace(state, level, POS, Blocks.AIR.defaultBlockState(), false);
        verify(level, times(1)).scheduleTick(POS, standing, 5);
        verify(level, times(1)).scheduleTick(POS, wall, 5);
    }

    @Test
    void standingAndWallVariantsRequireTheCorrectSupport() throws ReflectiveOperationException {
        LevelReader level = mock(LevelReader.class);
        DefenseTorchBlock standing = mock(DefenseTorchBlock.class, CALLS_REAL_METHODS);
        DefenseTorchBlock.Wall wall = mock(DefenseTorchBlock.Wall.class, CALLS_REAL_METHODS);
        BlockState standingState = Blocks.TORCH.defaultBlockState();
        BlockState wallState = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.NORTH);
        var standingCanSurvive = BaseTorchBlock.class.getDeclaredMethod("canSurvive", BlockState.class, LevelReader.class, BlockPos.class);
        var wallCanSurvive = WallTorchBlock.class.getDeclaredMethod("canSurvive", BlockState.class, LevelReader.class, BlockPos.class);
        standingCanSurvive.setAccessible(true);
        wallCanSurvive.setAccessible(true);
        when(level.getBlockState(POS.below())).thenReturn(Blocks.STONE.defaultBlockState());
        when(level.getBlockState(POS.south())).thenReturn(Blocks.STONE.defaultBlockState());

        assertTrue((boolean) standingCanSurvive.invoke(standing, standingState, level, POS));
        assertTrue((boolean) wallCanSurvive.invoke(wall, wallState, level, POS));

        when(level.getBlockState(POS.below())).thenReturn(Blocks.AIR.defaultBlockState());
        when(level.getBlockState(POS.south())).thenReturn(Blocks.AIR.defaultBlockState());
        assertFalse((boolean) standingCanSurvive.invoke(standing, standingState, level, POS));
        assertFalse((boolean) wallCanSurvive.invoke(wall, wallState, level, POS));
    }

    @Test
    void bothVariantsAttackAndRescheduleEveryFiveTicks() {
        ServerLevel level = mock(ServerLevel.class);
        DefenseTorchBlock standing = mock(DefenseTorchBlock.class, CALLS_REAL_METHODS);
        DefenseTorchBlock.Wall wall = mock(DefenseTorchBlock.Wall.class, CALLS_REAL_METHODS);
        Creeper target = target(new Vec3(11.5, 20.5, 30.5), true);
        damageRegistry(level);
        lineOfSight(level, true);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(target));

        standing.tick(null, level, POS, null);
        wall.tick(null, level, POS, null);

        verify(target, times(2)).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(level).scheduleTick(POS, standing, 5);
        verify(level).scheduleTick(POS, wall, 5);
    }

    @Test
    void attacksOnlyConfiguredEntityTypes() {
        ServerLevel level = mock(ServerLevel.class);
        LivingEntity configured = mock(LivingEntity.class);
        LivingEntity excluded = mock(LivingEntity.class);
        doReturn(EntityTypes.CREEPER).when(configured).getType();
        doReturn(EntityTypes.ZOMBIE).when(excluded).getType();
        when(configured.position()).thenReturn(Vec3.atCenterOf(POS));
        when(excluded.position()).thenReturn(Vec3.atCenterOf(POS));
        when(configured.isAlive()).thenReturn(true);
        when(excluded.isAlive()).thenReturn(true);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(configured, excluded));
        damageRegistry(level);
        lineOfSight(level, true);

        DefenseTorchBlock.attack(level, POS, new McModConfigBuilder().build());

        verify(configured).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(excluded, never()).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
    }

    @Test
    void usesConfiguredRange() {
        ServerLevel level = mock(ServerLevel.class);
        Creeper inside = target(new Vec3(14.499, 20.5, 30.5), true);
        Creeper boundary = target(new Vec3(14.5, 20.5, 30.5), true);
        damageRegistry(level);
        lineOfSight(level, true);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(inside, boundary));

        McModConfigBuilder builder = new McModConfigBuilder();
        builder.setDefenseTorchRange(4);
        builder.setDefenseTorchTargets(List.of(EntityTypes.CREEPER));
        DefenseTorchBlock.attack(level, POS, builder.build());

        verify(inside).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(boundary, never()).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(level).getEntitiesOfClass(LivingEntity.class, new AABB(POS).inflate(4.0));
    }

    @Test
    void attacksEveryConfiguredLivingEntityStrictlyInsideRadiusAndEmitsBeams() {
        ServerLevel level = mock(ServerLevel.class);
        Creeper inside = target(new Vec3(22.499, 20.5, 30.5), true);
        Creeper another = target(new Vec3(10.5, 20.5, 31.5), true);
        Creeper boundary = target(new Vec3(22.5, 20.5, 30.5), true);
        Creeper outside = target(new Vec3(22.501, 20.5, 30.5), true);
        Creeper dead = target(new Vec3(10.5, 20.5, 30.5), false);
        damageRegistry(level);
        lineOfSight(level, true);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class)))
                .thenReturn(List.of(inside, another, boundary, outside, dead));
        when(inside.hurtServer(eq(level), any(DamageSource.class), eq(1.0F))).thenReturn(true);

        DefenseTorchBlock.attack(level, POS, new McModConfigBuilder().build());

        verify(inside).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(another).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(boundary, never()).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(outside, never()).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(dead, never()).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(level, org.mockito.Mockito.atLeastOnce()).sendParticles(eq(DefenseTorchBlock.BEAM_PARTICLE),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyDouble(), eq(1), eq(0.0), eq(0.0), eq(0.0), eq(0.0));
    }

    @Test
    void doesNotAttackEntitiesBehindBlocks() {
        ServerLevel level = mock(ServerLevel.class);
        Creeper hidden = target(new Vec3(14.5, 20.5, 30.5), true);
        damageRegistry(level);
        lineOfSight(level, false);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(hidden));

        DefenseTorchBlock.attack(level, POS, new McModConfigBuilder().build());

        verify(hidden, never()).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
        verify(level, never()).sendParticles(eq(DefenseTorchBlock.BEAM_PARTICLE),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyDouble());
    }

    @Test
    void lineOfSightRayGoesFromTorchCenterToEntityMidBody() {
        ServerLevel level = mock(ServerLevel.class);
        Creeper target = target(new Vec3(14.5, 20.0, 30.5), true);
        damageRegistry(level);
        lineOfSight(level, true);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class))).thenReturn(List.of(target));

        DefenseTorchBlock.attack(level, POS, new McModConfigBuilder().build());

        ArgumentCaptor<ClipContext> captor = ArgumentCaptor.forClass(ClipContext.class);
        verify(level).clip(captor.capture());
        assertEquals(Vec3.atCenterOf(POS), captor.getValue().getFrom());
        assertEquals(new Vec3(14.5, 20.9, 30.5), captor.getValue().getTo());
        verify(target).hurtServer(eq(level), any(DamageSource.class), eq(1.0F));
    }

    @Test
    void beamDamageBypassesVanillaDamageCooldown() {
        var stream = getClass().getResourceAsStream("/data/minecraft/tags/damage_type/bypasses_cooldown.json");
        assertTrue(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonArray("values").asList().stream()
                .anyMatch(value -> value.getAsString().equals("mcmod:defense_torch_beam")));
    }

    @Test
    void defaultConfigTargetsCreepersAndEndermenWithinTwelveBlocks() {
        McModConfig config = new McModConfigBuilder().build();
        assertEquals(12, config.getDefenseTorchRange());
        assertEquals(List.of(EntityTypes.CREEPER, EntityTypes.ENDERMAN), config.getDefenseTorchTargets());
    }

    @Test
    void defenseTorchConfigRoundTripsThroughJsonAndSkipsUnknownEntityTypes() {
        McModConfigBuilder builder = new McModConfigBuilder();
        builder.setDefenseTorchRange(5);
        builder.setDefenseTorchTargets(List.of(EntityTypes.ZOMBIE));
        JsonObject json = new JsonObject();
        builder.build().toJson(json);
        assertEquals(5, json.get("defenseTorchRange").getAsInt());
        assertEquals("minecraft:zombie", json.getAsJsonArray("defenseTorchTargets").get(0).getAsString());

        json.getAsJsonArray("defenseTorchTargets").add("minecraft:no_such_entity");
        List<String> messages = new java.util.ArrayList<>();
        McModConfig loaded = new McModConfigBuilder().fromJson(json, messages).build();
        assertEquals(5, loaded.getDefenseTorchRange());
        assertEquals(List.of(EntityTypes.ZOMBIE), loaded.getDefenseTorchTargets());
        assertTrue(messages.stream().anyMatch(message -> message.contains("minecraft:no_such_entity")), messages.toString());
    }

    @Test
    void defenseTorchRangeIsValidated() {
        McModConfigBuilder builder = new McModConfigBuilder();
        builder.setDefenseTorchRange(0);
        assertFalse(builder.isValid(null));
        builder.setDefenseTorchRange(33);
        assertFalse(builder.isValid(null));
        builder.setDefenseTorchRange(32);
        assertTrue(builder.isValid(null));
    }

    @Test
    void wallTorchModelFacesAwayFromItsSupport() {
        var stream = getClass().getResourceAsStream("/assets/mcmod/blockstates/defense_wall_torch.json");
        var variants = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("variants");
        for (var entry : Map.of("east", 0, "south", 90, "west", 180, "north", 270).entrySet()) {
            var variant = variants.getAsJsonObject("facing=" + entry.getKey());
            assertEquals("minecraft:block/soul_wall_torch", variant.get("model").getAsString());
            assertEquals(entry.getValue().intValue(), variant.has("y") ? variant.get("y").getAsInt() : 0,
                    entry.getKey());
        }
    }

    private static Creeper target(Vec3 pos, boolean alive) {
        Creeper creeper = mock(Creeper.class);
        doReturn(EntityTypes.CREEPER).when(creeper).getType();
        when(creeper.position()).thenReturn(pos);
        when(creeper.isAlive()).thenReturn(alive);
        when(creeper.getX()).thenReturn(pos.x);
        when(creeper.getY(0.5)).thenReturn(pos.y + 0.9);
        when(creeper.getZ()).thenReturn(pos.z);
        return creeper;
    }

    private static void lineOfSight(ServerLevel level, boolean clear) {
        BlockHitResult result = mock(BlockHitResult.class);
        when(result.getType()).thenReturn(clear ? BlockHitResult.Type.MISS : BlockHitResult.Type.BLOCK);
        when(level.clip(any(ClipContext.class))).thenReturn(result);
    }

    @SuppressWarnings("unchecked")
    private static void damageRegistry(ServerLevel level) {
        RegistryAccess access = mock(RegistryAccess.class);
        Registry<DamageType> registry = mock(Registry.class);
        Holder.Reference<DamageType> holder = mock(Holder.Reference.class);
        when(level.registryAccess()).thenReturn(access);
        when(access.lookupOrThrow(Registries.DAMAGE_TYPE)).thenReturn(registry);
        when(registry.getOrThrow(DefenseTorchBlock.BEAM_DAMAGE)).thenReturn(holder);
    }
}