package com.clearsight;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.io.IOException;

final class GlowPostProcessor implements AutoCloseable {
    private static ShaderInstance blurShader;
    private static ShaderInstance compositeShader;
    private final SilhouetteBuffers buffers = new SilhouetteBuffers();
    private final BufferBuilder quad = new BufferBuilder(256);
    private RenderTarget scene;
    private TextureTarget mask;
    private TextureTarget sceneColor;
    private TextureTarget horizontal;
    private TextureTarget bloom;
    private ShaderInstance previousShader;
    private boolean depthTest;
    private boolean depthWrite;
    private boolean cull;
    private boolean blend;
    private boolean polygonOffset;
    private float polygonOffsetFactor;
    private float polygonOffsetUnits;
    private int depthFunction;
    private int sourceRgb;
    private int destinationRgb;
    private int sourceAlpha;
    private int destinationAlpha;

    static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(ClearSight.MOD_ID, "glow_blur"),
                    DefaultVertexFormat.POSITION_TEX), shader -> blurShader = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(ClearSight.MOD_ID, "glow_composite"),
                    DefaultVertexFormat.POSITION_TEX), shader -> compositeShader = shader);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load Clear Sight glow shaders", exception);
        }
    }

    static boolean isReady() {
        return blurShader != null && compositeShader != null;
    }

    void begin(RenderTarget scene) {
        saveState(scene);
        ensureTargets();
        mask.clear(Minecraft.ON_OSX);
        mask.copyDepthFrom(scene);
        mask.bindWrite(true);
        buffers.begin(mask);
    }

    private void saveState(RenderTarget scene) {
        this.scene = scene;
        previousShader = RenderSystem.getShader();
        depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        blend = GL11.glIsEnabled(GL11.GL_BLEND);
        polygonOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        polygonOffsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        polygonOffsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        sourceRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        destinationRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        destinationAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
    }

    SilhouetteBuffers buffers() {
        return buffers;
    }

    void composite(RenderTarget current, Matrix4f projection) {
        if (current != scene || mask.width != current.width || mask.height != current.height) {
            return;
        }
        saveState(current);
        try {
            drawGlow(projection);
        } finally {
            restore();
        }
    }

    private void drawGlow(Matrix4f projection) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();

        float radius = ClearSightConfig.GLOW_RADIUS.get().floatValue();
        blurShader.safeGetUniform("DepthParams").set(projection.m22(), projection.m32());
        blurShader.setSampler("SceneDepth", mask.getDepthTextureId());
        blurShader.safeGetUniform("Direction").set(radius / (8.0F * mask.width), 0.0F);
        blurShader.safeGetUniform("FirstPass").set(1);
        blurShader.setSampler("Input", mask.getColorTextureId());
        horizontal.bindWrite(true);
        draw(blurShader);

        blurShader.safeGetUniform("Direction").set(0.0F, radius / (8.0F * mask.height));
        blurShader.safeGetUniform("FirstPass").set(0);
        blurShader.setSampler("Input", horizontal.getColorTextureId());
        bloom.bindWrite(true);
        draw(blurShader);

        compositeShader.setSampler("Mask", mask.getColorTextureId());
        compositeShader.setSampler("Bloom", bloom.getColorTextureId());
        compositeShader.setSampler("SceneDepth", mask.getDepthTextureId());
        compositeShader.safeGetUniform("TexelSize").set(1.0F / mask.width, 1.0F / mask.height);
        compositeShader.safeGetUniform("DepthParams").set(projection.m22(), projection.m32());
        compositeShader.safeGetUniform("GlowColor").set(ClearSightConfig.RED.get() / 255.0F,
                ClearSightConfig.GREEN.get() / 255.0F, ClearSightConfig.BLUE.get() / 255.0F);
        compositeShader.safeGetUniform("Strength").set(ClearSightConfig.GLOW_STRENGTH.get().floatValue()
                * ClearSightConfig.ALPHA.get() / 255.0F);
        copySceneColor();
        compositeShader.setSampler("SceneColor", sceneColor.getColorTextureId());
        scene.bindWrite(true);
        draw(compositeShader);
    }

    private void copySceneColor() {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scene.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneColor.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, scene.width, scene.height,
                0, 0, sceneColor.width, sceneColor.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }

    private void draw(ShaderInstance shader) {
        RenderSystem.setShader(() -> shader);
        quad.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        quad.vertex(-1, -1, 0).uv(0, 0).endVertex();
        quad.vertex(1, -1, 0).uv(1, 0).endVertex();
        quad.vertex(1, 1, 0).uv(1, 1).endVertex();
        quad.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(quad.end());
    }

    void endCapture() {
        try {
            buffers.endBatch();
        } finally {
            restore();
        }
    }

    private void restore() {
        scene.bindWrite(true);
        RenderSystem.depthMask(depthWrite);
        RenderSystem.depthFunc(depthFunction);
        if (depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.polygonOffset(polygonOffsetFactor, polygonOffsetUnits);
        if (polygonOffset) RenderSystem.enablePolygonOffset(); else RenderSystem.disablePolygonOffset();
        RenderSystem.blendFuncSeparate(sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
        if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        RenderSystem.setShader(() -> previousShader);
    }

    private void ensureTargets() {
        if (mask != null && mask.width == scene.width && mask.height == scene.height
                && mask.isStencilEnabled() == scene.isStencilEnabled()) {
            return;
        }
        destroyTargets();
        mask = target(scene.width, scene.height, true);
        sceneColor = target(scene.width, scene.height, false);
        if (scene.isStencilEnabled()) {
            mask.enableStencil();
        }
        int halfWidth = Math.max(1, (scene.width + 1) / 2);
        int halfHeight = Math.max(1, (scene.height + 1) / 2);
        horizontal = target(halfWidth, halfHeight, false);
        bloom = target(halfWidth, halfHeight, false);
    }

    private static TextureTarget target(int width, int height, boolean depth) {
        TextureTarget target = new TextureTarget(width, height, depth, Minecraft.ON_OSX);
        target.setClearColor(0, 0, 0, 0);
        target.setFilterMode(depth ? GL11.GL_NEAREST : GL11.GL_LINEAR);
        return target;
    }

    private void destroyTargets() {
        if (mask != null) mask.destroyBuffers();
        if (sceneColor != null) sceneColor.destroyBuffers();
        if (horizontal != null) horizontal.destroyBuffers();
        if (bloom != null) bloom.destroyBuffers();
        mask = null;
        sceneColor = null;
        horizontal = null;
        bloom = null;
    }

    @Override
    public void close() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(this::close);
            return;
        }
        destroyTargets();
        buffers.clearCache();
    }
}
