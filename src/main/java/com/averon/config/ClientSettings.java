package com.averon.config;

import com.google.gson.JsonObject;

/** Общие настройки клиента (страница Settings). Сохраняются в averon.json под ключом __client. */
public final class ClientSettings {
    private ClientSettings() {}

    public static boolean autoSave = true;
    public static boolean notifications = true;
    /** Язык меню: en / ru / uk. */
    public static String language = "en";
    /** Эффекты меню: 0 = выкл, 1 = лёгкие, 2 = полные (неон, переливы, свечение). */
    public static int menuFx = 2;

    public static JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("autoSave", autoSave);
        o.addProperty("notifications", notifications);
        o.addProperty("language", language);
        o.addProperty("menuFx", menuFx);
        return o;
    }

    public static void load(JsonObject o) {
        if (o == null) return;
        if (o.has("autoSave")) autoSave = o.get("autoSave").getAsBoolean();
        if (o.has("notifications")) notifications = o.get("notifications").getAsBoolean();
        if (o.has("menuFx")) menuFx = Math.max(0, Math.min(2, o.get("menuFx").getAsInt()));
        if (o.has("language")) {
            String l = o.get("language").getAsString();
            if (l.equals("en") || l.equals("ru") || l.equals("uk")) language = l;
        }
    }
}
