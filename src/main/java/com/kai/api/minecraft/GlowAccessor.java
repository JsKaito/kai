package com.kai.api.minecraft;

/** Added to every entity by EntityGlowMixin: makes it glow (the vanilla outline) in a color, like a spectral arrow. */
public interface GlowAccessor {
    void kai$setGlow(boolean glowing, int rgb);
}
