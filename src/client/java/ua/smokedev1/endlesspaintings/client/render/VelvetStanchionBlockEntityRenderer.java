package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;

import java.util.List;
import java.util.UUID;

/**
 * Renders draped velvet ropes (tinted with their dye colour) between connected stanchions,
 * plus the live rope stretching from a stanchion into the hand of the player pulling it.
 */
public final class VelvetStanchionBlockEntityRenderer implements BlockEntityRenderer<VelvetStanchionBlockEntity> {
	public static final double ATTACH_Y = 0.8125;
	public static final double POST_RING_OFFSET = 0.095;
	private static final int SEGMENTS = 10;

	public VelvetStanchionBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public boolean shouldRenderOffScreen(VelvetStanchionBlockEntity be) {
		return !be.getOffsets().isEmpty() || be.getPullingPlayerUuid() != null;
	}

	@Override
	public int getViewDistance() {
		return 96;
	}

	/** Attach point on the brass collar of a post, nudged toward {@code toward} (both local coords). */
	public static Vec3 ringPoint(Vec3 postCenterAttach, Vec3 toward) {
		Vec3 h = new Vec3(toward.x - postCenterAttach.x, 0.0, toward.z - postCenterAttach.z);
		double len = h.length();
		return len > 1.0E-4 ? postCenterAttach.add(h.scale(POST_RING_OFFSET / len)) : postCenterAttach;
	}

	public static double restingSag(double spanLen) {
		return Math.min(0.36, 0.09 + 0.058 * spanLen);
	}

	@Override
	public void render(VelvetStanchionBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay) {
		Level level = be.getLevel();
		if (level == null) return;
		List<BlockPos> offsets = be.getOffsets();
		UUID pullingUuid = be.getPullingPlayerUuid();
		if (offsets.isEmpty() && pullingUuid == null) return;

		BlockPos originPos = be.getBlockPos();
		Vec3 origin = Vec3.atLowerCornerOf(originPos);
		VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(RopeGeometry.TEXTURE));
		PoseStack.Pose pose = poseStack.last();
		Vec3 center = new Vec3(0.5, ATTACH_Y, 0.5);

		for (int i = 0; i < offsets.size(); i++) {
			BlockPos rel = offsets.get(i);
			if (!VelvetStanchionBlockEntity.isCanonicalOwner(rel)) continue;
			BlockPos targetPos = originPos.offset(rel);
			if (!level.isLoaded(targetPos) || !level.getBlockState(targetPos).is(ModBlocks.VELVET_STANCHION)) continue;

			Vec3 otherCenter = new Vec3(rel.getX() + 0.5, rel.getY() + ATTACH_Y, rel.getZ() + 0.5);
			Vec3 pStart = ringPoint(center, otherCenter);
			Vec3 pEnd = ringPoint(otherCenter, center);
			Vec3[] pts = RopeGeometry.catenary(pStart, pEnd, restingSag(pStart.distanceTo(pEnd)), SEGMENTS);
			int rgb = VelvetStanchionBlockEntity.rgbFor(be.getConnectionColor(i));
			RopeGeometry.drawRope(level, origin, pose, vc, pts, rgb, true, true);
		}

		if (pullingUuid != null) {
			Player puller = level.getPlayerByUUID(pullingUuid);
			if (puller != null && puller.isAlive()) {
				Vec3 pEnd = computePlayerHandWorldPos(puller, partialTick).subtract(origin);
				Vec3 pStart = ringPoint(center, pEnd);
				double dist = pStart.distanceTo(pEnd);
				double tension = Mth.clamp(dist / VelvetStanchionBlockEntity.MAX_ROPE_DISTANCE, 0.0, 1.0);
				double sag = Mth.lerp(tension, 0.25, 0.07) + 0.008 * Math.sin((level.getGameTime() + partialTick) * 0.22);
				int rgb = VelvetStanchionBlockEntity.rgbFor(be.getRopeColor());
				if (dist > VelvetStanchionBlockEntity.MAX_ROPE_DISTANCE + 0.15) {
					// Too far to hook: flash the rope paler as a warning
					int r = Math.min(255, ((rgb >> 16) & 0xFF) + 70);
					int g = ((rgb >> 8) & 0xFF) / 2;
					int b = (rgb & 0xFF) / 2;
					rgb = (r << 16) | (g << 8) | b;
				}
				Vec3[] pts = RopeGeometry.catenary(pStart, pEnd, Math.max(0.03, sag), SEGMENTS);
				RopeGeometry.drawRope(level, origin, pose, vc, pts, rgb, true, true);
			}
		}
	}

	private static Vec3 computePlayerHandWorldPos(Player player, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		int armSign = (player.getMainArm() == HumanoidArm.RIGHT) ? 1 : -1;

		if (player == mc.player && mc.options.getCameraType().isFirstPerson()) {
			Camera cam = mc.gameRenderer.getMainCamera();
			Vec3 camPos = cam.getPosition();
			Vector3f look = cam.getLookVector();
			Vector3f left = cam.getLeftVector();
			Vector3f up = cam.getUpVector();
			double forward = 0.50, side = -0.27 * armSign, vert = -0.21;
			return new Vec3(
					camPos.x + look.x() * forward + left.x() * side + up.x() * vert,
					camPos.y + look.y() * forward + left.y() * side + up.y() * vert,
					camPos.z + look.z() * forward + left.z() * side + up.z() * vert);
		}

		double px = Mth.lerp(partialTick, player.xo, player.getX());
		double py = Mth.lerp(partialTick, player.yo, player.getY());
		double pz = Mth.lerp(partialTick, player.zo, player.getZ());
		float yaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		double cos = Mth.cos(yaw), sin = Mth.sin(yaw);
		double sideOff = -0.35 * armSign, fwdOff = 0.22;
		double yOff = player.isCrouching() ? 0.72 : 0.90;
		return new Vec3(px + cos * sideOff - sin * fwdOff, py + yOff, pz + sin * sideOff + cos * fwdOff);
	}
}
