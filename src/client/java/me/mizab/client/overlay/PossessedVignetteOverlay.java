package me.mizab.client.overlay;

import me.mizab.EntityControl;
import me.mizab.client.camera.SmoothCameraHandler;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

public final class PossessedVignetteOverlay {
    private static final Identifier VIGNETTE_TEXTURE = Identifier.withDefaultNamespace("textures/misc/vignette.png");

    private PossessedVignetteOverlay() {
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(
                VanillaHudElements.MISC_OVERLAYS,
                EntityControl.id("possessed_vignette"),
                (extractor, deltaTracker) -> {
                    if (!SmoothCameraHandler.isVictimPossessed) {
                        return;
                    }

                    // Red pulsating vignette
                    float time = (float) (Util.getMillis() % 2000L) / 2000.0F;
                    float pulse = ((Mth.sin(time * (float) Math.PI * 2.0F) + 1.0F) / 2.0F) * 0.35F;
                    int color = ARGB.colorFromFloat(1.0F, pulse, 1.0F, 1.0F);

                    extractor.blit(
                            RenderPipelines.VIGNETTE,
                            VIGNETTE_TEXTURE,
                            0, 0, 0.0F, 0.0F,
                            extractor.guiWidth(), extractor.guiHeight(),
                            extractor.guiWidth(), extractor.guiHeight(),
                            color
                    );
                }
        );
    }
}
