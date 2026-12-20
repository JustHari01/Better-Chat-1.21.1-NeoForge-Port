/*
 * Adapted from Better Chat by wzz under Apache-2.0.
 * Modified by JustHari01 for the unofficial NeoForge 1.21.1 port.
 */
package com.wzz.butterchat.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ChatScreen.class, remap = false)
public abstract class ChatScreenMixin extends Screen {
    @Unique private long animationStartTime;
    @Unique private long closeStartTime;
    @Unique private boolean closing;
    @Unique private static final long ANIMATION_DURATION = 300;

    protected ChatScreenMixin(Component title) { super(title); }

    @Inject(remap = false, method = "init", at = @At("TAIL"))
    private void onInit(CallbackInfo ci) {
        animationStartTime = System.currentTimeMillis();
        closing = false;
    }

    @Redirect(remap = false, method = "keyPressed",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V", remap = false))
    private void delayChatClose(Minecraft client, Screen next) {
        if (next == null && client.screen == (Object) this) {
            if (!closing) {
                closing = true;
                closeStartTime = System.currentTimeMillis();
            }
        } else {
            client.setScreen(next);
        }
    }

    @Inject(remap = false, method = "render", at = @At("HEAD"))
    private void onRenderStart(GuiGraphics graphics, int x, int y, float tick, CallbackInfo ci) {
        long elapsed = System.currentTimeMillis() - (closing ? closeStartTime : animationStartTime);
        float progress = Mth.clamp((float) elapsed / ANIMATION_DURATION, 0.0f, 1.0f);
        if (closing) progress = 1.0f - progress;
        float eased = 1.0f - (float) Math.pow(1.0f - progress, 3);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(width / 2.0f, height, 0);
        float scale = 0.9f + eased * 0.1f;
        pose.scale(scale, scale, 1.0f);
        pose.translate(-width / 2.0f, -height + (1.0f - eased) * 30.0f, 0);
        RenderSystem.setShaderColor(1, 1, 1, eased);
    }

    @Inject(remap = false, method = "render", at = @At("RETURN"))
    private void onRenderEnd(GuiGraphics graphics, int x, int y, float tick, CallbackInfo ci) {
        graphics.pose().popPose();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (closing && System.currentTimeMillis() - closeStartTime >= ANIMATION_DURATION
                && minecraft != null && minecraft.screen == (Object) this) {
            minecraft.setScreen(null);
        }
    }
}
