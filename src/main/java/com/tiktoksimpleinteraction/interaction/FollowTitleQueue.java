package com.tiktoksimpleinteraction.interaction;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Queues .onFollow big-screen Title alerts so rapid back-to-back followers are displayed
 * cleanly one after another instead of overwriting each other.
 */
public final class FollowTitleQueue {
	private static final int DISPLAY_DURATION_TICKS = 55; // ~2.75s per follower
	private static final int MAX_QUEUE_SIZE = 50;

	private final Queue<String> pendingHandles = new ArrayDeque<>();
	private int cooldownTicks = 0;

	public void enqueue(String followerHandle) {
		if (followerHandle == null || followerHandle.isBlank()) {
			return;
		}
		if (pendingHandles.size() < MAX_QUEUE_SIZE) {
			pendingHandles.add(followerHandle.trim());
		}
	}

	public void tick(MinecraftServer server) {
		if (cooldownTicks > 0) {
			cooldownTicks--;
			return;
		}
		if (pendingHandles.isEmpty() || server == null) {
			return;
		}

		String handle = pendingHandles.poll();
		if (handle == null) {
			return;
		}

		Component bigTitle = Component.literal("New Follower!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
		Component subtitle = Component.empty()
			.append(Component.literal("@" + handle).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
			.append(Component.literal(" just followed you!").withStyle(ChatFormatting.WHITE));

		ClientboundSetTitlesAnimationPacket anim = new ClientboundSetTitlesAnimationPacket(6, 36, 10);
		ClientboundSetTitleTextPacket titlePacket = new ClientboundSetTitleTextPacket(bigTitle);
		ClientboundSetSubtitleTextPacket subtitlePacket = new ClientboundSetSubtitleTextPacket(subtitle);

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.connection.send(anim);
			player.connection.send(titlePacket);
			player.connection.send(subtitlePacket);
			player.level().playSound(
				null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_LEVELUP,
				SoundSource.PLAYERS,
				0.55F,
				1.25F
			);
		}

		cooldownTicks = DISPLAY_DURATION_TICKS;
	}

	public void clear() {
		pendingHandles.clear();
		cooldownTicks = 0;
	}
}
