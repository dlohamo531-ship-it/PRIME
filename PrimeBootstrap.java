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
import net.primeclient.module.ModuleManager;
import net.primeclient.module.impl.*;
import net.primeclient.ui.ClickGui;
import net.primeclient.ui.ConfigScreen;

import java.util.Map;

public final class PrimeBootstrap implements ClientModInitializer {
    public static ConfigManager CONFIG;
    public static PrimeSections SETTINGS;
    public static AmethystScanner AMETHYST;
    public static AnalysisHub HUB;
    public static ModuleManager MODULES;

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

        // Module (RightShift öffnet das Menü)
        MODULES = new ModuleManager(SETTINGS.modules, () -> {
            if (mc.player != null && mc.currentScreen == null) mc.setScreen(new ClickGui(MODULES, CONFIG));
        });
        MODULES.register(new AutoCrystal());
        MODULES.register(new MaceSwap());
        MODULES.register(new ElytraMaceSwap());
        MODULES.register(new StunSlam());
        MODULES.register(new AutoTotem());
        MODULES.register(new Sprint());
        MODULES.register(new Fullbright());
        MODULES.register(new PrimeAmethystModule(SETTINGS.amethyst));

        ClientTickEvents.START_CLIENT_TICK.register(client -> MODULES.tick());
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> AMETHYST.onChunkLoad(chunk.getPos()));
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> AMETHYST.onChunkUnload(chunk.getPos()));
        ClientTickEvents.END_CLIENT_TICK.register(AMETHYST::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> AMETHYST.reset());

        AmethystHudElement hudElement = new AmethystHudElement(SETTINGS.hud, AMETHYST);
        HudElementRegistry.addLast(Identifier.of("primeclient", "amethyst"), (ctx, tickCounter) -> hudElement.render(ctx));

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> CONFIG.shutdown());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("prime")
                        .then(ClientCommandManager.literal("gui").executes(c -> {
                            mc.send(() -> mc.setScreen(new ClickGui(MODULES, CONFIG)));
                            return 1;
                        }))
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
