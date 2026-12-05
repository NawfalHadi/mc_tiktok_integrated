package com.tiktoksimpleinteraction.gift;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Handles TikTok .onChest (Treasure Chest / Coin Envelope) events:
 * 1. Wandering Trader descends from above right in front of the player with a glowing yellow aura.
 * 2. Places a temporary Chest block in front of the player (only in air so builds are never broken).
 * 3. Emits a shimmering yellow/gold aura while announcing who gifted the chest and how many coins are inside.
 * 4. Picks the chest back up (removes the temp chest block), flies high into the sky, and despawns with the chest.
 */
public final class ChestEventManager {
	private static final DustParticleOptions GOLD_AURA = new DustParticleOptions(0xFFD700, 1.5F);
	private static final DustParticleOptions BRIGHT_YELLOW_AURA = new DustParticleOptions(0xFFF066, 1.2F);

	private static final double ENTRANCE_HEIGHT = 7.5;
	private static final int MAX_DESCENT_TICKS = 36;
	private static final int ANNOUNCE_TICKS = 90;      // 4.5s glowing chest announcement
	private static final int FLY_UP_TICKS = 22;        // 1.1s flying up with the chest, then despawn
	private static final double FLY_UP_VELOCITY_Y = 1.35;

	private final List<ActiveChestEvent> activeEvents = new ArrayList<>();
	private final Set<UUID> trackedEntityIds = new HashSet<>();

	public boolean isTrackedEntity(UUID entityId) {
		return entityId != null && trackedEntityIds.contains(entityId);
	}

	public void triggerChestEvent(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String senderHandle,
		int coinAmount
	) {
		if (server == null) {
			return;
		}
		String handle = (senderHandle == null || senderHandle.isBlank()) ? "viewer" : senderHandle.trim();
		if (handle.startsWith("@")) {
			handle = handle.substring(1);
		}
		int coins = Math.max(1, coinAmount);

		Component chatBanner = Component.empty()
			.append(Component.literal("[TT Chest] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal("@" + handle).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
			.append(Component.literal(" dropped a Treasure Chest with ").withStyle(ChatFormatting.YELLOW))
			.append(Component.literal(coins + " coins").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal("! Claim it on TikTok!").withStyle(ChatFormatting.YELLOW));
		server.getPlayerList().broadcastSystemMessage(chatBanner, false);

		List<ServerPlayer> targets = explicitTarget != null
			? List.of(explicitTarget)
			: server.getPlayerList().getPlayers();

		for (ServerPlayer player : targets) {
			if (player == null || !player.isAlive() || player.isDeadOrDying()) {
				continue;
			}
			spawnChestTrader(player, handle, coins);
		}
	}

	private void spawnChestTrader(ServerPlayer player, String handle, int coins) {
		ServerLevel level = player.level();
		WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.EVENT);
		if (trader == null) {
			return;
		}

		LandingSpot spot = findLandingSpotInFront(level, player);
		double startY = spot.traderLandPos.y + ENTRANCE_HEIGHT;

		trader.setPos(spot.traderLandPos.x, startY, spot.traderLandPos.z);
		trader.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
		trader.setPermanentlyInvulnerable(true);
		trader.setGlowingTag(true);
		trader.setNoGravity(true);
		trader.addTag(GiftCelebrationManager.TEMP_NPC_TAG);
		trader.setDespawnDelay(300);
		trader.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));

		Component nametag = Component.empty()
			.append(Component.literal("[Chest] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal("@" + handle).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(" (" + coins + " coins)").withStyle(ChatFormatting.YELLOW));
		trader.setCustomName(nametag);
		trader.setCustomNameVisible(true);

		trackedEntityIds.add(trader.getUUID());
		if (!level.addFreshEntity(trader)) {
			trackedEntityIds.remove(trader.getUUID());
			return;
		}

		level.playSound(
			null,
			spot.traderLandPos.x, startY, spot.traderLandPos.z,
			SoundEvents.WANDERING_TRADER_REAPPEARED,
			SoundSource.NEUTRAL,
			1.0F,
			1.15F
		);
		level.sendParticles(GOLD_AURA, spot.traderLandPos.x, startY + 1.0, spot.traderLandPos.z, 22, 0.6, 0.7, 0.6, 0.02);

		activeEvents.add(new ActiveChestEvent(
			level,
			trader,
			player.getUUID(),
			spot.traderLandPos,
			spot.chestBlockPos,
			spot.chestFacing,
			handle,
			coins
		));
	}

	public void tick(MinecraftServer server) {
		if (activeEvents.isEmpty()) {
			return;
		}
		Iterator<ActiveChestEvent> it = activeEvents.iterator();
		while (it.hasNext()) {
			ActiveChestEvent event = it.next();
			if (event.tick(server)) {
				event.cleanup();
				trackedEntityIds.remove(event.trader.getUUID());
				it.remove();
			}
		}
	}

	public void clear() {
		for (ActiveChestEvent event : activeEvents) {
			event.cleanup();
		}
		activeEvents.clear();
		trackedEntityIds.clear();
	}

	private record LandingSpot(Vec3 traderLandPos, @Nullable BlockPos chestBlockPos, Direction chestFacing) {
	}

	private static LandingSpot findLandingSpotInFront(ServerLevel level, ServerPlayer player) {
		Vec3 playerPos = player.position();
		Vec3 look = player.getLookAngle();
		Vec3 lookHoriz = new Vec3(look.x, 0.0, look.z);
		if (lookHoriz.lengthSqr() < 1.0E-4) {
			lookHoriz = new Vec3(0.0, 0.0, 1.0);
		} else {
			lookHoriz = lookHoriz.normalize();
		}

		// Chest sits ~2.2 blocks in front of player; Trader lands right behind it (~3.5 blocks)
		Direction facingPlayer = Direction.getApproximateNearest(-lookHoriz.x, 0.0, -lookHoriz.z);
		if (facingPlayer.getAxis().isVertical()) {
			facingPlayer = Direction.NORTH;
		}

		BlockPos chestPos = findAirBlock(level, playerPos.x + lookHoriz.x * 2.2, playerPos.y, playerPos.z + lookHoriz.z * 2.2);
		BlockPos traderFeet = findTwoHighAirBlock(level, playerPos.x + lookHoriz.x * 3.5, playerPos.y, playerPos.z + lookHoriz.z * 3.5);
		if (traderFeet == null) {
			traderFeet = findTwoHighAirBlock(level, playerPos.x + lookHoriz.x * 2.2, playerPos.y, playerPos.z + lookHoriz.z * 2.2);
		}
		Vec3 traderPos = traderFeet != null
			? new Vec3(traderFeet.getX() + 0.5, traderFeet.getY(), traderFeet.getZ() + 0.5)
			: playerPos;

		// Ensure chest block doesn't overlap the trader's feet
		if (chestPos != null && traderFeet != null && chestPos.equals(traderFeet)) {
			BlockPos shifted = chestPos.relative(facingPlayer);
			chestPos = level.getBlockState(shifted).isAir() ? shifted : null;
		}

		return new LandingSpot(traderPos, chestPos, facingPlayer);
	}

	private static @Nullable BlockPos findAirBlock(ServerLevel level, double x, double baseY, double z) {
		for (int dy : new int[]{0, 1, -1, 2}) {
			BlockPos pos = BlockPos.containing(x, baseY + dy, z);
			if (level.getBlockState(pos).isAir()) {
				return pos;
			}
		}
		return null;
	}

	private static @Nullable BlockPos findTwoHighAirBlock(ServerLevel level, double x, double baseY, double z) {
		for (int dy : new int[]{0, 1, -1, 2}) {
			BlockPos pos = BlockPos.containing(x, baseY + dy, z);
			if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
				&& level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) {
				return pos;
			}
		}
		return null;
	}

	private enum Phase {
		DESCENDING,
		ANNOUNCING,
		FLYING_UP
	}

	private static final class ActiveChestEvent {
		private final ServerLevel level;
		private final WanderingTrader trader;
		private final UUID targetPlayerId;
		private final Vec3 landPos;
		private final @Nullable BlockPos plannedChestPos;
		private final Direction chestFacing;
		private final String senderHandle;
		private final int coins;

		private Phase phase = Phase.DESCENDING;
		private int phaseTicks = 0;
		private @Nullable BlockPos placedChestPos = null;

		private ActiveChestEvent(
			ServerLevel level,
			WanderingTrader trader,
			UUID targetPlayerId,
			Vec3 landPos,
			@Nullable BlockPos plannedChestPos,
			Direction chestFacing,
			String senderHandle,
			int coins
		) {
			this.level = level;
			this.trader = trader;
			this.targetPlayerId = targetPlayerId;
			this.landPos = landPos;
			this.plannedChestPos = plannedChestPos;
			this.chestFacing = chestFacing;
			this.senderHandle = senderHandle;
			this.coins = coins;
		}

		private boolean tick(MinecraftServer server) {
			if (!trader.isAlive() || trader.isRemoved()) {
				return true;
			}

			ServerPlayer target = server.getPlayerList().getPlayer(targetPlayerId);
			if (target == null || !target.isAlive() || target.isDeadOrDying() || target.isRemoved()) {
				return true;
			}

			phaseTicks++;

			return switch (phase) {
				case DESCENDING -> tickDescending(target);
				case ANNOUNCING -> tickAnnouncing(target);
				case FLYING_UP -> tickFlyingUp();
			};
		}

		private boolean tickDescending(ServerPlayer target) {
			trader.stopUsingItem();
			trader.getNavigation().stop();
			if (target.level() == level) {
				trader.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
			}

			double currentY = trader.getY();
			double nextY = Math.max(landPos.y, currentY - 0.30);
			trader.setPos(landPos.x, nextY, landPos.z);
			trader.setDeltaMovement(Vec3.ZERO);
			trader.needsSync = true;

			// Yellow aura trail while descending from above
			spawnYellowAuraRing(trader.getX(), trader.getY() + 0.9, trader.getZ(), 0.75, phaseTicks);

			if (nextY <= landPos.y + 0.05 || phaseTicks >= MAX_DESCENT_TICKS) {
				trader.setPos(landPos.x, landPos.y, landPos.z);
				trader.setNoGravity(false);
				placeTemporaryChest();
				phase = Phase.ANNOUNCING;
				phaseTicks = 0;

				level.playSound(
					null,
					landPos.x, landPos.y, landPos.z,
					SoundEvents.CHEST_OPEN,
					SoundSource.BLOCKS,
					1.0F,
					1.05F
				);
				level.playSound(
					null,
					landPos.x, landPos.y, landPos.z,
					SoundEvents.WANDERING_TRADER_YES,
					SoundSource.NEUTRAL,
					1.0F,
					1.1F
				);
			}
			return false;
		}

		private boolean tickAnnouncing(ServerPlayer target) {
			trader.stopUsingItem();
			trader.getNavigation().stop();
			trader.setDeltaMovement(0.0, trader.getDeltaMovement().y, 0.0);
			if (target.level() == level) {
				trader.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
			}

			// Yellow aura pulsing around both the placed chest and the Wandering Trader
			spawnYellowAuraRing(trader.getX(), trader.getY() + 1.0, trader.getZ(), 0.85, phaseTicks);
			if (placedChestPos != null) {
				spawnYellowAuraRing(
					placedChestPos.getX() + 0.5,
					placedChestPos.getY() + 0.65,
					placedChestPos.getZ() + 0.5,
					0.9,
					-phaseTicks
				);
				if (phaseTicks % 4 == 0) {
					level.sendParticles(
						ParticleTypes.END_ROD,
						placedChestPos.getX() + 0.5,
						placedChestPos.getY() + 0.9,
						placedChestPos.getZ() + 0.5,
						2, 0.25, 0.2, 0.25, 0.02
					);
				}
			}

			// Keep action-bar reminder visible above hotbar
			if (phaseTicks == 1 || phaseTicks % 10 == 0) {
				Component reminder = Component.empty()
					.append(Component.literal("Treasure Chest! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
					.append(Component.literal("@" + senderHandle).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
					.append(Component.literal(" gifted ").withStyle(ChatFormatting.YELLOW))
					.append(Component.literal(coins + " coins").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
					.append(Component.literal(" — Claim on TikTok!").withStyle(ChatFormatting.YELLOW));
				target.sendSystemMessage(reminder, true);
			}

			if (phaseTicks >= ANNOUNCE_TICKS) {
				// Pick chest back up and launch into the sky with it!
				removeTemporaryChest();
				trader.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));
				trader.setDeltaMovement(0.0, FLY_UP_VELOCITY_Y, 0.0);
				trader.needsSync = true;

				level.playSound(
					null,
					trader.getX(), trader.getY(), trader.getZ(),
					SoundEvents.CHEST_CLOSE,
					SoundSource.BLOCKS,
					1.0F,
					1.1F
				);
				level.playSound(
					null,
					trader.getX(), trader.getY(), trader.getZ(),
					SoundEvents.FIREWORK_ROCKET_LAUNCH,
					SoundSource.NEUTRAL,
					1.0F,
					1.15F
				);
				level.sendParticles(GOLD_AURA, trader.getX(), trader.getY() + 0.5, trader.getZ(), 18, 0.5, 0.4, 0.5, 0.03);

				phase = Phase.FLYING_UP;
				phaseTicks = 0;
			}
			return false;
		}

		private boolean tickFlyingUp() {
			level.sendParticles(GOLD_AURA, trader.getX(), trader.getY(), trader.getZ(), 6, 0.3, 0.2, 0.3, 0.02);
			level.sendParticles(ParticleTypes.CLOUD, trader.getX(), trader.getY(), trader.getZ(), 3, 0.2, 0.1, 0.2, 0.02);

			if (phaseTicks >= FLY_UP_TICKS) {
				double x = trader.getX();
				double y = trader.getY() + 1.0;
				double z = trader.getZ();
				level.playSound(null, x, y, z, SoundEvents.WANDERING_TRADER_DISAPPEARED, SoundSource.NEUTRAL, 1.0F, 1.0F);
				level.sendParticles(GOLD_AURA, x, y, z, 28, 0.6, 0.7, 0.6, 0.04);
				level.sendParticles(ParticleTypes.POOF, x, y, z, 20, 0.5, 0.6, 0.5, 0.08);
				return true;
			}
			return false;
		}

		private void placeTemporaryChest() {
			trader.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			if (plannedChestPos != null && level.getBlockState(plannedChestPos).isAir()) {
				BlockState chestState = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, chestFacing);
				if (level.setBlockAndUpdate(plannedChestPos, chestState)) {
					placedChestPos = plannedChestPos;
					level.sendParticles(
						GOLD_AURA,
						plannedChestPos.getX() + 0.5,
						plannedChestPos.getY() + 0.6,
						plannedChestPos.getZ() + 0.5,
						24, 0.5, 0.4, 0.5, 0.03
					);
				}
			}
		}

		private void removeTemporaryChest() {
			if (placedChestPos != null) {
				if (level.getBlockState(placedChestPos).is(Blocks.CHEST)) {
					level.setBlockAndUpdate(placedChestPos, Blocks.AIR.defaultBlockState());
					level.sendParticles(
						BRIGHT_YELLOW_AURA,
						placedChestPos.getX() + 0.5,
						placedChestPos.getY() + 0.5,
						placedChestPos.getZ() + 0.5,
						16, 0.4, 0.4, 0.4, 0.03
					);
				}
				placedChestPos = null;
			}
		}

		private void spawnYellowAuraRing(double cx, double cy, double cz, double radius, int tick) {
			double angle1 = tick * 0.35;
			double angle2 = angle1 + Math.PI;
			level.sendParticles(
				GOLD_AURA,
				cx + Math.cos(angle1) * radius,
				cy + Math.sin(tick * 0.2) * 0.25,
				cz + Math.sin(angle1) * radius,
				1, 0.05, 0.05, 0.05, 0.0
			);
			level.sendParticles(
				BRIGHT_YELLOW_AURA,
				cx + Math.cos(angle2) * radius,
				cy - Math.sin(tick * 0.2) * 0.25,
				cz + Math.sin(angle2) * radius,
				1, 0.05, 0.05, 0.05, 0.0
			);
		}

		private void cleanup() {
			removeTemporaryChest();
			if (!trader.isRemoved()) {
				trader.discard();
			}
		}
	}
}
