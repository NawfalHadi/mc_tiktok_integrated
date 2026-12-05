package com.tiktoksimpleinteraction.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import com.tiktoksimpleinteraction.tiktok.TikTokService;
import com.tiktoksimpleinteraction.vault.GiftVaultManager;
import com.tiktoksimpleinteraction.viewer.ViewerData;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Registers all /tiktok commands:
 * - Live connection: /tiktok connect, disconnect, status, apikey
 * - Vault / Coin Jar controls: /tiktok vault goal | addcoins | clear | cache
 * - Offline triggers for EVERY feature: /tiktok trigger chat | viewer | gift | gift_url | gift_sample
 */
public final class TikTokCommands {
	public static final String SAMPLE_ROSE_ID = "5655";
	public static final String SAMPLE_ROSE_URL =
		"https://p16-webcast.tiktokcdn.com/img/maliva/webcast-va/eba3a9bb85c33e017f3648eaf88d7189~tplv-obj.webp";

	private TikTokCommands() {
	}

	public static void register(
		CommandDispatcher<CommandSourceStack> dispatcher,
		CommandBuildContext buildContext,
		TikTokService tikTokService,
		InteractionHandler interactionHandler
	) {
		dispatcher.register(
			Commands.literal("tiktok")
				// /tiktok connect <tt_username>
				.then(Commands.literal("connect")
					.then(Commands.argument("tt_username", StringArgumentType.word())
						.executes(ctx -> {
							String username = StringArgumentType.getString(ctx, "tt_username");
							tikTokService.connect(ctx.getSource().getServer(), username);
							return 1;
						})
					)
				)
				// /tiktok disconnect
				.then(Commands.literal("disconnect")
					.executes(ctx -> {
						boolean disconnected = tikTokService.disconnect(ctx.getSource().getServer());
						if (!disconnected) {
							ctx.getSource().sendSuccess(
								() -> Component.literal("[TikTok] Not currently connected.").withStyle(ChatFormatting.GRAY),
								false
							);
						}
						return 1;
					})
				)
				// /tiktok status
				.then(Commands.literal("status")
					.executes(ctx -> {
						ViewerTabManager tab = interactionHandler.getViewerTabManager();
						GiftVaultManager vault = interactionHandler.getGiftVaultManager();
						String state = tikTokService.isConnected()
							? "CONNECTED (@" + tikTokService.getTargetUsername() + ")"
							: (tikTokService.isConnecting()
								? "CONNECTING (@" + tikTokService.getTargetUsername() + ")"
								: "OFFLINE");

						ctx.getSource().sendSuccess(() -> Component.empty()
							.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
							.append(Component.literal("Status: " + state + " | ").withStyle(ChatFormatting.WHITE))
							.append(Component.literal("Viewers: " + tab.getLiveViewerCount() + " (Tab: " + tab.getTrackedViewerCount() + ") | ").withStyle(ChatFormatting.AQUA))
							.append(Component.literal("Jar: " + vault.getTotalCoins() + "/" + vault.getCoinGoal() + " coins").withStyle(ChatFormatting.GOLD)),
							false
						);
						return 1;
					})
				)
				// /tiktok apikey <key>
				.then(Commands.literal("apikey")
					.then(Commands.argument("key", StringArgumentType.greedyString())
						.executes(ctx -> {
							String key = StringArgumentType.getString(ctx, "key");
							tikTokService.setApiKey(key);
							ctx.getSource().sendSuccess(
								() -> Component.literal("[TikTok] EulerStream API key saved for this session.").withStyle(ChatFormatting.GREEN),
								false
							);
							return 1;
						})
					)
				)
				// Vault & Coin Jar commands: /tiktok vault ...
				.then(Commands.literal("vault")
					// /tiktok vault goal <coins>
					.then(Commands.literal("goal")
						.then(Commands.argument("coins", LongArgumentType.longArg(1))
							.executes(ctx -> {
								long goal = LongArgumentType.getLong(ctx, "coins");
								interactionHandler.getGiftVaultManager().setCoinGoal(ctx.getSource().getServer(), goal);
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Vault] Coin Jar goal set to " + goal + " coins.").withStyle(ChatFormatting.GREEN),
									false
								);
								return 1;
							})
						)
					)
					// /tiktok vault addcoins <amount>
					.then(Commands.literal("addcoins")
						.then(Commands.argument("amount", LongArgumentType.longArg(1))
							.executes(ctx -> {
								long amount = LongArgumentType.getLong(ctx, "amount");
								GiftVaultManager vault = interactionHandler.getGiftVaultManager();
								vault.addCoinsOnly(ctx.getSource().getServer(), amount);
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Vault] Added +" + amount + " coins -> Jar now has "
										+ vault.getTotalCoins() + "/" + vault.getCoinGoal() + " coins. Open Inventory (E) to view!")
										.withStyle(ChatFormatting.GOLD),
									false
								);
								return 1;
							})
						)
					)
					// /tiktok vault clear
					.then(Commands.literal("clear")
						.executes(ctx -> {
							interactionHandler.getGiftVaultManager().clear(ctx.getSource().getServer());
							ctx.getSource().sendSuccess(
								() -> Component.literal("[Vault] Cleared Coin Jar and all 4x4 Gift Vault slots.").withStyle(ChatFormatting.YELLOW),
								false
							);
							return 1;
						})
					)
					// /tiktok vault cache
					.then(Commands.literal("cache")
						.executes(ctx -> {
							int count = GiftLocalStorage.getCachedGiftCount();
							String dir = GiftLocalStorage.getGiftsDir().toAbsolutePath().toString();
							ctx.getSource().sendSuccess(
								() -> Component.literal("[Vault] Local gift cache has " + count + " giftId(s) stored in: " + dir)
									.withStyle(ChatFormatting.AQUA),
								false
							);
							return 1;
						})
					)
				)
				// Offline testing triggers for EVERY feature
				.then(Commands.literal("trigger")
					// 1. Trigger TikTok Chat: /tiktok trigger chat <username> <message>
					.then(Commands.literal("chat")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("message", StringArgumentType.greedyString())
								.executes(ctx -> {
									String username = StringArgumentType.getString(ctx, "username");
									String message = StringArgumentType.getString(ctx, "message");
									interactionHandler.handleChat(ctx.getSource().getServer(), username, username, message);
									return 1;
								})
							)
						)
					)
					// 2. Trigger Viewer / Tab List features: /tiktok trigger viewer ...
					.then(Commands.literal("viewer")
						.then(Commands.literal("join")
							.then(Commands.argument("username", StringArgumentType.word())
								.executes(ctx -> executeViewerJoin(ctx.getSource(), interactionHandler, StringArgumentType.getString(ctx, "username"), 10))
								.then(Commands.argument("points", IntegerArgumentType.integer(0))
									.executes(ctx -> executeViewerJoin(
										ctx.getSource(),
										interactionHandler,
										StringArgumentType.getString(ctx, "username"),
										IntegerArgumentType.getInteger(ctx, "points")
									))
								)
							)
						)
						.then(Commands.literal("points")
							.then(Commands.argument("username", StringArgumentType.word())
								.then(Commands.argument("amount", IntegerArgumentType.integer())
									.executes(ctx -> {
										String username = StringArgumentType.getString(ctx, "username");
										int amount = IntegerArgumentType.getInteger(ctx, "amount");
										ViewerData viewer = interactionHandler.handleViewerPoints(
											ctx.getSource().getServer(),
											username,
											username,
											amount
										);
										int rank = interactionHandler.getViewerTabManager().getRankOf(viewer.getUniqueId());
										ctx.getSource().sendSuccess(
											() -> Component.literal("[Trigger] " + viewer.getDisplayName()
												+ " now has " + viewer.getPoints() + " pts (Rank #" + rank + "). Press TAB to view!")
												.withStyle(ChatFormatting.YELLOW),
											false
										);
										return 1;
									})
								)
							)
						)
						.then(Commands.literal("leave")
							.then(Commands.argument("username", StringArgumentType.word())
								.executes(ctx -> {
									String username = StringArgumentType.getString(ctx, "username");
									boolean removed = interactionHandler.handleViewerLeave(ctx.getSource().getServer(), username);
									ctx.getSource().sendSuccess(
										() -> Component.literal(removed
											? "[Trigger] Removed viewer " + username + " from Tab."
											: "[Trigger] Viewer " + username + " was not in Tab.")
											.withStyle(removed ? ChatFormatting.YELLOW : ChatFormatting.GRAY),
										false
									);
									return 1;
								})
							)
						)
						.then(Commands.literal("count")
							.then(Commands.argument("count", IntegerArgumentType.integer(0))
								.executes(ctx -> {
									int count = IntegerArgumentType.getInteger(ctx, "count");
									interactionHandler.handleLiveViewerCount(ctx.getSource().getServer(), count);
									ctx.getSource().sendSuccess(
										() -> Component.literal("[Trigger] Live viewer count set to " + count + ". Press TAB to view!")
											.withStyle(ChatFormatting.AQUA),
										false
									);
									return 1;
								})
							)
						)
						.then(Commands.literal("demo")
							.executes(ctx -> {
								MinecraftServer server = ctx.getSource().getServer();
								interactionHandler.handleViewerJoin(server, "nina_live", "Nina", 420);
								interactionHandler.handleViewerJoin(server, "budi_gg", "BudiGG", 260);
								interactionHandler.handleViewerJoin(server, "sara_mc", "SaraMC", 150);
								interactionHandler.handleViewerJoin(server, "kevin99", "Kevin99", 80);
								interactionHandler.handleViewerJoin(server, "lurker01", "Lurker01", 15);
								interactionHandler.handleLiveViewerCount(server, 42);
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Trigger] Spawned 5 demo viewers in Tab with ranks & points. Hold TAB to check!")
										.withStyle(ChatFormatting.GREEN),
									false
								);
								return 1;
							})
						)
						.then(Commands.literal("clear")
							.executes(ctx -> {
								interactionHandler.getViewerTabManager().clearViewers(ctx.getSource().getServer());
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Trigger] Cleared all TikTok viewers from Tab.").withStyle(ChatFormatting.YELLOW),
									false
								);
								return 1;
							})
						)
					)
					// 3a. Quick sample trigger using the TikTok CDN Rose .webp URL:
					// /tiktok trigger gift_sample <username> [count] [coins]
					.then(Commands.literal("gift_sample")
						.then(Commands.argument("username", StringArgumentType.word())
							.executes(ctx -> executeGiftTrigger(
								ctx.getSource(),
								interactionHandler,
								StringArgumentType.getString(ctx, "username"),
								SAMPLE_ROSE_ID,
								"Rose",
								10,
								1,
								SAMPLE_ROSE_URL,
								null
							))
							.then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
								.executes(ctx -> executeGiftTrigger(
									ctx.getSource(),
									interactionHandler,
									StringArgumentType.getString(ctx, "username"),
									SAMPLE_ROSE_ID,
									"Rose",
									10,
									IntegerArgumentType.getInteger(ctx, "count"),
									SAMPLE_ROSE_URL,
									null
								))
								.then(Commands.argument("coins", IntegerArgumentType.integer(1, 100000))
									.executes(ctx -> executeGiftTrigger(
										ctx.getSource(),
										interactionHandler,
										StringArgumentType.getString(ctx, "username"),
										SAMPLE_ROSE_ID,
										"Rose",
										IntegerArgumentType.getInteger(ctx, "coins"),
										IntegerArgumentType.getInteger(ctx, "count"),
										SAMPLE_ROSE_URL,
										null
									))
								)
							)
						)
					)
					// 3b. Custom URL trigger (fetches & caches .webp/.png by gift_id in local storage):
					// /tiktok trigger gift_url <username> <gift_id> <gift_name> <coins> <count> <image_url>
					.then(Commands.literal("gift_url")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("gift_id", StringArgumentType.word())
								.then(Commands.argument("gift_name", StringArgumentType.word())
									.then(Commands.argument("coins", IntegerArgumentType.integer(1, 100000))
										.then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
											.then(Commands.argument("image_url", StringArgumentType.greedyString())
												.executes(ctx -> executeGiftTrigger(
													ctx.getSource(),
													interactionHandler,
													StringArgumentType.getString(ctx, "username"),
													StringArgumentType.getString(ctx, "gift_id"),
													StringArgumentType.getString(ctx, "gift_name"),
													IntegerArgumentType.getInteger(ctx, "coins"),
													IntegerArgumentType.getInteger(ctx, "count"),
													StringArgumentType.getString(ctx, "image_url"),
													null
												))
											)
										)
									)
								)
							)
						)
					)
					// 3c. Simple gift trigger (spawns custom TikTokGiftItem, or optional vanilla item override):
					// /tiktok trigger gift <username> <gift_name> [item] [count]
					.then(Commands.literal("gift")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("gift_name", StringArgumentType.word())
								.executes(ctx -> {
									String giftName = StringArgumentType.getString(ctx, "gift_name");
									return executeGiftTrigger(
										ctx.getSource(),
										interactionHandler,
										StringArgumentType.getString(ctx, "username"),
										giftName,
										giftName,
										10,
										1,
										null,
										null
									);
								})
								.then(Commands.argument("item", ItemArgument.item(buildContext))
									.executes(ctx -> {
										String giftName = StringArgumentType.getString(ctx, "gift_name");
										ItemStack stack = ItemArgument.getItem(ctx, "item").createItemStack(1);
										return executeGiftTrigger(
											ctx.getSource(),
											interactionHandler,
											StringArgumentType.getString(ctx, "username"),
											giftName,
											giftName,
											10,
											1,
											null,
											stack
										);
									})
									.then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
										.executes(ctx -> {
											String giftName = StringArgumentType.getString(ctx, "gift_name");
											int count = IntegerArgumentType.getInteger(ctx, "count");
											ItemStack stack = ItemArgument.getItem(ctx, "item").createItemStack(count);
											return executeGiftTrigger(
												ctx.getSource(),
												interactionHandler,
												StringArgumentType.getString(ctx, "username"),
												giftName,
												giftName,
												10,
												count,
												null,
												stack
											);
										})
									)
								)
							)
						)
					)
				)
		);
	}

	private static int executeViewerJoin(
		CommandSourceStack source,
		InteractionHandler interactionHandler,
		String username,
		int points
	) {
		ViewerData viewer = interactionHandler.handleViewerJoin(source.getServer(), username, username, points);
		int rank = interactionHandler.getViewerTabManager().getRankOf(viewer.getUniqueId());
		source.sendSuccess(
			() -> Component.literal("[Trigger] Viewer " + viewer.getDisplayName()
				+ " joined with " + viewer.getPoints() + " pts (Rank #" + rank + "). Hold TAB to see!")
				.withStyle(ChatFormatting.GREEN),
			false
		);
		return 1;
	}

	private static int executeGiftTrigger(
		CommandSourceStack source,
		InteractionHandler interactionHandler,
		String username,
		String giftId,
		String giftName,
		int coinValueEach,
		int count,
		@Nullable String imageUrl,
		@Nullable ItemStack overrideStack
	) {
		ServerPlayer target = source.getPlayer();
		boolean alreadyCached = GiftLocalStorage.hasCachedImage(giftId);
		interactionHandler.handleGift(
			source.getServer(),
			target,
			username,
			username,
			giftId,
			giftName,
			count,
			coinValueEach,
			imageUrl,
			overrideStack
		);
		if (alreadyCached) {
			source.sendSuccess(
				() -> Component.literal("[Cache] Loaded giftId=" + GiftLocalStorage.sanitizeGiftId(giftId, giftName) + " directly from local storage.")
					.withStyle(ChatFormatting.DARK_AQUA),
				false
			);
		}
		return 1;
	}
}
