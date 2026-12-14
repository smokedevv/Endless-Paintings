package ua.smokedev1.endlesspaintings.network.payload;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * S2C notification sent when a velvet rope is snipped with shears at an exact world-space cut location,
 * allowing clients to animate the rope snapping into two asymmetric halves at that exact spot.
 */
public record RopeCutPayload(
		BlockPos posA,
		BlockPos posB,
		double cutX,
		double cutY,
		double cutZ,
		int rgb
) implements CustomPacketPayload {
	public static final Type<RopeCutPayload> TYPE = new Type<>(EndlessPaintingsMod.id("rope_cut"));

	public static final StreamCodec<RegistryFriendlyByteBuf, RopeCutPayload> STREAM_CODEC = StreamCodec.of(
			(buf, p) -> {
				buf.writeBlockPos(p.posA);
				buf.writeBlockPos(p.posB);
				buf.writeDouble(p.cutX);
				buf.writeDouble(p.cutY);
				buf.writeDouble(p.cutZ);
				buf.writeVarInt(p.rgb);
			},
			buf -> new RopeCutPayload(
					buf.readBlockPos(),
					buf.readBlockPos(),
					buf.readDouble(),
					buf.readDouble(),
					buf.readDouble(),
					buf.readVarInt()
			)
	);

	public Vec3 cutPos() {
		return new Vec3(cutX, cutY, cutZ);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
