package net.primeclient.module.impl;

import net.primeclient.config.SettingsSection;
import net.primeclient.module.Feature;

/** Schaltet den Amethyst-Scanner (PRIME CHUNK) ein/aus. */
public final class PrimeAmethystModule extends Feature {
    private final SettingsSection amethyst;

    public PrimeAmethystModule(SettingsSection amethyst) {
        super("prime_amethyst", "PRIME Amethyst", Category.WORLD, "Erkennt Amethyst-Geoden und -Strukturen im Chunk.");
        this.amethyst = amethyst;
    }

    @Override public void onEnable() { amethyst.setBool("enabled", true); }
    @Override public void onDisable() { amethyst.setBool("enabled", false); }
}
