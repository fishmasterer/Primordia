package dev.primordia.core.claim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The world's land claims: which chunk belongs to whom, plus each owner's {@link ClaimPolicy}. One map for the
 * whole server, so it answers for chunks that aren't loaded and for owners who are offline.
 *
 * <p>Pure Java; the mod keeps one in world data ({@code primordia_claims}). Nothing here decides whether a
 * claim is allowed (cost, adjacency, a Claim Post): callers check their own rules, then call {@link #claim}.
 */
public final class ClaimMap {
    public enum Result { CLAIMED, ALREADY_YOURS, TAKEN, LIMIT_REACHED }

    /** dim → packed chunk → owner */
    private final Map<String, Map<Long, Claimant>> chunks = new HashMap<>();
    private final Map<Claimant, Integer> counts = new HashMap<>();
    private final Map<Claimant, ClaimPolicy> policies = new LinkedHashMap<>();

    public Optional<Claimant> ownerAt(ChunkRef c) {
        Map<Long, Claimant> m = chunks.get(c.dim());
        return m == null ? Optional.empty() : Optional.ofNullable(m.get(c.packed()));
    }

    public boolean isClaimed(ChunkRef c) {
        return ownerAt(c).isPresent();
    }

    /**
     * Claims a chunk for {@code owner}. {@code limit} is the most chunks the owner may hold (0 or less: no limit).
     */
    public Result claim(ChunkRef c, Claimant owner, int limit) {
        Optional<Claimant> now = ownerAt(c);
        if (now.isPresent()) return now.get().equals(owner) ? Result.ALREADY_YOURS : Result.TAKEN;
        if (limit > 0 && count(owner) >= limit) return Result.LIMIT_REACHED;
        chunks.computeIfAbsent(c.dim(), k -> new HashMap<>()).put(c.packed(), owner);
        counts.merge(owner, 1, Integer::sum);
        return Result.CLAIMED;
    }

    /** Releases one chunk if {@code owner} holds it. */
    public boolean unclaim(ChunkRef c, Claimant owner) {
        Map<Long, Claimant> m = chunks.get(c.dim());
        if (m == null || !owner.equals(m.get(c.packed()))) return false;
        m.remove(c.packed());
        if (m.isEmpty()) chunks.remove(c.dim());
        counts.computeIfPresent(owner, (k, v) -> v > 1 ? v - 1 : null);
        return true;
    }

    /** Releases one chunk whoever holds it (admin). Returns the old owner. */
    public Optional<Claimant> forceUnclaim(ChunkRef c) {
        Optional<Claimant> owner = ownerAt(c);
        owner.ifPresent(o -> unclaim(c, o));
        return owner;
    }

    /** Releases everything an owner holds (a team disbands, a tribe dies out). Returns how many chunks. */
    public int releaseAll(Claimant owner) {
        int n = 0;
        for (ChunkRef c : chunksOf(owner)) if (unclaim(c, owner)) n++;
        policies.remove(owner);
        return n;
    }

    /** Hands every chunk of {@code from} to {@code to} (a player's land joining their new tribe). */
    public int transfer(Claimant from, Claimant to) {
        if (from.equals(to)) return 0;
        int n = 0;
        for (ChunkRef c : chunksOf(from)) {
            chunks.get(c.dim()).put(c.packed(), to);
            n++;
        }
        counts.remove(from);
        if (n > 0) counts.merge(to, n, Integer::sum);
        ClaimPolicy p = policies.remove(from);
        if (p != null) policies.putIfAbsent(to, p);
        return n;
    }

    public int count(Claimant owner) {
        return counts.getOrDefault(owner, 0);
    }

    public int total() {
        int n = 0;
        for (Map<Long, Claimant> m : chunks.values()) n += m.size();
        return n;
    }

    public List<ChunkRef> chunksOf(Claimant owner) {
        List<ChunkRef> out = new ArrayList<>();
        chunks.forEach((dim, m) -> m.forEach((packed, o) -> {
            if (o.equals(owner)) out.add(ChunkRef.unpack(dim, packed));
        }));
        return out;
    }

    public Set<Claimant> owners() {
        return Collections.unmodifiableSet(counts.keySet());
    }

    /** Every claim, for saving: dim → packed chunk → owner. */
    public Map<String, Map<Long, Claimant>> snapshot() {
        Map<String, Map<Long, Claimant>> out = new HashMap<>();
        chunks.forEach((dim, m) -> out.put(dim, Map.copyOf(m)));
        return out;
    }

    public ClaimPolicy policy(Claimant owner) {
        return policies.getOrDefault(owner, ClaimPolicy.DEFAULT);
    }

    public void setPolicy(Claimant owner, ClaimPolicy policy) {
        if (policy.equals(ClaimPolicy.DEFAULT)) policies.remove(owner); else policies.put(owner, policy);
    }

    /** Owners whose policy isn't the default, for saving. */
    public Map<Claimant, ClaimPolicy> policies() {
        return Collections.unmodifiableMap(policies);
    }

    /** A copy to change apart from this one. */
    public ClaimMap copy() {
        ClaimMap out = new ClaimMap();
        chunks.forEach((dim, m) -> out.chunks.put(dim, new HashMap<>(m)));
        out.counts.putAll(counts);
        out.policies.putAll(policies);
        return out;
    }

    public void clear() {
        chunks.clear();
        counts.clear();
        policies.clear();
    }
}
