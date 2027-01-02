package com.clearsight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;

final class KineticCompat {
    static final boolean INSTALLED = ModList.get().isLoaded("kinetic");

    private KineticCompat() {
    }

    static void renderMask(EntityRenderDispatcher dispatcher, Player player, double x, double y, double z,
                           float partialTick, PoseStack world, MultiBufferSource mask, int packedLight) {
        if (!(player instanceof AbstractClientPlayer clientPlayer)
                || !(dispatcher.getRenderer(clientPlayer) instanceof PlayerRenderer renderer)) {
            return;
        }

        // Match the dispatcher's origin, including crouch. Isolate transforms from
        // listeners that push in Pre but never receive Post when Kinetic cancels.
        Vec3 offset = renderer.getRenderOffset(clientPlayer, partialTick);
        PoseStack poses = new PoseStack();
        poses.last().pose().set(world.last().pose());
        poses.last().normal().set(world.last().normal());
        poses.translate(x + offset.x, y + offset.y, z + offset.z);

        // GD656Peek and Kinetic apply tilt and remote motion in Pre, before the
        // custom renderer runs. Never proceed to the vanilla body if they opt out.
        MinecraftForge.EVENT_BUS.post(new RenderPlayerEvent.Pre(clientPlayer, renderer, partialTick,
                poses, mask, packedLight));
    }
}
