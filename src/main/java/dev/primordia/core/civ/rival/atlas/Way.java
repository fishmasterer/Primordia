package dev.primordia.core.civ.rival.atlas;

import java.util.List;

/** A road's line, a point every few blocks: the first {@code paved} are paved, the rest only surveyed. {@code red}: robbers hold it. */
public record Way(List<Integer> xs, List<Integer> zs, int paved, boolean red) {}
