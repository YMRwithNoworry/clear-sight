package com.clearsight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

public final class EnemyOutlineRenderer {
    private static final long CACHE_INTERVAL_NANOS = 50_000_000L;
    private final GlowPostProcessor glow = new GlowPostProcessor();
    private final List<LivingEntity> frameTargets = new ArrayList<>();
    private long nextTargetCheck;
    private List<LivingEntity> candidates = List.of();
    private ClientLevel lastLevel;
    private boolean maskReady;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRenderLevel(RenderLevelStageEvent event) {
        // Potion particles and the Fabulous transparency pass run after entities.
        // Add the halo to the finished scene while retaining the pre-particle depth.
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && maskReady) {
            maskReady = false;
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == lastLevel && minecraft.player != null) {
                glow.composite(minecraft.getMainRenderTarget(), event.getProjectionMatrix());
            }
            return;
        }
        // Capture at the entity stage, while Forge exposes the same camera pose stack used by
        // vanilla entity rendering. Rendering after the level has finished can inherit a later
        // pass's matrix state and make the screen-space glow drift away from the model.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        maskReady = false;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || !GlowPostProcessor.isReady()) {
            return;
        }
        if (ClearSightConfig.ALPHA.get() == 0 || ClearSightConfig.GLOW_STRENGTH.get() == 0.0D) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        long now = System.nanoTime();
        if (minecraft.level != lastLevel || now >= nextTargetCheck) {
            double radius = ClearSightConfig.MAX_DISTANCE.get();
            if (radius == 0.0D) {
                radius = minecraft.options.renderDistance().get() * 16.0D;
            }
            candidates = minecraft.level.getEntitiesOfClass(LivingEntity.class,
                    minecraft.player.getBoundingBox().inflate(radius), entity -> entity != minecraft.player);
            lastLevel = minecraft.level;
            nextTargetCheck = now + CACHE_INTERVAL_NANOS;
        }
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        frameTargets.clear();
        float partialTick = event.getPartialTick();
        for (LivingEntity enemy : candidates) {
            if (isEnemy(minecraft, enemy) && !enemy.isInvisibleTo(minecraft.player)
                    && dispatcher.shouldRender(enemy, event.getFrustum(), camera.x, camera.y, camera.z)
                    && dispatcher.getRenderer(enemy) instanceof LivingEntityRenderer<?, ?>
                    && hasClearLineOfSight(minecraft, enemy, camera, partialTick)) {
                frameTargets.add(enemy);
            }
        }
        if (frameTargets.isEmpty()) {
            return;
        }

        glow.begin(minecraft.getMainRenderTarget());
        try {
            PoseStack poses = event.getPoseStack();
            Object kineticRenderer = null;
            boolean checkedKineticRenderer = false;
            for (LivingEntity enemy : frameTargets) {
                KineticCompat.PlayerRendererMode kineticMode = enemy instanceof Player player
                        ? KineticCompat.mode(player) : KineticCompat.PlayerRendererMode.VANILLA;
                if (kineticMode == KineticCompat.PlayerRendererMode.UNSUPPORTED) {
                    continue;
                }
                if (kineticMode == KineticCompat.PlayerRendererMode.KINETIC) {
                    if (!checkedKineticRenderer) {
                        kineticRenderer = KineticCompat.playerRenderer();
                        checkedKineticRenderer = true;
                    }
                    if (kineticRenderer == null) {
                        continue;
                    }
                }
                double x = Mth.lerp(partialTick, enemy.xOld, enemy.getX()) - camera.x;
                double y = Mth.lerp(partialTick, enemy.yOld, enemy.getY()) - camera.y;
                double z = Mth.lerp(partialTick, enemy.zOld, enemy.getZ()) - camera.z;
                float entityYaw = Mth.rotLerp(partialTick, enemy.yRotO, enemy.getYRot());
                int packedLight = dispatcher.getPackedLightCoords(enemy, partialTick);
                if (kineticMode == KineticCompat.PlayerRendererMode.KINETIC) {
                    // Kinetic replaces the player's renderer through RenderPlayerEvent, so it is
                    // not available from EntityRenderDispatcher. Keep the same world-space
                    // contract as dispatcher.render and let the Kinetic renderer handle the model.
                    poses.pushPose();
                    try {
                        poses.translate(x, y, z);
                        KineticCompat.render(kineticRenderer, (Player) enemy, entityYaw, partialTick,
                                poses, glow.buffers(), packedLight);
                    } finally {
                        poses.popPose();
                    }
                } else {
                    // Use the vanilla entry point so renderer offsets, pose setup and the
                    // entity's interpolated orientation match the model on the main pass.
                    dispatcher.render(enemy, x, y, z, entityYaw, partialTick,
                            poses, glow.buffers(), packedLight);
                }
            }
        } finally {
            glow.endCapture();
        }
        maskReady = true;
    }

    @SubscribeEvent
    public void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        maskReady = false;
        candidates = List.of();
        frameTargets.clear();
        lastLevel = null;
        glow.close();
    }

    private boolean isEnemy(Minecraft minecraft, LivingEntity entity) {
        if (entity == minecraft.player || entity.isRemoved() || !entity.isAlive() || entity.isSpectator()) {
            return false;
        }
        double distance = ClearSightConfig.MAX_DISTANCE.get();
        if (distance > 0.0D && minecraft.player.distanceToSqr(entity) > distance * distance) {
            return false;
        }
        if (entity instanceof Player) {
            return ClearSightConfig.SHOW_ENEMY_PLAYERS.get() && !minecraft.player.isAlliedTo(entity);
        }
        return ClearSightConfig.SHOW_HOSTILE_MOBS.get() && entity instanceof Mob
                && !entity.getType().getCategory().isFriendly();
    }

    private boolean hasClearLineOfSight(Minecraft minecraft, LivingEntity entity, Vec3 camera, float partialTick) {
        // Match the rendered pose instead of testing the next simulation-tick position.
        AABB bounds = entity.getBoundingBox().move(
                Mth.lerp(partialTick, entity.xOld, entity.getX()) - entity.getX(),
                Mth.lerp(partialTick, entity.yOld, entity.getY()) - entity.getY(),
                Mth.lerp(partialTick, entity.zOld, entity.getZ()) - entity.getZ());
        Vec3 center = bounds.getCenter();
        Vec3 right = new Vec3(-(center.z - camera.z), 0.0D, center.x - camera.x).normalize()
                .scale(entity.getBbWidth() * 0.4D);
        double height = bounds.getYsize();
        // Keep partially visible models eligible. The mask's scene-depth test clips
        // their occluded pixels without toggling the entire halo at cover edges.
        return hasClearRay(minecraft, camera, new Vec3(center.x, bounds.minY + height * 0.14D, center.z))
                || hasClearRay(minecraft, camera, center)
                || hasClearRay(minecraft, camera, new Vec3(center.x, bounds.minY + height * 0.88D, center.z))
                || hasClearRay(minecraft, camera, center.add(right))
                || hasClearRay(minecraft, camera, center.subtract(right));
    }

    private boolean hasClearRay(Minecraft minecraft, Vec3 from, Vec3 to) {
        return minecraft.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, minecraft.player)).getType() == HitResult.Type.MISS;
    }
}
