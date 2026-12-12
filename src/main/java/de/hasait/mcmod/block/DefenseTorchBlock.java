package de.hasait.mcmod.block;

import de.hasait.mcmod.McMod;
import de.hasait.mcmod.config.McModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public class DefenseTorchBlock extends TorchBlock {
    static final int ATTACK_INTERVAL = 5;
    /** Redstone dust colored like the soul torch flame. */
    static final DustParticleOptions BEAM_PARTICLE = new DustParticleOptions(0x5BEBFF, 1.0F);
    static final ResourceKey<DamageType> BEAM_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, McMod.id("defense_torch_beam"));

    public DefenseTorchBlock(Properties properties) {
        super(ParticleTypes.SOUL_FIRE_FLAME, properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        super.onPlace(state, level, pos, oldState, moving);
        schedule(level, pos, this, oldState);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        attack(level, pos);
        level.scheduleTick(pos, this, ATTACK_INTERVAL);
    }

    private static void schedule(Level level, BlockPos pos, Block block, BlockState oldState) {
        if (!level.isClientSide() && oldState.getBlock() != block) {
            level.scheduleTick(pos, block, ATTACK_INTERVAL);
        }
    }

    static void attack(ServerLevel level, BlockPos pos) {
        attack(level, pos, McMod.getConfig());
    }

    static void attack(ServerLevel level, BlockPos pos, McModConfig config) {
        double range = config.getDefenseTorchRange();
        Vec3 start = Vec3.atCenterOf(pos);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(range))) {
            Vec3 target = entity.position();
            if (!entity.isAlive() || !config.getDefenseTorchTargets().contains(entity.getType())
                    || start.distanceToSqr(target) >= range * range) continue;

            Vec3 aim = new Vec3(entity.getX(), entity.getY(0.5), entity.getZ());
            if (!hasLineOfSight(level, start, aim)) continue;

            DamageSource damage = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(BEAM_DAMAGE));
            if (entity.hurtServer(level, damage, 1.0F)) {
                beam(level, start, aim);
            }
        }
    }

    /** True if no block collision shape lies between {@code start} and {@code end}; fluids do not block. */
    static boolean hasLineOfSight(ServerLevel level, Vec3 start, Vec3 end) {
        return level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private static void beam(ServerLevel level, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        int steps = Math.max(1, (int) Math.ceil(delta.length() * 4));
        for (int i = 0; i <= steps; i++) {
            Vec3 point = start.add(delta.scale((double) i / steps));
            level.sendParticles(BEAM_PARTICLE, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    public static class Wall extends WallTorchBlock {
        public Wall(Properties properties) {
            super(ParticleTypes.SOUL_FIRE_FLAME, properties);
        }

        @Override
        protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
            super.onPlace(state, level, pos, oldState, moving);
            schedule(level, pos, this, oldState);
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            DefenseTorchBlock.attack(level, pos);
            level.scheduleTick(pos, this, ATTACK_INTERVAL);
        }
    }
}