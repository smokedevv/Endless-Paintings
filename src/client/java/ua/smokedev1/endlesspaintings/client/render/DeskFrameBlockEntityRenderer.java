package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import ua.smokedev1.endlesspaintings.block.DeskFrameBlock;
import ua.smokedev1.endlesspaintings.block.DeskFrameBlockEntity;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;

/**
 * Renders the 1x1 Custom Painting angled (-22.5 deg) inside a DeskFrameBlock.
 */
public final class DeskFrameBlockEntityRenderer implements BlockEntityRenderer<DeskFrameBlockEntity> {
	public DeskFrameBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public void render(DeskFrameBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay) {
		ItemStack stack = be.getPainting();
		if (stack.isEmpty()) return;
		PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
		if (data == null || !data.hasValidHash()) return;

		BlockState state = be.getBlockState();
		Direction facing = state.hasProperty(DeskFrameBlock.FACING) ? state.getValue(DeskFrameBlock.FACING) : Direction.NORTH;

		poseStack.pushPose();
		poseStack.translate(0.5, 0.0, 0.5);
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));
		// Tilt back +22.5 deg matching desk_frame.json model
		poseStack.translate(0.0, 0.3625, -0.0375);
		poseStack.mulPose(Axis.XP.rotationDegrees(22.5F));

		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(data.hash());
		VertexConsumer vc = buffer.getBuffer(RenderType.entitySolid(resolved.location()));
		PoseStack.Pose pose = poseStack.last();

		float half = 0.255F;
		float z = -0.034F;
		float u0 = data.cropU0();
		float v0 = data.cropV0();
		float u1 = data.cropU1();
		float v1 = data.cropV1();
		v(pose, vc, -half, -half, z, u1, v1, packedLight);
		v(pose, vc, -half, half, z, u1, v0, packedLight);
		v(pose, vc, half, half, z, u0, v0, packedLight);
		v(pose, vc, half, -half, z, u0, v1, packedLight);

		poseStack.popPose();
	}

	private static void v(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, float u, float v, int light) {
		vc.addVertex(pose, x, y, z)
				.setColor(255, 255, 255, 255)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, 0, 0, -1);
	}
}
