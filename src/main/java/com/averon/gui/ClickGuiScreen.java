package com.averon.gui;

import com.averon.config.ClientSettings;
import com.averon.config.Config;
import com.averon.core.Category;
import com.averon.core.Module;
import com.averon.core.ModuleManager;
import com.averon.render.Render2D;
import com.averon.setting.BoolSetting;
import com.averon.setting.ModeSetting;
import com.averon.setting.NumberSetting;
import com.averon.setting.Setting;
import com.averon.setting.StringSetting;
import com.averon.util.I18n;
import com.averon.util.Keys;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Меню-окно: заголовок (перетаскивается) с поиском и переключателем темы,
 * слева вкладки категорий, справа карточки модулей в две колонки.
 *
 * Мышь: ЛКМ по модулю — вкл/выкл, ПКМ или «···» — настройки.
 * Поиск работает только после клика ЛКМ по строке поиска (так бинд клавиш не попадает в поиск).
 */
public class ClickGuiScreen extends Screen {
    private static final Set<Module> expanded = new HashSet<>();
    private static final Map<Category, Double> scroll = new EnumMap<>(Category.class);
    private static Category selected = Category.COMBAT;
    private static String query = "";
    private static int wx = Integer.MIN_VALUE, wy = 0;

    private static final int T_MODULE = 0, T_BIND = 1, T_SETTING = 2, T_ROW = 3;
    private static final int BIND_H = 16, BOOL_H = 16, MODE_H = 16, NUM_H = 25;

    /** Строка страницы (Binds / Configs / Settings). */
    private static final class Row {
        String label = "";
        Supplier<String> value;
        Runnable left, right;
        boolean dim;
        boolean raw;      // подпись не переводится (имена модулей, конфигов)
        boolean rawValue; // значение не переводится (вводимый текст)
        String hint = "";
        Module bind;
    }

    private static List<String> cfgCache = new ArrayList<>();
    private static long cfgStamp;

    private static final class El {
        Row row;
        int type;
        Module module;
        Setting<?> setting;
        int x1, y1, x2, y2;
        int blockY2;
        int clipY2 = Integer.MAX_VALUE; // нижняя граница видимости (анимация раскрытия)
    }

    private final List<El> els = new ArrayList<>();
    private final List<Category> cats = new ArrayList<>();
    private final Map<Module, Double> fade = new HashMap<>();
    private final Map<Object, Double> hoverA = new HashMap<>();      // плавное наведение / переключатели
    private final Map<Module, Double> expAnim = new HashMap<>();     // анимация раскрытия настроек
    private final Map<Category, Double> scrollAnim = new EnumMap<>(Category.class);
    private final Map<Category, Integer> onCounts = new EnumMap<>(Category.class);
    private long onStamp;
    private double tabIndY = Double.NaN;

    private final long openNs = System.nanoTime();
    private double animT;     // секунды с открытия меню
    private double frameDt;   // длительность кадра
    private int fx = 2;       // уровень эффектов: 0 выкл, 1 лёгкие, 2 полные

    // геометрия окна
    private int winW, winH;
    private int cx1, cy1, cx2, cy2; // область контента
    private double maxScroll, contentH;
    private int searchX1, searchY1, searchX2, searchY2;
    private double orbCx, orbCy;

    // состояние
    private boolean searchFocused;
    private Module binding;
    private StringSetting editing;
    private int tabStep = 23, tabH = 20;
    private NumberSetting dragging;
    private El dragEl;
    private boolean draggingWin;
    private int dragOffX, dragOffY;
    private boolean orbOpen;
    private double orbT;
    private long lastNs = System.nanoTime();
    private String hoverDesc = "";

    public ClickGuiScreen() {
        super(Component.literal("AVERON"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        Config.save(ModuleManager.get());
    }

    // =====================================================================
    // Раскладка
    // =====================================================================
    private void layout() {
        els.clear();
        cats.clear();
        for (Category c : Category.values()) {
            if (c.kind != Category.Kind.NORMAL || !ModuleManager.get().byCategory(c).isEmpty()) cats.add(c);
        }
        if (!cats.contains(selected) && !cats.isEmpty()) selected = cats.get(0);

        winW = Math.min(this.width - 24, 540);
        winH = Math.min(this.height - 24, 360);
        if (wx == Integer.MIN_VALUE) {
            wx = (this.width - winW) / 2;
            wy = (this.height - winH) / 2;
        }
        wx = Math.max(0, Math.min(this.width - winW, wx));
        wy = Math.max(0, Math.min(this.height - winH, wy));

        cx1 = wx + Theme.SIDE_W + Theme.PAD;
        cx2 = wx + winW - Theme.PAD;
        cy1 = wy + Theme.TITLE_H + Theme.PAD;
        cy2 = wy + winH - Theme.PAD - 10;

        int availTabs = winH - Theme.TITLE_H - 10 - 22;
        tabStep = Math.max(14, Math.min(23, availTabs / Math.max(1, cats.size())));
        tabH = tabStep - 3;

        String q = query.toLowerCase();
        boolean page = selected.kind == Category.Kind.PAGE;
        int gap = 6;
        if (page) {
            int py = cy1;
            for (Row row : pageRows(selected)) {
                El e = new El();
                e.type = T_ROW;
                e.row = row;
                e.x1 = cx1;
                e.x2 = cx2;
                e.y1 = py;
                e.y2 = py + Theme.ROW_H;
                e.blockY2 = e.y2;
                els.add(e);
                py += Theme.ROW_H + Theme.ROW_GAP;
            }
            contentH = Math.max(0, py - cy1);
        } else {
        List<Module> list = new ArrayList<>();
        if (q.isEmpty()) {
            list.addAll(moduleListFor(selected));
        } else {
            for (Module m : ModuleManager.get().all()) {
                if (m.name.toLowerCase().contains(q) || m.description.toLowerCase().contains(q)
                        || I18n.tr(m.description).toLowerCase().contains(q)) list.add(m);
            }
        }

        int colCount = (cx2 - cx1) >= 300 ? 2 : 1;
        int colW = (cx2 - cx1 - gap * (colCount - 1)) / colCount;
        int[] h = new int[colCount];
        for (int i = 0; i < colCount; i++) h[i] = cy1;

        for (Module m : list) {
            int ci = 0;
            for (int i = 1; i < colCount; i++) if (h[i] < h[ci]) ci = i;
            int x1 = cx1 + ci * (colW + gap);
            int x2 = x1 + colW;
            int cy = h[ci];

            El me = new El();
            me.type = T_MODULE;
            me.module = m;
            me.x1 = x1;
            me.x2 = x2;
            me.y1 = cy;
            me.y2 = cy + Theme.ROW_H;
            els.add(me);
            cy += Theme.ROW_H;

            boolean open = expanded.contains(m);
            double ea = expAnim.getOrDefault(m, open ? 1.0 : 0.0);
            if (open || ea > 0.003) {
                int startY = cy;
                int firstIdx = els.size();
                cy += 2;
                cy = addRow(T_BIND, m, null, x1 + 4, x2 - 4, cy, BIND_H);
                for (Setting<?> s : m.settings()) {
                    int hh = s instanceof NumberSetting ? NUM_H : s instanceof BoolSetting ? BOOL_H : MODE_H;
                    cy = addRow(T_SETTING, m, s, x1 + 4, x2 - 4, cy, hh);
                }
                cy += 3;
                int full = cy - startY;
                int endY = startY + (int) Math.round(full * smooth(ea));
                for (int k = firstIdx; k < els.size(); k++) els.get(k).clipY2 = endY;
                cy = endY;
            }
            me.blockY2 = cy;
            h[ci] = cy + Theme.ROW_GAP;
        }

        int maxH = cy1;
        for (int v : h) maxH = Math.max(maxH, v);
        contentH = maxH - cy1;
        }
        maxScroll = Math.max(0, contentH - (cy2 - cy1));
        double target = Math.max(0, Math.min(maxScroll, scroll.getOrDefault(selected, 0.0)));
        scroll.put(selected, target);
        double cur = scrollAnim.getOrDefault(selected, target);
        cur += (target - cur) * (1.0 - Math.exp(-16.0 * frameDt));
        if (Math.abs(target - cur) < 0.4) cur = target;
        cur = Math.max(0, Math.min(maxScroll, cur));
        scrollAnim.put(selected, cur);
        int off = (int) Math.round(cur);
        for (El e : els) {
            e.y1 -= off;
            e.y2 -= off;
            e.blockY2 -= off;
            if (e.clipY2 != Integer.MAX_VALUE) e.clipY2 -= off;
        }

        // поиск и орб
        searchX1 = wx + Theme.SIDE_W + Theme.PAD;
        searchX2 = searchX1 + Math.min(170, winW - Theme.SIDE_W - 120);
        searchY1 = wy + (Theme.TITLE_H - 16) / 2;
        searchY2 = searchY1 + 16;
        orbCx = searchX2 + 16;
        orbCy = wy + Theme.TITLE_H / 2.0;
    }

    private List<Module> moduleListFor(Category c) {
        ModuleManager mm = ModuleManager.get();
        if (c == Category.FAVORITES) {
            List<Module> out = new ArrayList<>();
            for (Module m : mm.all()) if (m.isFavorite()) out.add(m);
            return out;
        }
        if (c == Category.RECENT) return mm.recent();
        return mm.byCategory(c);
    }

    private static Row row(String label, Supplier<String> value, Runnable left, Runnable right, String hint) {
        Row r = new Row();
        r.label = label;
        r.value = value;
        r.left = left;
        r.right = right;
        r.hint = hint;
        return r;
    }

    private static Row planned(String label) {
        Row r = new Row();
        r.label = label;
        r.value = () -> "Planned"; // переводится при отрисовке
        r.dim = true;
        r.hint = "Not implemented yet";
        return r;
    }

    private static final String[] THEME_NAMES = {"Neon", "Dusk", "White"};
    private static final String[] FX_NAMES = {"Off", "Lite", "Full"};

    private List<Row> pageRows(Category c) {
        List<Row> rows = new ArrayList<>();
        ModuleManager mm = ModuleManager.get();
        switch (c) {
            case BINDS -> {
                for (Module m : mm.all()) {
                    Row r = new Row();
                    r.label = m.name;
                    r.raw = true;
                    r.bind = m;
                    r.hint = I18n.tr(m.category.title) + "  |  " + I18n.tr("LMB: set key, RMB: clear");
                    rows.add(r);
                }
            }
            case CONFIGS -> {
                rows.add(row("Save as", () -> query.isBlank() ? I18n.tr("type a name in the search box") : query.trim(), () -> {
                    if (query.isBlank()) {
                        Notify.info(I18n.tr("Type a config name in the search box first"));
                    } else if (Config.saveNamed(mm, query)) {
                        Notify.info(I18n.tr("Saved config: ") + Config.clean(query));
                        query = "";
                        cfgStamp = 0;
                    } else {
                        Notify.info(I18n.tr("Save failed"));
                    }
                }, null, "Saves all settings, binds, favorites and HUD layouts"));
                rows.get(rows.size() - 1).rawValue = true;
                rows.add(row("Export to clipboard", () -> "copy", () ->
                        Notify.info(I18n.tr(Config.exportToClipboard(mm) ? "Config copied to clipboard" : "Export failed")),
                        null, "Copies the current config as JSON"));
                rows.add(row("Import from clipboard", () -> "paste", () -> {
                    Notify.info(I18n.tr(Config.importFromClipboard(mm) ? "Config imported" : "Clipboard has no valid config"));
                }, null, "Loads a config copied with Export"));
                rows.add(row("Reset all module settings", () -> "reset", () -> {
                    Config.resetAll(mm);
                    Notify.info(I18n.tr("Module settings reset"));
                }, null, "Settings go back to defaults; binds are kept"));
                long now = System.currentTimeMillis();
                if (now - cfgStamp > 1500) {
                    cfgCache = Config.list();
                    cfgStamp = now;
                }
                for (String n : cfgCache) {
                    Row cfgRow = row(n, () -> "LMB load  |  RMB delete", () -> {
                        Notify.info(Config.loadNamed(mm, n) ? I18n.tr("Loaded config: ") + n : I18n.tr("Load failed: ") + n);
                    }, () -> {
                        Config.delete(n);
                        cfgStamp = 0;
                        Notify.info(I18n.tr("Deleted config: ") + n);
                    }, "Folder: .minecraft/config/averon");
                    cfgRow.raw = true;
                    rows.add(cfgRow);
                }
            }
            case SETTINGS -> {
                rows.add(row("Theme", () -> THEME_NAMES[Math.floorMod(Theme.mode, 3)],
                        () -> Theme.apply((Theme.mode + 1) % 3),
                        () -> Theme.apply((Theme.mode + 2) % 3), "Menu colors: LMB next, RMB previous"));
                rows.add(row("Menu effects", () -> FX_NAMES[Math.max(0, Math.min(2, ClientSettings.menuFx))],
                        () -> ClientSettings.menuFx = (ClientSettings.menuFx + 1) % 3,
                        () -> ClientSettings.menuFx = (ClientSettings.menuFx + 2) % 3,
                        "Neon glow and flowing background; Lite or Off for weak PCs"));
                rows.add(row("Auto-save config", () -> ClientSettings.autoSave ? "ON" : "OFF",
                        () -> ClientSettings.autoSave = !ClientSettings.autoSave, null, "Saves averon.json every 5 minutes"));
                rows.add(row("Notifications", () -> ClientSettings.notifications ? "ON" : "OFF",
                        () -> ClientSettings.notifications = !ClientSettings.notifications, null, "Toast when a module is toggled"));
                rows.add(row("Reset HUD positions", () -> "reset", () -> {
                    HudLayout.resetAll();
                    Notify.info(I18n.tr("HUD positions reset"));
                }, null, "Current layout slot only"));
                rows.add(row("Reset all module settings", () -> "reset", () -> {
                    Config.resetAll(mm);
                    Notify.info(I18n.tr("Module settings reset"));
                }, null, "Settings go back to defaults; binds are kept"));
                rows.add(row("Language", () -> I18n.langName(), () -> I18n.cycle(1), () -> I18n.cycle(-1),
                        "LMB: next language, RMB: previous"));
                rows.add(planned("UI scale"));
                rows.add(planned("Background blur"));
                rows.add(planned("Theme editor"));
            }
            default -> { }
        }
        return rows;
    }

    private int tabY(int i) {
        return wy + Theme.TITLE_H + 10 + i * tabStep;
    }

    private int addRow(int type, Module m, Setting<?> s, int x1, int x2, int y, int h) {
        El e = new El();
        e.type = type;
        e.module = m;
        e.setting = s;
        e.x1 = x1;
        e.x2 = x2;
        e.y1 = y;
        e.y2 = y + h;
        els.add(e);
        return y + h;
    }

    private boolean inClip(El e, double mx, double my) {
        return my >= cy1 && my <= cy2 && mx >= e.x1 && mx < e.x2 && my >= e.y1 && my < e.y2 && my < e.clipY2;
    }

    // =====================================================================
    // Анимации и вспомогательные функции
    // =====================================================================
    private static double smooth(double a) {
        a = Math.max(0, Math.min(1, a));
        return a * a * (3 - 2 * a);
    }

    /** Плавное приближение значения хранимой анимации к цели (0 или 1). */
    private double step(Map<Object, Double> map, Object key, boolean on, double speed) {
        double goal = on ? 1.0 : 0.0;
        double v = map.getOrDefault(key, goal);
        v += (goal - v) * (1.0 - Math.exp(-speed * frameDt));
        if (Math.abs(goal - v) < 0.01) v = goal;
        map.put(key, v);
        return v;
    }

    private void stepAnimations(double dt) {
        for (Module m : expanded) expAnim.putIfAbsent(m, 1.0);
        var it = expAnim.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            double goal = expanded.contains(en.getKey()) ? 1.0 : 0.0;
            double v = en.getValue();
            v += (goal - v) * (1.0 - Math.exp(-16.0 * dt));
            if (Math.abs(goal - v) < 0.004) v = goal;
            if (v == 0.0 && goal == 0.0) it.remove();
            else en.setValue(v);
        }
        // счётчики включённых модулей на вкладках считаем не каждый кадр
        long now = System.currentTimeMillis();
        if (now - onStamp > 250) {
            onStamp = now;
            for (Category c : cats) {
                int on = 0;
                if (c.kind != Category.Kind.PAGE) {
                    for (Module m : moduleListFor(c)) if (m.isEnabled() && m.toggleable()) on++;
                }
                onCounts.put(c, on);
            }
        }
    }

    private static int cornerInset(int yy, int top, int bottom) {
        int R = 7;
        int d = Math.min(yy - top, bottom - 1 - yy);
        if (d >= R || d < 0) return d < 0 ? R : 0;
        double dy = R - d - 0.5;
        return R - (int) Math.round(Math.sqrt(R * R - dy * dy));
    }

    /** Свечение текста: 4 смещённые копии цветом свечения под основным текстом. */
    private void glowText(Render2D r, String s, int x, int y, int color, int glow, double a) {
        int gc = Render2D.alpha(glow, a);
        r.text(s, x - 1, y, gc);
        r.text(s, x + 1, y, gc);
        r.text(s, x, y - 1, gc);
        r.text(s, x, y + 1, gc);
        r.text(s, x, y, color);
    }

    /** Переливающийся фон окна: полосы фиолетовый ↔ розовый + ретро-сетка снизу. */
    private void drawBackdrop(Render2D r, double t) {
        int x1 = wx + 1, x2 = wx + winW - 1, y1 = wy + 1, y2 = wy + winH - 1;
        int band = fx >= 2 ? 6 : 14;
        int segs = fx >= 2 ? 3 : 1;
        for (int y = y1; y < y2; y += band) {
            int yb = Math.min(y2, y + band);
            int inset = Math.max(cornerInset(y, y1, y2), cornerInset(yb - 1, y1, y2));
            int segW = (x2 - x1) / segs;
            for (int sg = 0; sg < segs; sg++) {
                double phase = t * 0.55 + y * 0.021 + sg * 1.7;
                double u = 0.5 + 0.5 * Math.sin(phase);
                int col = Render2D.lerpColor(Theme.NEON_A, Theme.NEON_B, u);
                double al = 0.07 + 0.08 * (0.5 + 0.5 * Math.sin(t * 0.9 + y * 0.013 + sg));
                int sx1 = x1 + (sg == 0 ? inset : 0) + sg * segW;
                int sx2 = (sg == segs - 1 ? x2 - inset : x1 + (sg + 1) * segW);
                r.rect(sx1, y, sx2, yb, Render2D.alpha(col, al));
            }
        }
        if (fx < 2) return;

        // ретро-сетка внизу (перспектива, горизонтальные линии «едут» к зрителю)
        int gx1 = cx1 - 4, gx2 = cx2 + 4;
        int hy = y2 - 78, by = y2 - 5;
        if (by - hy < 40 || gx2 - gx1 < 120) return;
        int cxm = (gx1 + gx2) / 2;
        r.scissor(gx1, hy, gx2, by);
        double shift = (t * 0.32) % 1.0;
        for (int k = 0; k < 8; k++) {
            double fr = (k + shift) / 8.0;
            int gy = hy + (int) Math.round((by - hy) * fr * fr);
            r.rect(gx1, gy, gx2, gy + 1, Render2D.alpha(Theme.NEON_B, 0.05 + 0.20 * fr));
        }
        int spread = (gx2 - gx1) / 11;
        for (int n = -7; n <= 7; n++) {
            double topX = cxm + n * spread * 0.08;
            double botX = cxm + n * spread;
            r.line(topX, hy, botX, by, Render2D.alpha(Theme.NEON_A, 0.16), 1.0f);
        }
        r.endScissor();
    }

    // =====================================================================
    // Рендер
    // =====================================================================
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        Render2D r = new Render2D(g);

        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastNs) / 1_000_000_000.0);
        lastNs = now;
        frameDt = dt;
        animT = (now - openNs) / 1_000_000_000.0;
        fx = Math.max(0, Math.min(2, ClientSettings.menuFx));
        double t = animT;

        layout();
        stepAnimations(dt);

        orbT += ((orbOpen ? 1.0 : 0.0) - orbT) * (1.0 - Math.exp(-14.0 * dt));
        if (Math.abs(orbT - (orbOpen ? 1.0 : 0.0)) < 0.002) orbT = orbOpen ? 1.0 : 0.0;

        double open = smooth(Math.min(1.0, t / 0.25));
        r.setAlpha(open);

        r.rect(0, 0, this.width, this.height, Theme.DIM_OVERLAY);
        int nc = Theme.neon(t * 0.9);
        double pulse = 0.8 + 0.2 * Math.sin(t * 2.0);
        if (fx >= 2) r.rect(0, 0, this.width, this.height, Render2D.alpha(nc, 0.05 * pulse));

        // ---- окно: неоновое свечение, рамка, фон ----
        if (fx >= 2) {
            for (int i = 3; i >= 1; i--) {
                r.roundRect(wx - i, wy - i, wx + winW + i, wy + winH + i, 8 + i, Render2D.alpha(nc, 0.07 * (4 - i) * pulse));
            }
        }
        int bc = Render2D.lerpColor(Theme.BORDER, nc, fx > 0 ? 0.65 : 0.0);
        r.roundRect(wx, wy, wx + winW, wy + winH, 8, bc);
        r.roundRect(wx + 1, wy + 1, wx + winW - 1, wy + winH - 1, 7, Theme.WIN_BG);
        if (fx > 0) drawBackdrop(r, t);

        // заголовок
        r.roundRect(wx + 1, wy + 1, wx + winW - 1, wy + Theme.TITLE_H, 7, Theme.TITLE_BG);
        r.rect(wx + 1, wy + Theme.TITLE_H - 8, wx + winW - 1, wy + Theme.TITLE_H, Theme.TITLE_BG);
        // неоновая линия под заголовком (переливается)
        int segs = 24;
        int lw = Math.max(1, (winW - 2) / segs);
        for (int i = 0; i < segs; i++) {
            int lx1 = wx + 1 + i * lw;
            int lx2 = i == segs - 1 ? wx + winW - 1 : lx1 + lw;
            int lc = fx > 0 ? Theme.neon(t * 1.1 + i * 0.32) : Theme.BORDER;
            r.rect(lx1, wy + Theme.TITLE_H, lx2, wy + Theme.TITLE_H + 1, lc);
        }
        // сайдбар
        r.roundRect(wx + 1, wy + Theme.TITLE_H + 1, wx + Theme.SIDE_W, wy + winH - 1, 7, Theme.SIDEBAR_BG);
        r.rect(wx + Theme.SIDE_W - 8, wy + Theme.TITLE_H + 1, wx + Theme.SIDE_W, wy + winH - 1, Theme.SIDEBAR_BG);
        r.rect(wx + Theme.SIDE_W, wy + Theme.TITLE_H + 1, wx + Theme.SIDE_W + 1, wy + winH - 1, Render2D.alpha(bc, 0.7));
        r.rect(wx + 1, wy + Theme.TITLE_H + 1, wx + Theme.SIDE_W, wy + Theme.TITLE_H + 8, Theme.SIDEBAR_BG);

        int fh = r.fontHeight();
        int titleY = wy + (Theme.TITLE_H - fh) / 2 + 1;
        if (fx >= 2) glowText(r, Theme.CLIENT_NAME, wx + 14, titleY, Theme.TEXT, nc, 0.35 * pulse);
        else r.text(Theme.CLIENT_NAME, wx + 14, titleY, Theme.TEXT);

        drawTabs(r, mx, my, t);

        // ---- контент ----
        hoverDesc = "";
        r.scissor(cx1 - 2, cy1, cx2 + 2, cy2);
        for (El e : els) {
            if (e.y2 < cy1 - 2 || e.y1 > cy2 + 2) continue;
            boolean part = e.clipY2 < e.y2;
            if (part) {
                if (e.clipY2 <= e.y1) continue;
                r.scissor(cx1 - 2, cy1, cx2 + 2, Math.max(cy1, Math.min(cy2, e.clipY2)));
            }
            drawEl(r, e, mx, my, t);
            if (part) r.endScissor();
        }
        r.endScissor();

        if (maxScroll > 0) {
            int tx = cx2 + 3, th = cy2 - cy1;
            r.rect(tx, cy1, tx + 2, cy2, Theme.SLIDER_TRACK);
            int thumbH = Math.max(14, (int) (th * (th / contentH)));
            double p = scrollAnim.getOrDefault(selected, 0.0) / maxScroll;
            int ty = cy1 + (int) ((th - thumbH) * Math.max(0, Math.min(1, p)));
            r.rect(tx, ty, tx + 2, ty + thumbH, fx > 0 ? nc : Theme.TEXT_DIM);
        }

        // подпись (описание модуля под курсором)
        if (!hoverDesc.isEmpty()) r.text(hoverDesc, cx1, wy + winH - Theme.PAD - 8, Theme.TEXT_DIM);

        drawSearch(r, nc);
        drawOrb(r, t);
        r.setAlpha(1.0);
    }

    private void drawTabs(Render2D r, int mx, int my, double t) {
        int fh = r.fontHeight();
        int x1 = wx + 7, x2 = wx + Theme.SIDE_W - 7;

        // плавно скользящая подсветка активной вкладки
        int activeIdx = -1;
        for (int i = 0; i < cats.size(); i++) {
            Category c = cats.get(i);
            if (c == selected && (query.isEmpty() || c.kind == Category.Kind.PAGE)) activeIdx = i;
        }
        if (activeIdx >= 0) {
            double goal = tabY(activeIdx);
            if (Double.isNaN(tabIndY)) tabIndY = goal;
            tabIndY += (goal - tabIndY) * (1.0 - Math.exp(-18.0 * frameDt));
            if (Math.abs(goal - tabIndY) < 0.4) tabIndY = goal;
            int iy = (int) Math.round(tabIndY);
            int nc = Theme.neon(t * 1.4);
            if (fx >= 2) r.roundRect(x1 - 1, iy - 1, x2 + 1, iy + tabH + 1, 6, Render2D.alpha(nc, 0.18));
            r.roundRect(x1, iy, x2, iy + tabH, 5, Theme.TAB_ACTIVE);
            r.roundRect(x1, iy + 3, x1 + 2, iy + tabH - 3, 1, fx > 0 ? nc : Theme.ACCENT);
        }

        for (int i = 0; i < cats.size(); i++) {
            Category c = cats.get(i);
            int y1 = tabY(i), y2 = y1 + tabH;
            boolean active = i == activeIdx;
            boolean hover = mx >= x1 && mx < x2 && my >= y1 && my < y2;
            double hv = step(hoverA, c, hover && !active, 18);
            if (hv > 0.02) r.roundRect(x1, y1, x2, y2, 5, Render2D.alpha(Theme.ROW_HOVER, hv));
            int tc = active ? Theme.TEXT : Render2D.lerpColor(Theme.TEXT_ROW, Theme.TEXT, hv);
            int tx = x1 + 9 + (int) Math.round(hv * 2);
            if (active && fx >= 2) glowText(r, I18n.tr(c.title), tx, y1 + (tabH - fh) / 2 + 1, tc, Theme.neon(t * 1.4), 0.28);
            else r.text(I18n.tr(c.title), tx, y1 + (tabH - fh) / 2 + 1, tc);

            int on = onCounts.getOrDefault(c, 0);
            if (on > 0) {
                String n = String.valueOf(on);
                r.text(n, x2 - r.textWidth(n) - 6, y1 + (tabH - fh) / 2 + 1, fx > 0 ? Theme.neon(t * 1.4 + i) : Theme.TEXT_DIM);
            }
        }
        r.text(I18n.tr("R-Shift: close"), wx + 12, wy + winH - Theme.PAD - 8, Theme.TEXT_DIM);
    }

    private void drawEl(Render2D r, El e, int mx, int my, double t) {
        boolean hover = inClip(e, mx, my);
        int fh = r.fontHeight();
        switch (e.type) {
            case T_MODULE -> {
                Module m = e.module;
                boolean on = m.isEnabled() && m.toggleable();
                double f = fade.getOrDefault(m, on ? 1.0 : 0.0);
                f += ((on ? 1.0 : 0.0) - f) * (1.0 - Math.exp(-14.0 * frameDt));
                if (Math.abs((on ? 1.0 : 0.0) - f) < 0.01) f = on ? 1.0 : 0.0;
                fade.put(m, f);
                double hv = step(hoverA, m, hover, 18);

                int rad = Theme.RADIUS;
                boolean open = e.blockY2 > e.y2 + 1;
                int bottom = open ? e.blockY2 : e.y2;
                int nc = Theme.neon(t * 1.1 + (m.name.hashCode() & 15) * 0.4);
                double pulse = 0.8 + 0.2 * Math.sin(t * 2.2 + (m.name.hashCode() & 15));

                // неоновое свечение включённого модуля
                if (f > 0.02 && fx >= 2) {
                    for (int i = 2; i >= 1; i--) {
                        r.roundRect(e.x1 - i, e.y1 - i, e.x2 + i, bottom + i, rad + i, Render2D.alpha(nc, f * pulse * 0.11 * (3 - i)));
                    }
                }
                int base = Render2D.lerpColor(Theme.ROW_OFF, Theme.ROW_HOVER, hv * 0.9);
                int onFill = Render2D.lerpColor(Theme.ROW_ON, nc, 0.16);
                int fill = Render2D.lerpColor(base, onFill, f);
                int border = Render2D.lerpColor(base, nc, f);
                if (f <= 0.02 && hv > 0.02) border = Render2D.lerpColor(base, Theme.neon(t), hv * 0.35);
                r.roundRect(e.x1, e.y1, e.x2, bottom, rad, border);
                r.roundRect(e.x1 + 1, e.y1 + 1, e.x2 - 1, open ? bottom - 1 : e.y2 - 1, Math.max(2, rad - 1), fill);
                if (open) r.roundRect(e.x1 + 3, e.y2, e.x2 - 3, bottom - 3, 3, Theme.BLOCK_BG);
                if (f > 0.02) r.rect(e.x1 + 4, e.y1 + 1, e.x2 - 4, e.y1 + 2, Render2D.alpha(0xFFFFFFFF, 0.20 * f));

                int ty = e.y1 + (Theme.ROW_H - fh) / 2 + 1;
                int nameX = e.x1 + 7;
                if (m.isFavorite()) {
                    r.circle(e.x1 + 7, e.y1 + Theme.ROW_H / 2.0, 2, fx > 0 ? nc : Theme.ACCENT);
                    nameX += 8;
                }
                int tc = Render2D.lerpColor(Theme.TEXT_ROW, Theme.TEXT, f);
                if (f > 0.5 && fx >= 2) glowText(r, m.name, nameX, ty, tc, nc, 0.38 * f * pulse);
                else r.text(m.name, nameX, ty, tc);
                String dots = "···";
                r.text(dots, e.x2 - r.textWidth(dots) - 6, ty, Render2D.lerpColor(Theme.TEXT_DIM, nc, Math.max(hv, f) * 0.8));
                if (hover) hoverDesc = I18n.tr(m.description) + "  |  " + I18n.tr("MMB: favorite");
            }
            case T_ROW -> {
                Row rw = e.row;
                boolean hv = hover && !rw.dim;
                double h = step(hoverA, rw.label, hv, 18);
                int nc = Theme.neon(t * 1.1 + e.x1 * 0.01);
                int base = Render2D.lerpColor(Theme.ROW_OFF, Theme.ROW_HOVER, h);
                if (h > 0.02 && fx > 0) r.roundRect(e.x1, e.y1, e.x2, e.y2, Theme.RADIUS, Render2D.lerpColor(base, nc, h * 0.45));
                r.roundRect(e.x1 + (h > 0.02 && fx > 0 ? 1 : 0), e.y1 + (h > 0.02 && fx > 0 ? 1 : 0),
                        e.x2 - (h > 0.02 && fx > 0 ? 1 : 0), e.y2 - (h > 0.02 && fx > 0 ? 1 : 0), Theme.RADIUS, base);
                int ty = e.y1 + (Theme.ROW_H - fh) / 2 + 1;
                r.text(rw.raw ? rw.label : I18n.tr(rw.label), e.x1 + 7, ty, rw.dim ? Theme.TEXT_DIM : Theme.TEXT);
                String v;
                if (rw.bind != null) v = binding == rw.bind ? I18n.tr("press a key...") : Keys.name(rw.bind.getKey());
                else v = rw.value == null ? "" : (rw.rawValue ? rw.value.get() : I18n.tr(rw.value.get()));
                r.text(v, e.x2 - r.textWidth(v) - 7, ty, rw.dim ? Theme.TEXT_DIM : Theme.ACCENT);
                if (hover) hoverDesc = I18n.tr(rw.hint);
            }
            case T_BIND -> {
                int ty = e.y1 + (BIND_H - fh) / 2 + 1;
                r.text(I18n.tr("Bind"), e.x1 + 4, ty, Theme.TEXT_ROW);
                String v = binding == e.module ? I18n.tr("press a key...") : Keys.name(e.module.getKey());
                r.text(v, e.x2 - r.textWidth(v) - 4, ty, binding == e.module ? Theme.neon(t * 3) : Theme.TEXT_DIM);
            }
            case T_SETTING -> {
                Setting<?> s = e.setting;
                int nc = Theme.neon(t * 1.1 + e.y1 * 0.0);
                if (s instanceof BoolSetting b) {
                    int ty = e.y1 + (BOOL_H - fh) / 2 + 1;
                    r.text(I18n.tr(b.name), e.x1 + 4, ty, Theme.TEXT_ROW);
                    double a = step(hoverA, b, b.get(), 20);
                    int tx2 = e.x2 - 4, tx1 = tx2 - 20;
                    if (a > 0.05 && fx >= 2) r.roundRect(tx1 - 1, e.y1 + 2, tx2 + 1, e.y1 + 14, 6, Render2D.alpha(nc, 0.28 * a));
                    r.roundRect(tx1, e.y1 + 3, tx2, e.y1 + 13, 5, Render2D.lerpColor(Theme.SLIDER_TRACK, nc, a));
                    int kx = tx1 + 1 + (int) Math.round((tx2 - tx1 - 10) * a);
                    r.circle(kx + 4, e.y1 + 8, 4, Theme.KNOB);
                } else if (s instanceof ModeSetting m) {
                    int ty = e.y1 + (MODE_H - fh) / 2 + 1;
                    r.text(I18n.tr(m.name), e.x1 + 4, ty, Theme.TEXT_ROW);
                    String v = I18n.tr(m.get());
                    r.text(v, e.x2 - r.textWidth(v) - 4, ty, Theme.ACCENT);
                } else if (s instanceof StringSetting st) {
                    int ty = e.y1 + (MODE_H - fh) / 2 + 1;
                    r.text(I18n.tr(st.name), e.x1 + 4, ty, Theme.TEXT_ROW);
                    boolean ed = editing == st;
                    String v = st.get();
                    if (ed && (System.currentTimeMillis() / 500) % 2 == 0) v += "|";
                    int maxW = (e.x2 - e.x1) - r.textWidth(I18n.tr(st.name)) - 20;
                    while (v.length() > 1 && r.textWidth(v) > maxW) v = v.substring(1);
                    r.text(v, e.x2 - r.textWidth(v) - 4, ty, ed ? Theme.TEXT : Theme.ACCENT);
                } else if (s instanceof NumberSetting n) {
                    r.text(I18n.tr(n.name), e.x1 + 4, e.y1 + 3, Theme.TEXT_ROW);
                    String v = n.display();
                    r.text(v, e.x2 - r.textWidth(v) - 4, e.y1 + 3, Theme.TEXT);
                    int sx1 = e.x1 + 4, sx2 = e.x2 - 4, sy = e.y1 + 17;
                    r.roundRect(sx1, sy, sx2, sy + 3, 1, Theme.SLIDER_TRACK);
                    int fill = (int) ((sx2 - sx1) * n.progress());
                    int fc = fx > 0 ? Render2D.lerpColor(Theme.NEON_A, Theme.NEON_B, n.progress()) : Theme.SLIDER_FILL;
                    r.roundRect(sx1, sy, sx1 + Math.max(1, fill), sy + 3, 1, fc);
                    if (fx >= 2 && (hover || dragging == n)) r.circle(sx1 + fill, sy + 1.5, 6, Render2D.alpha(fc, 0.28));
                    r.circle(sx1 + fill, sy + 1.5, 3.5, Theme.KNOB);
                }
            }
            default -> {}
        }
    }

    private void drawSearch(Render2D r, int nc) {
        r.roundRect(searchX1, searchY1, searchX2, searchY2, 5, searchFocused ? (fx > 0 ? nc : Theme.ACCENT) : Theme.BORDER);
        r.roundRect(searchX1 + 1, searchY1 + 1, searchX2 - 1, searchY2 - 1, 4, Theme.SEARCH_BG);
        int ty = searchY1 + (16 - r.fontHeight()) / 2 + 1;
        if (query.isEmpty() && !searchFocused) {
            r.text(I18n.tr(selected == Category.CONFIGS ? "Config name" : "Search"), searchX1 + 7, ty, Theme.TEXT_DIM);
        } else {
            boolean caret = searchFocused && (System.currentTimeMillis() / 500) % 2 == 0;
            r.text(query + (caret ? "|" : ""), searchX1 + 7, ty, Theme.TEXT);
        }
    }

    // ---- переключатель темы ----
    private static final int[][] SWATCH = {
            {0xFF9D6BFF, 0xFFFF4FD8}, // Neon
            {0xFF6C5A9E, 0xFF9E8AD0}, // Dusk
            {0xFFF6F2FF, 0xFFCBBBF5}  // White
    };

    private void drawOrb(Render2D r, double time) {
        double step = 18.0;
        double pillW = 18.0 + orbT * (step * 3 + 4);
        double x1 = orbCx - 9, x2 = x1 + pillW;
        if (orbT > 0.01) {
            r.roundRect((int) x1 - 1, (int) (orbCy - 10), (int) Math.round(x2) + 1, (int) (orbCy + 10), 10, Theme.BORDER);
            r.roundRect((int) x1, (int) (orbCy - 9), (int) Math.round(x2), (int) (orbCy + 9), 9, Theme.SEARCH_BG);
        }
        // кружки-цвета
        if (orbT > 0.25) {
            double rad = 6.0 * Math.min(1.0, (orbT - 0.25) / 0.75);
            for (int i = 0; i < 3; i++) {
                double cx = orbCx + step * (i + 1);
                if (cx + rad > x2) continue;
                boolean cur = Theme.mode == i;
                r.circle(cx, orbCy, rad + 1.5, cur ? Theme.ACCENT : Theme.BORDER);
                r.circle(cx, orbCy, rad, SWATCH[i][0], SWATCH[i][1]);
            }
        }
        // переливающийся неоновый шарик (фиолетовый ↔ розовый)
        if (fx >= 2) r.circle(orbCx, orbCy, 11.0, Render2D.alpha(Theme.neon(time * 1.6), 0.20));
        r.circle(orbCx, orbCy, 8.5, Render2D.lerpColor(Theme.BORDER, Theme.neon(time * 1.6), 0.7));
        r.circle(orbCx, orbCy, 7.0, Theme.neon(time * 1.6), Theme.neon(time * 1.6 + 1.3));
    }

    // =====================================================================
    // Ввод
    // =====================================================================
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        StringSetting editBefore = editing;
        editing = null;

        // --- тема ---
        if (Math.hypot(mx - orbCx, my - orbCy) <= 9 && button == 0) {
            orbOpen = !orbOpen;
            searchFocused = false;
            binding = null;
            return true;
        }
        if (orbOpen && orbT > 0.8) {
            for (int i = 0; i < 3; i++) {
                double cx = orbCx + 18.0 * (i + 1);
                if (Math.hypot(mx - cx, my - orbCy) <= 8 && button == 0) {
                    Theme.apply(i);
                    orbOpen = false;
                    return true;
                }
            }
        }
        orbOpen = false;

        // --- поиск: активируется только ЛКМ по строке ---
        boolean onSearch = mx >= searchX1 && mx < searchX2 && my >= searchY1 && my < searchY2;
        if (onSearch) {
            if (button == 0) {
                searchFocused = true;
                binding = null;
            } else if (button == 1) {
                query = "";
            }
            return true;
        }
        searchFocused = false;

        // --- перетаскивание окна ---
        boolean inWin = mx >= wx && mx < wx + winW && my >= wy && my < wy + winH;
        if (inWin && my < wy + Theme.TITLE_H && button == 0) {
            draggingWin = true;
            dragOffX = (int) mx - wx;
            dragOffY = (int) my - wy;
            binding = null;
            return true;
        }

        // --- вкладки ---
        for (int i = 0; i < cats.size(); i++) {
            int x1 = wx + 7, x2 = wx + Theme.SIDE_W - 7;
            int y1 = tabY(i), y2 = y1 + tabH;
            if (mx >= x1 && mx < x2 && my >= y1 && my < y2) {
                selected = cats.get(i);
                query = "";
                binding = null;
                return true;
            }
        }

        // --- элементы ---
        Module bindBefore = binding;
        binding = null;
        for (int k = els.size() - 1; k >= 0; k--) {
            El e = els.get(k);
            if (!inClip(e, mx, my)) continue;
            if (e.type == T_MODULE) {
                boolean onDots = mx >= e.x2 - 22;
                if (button == 2) {
                    e.module.setFavorite(!e.module.isFavorite());
                } else if (button == 1 || onDots || !e.module.toggleable()) {
                    expAnim.putIfAbsent(e.module, expanded.contains(e.module) ? 1.0 : 0.0);
                    if (!expanded.remove(e.module)) expanded.add(e.module);
                    ModuleManager.get().touch(e.module);
                } else if (button == 0) {
                    e.module.toggle();
                    ModuleManager.get().touch(e.module);
                }
                return true;
            }
            if (e.type == T_ROW) {
                Row rw = e.row;
                if (rw.bind != null) {
                    if (button == 0) binding = (bindBefore == rw.bind) ? null : rw.bind;
                    else if (button == 1) rw.bind.setKey(-1);
                    return true;
                }
                if (rw.dim) return true;
                if (button == 0 && rw.left != null) rw.left.run();
                else if (button == 1 && rw.right != null) rw.right.run();
                return true;
            }
            if (e.type == T_BIND) {
                binding = (bindBefore == e.module) ? null : e.module;
                return true;
            }
            Setting<?> s = e.setting;
            if (s instanceof BoolSetting b) b.toggle();
            else if (s instanceof ModeSetting m) m.cycle(button == 1 ? -1 : 1);
            else if (s instanceof StringSetting st) editing = (editBefore == st) ? null : st;
            else if (s instanceof NumberSetting n) {
                dragging = n;
                dragEl = e;
                setFromMouse(mx);
            }
            return true;
        }
        if (inWin) return true;
        return super.mouseClicked(event, doubleClick);
    }

    private void setFromMouse(double mx) {
        if (dragging == null || dragEl == null) return;
        int x1 = dragEl.x1 + 4, x2 = dragEl.x2 - 4;
        double t = Math.max(0, Math.min(1, (mx - x1) / (double) (x2 - x1)));
        dragging.set(dragging.min + (dragging.max - dragging.min) * t);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingWin) {
            wx = (int) event.x() - dragOffX;
            wy = (int) event.y() - dragOffY;
            return true;
        }
        if (dragging != null) {
            setFromMouse(event.x());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        dragEl = null;
        draggingWin = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (mx >= cx1 && mx < cx2 + 6 && my >= cy1 && my < cy2) {
            double cur = scroll.getOrDefault(selected, 0.0);
            scroll.put(selected, Math.max(0, Math.min(maxScroll, cur - scrollY * 24)));
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();

        // 0) редактируется текстовая настройка
        if (editing != null) {
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                String v = editing.get();
                if (!v.isEmpty()) editing.set(v.substring(0, v.length() - 1));
            } else if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                editing = null;
            }
            return true;
        }

        // 1) ожидаем клавишу для бинда: она НЕ попадает в поиск
        if (binding != null) {
            if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) binding.setKey(-1);
            else if (key != GLFW.GLFW_KEY_ESCAPE) binding.setKey(key);
            binding = null;
            return true;
        }

        // 2) поиск в фокусе
        if (searchFocused) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                searchFocused = false;
            } else if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
                scroll.put(selected, 0.0);
            }
            return true;
        }

        // 3) обычный режим
        if (key == ModuleManager.GUI_KEY) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (editing != null) {
            int c0 = event.codepoint();
            if (c0 >= 32 && c0 != 127) editing.set(editing.get() + new String(Character.toChars(c0)));
            return true;
        }
        if (binding != null || !searchFocused) return true; // символы идут в поиск только при фокусе
        int cp = event.codepoint();
        if (cp < 32 || cp == 127) return true;
        if (query.length() < 24) {
            query += new String(Character.toChars(cp));
            scroll.put(selected, 0.0);
        }
        return true;
    }
}
