package com.averon.modules.player;

import com.averon.core.Category;
import com.averon.core.Module;
import com.averon.render.Render2D;
import com.averon.setting.BoolSetting;
import com.averon.setting.NumberSetting;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.RemotePlayer;

/**
 * Свободная камера. Камера — клиентский "двойник" (RemotePlayer), настоящий игрок
 * замораживается подменой ввода.
 *
 * Камера крутится мышью независимо от тела: у камеры свои yaw/pitch, которые
 * накапливаются из движения мыши, а реальный игрок каждый кадр возвращается к
 * сохранённому повороту (тело не крутится, пакеты поворота не уходят).
 * Позиция обновляется каждый кадр с ускорением/торможением по dt.
 * Если HUD скрыт (F1) и кадровый хук не вызывается, камеру двигает тик-фолбэк.
 */
public class FreecamModule extends Module {
    private final NumberSetting speed = add(new NumberSetting("Speed", 1.0, 0.1, 5.0, 0.1));
    private final NumberSetting smooth = add(new NumberSetting("Smoothness", 10, 2, 30, 1));
    private final BoolSetting flyLook = add(new BoolSetting("Move along look", true));

    private RemotePlayer camera;
    private ClientInput savedInput;
    private long lastNs;
    private double vx, vy, vz;
    private double cx, cy, cz;
    private float yaw, pitch;           // поворот камеры (свой, не игрока)
    private float savedYaw, savedPitch; // поворот реального игрока на момент включения

    public FreecamModule() {
        super("Freecam", "Fly the camera around while your body stays put.", Category.PLAYER);
    }

    @Override
    public void onEnable() {
        var p = mc.player;
        if (p == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        camera = new RemotePlayer(mc.level, p.getGameProfile());
        cx = p.getX();
        cy = p.getY();
        cz = p.getZ();
        vx = vy = vz = 0;
        yaw = savedYaw = p.getYRot();
        pitch = savedPitch = p.getXRot();
        placeCamera(yaw, pitch);

        try {
            savedInput = p.input;
            p.input = new ClientInput(); // пустой ввод: игрок стоит на месте
        } catch (Throwable t) {
            savedInput = null;
            System.err.println("[AVERON] Freecam input lock failed: " + t);
        }
        lastNs = System.nanoTime();
        mc.setCameraEntity(camera);
    }

    /** Ставит камеру без межтиковой интерполяции: позиция и поворот "как есть". */
    private void placeCamera(float yaw, float pitch) {
        camera.setPos(cx, cy, cz);
        camera.xo = cx;
        camera.yo = cy;
        camera.zo = cz;
        camera.setYRot(yaw);
        camera.setXRot(pitch);
        camera.yRotO = yaw;
        camera.xRotO = pitch;
    }

    /** Вызывается каждый кадр (HUD-хук). */
    @Override
    public void onRender2D(Render2D r, float pt) {
        update();
    }

    /** Фолбэк: если кадровый хук молчит (например, скрыт HUD по F1), двигаем камеру из тика. */
    @Override
    public void onTick() {
        if (camera != null && (System.nanoTime() - lastNs) > 60_000_000L) update();
    }

    private void update() {
        var p = mc.player;
        if (p == null || camera == null) return;

        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastNs) / 1_000_000_000.0);
        lastNs = now;

        // --- поворот мышью: берём дельту и у игрока, и у камеры (зависит от версии, кого крутит мышь) ---
        float dYaw = (p.getYRot() - savedYaw) + (camera.getYRot() - yaw);
        float dPitch = (p.getXRot() - savedPitch) + (camera.getXRot() - pitch);
        yaw += dYaw;
        pitch = Math.max(-90f, Math.min(90f, pitch + dPitch));
        // тело игрока остаётся как было
        p.setYRot(savedYaw);
        p.setXRot(savedPitch);
        p.yRotO = savedYaw;
        p.xRotO = savedPitch;

        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double cosP = flyLook.get() ? Math.cos(pr) : 1.0;
        double sinP = flyLook.get() ? -Math.sin(pr) : 0.0;

        double forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        double left = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
        double up = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
        if (mc.screen != null) forward = left = up = 0; // в меню/чате камера не едет

        // направление: вперёд по взгляду, вбок по yaw
        double dx = (-Math.sin(yr) * cosP) * forward + Math.cos(yr) * left;
        double dy = sinP * forward + up;
        double dz = (Math.cos(yr) * cosP) * forward + Math.sin(yr) * left;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double target = 10.0 * speed.d(); // блоков в секунду
        if (len > 1e-6) {
            dx = dx / len * target;
            dy = dy / len * target;
            dz = dz / len * target;
        }

        // плавный разгон / торможение
        double k = 1.0 - Math.exp(-smooth.d() * dt);
        vx += (dx - vx) * k;
        vy += (dy - vy) * k;
        vz += (dz - vz) * k;

        cx += vx * dt;
        cy += vy * dt;
        cz += vz * dt;
        placeCamera(yaw, pitch);
    }

    @Override
    public void onDisable() {
        restore();
    }

    @Override
    public void onDisconnect() {
        restore();
        setEnabled(false);
    }

    private void restore() {
        var p = mc.player;
        if (p != null) {
            if (savedInput != null) p.input = savedInput;
            mc.setCameraEntity(p);
        }
        savedInput = null;
        camera = null;
    }
}
