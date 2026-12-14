package com.averon.util;

import com.averon.gui.Theme;
import com.averon.render.Render2D;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Аватарка сущности. У игрока рисуется лицо со скина (через рефлексию: имена классов
 * отрисовки лица менялись между версиями, поэтому сборка от них не зависит).
 * Если лицо нарисовать не удалось (или это моб) — цветной квадрат с первой буквой имени.
 */
public final class Avatar {
    private Avatar() {}

    private static final String[] FACE_CLASSES = {
            "net.minecraft.client.gui.components.PlayerFaceExtractor",
            "net.minecraft.client.gui.components.PlayerFaceRenderer",
            "net.minecraft.client.gui.PlayerFaceRenderer"
    };

    private static Method face;
    private static boolean faceTried, faceBroken;

    private static void resolve() {
        if (faceTried) return;
        faceTried = true;
        for (String cn : FACE_CLASSES) {
            try {
                Class<?> c = Class.forName(cn);
                for (Method m : c.getDeclaredMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (!Modifier.isStatic(m.getModifiers()) || p.length != 5) continue;
                    if (!p[1].getSimpleName().equals("PlayerSkin")) continue;
                    if (p[2] != int.class || p[3] != int.class || p[4] != int.class) continue;
                    m.setAccessible(true);
                    face = m;
                    return;
                }
            } catch (Throwable ignored) {
                // пробуем следующий вариант
            }
        }
    }

    /** Рисует аватар size x size в точке (x, y) текущей системы координат. */
    public static void draw(Render2D r, Entity e, String name, int x, int y, int size) {
        if (e != null && e.getClass().getSimpleName().contains("Player") && drawFace(r, e, x, y, size)) return;
        int base = e == null ? Theme.TITLE_ACCENT : com.averon.modules.render.EspModule.colorFor(e);
        r.roundRect(x, y, x + size, y + size, 4, 0xFF000000 | (base & 0xFFFFFF));
        r.roundRect(x + 1, y + 1, x + size - 1, y + size - 1, 3, 0xD0101018);
        String letter = (name == null || name.isEmpty()) ? "?" : name.substring(0, 1).toUpperCase();
        r.textCentered(letter, x + size / 2, y + (size - r.fontHeight()) / 2 + 1, base | 0xFF000000);
    }

    private static boolean drawFace(Render2D r, Entity e, int x, int y, int size) {
        if (faceBroken || r.getAlpha() < 0.05) return false;
        resolve();
        if (face == null) return false;
        try {
            Object skin = e.getClass().getMethod("getSkin").invoke(e);
            if (skin == null) return false;
            face.invoke(null, r.graphics(), skin, x, y, size);
            return true;
        } catch (Throwable t) {
            faceBroken = true;
            System.err.println("[AVERON] Player face draw failed, using letter avatars: " + t);
            return false;
        }
    }
}
