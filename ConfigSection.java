package net.primeclient.config;

import com.google.gson.JsonObject;

/** Ein vom Config-System verwalteter Einstellungsbereich. */
public interface ConfigSection {
    /** Eindeutige ID, z.B. "gui", "hud", "modules", "primechunk", "spawneralert", "amethyst". */
    String id();

    /** Werkseinstellungen. */
    JsonObject defaults();

    /** Aktueller Zustand als JSON (Kopie). */
    JsonObject write();

    /** Zustand aus JSON übernehmen. Muss fehlertolerant sein (fehlende Werte -> Default). */
    void read(JsonObject json);

    default void reset() { read(defaults()); }
}
