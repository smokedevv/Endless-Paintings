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
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;

/**
 * Renders CustomPaintingEntity on walls with:
 * - REAL 3D extruded baroque frame bars + carved corner medallions that protrude IN FRONT OF
 *   and overlap the canvas edges like a real gallery frame!
 * - Per-block tiled moulding strip UVs (ZERO texture stretching on 2x2, 3x2, 4x3, 4x4 paintings!)
 * - Front canvas facing outward (-Z after 180 - yRot), left-to-right UVs (never mirrored)
 * - Vanilla block/sky light sampled in front of the painting.
 */
public final class CustomPaintingRenderer extends EntityRenderer<CustomPaintingEntity> {
	private static final float HALF_DEPTH = CustomPaintingEntity.DEPTH * 0.5F; // 0.03125f
	private static final float FRAME_BORDER = 0.092F;        // width of 3D moulding bar
	private static final float FRAME_OVERHANG = 0.034F;      // refined 3D depth protruding in front of canvas
	private static final float CORNER_EXTRA_RELIEF = 0.004F; // subtle proud corner relief
	// Clean solid beveled moulding band in strip/corner textures (avoids stretching ornate front filigree onto sides)
	private static final float SIDE_V0 = 0.35F;
	private static final float SIDE_V1 = 0.65F;

	public CustomPaintingRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public void render(CustomPaintingEntity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		poseStack.pushPose();
		Direction dir = entity.getDirection();
		// Matches vanilla PaintingRenderer: -Z points OUTWARD toward viewer, +Z into wall, +X is viewer's left, -X is viewer's right.
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - dir.toYRot()));

		int wBlocks = entity.getWidthBlocks();
		int hBlocks = entity.getHeightBlocks();
		float width = wBlocks;
		float height = hBlocks;
		float halfW = width * 0.5F;
		float halfH = height * 0.5F;

		int light = LevelRenderer.getLightColor(entity.level(), entity.getPos());
		PoseStack.Pose pose = poseStack.last();
		FrameStyle style = entity.getFrameStyle();

		// 1. Solid backplank against wall (+HALF_DEPTH)
		VertexConsumer backVc = buffer.getBuffer(RenderType.entitySolid(style.texture()));
		renderBackplank(pose, backVc, halfW, halfH, HALF_DEPTH, light);

		// 2. Painted canvas recessed slightly inside the 3D frame (z = -HALF_DEPTH), overlapped by frame bars!
		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(entity.getPaintingHash());
		float canvasW = Math.max(0.1F, width - FRAME_BORDER * 1.85F);
		float canvasH = Math.max(0.1F, height - FRAME_BORDER * 1.85F);
		float zCanvas = -HALF_DEPTH;

		if (resolved.state() == ClientImageManager.State.READY && entity.getFitMode() == FitMode.CONTAIN) {
			VertexConsumer linenVc = buffer.getBuffer(RenderType.entitySolid(ClientImageManager.PLACEHOLDER_LOADING));
			quadOutward(pose, linenVc, -canvasW * 0.5F, canvasW * 0.5F, -canvasH * 0.5F, canvasH * 0.5F,
					zCanvas + 0.001F, 0.05F, 0.15F, 0.05F, 0.15F, light);
		}

		VertexConsumer canvasVc = buffer.getBuffer(RenderType.entitySolid(resolved.location()));
		var pData = entity.getPaintingData();
		renderFramedCanvas(pose, canvasVc, canvasW, canvasH, zCanvas, resolved, entity.getFitMode(),
				pData.cropU0(), pData.cropV0(), pData.cropU1(), pData.cropV1(), light);

		// 3. REAL 3D extruded moulding bars tiled cleanly per block (ZERO stretching!)
		float zFront = -HALF_DEPTH - FRAME_OVERHANG;
		float zBack = HALF_DEPTH;
		VertexConsumer stripVc = buffer.getBuffer(RenderType.entitySolid(style.stripTexture()));
		renderTiled3DFrameBars(pose, stripVc, halfW, halfH, wBlocks, hBlocks, zFront, zBack, light);

		// 4. 4 carved 3D corner medallion blocks sitting slightly proud of the bars
		VertexConsumer cornerVc = buffer.getBuffer(RenderType.entitySolid(style.cornerTexture()));
		render3DCorners(pose, cornerVc, halfW, halfH, zFront - CORNER_EXTRA_RELIEF, zBack, light);

		poseStack.popPose();
		super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
	}

	/**
	 * Renders 4 real 3D extruded moulding bars (Top, Bottom, Left, Right) in 1-block tiled segments
	 * so ornate filigree repeats crisply on any painting size (1x1 up to 4x4) with zero stretching.
	 */
	private static void renderTiled3DFrameBars(
			PoseStack.Pose pose, VertexConsumer vc,
			float halfW, float halfH, int wBlocks, int hBlocks,
			float zFront, float zBack, int light
	) {
		float b = FRAME_BORDER;
		float innerLeft = -halfW + b;
		float innerRight = halfW - b;
		float innerBottom = -halfH + b;
		float innerTop = halfH - b;

		// Top & bottom horizontal bars tiled in wBlocks segments
		float segW = (innerRight - innerLeft) / wBlocks;
		for (int i = 0; i < wBlocks; i++) {
			float x0 = innerLeft + i * segW;
			float x1 = x0 + segW;
			// Top bar (outer edge at +halfH, inner edge at innerTop -> v=0 outer, v=1 inner)
			drawHorizontalBar3D(pose, vc, x0, x1, innerTop, halfH, zFront, zBack, false, light);
			// Bottom bar (outer edge at -halfH, inner edge at innerBottom -> flip v so outer outline is at bottom)
			drawHorizontalBar3D(pose, vc, x0, x1, -halfH, innerBottom, zFront, zBack, true, light);
		}

		// Left (+X) & right (-X) vertical bars tiled in hBlocks segments
		float segH = (innerTop - innerBottom) / hBlocks;
		for (int i = 0; i < hBlocks; i++) {
			float y0 = innerBottom + i * segH;
			float y1 = y0 + segH;
			// Viewer's right bar (-halfW .. innerLeft)
			drawVerticalBar3D(pose, vc, -halfW, innerLeft, y0, y1, zFront, zBack, false, light);
			// Viewer's left bar (innerRight .. +halfW)
			drawVerticalBar3D(pose, vc, innerRight, halfW, y0, y1, zFront, zBack, true, light);
		}
	}

	private static void drawHorizontalBar3D(PoseStack.Pose pose, VertexConsumer vc,
											float x0, float x1, float y0, float y1,
											float zFront, float zBack, boolean flipV, int light) {
		float vTop = flipV ? 1.0F : 0.0F;
		float vBot = flipV ? 0.0F : 1.0F;
		// Front ornate face (-Z)
		quadOutward(pose, vc, x0, x1, y0, y1, zFront, 0.0F, 1.0F, vTop, vBot, light);
		// Top side face (+Y) — clean solid beveled moulding profile
		vertex(pose, vc, x0, y1, zFront, 0.0F, SIDE_V1, 0, 1, 0, light);
		vertex(pose, vc, x0, y1, zBack, 0.0F, SIDE_V0, 0, 1, 0, light);
		vertex(pose, vc, x1, y1, zBack, 1.0F, SIDE_V0, 0, 1, 0, light);
		vertex(pose, vc, x1, y1, zFront, 1.0F, SIDE_V1, 0, 1, 0, light);
		// Bottom side face (-Y — clean inner rabbet overlapping canvas)
		vertex(pose, vc, x0, y0, zBack, 0.0F, SIDE_V0, 0, -1, 0, light);
		vertex(pose, vc, x0, y0, zFront, 0.0F, SIDE_V1, 0, -1, 0, light);
		vertex(pose, vc, x1, y0, zFront, 1.0F, SIDE_V1, 0, -1, 0, light);
		vertex(pose, vc, x1, y0, zBack, 1.0F, SIDE_V0, 0, -1, 0, light);
	}

	private static void drawVerticalBar3D(PoseStack.Pose pose, VertexConsumer vc,
										  float x0, float x1, float y0, float y1,
										  float zFront, float zBack, boolean flipOuter, int light) {
		// Rotated UVs: strip X runs along vertical Y (0..1), strip Y runs across bar thickness (outer=0 -> inner=1)
		float vLeft = flipOuter ? 0.0F : 1.0F;  // x1 is viewer's left
		float vRight = flipOuter ? 1.0F : 0.0F; // x0 is viewer's right
		// Front ornate face (-Z)
		vertex(pose, vc, x0, y0, zFront, 1.0F, vRight, 0, 0, -1, light);
		vertex(pose, vc, x0, y1, zFront, 0.0F, vRight, 0, 0, -1, light);
		vertex(pose, vc, x1, y1, zFront, 0.0F, vLeft, 0, 0, -1, light);
		vertex(pose, vc, x1, y0, zFront, 1.0F, vLeft, 0, 0, -1, light);
		// -X side face — clean solid moulding profile
		vertex(pose, vc, x0, y0, zFront, 1.0F, SIDE_V1, -1, 0, 0, light);
		vertex(pose, vc, x0, y0, zBack, 1.0F, SIDE_V0, -1, 0, 0, light);
		vertex(pose, vc, x0, y1, zBack, 0.0F, SIDE_V0, -1, 0, 0, light);
		vertex(pose, vc, x0, y1, zFront, 0.0F, SIDE_V1, -1, 0, 0, light);
		// +X side face — clean solid moulding profile
		vertex(pose, vc, x1, y0, zBack, 1.0F, SIDE_V0, 1, 0, 0, light);
		vertex(pose, vc, x1, y0, zFront, 1.0F, SIDE_V1, 1, 0, 0, light);
		vertex(pose, vc, x1, y1, zFront, 0.0F, SIDE_V1, 1, 0, 0, light);
		vertex(pose, vc, x1, y1, zBack, 0.0F, SIDE_V0, 1, 0, 0, light);
	}

	private static void render3DCorners(PoseStack.Pose pose, VertexConsumer vc, float halfW, float halfH, float zFront, float zBack, int light) {
		float b = FRAME_BORDER + 0.003F;
		drawBox3D(pose, vc, -halfW, -halfW + b, halfH - b, halfH, zFront, zBack, light);
		drawBox3D(pose, vc, halfW - b, halfW, halfH - b, halfH, zFront, zBack, light);
		drawBox3D(pose, vc, -halfW, -halfW + b, -halfH, -halfH + b, zFront, zBack, light);
		drawBox3D(pose, vc, halfW - b, halfW, -halfH, -halfH + b, zFront, zBack, light);
	}

	private static void drawBox3D(PoseStack.Pose pose, VertexConsumer vc, float x0, float x1, float y0, float y1, float zFront, float zBack, int light) {
		// Front carved medallion face
		quadOutward(pose, vc, x0, x1, y0, y1, zFront, 0.0F, 1.0F, 0.0F, 1.0F, light);
		// Clean solid material sides (sampled from corner bevel band 0.30..0.42 — zero stretched filigree!)
		float u0 = 0.30F, u1 = 0.42F, v0 = 0.30F, v1 = 0.42F;
		// Top
		vertex(pose, vc, x0, y1, zFront, u0, v0, 0, 1, 0, light);
		vertex(pose, vc, x0, y1, zBack, u0, v1, 0, 1, 0, light);
		vertex(pose, vc, x1, y1, zBack, u1, v1, 0, 1, 0, light);
		vertex(pose, vc, x1, y1, zFront, u1, v0, 0, 1, 0, light);
		// Bottom
		vertex(pose, vc, x0, y0, zBack, u0, v0, 0, -1, 0, light);
		vertex(pose, vc, x0, y0, zFront, u0, v1, 0, -1, 0, light);
		vertex(pose, vc, x1, y0, zFront, u1, v1, 0, -1, 0, light);
		vertex(pose, vc, x1, y0, zBack, u1, v0, 0, -1, 0, light);
		// -X
		vertex(pose, vc, x0, y0, zFront, u0, v1, -1, 0, 0, light);
		vertex(pose, vc, x0, y0, zBack, u1, v1, -1, 0, 0, light);
		vertex(pose, vc, x0, y1, zBack, u1, v0, -1, 0, 0, light);
		vertex(pose, vc, x0, y1, zFront, u0, v0, -1, 0, 0, light);
		// +X
		vertex(pose, vc, x1, y0, zBack, u0, v1, 1, 0, 0, light);
		vertex(pose, vc, x1, y0, zFront, u1, v1, 1, 0, 0, light);
		vertex(pose, vc, x1, y1, zFront, u1, v0, 1, 0, 0, light);
		vertex(pose, vc, x1, y1, zBack, u0, v0, 1, 0, 0, light);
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
		return entity.getFrameStyle().texture();
	}
}
