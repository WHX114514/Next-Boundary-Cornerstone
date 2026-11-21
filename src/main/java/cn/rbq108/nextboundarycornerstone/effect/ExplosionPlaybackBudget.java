package cn.rbq108.nextboundarycornerstone.effect;

import java.util.ArrayList;
import java.util.List;

/** Foreground and lingering smoke have separate bounded lifetimes. No client/Photon class loading. */
public final class ExplosionPlaybackBudget {
    public static final int MAX_FOREGROUND = 4;
    public static final int MAX_SMOKE = 4;
    private static final int MAX_NEAR = 2;
    private static final long NEAR_WINDOW_TICKS = 8;
    private final List<Active> foreground = new ArrayList<>();
    private final List<Playback> smoke = new ArrayList<>();

    public boolean canPlay() { return foreground.size() < MAX_FOREGROUND; }

    public boolean nearAllowed(long tick, double x, double y, double z) {
        int recent = 0;
        for (Active entry : foreground) {
            if (!entry.near || tick - entry.tick >= NEAR_WINDOW_TICKS) continue;
            recent++;
            double dx = x - entry.x, dy = y - entry.y, dz = z - entry.z;
            if (dx * dx + dy * dy + dz * dz < 9) return false;
        }
        return recent < MAX_NEAR;
    }

    public void add(boolean near, long tick, double x, double y, double z, Playback playback) {
        if (!canPlay()) throw new IllegalStateException("Explosion foreground budget exceeded");
        foreground.add(new Active(near, tick, x, y, z, playback));
    }

    public void addSmoke(Playback playback) {
        if (smoke.size() == MAX_SMOKE) smoke.removeFirst().stop();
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
