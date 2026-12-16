package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.EaselBlock;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

/**
 * Renders the currently loaded Blank Canvas or Custom Painting standing physically
 * on the wooden shelf of the 2-block EaselBlock.
 */
public final class EaselBlockEntityRenderer implements BlockEntityRenderer<EaselBlockEntity> {
	private static final ResourceLocation FRAME_TEXTURE = EndlessPaintingsMod.id("textures/entity/painting_frame.png");
	private static final ResourceLocation BLANK_LINEN_TEXTURE = EndlessPaintingsMod.id("textures/item/blank_canvas.png");

	private static final float MAX_CANVAS_W = 0.78F;
	private static final float MAX_CANVAS_H = 0.84F;
	private static final float CANVAS_THICKNESS = 0.045F;
	private static final float FRAME_BORDER = 0.045F;
	private static final float SHELF_TOP_Y = 13.6F / 16.0F; // Rests right on paint_shelf (y=13.5)

	public EaselBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(EaselBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay) {
		BlockState state = be.getBlockState();
		if (state.hasProperty(EaselBlock.HALF) && state.getValue(EaselBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) {
			return;
		}
		ItemStack displayed = be.getDisplayedStack();
		if (displayed.isEmpty()) {
			return;
		}
		boolean isPainted = displayed.is(ModItems.CUSTOM_PAINTING);
		boolean isBlank = displayed.is(ModItems.BLANK_CANVAS) || displayed.is(ModItems.UNFINISHED_PAINTING);
		if (!isPainted && !isBlank) {
			return;
		}

		// Privacy check: unauthorized viewers NEVER see WIP sketches or finished art on a private/trusted easel!
		var mc = net.minecraft.client.Minecraft.getInstance();
		boolean canSeeArt = mc.player != null && be.canViewerSeeArtwork(mc.player.getUUID(), mc.player.hasPermissions(2));
		var draft = canSeeArt ? EndlessPaintingsClient.getDraftCache().get(be.getBlockPos()) : null;

		if (canSeeArt && needsServerSync(displayed, isPainted, draft, be)) {
			requestSync(be);
		}

		Direction facing = state.hasProperty(EaselBlock.FACING) ? state.getValue(EaselBlock.FACING) : Direction.NORTH;

		float maxSpan = 0.50F;
		float aspect = 1.0F;
		PaintingData data = null;
		if (isPainted && canSeeArt) {
			data = displayed.get(ModDataComponents.PAINTING_DATA);
			if (data != null && !data.hasValidHash()) {
				// Non-public easel: the shared sync omits the hash; authorized viewers receive it separately
				String privateHash = EndlessPaintingsClient.getDraftCache().getArtworkHash(be.getBlockPos());
				data = privateHash != null ? data.withHash(privateHash) : null;
			}
			if (data != null) {
				maxSpan = easelMaxSpanForBlocks(Math.max(data.widthBlocks(), data.heightBlocks()));
				aspect = (float) Math.max(1, data.widthBlocks()) / (float) Math.max(1, data.heightBlocks());
			}
		} else if (draft != null) {
			maxSpan = easelMaxSpanForBlocks(Math.max(draft.size().width(), draft.size().height()));
			if (draft.width() > 0 && draft.height() > 0) {
				aspect = (float) draft.width() / (float) draft.height();
			} else {
				aspect = (float) Math.max(1, draft.size().width()) / (float) Math.max(1, draft.size().height());
			}
		} else if (displayed.is(ModItems.UNFINISHED_PAINTING)) {
			PaintingData wip = displayed.get(ModDataComponents.PAINTING_DATA);
			if (wip != null) {
				maxSpan = easelMaxSpanForBlocks(Math.max(wip.widthBlocks(), wip.heightBlocks()));
				aspect = (float) Math.max(1, wip.widthBlocks()) / (float) Math.max(1, wip.heightBlocks());
			}
		}

		aspect = Math.max(0.25F, Math.min(4.0F, aspect));
		float maxInner = Math.max(0.16F, maxSpan - FRAME_BORDER * 2.0F);
		float innerWCalc = aspect >= 1.0F ? maxInner : maxInner * aspect;
		float innerHCalc = aspect >= 1.0F ? maxInner / aspect : maxInner;
		float w = innerWCalc + FRAME_BORDER * 2.0F;
		float h = innerHCalc + FRAME_BORDER * 2.0F;

		int light = be.getLevel() != null
				? LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above())
				: packedLight;

		poseStack.pushPose();
		// Move to center of block horizontally, then rotate to match Easel FACING (model faces NORTH = -Z)
		poseStack.translate(0.5, 0.0, 0.5);
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));

		// Position canvas resting on the shelf (y = SHELF_TOP_Y) cleanly in front of uprights & top clamp
		float halfW = w * 0.5F;
		float halfH = h * 0.5F;
		poseStack.translate(0.0, SHELF_TOP_Y + halfH, -0.245);

		PoseStack.Pose pose = poseStack.last();
		float halfD = CANVAS_THICKNESS * 0.5F;

		// 1. Frame / stretcher box
		VertexConsumer frameVc = buffer.getBuffer(RenderType.entitySolid(FRAME_TEXTURE));
		renderFrameBox(pose, frameVc, halfW, halfH, halfD, light);

		// 2. Front surface (outward -Z facing the artist)
		float innerW = Math.max(0.1F, w - FRAME_BORDER * 2.0F);
		float innerH = Math.max(0.1F, h - FRAME_BORDER * 2.0F);
		float zSurface = -halfD - 0.002F;

		if (!canSeeArt || (isBlank && draft == null) || (isPainted && data == null)) {
			VertexConsumer blankVc = buffer.getBuffer(RenderType.entitySolid(BLANK_LINEN_TEXTURE));
			// Crop inner linen region of blank_canvas.png (pixels 3..13 of 16)
			quadOutward(pose, blankVc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, zSurface,
					0.20F, 0.80F, 0.20F, 0.80F, light);
		} else if (isBlank && draft != null) {
			VertexConsumer draftVc = buffer.getBuffer(RenderType.entitySolid(draft.textureId()));
			quadOutward(pose, draftVc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, zSurface,
					0.0F, 1.0F, 0.0F, 1.0F, light);
		} else {
			ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(data.hash());
			if (resolved.state() == ClientImageManager.State.READY && data.fitMode() == FitMode.CONTAIN) {
				VertexConsumer linenVc = buffer.getBuffer(RenderType.entitySolid(BLANK_LINEN_TEXTURE));
				quadOutward(pose, linenVc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, -halfD - 0.001F,
						0.25F, 0.75F, 0.25F, 0.75F, light);
			}
			VertexConsumer artVc = buffer.getBuffer(RenderType.entitySolid(resolved.location()));
			renderArtQuad(pose, artVc, innerW, innerH, zSurface, resolved, data.fitMode(),
					data.cropU0(), data.cropV0(), data.cropU1(), data.cropV1(), light);
		}

		poseStack.popPose();
	}

	private static void renderArtQuad(PoseStack.Pose pose, VertexConsumer vc, float innerW, float innerH, float z,
									  ClientImageManager.ResolvedTexture tex, FitMode fitMode,
									  float cu0, float cv0, float cu1, float cv1, int light) {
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
			float dw = innerW, dh = innerH;
			if (imgAspect > boxAspect) dh = innerW / imgAspect;
			else dw = innerH * imgAspect;
			quadOutward(pose, vc, -dw * 0.5F, dw * 0.5F, -dh * 0.5F, dh * 0.5F, z, cu0, cu1, cv0, cv1, light);
		} else {
			float u0 = cu0, u1 = cu1, v0 = cv0, v1 = cv1;
			if (imgAspect > boxAspect) {
				float keep = boxAspect / imgAspect;
				float trim = (cu1 - cu0) * (1.0F - keep) * 0.5F;
				u0 = cu0 + trim;
				u1 = cu1 - trim;
			} else {
				float keep = imgAspect / boxAspect;
				float trim = (cv1 - cv0) * (1.0F - keep) * 0.5F;
				v0 = cv0 + trim;
				v1 = cv1 - trim;
			}
			quadOutward(pose, vc, -innerW * 0.5F, innerW * 0.5F, -innerH * 0.5F, innerH * 0.5F, z, u0, u1, v0, v1, light);
		}
	}

	private static void renderFrameBox(PoseStack.Pose pose, VertexConsumer vc, float halfW, float halfH, float halfD, int light) {
		float zFront = -halfD;
		float zBack = halfD;
		quadOutward(pose, vc, -halfW, halfW, -halfH, halfH, zFront, 0.0F, 1.0F, 0.0F, 1.0F, light);
		// Back
		v(pose, vc, halfW, -halfH, zBack, 0.0F, 1.0F, 0, 0, 1, light);
		v(pose, vc, halfW, halfH, zBack, 0.0F, 0.0F, 0, 0, 1, light);
		v(pose, vc, -halfW, halfH, zBack, 1.0F, 0.0F, 0, 0, 1, light);
		v(pose, vc, -halfW, -halfH, zBack, 1.0F, 1.0F, 0, 0, 1, light);
		// Top
		v(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, 0, 1, 0, light);
		v(pose, vc, -halfW, halfH, zBack, 0.0F, 0.125F, 0, 1, 0, light);
		v(pose, vc, halfW, halfH, zBack, 1.0F, 0.125F, 0, 1, 0, light);
		v(pose, vc, halfW, halfH, zFront, 1.0F, 0.0F, 0, 1, 0, light);
		// Bottom
		v(pose, vc, -halfW, -halfH, zBack, 0.0F, 0.0F, 0, -1, 0, light);
		v(pose, vc, -halfW, -halfH, zFront, 0.0F, 0.125F, 0, -1, 0, light);
		v(pose, vc, halfW, -halfH, zFront, 1.0F, 0.125F, 0, -1, 0, light);
		v(pose, vc, halfW, -halfH, zBack, 1.0F, 0.0F, 0, -1, 0, light);
		// Right (-X)
		v(pose, vc, -halfW, -halfH, zFront, 0.0F, 1.0F, -1, 0, 0, light);
		v(pose, vc, -halfW, -halfH, zBack, 0.125F, 1.0F, -1, 0, 0, light);
		v(pose, vc, -halfW, halfH, zBack, 0.125F, 0.0F, -1, 0, 0, light);
		v(pose, vc, -halfW, halfH, zFront, 0.0F, 0.0F, -1, 0, 0, light);
		// Left (+X)
		v(pose, vc, halfW, -halfH, zBack, 0.0F, 1.0F, 1, 0, 0, light);
		v(pose, vc, halfW, -halfH, zFront, 0.125F, 1.0F, 1, 0, 0, light);
		v(pose, vc, halfW, halfH, zFront, 0.125F, 0.0F, 1, 0, 0, light);
		v(pose, vc, halfW, halfH, zBack, 0.0F, 0.0F, 1, 0, 0, light);
	}

	/** True when this client is missing data the server sends only on request or on change (e.g. after walking into range). */
	private static boolean needsServerSync(ItemStack displayed, boolean isPainted, @org.jetbrains.annotations.Nullable Object draft, EaselBlockEntity be) {
		if (isPainted) {
			PaintingData pd = displayed.get(ModDataComponents.PAINTING_DATA);
			return pd != null && !pd.hasValidHash() && EndlessPaintingsClient.getDraftCache().getArtworkHash(be.getBlockPos()) == null;
		}
		return displayed.is(ModItems.UNFINISHED_PAINTING) && draft == null;
	}

	private static void requestSync(EaselBlockEntity be) {
		var pos = be.getBlockPos();
		if (EndlessPaintingsClient.getDraftCache().shouldRequest(pos)
				&& net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
				ua.smokedev1.endlesspaintings.network.payload.RequestEaselSyncPayload.TYPE)) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
					new ua.smokedev1.endlesspaintings.network.payload.RequestEaselSyncPayload(pos.immutable()));
		}
	}

	private static float easelMaxSpanForBlocks(int maxBlocks) {
		return switch (maxBlocks) {
			case 1 -> 0.50F;
			case 2 -> 0.78F;
			case 3 -> 1.00F;
			default -> 1.16F;
		};
	}

	private static void quadOutward(PoseStack.Pose pose, VertexConsumer vc, float x0, float x1, float y0, float y1, float z,
									float u0, float u1, float v0, float v1, int light) {
		v(pose, vc, x0, y0, z, u1, v1, 0, 0, -1, light);
		v(pose, vc, x0, y1, z, u1, v0, 0, 0, -1, light);
		v(pose, vc, x1, y1, z, u0, v0, 0, 0, -1, light);
		v(pose, vc, x1, y0, z, u0, v1, 0, 0, -1, light);
	}

	private static void v(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z,
						  float u, float v, float nx, float ny, float nz, int light) {
		vc.addVertex(pose, x, y, z)
				.setColor(255, 255, 255, 255)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, nx, ny, nz);
	}
}
