package com.example.payexplosion;

import net.fabricmc.api.ClientModInitializer;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvents;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pay Explosion: when a chat message says someone paid you money, play an
 * on-screen + in-world explosion that scales with the amount.
 *
 * Targets Minecraft 1.21.11, Fabric API, Yarn mappings.
 * Test in-game with /payexplosion 1 .. /payexplosion 6
 */
public class PayExplosionClient implements ClientModInitializer {

    // ---- CHANGE THIS to match what DonutSMP really prints when you get paid ----
    // Example it matches: "Steve paid you $1.5M"  /  "Steve sent you $2,500,000"
    private static final Pattern PAY = Pattern.compile(
            "(?i)(\\S+)\\s+(?:paid|sent)\\s+you\\s+\\$([\\d,]+(?:\\.\\d+)?)\\s*([kmbt])?");

    // Tier thresholds in dollars
    private static final double[] TIERS = {
            1_000_000d,          // 1  - $1M    small pop
            10_000_000d,         // 2  - $10M
            100_000_000d,        // 3  - $100M
            1_000_000_000d,      // 4  - $1B    crazy
            10_000_000_000d,     // 5  - $10B   insane
            100_000_000_000d     // 6  - $100B  absolute chaos
    };

    // ---- active effect state ----
    private static int tier = 0;        // 0 = nothing playing
    private static int age = 0;
    private static int duration = 0;
    private static String label = "";

    @Override
    public void onInitializeClient() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            Matcher m = PAY.matcher(message.getString());
            if (!m.find()) return;
            double amount = parse(m.group(2), m.group(3));
            int t = tierFor(amount);
            if (t > 0) start(t, "+$" + pretty(amount));
        });

        // /payexplosion <1-6>  -> fake a payment so you can preview each tier
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("payexplosion")
                        .then(ClientCommandManager.argument("tier", IntegerArgumentType.integer(1, 6))
                                .executes(ctx -> {
                                    int t = IntegerArgumentType.getInteger(ctx, "tier");
                                    start(t, "+$" + pretty(TIERS[t - 1]));
                                    return 1;
                                }))));

        ClientTickEvents.END_CLIENT_TICK.register(PayExplosionClient::tick);
        HudRenderCallback.EVENT.register((ctx, tickCounter) -> renderOverlay(ctx));
    }

    // ------------------------------------------------------------------ parsing

    private static double parse(String num, String suffix) {
        double v = Double.parseDouble(num.replace(",", ""));
        if (suffix == null) return v;
        return switch (suffix.toLowerCase()) {
            case "k" -> v * 1_000d;
            case "m" -> v * 1_000_000d;
            case "b" -> v * 1_000_000_000d;
            case "t" -> v * 1_000_000_000_000d;
            default -> v;
        };
    }

    private static int tierFor(double amount) {
        int t = 0;
        for (int i = 0; i < TIERS.length; i++) if (amount >= TIERS[i]) t = i + 1;
        return t;
    }

    private static String pretty(double v) {
        if (v >= 1e9) return trim(v / 1e9) + "B";
        if (v >= 1e6) return trim(v / 1e6) + "M";
        if (v >= 1e3) return trim(v / 1e3) + "K";
        return trim(v);
    }

    private static String trim(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.format("%.1f", d);
    }

    // ------------------------------------------------------------------ start + sound

    private static void start(int t, String text) {
        tier = t;
        age = 0;
        label = text;
        duration = 30 + t * 20;           // tier 1 = 2.5s ... tier 6 = 7.5s

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        float pitch = 1.4f - t * 0.15f;
        mc.player.playSound(SoundEvents.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.0f, pitch);
        if (t >= 3) mc.player.playSound(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 1.0f);
        if (t >= 4) mc.player.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        if (t >= 5) mc.player.playSound(SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.8f);
    }

    // ------------------------------------------------------------------ world particles

    private static void tick(MinecraftClient mc) {
        if (tier == 0) return;
        if (mc.world == null || mc.player == null) { tier = 0; return; }
        age++;
        if (age >= duration) { tier = 0; return; }

        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        var rnd = mc.world.random;

        // Burst on the first tick, stronger each tier
        if (age == 1) {
            spawnBurst(mc, ParticleTypes.EXPLOSION_EMITTER, px, py + 1, pz, tier * 2, 1.5 + tier);
            spawnBurst(mc, ParticleTypes.FIREWORK, px, py + 1, pz, 20 * tier, 0.4 + tier * 0.1);
        }

        // Rising ring that grows with tier
        if (tier >= 2 && age % 2 == 0) {
            double radius = 1 + age * 0.15 * tier;
            int points = 16 + tier * 8;
            for (int i = 0; i < points; i++) {
                double a = (Math.PI * 2 * i) / points;
                mc.world.addParticleClient(ParticleTypes.FLAME,
                        px + Math.cos(a) * radius, py + 0.2, pz + Math.sin(a) * radius,
                        0, 0.05 * tier, 0);
            }
        }

        // Sky columns of fireworks / totems
        if (tier >= 3) {
            for (int i = 0; i < tier; i++) {
                double ox = (rnd.nextDouble() - 0.5) * 8, oz = (rnd.nextDouble() - 0.5) * 8;
                mc.world.addParticleClient(ParticleTypes.FIREWORK,
                        px + ox, py + 2 + rnd.nextDouble() * 6, pz + oz,
                        (rnd.nextDouble() - 0.5) * 0.3, 0.2, (rnd.nextDouble() - 0.5) * 0.3);
            }
            if (age % 4 == 0) spawnBurst(mc, ParticleTypes.TOTEM_OF_UNDYING, px, py + 1, pz, 15, 0.8);
        }

        // Crazy: end rods + dragon breath rain
        if (tier >= 4) {
            for (int i = 0; i < tier * 3; i++) {
                mc.world.addParticleClient(ParticleTypes.END_ROD,
                        px + (rnd.nextDouble() - 0.5) * 12, py + 8, pz + (rnd.nextDouble() - 0.5) * 12,
                        0, -0.25, 0);
            }
        }

        // Insane: dragon breath cloud + soul fire pillar
        if (tier >= 5) {
            spawnBurst(mc, ParticleTypes.DRAGON_BREATH, px, py + 0.5, pz, 6, 0.6);
            for (int y = 0; y < 20; y += 2)
                mc.world.addParticleClient(ParticleTypes.SOUL_FIRE_FLAME, px, py + y, pz, 0, 0.1, 0);
        }

        // Absolute chaos: extra explosions every few ticks
        if (tier >= 6 && age % 5 == 0) {
            spawnBurst(mc, ParticleTypes.EXPLOSION_EMITTER,
                    px + (rnd.nextDouble() - 0.5) * 10, py + 1 + rnd.nextDouble() * 4,
                    pz + (rnd.nextDouble() - 0.5) * 10, 2, 2.0);
        }
    }

    private static void spawnBurst(MinecraftClient mc, ParticleEffect type,
                                   double x, double y, double z, int count, double speed) {
        var r = mc.world.random;
        for (int i = 0; i < count; i++) {
            mc.world.addParticleClient(type, x, y, z,
                    (r.nextDouble() - 0.5) * speed,
                    (r.nextDouble() - 0.2) * speed,
                    (r.nextDouble() - 0.5) * speed);
        }
    }

    // ------------------------------------------------------------------ on-screen overlay

    private static void renderOverlay(DrawContext ctx) {
        if (tier == 0) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        float prog = age / (float) duration;               // 0..1

        // 1) Screen flash on the first few ticks (bigger tier = brighter)
        if (age < 8) {
            int a = (int) ((1f - age / 8f) * (60 + tier * 25));
            ctx.fill(0, 0, w, h, (Math.min(a, 255) << 24) | 0xFFFFFF);
        }

        // 2) Gold/purple vignette bars that fade out
        int edgeA = (int) ((1f - prog) * (40 + tier * 20));
        int edgeColor = tier >= 5 ? 0xAA00FF : 0xFFAA00;
        int bar = h / 10;
        ctx.fill(0, 0, w, bar, (Math.min(edgeA, 255) << 24) | edgeColor);
        ctx.fill(0, h - bar, w, h, (Math.min(edgeA, 255) << 24) | edgeColor);

        // 3) Expanding shockwave rectangles from screen center
        int rings = Math.min(tier, 4);
        for (int i = 0; i < rings; i++) {
            float p = (age - i * 4) / 25f;
            if (p < 0 || p > 1) continue;
            int rw = (int) (w * p), rh = (int) (h * p);
            int a = (int) ((1f - p) * 200);
            ctx.drawBorder(w / 2 - rw / 2, h / 2 - rh / 2, rw, rh, (a << 24) | 0xFFD700);
        }

        // 4) Big pulsing amount text
        float pop = Math.min(1f, age / 6f);                 // pops in
        float pulse = 1f + 0.08f * (float) Math.sin(age * 0.6);
        float scale = (2f + tier * 0.9f) * pop * pulse;
        int color = rainbow(age, tier);
        var tr = mc.textRenderer;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(w / 2f, h / 3f);
        m.scale(scale, scale);
        ctx.drawCenteredTextWithShadow(tr, label, 0, -tr.fontHeight / 2, color);
        m.popMatrix();
    }

    private static int rainbow(int age, int tier) {
        if (tier < 4) return 0xFFFFD700;                    // plain gold
        float hue = (age * 0.03f) % 1f;
        return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, 0.8f, 1f);
    }
}
