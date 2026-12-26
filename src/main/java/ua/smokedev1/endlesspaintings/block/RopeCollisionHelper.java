package ua.smokedev1.endlesspaintings.block;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Exact 3D catenary math, span-cell tracing, dynamic {@link VoxelShape} clipping,
 * and cut-point projection shared between server/client collision, interaction, and rendering.
 */
public final class RopeCollisionHelper {
	public static final double ATTACH_Y = 0.8125;
	public static final double POST_RING_OFFSET = 0.095;
	public static final int CURVE_SEGMENTS = 12;
	private static final double ROPE_HALF_WIDTH_OUTLINE = 0.055;
	private static final double ROPE_HALF_WIDTH_COLLISION = 0.075;
	private static final double SUBSTEP_LEN_OUTLINE = 0.48;
	private static final double SUBSTEP_LEN_COLLISION = 0.34;

	public record RopeProjection(double t, Vec3 point, double distSq) {
	}

	private record CachedShapes(VoxelShape outline, VoxelShape collision) {
	}

	private static final Map<Level, ConcurrentHashMap<Long, CachedShapes>> SPAN_CACHE =
			Collections.synchronizedMap(new WeakHashMap<>());

	private RopeCollisionHelper() {
	}

	/** Attach point on the brass collar of a post, nudged toward {@code toward}. */
	public static Vec3 ringPoint(Vec3 postCenterAttach, Vec3 toward) {
		double dx = toward.x - postCenterAttach.x;
		double dz = toward.z - postCenterAttach.z;
		double len = Math.sqrt(dx * dx + dz * dz);
		return len > 1.0E-4
				? new Vec3(postCenterAttach.x + dx * (POST_RING_OFFSET / len), postCenterAttach.y, postCenterAttach.z + dz * (POST_RING_OFFSET / len))
				: postCenterAttach;
	}

	public static double restingSag(double spanLen) {
		return Math.min(0.36, 0.09 + 0.058 * spanLen);
	}

	public static Vec3 catenaryPoint(Vec3 start, Vec3 end, double sag, double t) {
		return new Vec3(
				Mth.lerp(t, start.x, end.x),
				Mth.lerp(t, start.y, end.y) - 4.0 * sag * t * (1.0 - t),
				Mth.lerp(t, start.z, end.z)
		);
	}

	/** Computes world-space catenary points from {@code posA}'s brass collar to {@code posB}'s brass collar. */
	public static Vec3[] ropeCurve(BlockPos posA, BlockPos posB, int segments) {
		Vec3 cA = new Vec3(posA.getX() + 0.5, posA.getY() + ATTACH_Y, posA.getZ() + 0.5);
		Vec3 cB = new Vec3(posB.getX() + 0.5, posB.getY() + ATTACH_Y, posB.getZ() + 0.5);
		Vec3 wA = ringPoint(cA, cB);
		Vec3 wB = ringPoint(cB, cA);
		double sag = restingSag(wA.distanceTo(wB));
		Vec3[] pts = new Vec3[segments + 1];
		for (int i = 0; i <= segments; i++) {
			pts[i] = catenaryPoint(wA, wB, sag, (double) i / segments);
		}
		return pts;
	}

	/**
	 * Computes all intermediate block cells strictly between {@code posA} and {@code posB} that the actual
	 * 3D catenary rope enters.
	 */
	public static List<BlockPos> computeSpanCells(BlockPos posA, BlockPos posB) {
		Vec3 cA = new Vec3(posA.getX() + 0.5, posA.getY() + ATTACH_Y, posA.getZ() + 0.5);
		Vec3 cB = new Vec3(posB.getX() + 0.5, posB.getY() + ATTACH_Y, posB.getZ() + 0.5);
		Vec3 wA = ringPoint(cA, cB);
		Vec3 wB = ringPoint(cB, cA);
		double dist = wA.distanceTo(wB);
		double sag = restingSag(dist);
		int samples = Math.max(16, (int) Math.ceil(dist * 12.0));

		List<BlockPos> cells = new ArrayList<>();
		for (int i = 1; i < samples; i++) {
			Vec3 p = catenaryPoint(wA, wB, sag, (double) i / samples);
			BlockPos cell = BlockPos.containing(p.x, p.y, p.z);
			if (!cell.equals(posA) && !cell.equals(posB) && !cells.contains(cell)) {
				// Only register cells where the curve genuinely enters (not a 1mm corner graze)
				double lx = p.x - cell.getX();
				double ly = p.y - cell.getY();
				double lz = p.z - cell.getZ();
				if (lx > 0.02 && lx < 0.98 && ly > 0.02 && ly < 0.98 && lz > 0.02 && lz < 0.98) {
					cells.add(cell);
				}
			}
		}
		// 1x1 diagonal ropes cross the corner between posA and posB without entering the interior of any cell;
		// register the two corner-adjacent cells so players cannot walk through and can aim/cut the rope!
		int dx = posB.getX() - posA.getX();
		int dz = posB.getZ() - posA.getZ();
		if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
			int y = Math.min(posA.getY(), posB.getY());
			BlockPos c1 = new BlockPos(posA.getX() + dx, y, posA.getZ());
			BlockPos c2 = new BlockPos(posA.getX(), y, posA.getZ() + dz);
			if (!cells.contains(c1)) cells.add(c1);
			if (!cells.contains(c2)) cells.add(c2);
		}
		return cells;
	}

	/**
	 * Projects an arbitrary world point onto the exact catenary curve between {@code posA} and {@code posB}.
	 */
	public static RopeProjection projectPointOntoRope(BlockPos posA, BlockPos posB, Vec3 worldPoint) {
		int segs = 24;
		Vec3[] pts = ropeCurve(posA, posB, segs);
		double bestDistSq = Double.MAX_VALUE;
		double bestT = 0.5;
		Vec3 bestPt = pts[segs / 2];

		for (int i = 0; i < segs; i++) {
			Vec3 a = pts[i];
			Vec3 b = pts[i + 1];
			Vec3 ab = b.subtract(a);
			double lenSq = ab.lengthSqr();
			double u = lenSq < 1.0E-10 ? 0.0 : Mth.clamp(worldPoint.subtract(a).dot(ab) / lenSq, 0.0, 1.0);
			Vec3 proj = a.add(ab.scale(u));
			double dSq = proj.distanceToSqr(worldPoint);
			if (dSq < bestDistSq) {
				bestDistSq = dSq;
				bestT = (i + u) / segs;
				bestPt = proj;
			}
		}
		return new RopeProjection(bestT, bestPt, bestDistSq);
	}

	/**
	 * Builds a tight {@link VoxelShape} inside {@code cellPos} for the supplied connected stanchion pairs.
	 * When {@code forCollision} is true, builds fence-height (0..1.5) barrier boxes; otherwise hugs the exact catenary Y.
	 */
	public static VoxelShape buildRopeShapeInBlock(BlockPos cellPos, List<BlockPos[]> pairs, boolean forCollision) {
		if (pairs.isEmpty()) return Shapes.empty();
		double halfW = forCollision ? ROPE_HALF_WIDTH_COLLISION : ROPE_HALF_WIDTH_OUTLINE;
		double substep = forCollision ? SUBSTEP_LEN_COLLISION : SUBSTEP_LEN_OUTLINE;
		VoxelShape shape = Shapes.empty();

		for (BlockPos[] pair : pairs) {
			boolean straightHoriz = pair[0].getY() == pair[1].getY()
					&& (pair[0].getX() == pair[1].getX() || pair[0].getZ() == pair[1].getZ());
			boolean unitDiag = Math.abs(pair[1].getX() - pair[0].getX()) == 1
					&& Math.abs(pair[1].getZ() - pair[0].getZ()) == 1;
			double clipPad = unitDiag ? 0.04 : 0.0;
			Vec3[] pts = ropeCurve(pair[0], pair[1], CURVE_SEGMENTS);

			if (!forCollision) {
				// Collect clipped curve points inside cellPos so outline has 1 clean box (straight) or at most 2 (diagonal/sloped)
				List<Vec3> inside = new ArrayList<>();
				for (int i = 0; i < pts.length - 1; i++) {
					Vec3 a = pts[i].subtract(cellPos.getX(), cellPos.getY(), cellPos.getZ());
					Vec3 b = pts[i + 1].subtract(cellPos.getX(), cellPos.getY(), cellPos.getZ());
					Vec3[] clipped = clipSegmentToBox(a, b, -clipPad, 1.0 + clipPad, -clipPad, 1.0 + clipPad, -clipPad, 1.0 + clipPad);
					if (clipped == null) continue;
					if (inside.isEmpty()) inside.add(clipped[0]);
					inside.add(clipped[1]);
				}
				if (inside.size() >= 2) {
					int chunks = straightHoriz ? 1 : 2;
					int lastIdx = inside.size() - 1;
					for (int c = 0; c < chunks; c++) {
						int i0 = (c * lastIdx) / chunks;
						int i1 = ((c + 1) * lastIdx) / chunks;
						if (i1 <= i0) i1 = Math.min(lastIdx, i0 + 1);
						double minX = 1.0, maxX = 0.0, minY = 1.0, maxY = 0.0, minZ = 1.0, maxZ = 0.0;
						for (int k = i0; k <= i1; k++) {
							Vec3 p = inside.get(k);
							minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x);
							minY = Math.min(minY, p.y); maxY = Math.max(maxY, p.y);
							minZ = Math.min(minZ, p.z); maxZ = Math.max(maxZ, p.z);
						}
						double bx0 = Mth.clamp(minX - halfW, 0.0, 1.0);
						double bx1 = Mth.clamp(maxX + halfW, 0.0, 1.0);
						double by0 = Mth.clamp(minY - halfW, 0.0, 1.0);
						double by1 = Mth.clamp(maxY + halfW, 0.0, 1.0);
						double bz0 = Mth.clamp(minZ - halfW, 0.0, 1.0);
						double bz1 = Mth.clamp(maxZ + halfW, 0.0, 1.0);
						if (bx1 - bx0 > 1.0E-4 && by1 - by0 > 1.0E-4 && bz1 - bz0 > 1.0E-4) {
							shape = Shapes.or(shape, Shapes.box(bx0, by0, bz0, bx1, by1, bz1));
						}
					}
				}
				continue;
			}

			int baseY = Math.min(pair[0].getY(), pair[1].getY());
			double colMaxY = (cellPos.getY() <= baseY) ? 1.5 : 1.0;

			for (int i = 0; i < pts.length - 1; i++) {
				Vec3 a = pts[i].subtract(cellPos.getX(), cellPos.getY(), cellPos.getZ());
				Vec3 b = pts[i + 1].subtract(cellPos.getX(), cellPos.getY(), cellPos.getZ());
				Vec3[] clipped = clipSegmentToBox(a, b, -clipPad, 1.0 + clipPad, -clipPad, 1.0 + clipPad, -clipPad, 1.0 + clipPad);
				if (clipped == null) continue;

				Vec3 ca = clipped[0];
				Vec3 cb = clipped[1];
				double segLen = ca.distanceTo(cb);
				int steps = Math.max(1, (int) Math.ceil(segLen / substep));
				for (int s = 0; s < steps; s++) {
					double t0 = (double) s / steps;
					double t1 = (double) (s + 1) / steps;
					double x0 = Mth.lerp(t0, ca.x, cb.x);
					double y0 = Mth.lerp(t0, ca.y, cb.y);
					double z0 = Mth.lerp(t0, ca.z, cb.z);
					double x1 = Mth.lerp(t1, ca.x, cb.x);
					double y1 = Mth.lerp(t1, ca.y, cb.y);
					double z1 = Mth.lerp(t1, ca.z, cb.z);

					double minX = Mth.clamp(Math.min(x0, x1) - halfW, 0.0, 1.0);
					double maxX = Mth.clamp(Math.max(x0, x1) + halfW, 0.0, 1.0);
					double minZ = Mth.clamp(Math.min(z0, z1) - halfW, 0.0, 1.0);
					double maxZ = Mth.clamp(Math.max(z0, z1) + halfW, 0.0, 1.0);
					if (maxX - minX < 1.0E-4 || maxZ - minZ < 1.0E-4) continue;

					double minY, maxY;
					if (forCollision) {
						minY = 0.0;
						maxY = colMaxY;
					} else {
						minY = Mth.clamp(Math.min(y0, y1) - halfW, 0.0, 1.0);
						maxY = Mth.clamp(Math.max(y0, y1) + halfW, 0.0, 1.0);
						if (maxY - minY < 1.0E-4) continue;
					}
					shape = Shapes.or(shape, Shapes.box(minX, minY, minZ, maxX, maxY, maxZ));
				}
			}
		}
		return shape.isEmpty() ? shape : shape.optimize();
	}

	/** Liang-Barsky 3D segment-vs-AABB clipping. Returns {@code {clippedA, clippedB}} or {@code null} if outside. */
	private static Vec3[] clipSegmentToBox(Vec3 a, Vec3 b,
										   double minX, double maxX,
										   double minY, double maxY,
										   double minZ, double maxZ) {
		double dx = b.x - a.x;
		double dy = b.y - a.y;
		double dz = b.z - a.z;
		double[] t = {0.0, 1.0};
		if (!clipAxis(-dx, a.x - minX, t)) return null;
		if (!clipAxis(dx, maxX - a.x, t)) return null;
		if (!clipAxis(-dy, a.y - minY, t)) return null;
		if (!clipAxis(dy, maxY - a.y, t)) return null;
		if (!clipAxis(-dz, a.z - minZ, t)) return null;
		if (!clipAxis(dz, maxZ - a.z, t)) return null;
		return new Vec3[]{
				new Vec3(a.x + dx * t[0], a.y + dy * t[0], a.z + dz * t[0]),
				new Vec3(a.x + dx * t[1], a.y + dy * t[1], a.z + dz * t[1])
		};
	}

	private static boolean clipAxis(double p, double q, double[] t) {
		if (Math.abs(p) < 1.0E-12) {
			return q >= 0.0;
		}
		double r = q / p;
		if (p < 0.0) {
			if (r > t[1]) return false;
			if (r > t[0]) t[0] = r;
		} else {
			if (r < t[0]) return false;
			if (r < t[1]) t[1] = r;
		}
		return true;
	}

	/**
	 * Result of scanning the posts around a rope cell. {@code complete} is false when a chunk in range was not
	 * fully loaded and was skipped, so an empty {@code pairs} does NOT prove the cell is orphaned.
	 */
	public record PairScan(List<BlockPos[]> pairs, boolean complete) {
		/** True only when every chunk in range was read and no rope passes through the cell. */
		public boolean isOrphan() {
			return complete && pairs.isEmpty();
		}
	}

	/** Finds ALL canonical connected stanchion pairs whose rope passes through {@code spanPos}. */
	public static List<BlockPos[]> findAllEnclosingPairs(BlockGetter level, BlockPos spanPos) {
		return scanEnclosingPairs(level, spanPos).pairs();
	}

	/**
	 * Same as {@link #findAllEnclosingPairs} but also says whether the scan saw every chunk in range.
	 * <p>On a {@link Level} this never loads or waits for a chunk: it reads only chunks that are already fully
	 * loaded ({@code getChunkNow}). Shape queries can arrive from lighting/worldgen worker threads (Starlight on
	 * C2ME), where a blocking chunk lookup deadlocks the server.
	 */
	public static PairScan scanEnclosingPairs(BlockGetter level, BlockPos spanPos) {
		List<BlockPos[]> found = new ArrayList<>();
		boolean complete = true;
		Level lvl = level instanceof Level l ? l : null;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dy = -2; dy <= 2; dy++) {
			for (int dx = -5; dx <= 5; dx++) {
				for (int dz = -5; dz <= 5; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					if (dx * dx + dy * dy + dz * dz > 26) continue;
					cursor.set(spanPos.getX() + dx, spanPos.getY() + dy, spanPos.getZ() + dz);
					BlockGetter source = level;
					if (lvl != null) {
						if (lvl.isOutsideBuildHeight(cursor)) continue;
						net.minecraft.world.level.chunk.LevelChunk chunk = lvl.getChunkSource().getChunkNow(
								net.minecraft.core.SectionPos.blockToSectionCoord(cursor.getX()),
								net.minecraft.core.SectionPos.blockToSectionCoord(cursor.getZ()));
						if (chunk == null) {
							complete = false;
							continue;
						}
						source = chunk;
					}
					if (!source.getBlockState(cursor).is(ModBlocks.VELVET_STANCHION)) continue;
					if (source.getBlockEntity(cursor) instanceof VelvetStanchionBlockEntity be) {
						BlockPos p = cursor.immutable();
						for (BlockPos rel : be.getOffsets()) {
							if (!VelvetStanchionBlockEntity.isCanonicalOwner(rel)) continue;
							BlockPos other = p.offset(rel);
							if (computeSpanCells(p, other).contains(spanPos)) {
								found.add(new BlockPos[]{p, other});
							}
						}
					}
				}
			}
		}
		return new PairScan(found, complete);
	}

	/** Returns cached or freshly computed exact outline/collision shape for a {@link VelvetRopeSpanBlock}. */
	public static VoxelShape getSpanShape(BlockGetter level, BlockPos pos, boolean forCollision, VoxelShape fallback) {
		if (level instanceof Level lvl) {
			ConcurrentHashMap<Long, CachedShapes> map = SPAN_CACHE.computeIfAbsent(lvl, k -> new ConcurrentHashMap<>());
			CachedShapes cached = map.get(pos.asLong());
			if (cached == null) {
				PairScan scan = scanEnclosingPairs(level, pos);
				if (scan.pairs().isEmpty()) {
					return fallback;
				}
				VoxelShape outline = buildRopeShapeInBlock(pos, scan.pairs(), false);
				VoxelShape collision = buildRopeShapeInBlock(pos, scan.pairs(), true);
				if (outline.isEmpty()) outline = fallback;
				if (collision.isEmpty()) collision = fallback;
				cached = new CachedShapes(outline, collision);
				if (scan.complete()) {
					// A shape built while a neighbour chunk was still loading may miss a rope: don't keep it
					map.put(pos.asLong(), cached);
				}
			}
			return forCollision ? cached.collision : cached.outline;
		}
		// Not a Level: chunk-render workers (ambient occlusion) or worldgen regions. Don't scan neighbours or read
		// block entities there: it is uncached, slow and races the main thread's block entity updates.
		return fallback;
	}

	/** Builds exact stanchion outline or collision combining the post itself with exact clipped stubs of attached ropes. */
	public static VoxelShape getStanchionShape(BlockGetter level, BlockPos pos, VoxelShape baseShape, boolean forCollision) {
		// Only a real Level: render-worker regions share live block entities with the main thread
		if (!(level instanceof Level) || !(level.getBlockEntity(pos) instanceof VelvetStanchionBlockEntity be)) {
			return baseShape;
		}
		List<BlockPos> offsets = List.copyOf(be.getOffsets());
		if (offsets.isEmpty()) {
			return baseShape;
		}
		List<BlockPos[]> pairs = new ArrayList<>(offsets.size());
		for (BlockPos rel : offsets) {
			pairs.add(new BlockPos[]{pos, pos.offset(rel)});
		}
		VoxelShape ropePart = buildRopeShapeInBlock(pos, pairs, forCollision);
		return ropePart.isEmpty() ? baseShape : Shapes.or(baseShape, ropePart).optimize();
	}

	/** Builds exact stanchion collision combining the post itself with exact clipped stubs of attached ropes. */
	public static VoxelShape getStanchionCollisionShape(BlockGetter level, BlockPos pos, VoxelShape postCollision) {
		return getStanchionShape(level, pos, postCollision, true);
	}

	/**
	 * True if this cell has a cached shape: shapes are cached only from a complete scan that found a rope, and the
	 * cache is cleared whenever a connection changes.
	 */
	public static boolean hasCachedRope(Level level, BlockPos pos) {
		ConcurrentHashMap<Long, CachedShapes> map = SPAN_CACHE.get(level);
		return map != null && map.containsKey(pos.asLong());
	}

	/** Clears cached rope shapes for {@code level} whenever stanchion connections change. */
	public static void invalidateLevel(Level level) {
		if (level == null) return;
		ConcurrentHashMap<Long, CachedShapes> map = SPAN_CACHE.get(level);
		if (map != null) {
			map.clear();
		}
	}
}
