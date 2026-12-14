package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;
import ua.smokedev1.endlesspaintings.block.RopeCollisionHelper;
import ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Client-only Verlet-physics "rope cut" animation: when a velvet rope is snipped with shears,
 * it splits at the EXACT world interaction point into two asymmetric halves that recoil from tension,
 * burst with velvet fibres and snip sparks, whip down to rest naturally on the floor, and reel back
 * into their brass stanchion collars.
 */
public final class RopeCutEffects {
	private static final int SWING_TICKS = 26;
	private static final int RETRACT_TICKS = 14;
	private static final int TOTAL_TICKS = SWING_TICKS + RETRACT_TICKS;
	private static final double GRAVITY = 0.062;
	private static final double AIR_DRAG = 0.935;
	private static final double FLOOR_DRAG = 0.76;
	private static final int CONSTRAINT_ITERS = 10;

	private static final List<VerletHalf> HALVES = new ArrayList<>();
	private static final Map<Long, Long> RECENT = new HashMap<>();

	private RopeCutEffects() {
	}

	private static final class VerletHalf {
		final BlockPos anchorPos;
		final Vec3 anchorWorld;
		final Vec3[] prev;
		final Vec3[] curr;
		final double baseSegLen;
		final int rgb;
		final long startTick;
		double currentScale = 1.0;

		VerletHalf(BlockPos anchorPos, Vec3 anchorWorld, Vec3[] prev, Vec3[] curr, double baseSegLen, int rgb, long startTick) {
			this.anchorPos = anchorPos;
			this.anchorWorld = anchorWorld;
			this.prev = prev;
			this.curr = curr;
			this.baseSegLen = baseSegLen;
			this.rgb = rgb;
			this.startTick = startTick;
		}
	}

	public static void register() {
		VelvetStanchionBlockEntity.clientRopeRemovedListener = RopeCutEffects::onRopeRemoved;

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientLevel level = client.level;
			if (level == null) {
				HALVES.clear();
				RECENT.clear();
				return;
			}
			long now = level.getGameTime();
			Iterator<VerletHalf> it = HALVES.iterator();
			while (it.hasNext()) {
				VerletHalf h = it.next();
				long age = now - h.startTick;
				if (age > TOTAL_TICKS || age < 0 || !level.getBlockState(h.anchorPos).is(ModBlocks.VELVET_STANCHION)) {
					it.remove();
					continue;
				}
				stepHalf(level, h, age);
			}
			RECENT.values().removeIf(t -> now - t > 12 || now < t);
		});

		WorldRenderEvents.AFTER_ENTITIES.register(ctx -> {
			if (HALVES.isEmpty() || ctx.matrixStack() == null || ctx.consumers() == null) return;
			render(ctx.matrixStack(), ctx.consumers(), ctx.camera().getPosition());
		});
	}

	/** Fallback triggered by BlockEntity sync when a rope disappears without a prior {@code RopeCutPayload} (e.g. post broken). */
	private static void onRopeRemoved(Level level, BlockPos posA, BlockPos posB, int rgb) {
		Minecraft mc = Minecraft.getInstance();
		if (level != mc.level) return;
		BlockPos a = posA.immutable();
		BlockPos b = posB.immutable();
		mc.execute(() -> {
			// If posB was broken, snap right at posB's end; otherwise snap at the midpoint
			boolean aExists = level.getBlockState(a).is(ModBlocks.VELVET_STANCHION);
			boolean bExists = level.getBlockState(b).is(ModBlocks.VELVET_STANCHION);
			Vec3 fallbackCut;
			if (aExists && !bExists) {
				fallbackCut = new Vec3(b.getX() + 0.5, b.getY() + RopeCollisionHelper.ATTACH_Y, b.getZ() + 0.5);
			} else if (!aExists && bExists) {
				fallbackCut = new Vec3(a.getX() + 0.5, a.getY() + RopeCollisionHelper.ATTACH_Y, a.getZ() + 0.5);
			} else {
				Vec3 cA = new Vec3(a.getX() + 0.5, a.getY() + RopeCollisionHelper.ATTACH_Y, a.getZ() + 0.5);
				Vec3 cB = new Vec3(b.getX() + 0.5, b.getY() + RopeCollisionHelper.ATTACH_Y, b.getZ() + 0.5);
				Vec3 wA = RopeCollisionHelper.ringPoint(cA, cB);
				Vec3 wB = RopeCollisionHelper.ringPoint(cB, cA);
				double sag = RopeCollisionHelper.restingSag(wA.distanceTo(wB));
				fallbackCut = RopeCollisionHelper.catenaryPoint(wA, wB, sag, 0.5);
			}
			spawnAtPoint(level, a, b, fallbackCut, rgb);
		});
	}

	/** Spawns the two asymmetric cut halves + velvet fibre & spark burst at the exact cut point projected onto the rope. */
	public static void spawnAtPoint(Level level, BlockPos posA, BlockPos posB, Vec3 cutWorld, int rgb) {
		long now = level.getGameTime();
		BlockPos a = posA.immutable();
		BlockPos b = posB.immutable();
		BlockPos lo = a.asLong() < b.asLong() ? a : b;
		BlockPos hi = lo == a ? b : a;
		long key = lo.asLong() * 31L + hi.asLong();
		Long prev = RECENT.get(key);
		if (prev != null && now - prev <= 12) return;
		RECENT.put(key, now);

		Vec3 cA = new Vec3(a.getX() + 0.5, a.getY() + RopeCollisionHelper.ATTACH_Y, a.getZ() + 0.5);
		Vec3 cB = new Vec3(b.getX() + 0.5, b.getY() + RopeCollisionHelper.ATTACH_Y, b.getZ() + 0.5);
		Vec3 wA = RopeCollisionHelper.ringPoint(cA, cB);
		Vec3 wB = RopeCollisionHelper.ringPoint(cB, cA);
		double sag = RopeCollisionHelper.restingSag(wA.distanceTo(wB));

		RopeCollisionHelper.RopeProjection proj = RopeCollisionHelper.projectPointOntoRope(a, b, cutWorld);
		double tCut = Mth.clamp(proj.t(), 0.05, 0.95);
		Vec3 splitPos = RopeCollisionHelper.catenaryPoint(wA, wB, sag, tCut);

		RandomSource rnd = level.getRandom();
		// Add Half A (from posA collar at t=0 to cut at t=tCut) if posA still exists
		if (level.getBlockState(a).is(ModBlocks.VELVET_STANCHION)) {
			VerletHalf halfA = buildHalf(a, wA, wA, wB, sag, 0.0, tCut, rgb, now, rnd);
			if (halfA != null) HALVES.add(halfA);
		}
		// Add Half B (from posB collar at t=1 to cut at t=tCut) if posB still exists
		if (level.getBlockState(b).is(ModBlocks.VELVET_STANCHION)) {
			VerletHalf halfB = buildHalf(b, wB, wA, wB, sag, 1.0, tCut, rgb, now, rnd);
			if (halfB != null) HALVES.add(halfB);
		}

		// Puff of velvet fibres + metallic snip glints right at the exact cut point
		Vector3f col = new Vector3f(((rgb >> 16) & 0xFF) / 255.0F, ((rgb >> 8) & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F);
		DustParticleOptions dust = new DustParticleOptions(col, 0.85F);
		for (int i = 0; i < 16; i++) {
			level.addParticle(dust,
					splitPos.x + (rnd.nextDouble() - 0.5) * 0.14,
					splitPos.y + (rnd.nextDouble() - 0.5) * 0.10,
					splitPos.z + (rnd.nextDouble() - 0.5) * 0.14,
					(rnd.nextDouble() - 0.5) * 0.10,
					0.02 + rnd.nextDouble() * 0.06,
					(rnd.nextDouble() - 0.5) * 0.10);
		}
		DustParticleOptions glint = new DustParticleOptions(new Vector3f(1.0F, 0.92F, 0.65F), 0.55F);
		for (int i = 0; i < 5; i++) {
			level.addParticle(glint,
					splitPos.x + (rnd.nextDouble() - 0.5) * 0.08,
					splitPos.y + (rnd.nextDouble() - 0.5) * 0.08,
					splitPos.z + (rnd.nextDouble() - 0.5) * 0.08,
					(rnd.nextDouble() - 0.5) * 0.12,
					0.04 + rnd.nextDouble() * 0.05,
					(rnd.nextDouble() - 0.5) * 0.12);
		}
	}

	private static VerletHalf buildHalf(BlockPos anchorPos, Vec3 anchorWorld,
										Vec3 wA, Vec3 wB, double sag,
										double tAnchor, double tCut,
										int rgb, long startTick, RandomSource rnd) {
		double approxLen = wA.distanceTo(wB) * Math.abs(tCut - tAnchor);
		if (approxLen < 0.05) return null;

		int segs = Mth.clamp((int) Math.round(approxLen * 5.0), 4, 14);
		Vec3[] curr = new Vec3[segs + 1];
		Vec3[] prev = new Vec3[segs + 1];
		double arcLen = 0.0;
		for (int i = 0; i <= segs; i++) {
			double frac = (double) i / segs;
			double t = Mth.lerp(frac, tAnchor, tCut);
			curr[i] = RopeCollisionHelper.catenaryPoint(wA, wB, sag, t);
			if (i > 0) {
				arcLen += curr[i].distanceTo(curr[i - 1]);
			}
		}
		if (arcLen < 0.04) return null;

		// Direction pulling back toward this half's anchor (tension-release snap recoil at the cut tip)
		Vec3 tipTangentBack = curr[segs - 1].subtract(curr[segs]);
		double tLen = tipTangentBack.length();
		Vec3 recoilDir = tLen > 1.0E-5 ? tipTangentBack.scale(1.0 / tLen) : new Vec3(0, 0, 0);
		Vec3 sideJitter = new Vec3((rnd.nextDouble() - 0.5) * 0.025, 0.0, (rnd.nextDouble() - 0.5) * 0.025);

		prev[0] = curr[0];
		for (int i = 1; i <= segs; i++) {
			double frac = (double) i / segs;
			double kick = frac * frac;
			Vec3 initialVel = recoilDir.scale(0.065 * kick)
					.add(sideJitter.scale(kick))
					.add(0.0, 0.028 * kick - 0.015 * frac, 0.0);
			prev[i] = curr[i].subtract(initialVel);
		}
		return new VerletHalf(anchorPos, anchorWorld, prev, curr, arcLen / segs, rgb, startTick);
	}

	private static void stepHalf(ClientLevel level, VerletHalf h, long age) {
		double scale;
		if (age <= SWING_TICKS) {
			scale = 1.0;
		} else {
			double u = Mth.clamp((age - SWING_TICKS) / (double) RETRACT_TICKS, 0.0, 1.0);
			scale = Math.max(0.0, 1.0 - u * u * (3.0 - 2.0 * u));
		}
		h.currentScale = scale;
		double segLen = h.baseSegLen * scale;

		int n = h.curr.length - 1;
		h.prev[0] = h.anchorWorld;
		h.curr[0] = h.anchorWorld;

		for (int i = 1; i <= n; i++) {
			Vec3 c = h.curr[i];
			Vec3 p = h.prev[i];
			double floorY = sampleFloorY(level, c, h.anchorPos.getY() + 0.035);
			boolean onFloor = c.y <= floorY + 0.015;
			double drag = onFloor ? FLOOR_DRAG : AIR_DRAG;

			double vx = (c.x - p.x) * drag;
			double vy = (c.y - p.y) * AIR_DRAG - GRAVITY;
			double vz = (c.z - p.z) * drag;

			double nx = c.x + vx;
			double ny = c.y + vy;
			double nz = c.z + vz;
			if (ny < floorY) {
				ny = floorY;
			}
			h.prev[i] = c;
			h.curr[i] = new Vec3(nx, ny, nz);
		}

		for (int iter = 0; iter < CONSTRAINT_ITERS; iter++) {
			h.curr[0] = h.anchorWorld;
			for (int i = 0; i < n; i++) {
				Vec3 a = h.curr[i];
				Vec3 b = h.curr[i + 1];
				Vec3 delta = b.subtract(a);
				double dist = delta.length();
				if (dist < 1.0E-6) continue;
				double diff = (dist - segLen) / dist;
				if (i == 0) {
					h.curr[1] = b.subtract(delta.scale(diff));
				} else {
					h.curr[i] = a.add(delta.scale(diff * 0.45));
					h.curr[i + 1] = b.subtract(delta.scale(diff * 0.55));
				}
			}
			for (int i = 1; i <= n; i++) {
				double floorY = sampleFloorY(level, h.curr[i], h.anchorPos.getY() + 0.035);
				if (h.curr[i].y < floorY) {
					h.curr[i] = new Vec3(h.curr[i].x, floorY, h.curr[i].z);
				}
			}
		}
	}

	private static double sampleFloorY(ClientLevel level, Vec3 pos, double fallbackY) {
		BlockPos bp = BlockPos.containing(pos.x, pos.y - 0.04, pos.z);
		if (!level.isLoaded(bp)) return fallbackY;
		BlockState st = level.getBlockState(bp);
		if (!st.isAir() && !st.is(ModBlocks.VELVET_ROPE_SPAN) && !st.is(ModBlocks.VELVET_STANCHION)) {
			VoxelShape shape = st.getCollisionShape(level, bp);
			if (!shape.isEmpty()) {
				double top = bp.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + 0.032;
				if (top <= pos.y + 0.35) {
					return top;
				}
			}
		}
		BlockPos below = bp.below();
		BlockState stBelow = level.getBlockState(below);
		if (!stBelow.isAir() && !stBelow.is(ModBlocks.VELVET_ROPE_SPAN) && !stBelow.is(ModBlocks.VELVET_STANCHION)) {
			VoxelShape shape = stBelow.getCollisionShape(level, below);
			if (!shape.isEmpty()) {
				return below.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + 0.032;
			}
		}
		return fallbackY;
	}

	private static void render(PoseStack poseStack, MultiBufferSource buffers, Vec3 cam) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RopeGeometry.TEXTURE));

		for (VerletHalf h : HALVES) {
			if (h.currentScale < 0.02) continue;
			if (!level.getBlockState(h.anchorPos).is(ModBlocks.VELVET_STANCHION)) continue;

			Vec3 origin = Vec3.atLowerCornerOf(h.anchorPos);
			Vec3[] pts = new Vec3[h.curr.length];
			for (int i = 0; i < h.curr.length; i++) {
				Vec3 interp = h.prev[i].lerp(h.curr[i], partial);
				pts[i] = interp.subtract(origin);
			}
			poseStack.pushPose();
			poseStack.translate(origin.x - cam.x, origin.y - cam.y, origin.z - cam.z);
			RopeGeometry.drawRope(level, origin, poseStack.last(), vc, pts, h.rgb, true, false);
			poseStack.popPose();
		}
	}
}
