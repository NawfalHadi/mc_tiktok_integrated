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
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Handles .onRoomPin and .onQuestion events by spawning a Librarian Villager
 * holding an auto-signed Written Book containing the pinned comment or viewer question.
 * The Librarian follows the player briefly, drops the glowing signed book, then despawns cleanly.
 */
public final class LibrarianBookManager {
	private static final int DROP_AT_TICK = 36;     // 1.8s holding book
	private static final int DESPAWN_AT_TICK = 56;  // 1.0s after drop, despawn in enchant particles
	private static final double FOLLOW_DISTANCE = 2.6;
	private static final double TELEPORT_CATCHUP_DISTANCE = 14.0;

	private final List<ActiveLibrarianDelivery> activeDeliveries = new ArrayList<>();
	private final Set<UUID> trackedEntityIds = new HashSet<>();

	public boolean isTrackedEntity(UUID entityId) {
		return entityId != null && trackedEntityIds.contains(entityId);
	}

	public void deliverPinnedBook(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String senderHandle,
		String pinnedText
	) {
		deliverNoteBook(server, explicitTarget, true, senderHandle, pinnedText);
	}

	public void deliverQuestionBook(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String senderHandle,
		String questionText
	) {
		deliverNoteBook(server, explicitTarget, false, senderHandle, questionText);
	}

	private void deliverNoteBook(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		boolean isPinned,
		String rawSender,
		String messageText
	) {
		if (server == null || messageText == null || messageText.isBlank()) {
			return;
		}
		String handle = rawSender == null ? "viewer" : rawSender.trim();
		if (handle.startsWith("@")) {
			handle = handle.substring(1);
		}

		String bookTitle = isPinned ? "Pinned: @" + handle : "Q&A: @" + handle;
		String headerLabel = isPinned ? "Pinned Comment" : "Viewer Question";
		ItemStack signedBook = StreamGiftBookBuilder.createSignedNoteBook(bookTitle, headerLabel, handle, messageText);

		String preview = messageText.length() > 48 ? messageText.substring(0, 48) + "..." : messageText;
		Component chatNotice = Component.empty()
			.append(Component.literal(isPinned ? "[TT Pin] " : "[TT Q&A] ")
				.withStyle(isPinned ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA, ChatFormatting.BOLD))
			.append(Component.literal("@" + handle + ": ").withStyle(ChatFormatting.YELLOW))
			.append(Component.literal(messageText).withStyle(ChatFormatting.WHITE));
		server.getPlayerList().broadcastSystemMessage(chatNotice, false);

		List<ServerPlayer> targets = explicitTarget != null
			? List.of(explicitTarget)
			: server.getPlayerList().getPlayers();

		for (ServerPlayer player : targets) {
			if (player == null || !player.isAlive() || player.isDeadOrDying()) {
				continue;
			}
			spawnLibrarian(player, isPinned, handle, preview, signedBook.copy());
		}
	}

	private void spawnLibrarian(
		ServerPlayer player,
		boolean isPinned,
		String handle,
		String preview,
		ItemStack signedBook
	) {
		ServerLevel level = player.level();
		Villager librarian = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
		if (librarian == null) {
			return;
		}

		Vec3 spawnPos = findSafeSpawnPosAround(level, player);
		librarian.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
		librarian.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
		librarian.setVillagerData(librarian.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.LIBRARIAN));
		librarian.setPermanentlyInvulnerable(true);
		librarian.addTag(GiftCelebrationManager.TEMP_NPC_TAG);
		librarian.setItemInHand(InteractionHand.MAIN_HAND, signedBook.copy());

		Component nametag = Component.empty()
			.append(Component.literal(isPinned ? "[Pinned] " : "[Q&A] ")
				.withStyle(isPinned ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA, ChatFormatting.BOLD))
			.append(Component.literal("@" + handle).withStyle(ChatFormatting.WHITE));
		librarian.setCustomName(nametag);
		librarian.setCustomNameVisible(true);

		trackedEntityIds.add(librarian.getUUID());
		if (!level.addFreshEntity(librarian)) {
			trackedEntityIds.remove(librarian.getUUID());
			return;
		}

		level.playSound(
			null,
			spawnPos.x, spawnPos.y, spawnPos.z,
			SoundEvents.BOOK_PAGE_TURN,
			SoundSource.NEUTRAL,
			1.0F,
			1.0F
		);
		level.sendParticles(
			ParticleTypes.ENCHANT,
			spawnPos.x, spawnPos.y + 1.2, spawnPos.z,
			20, 0.5, 0.7, 0.5, 0.3
		);

		Component actionBar = Component.empty()
			.append(Component.literal("Librarian: ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal((isPinned ? "Pinned from @" : "Question from @") + handle + ": ").withStyle(ChatFormatting.AQUA))
			.append(Component.literal("\"" + preview + "\"").withStyle(ChatFormatting.WHITE));
		player.sendSystemMessage(actionBar, true);

		activeDeliveries.add(new ActiveLibrarianDelivery(
			level,
			librarian,
			player.getUUID(),
			isPinned,
			handle,
			actionBar,
			signedBook
		));
	}

	public void tick(MinecraftServer server) {
		if (activeDeliveries.isEmpty()) {
			return;
		}
		Iterator<ActiveLibrarianDelivery> it = activeDeliveries.iterator();
		while (it.hasNext()) {
			ActiveLibrarianDelivery delivery = it.next();
			if (delivery.tick(server)) {
				trackedEntityIds.remove(delivery.librarian.getUUID());
				it.remove();
			}
		}
	}

	public void clear() {
		for (ActiveLibrarianDelivery delivery : activeDeliveries) {
			if (!delivery.librarian.isRemoved()) {
				delivery.librarian.discard();
			}
		}
		activeDeliveries.clear();
		trackedEntityIds.clear();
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

		double[] angles = {0, 35, -35, 75, -75, 120, -120, 180};
		double[] distances = {3.0, 2.2, 4.0};
		for (double distance : distances) {
			for (double deg : angles) {
				double rad = Math.toRadians(deg);
				double cos = Math.cos(rad);
				double sin = Math.sin(rad);
				double candX = playerPos.x + (lookHorizontal.x * cos - lookHorizontal.z * sin) * distance;
				double candZ = playerPos.z + (lookHorizontal.x * sin + lookHorizontal.z * cos) * distance;
				for (int dy : new int[]{0, 1, -1, 2}) {
					BlockPos feet = BlockPos.containing(candX, playerPos.y + dy, candZ);
					if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
						&& level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) {
						return new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
					}
				}
			}
		}
		return playerPos;
	}

	private static final class ActiveLibrarianDelivery {
		private final ServerLevel level;
		private final Villager librarian;
		private final UUID targetPlayerId;
		private final boolean isPinned;
		private final String handle;
		private final Component actionBar;
		private final ItemStack signedBook;
		private int ticksElapsed = 0;
		private boolean bookDropped = false;

		private ActiveLibrarianDelivery(
			ServerLevel level,
			Villager librarian,
			UUID targetPlayerId,
			boolean isPinned,
			String handle,
			Component actionBar,
			ItemStack signedBook
		) {
			this.level = level;
			this.librarian = librarian;
			this.targetPlayerId = targetPlayerId;
			this.isPinned = isPinned;
			this.handle = handle;
			this.actionBar = actionBar;
			this.signedBook = signedBook;
		}

		private boolean tick(MinecraftServer server) {
			if (!librarian.isAlive() || librarian.isRemoved()) {
				return true;
			}

			ticksElapsed++;
			ServerPlayer target = server.getPlayerList().getPlayer(targetPlayerId);

			// Clean despawn if player died or disconnected
			if (target == null || !target.isAlive() || target.isDeadOrDying() || target.isRemoved()) {
				if (!bookDropped) {
					dropBook(null);
					bookDropped = true;
				}
				despawn();
				return true;
			}

			if (target.level() == level) {
				double distSq = librarian.distanceToSqr(target);
				if (distSq > TELEPORT_CATCHUP_DISTANCE * TELEPORT_CATCHUP_DISTANCE) {
					Vec3 near = findSafeSpawnPosAround(level, target);
					librarian.setPos(near.x, near.y, near.z);
				} else if (distSq > FOLLOW_DISTANCE * FOLLOW_DISTANCE) {
					librarian.getNavigation().moveTo(target, 1.05);
				} else {
					librarian.getNavigation().stop();
				}
				librarian.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
			}

			if (!bookDropped) {
				if (ticksElapsed % 12 == 0) {
					target.sendSystemMessage(actionBar, true);
				}
				if (ticksElapsed >= DROP_AT_TICK) {
					dropBook(target);
					bookDropped = true;
				}
				return false;
			}

			if (ticksElapsed >= DESPAWN_AT_TICK) {
				despawn();
				return true;
			}
			return false;
		}

		private void dropBook(@Nullable ServerPlayer target) {
			librarian.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

			double x = librarian.getX();
			double y = librarian.getY() + 1.15;
			double z = librarian.getZ();
			double vx = 0.0;
			double vy = 0.22;
			double vz = 0.0;

			if (target != null && target.level() == level) {
				Vec3 toPlayer = target.position().subtract(librarian.position());
				Vec3 horiz = new Vec3(toPlayer.x, 0.0, toPlayer.z);
				if (horiz.lengthSqr() > 1.0E-4) {
					Vec3 dir = horiz.normalize();
					vx = dir.x * 0.24;
					vz = dir.z * 0.24;
				}
			}

			ItemEntity bookEntity = new ItemEntity(level, x, y, z, signedBook.copy(), vx, vy, vz);
			bookEntity.setPickUpDelay(10);
			bookEntity.setGlowingTag(true);
			bookEntity.setCustomName(
				Component.literal((isPinned ? "Pinned Book" : "Q&A Book") + " (@" + handle + ")")
					.withStyle(isPinned ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA, ChatFormatting.BOLD)
			);
			bookEntity.setCustomNameVisible(true);
			level.addFreshEntity(bookEntity);

			level.playSound(null, x, y, z, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.1F);
			level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 18, 0.4, 0.5, 0.4, 0.25);
		}

		private void despawn() {
			double x = librarian.getX();
			double y = librarian.getY() + 1.0;
			double z = librarian.getZ();
			level.playSound(null, x, y, z, SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.9F, 1.2F);
			level.sendParticles(ParticleTypes.POOF, x, y, z, 16, 0.4, 0.6, 0.4, 0.05);
			level.sendParticles(ParticleTypes.ENCHANT, x, y, z, 14, 0.4, 0.6, 0.4, 0.2);
			librarian.discard();
		}
	}
}
