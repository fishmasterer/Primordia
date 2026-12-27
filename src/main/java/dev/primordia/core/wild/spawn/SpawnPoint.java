package dev.primordia.core.wild.spawn;

import java.util.function.Predicate;

/**
 * A place a herd could appear, as the game layer found it in a column. The block tests are lazy so the game layer
 * only looks at the blocks a niche asks about.
 *
 * @param context    what kind of spot it is
 * @param y          block height
 * @param light      raw brightness at the spot
 * @param sky        whether the spot sees the sky
 * @param depth      water blocks from the spot up to the surface (0 out of water); in a cave, the open blocks over its floor
 * @param perch      leaves, a cliff edge or a block well above the ground around it
 * @param ground     whether the block below is this id or {@code #tag}
 * @param nearBlock  whether a block with this id or {@code #tag} is close by
 * @param nearFluid  whether {@code water} or {@code lava} is close by
 */
public record SpawnPoint(Niche.Context context, int y, int light, boolean sky, int depth, boolean perch,
                         Predicate<String> ground, Predicate<String> nearBlock, Predicate<String> nearFluid) {
}
