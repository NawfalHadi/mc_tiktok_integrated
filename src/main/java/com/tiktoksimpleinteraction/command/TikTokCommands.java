package com.tiktoksimpleinteraction.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import com.tiktoksimpleinteraction.tiktok.TikTokService;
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

/**
 * Registers all /tiktok commands:
 * - Live connection: /tiktok connect, disconnect, status, apikey
 * - Offline triggers for every feature: /tiktok trigger chat | viewer | gift
 */
public final class TikTokCommands {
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
						String state = tikTokService.isConnected()
							? "CONNECTED (@" + tikTokService.getTargetUsername() + ")"
							: (tikTokService.isConnecting()
								? "CONNECTING (@" + tikTokService.getTargetUsername() + ")"
								: "OFFLINE");

						ctx.getSource().sendSuccess(() -> Component.empty()
							.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
							.append(Component.literal("Status: " + state + " | ").withStyle(ChatFormatting.WHITE))
							.append(Component.literal("Live Viewers: " + tab.getLiveViewerCount() + " | ").withStyle(ChatFormatting.AQUA))
							.append(Component.literal("Tracked in Tab: " + tab.getTrackedViewerCount()).withStyle(ChatFormatting.GOLD)),
							false
						);
						return 1;
					})
				)
				// /tiktok apikey <key> (optional EulerStream API key)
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
						// /tiktok trigger viewer join <username> [points]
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
						// /tiktok trigger viewer points <username> <amount>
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
						// /tiktok trigger viewer leave <username>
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
						// /tiktok trigger viewer count <count>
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
						// /tiktok trigger viewer demo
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
						// /tiktok trigger viewer clear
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
					// 3. Trigger Wandering Trader Gift: /tiktok trigger gift <username> <gift_name> [item] [count]
					.then(Commands.literal("gift")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("gift_name", StringArgumentType.word())
								.executes(ctx -> executeGiftTrigger(
									ctx.getSource(),
									interactionHandler,
									StringArgumentType.getString(ctx, "username"),
									StringArgumentType.getString(ctx, "gift_name"),
									null,
									1
								))
								.then(Commands.argument("item", ItemArgument.item(buildContext))
									.executes(ctx -> {
										ItemStack stack = ItemArgument.getItem(ctx, "item").createItemStack(1);
										return executeGiftTrigger(
											ctx.getSource(),
											interactionHandler,
											StringArgumentType.getString(ctx, "username"),
											StringArgumentType.getString(ctx, "gift_name"),
											stack,
											1
										);
									})
									.then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
										.executes(ctx -> {
											int count = IntegerArgumentType.getInteger(ctx, "count");
											ItemStack stack = ItemArgument.getItem(ctx, "item").createItemStack(count);
											return executeGiftTrigger(
												ctx.getSource(),
												interactionHandler,
												StringArgumentType.getString(ctx, "username"),
												StringArgumentType.getString(ctx, "gift_name"),
												stack,
												count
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
		String giftName,
		ItemStack overrideStack,
		int count
	) {
		ServerPlayer target = source.getPlayer();
		interactionHandler.handleGift(
			source.getServer(),
			target,
			username,
			username,
			giftName,
			count,
			5,
			overrideStack
		);
		return 1;
	}
}
