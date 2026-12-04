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
 * Renders CustomPaintingEntity on walls with:
 * - Thin 1/16-block oak wooden frame & backplank (textures/entity/painting_frame.png)
 * - Front face oriented outward (-Z after 180 - yRot, matching vanilla PaintingRenderer)
 *   with left-to-right UVs (never mirrored) and +0.002f outward offset (zero z-fighting)
 * - Exact UV & aspect framing for CONTAIN (warm linen bars), COVER (center crop), and STRETCH
 * - Vanilla block/sky light sampled in front of the painting.
 */
public final class CustomPaintingRenderer extends EntityRenderer<CustomPaintingEntity> {
	private static final float HALF_DEPTH = CustomPaintingEntity.DEPTH * 0.5F; // 0.03125f
	private static final float FRAME_BORDER = 0.09375F; // 1.5/16 block ornate gallery moulding border
	private static final float CANVAS_OUTWARD_OFFSET = 0.002F;

	public CustomPaintingRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public void render(CustomPaintingEntity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		poseStack.pushPose();
		Direction dir = entity.getDirection();
		// Matches vanilla PaintingRenderer: after this rotation, -Z points OUTWARD from the wall toward the viewer,
		// +Z points INTO the wall, +X is viewer's LEFT, -X is viewer's RIGHT, +Y is UP.
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - dir.toYRot()));

		float width = entity.getWidthBlocks();
		float height = entity.getHeightBlocks();
		float halfW = width * 0.5F;
		float halfH = height * 0.5F;

		int light = LevelRenderer.getLightColor(entity.level(), entity.getPos());
		PoseStack.Pose pose = poseStack.last();

		// 1. Ornate gallery frame box using entity's selected FrameStyle (front border on -HALF_DEPTH, backplank on +HALF_DEPTH)
		ResourceLocation frameTex = entity.getFrameStyle().texture();
		VertexConsumer frameVc = buffer.getBuffer(RenderType.entitySolid(frameTex));
		renderFrameBox(pose, frameVc, halfW, halfH, light);

		// 2. Front painted canvas on -Z (outward toward viewer)
		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(entity.getPaintingHash());
		float innerW = Math.max(0.05F, width - FRAME_BORDER * 2.0F);
		float innerH = Math.max(0.05F, height - FRAME_BORDER * 2.0F);
		float zCanvas = -HALF_DEPTH - CANVAS_OUTWARD_OFFSET;

		// Warm linen backing behind CONTAIN letterbox bars
		if (resolved.state() == ClientImageManager.State.READY && entity.getFitMode() == FitMode.CONTAIN) {
			VertexConsumer linenVc = buffer.getBuffer(RenderType.entitySolid(ClientImageManager.PLACEHOLDER_LOADING));
			quadOutwardFront(pose, linenVc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F,
					-HALF_DEPTH - 0.001F, 0.05F, 0.15F, 0.05F, 0.15F, light);
		}

		VertexConsumer canvasVc = buffer.getBuffer(RenderType.entitySolid(resolved.location()));
		var pData = entity.getPaintingData();
		renderFramedCanvas(pose, canvasVc, innerW, innerH, zCanvas, resolved, entity.getFitMode(),
				pData.cropU0(), pData.cropV0(), pData.cropU1(), pData.cropV1(), light);

		poseStack.popPose();
		super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
	}

	private static void renderFramedCanvas(
			PoseStack.Pose pose,
			VertexConsumer vc,
			float innerW,
			float innerH,
			float z,
			ClientImageManager.ResolvedTexture tex,
			FitMode fitMode,
			float cu0, float cv0, float cu1, float cv1,
			int light
	) {
		if (tex.state() != ClientImageManager.State.READY || tex.width() <= 0 || tex.height() <= 0) {
			quadOutwardFront(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, 0.0F, 1.0F, 0.0F, 1.0F, light);
			return;
		}

		float boxAspect = innerW / innerH;
		float subW = Math.max(1.0F, tex.width() * (cu1 - cu0));
		float subH = Math.max(1.0F, tex.height() * (cv1 - cv0));
		float imgAspect = subW / subH;

		if (fitMode == FitMode.STRETCH) {
			quadOutwardFront(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, cu0, cu1, cv0, cv1, light);
		} else if (fitMode == FitMode.CONTAIN) {
			float drawW = innerW;
			float drawH = innerH;
			if (imgAspect > boxAspect) {
				drawH = innerW / imgAspect;
			} else {
				drawW = innerH * imgAspect;
			}
			quadOutwardFront(pose, vc, -drawW * 0.5F, drawW * 0.5F, -drawH * 0.5F, drawH * 0.5F, z, cu0, cu1, cv0, cv1, light);
		} else { // COVER
			float u0 = cu0, u1 = cu1, v0 = cv0, v1 = cv1;
			if (imgAspect > boxAspect) {
				float keep = boxAspect / imgAspect;
				float span = (cu1 - cu0);
				float trim = span * (1.0F - keep) * 0.5F;
				u0 = cu0 + trim;
				u1 = cu1 - trim;
			} else {
				float keep = imgAspect / boxAspect;
				float span = (cv1 - cv0);
				float trim = span * (1.0F - keep) * 0.5F;
				v0 = cv0 + trim;
				v1 = cv1 - trim;
			}
			quadOutwardFront(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, u0, u1, v0, v1, light);
		}
	}

	private static void renderFrameBox(PoseStack.Pose pose, VertexConsumer vc, float halfW, float halfH, int light) {
		float zFront = -HALF_DEPTH; // Outward toward viewer
		float zBack = HALF_DEPTH;   // Against wall

		// Front oak face (behind slightly raised canvas -> forms thin border on all 4 sides)
		quadOutwardFront(pose, vc, -halfW, halfW, -halfH, halfH, zFront, 0.0F, 1.0F, 0.0F, 1.0F, light);

		// Back oak face (facing +Z, against wall)
		vertex(pose, vc, halfW, -halfH, zBack, 0.0F, 1.0F, 0, 0, 1, light);
		vertex(pose, vc, halfW, halfH, zBack, 0.0F, 0.0F, 0, 0, 1, light);
		vertex(pose, vc, -halfW, halfH, zBack, 1.0F, 0.0F, 0, 0, 1, light);
		vertex(pose, vc, -halfW, -halfH, zBack, 1.0F, 1.0F, 0, 0, 1, light);

		// Top edge (normal +Y)
		vertex(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, 0, 1, 0, light);
		vertex(pose, vc, -halfW, halfH, zBack, 0.0F, 0.125F, 0, 1, 0, light);
		vertex(pose, vc, halfW, halfH, zBack, 1.0F, 0.125F, 0, 1, 0, light);
		vertex(pose, vc, halfW, halfH, zFront, 1.0F, 0.0F, 0, 1, 0, light);

		// Bottom edge (normal -Y)
		vertex(pose, vc, -halfW, -halfH, zBack, 0.0F, 0.0F, 0, -1, 0, light);
		vertex(pose, vc, -halfW, -halfH, zFront, 0.0F, 0.125F, 0, -1, 0, light);
		vertex(pose, vc, halfW, -halfH, zFront, 1.0F, 0.125F, 0, -1, 0, light);
		vertex(pose, vc, halfW, -halfH, zBack, 1.0F, 0.0F, 0, -1, 0, light);

		// Viewer's right edge (-X, normal -1, 0, 0)
		vertex(pose, vc, -halfW, -halfH, zFront, 0.0F, 1.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, -halfH, zBack, 0.125F, 1.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, halfH, zBack, 0.125F, 0.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, -1, 0, 0, light);

		// Viewer's left edge (+X, normal +1, 0, 0)
		vertex(pose, vc, halfW, -halfH, zBack, 0.0F, 1.0F, 1, 0, 0, light);
		vertex(pose, vc, halfW, -halfH, zFront, 0.125F, 1.0F, 1, 0, 0, light);
		vertex(pose, vc, halfW, halfH, zFront, 0.125F, 0.0F, 1, 0, 0, light);
		vertex(pose, vc, halfW, halfH, zBack, 0.0F, 0.0F, 1, 0, 0, light);
	}

	/**
	 * Draws a front-facing quad on -Z (facing viewer).
	 * Viewer's LEFT is x1 (+halfW) -> u0; Viewer's RIGHT is x0 (-halfW) -> u1;
	 * TOP is y1 (+halfH) -> v0; BOTTOM is y0 (-halfH) -> v1.
	 * Counter-clockwise winding viewed from -Z -> normal (0, 0, -1).
	 */
	private static void quadOutwardFront(PoseStack.Pose pose, VertexConsumer vc, float x0, float x1, float y0, float y1, float z,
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
		return entity.getFrameStyle().texture();
	}
}
