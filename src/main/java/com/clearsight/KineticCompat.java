package com.clearsight;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class KineticCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MOD_ID = "kinetic";
    private static final String KINETIC_MAIN = "com.kinetic.Kinetic";
    private static final String RENDERER_EVENTS = "com.kinetic.client.event.RegisterEntityRenderersEvent";
    private static final String CAPABILITY_PROVIDER = "com.kinetic.capability.PlayerAnimatableCapabilityProvider";
    private static final String CLIENT_CONFIG = "com.kinetic.config.ClientConfig";

    private static final boolean INSTALLED = ModList.get().isLoaded(MOD_ID);
    private static boolean resolved;
    private static boolean apiAvailable;
    private static boolean warned;
    private static Method getPlayerRenderer;
    private static Method renderPlayer;
    private static Field playerCapability;
    private static Method kineticAvailable;
    private static Field disableOtherModel;
    private static Method getConfigValue;
    private static Method isInitializedAndEnabled;

    private KineticCompat() {
    }

    static PlayerRendererMode mode(Player player) {
        if (!INSTALLED) {
            return PlayerRendererMode.VANILLA;
        }
        if (!resolve()) {
            return PlayerRendererMode.UNSUPPORTED;
        }

        try {
            if (!(boolean) kineticAvailable.invoke(null)
                    || (boolean) getConfigValue.invoke(disableOtherModel.get(null))) {
                return PlayerRendererMode.VANILLA;
            }
            Capability<?> capability = (Capability<?>) playerCapability.get(null);
            Object animatable = getCapability(player, capability);
            if (animatable == null) {
                return PlayerRendererMode.VANILLA;
            }
            if (isInitializedAndEnabled == null) {
                isInitializedAndEnabled = animatable.getClass().getMethod("isInitializedAndEnabled");
            }
            return (boolean) isInitializedAndEnabled.invoke(animatable)
                    ? PlayerRendererMode.KINETIC : PlayerRendererMode.VANILLA;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnOnce("Could not inspect the Kinetic player model; its outline is disabled", exception);
            return PlayerRendererMode.UNSUPPORTED;
        }
    }

    static Object playerRenderer() {
        try {
            return getPlayerRenderer.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnOnce("Could not obtain the Kinetic player renderer; its outline is disabled", exception);
            return null;
        }
    }

    static boolean render(Object renderer, Player player, float entityYaw, float partialTick, PoseStack poses,
                          MultiBufferSource buffers, int packedLight) {
        try {
            renderPlayer.invoke(renderer, player, entityYaw, partialTick, poses, buffers, packedLight);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnOnce("Could not render a Kinetic player model; its outline is disabled", exception);
            return false;
        }
    }

    private static boolean resolve() {
        if (resolved) {
            return apiAvailable;
        }
        resolved = true;
        try {
            ClassLoader loader = KineticCompat.class.getClassLoader();
            Class<?> kinetic = Class.forName(KINETIC_MAIN, false, loader);
            Class<?> rendererEvents = Class.forName(RENDERER_EVENTS, false, loader);
            Class<?> provider = Class.forName(CAPABILITY_PROVIDER, false, loader);
            Class<?> clientConfig = Class.forName(CLIENT_CONFIG, false, loader);
            kineticAvailable = kinetic.getMethod("isAvailable");
            getPlayerRenderer = rendererEvents.getMethod("getPlayerRenderer");
            renderPlayer = findRenderMethod(getPlayerRenderer.getReturnType());
            playerCapability = provider.getField("CAP");
            disableOtherModel = clientConfig.getField("DISABLE_OTHER_MODEL");
            getConfigValue = disableOtherModel.getType().getMethod("get");
            apiAvailable = true;
            return true;
        } catch (ReflectiveOperationException | LinkageError exception) {
            warnOnce("Kinetic is installed, but its player renderer API is unavailable", exception);
            return false;
        }
    }

    private static Method findRenderMethod(Class<?> rendererType) throws NoSuchMethodException {
        for (Method method : rendererType.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length == 6 && parameters[0] == Player.class
                    && parameters[1] == float.class && parameters[2] == float.class
                    && parameters[3] == PoseStack.class && parameters[4] == MultiBufferSource.class
                    && parameters[5] == int.class && method.getReturnType() == void.class) {
                return method;
            }
        }
        throw new NoSuchMethodException("Kinetic player renderer signature not found");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object getCapability(Player player, Capability<?> capability) {
        return player.getCapability((Capability) capability).orElse(null);
    }

    private static void warnOnce(String message, Throwable exception) {
        if (!warned) {
            warned = true;
            LOGGER.warn(message, exception);
        }
    }

    enum PlayerRendererMode {
        VANILLA,
        KINETIC,
        UNSUPPORTED
    }
}
