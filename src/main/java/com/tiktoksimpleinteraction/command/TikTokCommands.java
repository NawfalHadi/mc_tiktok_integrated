package com.tiktoksimpleinteraction.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiktoksimpleinteraction.config.ModConfig;
import com.tiktoksimpleinteraction.gift.GiftCelebrationManager;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import com.tiktoksimpleinteraction.tiktok.TikTokService;
import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import com.tiktoksimpleinteraction.vault.GiftVaultManager;
import com.tiktoksimpleinteraction.viewer.ViewerData;
import com.tiktoksimpleinteraction.viewer.ViewerRole;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Registers all /tiktok commands (restricted to OP/Gamemaster level for multiplayer safety):
 * - Live connection: /tiktok connect, reconnect, disconnect, status, apikey, hud, config, book, cleanup
 * - Vault / Coin Jar controls: /tiktok vault goal | addcoins | clear | cache
 * - Offline triggers for EVERY feature: /tiktok trigger ...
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
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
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
				// /tiktok reconnect (reconnects to last saved username in config.json)
				.then(Commands.literal("reconnect")
					.executes(ctx -> {
						if (!tikTokService.reconnect(ctx.getSource().getServer())) {
							ctx.getSource().sendFailure(
								Component.literal("[TikTok] No previous username saved in config.json. Use /tiktok connect <username> first.")
							);
							return 0;
						}
						return 1;
					})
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
						ModConfig cfg = interactionHandler.getConfig();
						String state = tikTokService.isConnected()
							? "CONNECTED (@" + tikTokService.getTargetUsername() + ")"
							: (tikTokService.isConnecting()
								? "CONNECTING (@" + tikTokService.getTargetUsername() + ")"
								: "OFFLINE");

						ctx.getSource().sendSuccess(() -> Component.empty()
							.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
							.append(Component.literal("Status: " + state + " | ").withStyle(ChatFormatting.WHITE))
							.append(Component.literal("Viewers: " + tab.getLiveViewerCount() + " (Tab: " + tab.getTrackedViewerCount() + ") | ").withStyle(ChatFormatting.AQUA))
							.append(Component.literal("Jar: " + vault.getTotalCoins() + "/" + vault.getCoinGoal() + " | ").withStyle(ChatFormatting.GOLD))
							.append(Component.literal("HUD: " + (cfg.isShowLiveHud() ? "ON" : "OFF")
								+ " | AutoReconnect: " + (cfg.isAutoReconnect() ? "ON" : "OFF")).withStyle(ChatFormatting.GRAY)),
							false
						);
						return 1;
					})
				)
				// /tiktok book - prints an auto-signed Stream Gift Book of current vault anytime
				.then(Commands.literal("book")
					.executes(ctx -> {
						interactionHandler.giveSignedGiftBook(
							ctx.getSource().getServer(),
							ctx.getSource().getPlayer(),
							tikTokService.getTargetUsername(),
							false
						);
						return 1;
					})
				)
				// /tiktok hud toggle - toggles the minimal corner Live Status HUD (persisted in config.json)
				.then(Commands.literal("hud")
					.then(Commands.literal("toggle")
						.executes(ctx -> {
							ModConfig cfg = interactionHandler.getConfig();
							boolean next = !cfg.isShowLiveHud();
							cfg.setShowLiveHud(next);
							tikTokService.syncStatusToAll(ctx.getSource().getServer());
							ctx.getSource().sendSuccess(
								() -> Component.literal("[TikTok] Corner Live Status HUD is now " + (next ? "ON" : "OFF") + " (saved).")
									.withStyle(next ? ChatFormatting.GREEN : ChatFormatting.YELLOW),
								false
							);
							return 1;
						})
					)
				)
				// /tiktok config autoreconnect <true|false>
				.then(Commands.literal("config")
					.then(Commands.literal("autoreconnect")
						.then(Commands.argument("enabled", BoolArgumentType.bool())
							.executes(ctx -> {
								boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
								interactionHandler.getConfig().setAutoReconnect(enabled);
								ctx.getSource().sendSuccess(
									() -> Component.literal("[TikTok] Auto-reconnect set to " + enabled + " (saved to config.json).")
										.withStyle(ChatFormatting.GREEN),
									false
								);
								return 1;
							})
						)
					)
				)
				// /tiktok cleanup - removes any stuck/leftover temporary TikTok villagers or traders nearby
				.then(Commands.literal("cleanup")
					.executes(ctx -> {
						ServerPlayer player = ctx.getSource().getPlayer();
						ServerLevel level = ctx.getSource().getLevel();
						AABB box = player != null
							? player.getBoundingBox().inflate(128.0)
							: new AABB(-256, -64, -256, 256, 320, 256);

						int removed = 0;
						for (Entity e : level.getEntities((Entity) null, box, entity -> {
							if (entity.entityTags().contains(GiftCelebrationManager.TEMP_NPC_TAG)) {
								return true;
							}
							if ((entity instanceof Villager || entity instanceof WanderingTrader)
								&& entity.isPermanentlyInvulnerable()
								&& entity.hasCustomName()) {
								String name = entity.getCustomName() != null ? entity.getCustomName().getString() : "";
								return name.startsWith("@")
									|| name.startsWith("[Gift]")
									|| name.startsWith("[Pinned]")
									|| name.startsWith("[Q&A]")
									|| name.startsWith("[Chest]")
									|| name.equals("Stream Gift Book");
							}
							return false;
						})) {
							e.discard();
							removed++;
						}
						final int totalRemoved = removed;
						ctx.getSource().sendSuccess(
							() -> Component.literal("[TikTok] Cleaned up " + totalRemoved + " leftover villager/trader entity(s).")
								.withStyle(ChatFormatting.YELLOW),
							false
						);
						return 1;
					})
				)
				// /tiktok apikey <key> (persisted in config.json!)
				.then(Commands.literal("apikey")
					.then(Commands.argument("key", StringArgumentType.greedyString())
						.executes(ctx -> {
							String key = StringArgumentType.getString(ctx, "key");
							tikTokService.setApiKey(key);
							ctx.getSource().sendSuccess(
								() -> Component.literal("[TikTok] EulerStream API key saved to config.json.").withStyle(ChatFormatting.GREEN),
								false
							);
							return 1;
						})
					)
				)
				// Vault & Coin Jar commands
				.then(Commands.literal("vault")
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
					.then(Commands.literal("addcoins")
						.then(Commands.argument("amount", LongArgumentType.longArg(1))
							.executes(ctx -> {
								long amount = LongArgumentType.getLong(ctx, "amount");
								GiftVaultManager vault = interactionHandler.getGiftVaultManager();
								vault.addCoinsOnly(ctx.getSource().getServer(), ctx.getSource().getPlayer(), amount);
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
					.then(Commands.literal("share")
						.then(Commands.argument("username", StringArgumentType.word())
							.executes(ctx -> {
								String username = StringArgumentType.getString(ctx, "username");
								interactionHandler.handleShare(ctx.getSource().getServer(), username, username, 1);
								return 1;
							})
						)
					)
					.then(Commands.literal("follow")
						.then(Commands.argument("username", StringArgumentType.word())
							.executes(ctx -> {
								String username = StringArgumentType.getString(ctx, "username");
								interactionHandler.handleFollow(ctx.getSource().getServer(), username, username);
								return 1;
							})
						)
					)
					// Test Follow Queue with multiple rapid followers: /tiktok trigger follow_burst <count>
					.then(Commands.literal("follow_burst")
						.then(Commands.argument("count", IntegerArgumentType.integer(2, 10))
							.executes(ctx -> {
								int count = IntegerArgumentType.getInteger(ctx, "count");
								for (int i = 1; i <= count; i++) {
									String user = "follower_" + i;
									interactionHandler.handleFollow(ctx.getSource().getServer(), user, user);
								}
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Trigger] Queued " + count + " rapid followers — watch them display cleanly one by one!")
										.withStyle(ChatFormatting.GREEN),
									false
								);
								return 1;
							})
						)
					)
					// Assign a role badge to a viewer offline: /tiktok trigger role <username> <host|mod|sub|none>
					.then(Commands.literal("role")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("role", StringArgumentType.word())
								.executes(ctx -> {
									String username = StringArgumentType.getString(ctx, "username");
									ViewerRole role = ViewerRole.fromString(StringArgumentType.getString(ctx, "role"));
									interactionHandler.getViewerTabManager().setViewerRole(ctx.getSource().getServer(), username, username, role);
									ctx.getSource().sendSuccess(
										() -> Component.literal("[Trigger] Set @" + username + " role to " + role.name() + ". Check TAB or chat!")
											.withStyle(ChatFormatting.AQUA),
										false
									);
									return 1;
								})
							)
						)
					)
					// Simulate .onLiveEnded auto-book delivery: /tiktok trigger live_ended
					.then(Commands.literal("live_ended")
						.executes(ctx -> {
							interactionHandler.giveSignedGiftBook(
								ctx.getSource().getServer(),
								ctx.getSource().getPlayer(),
								tikTokService.getTargetUsername(),
								true
							);
							return 1;
						})
					)
					.then(Commands.literal("pin")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("message", StringArgumentType.greedyString())
								.executes(ctx -> {
									String username = StringArgumentType.getString(ctx, "username");
									String message = StringArgumentType.getString(ctx, "message");
									interactionHandler.handleRoomPin(
										ctx.getSource().getServer(),
										ctx.getSource().getPlayer(),
										username,
										username,
										message,
										ViewerRole.NONE
									);
									return 1;
								})
							)
						)
					)
					.then(Commands.literal("question")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("question", StringArgumentType.greedyString())
								.executes(ctx -> {
									String username = StringArgumentType.getString(ctx, "username");
									String question = StringArgumentType.getString(ctx, "question");
									interactionHandler.handleQuestion(
										ctx.getSource().getServer(),
										ctx.getSource().getPlayer(),
										username,
										username,
										question,
										ViewerRole.NONE
									);
									return 1;
								})
							)
						)
					)
					.then(Commands.literal("chest")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("coins", IntegerArgumentType.integer(1, 1000000))
								.executes(ctx -> {
									String username = StringArgumentType.getString(ctx, "username");
									int coins = IntegerArgumentType.getInteger(ctx, "coins");
									interactionHandler.handleChest(
										ctx.getSource().getServer(),
										ctx.getSource().getPlayer(),
										username,
										username,
										coins,
										ViewerRole.NONE
									);
									return 1;
								})
							)
						)
					)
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
									tikTokService.syncStatusToAll(ctx.getSource().getServer());
									ctx.getSource().sendSuccess(
										() -> Component.literal("[Trigger] Live viewer count set to " + count + ". Check corner HUD & TAB!")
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
								interactionHandler.handleViewerJoin(server, "nina_live", "Nina", 420, ViewerRole.MOD);
								interactionHandler.handleViewerJoin(server, "budi_gg", "BudiGG", 260, ViewerRole.SUB);
								interactionHandler.handleViewerJoin(server, "sara_mc", "SaraMC", 150, ViewerRole.SUB);
								interactionHandler.handleViewerJoin(server, "kevin99", "Kevin99", 80, ViewerRole.NONE);
								interactionHandler.handleViewerJoin(server, "lurker01", "Lurker01", 15, ViewerRole.NONE);
								interactionHandler.handleLiveViewerCount(server, 42);
								tikTokService.syncStatusToAll(server);
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Trigger] Spawned 5 demo viewers (with [MOD]/[SUB] badges) in TAB + corner HUD!")
										.withStyle(ChatFormatting.GREEN),
									false
								);
								return 1;
							})
						)
						.then(Commands.literal("clear")
							.executes(ctx -> {
								interactionHandler.getViewerTabManager().clearViewers(ctx.getSource().getServer());
								tikTokService.syncStatusToAll(ctx.getSource().getServer());
								ctx.getSource().sendSuccess(
									() -> Component.literal("[Trigger] Cleared all TikTok viewers from TAB & viewers.json.").withStyle(ChatFormatting.YELLOW),
									false
								);
								return 1;
							})
						)
					)
					.then(Commands.literal("gift_combo")
						.then(Commands.argument("username", StringArgumentType.word())
							.then(Commands.argument("gift_name", StringArgumentType.word())
								.then(Commands.argument("count", IntegerArgumentType.integer(2, 64))
									.executes(ctx -> {
										String username = StringArgumentType.getString(ctx, "username");
										String giftName = StringArgumentType.getString(ctx, "gift_name");
										int count = IntegerArgumentType.getInteger(ctx, "count");
										boolean isRose = giftName.equalsIgnoreCase("rose");
										interactionHandler.startSimulatedGiftCombo(
											ctx.getSource().getPlayer(),
											username,
											isRose ? SAMPLE_ROSE_ID : giftName,
											giftName,
											count,
											10,
											isRose ? SAMPLE_ROSE_URL : null
										);
										return 1;
									})
									.then(Commands.argument("coins", IntegerArgumentType.integer(1, 100000))
										.executes(ctx -> {
											String username = StringArgumentType.getString(ctx, "username");
											String giftName = StringArgumentType.getString(ctx, "gift_name");
											int count = IntegerArgumentType.getInteger(ctx, "count");
											int coins = IntegerArgumentType.getInteger(ctx, "coins");
											boolean isRose = giftName.equalsIgnoreCase("rose");
											interactionHandler.startSimulatedGiftCombo(
												ctx.getSource().getPlayer(),
												username,
												isRose ? SAMPLE_ROSE_ID : giftName,
												giftName,
												count,
												coins,
												isRose ? SAMPLE_ROSE_URL : null
											);
											return 1;
										})
									)
								)
							)
						)
					)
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
					.then(Commands.literal("vault_demo")
						.executes(ctx -> {
							MinecraftServer server = ctx.getSource().getServer();
							ServerPlayer player = ctx.getSource().getPlayer();
							GiftVaultManager vault = interactionHandler.getGiftVaultManager();
							vault.setCoinGoal(server, 1000L);
							vault.clear(server);

							String[] users = {
								"alice", "bob", "sara", "kevin", "nina", "budi",
								"hana", "rafi", "dina", "omar", "luna", "zaki",
								"maya", "fajar", "tara", "rio", "ayu", "leo",
								"vina", "yusuf", "clara", "galih", "putri", "arif"
							};
							for (int i = 0; i < users.length; i++) {
								vault.recordCollectedGift(
									server,
									player,
									SAMPLE_ROSE_ID,
									"Rose",
									users[i],
									SAMPLE_ROSE_URL,
									(i % 5) + 1,
									10
								);
							}
							ctx.getSource().sendSuccess(
								() -> Component.literal("[Trigger] Populated 24 viewer gift stacks into the Gift Vault! Press E and scroll the 4x4 panel.")
									.withStyle(ChatFormatting.GREEN),
								false
							);
							return 1;
						})
					)
					.then(Commands.literal("jar_full")
						.executes(ctx -> {
							MinecraftServer server = ctx.getSource().getServer();
							ServerPlayer player = ctx.getSource().getPlayer();
							List<GiftVaultEntry> demoEntries = List.of(
								new GiftVaultEntry(GiftVaultEntry.makeKey("alice", SAMPLE_ROSE_ID), SAMPLE_ROSE_ID, "Rose", "alice", SAMPLE_ROSE_URL, 10, 5, 50),
								new GiftVaultEntry(GiftVaultEntry.makeKey("alice", "galaxy"), "galaxy", "Galaxy", "alice", "", 100, 2, 200),
								new GiftVaultEntry(GiftVaultEntry.makeKey("bob", "finger_heart"), "finger_heart", "Finger Heart", "bob", "", 50, 4, 200),
								new GiftVaultEntry(GiftVaultEntry.makeKey("sara", SAMPLE_ROSE_ID), SAMPLE_ROSE_ID, "Rose", "sara", SAMPLE_ROSE_URL, 10, 3, 30)
							);
							interactionHandler.getGiftVaultManager().triggerJarFullReset(server, player, demoEntries, 1000L);
							return 1;
						})
					)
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
