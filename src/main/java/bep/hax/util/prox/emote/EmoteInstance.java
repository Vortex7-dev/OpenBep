package bep.hax.util.prox.emote;

public final class EmoteInstance {
    private final EmoteAnimation animation;
    private final EmotePose pose = new EmotePose();
    private final int fadeTicks;
    private float tick;
    private float prevTick;
    private boolean loopStarted;
    private boolean finished;
    private EmoteDroppedProp dropped;
    private int skin = -1;
    private int swaps;
    private float fadeAge;
    private boolean fadingOut;
    private float fadeOutFrom = 1.0F;

    public EmoteInstance(EmoteAnimation animation, float startTick, int fadeTicks) {
        this.animation = animation;
        this.fadeTicks = Math.max(fadeTicks, 1);
        this.tick = Math.clamp(startTick, 0.0F, Math.max(animation.length() - 1.0F, 0.0F));
        this.prevTick = this.tick;
    }

    public EmoteAnimation animation() {
        return this.animation;
    }

    public boolean finished() {
        return this.finished;
    }

    public boolean fadingOut() {
        return this.fadingOut;
    }

    public float ticks() {
        return this.tick;
    }

    public boolean crossed(float eventTick) {
        return this.tick >= this.prevTick
            ? this.prevTick < eventTick && eventTick <= this.tick
            : eventTick > this.prevTick || eventTick >= this.animation.returnTick() && eventTick <= this.tick;
    }

    public EmoteDroppedProp dropped() {
        return this.dropped;
    }

    public void setDropped(EmoteDroppedProp dropped) {
        this.dropped = dropped;
    }

    public int skin() {
        return this.skin;
    }

    public void swapSkin(long seed, int count) {
        if (count <= 1) {
            this.skin = 0;
        } else {
            long z = seed + -7046029254386353131L * (this.swaps + 1);
            z = (z ^ z >>> 30) * -4658895280553007687L;
            z = (z ^ z >>> 27) * -7723592293110705685L;
            z ^= z >>> 31;
            int next = (int)Long.remainderUnsigned(z, this.skin < 0 ? count : count - 1);
            if (this.skin >= 0 && next >= this.skin) {
                next++;
            }

            this.skin = next;
            this.swaps++;
        }
    }

    public boolean tick() {
        this.prevTick = this.tick;
        if (this.fadingOut) {
            this.fadeAge++;
            return !(this.fadeAge >= this.fadeTicks);
        } else {
            if (this.fadeAge < this.fadeTicks) {
                this.fadeAge++;
            }

            this.tick++;
            if (this.tick >= this.animation.length()) {
                if (!this.animation.loops()) {
                    this.finished = true;
                    return false;
                }

                float overshoot = this.tick - this.animation.length();
                this.tick = this.animation.returnTick() + overshoot;
                this.loopStarted = true;
            }

            return true;
        }
    }

    public void fadeOut() {
        if (!this.fadingOut) {
            this.fadeOutFrom = this.weight(0.0F);
            this.fadingOut = true;
            this.fadeAge = 0.0F;
        }
    }

    private float weight(float partialTick) {
        float age = Math.min(this.fadeAge + partialTick, (float)this.fadeTicks);
        float linear = age / this.fadeTicks;
        return this.fadingOut ? this.fadeOutFrom * (1.0F - EmoteEasing.IN_OUT_SINE.apply(linear)) : EmoteEasing.IN_OUT_SINE.apply(linear);
    }

    public EmotePose sample(float partialTick) {
        float at = this.fadingOut ? this.tick : this.tick + partialTick;
        if (!this.animation.loops() && at > this.animation.length()) {
            at = this.animation.length();
        }

        this.pose.sample(this.animation, at, this.loopStarted);
        this.pose.setWeight(this.weight(partialTick));
        return this.pose;
    }
}
