package ru.prikol;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class PrikolClient implements ClientModInitializer {
    private static Hud hud;
    private static final int W = 172;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Hud.TYPE, (payload, context) -> hud = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> hud = null);
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping("Меню приколов", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "Связанные"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { while (key.consumeClick()) mc.setScreen(new Menu()); });
        HudRenderCallback.EVENT.register((g, delta) -> draw(g));
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h, int accent) {
        g.fill(x - 1, y + 1, x + w + 1, y + h - 1, 0x90000000);
        g.fillGradient(x, y, x + w, y + h, 0xE0241B3A, 0xE0120E1F);
        g.fillGradient(x, y, x + 3, y + h, accent, 0xFF5B2A86);
        g.fill(x + 3, y, x + w, y + 1, 0x60FFFFFF);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, float part, int from, int to) {
        g.fill(x, y, x + w, y + 5, 0xFF2E2745);
        int fill = Math.round(w * Math.max(0, Math.min(1, part)));
        g.fillGradient(x, y, x + fill, y + 5, from, to);
    }

    private static void draw(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (hud == null || !hud.on() || mc.options.hideGui) return;
        Font font = mc.font;
        boolean active = hud.event() >= 0;
        boolean roles = !hud.first().isEmpty();
        var lines = active ? font.split(Component.literal(Events.ALL.get(hud.event()).desc()), W - 16) : java.util.List.<net.minecraft.util.FormattedCharSequence>of();
        int h = active ? 58 + lines.size() * 10 + (roles ? 22 : 0) : 38;
        int x = g.guiWidth() - W - 6, y = 6;
        int accent = active ? 0xFFFFB347 : 0xFF7DE2D1;
        panel(g, x, y, W, h, accent);
        int tx = x + 9, ty = y + 6;
        if (active) {
            g.drawString(font, "✦ " + Events.ALL.get(hud.event()).name(), tx, ty, 0xFFFFD166, true);
            ty += 13;
            for (var line : lines) { g.drawString(font, line, tx, ty, 0xFFE8E3F5, false); ty += 10; }
            if (roles) {
                g.drawString(font, "☠ Мучитель: " + hud.first(), tx, ty + 2, 0xFFFF6B6B, false);
                g.drawString(font, "☹ Жертва: " + hud.second(), tx, ty + 12, 0xFF6BCBFF, false);
                ty += 22;
            }
            g.drawString(font, "Идёт ещё: " + seconds(hud.left()) + " с", tx, ty + 3, 0xFFFFFFFF, false);
            bar(g, tx, ty + 13, W - 18, hud.left() / (float) Prikol.DURATION, 0xFFFFD166, 0xFFFF6B6B);
            ty += 23;
        }
        g.drawString(font, "Следующий через: " + seconds(hud.next()) + " с", tx, ty, 0xFFB8F2E6, false);
        bar(g, tx, ty + 11, W - 18, 1 - hud.next() / (float) Prikol.PERIOD, 0xFF7DE2D1, 0xFF8E7DFF);
    }

    private static int seconds(int ticks) { return (ticks + 19) / 20; }

    /** Меню по клавише K: кнопки и список всех механик. */
    private static class Menu extends Screen {
        private static final String[] PASSIVE = {
            "Листва: иногда под другом открывается дыра в пустоту",
            "Брёвна: друга подкидывает",
            "Камень: у друга за спиной шипит крипер",
            "Земля: на друга падает курица",
            "Песок и гравий: другу песок в глаза",
            "Цветы: у друга кружится голова",
            "Уголь, железо, медь: друг ускоряется",
            "Алмазы: друг улетает салютом",
            "Удар по другу: иногда запускает его вверх",
            "Падение в пустоту: спасатели возвращают назад"
        };
        private int scroll;

        Menu() { super(Component.literal("Связанные")); }

        @Override
        protected void init() {
            int x = width / 2 - 150;
            button("▶ Старт", x, "prikol start");
            button("⏭ Следующий", x + 102, "prikol next");
            button("■ Стоп", x + 204, "prikol stop");
        }

        private void button(String label, int x, String command) {
            addRenderableWidget(Button.builder(Component.literal(label), b -> minecraft.player.connection.sendCommand(command))
                .bounds(x, height - 28, 96, 20).build());
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double dx, double dy) {
            scroll = Math.max(0, scroll - (int) (dy * 16));
            return true;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            int w = Math.min(360, width - 20), x = (width - w) / 2, top = 28, bottom = height - 36;
            panel(g, x, 6, w, bottom - 6, 0xFFFFB347);
            g.drawCenteredString(font, "✦ СВЯЗАННЫЕ ✦", width / 2, 13, 0xFFFFD166);
            g.enableScissor(x, top, x + w, bottom);
            int y = top + 4 - scroll;
            g.drawString(font, "ПАССИВНЫЕ", x + 10, y, 0xFF7DE2D1);
            y += 14;
            for (String s : PASSIVE) y = text(g, "• " + s, x + 10, y, w - 20, 0xFFE8E3F5);
            y += 8;
            g.drawString(font, "АКТИВНЫЕ (" + Events.ALL.size() + ")", x + 10, y, 0xFF7DE2D1);
            y += 14;
            for (Events.Ev e : Events.ALL) {
                y = text(g, e.name() + (e.roles() ? "  [мучитель и жертва]" : ""), x + 10, y, w - 20, 0xFFFFD166);
                y = text(g, e.desc(), x + 16, y, w - 26, 0xFFBEB6D6) + 4;
            }
            g.disableScissor();
            scroll = Math.min(scroll, Math.max(0, y + scroll - bottom));
        }

        private int text(GuiGraphics g, String s, int x, int y, int w, int color) {
            for (var line : font.split(Component.literal(s), w)) { g.drawString(font, line, x, y, color, false); y += 10; }
            return y;
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }
}
