package org.kylepitcock.legacyconnector.v1_20_1.migrate;

/**
 * 1.20.1's {@code net.minecraft.client.Timer}, removed in 1.21.1 (the client uses {@code DeltaTracker.Timer} now). Mods that keep their own timer (time-stop
 * effects, animated GUIs) construct it and advance it themselves; the fields stay public so an accessor mixin's target and direct reads have something to find.
 */
public class LegacyTimer {
    public float partialTick;
    public float tickDelta;
    public long lastMs;
    public float msPerTick;

    public LegacyTimer(float ticksPerSecond, long lastMs) {
        this.msPerTick = 1000.0F / ticksPerSecond;
        this.lastMs = lastMs;
    }

    /** 1.20.1's advanceTime: the whole ticks elapsed (at most 10), the raw delta in {@code tickDelta} and the fraction in {@code partialTick}. */
    public int advanceTime(long now) {
        long elapsed = now - this.lastMs;
        this.lastMs = now;
        double ticks = (double) elapsed / (double) this.msPerTick;
        this.tickDelta = (float) ticks;
        this.partialTick = (float) ((double) this.partialTick + ticks);
        int whole = (int) ticks;
        this.partialTick -= (float) whole;
        return Math.min(whole, 10);
    }
}
