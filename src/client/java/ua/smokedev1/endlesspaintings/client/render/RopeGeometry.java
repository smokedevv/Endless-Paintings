package ua.smokedev1.endlesspaintings.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * Shared low-poly velvet rope tube geometry (used by hooked ropes, the live hand rope and the cut animation).
 * The rope area of the texture is greyscale velvet, tinted per rope with its dye colour.
 */
public final class RopeGeometry {
	public static final ResourceLocation TEXTURE = EndlessPaintingsMod.id("textures/block/velvet_stanchion.png");
	public static final float ROPE_RADIUS = 0.030F;
	public static final float CLASP_RADIUS = 0.038F;
	public static final float CLASP_LEN = 0.075F;

	// Texture regions (16x16): solid brass collar/finial band & cap on the left-mid, greyscale velvet braid on the right
	private static final float CLASP_U0 = 5.0F / 16.0F, CLASP_U1 = 8.0F / 16.0F;
	private static final float CLASP_V0 = 10.0F / 16.0F, CLASP_V1 = 12.0F / 16.0F;
	private static final float CLASP_CAP_U0 = 5.0F / 16.0F, CLASP_CAP_U1 = 8.0F / 16.0F;
	private static final float CLASP_CAP_V0 = 12.0F / 16.0F, CLASP_CAP_V1 = 15.0F / 16.0F;
	private static final float ROPE_U0 = 0.66F, ROPE_U1 = 0.97F;

	private RopeGeometry() {
	}

	/** Parabolic catenary approximation between two points. */
	public static Vec3[] catenary(Vec3 start, Vec3 end, double sag, int segments) {
		Vec3[] pts = new Vec3[segments + 1];
		for (int i = 0; i <= segments; i++) {
			double t = (double) i / segments;
			pts[i] = new Vec3(
					Mth.lerp(t, start.x, end.x),
					Mth.lerp(t, start.y, end.y) - 4.0 * sag * t * (1.0 - t),
					Mth.lerp(t, start.z, end.z));
		}
		return pts;
	}

	/**
	 * Draws a rope through {@code pts} (local coordinates relative to {@code origin}).
	 */
	public static void drawRope(Level level, Vec3 origin, PoseStack.Pose pose, VertexConsumer vc,
								Vec3[] pts, int rgb, boolean claspStart, boolean claspEnd) {
		int n = pts.length - 1;
		if (n < 1) return;
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;

		Vec3[] ropePts = pts;
		if (claspStart || claspEnd) {
			ropePts = pts.clone();
			if (claspStart) {
				Vec3 innerStart = emitClasp(level, origin, pose, vc, pts[0], pts[1]);
				if (innerStart != null) {
					ropePts[0] = innerStart;
				}
			}
			if (claspEnd) {
				Vec3 innerEnd = emitClasp(level, origin, pose, vc, pts[n], pts[n - 1]);
				if (innerEnd != null) {
					ropePts[n] = innerEnd;
				}
			}
		}

		Vec3[] sides = new Vec3[n + 1];
		Vec3[] ups = new Vec3[n + 1];
		Vec3[] tangents = new Vec3[n + 1];
		for (int i = 0; i <= n; i++) {
			Vec3 tangent = (i == 0) ? ropePts[1].subtract(ropePts[0])
					: (i == n) ? ropePts[n].subtract(ropePts[n - 1])
					: ropePts[i + 1].subtract(ropePts[i - 1]);
			tangent = tangent.lengthSqr() < 1.0E-10 ? new Vec3(1, 0, 0) : tangent.normalize();
			Vec3 worldUp = Math.abs(tangent.y) > 0.96 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
			Vec3 side = tangent.cross(worldUp).normalize();
			tangents[i] = tangent;
			sides[i] = side;
			ups[i] = side.cross(tangent).normalize();
		}

		float vPerBlock = 3.5F;
		float vCoord = 0.0F;
		for (int i = 0; i < n; i++) {
			Vec3 a = ropePts[i];
			Vec3 bb = ropePts[i + 1];
			float segLen = (float) a.distanceTo(bb);
			if (segLen < 1.0E-5F) continue;
			float v0 = vCoord - Mth.floor(vCoord);
			float dv = segLen * vPerBlock;
			float v1 = v0 + dv;
			int light = sampleLight(level, origin, a.add(bb).scale(0.5));
			if (v1 <= 1.0F) {
				emitTube(pose, vc, a, sides[i], ups[i], bb, sides[i + 1], ups[i + 1],
						ROPE_RADIUS, ROPE_U0, ROPE_U1, v0, v1, r, g, b, light);
			} else {
				// Wrap seamlessly at V=1.0 -> 0.0 without ever clamping/stretching a segment
				float splitT = (1.0F - v0) / dv;
				Vec3 midPt = a.lerp(bb, splitT);
				Vec3 midS = sides[i].lerp(sides[i + 1], splitT).normalize();
				Vec3 midU = ups[i].lerp(ups[i + 1], splitT).normalize();
				emitTube(pose, vc, a, sides[i], ups[i], midPt, midS, midU,
						ROPE_RADIUS, ROPE_U0, ROPE_U1, v0, 1.0F, r, g, b, light);
				float rem = v1 - 1.0F;
				if (rem > 1.0E-4F) {
					emitTube(pose, vc, midPt, midS, midU, bb, sides[i + 1], ups[i + 1],
							ROPE_RADIUS, ROPE_U0, ROPE_U1, 0.0F, Math.min(1.0F, rem), r, g, b, light);
				}
			}
			vCoord += dv;
		}

		// Close exposed velvet tips (e.g. freshly cut ends) so tubes are never hollow
		if (!claspStart) {
			int light = sampleLight(level, origin, ropePts[0]);
			emitEndCap(pose, vc, ropePts[0], sides[0], ups[0], tangents[0].scale(-1),
					ROPE_RADIUS, ROPE_U0, ROPE_U1, 0.0F, 0.25F,
					r * 190 / 255, g * 190 / 255, b * 190 / 255, light);
		}
		if (!claspEnd) {
			int light = sampleLight(level, origin, ropePts[n]);
			emitEndCap(pose, vc, ropePts[n], sides[n], ups[n], tangents[n],
					ROPE_RADIUS, ROPE_U0, ROPE_U1, 0.0F, 0.25F,
					r * 190 / 255, g * 190 / 255, b * 190 / 255, light);
		}
	}

	private static Vec3 emitClasp(Level level, Vec3 origin, PoseStack.Pose pose, VertexConsumer vc, Vec3 from, Vec3 toward) {
		Vec3 dir = toward.subtract(from);
		double len = dir.length();
		if (len < 1.0E-4) return null;
		double claspLen = Math.min(CLASP_LEN, len * 0.55);
		Vec3 t = dir.scale(1.0 / len);
		Vec3 end = from.add(t.scale(claspLen));
		Vec3 worldUp = Math.abs(t.y) > 0.96 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 s = t.cross(worldUp).normalize();
		Vec3 u = s.cross(t).normalize();
		int light = sampleLight(level, origin, from.add(end).scale(0.5));
		emitTube(pose, vc, from, s, u, end, s, u, CLASP_RADIUS, CLASP_U0, CLASP_U1, CLASP_V0, CLASP_V1,
				255, 255, 255, light);
		// Solid closed brass caps on both ends of the cuff so it never looks hollow from first-person view
		emitEndCap(pose, vc, from, s, u, t.scale(-1), CLASP_RADIUS,
				CLASP_CAP_U0, CLASP_CAP_U1, CLASP_CAP_V0, CLASP_CAP_V1, 240, 240, 240, light);
		emitEndCap(pose, vc, end, s, u, t, CLASP_RADIUS,
				CLASP_CAP_U0, CLASP_CAP_U1, CLASP_CAP_V0, CLASP_CAP_V1, 210, 210, 210, light);
		// Start velvet rope cleanly just inside the inner face of the brass cuff (no clipping or gap)
		return from.add(t.scale(Math.max(0.0, claspLen - 0.008)));
	}

	private static void emitEndCap(PoseStack.Pose pose, VertexConsumer vc, Vec3 center, Vec3 s, Vec3 u, Vec3 normal,
								   float rad, float u0, float u1, float v0, float v1,
								   int r, int g, int b, int light) {
		Vec3 tl = center.add(s.scale(-rad)).add(u.scale(rad));
		Vec3 tr = center.add(s.scale(rad)).add(u.scale(rad));
		Vec3 br = center.add(s.scale(rad)).add(u.scale(-rad));
		Vec3 bl = center.add(s.scale(-rad)).add(u.scale(-rad));
		quad(pose, vc, tl, bl, br, tr, u0, u1, v0, v1, normal, r, g, b, light);
	}

	public static int sampleLight(Level level, Vec3 origin, Vec3 local) {
		BlockPos bp = BlockPos.containing(origin.x + local.x, origin.y + local.y, origin.z + local.z);
		if (!level.isLoaded(bp)) return 0xF000F0;
		return LevelRenderer.getLightColor(level, bp);
	}

	private static void emitTube(PoseStack.Pose pose, VertexConsumer vc,
								 Vec3 a, Vec3 sA, Vec3 uA, Vec3 b, Vec3 sB, Vec3 uB,
								 float rad, float u0, float u1, float v0, float v1,
								 int r, int g, int bl, int light) {
		Vec3 aTL = a.add(sA.scale(-rad)).add(uA.scale(rad));
		Vec3 aTR = a.add(sA.scale(rad)).add(uA.scale(rad));
		Vec3 aBR = a.add(sA.scale(rad)).add(uA.scale(-rad));
		Vec3 aBL = a.add(sA.scale(-rad)).add(uA.scale(-rad));
		Vec3 bTL = b.add(sB.scale(-rad)).add(uB.scale(rad));
		Vec3 bTR = b.add(sB.scale(rad)).add(uB.scale(rad));
		Vec3 bBR = b.add(sB.scale(rad)).add(uB.scale(-rad));
		Vec3 bBL = b.add(sB.scale(-rad)).add(uB.scale(-rad));

		quad(pose, vc, aTL, bTL, bTR, aTR, u0, u1, v0, v1, uA, r, g, bl, light);
		int dr = r * 200 / 255, dg = g * 200 / 255, db = bl * 200 / 255;
		quad(pose, vc, aBR, bBR, bBL, aBL, u0, u1, v0, v1, uA.scale(-1), dr, dg, db, light);
		int sr = r * 230 / 255, sg = g * 230 / 255, sb = bl * 230 / 255;
		quad(pose, vc, aTR, bTR, bBR, aBR, u0, u1, v0, v1, sA, sr, sg, sb, light);
		quad(pose, vc, aBL, bBL, bTL, aTL, u0, u1, v0, v1, sA.scale(-1), sr, sg, sb, light);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
							 float u0, float u1, float v0, float v1, Vec3 n, int r, int g, int b, int light) {
		vert(pose, vc, p0, u0, v0, n, r, g, b, light);
		vert(pose, vc, p1, u0, v1, n, r, g, b, light);
		vert(pose, vc, p2, u1, v1, n, r, g, b, light);
		vert(pose, vc, p3, u1, v0, n, r, g, b, light);
	}

	private static void vert(PoseStack.Pose pose, VertexConsumer vc, Vec3 p, float u, float v, Vec3 n,
							 int r, int g, int b, int light) {
		vc.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
				.setColor(r, g, b, 255)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
