package com.springofwaystone.waystone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles the dynamic aura effects around Waystone networks.
 * - Uses minimum enclosing circle for dynamic radius calculation
 * - Cylinder-shaped protection zone (circle in XZ, same radius vertically)
 * - Event-driven waystone tracking
 */
public class WaystoneAuraHandler {
    private static final int REGEN_INTERVAL_TICKS = 20; // 1 second per spec

    /** Tracked waystone positions per dimension */
    private static final Map<String, Set<BlockPos>> waystoneRegistry = new ConcurrentHashMap<>();

    private static boolean isWaystoneBlock(BlockState state) {
        if (state.isAir()) return false;
        return "waystones".equals(state.getBlockHolder().getKey().location().getNamespace());
    }

    private static String getDimensionKey(Level level) {
        return level.dimension().location().toString();
    }

    // ========== Event-driven waystone tracking ==========

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        waystoneRegistry.clear();
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        waystoneRegistry.computeIfAbsent(getDimensionKey(serverLevel), k -> ConcurrentHashMap.newKeySet());
    }

    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        BlockState state = event.getPlacedBlock();
        if (isWaystoneBlock(state)) {
            waystoneRegistry.computeIfAbsent(getDimensionKey(serverLevel), k -> ConcurrentHashMap.newKeySet())
                    .add(event.getPos().immutable());
        }
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        BlockPos pos = event.getPos();
        BlockState state = event.getState();

        // Remove from waystone registry
        if (isWaystoneBlock(state)) {
            Set<BlockPos> positions = waystoneRegistry.get(getDimensionKey((Level) event.getLevel()));
            if (positions != null) positions.remove(pos);
        }

        // Remove from network (works for both waystones and relay nodes)
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            WaystoneNetwork network = WaystoneNetwork.get(serverLevel);
            network.removeNode(pos);
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;

        Set<BlockPos> positions = waystoneRegistry.computeIfAbsent(
                getDimensionKey(serverLevel), k -> ConcurrentHashMap.newKeySet());

        for (var entry : chunk.getBlockEntities().entrySet()) {
            BlockPos pos = entry.getKey();
            if (isWaystoneBlock(chunk.getBlockState(pos))) {
                positions.add(pos.immutable());
            }
        }
    }

    // ========== Aura effects ==========

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        Set<BlockPos> waystones = waystoneRegistry.getOrDefault(
                getDimensionKey(serverLevel), Collections.emptySet());
        if (waystones.isEmpty()) return;

        WaystoneNetwork network = WaystoneNetwork.get(serverLevel);
        long gameTime = serverLevel.getGameTime();

        // Player regeneration - every 20 ticks (1 second)
        if (gameTime % REGEN_INTERVAL_TICKS == 0) {
            for (Player player : serverLevel.players()) {
                BlockPos playerPos = player.blockPosition();
                BlockPos ws = network.findWaystoneForHealing(playerPos, serverLevel, waystones);
                if (ws != null) {
                    player.addEffect(new MobEffectInstance(
                            MobEffects.REGENERATION,
                            30,  // 1.5 seconds
                            4,   // Regeneration V
                            false, true, true
                    ));
                }
            }
        }

        // Monster repulsion
        int monsterRadius = Config.baseMonsterRadius;
        for (Entity entity : serverLevel.getEntities().getAll()) {
            if (!(entity instanceof Mob mob) || !(mob instanceof Enemy) || mob.isDeadOrDying()) continue;

            BlockPos mobPos = mob.blockPosition();
            Vec3 mobVec = mob.position();

            // Check each waystone network
            for (BlockPos ws : waystones) {
                if (!serverLevel.isLoaded(ws)) continue;

                WaystoneNetwork.AuraCache cache = network.getAura(ws);
                if (cache == null) continue;

                double r = cache.circle().radius() + monsterRadius;
                WaystoneNetwork.Vec2d v = WaystoneNetwork.Vec2d.from(mobPos);
                double hDistSq = cache.circle().center().distSqr(v);

                if (hDistSq <= r * r) {
                    double vDist = Math.abs(mobPos.getY() - ws.getY());
                    if (vDist <= r) {
                        // Mob is inside protection zone - push it out
                        Vec3 center = new Vec3(cache.circle().center().x(), mobVec.y, cache.circle().center().z());
                        Vec3 away = mobVec.subtract(center);
                        double hLen = Math.sqrt(away.x * away.x + away.z * away.z);
                        if (hLen > 0.01) {
                            // Normalize horizontal and scale
                            away = new Vec3(away.x / hLen * 0.15, 0, away.z / hLen * 0.15);
                            mob.setDeltaMovement(mob.getDeltaMovement().add(away));
                            mob.hurtMarked = true;
                        }
                        // Clear attack target
                        mob.setTarget(null);
                        break;
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onMobSpawnCheck(MobSpawnEvent.PositionCheck event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        WaystoneNetwork network = WaystoneNetwork.get(serverLevel);
        Set<BlockPos> waystones = waystoneRegistry.getOrDefault(
                getDimensionKey(serverLevel), Collections.emptySet());
        if (waystones.isEmpty()) return;

        BlockPos spawnPos = BlockPos.containing(event.getX(), event.getY(), event.getZ());
        if (network.isInMonsterProtection(spawnPos, serverLevel, waystones)) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    // ========== Boundary Particles ==========

    private static final int BOUNDARY_PARTICLES_PER_CIRCLE = 64;

    /**
     * Spawns visible boundary particles around a waystone's aura.
     * @param level       the server level
     * @param waystone    the waystone position
     * @param monsterR    monster protection radius (R_new)
     * @param healR       healing radius (H_new)
     */
    public static void spawnBoundaryParticles(ServerLevel level, BlockPos waystone, double monsterR, double healR) {
        WaystoneNetwork network = WaystoneNetwork.get(level);
        WaystoneNetwork.Vec2d center = network.getAura(waystone).circle().center();
        double cx = center.x();
        double cz = center.z();
        int baseY = waystone.getY();

        // Monster protection boundary (END_ROD = white sparkles, very visible):
        // dense horizontal rings every 2 blocks of height
        int topYi = baseY + (int) monsterR;
        int bottomYi = baseY - (int) monsterR;
        for (int y = bottomYi; y <= topYi; y += 2) {
            spawnCircle(level, cx, y, cz, monsterR, ParticleTypes.END_ROD);
        }
        // 8 vertical pillars around the cylinder
        spawnVerticalPillars(level, cx, baseY, cz, monsterR, ParticleTypes.END_ROD, 8);

        // Healing boundary (HAPPY_VILLAGER = green sparkles): single ring near player level
        if (healR > 0 && healR != monsterR) {
            for (int y = baseY - 1; y <= baseY + 1; y++) {
                spawnCircle(level, cx, y, cz, healR, ParticleTypes.HAPPY_VILLAGER);
            }
        }
    }

    private static void spawnCircle(ServerLevel level, double cx, int y, double cz, double radius,
                                     net.minecraft.core.particles.ParticleOptions particle) {
        for (int i = 0; i < BOUNDARY_PARTICLES_PER_CIRCLE; i++) {
            double angle = 2.0 * Math.PI * i / BOUNDARY_PARTICLES_PER_CIRCLE;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            level.sendParticles(particle, px, y + 0.5, pz, 1, 0, 0, 0, 0);
        }
    }

    private static void spawnVerticalPillars(ServerLevel level, double cx, int baseY, double cz,
                                              double radius, net.minecraft.core.particles.ParticleOptions particle,
                                              int pillarCount) {
        int topY = baseY + (int) radius;
        int bottomY = baseY - (int) radius;
        for (int p = 0; p < pillarCount; p++) {
            double angle = 2.0 * Math.PI * p / pillarCount;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            for (int y = bottomY; y <= topY; y += 2) {
                level.sendParticles(particle, px, y + 0.5, pz, 1, 0, 0, 0, 0);
            }
        }
    }
}
