package com.clearsight;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

public final class OutlineConfigScreen extends Screen {
    private static final int SLIDER_WIDTH = 280;

    private final Screen parent;

    public OutlineConfigScreen(Screen parent) {
        super(Component.translatable("screen.clear_sight.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = (this.width - SLIDER_WIDTH) / 2;
        int top = Math.max(4, (this.height - 238) / 2);

        addToggle(left, top + 28, ClearSightConfig.SHOW_HOSTILE_MOBS, "screen.clear_sight.hostile_mobs");
        addToggle(left, top + 52, ClearSightConfig.SHOW_ENEMY_PLAYERS, "screen.clear_sight.enemy_players");
        addColorSlider(left, top + 82, ClearSightConfig.RED, "screen.clear_sight.red");
        addColorSlider(left + 144, top + 82, ClearSightConfig.GREEN, "screen.clear_sight.green");
        addColorSlider(left, top + 106, ClearSightConfig.BLUE, "screen.clear_sight.blue");
        addColorSlider(left + 144, top + 106, ClearSightConfig.ALPHA, "screen.clear_sight.alpha");
        addRenderableWidget(new GlowSlider(left, top + 132, ClearSightConfig.GLOW_RADIUS, false));
        addRenderableWidget(new GlowSlider(left, top + 156, ClearSightConfig.GLOW_STRENGTH, true));
        addRenderableWidget(new DistanceSlider(left, top + 180, ClearSightConfig.MAX_DISTANCE));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
                .bounds(left, top + 210, SLIDER_WIDTH, 20)
                .build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        int top = Math.max(4, (this.height - 238) / 2);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, top + 4, 0xFFFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);

        int color = 0xFF000000
                | (ClearSightConfig.RED.get() << 16)
                | (ClearSightConfig.GREEN.get() << 8)
                | ClearSightConfig.BLUE.get();
        int swatchX = this.width / 2 + 92;
        int swatchY = top + 2;
        graphics.fill(swatchX, swatchY, swatchX + 16, swatchY + 16, color);
        graphics.renderOutline(swatchX, swatchY, 16, 16, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        ClearSightConfig.SPEC.save();
        this.minecraft.setScreen(parent);
    }

    private void addToggle(int x, int y, ForgeConfigSpec.BooleanValue setting, String translationKey) {
        Button button = Button.builder(toggleLabel(translationKey, setting.get()), pressed -> {
            setting.set(!setting.get());
            pressed.setMessage(toggleLabel(translationKey, setting.get()));
        }).bounds(x, y, SLIDER_WIDTH, 20).build();
        addRenderableWidget(button);
    }

    private void addColorSlider(int x, int y, ForgeConfigSpec.IntValue setting, String translationKey) {
        addRenderableWidget(new ColorSlider(x, y, 136, setting, translationKey));
    }

    private static Component toggleLabel(String translationKey, boolean enabled) {
        return Component.translatable(translationKey, Component.translatable(
                enabled ? "screen.clear_sight.enabled" : "screen.clear_sight.disabled"));
    }

    private static final class ColorSlider extends AbstractSliderButton {
        private final ForgeConfigSpec.IntValue setting;
        private final String translationKey;

        private ColorSlider(int x, int y, int width, ForgeConfigSpec.IntValue setting, String translationKey) {
            super(x, y, width, 20, Component.empty(), setting.get() / 255.0D);
            this.setting = setting;
            this.translationKey = translationKey;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable(translationKey, settingValue()));
        }

        @Override
        protected void applyValue() {
            setting.set(settingValue());
            updateMessage();
        }

        private int settingValue() {
            return (int) Math.round(value * 255.0D);
        }
    }

    private static final class GlowSlider extends AbstractSliderButton {
        private final ForgeConfigSpec.DoubleValue setting;
        private final boolean strength;

        private GlowSlider(int x, int y, ForgeConfigSpec.DoubleValue setting, boolean strength) {
            super(x, y, SLIDER_WIDTH, 20, Component.empty(),
                    strength ? setting.get() / 2.0D : (setting.get() - 2.0D) / 22.0D);
            this.setting = setting;
            this.strength = strength;
            updateMessage();
        }

        private double settingValue() {
            return strength ? Math.round(value * 200.0D) / 100.0D : Math.round(2.0D + value * 22.0D);
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable(strength ? "screen.clear_sight.glow_strength"
                    : "screen.clear_sight.glow_radius", (int) Math.round(settingValue() * (strength ? 100 : 1))));
        }

        @Override
        protected void applyValue() {
            setting.set(settingValue());
            updateMessage();
        }
    }

    private static final class DistanceSlider extends AbstractSliderButton {
        private final ForgeConfigSpec.DoubleValue setting;

        private DistanceSlider(int x, int y, ForgeConfigSpec.DoubleValue setting) {
            super(x, y, SLIDER_WIDTH, 20, Component.empty(), setting.get() / 256.0D);
            this.setting = setting;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int distance = settingValue();
            setMessage(Component.translatable(
                    distance == 0 ? "screen.clear_sight.unlimited" : "screen.clear_sight.max_distance",
                    distance
            ));
        }

        @Override
        protected void applyValue() {
            setting.set((double) settingValue());
            updateMessage();
        }

        private int settingValue() {
            return (int) Math.round(value * 256.0D);
        }
    }
}
