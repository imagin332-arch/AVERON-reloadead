package com.averon.gui;

import com.averon.config.ClientSettings;
import com.averon.modules.interfacemod.MainMenuModule;
import com.averon.render.Render2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

import java.util.Random;

/**
 * Стиль AVERON для ванильных меню Minecraft (пауза, настройки, выбор мира, сервера и т.д.):
 * тёмный космический фон и кнопки в стиле клиента. Вызывается из ScreenStyleMixin.
 * Выключается настройкой Interface → Main Menu → Style all menus.
 */
public final class MenuStyle {
    private MenuStyle() {}

    private static double[] sx, sy, sPhase;
    private static int[] sSize;
    private static int starW = -1, starH = -1;

    /** Нужно ли красить этот экран. Свои экраны AVERON рисуют себя сами. */
    public static boolean applies(Object screen) {
        if (!MainMenuModule.styleAll()) return false;
        if (screen == null) return false;
        return !screen.getClass().getName().startsWith("com.averon.");
    }

    private static void initStars(int w, int h) {
        Random g = new Random(1337);
        int n = Math.max(60, w * h / 2600);
        sx = new double[n];
        sy = new double[n];
        sPhase = new double[n];
        sSize = new int[n];
        for (int i = 0; i < n; i++) {
            sx[i] = g.nextDouble() * w;
            sy[i] = g.nextDouble() * h;
            sPhase[i] = g.nextDouble() * Math.PI * 2;
            sSize[i] = g.nextDouble() < 0.85 ? 1 : 2;
        }
        starW = w;
        starH = h;
    }

    /** Фон: в мире — затемнение поверх игры, вне мира — космос со звёздами. */
    public static void drawBackground(GuiGraphicsExtractor g, int w, int h) {
        Render2D r = new Render2D(g);
        boolean inWorld = Minecraft.getInstance().level != null;
        double t = System.currentTimeMillis() / 1000.0;
        if (inWorld) {
            r.rect(0, 0, w, h, 0xB0050010);
            // плавно переливающийся фиолетово-розовый фон (полосы по 24 px, дёшево)
            if (ClientSettings.menuFx > 0) {
                for (int y = 0; y < h; y += 24) {
                    double u = 0.5 + 0.5 * Math.sin(t * 0.55 + y * 0.012);
                    int col = Render2D.lerpColor(Theme.NEON_A, Theme.NEON_B, u);
                    r.rect(0, y, w, Math.min(h, y + 24), Render2D.alpha(col, 0.07 + 0.06 * u));
                }
            }
            r.rect(0, 0, w, 2, Theme.neon(t * 1.1));
            return;
        }
        if (starW != w || starH != h) initStars(w, h);
        r.rect(0, 0, w, h, 0xFF02020A);
        for (int i = 0; i < sx.length; i++) {
            double tw = 0.5 + 0.5 * Math.sin(t * 1.3 + sPhase[i]);
            int a = (int) (60 + 150 * tw);
            int x = (int) sx[i], y = (int) sy[i];
            r.rect(x, y, x + sSize[i], y + sSize[i], (a << 24) | 0xD8E0FF);
        }
        r.rect(0, 0, w, 2, Theme.neon(t * 1.1));
    }

    /** Перекрашивает кнопки экрана в стиль AVERON (поверх ванильных). */
    public static void drawButtons(Screen screen, GuiGraphicsExtractor g) {
        Render2D r = null;
        for (var child : screen.children()) {
            if (!(child instanceof AbstractButton b)) continue;
            if (!b.visible) continue;
            String label = b.getMessage().getString();
            if (label == null || label.isEmpty()) continue; // иконочные кнопки не трогаем
            if (r == null) r = new Render2D(g);

            int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
            boolean active = b.isActive();
            boolean hover = active && b.isHoveredOrFocused();
            int rad = h >= 16 ? 5 : 3;
            int border = hover ? Theme.TITLE_ACCENT : Theme.TITLE_BORDER;
            int fill = !active ? 0xA00E0E18 : hover ? 0xF03A2E7A : 0xE0121226;
            int text = !active ? 0xFF6E6E80 : hover ? 0xFFFFFFFF : Theme.TITLE_TEXT;
            r.roundRect(x, y, x + w, y + h, rad, border);
            r.roundRect(x + 1, y + 1, x + w - 1, y + h - 1, Math.max(2, rad - 1), fill);
            r.scissor(x + 2, y, x + w - 2, y + h);
            r.textCentered(label, x + w / 2, y + (h - r.fontHeight()) / 2 + 1, text);
            r.endScissor();
        }
    }
}
