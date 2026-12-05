package com.tiktoksimpleinteraction;

import com.tiktoksimpleinteraction.command.TikTokCommands;
import com.tiktoksimpleinteraction.config.ModConfig;
import com.tiktoksimpleinteraction.gift.ChestEventManager;
import com.tiktoksimpleinteraction.gift.GiftCelebrationManager;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.gift.LibrarianBookManager;
import com.tiktoksimpleinteraction.gift.WanderingGiftManager;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import com.tiktoksimpleinteraction.item.ModItems;
import com.tiktoksimpleinteraction.network.StreamStatusPayload;
import com.tiktoksimpleinteraction.network.VaultSyncPayload;
import com.tiktoksimpleinteraction.tiktok.TikTokService;
import com.tiktoksimpleinteraction.vault.GiftVaultManager;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TikTokSimpleInteraction implements ModInitializer {
	public static final String MOD_ID = "tiktok_simple_interaction";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ModConfig modConfig;
	private static ViewerTabManager viewerTabManager;
	private static WanderingGiftManager wanderingGiftManager;
	private static GiftCelebrationManager giftCelebrationManager;
	private static LibrarianBookManager librarianBookManager;
	private static ChestEventManager chestEventManager;
	private static GiftVaultManager giftVaultManager;
	private static InteractionHandler interactionHandler;
	private static TikTokService tikTokService;

	@Override
	public void onInitialize() {
		GiftLocalStorage.init();
		ModItems.initialize();
		PayloadTypeRegistry.clientboundPlay().register(VaultSyncPayload.TYPE, VaultSyncPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StreamStatusPayload.TYPE, StreamStatusPayload.STREAM_CODEC);

		modConfig = new ModConfig();
		viewerTabManager = new ViewerTabManager();
		wanderingGiftManager = new WanderingGiftManager();
		giftCelebrationManager = new GiftCelebrationManager();
		librarianBookManager = new LibrarianBookManager();
		chestEventManager = new ChestEventManager();
		giftVaultManager = new GiftVaultManager();
		interactionHandler = new InteractionHandler(
			modConfig,
			viewerTabManager,
			wanderingGiftManager,
			giftVaultManager,
			librarianBookManager,
			chestEventManager
		);
		tikTokService = new TikTokService(modConfig, interactionHandler);

		giftVaultManager.setJarFullListener((server, triggerPlayer, snapshotEntries, snapshotCoins) ->
			giftCelebrationManager.startCelebration(
				server,
				triggerPlayer,
				snapshotEntries,
				snapshotCoins,
				tikTokService.getTargetUsername()
			)
		);

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			TikTokCommands.register(dispatcher, registryAccess, tikTokService, interactionHandler)
		);

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			interactionHandler.tick(server);
			wanderingGiftManager.tick(server);
			giftCelebrationManager.tick(server);
			librarianBookManager.tick(server);
			chestEventManager.tick(server);
		});

		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity.entityTags().contains(GiftCelebrationManager.TEMP_NPC_TAG)
				&& !wanderingGiftManager.isTrackedEntity(entity.getUUID())
				&& !giftCelebrationManager.isTrackedEntity(entity.getUUID())
				&& !librarianBookManager.isTrackedEntity(entity.getUUID())
				&& !chestEventManager.isTrackedEntity(entity.getUUID())) {
				entity.discard();
			}
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			viewerTabManager.syncToPlayer(handler.getPlayer());
			giftVaultManager.syncToPlayer(handler.getPlayer());
			tikTokService.syncStatusToPlayer(handler.getPlayer());
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			tikTokService.disconnect(server);
			interactionHandler.clearTransientQueues();
			wanderingGiftManager.clear();
			giftCelebrationManager.clear();
			librarianBookManager.clear();
			chestEventManager.clear();
			viewerTabManager.onServerStopping();
		});

		LOGGER.info("TikTok Simple Interaction initialized!");
	}

	public static ModConfig getModConfig() {
		return modConfig;
	}

	public static InteractionHandler getInteractionHandler() {
		return interactionHandler;
	}

	public static GiftVaultManager getGiftVaultManager() {
		return giftVaultManager;
	}

	public static GiftCelebrationManager getGiftCelebrationManager() {
		return giftCelebrationManager;
	}

	public static TikTokService getTikTokService() {
		return tikTokService;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
