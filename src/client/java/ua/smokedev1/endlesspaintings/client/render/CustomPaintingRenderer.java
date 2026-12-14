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
import ua.smokedev1.endlesspaintings.client.config.ClientConfig;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;

/**
 * Shared 3-layer modular painting renderer (zero per-frame allocations):
 * - Layer A: Painted canvas (full width x height; flush edge-to-edge for FRAMELESS murals).
 * - Layer B: Thin 3D frame border (real depth, separate front/outer/inner UVs, vanilla face normals).
 * - Layer C: Modular ornament overlay (binary alpha 0/255, micro-Z-offset + entityCutoutNoCullZOffset against z-fighting,
 *            standalone SimpleTexture outside block atlas for zero mipmap halos).
 *
 * IMPORTANT MC 1.21.1 rule: VertexConsumers are acquired and finished strictly sequentially (never two open at once).
 */
public final class CustomPaintingRenderer extends EntityRenderer<CustomPaintingEntity> {
	private static final float HALF_DEPTH = CustomPaintingEntity.DEPTH * 0.5F; // 0.03125f
	private static final ResourceLocation BACKING_TEXTURE = EndlessPaintingsMod.id("textures/entity/painting_frame.png");
	private static final ResourceLocation SOUL_FIRE_GLOW_TEXTURE = EndlessPaintingsMod.id("textures/entity/frames/soul_fire_glow.png");
	private static final ResourceLocation WHITE_FALLBACK_TEXTURE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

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

		// 1. Backplank against wall (+HALF_DEPTH)
		VertexConsumer backVc = buffer.getBuffer(RenderType.entitySolid(BACKING_TEXTURE));
		renderBackplank(pose, backVc, halfW, halfH, HALF_DEPTH, light);
		if (style.isFrameless()) {
			renderFlushEdges(pose, backVc, halfW, halfH, -HALF_DEPTH, HALF_DEPTH, light);
		}

		// 2. Layer A: Painted canvas (full width x height so ornament overlaps canvas and FRAMELESS tiles edge-to-edge!)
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

		// 3. Layer B (Thin 3D Border) & Layer C (Modular Ornament Overlay) — omitted entirely for FRAMELESS!
		if (!style.isFrameless()) {
			ClientConfig.OrnamentOverlapMode overlapMode = EndlessPaintingsClient.getClientConfig().ornamentOverlap();
			int animFrame = style.animationFrameCount() > 1
					? (int) ((entity.level().getGameTime() / 6L) % style.animationFrameCount())
					: 0;
			ResourceLocation sheet = FrameTextureRegistry.resolveSheetOrNull(style, animFrame);
			FrameGeometryCache.CachedFrameMesh mesh = FrameGeometryCache.get(wBlocks, hBlocks, overlapMode);

			if (sheet != null) {
				// Layer B: Thin 3D frame border (always uses vanilla lighting — NEVER flickers!)
				VertexConsumer borderVc = buffer.getBuffer(RenderType.entitySolid(sheet));
				emitQuads(pose, borderVc, mesh.borderQuads(), 255, 255, 255, light);

				// Layer C: Modular ornament overlay (binary alpha cutout + view Z-offset against z-fighting)
				if (mesh.ornamentQuadCount() > 0) {
					int ornLight = (style == FrameStyle.CRIMSON) ? boostBlockLight(light, 11) : light;
					VertexConsumer ornVc = buffer.getBuffer(RenderType.entityCutoutNoCullZOffset(sheet));
					emitQuads(pose, ornVc, mesh.ornamentQuads(), 255, 255, 255, ornLight);

					// Dedicated emissive/color-shifting glow masks (bezel stays 100% rock-solid!)
					ResourceLocation glowTex = style.glowTexture(animFrame);
					if (glowTex != null) {
						double t = entity.level().getGameTime() + partialTick;
						int r = 255, g = 255, b = 255;
						int glowLight = light;
						switch (style) {
							case SOUL_FIRE -> {
								double w = 0.5 + 0.5 * Math.sin(t * 0.055);
								r = (int) Math.round(160 + 95 * w);
								g = (int) Math.round(215 + 40 * w);
								b = (int) Math.round(225 + 30 * w);
								glowLight = boostBlockLight(light, (int) Math.round(8 + 7 * w));
							}
							case END_CHORUS -> {
								double w = 0.5 + 0.5 * Math.sin(t * 0.048);
								r = (int) Math.round(195 + 60 * w);
								g = (int) Math.round(150 + 75 * w);
								b = (int) Math.round(215 + 40 * w);
								glowLight = boostBlockLight(light, (int) Math.round(7 + 7 * w));
							}
							case END_CRYSTAL -> {
								double w = 0.5 + 0.5 * Math.sin(t * 0.062);
								r = (int) Math.round(210 + 45 * w);
								g = (int) Math.round(145 + 100 * w);
								b = (int) Math.round(200 + 55 * w);
								glowLight = boostBlockLight(light, (int) Math.round(9 + 6 * w));
							}
							case PRISMARINE -> {
								// Smooth vanilla-like ocean prismarine hue shift (aquamarine -> seafoam -> ocean blue)
								double w1 = 0.5 + 0.5 * Math.sin(t * 0.032);
								double w2 = 0.5 + 0.5 * Math.sin(t * 0.032 + 2.094);
								r = (int) Math.round(150 + 55 * w1);
								g = (int) Math.round(210 + 45 * (1.0 - w2 * 0.5));
								b = (int) Math.round(195 + 60 * w2);
								glowLight = boostBlockLight(light, 11);
							}
							case SCULK -> {
								// Slow deep-dark breathing cyan veins
								double w = 0.5 + 0.5 * Math.sin(t * 0.040);
								r = (int) Math.round(90 + 145 * w);
								g = (int) Math.round(170 + 85 * w);
								b = (int) Math.round(180 + 75 * w);
								glowLight = boostBlockLight(light, (int) Math.round(4 + 11 * w));
							}
							case FESTIVE_GARLAND -> {
								// Cozy warm fairy-bulb holiday twinkle
								double w = 0.5 + 0.5 * Math.sin(t * 0.070);
								r = (int) Math.round(225 + 30 * w);
								g = (int) Math.round(195 + 55 * w);
								b = (int) Math.round(160 + 65 * w);
								glowLight = boostBlockLight(light, (int) Math.round(10 + 5 * w));
							}
							case FROST_ICE -> {
								// Crisp winter snowflake crystal shimmer
								double w = 0.5 + 0.5 * Math.sin(t * 0.052);
								r = (int) Math.round(185 + 60 * w);
								g = (int) Math.round(225 + 30 * w);
								b = (int) Math.round(245 + 10 * w);
								glowLight = boostBlockLight(light, (int) Math.round(9 + 6 * w));
							}
							default -> {}
						}
						poseStack.pushPose();
						poseStack.translate(0.0F, 0.0F, -0.0008F);
						VertexConsumer glowVc = buffer.getBuffer(RenderType.entityCutoutNoCullZOffset(glowTex));
						emitQuads(poseStack.last(), glowVc, mesh.ornamentQuads(), r, g, b, glowLight);
						poseStack.popPose();
					}
				}
			} else {
				// Graceful degradation: missing texture renders thin border line in style's fallback color without crashing
				int rgb = style.fallbackRgb();
				int r = (rgb >> 16) & 0xFF;
				int g = (rgb >> 8) & 0xFF;
				int b = rgb & 0xFF;
				VertexConsumer fallbackVc = buffer.getBuffer(RenderType.entitySolid(WHITE_FALLBACK_TEXTURE));
				emitQuads(pose, fallbackVc, mesh.borderQuads(), r, g, b, light);
			}
		}

		poseStack.popPose();
		super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
	}

	private static int boostBlockLight(int packedLight, int minBlockLight) {
		int block = net.minecraft.client.renderer.LightTexture.block(packedLight);
		int sky = net.minecraft.client.renderer.LightTexture.sky(packedLight);
		return net.minecraft.client.renderer.LightTexture.pack(Math.max(block, minBlockLight), sky);
	}

	private static void emitQuads(PoseStack.Pose pose, VertexConsumer vc, float[] quads, int r, int g, int b, int light) {
		int stride = FrameGeometryCache.FLOATS_PER_QUAD;
		for (int i = 0; i < quads.length; i += stride) {
			float nx = quads[i + 20];
			float ny = quads[i + 21];
			float nz = quads[i + 22];
			vertexColored(pose, vc, quads[i], quads[i + 1], quads[i + 2], quads[i + 3], quads[i + 4], nx, ny, nz, r, g, b, light);
			vertexColored(pose, vc, quads[i + 5], quads[i + 6], quads[i + 7], quads[i + 8], quads[i + 9], nx, ny, nz, r, g, b, light);
			vertexColored(pose, vc, quads[i + 10], quads[i + 11], quads[i + 12], quads[i + 13], quads[i + 14], nx, ny, nz, r, g, b, light);
			vertexColored(pose, vc, quads[i + 15], quads[i + 16], quads[i + 17], quads[i + 18], quads[i + 19], nx, ny, nz, r, g, b, light);
		}
	}

	private static void renderFlushEdges(PoseStack.Pose pose, VertexConsumer vc,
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
		// -X
		vertex(pose, vc, -halfW, -halfH, zFront, 0.0F, 1.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, -halfH, zBack, 0.125F, 1.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, halfH, zBack, 0.125F, 0.0F, -1, 0, 0, light);
		vertex(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, -1, 0, 0, light);
		// +X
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
		renderFramedCanvasColored(pose, vc, innerW, innerH, z, tex, fitMode, cu0, cv0, cu1, cv1, 255, 255, 255, light);
	}

	private static void renderFramedCanvasColored(
			PoseStack.Pose pose, VertexConsumer vc, float innerW, float innerH, float z,
			ClientImageManager.ResolvedTexture tex, FitMode fitMode,
			float cu0, float cv0, float cu1, float cv1, int r, int g, int b, int light
	) {
		if (tex.state() != ClientImageManager.State.READY || tex.width() <= 0 || tex.height() <= 0) {
			quadOutwardColored(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, 0.0F, 1.0F, 0.0F, 1.0F, r, g, b, light);
			return;
		}
		float boxAspect = innerW / innerH;
		float subW = Math.max(1.0F, tex.width() * (cu1 - cu0));
		float subH = Math.max(1.0F, tex.height() * (cv1 - cv0));
		float imgAspect = subW / subH;

		if (fitMode == FitMode.STRETCH) {
			quadOutwardColored(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, cu0, cu1, cv0, cv1, r, g, b, light);
		} else if (fitMode == FitMode.CONTAIN) {
			float drawW = innerW, drawH = innerH;
			if (imgAspect > boxAspect) drawH = innerW / imgAspect;
			else drawW = innerH * imgAspect;
			quadOutwardColored(pose, vc, -drawW * 0.5F, drawW * 0.5F, -drawH * 0.5F, drawH * 0.5F, z, cu0, cu1, cv0, cv1, r, g, b, light);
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
			quadOutwardColored(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, u0, u1, v0, v1, r, g, b, light);
		}
	}

	private static void quadOutward(PoseStack.Pose pose, VertexConsumer vc, float x0, float x1, float y0, float y1, float z,
									float u0, float u1, float v0, float v1, int light) {
		quadOutwardColored(pose, vc, x0, x1, y0, y1, z, u0, u1, v0, v1, 255, 255, 255, light);
	}

	private static void quadOutwardColored(PoseStack.Pose pose, VertexConsumer vc, float x0, float x1, float y0, float y1, float z,
										   float u0, float u1, float v0, float v1, int r, int g, int b, int light) {
		vertexColored(pose, vc, x0, y0, z, u1, v1, 0, 0, -1, r, g, b, light);
		vertexColored(pose, vc, x0, y1, z, u1, v0, 0, 0, -1, r, g, b, light);
		vertexColored(pose, vc, x1, y1, z, u0, v0, 0, 0, -1, r, g, b, light);
		vertexColored(pose, vc, x1, y0, z, u0, v1, 0, 0, -1, r, g, b, light);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z,
							   float u, float v, float nx, float ny, float nz, int light) {
		vertexColored(pose, vc, x, y, z, u, v, nx, ny, nz, 255, 255, 255, light);
	}

	private static void vertexColored(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z,
									  float u, float v, float nx, float ny, float nz, int r, int g, int b, int light) {
		vc.addVertex(pose, x, y, z)
				.setColor(r, g, b, 255)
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
