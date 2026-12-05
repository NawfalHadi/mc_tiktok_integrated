package com.tiktoksimpleinteraction.network;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C payload synchronizing minimal live stream status for the corner HUD overlay.
 */
public record StreamStatusPayload(
	boolean connected,
	boolean connecting,
	String streamerName,
	int liveViewers,
	int totalLikes,
	long streamStartEpochMs,
	boolean showHud
) implements CustomPacketPayload {

	public static final CustomPacketPayload.Type<StreamStatusPayload> TYPE =
		new CustomPacketPayload.Type<>(TikTokSimpleInteraction.id("stream_status"));

	public static final StreamCodec<RegistryFriendlyByteBuf, StreamStatusPayload> STREAM_CODEC =
		StreamCodec.ofMember(StreamStatusPayload::write, StreamStatusPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(connected);
		buf.writeBoolean(connecting);
		buf.writeUtf(streamerName == null ? "" : streamerName);
		buf.writeVarInt(liveViewers);
		buf.writeVarInt(totalLikes);
		buf.writeVarLong(streamStartEpochMs);
		buf.writeBoolean(showHud);
	}

	private static StreamStatusPayload read(RegistryFriendlyByteBuf buf) {
		boolean connected = buf.readBoolean();
		boolean connecting = buf.readBoolean();
		String streamerName = buf.readUtf();
		int liveViewers = buf.readVarInt();
		int totalLikes = buf.readVarInt();
		long streamStartEpochMs = buf.readVarLong();
		boolean showHud = buf.readBoolean();
		return new StreamStatusPayload(connected, connecting, streamerName, liveViewers, totalLikes, streamStartEpochMs, showHud);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
