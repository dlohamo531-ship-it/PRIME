package net.primeclient;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.primeclient.amethyst.AmethystScanner;
import net.primeclient.analysis.AnalysisHub;
import net.primeclient.config.ConfigManager;
import net.primeclient.config.PrimeSections;
import net.primeclient.hud.AmethystHudElement;
import net.primeclient.ui.ConfigScreen;

import java.util.Map;

public final class PrimeBootstrap implements ClientModInitializer {
    public static ConfigManager CONFIG;
    public static PrimeSections SETTINGS;
    public static AmethystScanner AMETHYST;
    public static AnalysisHub HUB;

    @Override
    public void onInitializeClient() {
        MinecraftClient mc = MinecraftClient.getInstance();
        String version = FabricLoader.getInstance().getModContainer("primeclient")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");

        CONFIG = new ConfigManager(FabricLoader.getInstance().getConfigDir(), mc::execute, version);
        SETTINGS = new PrimeSections(CONFIG);
        CONFIG.start();

        AMETHYST = new AmethystScanner(SETTINGS.amethyst);
        HUB = new AnalysisHub();
        HUB.register(AMETHYST);

        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> AMETHYST.onChunkLoad(chunk.getPos()));
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> AMETHYST.onChunkUnload(chunk.getPos()));
        ClientTickEvents.END_CLIENT_TICK.register(AMETHYST::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> AMETHYST.reset());

        AmethystHudElement hudElement = new AmethystHudElement(SETTINGS.hud, AMETHYST);
        HudElementRegistry.addLast(Identifier.of("primeclient", "amethyst"), (ctx, tickCounter) -> hudElement.render(ctx));

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> CONFIG.shutdown());

        // /prime configs  -> Config-Verwaltung öffnen | /prime overview -> gemeinsame Analyse-Übersicht
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("prime")
                        .then(ClientCommandManager.literal("configs").executes(c -> {
                            mc.send(() -> mc.setScreen(new ConfigScreen(CONFIG, null)));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("overview").executes(c -> {
                            for (Map.Entry<String, Integer> e : HUB.countsPerDetector().entrySet()) {
                                c.getSource().sendFeedback(Text.literal("[PRIME] " + e.getKey() + ": " + e.getValue() + " Ergebnisse"));
                            }
                            int shown = 0;
                            for (AnalysisHub.ChunkOverview o : HUB.overview()) {
                                if (shown++ >= 5) break;
                                c.getSource().sendFeedback(Text.literal("[PRIME] Chunk " + (o.chunk().getStartX() >> 4) + "/"
                                        + (o.chunk().getStartZ() >> 4) + ": " + o.results().size() + " Ergebnisse von "
                                        + String.join(", ", o.detectors())));
                            }
                            return 1;
                        }))));
    }
}
