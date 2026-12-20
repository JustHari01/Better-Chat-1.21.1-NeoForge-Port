/*
 * Adapted from Better Chat by wzz under Apache-2.0.
 * Modified by JustHari01 for the unofficial NeoForge 1.21.1 port.
 */
package com.wzz.butterchat.mixin;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;

import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

@Mixin(value = ChatComponent.class, remap = false)
public abstract class ChatComponentMixin {

    @Shadow
    @Final
    private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private int chatScrollbarPos;

    @Shadow
    private boolean newMessageSinceScroll;

    @Shadow
    public abstract int getWidth();

    @Shadow
    public abstract int getHeight();

    @Shadow
    public abstract double getScale();

    @Shadow
    public abstract int getLinesPerPage();

    @Shadow private boolean isChatHidden() { throw new AssertionError(); }

    @Shadow protected abstract boolean isChatFocused();

    @Shadow private int getMessageEndIndexAt(double p_249245_, double p_252282_) { throw new AssertionError(); }

    @Shadow private double screenToChatX(double p_240580_) { throw new AssertionError(); }

    @Shadow private double screenToChatY(double p_240548_) { throw new AssertionError(); }

    @Shadow private int getLineHeight() { throw new AssertionError(); }

    @Shadow private int getTagIconLeft(GuiMessage.Line p_240622_) { throw new AssertionError(); }

    @Shadow private void drawTagIcon(GuiGraphics p_283206_, int p_281677_, int p_281878_, GuiMessageTag.Icon p_282783_) { throw new AssertionError(); }

    @Unique
    private final Map<GuiMessage.Line, Long> lineAnimationTimes = new WeakHashMap<>();

    @Unique
    private static final long MESSAGE_SLIDE_IN_DURATION = 300;

    @Unique
    private GuiMessage.Line previousFirstLine;

    @Inject(remap = false, method = "addMessageToDisplayQueue", at = @At("HEAD"))
    private void beforeMessageAdded(GuiMessage message, CallbackInfo ci) {
        previousFirstLine = trimmedMessages.isEmpty() ? null : trimmedMessages.get(0);
    }

    @Inject(remap = false, method = "addMessageToDisplayQueue", at = @At("TAIL"))
    private void afterMessageAdded(GuiMessage message, CallbackInfo ci) {
        long now = System.currentTimeMillis();
        for (GuiMessage.Line line : trimmedMessages) {
            if (line == previousFirstLine) break;
            lineAnimationTimes.put(line, now);
        }
        previousFirstLine = null;
    }

    @Inject(remap = false, method = "render", at = @At("HEAD"), cancellable = true)
    private void customRender(GuiGraphics guiGraphics, int tickCount, int mouseX, int mouseY, boolean chatOpen, CallbackInfo ci) {
        if (this.isChatHidden()) {
            ci.cancel();
            return;
        }

        if (!this.isChatFocused() && this.chatScrollbarPos != 0) {
            this.chatScrollbarPos = 0;
        }

        int linesPerPage = this.getLinesPerPage();
        int totalLines = this.trimmedMessages.size();

        if (totalLines <= 0) {
            ci.cancel();
            return;
        }

        boolean isChatOpen = chatOpen;
        float scale = (float) this.getScale();
        int width = Mth.ceil((float) this.getWidth() / scale);
        int screenHeight = guiGraphics.guiHeight();

        guiGraphics.pose().pushPose();
        guiGraphics.pose().scale(scale, scale, 1.0F);
        guiGraphics.pose().translate(4.0F, 0.0F, 0.0F);

        int yBase = Mth.floor((float) (screenHeight - 40) / scale);
        int messageLineIndex = this.getMessageEndIndexAt(this.screenToChatX((double) mouseX), this.screenToChatY((double) mouseY));

        double chatOpacity = this.minecraft.options.chatOpacity().get() * 0.9 + 0.1;
        double bgOpacity = this.minecraft.options.textBackgroundOpacity().get();
        double lineSpacing = this.minecraft.options.chatLineSpacing().get();

        int lineHeight = this.getLineHeight();
        int lineOffset = (int) Math.round(-8.0 * (lineSpacing + 1.0) + 4.0 * lineSpacing);

        int renderedLines = 0;

        for (int i = 0; i + this.chatScrollbarPos < this.trimmedMessages.size() && i < linesPerPage; i++) {
            int lineIndex = i + this.chatScrollbarPos;
            GuiMessage.Line line = this.trimmedMessages.get(lineIndex);

            if (line == null) continue;

            int messageAge = tickCount - line.addedTime();

            // 检查消息是否应该显示
            if (messageAge >= 200 && !isChatOpen) {
                continue;
            }

            // 计算基础透明度（仅由时间因子决定）
            double timeFactor = isChatOpen ? 1.0 : getTimeFactor(messageAge);
            int textAlpha = (int) (255.0 * timeFactor * chatOpacity);
            int bgAlpha = (int) (255.0 * timeFactor * bgOpacity);

            renderedLines++;

            if (textAlpha <= 2) continue; // 降低阈值，减少闪烁

            int yPos = yBase - i * lineHeight;
            int textY = yPos + lineOffset;

            float xOffset = 0.0f;
            float fadeMultiplier = 1.0f;

            Long animStartTime = lineAnimationTimes.get(line);

            // 滑入动画（包含淡入）
            if (animStartTime != null) {
                long currentTime = System.currentTimeMillis();
                long elapsed = currentTime - animStartTime;
                if (elapsed < MESSAGE_SLIDE_IN_DURATION) {
                    float progress = (float) elapsed / MESSAGE_SLIDE_IN_DURATION;
                    float easedProgress = easeOutCubic(progress);
                    xOffset = -(1.0f - easedProgress) * 100.0f;
                    fadeMultiplier = easedProgress; // 滑入时才用淡入
                } else {
                    lineAnimationTimes.remove(line);
                }
            }

            // 滑出动画：只做水平位移，不再额外修改透明度，避免双重淡出闪烁
            if (!isChatOpen && messageAge > 160 && messageAge <= 200) {
                float fadeProgress = (float) (messageAge - 160) / 40.0f;
                float easedFade = easeInCubic(fadeProgress);
                xOffset = -easedFade * 120.0f;
                // 不再设置 fadeMultiplier
            }

            // 只应用淡入的透明度系数
            textAlpha = (int) (textAlpha * fadeMultiplier);
            bgAlpha = (int) (bgAlpha * fadeMultiplier);

            if (textAlpha <= 2) continue;

            // 绘制背景
            guiGraphics.pose().pushPose();
            guiGraphics.pose().translate(xOffset, 0.0F, 0.0F);

            guiGraphics.fill(-4, yPos - lineHeight, width + 4 + 4, yPos, bgAlpha << 24);

            // 绘制消息标签
            GuiMessageTag tag = line.tag();
            if (tag != null) {
                int tagColor = tag.indicatorColor() | (textAlpha << 24);
                guiGraphics.fill(-4, yPos - lineHeight, -2, yPos, tagColor);

                if (lineIndex == messageLineIndex && tag.icon() != null) {
                    int iconX = this.getTagIconLeft(line);
                    Objects.requireNonNull(this.minecraft.font);
                    int iconY = textY + 9;
                    this.drawTagIcon(guiGraphics, iconX, iconY, tag.icon());
                }
            }

            // 绘制文本
            int color = 16777215 + (textAlpha << 24);
            guiGraphics.drawString(this.minecraft.font, line.content(), 0, textY, color);

            guiGraphics.pose().popPose();
        }

        // 绘制队列提示
        long queueSize = this.minecraft.getChatListener().queueSize();
        if (queueSize > 0L) {
            int queueAlpha = (int) (128.0 * chatOpacity);
            int queueBgAlpha = (int) (255.0 * bgOpacity);

            guiGraphics.pose().pushPose();
            guiGraphics.pose().translate(0.0F, (float) yBase, 50.0F);
            guiGraphics.fill(-2, 0, width + 4, 9, queueBgAlpha << 24);
            guiGraphics.pose().translate(0.0F, 0.0F, 50.0F);
            guiGraphics.drawString(this.minecraft.font, Component.translatable("chat.queue", queueSize), 0, 1, 16777215 + (queueAlpha << 24));
            guiGraphics.pose().popPose();
        }

        // 绘制滚动条
        if (isChatOpen) {
            int lineHeightTotal = totalLines * lineHeight;
            int visibleHeight = renderedLines * lineHeight;
            int scrollbarPos = this.chatScrollbarPos * visibleHeight / totalLines - yBase;
            int scrollbarSize = visibleHeight * visibleHeight / lineHeightTotal;

            if (lineHeightTotal != visibleHeight) {
                int scrollbarAlpha = scrollbarPos > 0 ? 170 : 96;
                int scrollbarColor = this.newMessageSinceScroll ? 13382451 : 3355562;
                int scrollbarX = width + 4;

                guiGraphics.fill(scrollbarX, -scrollbarPos, scrollbarX + 2, -scrollbarPos - scrollbarSize, scrollbarColor + (scrollbarAlpha << 24));
                guiGraphics.fill(scrollbarX + 2, -scrollbarPos, scrollbarX + 1, -scrollbarPos - scrollbarSize, 13421772 + (scrollbarAlpha << 24));
            }
        }

        guiGraphics.pose().popPose();
        ci.cancel();
    }

    @Unique
    private static double getTimeFactor(int messageAge) {
        double factor = (double) messageAge / 200.0;
        factor = 1.0 - factor;
        factor *= 10.0;
        factor = Mth.clamp(factor, 0.0, 1.0);
        factor *= factor;
        return factor;
    }

    @Unique
    private float easeOutCubic(float x) {
        return 1 - (float) Math.pow(1 - x, 3);
    }

    @Unique
    private float easeInCubic(float x) {
        return (float) Math.pow(x, 3);
    }
}