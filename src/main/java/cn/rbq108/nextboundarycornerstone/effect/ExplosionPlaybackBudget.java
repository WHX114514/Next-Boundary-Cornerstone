package cn.rbq108.nextboundarycornerstone.effect;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Limits overlapping foreground bursts and lingering smoke independently. */
public final class ExplosionPlaybackBudget {
    private static final int MAX_FOREGROUND = 4;
    private static final int MAX_NEAR = 2;
    private static final int MAX_SMOKE = 4;
    private static final double NEAR_SEPARATION_SQUARED = 3 * 3;
    private static final long NEAR_WINDOW_TICKS = 8;
    private final List<Active> foreground = new ArrayList<>(MAX_FOREGROUND);
    private final Deque<Playback> smoke = new ArrayDeque<>(MAX_SMOKE);

    public boolean canPlay() {
        return foreground.size() < MAX_FOREGROUND;
    }

    public boolean nearAllowed(long tick, double x, double y, double z) {
        int recent = 0;
        for (Active active : foreground) {
            if (!active.near || tick - active.tick >= NEAR_WINDOW_TICKS) continue;
            recent++;
            if (distanceSquared(active, x, y, z) < NEAR_SEPARATION_SQUARED) return false;
        }
        return recent < MAX_NEAR;
    }

    private static double distanceSquared(Active active, double x, double y, double z) {
        double dx = active.x - x;
        double dy = active.y - y;
        double dz = active.z - z;
        return dx * dx + dy * dy + dz * dz;
    }

    public void add(boolean near, long tick, double x, double y, double z, Playback playback) {
        foreground.add(new Active(near, tick, x, y, z, playback));
    }

    public void addSmoke(Playback playback) {
        if (smoke.size() >= MAX_SMOKE) smoke.removeFirst().stop();
        smoke.add(playback);
    }

    public void tick() {
        foreground.removeIf(active -> active.playback.finished());
        smoke.removeIf(Playback::finished);
    }

    public void clear() {
        foreground.forEach(active -> active.playback.stop());
        smoke.forEach(Playback::stop);
        foreground.clear();
        smoke.clear();
    }

    public interface Playback {
        boolean finished();
        void stop();
    }

    private record Active(boolean near, long tick, double x, double y, double z, Playback playback) {}
}
