package ua.smokedev1.endlesspaintings.registry;

import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;

public final class ModDataComponents {
	public static final DataComponentType<PaintingData> PAINTING_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("painting_data"),
			DataComponentType.<PaintingData>builder()
					.persistent(PaintingData.CODEC)
					.networkSynchronized(PaintingData.STREAM_CODEC)
					.build()
	);

	public static final DataComponentType<Boolean> BAN_STICK_UNBAN_MODE = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("ban_stick_unban_mode"),
			DataComponentType.<Boolean>builder()
					.persistent(Codec.BOOL)
					.networkSynchronized(ByteBufCodecs.BOOL)
					.build()
	);

	private ModDataComponents() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
