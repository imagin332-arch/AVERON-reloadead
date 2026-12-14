package com.averon.hud;

import com.averon.core.ModuleManager;
import com.averon.modules.combat.KillAuraModule;
import com.averon.render.Render2D;
import com.averon.setting.BoolSetting;
import com.averon.setting.ModeSetting;
import com.averon.setting.NumberSetting;
import com.averon.util.Avatar;
import com.averon.util.EntityUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * TargetHUD: аватар, ник и здоровье сущности под прицелом (и/или цели KillAura).
 * Показывается, только пока цель в радиусе удара (по умолчанию — дальность атаки игрока,
 * с учётом Reach), и пропадает, как только она отошла дальше. Все параметры настраиваются отдельно.
 */
public final class TargetHud extends HudElementModule {
    private static final int AV = 28;

    private final ModeSetting source = add(new ModeSetting("Source", "Both", "Crosshair", "KillAura", "Both"));
    private final ModeSetting rangeFrom = add(new ModeSetting("Range from", "Attack range", "Attack range", "Custom"));
    private final NumberSetting customRange = add(new NumberSetting("Custom range", 3.0, 1.0, 8.0, 0.1));
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting hostile = add(new BoolSetting("Hostile", true));
    private final BoolSetting passive = add(new BoolSetting("Passive", true));
    private final BoolSetting showAvatar = add(new BoolSetting("Show avatar", true));
    private final BoolSetting showName = add(new BoolSetting("Show name", true));
    private final BoolSetting showBar = add(new BoolSetting("Show health bar", true));
    private final BoolSetting showText = add(new BoolSetting("Show health text", true));
    private final BoolSetting showDist = add(new BoolSetting("Show distance", true));
    private final NumberSetting hold = add(new NumberSetting("Hold time (s)", 0.5, 0.0, 3.0, 0.1));

    // текущая цель и кэш содержимого (кэш живёт и пока элемент плавно исчезает)
    private LivingEntity shown;
    private Entity avatarEnt;
    private long lastSeen;
    private long lastNs = System.nanoTime();
    private double shownHp = 20;
    private double frac = 1;
    private String name = "Steve", hpText = "20.0 / 20.0", distText = "";
    private double absorb;
    private int textW;

    public TargetHud() {
        super("TargetHUD", "Shows avatar, name and health of the entity you aim at; hides when it is out of hit range.",
                "target_hud", false, 0.43, 0.58, false);
    }

    // =====================================================================
    // Выбор цели
    // =====================================================================
    private double range() {
        var p = mc.player;
        if (rangeFrom.is("Custom") || p == null) return customRange.d();
        try {
            return Math.max(1.0, p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE));
        } catch (Throwable t) {
            return customRange.d();
        }
    }

    private static double distToBox(Vec3 eye, AABB bb) {
        double dx = Math.max(Math.max(bb.minX - eye.x, 0), eye.x - bb.maxX);
        double dy = Math.max(Math.max(bb.minY - eye.y, 0), eye.y - bb.maxY);
        double dz = Math.max(Math.max(bb.minZ - eye.z, 0), eye.z - bb.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private boolean allowed(LivingEntity e) {
        return EntityUtil.valid(e, players.get(), hostile.get(), passive.get()) && !e.isRemoved() && e.isAlive();
    }

    private boolean inReach(LivingEntity e, Vec3 eye, double rng) {
        return distToBox(eye, e.getBoundingBox().inflate(e.getPickRadius())) <= rng && mc.player.hasLineOfSight(e);
    }

    /** Цель под прицелом в радиусе удара (ближайшая, в которую упирается луч). */
    private LivingEntity crosshairTarget(Vec3 eye, double rng) {
        var p = mc.player;
        Vec3 end = eye.add(p.getViewVector(pt).scale(rng));
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : EntityUtil.nearby(rng + 1.5)) {
            if (!(e instanceof LivingEntity le) || !allowed(le)) continue;
            AABB bb = le.getBoundingBox().inflate(le.getPickRadius());
            var hit = bb.contains(eye) ? java.util.Optional.of(eye) : bb.clip(eye, end);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestD && p.hasLineOfSight(le)) {
                bestD = d;
                best = le;
            }
        }
        return best;
    }

    private LivingEntity pick(Vec3 eye, double rng) {
        if (source.is("KillAura") || source.is("Both")) {
            KillAuraModule ka = ModuleManager.get() == null ? null : ModuleManager.get().find(KillAuraModule.class);
            LivingEntity t = ka == null ? null : ka.currentTarget();
            if (t != null && allowed(t) && inReach(t, eye, rng)) return t;
        }
        if (source.is("Crosshair") || source.is("Both")) return crosshairTarget(eye, rng);
        return null;
    }

    // =====================================================================
    // HUD-контракт
    // =====================================================================
    @Override
    public boolean layout(Render2D r, boolean preview) {
        var p = mc.player;
        if (p == null) return false;

        long nowNs = System.nanoTime();
        double dt = Math.min(0.1, (nowNs - lastNs) / 1e9);
        lastNs = nowNs;
        long now = System.currentTimeMillis();

        Vec3 eye = p.getEyePosition(pt);
        double rng = range();
        LivingEntity t = pick(eye, rng);

        if (t != null) {
            if (t != shown) {
                shown = t;
                shownHp = t.getHealth();
            }
            lastSeen = now;
        } else if (shown != null) {
            // вышла из прицела: держим немного, но только пока цель ещё в радиусе удара
            boolean keep = allowed(shown) && inReach(shown, eye, rng) && now - lastSeen <= hold.d() * 1000.0;
            if (!keep) shown = null;
        }

        boolean fake = false;
        if (shown == null) {
            if (!preview) return false; // кэш не трогаем: нужен для плавного исчезновения
            fake = true;
        }

        if (fake) {
            avatarEnt = null;
            name = "Steve";
            frac = 1;
            shownHp = 20;
            absorb = 0;
            hpText = "20.0 / 20.0";
            distText = "2.4 m";
        } else {
            LivingEntity le = shown;
            avatarEnt = le;
            name = le.getName().getString();
            double maxHp = Math.max(1.0, le.getMaxHealth());
            shownHp += (le.getHealth() - shownHp) * (1.0 - Math.exp(-10.0 * dt));
            frac = Math.max(0, Math.min(1, shownHp / maxHp));
            absorb = le.getAbsorptionAmount();
            hpText = String.format(Locale.ROOT, "%.1f / %.1f", le.getHealth(), maxHp);
            if (absorb > 0) hpText += String.format(Locale.ROOT, " +%.0f", absorb);
            distText = String.format(Locale.ROOT, "%.1f m", distToBox(eye, le.getBoundingBox()));
        }

        int fh = r.fontHeight();
        textW = 64;
        if (showName.get()) textW = Math.max(textW, r.textWidth(name));
        int line = 0;
        if (showText.get()) line += r.textWidth(hpText);
        if (showDist.get()) line += (showText.get() ? 8 : 0) + r.textWidth(distText);
        textW = Math.max(textW, line);

        int stack = (showName.get() ? fh + 2 : 0) + (showBar.get() ? 7 : 0)
                + ((showText.get() || showDist.get()) ? fh : 0);
        cw = PAD * 2 + (showAvatar.get() ? AV + 5 : 0) + textW;
        ch = PAD * 2 + Math.max(showAvatar.get() ? AV : 0, stack);
        return true;
    }

    @Override
    public void draw(Render2D r) {
        panel(r, cw, ch);
        int fh = r.fontHeight();
        int x = PAD;
        if (showAvatar.get()) {
            Avatar.draw(r, avatarEnt, name, x, (ch - AV) / 2, AV);
            x += AV + 5;
        }
        int stack = (showName.get() ? fh + 2 : 0) + (showBar.get() ? 7 : 0)
                + ((showText.get() || showDist.get()) ? fh : 0);
        int y = (ch - stack) / 2;
        int hpColor = Render2D.lerpColor(0xFFFF4D5E, 0xFF55FF88, frac);

        if (showName.get()) {
            text(r, name, x, y, mainColor(0));
            y += fh + 2;
        }
        if (showBar.get()) {
            int bw = cw - x - PAD;
            r.rect(x, y, x + bw, y + 5, 0x90000000);
            r.rect(x, y, x + Math.max(1, (int) Math.round(bw * frac)), y + 5, hpColor);
            if (absorb > 0) {
                double af = Math.min(1.0, absorb / 20.0);
                r.rect(x, y + 5, x + (int) Math.round(bw * af), y + 6, 0xFFFFC857);
            }
            y += 7;
        }
        if (showText.get()) text(r, hpText, x, y, hpColor);
        if (showDist.get()) {
            int dx = cw - PAD - r.textWidth(distText);
            text(r, distText, dx, y, 0xFFB8B8C8);
        }
    }

    @Override
    public void onDisable() {
        shown = null;
    }

    @Override
    public void onDisconnect() {
        shown = null;
        avatarEnt = null;
    }
}
