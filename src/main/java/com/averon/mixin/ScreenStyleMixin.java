package com.averon.mixin;

import com.averon.gui.MenuStyle;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Единый стиль AVERON для всех ванильных экранов. Цели указаны строкой и require = 0:
 * если в этой версии метод называется иначе, миксин просто не применится (игра работает как обычно).
 */
@Mixin(targets = "net.minecraft.client.gui.screens.Screen")
public abstract class ScreenStyleMixin {

    /** Фон: подменяем ванильный (панорама/размытие/земля) на AVERON. */
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true, require = 0)
    private void averon$background(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        Object self = this;
        if (!MenuStyle.applies(self)) return;
        Screen screen = (Screen) self;
        MenuStyle.drawBackground(graphics, screen.width, screen.height);
        ci.cancel();
    }

    /** Кнопки: рисуем поверх ванильных кнопок в стиле клиента. */
    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void averon$buttons(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        Object self = this;
        if (!MenuStyle.applies(self)) return;
        MenuStyle.drawButtons((Screen) self, graphics);
    }
}
