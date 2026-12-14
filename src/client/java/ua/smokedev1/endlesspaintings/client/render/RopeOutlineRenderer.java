package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ua.smokedev1.endlesspaintings.block.RopeCollisionHelper;
import ua.smokedev1.endlesspaintings.block.VelvetRopeSpanBlock;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;

/**
 * Replaces Minecraft's axis-aligned square VoxelShape wireframe on {@link VelvetRopeSpanBlock}
 * with a sleek 3D curved outline hugging the exact catenary rope (and a snip ring when holding Shears).
 */
public final class RopeOutlineRenderer {
	private static final int SEGMENTS = 12;
	private static final float OUTLINE_RADIUS = RopeGeometry.ROPE_RADIUS + 0.007F;

	private RopeOutlineRenderer() {
	}

	public static void register() {
		WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hitResult) -> {
			if (!(hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
				return true;
			}
			Level level = context.world();
			BlockPos pos = bhr.getBlockPos();
			if (level == null) {
				return true;
			}
			boolean isSpan = level.getBlockState(pos).is(ModBlocks.VELVET_ROPE_SPAN);
			boolean isStanchion = !isSpan && level.getBlockState(pos).is(ModBlocks.VELVET_STANCHION);
			if (!isSpan && !isStanchion) {
				return true;
			}

			Vec3 hitPos = bhr.getLocation();
			BlockPos[] pair = null;
			if (isSpan) {
				pair = VelvetRopeSpanBlock.findNearestConnectedPair(level, pos, hitPos);
			} else if (level.getBlockEntity(pos) instanceof ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity be
					&& !be.getOffsets().isEmpty()) {
				// On a stanchion post, only switch to curved rope outline if aiming at an attached rope stub (outside the post core)
				double dx = Math.abs(hitPos.x - (pos.getX() + 0.5));
				double dz = Math.abs(hitPos.z - (pos.getZ() + 0.5));
				if (dx > 0.21 || dz > 0.21) {
					BlockPos bestOther = null;
					double bestSq = Double.MAX_VALUE;
					for (BlockPos rel : be.getOffsets()) {
						BlockPos other = pos.offset(rel);
						double dSq = RopeCollisionHelper.projectPointOntoRope(pos, other, hitPos).distSq();
						if (dSq < bestSq) {
							bestSq = dSq;
							bestOther = other;
						}
					}
					if (bestOther != null && bestSq < 0.04) {
						pair = new BlockPos[]{pos, bestOther};
					}
				}
			}
			if (pair == null) {
				if (!isStanchion || context.matrixStack() == null || context.consumers() == null) {
					return isStanchion;
				}
				// Draw ONLY the clean brass post outline (never the attached rope stub boxes!)
				PoseStack poseStack = context.matrixStack();
				Vec3 cam = context.camera().getPosition();
				VertexConsumer vc = context.consumers().getBuffer(RenderType.lines());
				poseStack.pushPose();
				poseStack.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
				PoseStack.Pose pose = poseStack.last();
				ua.smokedev1.endlesspaintings.block.VelvetStanchionBlock.POST_SHAPE.forAllEdges((x0, y0, z0, x1, y1, z1) ->
						line(pose, vc, new Vec3(x0, y0, z0), new Vec3(x1, y1, z1), 0.0F, 0.0F, 0.0F, 0.4F));
				poseStack.popPose();
				return false;
			}
			if (context.matrixStack() == null || context.consumers() == null) {
				return false;
			}

			PoseStack poseStack = context.matrixStack();
			Vec3 cam = context.camera().getPosition();
			VertexConsumer vc = context.consumers().getBuffer(RenderType.lines());

			poseStack.pushPose();
			poseStack.translate(-cam.x, -cam.y, -cam.z);
			PoseStack.Pose pose = poseStack.last();

			Vec3[] pts = RopeCollisionHelper.ropeCurve(pair[0], pair[1], SEGMENTS);
			Player player = Minecraft.getInstance().player;
			boolean holdingShears = player != null && player.getMainHandItem().is(Items.SHEARS);
			boolean holdingDye = player != null && player.getMainHandItem().getItem() instanceof DyeItem;

			float r = 0.0F, g = 0.0F, b = 0.0F, a = 0.42F;
			if (holdingShears) {
				r = 0.95F; g = 0.85F; b = 0.35F; a = 0.72F;
			} else if (holdingDye) {
				int rgb = ((DyeItem) player.getMainHandItem().getItem()).getDyeColor().getTextureDiffuseColor();
				r = ((rgb >> 16) & 0xFF) / 255.0F;
				g = ((rgb >> 8) & 0xFF) / 255.0F;
				b = (rgb & 0xFF) / 255.0F;
				a = 0.75F;
			}

			drawCurvedTubeWireframe(pose, vc, pts, OUTLINE_RADIUS, r, g, b, a);

			if (holdingShears) {
				RopeCollisionHelper.RopeProjection proj = RopeCollisionHelper.projectPointOntoRope(pair[0], pair[1], hitPos);
				double tCut = Mth.clamp(proj.t(), 0.05, 0.95);
				Vec3 cA = new Vec3(pair[0].getX() + 0.5, pair[0].getY() + RopeCollisionHelper.ATTACH_Y, pair[0].getZ() + 0.5);
				Vec3 cB = new Vec3(pair[1].getX() + 0.5, pair[1].getY() + RopeCollisionHelper.ATTACH_Y, pair[1].getZ() + 0.5);
				Vec3 wA = RopeCollisionHelper.ringPoint(cA, cB);
				Vec3 wB = RopeCollisionHelper.ringPoint(cB, cA);
				double sag = RopeCollisionHelper.restingSag(wA.distanceTo(wB));
				Vec3 cutPt = RopeCollisionHelper.catenaryPoint(wA, wB, sag, tCut);
				Vec3 tangent = RopeCollisionHelper.catenaryPoint(wA, wB, sag, Math.min(1.0, tCut + 0.02))
						.subtract(RopeCollisionHelper.catenaryPoint(wA, wB, sag, Math.max(0.0, tCut - 0.02)))
						.normalize();
				drawCutRing(pose, vc, cutPt, tangent, OUTLINE_RADIUS + 0.015F);
			}

			poseStack.popPose();
			return false; // Suppress vanilla AABB square boxes completely
		});
	}

	private static void drawCurvedTubeWireframe(PoseStack.Pose pose, VertexConsumer vc, Vec3[] pts, float rad,
												float r, float g, float b, float a) {
		int n = pts.length - 1;
		Vec3[][] rings = new Vec3[n + 1][4];
		for (int i = 0; i <= n; i++) {
			Vec3 tangent = (i == 0) ? pts[1].subtract(pts[0])
					: (i == n) ? pts[n].subtract(pts[n - 1])
					: pts[i + 1].subtract(pts[i - 1]);
			tangent = tangent.lengthSqr() < 1.0E-10 ? new Vec3(1, 0, 0) : tangent.normalize();
			Vec3 worldUp = Math.abs(tangent.y) > 0.96 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
			Vec3 side = tangent.cross(worldUp).normalize().scale(rad);
			Vec3 up = side.cross(tangent).normalize().scale(rad);
			rings[i][0] = pts[i].add(side).add(up);
			rings[i][1] = pts[i].subtract(side).add(up);
			rings[i][2] = pts[i].subtract(side).subtract(up);
			rings[i][3] = pts[i].add(side).subtract(up);
		}
		for (int i = 0; i < n; i++) {
			for (int k = 0; k < 4; k++) {
				line(pose, vc, rings[i][k], rings[i + 1][k], r, g, b, a);
			}
		}
	}

	private static void drawCutRing(PoseStack.Pose pose, VertexConsumer vc, Vec3 center, Vec3 tangent, float rad) {
		Vec3 worldUp = Math.abs(tangent.y) > 0.96 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 side = tangent.cross(worldUp).normalize().scale(rad);
		Vec3 up = side.cross(tangent).normalize().scale(rad);
		int steps = 8;
		Vec3 prev = null;
		Vec3 first = null;
		for (int i = 0; i < steps; i++) {
			double ang = (2.0 * Math.PI * i) / steps;
			Vec3 p = center.add(side.scale(Math.cos(ang))).add(up.scale(Math.sin(ang)));
			if (prev != null) {
				line(pose, vc, prev, p, 1.0F, 0.25F, 0.25F, 0.95F);
			} else {
				first = p;
			}
			prev = p;
		}
		if (prev != null && first != null) {
			line(pose, vc, prev, first, 1.0F, 0.25F, 0.25F, 0.95F);
		}
	}

	private static void line(PoseStack.Pose pose, VertexConsumer vc, Vec3 p0, Vec3 p1,
							 float r, float g, float b, float a) {
		Vec3 d = p1.subtract(p0);
		double len = d.length();
		float nx = len > 1.0E-6 ? (float) (d.x / len) : 0.0F;
		float ny = len > 1.0E-6 ? (float) (d.y / len) : 1.0F;
		float nz = len > 1.0E-6 ? (float) (d.z / len) : 0.0F;
		vc.addVertex(pose, (float) p0.x, (float) p0.y, (float) p0.z).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) p1.x, (float) p1.y, (float) p1.z).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
	}
}
