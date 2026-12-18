package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ua.smokedev1.endlesspaintings.block.EaselBlock;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;

/**
 * Draws a crisp, zero-lag custom 3D wireframe outline matching the full Atelier Easel
 * (including the true -22.5 deg slanted tripod leg, ajar drawer, palette, and props),
 * while keeping {@link EaselBlock}'s VoxelShape lightweight for fast raycasts and zero FPS drop.
 */
public final class EaselOutlineRenderer {
	private static final float U = 1.0F / 16.0F;

	private EaselOutlineRenderer() {
	}

	public static void register() {
		WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hitResult) -> {
			if (!(hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
				return true;
			}
			Level level = context.world();
			if (level == null) {
				return true;
			}
			BlockPos pos = bhr.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (!state.is(ModBlocks.EASEL)) {
				return true;
			}
			if (context.matrixStack() == null || context.consumers() == null) {
				return false;
			}

			BlockPos basePos = state.hasProperty(EaselBlock.HALF) && state.getValue(EaselBlock.HALF) == DoubleBlockHalf.UPPER
					? pos.below()
					: pos;
			Direction facing = state.hasProperty(EaselBlock.FACING) ? state.getValue(EaselBlock.FACING) : Direction.NORTH;

			PoseStack poseStack = context.matrixStack();
			Vec3 cam = context.camera().getPosition();
			VertexConsumer vc = context.consumers().getBuffer(RenderType.lines());

			poseStack.pushPose();
			poseStack.translate(basePos.getX() + 0.5 - cam.x, basePos.getY() - cam.y, basePos.getZ() + 0.5 - cam.z);
			poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));
			poseStack.translate(-0.5, 0.0, -0.5);

			// Stepped sled feet + brass shoes
			box(poseStack, vc, 2.0, 0.0, 2.2, 4.9, 1.7, 8.5);
			box(poseStack, vc, 11.1, 0.0, 2.2, 14.0, 1.7, 8.5);

			// Twin front uprights (full 2-block height up to crown)
			box(poseStack, vc, 2.7, 1.7, 4.6, 4.25, 26.4, 6.2);
			box(poseStack, vc, 11.75, 1.7, 4.6, 13.3, 26.4, 6.2);

			// Lower crossbar, draped linen cloth & center mast
			box(poseStack, vc, 4.25, 3.1, 4.85, 11.75, 4.4, 5.95);
			box(poseStack, vc, 4.6, 1.5, 4.62, 6.5, 4.7, 6.18);
			box(poseStack, vc, 7.15, 4.4, 4.7, 8.85, 29.8, 6.35);

			// Under-shelf cabinet + closed right drawer + ajar left drawer
			box(poseStack, vc, 3.0, 7.3, 2.55, 13.0, 11.7, 6.1);
			box(poseStack, vc, 8.35, 8.95, 1.92, 11.45, 11.2, 2.7);
			box(poseStack, vc, 4.5, 8.95, 0.45, 7.7, 11.2, 2.7);

			// Molded paint shelf + front lip + ceramic brush jar + oil paint tubes
			box(poseStack, vc, 0.65, 11.7, 1.35, 15.35, 13.5, 6.8);
			box(poseStack, vc, 0.65, 13.5, 1.35, 15.35, 14.2, 2.1);
			box(poseStack, vc, 12.6, 13.5, 2.0, 14.5, 15.8, 3.5);
			box(poseStack, vc, 1.5, 13.5, 2.15, 4.9, 14.3, 3.45);

			// Hanging artist palette on right upright
			box(poseStack, vc, 13.75, 5.4, 3.9, 14.25, 9.6, 7.6);

			// Rear sled foot, brass stay-arm & upper brass hinge
			box(poseStack, vc, 6.75, 0.0, 12.2, 9.25, 1.85, 15.15);
			box(poseStack, vc, 7.65, 3.6, 5.95, 8.35, 4.2, 12.6);
			box(poseStack, vc, 6.85, 18.3, 6.0, 9.15, 20.2, 7.5);

			// True -22.5 deg slanted tripod rear leg (one clean rotated box!)
			poseStack.pushPose();
			poseStack.translate(8.0 * U, 0.8 * U, 13.8 * U);
			poseStack.mulPose(Axis.XP.rotationDegrees(-22.5F));
			poseStack.translate(-8.0 * U, -0.8 * U, -13.8 * U);
			box(poseStack, vc, 7.25, 0.8, 13.1, 8.75, 20.6, 14.5);
			poseStack.popPose();

			// Upper crown header, cornice, top clamp + wingnut & turned finial
			box(poseStack, vc, 1.4, 25.6, 4.45, 14.6, 27.45, 6.75);
			box(poseStack, vc, 6.1, 27.45, 4.5, 9.9, 28.95, 6.75);
			box(poseStack, vc, 6.8, 27.7, 6.75, 9.2, 28.7, 8.2);
			box(poseStack, vc, 6.75, 29.8, 4.8, 9.25, 31.75, 6.55);

			poseStack.popPose();
			return false;
		});
	}

	private static void box(PoseStack poseStack, VertexConsumer vc, double x0, double y0, double z0, double x1, double y1, double z1) {
		LevelRenderer.renderLineBox(poseStack, vc, x0 * U, y0 * U, z0 * U, x1 * U, y1 * U, z1 * U, 0.0F, 0.0F, 0.0F, 0.4F);
	}
}
