package com.tiktoksimpleinteraction.gift;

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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Manages animated Wandering Trader gift deliveries:
 * 1. Spawns a Wandering Trader near the player holding the gift item.
 * 2. Drops the item toward the player.
 * 3. Launches the Wandering Trader high into the sky.
 * 4. Despawns it in a burst of particles.
 */
public final class WanderingGiftManager {
	private static final int DROP_AT_TICK = 30;      // 1.5s holding item
	private static final int JUMP_AT_TICK = 42;      // 0.6s after drop, leap up
	private static final int DESPAWN_AT_TICK = 62;   // 1.0s soaring upward, then poof!
	private static final double JUMP_VELOCITY_Y = 1.35;

	private final List<ActiveGiftDelivery> activeDeliveries = new ArrayList<>();

	public boolean spawnGiftTrader(
		ServerPlayer targetPlayer,
		String senderName,
		String giftName,
		ItemStack giftStack
	) {
		if (targetPlayer == null || giftStack == null || giftStack.isEmpty()) {
			return false;
		}

		ServerLevel level = targetPlayer.level();
		WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.EVENT);
		if (trader == null) {
			return false;
		}

		Vec3 spawnPos = findSafeSpawnPosAround(level, targetPlayer);
		trader.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
		trader.lookAt(EntityAnchorArgument.Anchor.EYES, targetPlayer.getEyePosition());
		trader.setPermanentlyInvulnerable(true);
		trader.setDespawnDelay(200);
		trader.setItemInHand(InteractionHand.MAIN_HAND, giftStack.copy());

		Component nametag = Component.empty()
			.append(Component.literal("[Gift] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal(senderName).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(" - " + giftName).withStyle(ChatFormatting.WHITE));
		trader.setCustomName(nametag);
		trader.setCustomNameVisible(true);

		if (!level.addFreshEntity(trader)) {
			return false;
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
			16, 0.5, 0.7, 0.5, 0.05
		);

		activeDeliveries.add(new ActiveGiftDelivery(
			level,
			trader,
			targetPlayer.getUUID(),
			giftStack.copy()
		));
		return true;
	}

	public void tick(MinecraftServer server) {
		if (activeDeliveries.isEmpty()) {
			return;
		}

		Iterator<ActiveGiftDelivery> iterator = activeDeliveries.iterator();
		while (iterator.hasNext()) {
			ActiveGiftDelivery delivery = iterator.next();
			if (delivery.tick(server)) {
				iterator.remove();
			}
		}
	}

	public void clear() {
		for (ActiveGiftDelivery delivery : activeDeliveries) {
			if (delivery.trader.isAlive()) {
				delivery.trader.discard();
			}
		}
		activeDeliveries.clear();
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

		// Try right in front of the player first, then fan out around them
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

				// Check y offsets near player's Y level (-1, 0, +1, +2)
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

		// Fallback: directly at the player's position
		return playerPos;
	}

	private static final class ActiveGiftDelivery {
		private final ServerLevel level;
		private final WanderingTrader trader;
		private final UUID targetPlayerId;
		private final ItemStack giftStack;
		private int ticksElapsed = 0;
		private boolean itemDropped = false;
		private boolean jumped = false;

		private ActiveGiftDelivery(
			ServerLevel level,
			WanderingTrader trader,
			UUID targetPlayerId,
			ItemStack giftStack
		) {
			this.level = level;
			this.trader = trader;
			this.targetPlayerId = targetPlayerId;
			this.giftStack = giftStack;
		}

		/**
		 * @return true when the delivery sequence is finished and should be removed.
		 */
		private boolean tick(MinecraftServer server) {
			if (!trader.isAlive() || trader.isRemoved()) {
				return true;
			}

			ticksElapsed++;
			ServerPlayer target = server.getPlayerList().getPlayer(targetPlayerId);

			// Phase 1: Stand in place and face the player while holding the item
			if (!itemDropped) {
				trader.getNavigation().stop();
				trader.stopUsingItem();
				if (!ItemStack.isSameItem(trader.getMainHandItem(), giftStack)) {
					trader.setItemInHand(InteractionHand.MAIN_HAND, giftStack.copy());
				}
				trader.setDeltaMovement(0.0, trader.getDeltaMovement().y, 0.0);
				if (target != null && target.level() == level) {
					trader.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
				}
				if (ticksElapsed >= DROP_AT_TICK) {
					dropGiftItem(target);
					itemDropped = true;
				}
				return false;
			}

			// Phase 2: Short beat after dropping the item, then leap high into the air
			if (!jumped) {
				trader.getNavigation().stop();
				if (target != null && target.level() == level) {
					trader.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
				}
				if (ticksElapsed >= JUMP_AT_TICK) {
					launchTraderUpward();
					jumped = true;
				}
				return false;
			}

			// Phase 3: Trail particles while soaring upward, then despawn at apex
			level.sendParticles(
				ParticleTypes.CLOUD,
				trader.getX(), trader.getY(), trader.getZ(),
				4, 0.2, 0.1, 0.2, 0.02
			);
			level.sendParticles(
				ParticleTypes.END_ROD,
				trader.getX(), trader.getY() + 0.5, trader.getZ(),
				2, 0.25, 0.25, 0.25, 0.01
			);

			if (ticksElapsed >= DESPAWN_AT_TICK) {
				despawnTrader();
				return true;
			}

			return false;
		}

		private void dropGiftItem(ServerPlayer target) {
			trader.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

			double startX = trader.getX();
			double startY = trader.getY() + 1.15;
			double startZ = trader.getZ();

			double vx = 0.0;
			double vy = 0.22;
			double vz = 0.0;

			if (target != null && target.level() == level) {
				Vec3 toPlayer = target.position().subtract(trader.position());
				Vec3 horizontal = new Vec3(toPlayer.x, 0.0, toPlayer.z);
				if (horizontal.lengthSqr() > 1.0E-4) {
					Vec3 dir = horizontal.normalize();
					vx = dir.x * 0.24;
					vz = dir.z * 0.24;
				}
			}

			ItemEntity itemEntity = new ItemEntity(level, startX, startY, startZ, giftStack.copy(), vx, vy, vz);
			itemEntity.setPickUpDelay(10);
			itemEntity.setGlowingTag(true);
			if (giftStack.getHoverName() != null) {
				String suffix = giftStack.getCount() > 1 ? " x" + giftStack.getCount() : "";
				itemEntity.setCustomName(giftStack.getHoverName().copy().append(suffix));
				itemEntity.setCustomNameVisible(true);
			}
			level.addFreshEntity(itemEntity);

			level.playSound(
				null,
				startX, startY, startZ,
				SoundEvents.WANDERING_TRADER_YES,
				SoundSource.NEUTRAL,
				1.0F,
				1.1F
			);
			level.sendParticles(
				ParticleTypes.HAPPY_VILLAGER,
				startX, startY, startZ,
				12, 0.4, 0.4, 0.4, 0.05
			);
		}

		private void launchTraderUpward() {
			trader.getNavigation().stop();
			trader.setDeltaMovement(0.0, JUMP_VELOCITY_Y, 0.0);
			trader.needsSync = true;

			level.playSound(
				null,
				trader.getX(), trader.getY(), trader.getZ(),
				SoundEvents.FIREWORK_ROCKET_LAUNCH,
				SoundSource.NEUTRAL,
				1.0F,
				1.15F
			);
			level.sendParticles(
				ParticleTypes.POOF,
				trader.getX(), trader.getY(), trader.getZ(),
				14, 0.35, 0.15, 0.35, 0.08
			);
		}

		private void despawnTrader() {
			double x = trader.getX();
			double y = trader.getY() + 1.0;
			double z = trader.getZ();

			level.playSound(
				null,
				x, y, z,
				SoundEvents.WANDERING_TRADER_DISAPPEARED,
				SoundSource.NEUTRAL,
				1.0F,
				1.0F
			);
			level.sendParticles(
				ParticleTypes.POOF,
				x, y, z,
				24, 0.5, 0.7, 0.5, 0.08
			);
			level.sendParticles(
				ParticleTypes.END_ROD,
				x, y, z,
				18, 0.45, 0.6, 0.45, 0.06
			);

			trader.discard();
		}
	}
}
