package com.averon.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Проекция мировых координат на экран без матриц: своя математика по позиции,
 * повороту и FOV камеры. Работает от первого и от третьего лица (в том числе
 * вид спереди): положение камеры считается так же, как в ванили — отступ назад
 * от глаз на 4 блока с обрезкой по блокам.
 *
 * Точность: учитывается динамический FOV (спринт, зелья скорости, полёт) —
 * он считается и сглаживается ровно как в ванили (раз в тик, шаг 0.5, lerp по partialTick).
 * Не учитывается тряска/покачивание камеры (View Bobbing, Hurt cam) — модуль ESP
 * умеет временно отключать View Bobbing.
 */
public final class Projector {
    private Projector() {}

    private static double ex, ey, ez;
    private static double fx, fy, fz;
    private static double rx, ry, rz;
    private static double ux, uy, uz;
    private static double tanHalf, aspect;
    private static int sw, sh;

    private static float fovMod = 1f, fovModOld = 1f;

    /** Вызывать раз в тик клиента (ModuleManager.endTick). */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        float target = 1f;
        if (p != null) {
            try {
                float walk = p.getAbilities().getWalkingSpeed();
                float f = 1f;
                if (p.getAbilities().flying) f *= 1.1f;
                f *= ((float) p.getAttributeValue(Attributes.MOVEMENT_SPEED) / walk + 1f) / 2f;
                if (walk == 0f || Float.isNaN(f) || Float.isInfinite(f)) f = 1f;
                float scale = mc.options.fovEffectScale().get().floatValue();
                target = Mth.lerp(scale, 1f, f);
            } catch (Throwable t) {
                target = 1f;
            }
        }
        fovModOld = fovMod;
        fovMod += (target - fovMod) * 0.5f;
    }

    /** true, если камера сейчас не от первого лица (третье лицо / вид спереди). */
    public static boolean thirdPerson() {
        Minecraft mc = Minecraft.getInstance();
        return !mc.options.getCameraType().isFirstPerson();
    }

    /** Вызывать раз в кадр перед project(). */
    public static boolean begin(float pt, int screenW, int screenH) {
        Minecraft mc = Minecraft.getInstance();
        Entity cam = mc.getCameraEntity();
        if (cam == null || mc.level == null) return false;

        boolean first = mc.options.getCameraType().isFirstPerson();
        boolean mirrored = !first && mc.options.getCameraType().isMirrored();

        double yawDeg = cam.getViewYRot(pt);
        double pitchDeg = cam.getViewXRot(pt);
        if (mirrored) { // вид спереди: камера смотрит на игрока
            yawDeg += 180.0;
            pitchDeg = -pitchDeg;
        }
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        double cy = Math.cos(yaw), sy = Math.sin(yaw);

        fx = -sy * cp;
        fy = -sp;
        fz = cy * cp;
        rx = -cy;
        ry = 0;
        rz = -sy;
        // up = right x forward
        ux = ry * fz - rz * fy;
        uy = rz * fx - rx * fz;
        uz = rx * fy - ry * fx;

        Vec3 eye = cam.getEyePosition(pt);
        double px = eye.x, py = eye.y, pz = eye.z;
        if (!first) {
            double scale = cam instanceof LivingEntity le ? Math.max(0.1, le.getScale()) : 1.0;
            double dist = maxZoom(cam, eye, 4.0 * scale);
            px -= fx * dist;
            py -= fy * dist;
            pz -= fz * dist;
        }
        ex = px;
        ey = py;
        ez = pz;

        double fov = mc.options.fov().get() * Mth.lerp(pt, fovModOld, fovMod);
        fov = Math.max(1.0, Math.min(170.0, fov));
        tanHalf = Math.tan(Math.toRadians(fov) / 2.0);
        sw = screenW;
        sh = screenH;
        aspect = (double) screenW / (double) screenH;
        return true;
    }

    /** Как Camera.getMaxZoom: 8 лучей от угловых смещений, камера не уходит в блоки. */
    private static double maxZoom(Entity cam, Vec3 eye, double dist) {
        Minecraft mc = Minecraft.getInstance();
        double result = dist;
        for (int i = 0; i < 8; i++) {
            double ox = ((i & 1) * 2 - 1) * 0.1;
            double oy = (((i >> 1) & 1) * 2 - 1) * 0.1;
            double oz = (((i >> 2) & 1) * 2 - 1) * 0.1;
            Vec3 from = eye.add(ox, oy, oz);
            Vec3 to = new Vec3(from.x - fx * dist, from.y - fy * dist, from.z - fz * dist);
            try {
                var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cam));
                if (hit.getType() != HitResult.Type.MISS) {
                    double d = hit.getLocation().distanceTo(eye);
                    if (d < result) result = d;
                }
            } catch (Throwable t) {
                return dist;
            }
        }
        return result;
    }

    /** Возвращает false, если точка за камерой. */
    public static boolean project(double x, double y, double z, double[] out) {
        double dx = x - ex, dy = y - ey, dz = z - ez;
        double zc = dx * fx + dy * fy + dz * fz;
        if (zc < 0.05) return false;
        double xc = dx * rx + dy * ry + dz * rz;
        double yc = dx * ux + dy * uy + dz * uz;
        double nx = xc / (zc * tanHalf * aspect);
        double ny = yc / (zc * tanHalf);
        out[0] = (nx * 0.5 + 0.5) * sw;
        out[1] = (0.5 - ny * 0.5) * sh;
        return true;
    }

    /**
     * Экранный прямоугольник вокруг бокса {minX, minY, maxX, maxY} или null,
     * если бокс целиком за камерой. Если часть вершин за камерой (вплотную к игроку),
     * они проецируются с минимальной глубиной вместо исчезновения всего бокса.
     */
    public static double[] projectBox(double x1, double y1, double z1, double x2, double y2, double z2) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        int front = 0;
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? x1 : x2;
            double y = (i & 2) == 0 ? y1 : y2;
            double z = (i & 4) == 0 ? z1 : z2;
            double dx = x - ex, dy = y - ey, dz = z - ez;
            double zc = dx * fx + dy * fy + dz * fz;
            if (zc >= 0.05) front++;
            zc = Math.max(zc, 0.05);
            double xc = dx * rx + dy * ry + dz * rz;
            double yc = dx * ux + dy * uy + dz * uz;
            double px = ((xc / (zc * tanHalf * aspect)) * 0.5 + 0.5) * sw;
            double py = (0.5 - (yc / (zc * tanHalf)) * 0.5) * sh;
            px = Math.max(-4000, Math.min(4000, px));
            py = Math.max(-4000, Math.min(4000, py));
            if (px < minX) minX = px;
            if (px > maxX) maxX = px;
            if (py < minY) minY = py;
            if (py > maxY) maxY = py;
        }
        if (front == 0) return null;
        return new double[]{minX, minY, maxX, maxY};
    }
}
