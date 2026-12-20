package com.clearsight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.List;

public final class EnemyOutlineRenderer {
    private static final long CACHE_INTERVAL_NANOS = 50_000_000L;
    private long nextVisibilityCheck;
    private List<LivingEntity> visibleEnemies = List.of();
    private ClientLevel lastLevel;
    private Player lastPlayer;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            lastLevel = null;
            lastPlayer = null;
            visibleEnemies = List.of();
            return;
        }

        long now = System.nanoTime();
        if (minecraft.level != lastLevel || minecraft.player != lastPlayer || now >= nextVisibilityCheck) {
            refreshVisibleEnemies(minecraft);
            lastLevel = minecraft.level;
            lastPlayer = minecraft.player;
            nextVisibilityCheck = now + CACHE_INTERVAL_NANOS;
        }

        if (visibleEnemies.isEmpty()) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        OutlineBufferSource outlineBuffer = minecraft.renderBuffers().outlineBufferSource();
        outlineBuffer.setColor(
                ClearSightConfig.RED.get(),
                ClearSightConfig.GREEN.get(),
                ClearSightConfig.BLUE.get(),
                ClearSightConfig.ALPHA.get()
        );

        Vec3 cameraPosition = event.getCamera().getPosition();
        float partialTick = event.getPartialTick();
        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();

        poseStack.pushPose();
        try {
            for (LivingEntity enemy : visibleEnemies) {
                if (!enemy.isAlive() || enemy.isRemoved()) {
                    continue;
                }

                double x = lerp(partialTick, enemy.xOld, enemy.getX()) - cameraPosition.x;
                double y = lerp(partialTick, enemy.yOld, enemy.getY()) - cameraPosition.y;
                double z = lerp(partialTick, enemy.zOld, enemy.getZ()) - cameraPosition.z;
                if (!dispatcher.shouldRender(enemy, event.getFrustum(), x, y, z)) {
                    continue;
                }

                EntityRenderer<? super LivingEntity> renderer = dispatcher.getRenderer(enemy);
                if (!(renderer instanceof LivingEntityRenderer<?, ?>)) {
                    continue;
                }

                float bodyYaw = lerpRotation(partialTick, enemy.yBodyRotO, enemy.yBodyRot);

                poseStack.pushPose();
                try {
                    poseStack.translate(x, y, z);
                    renderer.render(enemy, bodyYaw, partialTick, poseStack, outlineBuffer,
                            dispatcher.getPackedLightCoords(enemy, partialTick));
                } finally {
                    poseStack.popPose();
                }
            }
        } finally {
            poseStack.popPose();
            outlineBuffer.endOutlineBatch();
        }
    }

    private void refreshVisibleEnemies(Minecraft minecraft) {
        double maxDistance = ClearSightConfig.MAX_DISTANCE.get();
        double radius = maxDistance > 0.0D
                ? maxDistance
                : minecraft.options.renderDistance().get() * 16.0D;
        boolean showHostileMobs = ClearSightConfig.SHOW_HOSTILE_MOBS.get();
        boolean showEnemyPlayers = ClearSightConfig.SHOW_ENEMY_PLAYERS.get();

        visibleEnemies = minecraft.level.getEntitiesOfClass(
                LivingEntity.class,
                minecraft.player.getBoundingBox().inflate(radius),
                entity -> isEnemy(minecraft, entity, showHostileMobs, showEnemyPlayers, maxDistance)
                        && hasClearLineOfSight(minecraft, entity)
        );
    }

    private boolean isEnemy(Minecraft minecraft, LivingEntity entity, boolean showHostileMobs,
                            boolean showEnemyPlayers, double maxDistance) {
        if (entity == minecraft.player || entity.isRemoved() || !entity.isAlive()) {
            return false;
        }

        if (maxDistance > 0.0D && minecraft.player.distanceToSqr(entity) > maxDistance * maxDistance) {
            return false;
        }

        if (entity instanceof Player otherPlayer) {
            if (!showEnemyPlayers || !otherPlayer.isAlive()) {
                return false;
            }

            var ownTeam = minecraft.player.getTeam();
            var otherTeam = otherPlayer.getTeam();
            return ownTeam == null || otherTeam == null || !ownTeam.isAlliedTo(otherTeam);
        }

        return showHostileMobs
                && entity instanceof Mob mob
                && !mob.getType().getCategory().isFriendly();
    }

    private boolean hasClearLineOfSight(Minecraft minecraft, LivingEntity entity) {
        Vec3 eyePosition = minecraft.player.getEyePosition();
        AABB bounds = entity.getBoundingBox();
        double widthOffset = Math.max(0.04D, (bounds.maxX - bounds.minX) * 0.4D);
        double centerX = (bounds.minX + bounds.maxX) * 0.5D;
        double centerZ = (bounds.minZ + bounds.maxZ) * 0.5D;
        double height = bounds.maxY - bounds.minY;

        return hasClearRay(minecraft, eyePosition, new Vec3(centerX, bounds.minY + height * 0.14D, centerZ))
                && hasClearRay(minecraft, eyePosition, new Vec3(centerX, bounds.minY + height * 0.50D, centerZ))
                && hasClearRay(minecraft, eyePosition, new Vec3(centerX, bounds.minY + height * 0.88D, centerZ))
                && hasClearRay(minecraft, eyePosition,
                new Vec3(centerX + widthOffset, bounds.minY + height * 0.64D, centerZ))
                && hasClearRay(minecraft, eyePosition,
                new Vec3(centerX - widthOffset, bounds.minY + height * 0.64D, centerZ));
    }

    private boolean hasClearRay(Minecraft minecraft, Vec3 eyePosition, Vec3 targetPosition) {
        return minecraft.level.clip(new ClipContext(
                eyePosition,
                targetPosition,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                minecraft.player
        )).getType() == HitResult.Type.MISS;
    }

    private static double lerp(float partialTick, double previous, double current) {
        return previous + (current - previous) * partialTick;
    }

    private static float lerpRotation(float partialTick, float previous, float current) {
        float difference = net.minecraft.util.Mth.wrapDegrees(current - previous);
        return previous + difference * partialTick;
    }
}
