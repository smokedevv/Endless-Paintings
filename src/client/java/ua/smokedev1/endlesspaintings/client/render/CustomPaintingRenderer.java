package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;

/**
 * Renders CustomPaintingEntity on walls.
 * Old frame visuals have been removed prior to the new modular material frame system.
 */
public final class CustomPaintingRenderer extends EntityRenderer<CustomPaintingEntity> {
	private static final float HALF_DEPTH = CustomPaintingEntity.DEPTH * 0.5F; // 0.03125f
	private static final ResourceLocation BACKING_TEXTURE = EndlessPaintingsMod.id("textures/entity/painting_frame.png");

	public CustomPaintingRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public void render(CustomPaintingEntity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		poseStack.pushPose();
		Direction dir = entity.getDirection();
		// Matches vanilla PaintingRenderer: -Z points OUTWARD toward viewer, +Z into wall, +X is viewer's left, -X is viewer's right.
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - dir.toYRot()));

		float width = entity.getWidthBlocks();
		float height = entity.getHeightBlocks();
		float halfW = width * 0.5F;
		float halfH = height * 0.5F;

		int light = LevelRenderer.getLightColor(entity.level(), entity.getPos());
		PoseStack.Pose pose = poseStack.last();

		// 1. Solid backplank and thin neutral edges against wall
		VertexConsumer backVc = buffer.getBuffer(RenderType.entitySolid(BACKING_TEXTURE));
		renderBackplank(pose, backVc, halfW, halfH, HALF_DEPTH, light);
		renderNeutralEdges(pose, backVc, halfW, halfH, -HALF_DEPTH, HALF_DEPTH, light);

		// 2. Painted canvas (Layer A)
		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(entity.getPaintingHash());
		float zCanvas = -HALF_DEPTH;

		if (resolved.state() == ClientImageManager.State.READY && entity.getFitMode() == FitMode.CONTAIN) {
			VertexConsumer linenVc = buffer.getBuffer(RenderType.entitySolid(ClientImageManager.PLACEHOLDER_LOADING));
			quadOutward(pose, linenVc, -halfW, halfW, -halfH, halfH,
					zCanvas + 0.001F, 0.05F, 0.15F, 0.05F, 0.15F, light);
		}

		VertexConsumer canvasVc = buffer.getBuffer(RenderType.entitySolid(resolved.location()));
		var pData = entity.getPaintingData();
		renderFramedCanvas(pose, canvasVc, width, height, zCanvas, resolved, entity.getFitMode(),
				pData.cropU0(), pData.cropV0(), pData.cropU1(), pData.cropV1(), light);

		poseStack.popPose();
		super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
	}

	private static void renderNeutralEdges(PoseStack.Pose pose, VertexConsumer vc,
										   float halfW, float halfH, float zFront, float zBack, int light) {
		// Top (+Y)
		vertex(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, 0, 1, 0, light);
		vertex(pose, vc, -halfW, halfH, zBack, 0.0F, 0.125F, 0, 1, 0, light);
		vertex(pose, vc, halfW, halfH, zBack, 1.0F, 0.125F, 0, 1, 0, light);
		vertex(pose, vc, halfW, halfH, zFront, 1.0F, 0.0F, 0, 1, 0, light);
		// Bottom (-Y)
		vertex(pose, vc, -halfW, -halfH, zBack, 0.0F, 0.125F, 0, -1, 0, light);
		vertex(pose, vc, -halfW, -halfH, zFront, 0.0F, 0.0F, 0, -1, 0, light);
		vertex(pose, vc, halfW, -halfH, zFront, 1.0F, 0.0F, 0, -1, 0, light);
		vertex(pose, vc, halfW, -halfH, zBack, 1.0F, 0.125F, 0, -1, 0, light);
		// -X (viewer's right)
		vertex(pose, vc, -halfW, -halfH, zFront, 0.0F, 1.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, -halfH, zBack, 0.125F, 1.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, halfH, zBack, 0.125F, 0.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, -1, 0, 0, light);
		// +X (viewer's left)
		vertex(pose, vc, halfW, -halfH, zBack, 0.125F, 1.0F, 1, 0, 0, light);
		vertex(pose, vc, halfW, -halfH, zFront, 0.0F, 1.0F, 1, 0, 0, light);
		vertex(pose, vc, halfW, halfH, zFront, 0.0F, 0.0F, 1, 0, 0, light);
		vertex(pose, vc, halfW, halfH, zBack, 0.125F, 0.0F, 1, 0, 0, light);
	}

	private static void renderBackplank(PoseStack.Pose pose, VertexConsumer vc, float halfW, float halfH, float zBack, int light) {
		vertex(pose, vc, halfW, -halfH, zBack, 0.0F, 1.0F, 0, 0, 1, light);
		vertex(pose, vc, halfW, halfH, zBack, 0.0F, 0.0F, 0, 0, 1, light);
		vertex(pose, vc, -halfW, halfH, zBack, 1.0F, 0.0F, 0, 0, 1, light);
		vertex(pose, vc, -halfW, -halfH, zBack, 1.0F, 1.0F, 0, 0, 1, light);
	}

	private static void renderFramedCanvas(
			PoseStack.Pose pose, VertexConsumer vc, float innerW, float innerH, float z,
			ClientImageManager.ResolvedTexture tex, FitMode fitMode,
			float cu0, float cv0, float cu1, float cv1, int light
	) {
		if (tex.state() != ClientImageManager.State.READY || tex.width() <= 0 || tex.height() <= 0) {
			quadOutward(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, 0.0F, 1.0F, 0.0F, 1.0F, light);
			return;
		}
		float boxAspect = innerW / innerH;
		float subW = Math.max(1.0F, tex.width() * (cu1 - cu0));
		float subH = Math.max(1.0F, tex.height() * (cv1 - cv0));
		float imgAspect = subW / subH;

		if (fitMode == FitMode.STRETCH) {
			quadOutward(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, cu0, cu1, cv0, cv1, light);
		} else if (fitMode == FitMode.CONTAIN) {
			float drawW = innerW, drawH = innerH;
			if (imgAspect > boxAspect) drawH = innerW / imgAspect;
			else drawW = innerH * imgAspect;
			quadOutward(pose, vc, -drawW * 0.5F, drawW * 0.5F, -drawH * 0.5F, drawH * 0.5F, z, cu0, cu1, cv0, cv1, light);
		} else {
			float u0 = cu0, u1 = cu1, v0 = cv0, v1 = cv1;
			if (imgAspect > boxAspect) {
				float keep = boxAspect / imgAspect;
				float trim = (cu1 - cu0) * (1.0F - keep) * 0.5F;
				u0 = cu0 + trim; u1 = cu1 - trim;
			} else {
				float keep = imgAspect / boxAspect;
				float trim = (cv1 - cv0) * (1.0F - keep) * 0.5F;
				v0 = cv0 + trim; v1 = cv1 - trim;
			}
			quadOutward(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, u0, u1, v0, v1, light);
		}
	}

	private static void quadOutward(PoseStack.Pose pose, VertexConsumer vc, float x0, float x1, float y0, float y1, float z,
									float u0, float u1, float v0, float v1, int light) {
		vertex(pose, vc, x0, y0, z, u1, v1, 0, 0, -1, light);
		vertex(pose, vc, x0, y1, z, u1, v0, 0, 0, -1, light);
		vertex(pose, vc, x1, y1, z, u0, v0, 0, 0, -1, light);
		vertex(pose, vc, x1, y0, z, u0, v1, 0, 0, -1, light);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z,
							   float u, float v, float nx, float ny, float nz, int light) {
		vc.addVertex(pose, x, y, z)
				.setColor(255, 255, 255, 255)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, nx, ny, nz);
	}

	@Override
	public ResourceLocation getTextureLocation(CustomPaintingEntity entity) {
		return BACKING_TEXTURE;
	}
}
