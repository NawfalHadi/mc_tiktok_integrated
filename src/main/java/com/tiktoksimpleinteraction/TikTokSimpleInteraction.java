package com.tiktoksimpleinteraction;

import com.tiktoksimpleinteraction.command.TikTokCommands;
import com.tiktoksimpleinteraction.gift.WanderingGiftManager;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import com.tiktoksimpleinteraction.tiktok.TikTokService;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TikTokSimpleInteraction implements ModInitializer {
	public static final String MOD_ID = "tiktok_simple_interaction";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ViewerTabManager viewerTabManager;
	private static WanderingGiftManager wanderingGiftManager;
	private static InteractionHandler interactionHandler;
	private static TikTokService tikTokService;

	@Override
	public void onInitialize() {
		viewerTabManager = new ViewerTabManager();
		wanderingGiftManager = new WanderingGiftManager();
		interactionHandler = new InteractionHandler(viewerTabManager, wanderingGiftManager);
		tikTokService = new TikTokService(interactionHandler);

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			TikTokCommands.register(dispatcher, registryAccess, tikTokService, interactionHandler)
		);

		ServerTickEvents.END_SERVER_TICK.register(server ->
			wanderingGiftManager.tick(server)
		);

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
			viewerTabManager.syncToPlayer(handler.getPlayer())
		);

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			tikTokService.disconnect(server);
			wanderingGiftManager.clear();
			viewerTabManager.reset();
		});

		LOGGER.info("TikTok Simple Interaction initialized!");
	}

	public static InteractionHandler getInteractionHandler() {
		return interactionHandler;
	}

	public static TikTokService getTikTokService() {
		return tikTokService;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
