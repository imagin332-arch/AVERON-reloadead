package com.averon.gui;

/**
 * Все цвета и размеры GUI. Формат цвета: 0xAARRGGBB.
 * Цвета меню — обычные (не final) поля: Theme.apply(mode) переключает тему на лету.
 * Режимы: 0 = чёрная, 1 = серая, 2 = белая.
 */
public final class Theme {
    private Theme() {}

    public static final String CLIENT_NAME = "AVERON";

    public static final int BLACK = 0, GRAY = 1, WHITE = 2;
    public static int mode = BLACK;

    // ---- динамические цвета меню ----
    public static int ACCENT, TEXT, TEXT_DIM, TEXT_ROW;
    public static int DIM_OVERLAY, WIN_BG, SIDEBAR_BG, BORDER, TITLE_BG;
    public static int ROW_OFF, ROW_ON, ROW_HOVER, BLOCK_BG;
    public static int SLIDER_TRACK, SLIDER_FILL, KNOB, SEARCH_BG, TAB_ACTIVE;
    public static int HUD_ACCENT;

    // ---- фиксированные цвета главного экрана (не зависят от темы) ----
    public static final int TITLE_ACCENT = 0xFF8C7CFF;
    public static final int TITLE_BORDER = 0xFF2E2E52;
    public static final int TITLE_TEXT = 0xFFF2F2FA;

    // ---- размеры ----
    public static final int TITLE_H = 28;
    public static final int SIDE_W = 92;
    public static final int ROW_H = 18;
    public static final int ROW_GAP = 3;
    public static final int PAD = 8;
    public static final int RADIUS = 4;

    // ---- ESP ----
    public static final int ESP_PLAYER = 0xFFFF4D6D;
    public static final int ESP_HOSTILE = 0xFFFFB84D;
    public static final int ESP_PASSIVE = 0xFF4DFF88;

    static {
        apply(BLACK);
    }

    /** Неоновые цвета (фиолетовый -> розовый) для свечения и анимаций. */
    public static final int NEON_A = 0xFF9D6BFF;
    public static final int NEON_B = 0xFFFF4FD8;

    /** Плавно переливающийся неоновый цвет: phase — произвольная фаза в радианах. */
    public static int neon(double phase) {
        double u = 0.5 + 0.5 * Math.sin(phase);
        return com.averon.render.Render2D.lerpColor(NEON_A, NEON_B, u);
    }

    /**
     * 0 = Neon (фиолетовый + белый, по умолчанию), 1 = Dusk (приглушённый фиолетовый), 2 = White (светлая).
     * Константы BLACK/GRAY остаются для совместимости со старыми конфигами.
     */
    public static void apply(int m) {
        mode = Math.max(0, Math.min(2, m));
        switch (mode) {
            case GRAY -> { // Dusk
                DIM_OVERLAY = 0x66100820;
                WIN_BG = 0xEA262038;
                SIDEBAR_BG = 0xB4201A30;
                TITLE_BG = 0xB4241E38;
                BORDER = 0xFF4A3E78;
                ROW_OFF = 0xFF302848;
                ROW_ON = 0xFF4A3A7A;
                ROW_HOVER = 0xFF3A3058;
                BLOCK_BG = 0xFF272040;
                SLIDER_TRACK = 0xFF4A4068;
                SLIDER_FILL = 0xFFC4A8FF;
                KNOB = 0xFFFFFFFF;
                SEARCH_BG = 0xF01C1730;
                TAB_ACTIVE = 0xFF3C3260;
                ACCENT = 0xFFC8B0FF;
                TEXT = 0xFFFFFFFF;
                TEXT_ROW = 0xFFE0D8F4;
                TEXT_DIM = 0xFF9E92C0;
                HUD_ACCENT = 0xFFC8B0FF;
            }
            case WHITE -> {
                DIM_OVERLAY = 0x44201040;
                WIN_BG = 0xF4F4F0FF;
                SIDEBAR_BG = 0xCCEAE4FA;
                TITLE_BG = 0xCCEFEAFC;
                BORDER = 0xFFBFB2EC;
                ROW_OFF = 0xFFE6E0F8;
                ROW_ON = 0xFFD2C6F6;
                ROW_HOVER = 0xFFDCD3F6;
                BLOCK_BG = 0xFFEFEBFB;
                SLIDER_TRACK = 0xFFC4B8EA;
                SLIDER_FILL = 0xFF7A3CFF;
                KNOB = 0xFFFFFFFF;
                SEARCH_BG = 0xFFFFFFFF;
                TAB_ACTIVE = 0xFFD8CEF6;
                ACCENT = 0xFF7A3CFF;
                TEXT = 0xFF1B1030;
                TEXT_ROW = 0xFF3A2C60;
                TEXT_DIM = 0xFF7A6CA6;
                HUD_ACCENT = 0xFF9D6BFF;
            }
            default -> { // Neon
                DIM_OVERLAY = 0x88050010;
                WIN_BG = 0xE60B0618;
                SIDEBAR_BG = 0xB0080412;
                TITLE_BG = 0xB00E0820;
                BORDER = 0xFF3A2278;
                ROW_OFF = 0xFF150C2B;
                ROW_ON = 0xFF2A1458;
                ROW_HOVER = 0xFF1E1240;
                BLOCK_BG = 0xFF0F0820;
                SLIDER_TRACK = 0xFF2E2058;
                SLIDER_FILL = 0xFFB28CFF;
                KNOB = 0xFFFFFFFF;
                SEARCH_BG = 0xF2080414;
                TAB_ACTIVE = 0xFF24134F;
                ACCENT = 0xFFB28CFF;
                TEXT = 0xFFFFFFFF;
                TEXT_ROW = 0xFFDCD2FF;
                TEXT_DIM = 0xFF8E7FC2;
                HUD_ACCENT = 0xFFB28CFF;
            }
        }
    }
}
