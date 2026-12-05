package com.tiktoksimpleinteraction.gift;

import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;

/**
 * Orchestrates the Jar-Full Celebration Moment:
 * 1. Spawns Villagers ONE BY ONE for each viewer who gifted in the cycle.
 *    - Displays "@username" above the villager's head.
 *    - Shows action-bar dialogue above the hotbar:
 *        "@username: Hey, I've given you Rose 1x, Galaxy 2x!"
 *    - Actively follows the player while their moment is still playing.
 * 2. After the last viewer villager finishes, spawns a final Wandering Trader
 *    holding the auto-signed Stream Gift Book (titled with the stream date),
 *    drops the book to the player, jumps high up, and despawns.
 */
public final class GiftCelebrationManager {
	public static final String TEMP_NPC_TAG = "tiktok_temp_npc";

	private static final int VILLAGER_MOMENT_TICKS = 90;       // 4.5s per gifter villager
	private static final int BETWEEN_VILLAGERS_TICKS = 12;     // 0.6s pause before next villager
	private static final int BOOK_HOLD_TICKS = 40;             // 2.0s holding book while following
	private static final int BOOK_JUMP_TICKS = 54;             // leap up after dropping book
	private static final int BOOK_DESPAWN_TICKS = 74;          // poof at apex
	private static final double FOLLOW_DISTANCE = 2.6;
	private static final double TELEPORT_CATCHUP_DISTANCE = 14.0;
	private static final double JUMP_VELOCITY_Y = 1.35;

	private final Queue<PendingCelebration> pendingQueue = new ArrayDeque<>();
	private @Nullable ActiveCelebration activeCelebration = null;

	public void startCelebration(
		MinecraftServer server,
		@Nullable ServerPlayer preferredPlayer,
		List<GiftVaultEntry> snapshotEntries,
		long totalCoins,
		@Nullable String streamerName
	) {
		if (server == null) {
			return;
		}
		UUID preferredId = preferredPlayer != null ? preferredPlayer.getUUID() : null;
		PendingCelebration pending = new PendingCelebration(
			preferredId,
			List.copyOf(snapshotEntries),
			totalCoins,
			streamerName
		);

		if (activeCelebration == null) {
			beginNext(server, pending);
		} else {
			pendingQueue.add(pending);
		}
	}

	public boolean isRunning() {
		return activeCelebration != null;
	}

	public boolean isTrackedEntity(UUID entityId) {
		return activeCelebration != null && activeCelebration.isTrackedEntity(entityId);
	}

	public void tick(MinecraftServer server) {
		if (activeCelebration == null) {
			if (!pendingQueue.isEmpty()) {
				beginNext(server, pendingQueue.poll());
			}
			return;
		}

		boolean finished = activeCelebration.tick(server);
		if (finished) {
			activeCelebration.cleanup();
			activeCelebration = null;
			if (!pendingQueue.isEmpty()) {
				beginNext(server, pendingQueue.poll());
			}
		}
	}

	public void clear() {
		if (activeCelebration != null) {
			activeCelebration.cleanup();
			activeCelebration = null;
		}
		pendingQueue.clear();
	}

	private void beginNext(MinecraftServer server, PendingCelebration pending) {
		ServerPlayer target = resolveTargetPlayer(server, pending.preferredPlayerId());
		if (target == null) {
			return;
		}

		List<GifterSummary> gifters = groupByGifter(pending.entries());

		// Grand Jar-Full announcement + fanfare
		target.level().playSound(
			null,
			target.getX(), target.getY(), target.getZ(),
			SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
			SoundSource.PLAYERS,
			0.9F,
			1.0F
		);
		target.level().sendParticles(
			ParticleTypes.TOTEM_OF_UNDYING,
			target.getX(), target.getY() + 1.2, target.getZ(),
			32, 0.8, 0.8, 0.8, 0.15
		);

		Component announce = Component.empty()
			.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal("Coin Jar FULL (" + pending.totalCoins() + " coins)! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal("Jar reset! Starting Thank-You Parade (" + gifters.size() + " gifter" + (gifters.size() == 1 ? "" : "s") + ")...")
				.withStyle(ChatFormatting.GREEN));
		server.getPlayerList().broadcastSystemMessage(announce, false);

		activeCelebration = new ActiveCelebration(
			target.getUUID(),
			gifters,
			pending.entries(),
			pending.totalCoins(),
			pending.streamerName()
		);
	}

	private static List<GifterSummary> groupByGifter(List<GiftVaultEntry> entries) {
		Map<String, List<GiftVaultEntry>> byHandle = new LinkedHashMap<>();
		for (GiftVaultEntry entry : entries) {
			byHandle.computeIfAbsent(entry.getSenderHandle(), k -> new ArrayList<>()).add(entry);
		}

		List<GifterSummary> summaries = new ArrayList<>(byHandle.size());
		for (Map.Entry<String, List<GiftVaultEntry>> e : byHandle.entrySet()) {
			long sumCoins = 0L;
			for (GiftVaultEntry item : e.getValue()) {
				sumCoins += item.getTotalCoins();
			}
			summaries.add(new GifterSummary(e.getKey(), List.copyOf(e.getValue()), sumCoins));
		}

		summaries.sort(Comparator.comparingLong(GifterSummary::totalCoins).reversed());
		return summaries;
	}

	private static @Nullable ServerPlayer resolveTargetPlayer(MinecraftServer server, @Nullable UUID preferredId) {
		if (preferredId != null) {
			ServerPlayer p = server.getPlayerList().getPlayer(preferredId);
			if (p != null) {
				return p;
			}
		}
		List<ServerPlayer> all = server.getPlayerList().getPlayers();
		return all.isEmpty() ? null : all.getFirst();
	}

	private static Vec3 findSafeSpawnPosAround(ServerLevel level, ServerPlayer player) {
		Vec3 playerPos = player.position();
		Vec3 lookHorizontal = player.getLookAngle();
		lookHorizontal = new Vec3(lookHorizontal.x, 0.0, lookHorizontal.z);
		if (lookHorizontal.lengthSqr() < 1.0E-4) {
			lookHorizontal = new Vec3(0.0, 0.0, 1.0);
		} else {
			lookHorizontal = lookHorizontal.normalize();
		}

		double[] angleOffsetsDeg = {0, 35, -35, 75, -75, 120, -120, 180};
		double[] distances = {3.0, 2.2, 4.0};

		for (double distance : distances) {
			for (double deg : angleOffsetsDeg) {
				double rad = Math.toRadians(deg);
				double cos = Math.cos(rad);
				double sin = Math.sin(rad);
				double dirX = lookHorizontal.x * cos - lookHorizontal.z * sin;
				double dirZ = lookHorizontal.x * sin + lookHorizontal.z * cos;

				double candX = playerPos.x + dirX * distance;
				double candZ = playerPos.z + dirZ * distance;

				for (int dy : new int[]{0, 1, -1, 2}) {
					BlockPos feetPos = BlockPos.containing(candX, playerPos.y + dy, candZ);
					BlockPos headPos = feetPos.above();
					if (level.getBlockState(feetPos).getCollisionShape(level, feetPos).isEmpty()
						&& level.getBlockState(headPos).getCollisionShape(level, headPos).isEmpty()) {
						return new Vec3(feetPos.getX() + 0.5, feetPos.getY(), feetPos.getZ() + 0.5);
					}
				}
			}
		}
		return playerPos;
	}

	private static void followPlayer(Mob mob, ServerPlayer target) {
		double distSq = mob.distanceToSqr(target);
		if (distSq > TELEPORT_CATCHUP_DISTANCE * TELEPORT_CATCHUP_DISTANCE) {
			Vec3 catchup = findSafeSpawnPosAround(target.level(), target);
			mob.setPos(catchup.x, catchup.y, catchup.z);
			mob.getNavigation().stop();
			target.level().sendParticles(
				ParticleTypes.POOF,
				catchup.x, catchup.y + 0.8, catchup.z,
				8, 0.3, 0.4, 0.3, 0.03
			);
		} else if (distSq > FOLLOW_DISTANCE * FOLLOW_DISTANCE) {
			mob.getNavigation().moveTo(target, 1.08);
		} else {
			mob.getNavigation().stop();
		}
		mob.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
	}

	private record PendingCelebration(
		@Nullable UUID preferredPlayerId,
		List<GiftVaultEntry> entries,
		long totalCoins,
		@Nullable String streamerName
	) {
	}

	private record GifterSummary(
		String senderHandle,
		List<GiftVaultEntry> gifts,
		long totalCoins
	) {
		private Component buildActionBarSpeech() {
			StringBuilder giftList = new StringBuilder();
			int shown = Math.min(gifts.size(), 3);
			for (int i = 0; i < shown; i++) {
				GiftVaultEntry g = gifts.get(i);
				if (i > 0) {
					giftList.append(", ");
				}
				giftList.append(g.getGiftName()).append(" ").append(g.getAmount()).append("x");
			}
			if (gifts.size() > shown) {
				int remaining = gifts.size() - shown;
				giftList.append(" and ").append(remaining).append(" more");
			}

			return Component.empty()
				.append(Component.literal("@" + senderHandle + ": ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
				.append(Component.literal("\"Hey, I've given you ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal(giftList.toString()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
				.append(Component.literal("!\"").withStyle(ChatFormatting.WHITE));
		}
	}

	private enum Phase {
		VILLAGER_PARADE,
		PAUSE_BETWEEN,
		FINAL_BOOK_TRADER
	}

	private static final class ActiveCelebration {
		private final UUID targetPlayerId;
		private final List<GifterSummary> gifters;
		private final List<GiftVaultEntry> allEntries;
		private final long totalCoins;
		private final @Nullable String streamerName;

		private Phase phase;
		private int currentGifterIndex = 0;
		private int phaseTicks = 0;

		private @Nullable Villager activeVillager = null;
		private @Nullable WanderingTrader finalTrader = null;
		private @Nullable UUID trackedEntityId = null;
		private @Nullable ItemStack signedBook = null;
		private boolean bookDropped = false;
		private boolean traderJumped = false;

		private boolean isTrackedEntity(UUID entityId) {
			if (entityId == null) {
				return false;
			}
			if (entityId.equals(trackedEntityId)) {
				return true;
			}
			if (activeVillager != null && entityId.equals(activeVillager.getUUID())) {
				return true;
			}
			return finalTrader != null && entityId.equals(finalTrader.getUUID());
		}

		private ActiveCelebration(
			UUID targetPlayerId,
			List<GifterSummary> gifters,
			List<GiftVaultEntry> allEntries,
			long totalCoins,
			@Nullable String streamerName
		) {
			this.targetPlayerId = targetPlayerId;
			this.gifters = gifters;
			this.allEntries = allEntries;
			this.totalCoins = totalCoins;
			this.streamerName = streamerName;
			this.phase = gifters.isEmpty() ? Phase.FINAL_BOOK_TRADER : Phase.VILLAGER_PARADE;
		}

		private boolean tick(MinecraftServer server) {
			ServerPlayer target = resolveTargetPlayer(server, targetPlayerId);
			if (target == null) {
				// No online players; abort cleanly
				return true;
			}

			// If the player died, immediately despawn any active villager/trader so it
			// never lingers at the death spot, and pause until the player respawns.
			if (!target.isAlive() || target.isDeadOrDying() || target.isRemoved()) {
				cleanup();
				return false;
			}

			return switch (phase) {
				case VILLAGER_PARADE -> tickVillagerParade(target);
				case PAUSE_BETWEEN -> tickPauseBetween();
				case FINAL_BOOK_TRADER -> tickFinalBookTrader(server, target);
			};
		}

		private boolean tickVillagerParade(ServerPlayer target) {
			if (currentGifterIndex >= gifters.size()) {
				phase = Phase.FINAL_BOOK_TRADER;
				phaseTicks = 0;
				return false;
			}

			GifterSummary gifter = gifters.get(currentGifterIndex);
			ServerLevel level = target.level();

			// Spawn (or re-spawn if player died/respawned or changed dimension) this gifter's villager
			if (activeVillager == null || !activeVillager.isAlive() || activeVillager.isRemoved() || activeVillager.level() != level) {
				if (activeVillager != null && !activeVillager.isRemoved()) {
					activeVillager.discard();
				}
				activeVillager = spawnGifterVillager(level, target, gifter);
				if (activeVillager == null) {
					currentGifterIndex++;
					return false;
				}
			}

			// Follow the player while the moment is still playing
			followPlayer(activeVillager, target);

			// Keep action bar text continuously visible above the hotbar
			if (phaseTicks % 10 == 0) {
				target.sendSystemMessage(gifter.buildActionBarSpeech(), true);
			}
			if (phaseTicks % 20 == 0) {
				level.sendParticles(
					ParticleTypes.HEART,
					activeVillager.getX(), activeVillager.getY() + 2.1, activeVillager.getZ(),
					2, 0.25, 0.15, 0.25, 0.02
				);
			}

			phaseTicks++;
			if (phaseTicks >= VILLAGER_MOMENT_TICKS) {
				// Finish this villager's turn cleanly
				level.playSound(
					null,
					activeVillager.getX(), activeVillager.getY(), activeVillager.getZ(),
					SoundEvents.VILLAGER_YES,
					SoundSource.NEUTRAL,
					1.0F,
					1.05F
				);
				level.sendParticles(
					ParticleTypes.HAPPY_VILLAGER,
					activeVillager.getX(), activeVillager.getY() + 1.0, activeVillager.getZ(),
					14, 0.4, 0.6, 0.4, 0.05
				);
				level.sendParticles(
					ParticleTypes.POOF,
					activeVillager.getX(), activeVillager.getY() + 1.0, activeVillager.getZ(),
					12, 0.35, 0.5, 0.35, 0.05
				);
				activeVillager.discard();
				activeVillager = null;

				currentGifterIndex++;
				phase = Phase.PAUSE_BETWEEN;
				phaseTicks = 0;
			}
			return false;
		}

		private boolean tickPauseBetween() {
			phaseTicks++;
			if (phaseTicks >= BETWEEN_VILLAGERS_TICKS) {
				phaseTicks = 0;
				phase = (currentGifterIndex < gifters.size()) ? Phase.VILLAGER_PARADE : Phase.FINAL_BOOK_TRADER;
			}
			return false;
		}

		private boolean tickFinalBookTrader(MinecraftServer server, ServerPlayer target) {
			if (bookDropped && finalTrader == null) {
				return true;
			}
			ServerLevel level = target.level();

			if (signedBook == null) {
				signedBook = StreamGiftBookBuilder.createSignedStreamBook(allEntries, totalCoins, streamerName);
			}

			// Spawn final Wandering Trader holding the signed Stream Gift Book
			if (finalTrader == null) {
				finalTrader = spawnBookTrader(level, target, signedBook);
				if (finalTrader == null) {
					// Fallback: drop book directly if spawn failed
					dropSignedBook(server, level, target, target.position().add(0, 1.0, 0), signedBook);
					return true;
				}
			}

			if (!finalTrader.isAlive() || finalTrader.isRemoved()) {
				if (!bookDropped) {
					dropSignedBook(server, level, target, target.position().add(0, 1.0, 0), signedBook);
				}
				return true;
			}

			phaseTicks++;

			// Phase 2a: Follow player while holding the signed book
			if (!bookDropped) {
				if (finalTrader.level() != level) {
					finalTrader.discard();
					finalTrader = spawnBookTrader(level, target, signedBook);
					if (finalTrader == null) {
						dropSignedBook(server, level, target, target.position().add(0, 1.0, 0), signedBook);
						return true;
					}
				}
				finalTrader.stopUsingItem();
				if (!ItemStack.isSameItem(finalTrader.getMainHandItem(), signedBook)) {
					finalTrader.setItemInHand(InteractionHand.MAIN_HAND, signedBook.copy());
				}
				followPlayer(finalTrader, target);

				if (phaseTicks % 10 == 1) {
					target.sendSystemMessage(
						Component.empty()
							.append(Component.literal("Wandering Trader: ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
							.append(Component.literal("\"Here is your signed Stream Gift Book!\"").withStyle(ChatFormatting.YELLOW)),
						true
					);
				}

				if (phaseTicks >= BOOK_HOLD_TICKS) {
					finalTrader.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					dropSignedBook(server, level, target, finalTrader.position().add(0, 1.15, 0), signedBook);
					bookDropped = true;
				}
				return false;
			}

			// Phase 2b: Brief beat after dropping the book, then jump high up
			if (!traderJumped) {
				finalTrader.getNavigation().stop();
				if (finalTrader.level() == level) {
					finalTrader.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
				}
				if (phaseTicks >= BOOK_JUMP_TICKS) {
					finalTrader.setDeltaMovement(0.0, JUMP_VELOCITY_Y, 0.0);
					finalTrader.needsSync = true;
					level.playSound(
						null,
						finalTrader.getX(), finalTrader.getY(), finalTrader.getZ(),
						SoundEvents.FIREWORK_ROCKET_LAUNCH,
						SoundSource.NEUTRAL,
						1.0F,
						1.15F
					);
					level.sendParticles(
						ParticleTypes.POOF,
						finalTrader.getX(), finalTrader.getY(), finalTrader.getZ(),
						14, 0.35, 0.15, 0.35, 0.08
					);
					traderJumped = true;
				}
				return false;
			}

			// Phase 2c: Soar upward with sparkles, then despawn at apex
			level.sendParticles(
				ParticleTypes.CLOUD,
				finalTrader.getX(), finalTrader.getY(), finalTrader.getZ(),
				4, 0.2, 0.1, 0.2, 0.02
			);
			level.sendParticles(
				ParticleTypes.END_ROD,
				finalTrader.getX(), finalTrader.getY() + 0.5, finalTrader.getZ(),
				2, 0.25, 0.25, 0.25, 0.01
			);

			if (phaseTicks >= BOOK_DESPAWN_TICKS) {
				double x = finalTrader.getX();
				double y = finalTrader.getY() + 1.0;
				double z = finalTrader.getZ();
				level.playSound(
					null, x, y, z,
					SoundEvents.WANDERING_TRADER_DISAPPEARED,
					SoundSource.NEUTRAL,
					1.0F,
					1.0F
				);
				level.sendParticles(ParticleTypes.POOF, x, y, z, 24, 0.5, 0.7, 0.5, 0.08);
				level.sendParticles(ParticleTypes.END_ROD, x, y, z, 18, 0.45, 0.6, 0.45, 0.06);
				finalTrader.discard();
				finalTrader = null;
				return true;
			}

			return false;
		}

		private @Nullable Villager spawnGifterVillager(ServerLevel level, ServerPlayer target, GifterSummary gifter) {
			Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (villager == null) {
				return null;
			}
			Vec3 spawnPos = findSafeSpawnPosAround(level, target);
			villager.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
			villager.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
			villager.setPermanentlyInvulnerable(true);
			villager.addTag(TEMP_NPC_TAG);
			villager.setCustomName(Component.literal("@" + gifter.senderHandle()).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
			villager.setCustomNameVisible(true);

			this.trackedEntityId = villager.getUUID();
			if (!level.addFreshEntity(villager)) {
				this.trackedEntityId = null;
				return null;
			}

			level.playSound(
				null,
				spawnPos.x, spawnPos.y, spawnPos.z,
				SoundEvents.VILLAGER_CELEBRATE,
				SoundSource.NEUTRAL,
				1.0F,
				1.05F
			);
			level.sendParticles(
				ParticleTypes.HAPPY_VILLAGER,
				spawnPos.x, spawnPos.y + 1.0, spawnPos.z,
				18, 0.5, 0.7, 0.5, 0.06
			);
			return villager;
		}

		private @Nullable WanderingTrader spawnBookTrader(ServerLevel level, ServerPlayer target, ItemStack bookStack) {
			WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.EVENT);
			if (trader == null) {
				return null;
			}
			Vec3 spawnPos = findSafeSpawnPosAround(level, target);
			trader.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
			trader.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
			trader.setPermanentlyInvulnerable(true);
			trader.addTag(TEMP_NPC_TAG);
			trader.setDespawnDelay(300);
			trader.setItemInHand(InteractionHand.MAIN_HAND, bookStack.copy());
			trader.setCustomName(Component.literal("Stream Gift Book").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
			trader.setCustomNameVisible(true);

			this.trackedEntityId = trader.getUUID();
			if (!level.addFreshEntity(trader)) {
				this.trackedEntityId = null;
				return null;
			}

			level.playSound(
				null,
				spawnPos.x, spawnPos.y, spawnPos.z,
				SoundEvents.WANDERING_TRADER_REAPPEARED,
				SoundSource.NEUTRAL,
				1.0F,
				1.0F
			);
			level.sendParticles(
				ParticleTypes.HAPPY_VILLAGER,
				spawnPos.x, spawnPos.y + 1.0, spawnPos.z,
				18, 0.5, 0.7, 0.5, 0.06
			);
			return trader;
		}

		private static void dropSignedBook(
			MinecraftServer server,
			ServerLevel level,
			ServerPlayer target,
			Vec3 origin,
			ItemStack bookStack
		) {
			double vx = 0.0;
			double vy = 0.22;
			double vz = 0.0;
			Vec3 toPlayer = target.position().subtract(origin);
			Vec3 horizontal = new Vec3(toPlayer.x, 0.0, toPlayer.z);
			if (horizontal.lengthSqr() > 1.0E-4) {
				Vec3 dir = horizontal.normalize();
				vx = dir.x * 0.24;
				vz = dir.z * 0.24;
			}

			ItemEntity bookEntity = new ItemEntity(level, origin.x, origin.y, origin.z, bookStack.copy(), vx, vy, vz);
			bookEntity.setPickUpDelay(10);
			bookEntity.setGlowingTag(true);
			bookEntity.setCustomName(Component.literal("Stream Gift Book").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
			bookEntity.setCustomNameVisible(true);
			level.addFreshEntity(bookEntity);

			level.playSound(
				null,
				origin.x, origin.y, origin.z,
				SoundEvents.WANDERING_TRADER_YES,
				SoundSource.NEUTRAL,
				1.0F,
				1.1F
			);
			level.playSound(
				null,
				origin.x, origin.y, origin.z,
				SoundEvents.FIREWORK_ROCKET_TWINKLE,
				SoundSource.NEUTRAL,
				0.8F,
				1.2F
			);
			level.sendParticles(
				ParticleTypes.HAPPY_VILLAGER,
				origin.x, origin.y, origin.z,
				16, 0.4, 0.4, 0.4, 0.06
			);

			server.getPlayerList().broadcastSystemMessage(
				Component.empty()
					.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
					.append(Component.literal("Wandering Trader delivered your auto-signed ").withStyle(ChatFormatting.WHITE))
					.append(Component.literal("Stream Gift Book").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
					.append(Component.literal("!").withStyle(ChatFormatting.WHITE)),
				false
			);
		}

		private void cleanup() {
			if (activeVillager != null) {
				if (!activeVillager.isRemoved()) {
					activeVillager.discard();
				}
				activeVillager = null;
			}
			if (finalTrader != null) {
				if (!finalTrader.isRemoved()) {
					finalTrader.discard();
				}
				finalTrader = null;
			}
			trackedEntityId = null;
		}
	}
}
