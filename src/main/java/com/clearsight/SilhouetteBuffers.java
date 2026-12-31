package com.clearsight;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.lwjgl.opengl.GL11;

import java.util.IdentityHashMap;
import java.util.Map;

final class SilhouetteBuffers implements MultiBufferSource {
    private final MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(new BufferBuilder(65536));
    private final Map<RenderType, RenderType> renderTypes = new IdentityHashMap<>();
    private RenderTarget target;

    void begin(RenderTarget target) {
        this.target = target;
    }

    @Override
    public VertexConsumer getBuffer(RenderType original) {
        RenderType outline = original.isOutline() ? original : original.outline().orElse(null);
        if (outline == null) {
            return MaskVertex.DISCARD;
        }
        VertexConsumer destination = buffers.getBuffer(renderTypes.computeIfAbsent(outline, this::createMaskType));
        return new MaskVertex(destination);
    }

    private RenderType createMaskType(RenderType outline) {
        return new RenderType("clear_sight_mask", outline.format(), outline.mode(), outline.bufferSize(),
                false, false, () -> {
                    outline.setupRenderState();
                    target.bindWrite(false);
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(GL11.GL_LEQUAL);
                    // Translucent layers may not have written the model's depth yet. Store
                    // it in the private mask so blur samples never inherit background depth.
                    RenderSystem.depthMask(true);
                    // Bias toward the camera for models already in the scene depth.
                    RenderSystem.enablePolygonOffset();
                    RenderSystem.polygonOffset(-1.0F, -1.0F);
                }, () -> {
                    RenderSystem.polygonOffset(0.0F, 0.0F);
                    RenderSystem.disablePolygonOffset();
                    outline.clearRenderState();
                }) {};
    }

    void endBatch() {
        buffers.endBatch();
    }

    void clearCache() {
        renderTypes.clear();
    }

    private static final class MaskVertex implements VertexConsumer {
        private static final MaskVertex DISCARD = new MaskVertex(null);
        private final VertexConsumer delegate;
        private double x;
        private double y;
        private double z;
        private float u;
        private float v;

        private MaskVertex(VertexConsumer delegate) {
            this.delegate = delegate;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public void endVertex() {
            if (delegate != null) {
                delegate.vertex(x, y, z).color(255, 255, 255, 255).uv(u, v).endVertex();
            }
        }

        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void defaultColor(int r, int g, int b, int a) {}
        @Override public void unsetDefaultColor() {}
    }
}
