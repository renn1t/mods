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
    private static final int W = 180;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Hud.TYPE, (payload, context) -> hud = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> hud = null);
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping("Меню приколов", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "Связанные"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { while (key.consumeClick()) mc.setScreen(new Menu()); });
        HudRenderCallback.EVENT.register((g, delta) -> draw(g));
    }

    /** Прямоугольник со скруглёнными углами. */
    private static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    /** Тень, цветная рамка, тёмный фон и светящаяся шапка. */
    private static void panel(GuiGraphics g, int x, int y, int w, int h, int accent) {
        round(g, x + 2, y + 3, w, h, 0x50000000);
        round(g, x, y, w, h, accent);
        round(g, x + 1, y + 1, w - 2, h - 2, 0xF2161127);
        g.fillGradient(x + 2, y + 2, x + w - 2, y + 20, (accent & 0x00FFFFFF) | 0x50000000, 0x00000000);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, float part, int from, int to) {
        round(g, x, y, w, 7, 0xFF342B52);
        int fill = Math.round((w - 2) * Math.max(0, Math.min(1, part)));
        if (fill <= 0) return;
        g.fillGradient(x + 1, y + 1, x + 1 + fill, y + 6, from, to);
        g.fill(x + 1, y + 1, x + 1 + fill, y + 2, 0x70FFFFFF);
        g.fill(x + fill, y + 1, x + 1 + fill, y + 6, 0xFFFFFFFF);
    }

    /** Подпись слева, секунды справа, под ними полоска. Занимает 19 пикселей. */
    private static void timer(GuiGraphics g, Font font, int x, int y, int w, String label, int ticks, float part, int from, int to) {
        String time = seconds(ticks) + " с";
        g.drawString(font, label, x, y, 0xFFB9B0D6, false);
        g.drawString(font, time, x + w - font.width(time), y, from, true);
        bar(g, x, y + 11, w, part, from, to);
    }

    private static void chip(GuiGraphics g, Font font, int x, int y, int w, String text, int color) {
        round(g, x, y, w, 13, (color & 0x00FFFFFF) | 0x38000000);
        g.fill(x, y + 3, x + 2, y + 10, color);
        g.drawString(font, font.plainSubstrByWidth(text, w - 10), x + 6, y + 3, color, false);
    }

    private static void draw(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (hud == null || !hud.on() || mc.options.hideGui) return;
        Font font = mc.font;
        boolean active = hud.event() >= 0;
        boolean roles = active && !hud.first().isEmpty();
        int inner = W - 20;
        var title = font.split(Component.literal(active ? Events.ALL.get(hud.event()).name() : "Передышка"), inner);
        var lines = font.split(Component.literal(active ? Events.ALL.get(hud.event()).desc() : "Готовьтесь к следующему..."), inner);

        // высота = шапка + название + описание + роли + таймеры + нижний отступ
        int h = 22 + title.size() * 11 + 3 + lines.size() * 10 + (roles ? 34 : 0) + (active ? 25 : 0) + 8 + 18 + 10;
        int x = g.guiWidth() - W - 8, y = 8;
        boolean ending = active && hud.left() <= 100;
        int accent = !active ? 0xFF5EEAD4 : ending ? 0xFFFF5C7A : 0xFFB57BFF;
        panel(g, x, y, W, h, accent);

        g.drawCenteredString(font, "✦ СВЯЗАННЫЕ ✦", x + W / 2, y + 7, accent);
        g.fill(x + 14, y + 18, x + W - 14, y + 19, (accent & 0x00FFFFFF) | 0x60000000);

        int tx = x + 10, ty = y + 23;
        for (var line : title) { g.drawString(font, line, x + (W - font.width(line)) / 2, ty, 0xFFFFD76A, true); ty += 11; }
        ty += 3;
        for (var line : lines) { g.drawString(font, line, x + (W - font.width(line)) / 2, ty, 0xFFE9E4F7, false); ty += 10; }
        if (roles) {
            chip(g, font, tx, ty + 4, inner, "☠ Мучитель: " + hud.first(), 0xFFFF7A7A);
            chip(g, font, tx, ty + 19, inner, "☹ Жертва: " + hud.second(), 0xFF72CFFF);
            ty += 34;
        }
        ty += 8;
        if (active) {
            timer(g, font, tx, ty, inner, "Идёт прикол", hud.left(), hud.left() / (float) Prikol.DURATION,
                ending ? 0xFFFF5C7A : 0xFFFFD76A, ending ? 0xFFFF2D55 : 0xFFFF8A5C);
            ty += 25;
        }
        timer(g, font, tx, ty, inner, "До следующего", hud.next(), 1 - hud.next() / (float) Prikol.PERIOD, 0xFF5EEAD4, 0xFF4F8CFF);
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
            panel(g, x, 6, w, bottom - 6, 0xFFB57BFF);
            g.drawCenteredString(font, "✦ СВЯЗАННЫЕ ✦", width / 2, 13, 0xFFFFD166);
            g.enableScissor(x, top, x + w, bottom);
            int y = top + 4 - scroll;
            round(g, x + 8, y - 3, w - 16, 14, 0x405EEAD4);
            g.drawCenteredString(font, "ПАССИВНЫЕ", width / 2, y, 0xFF5EEAD4);
            y += 14;
            for (String s : PASSIVE) y = text(g, "• " + s, x + 10, y, w - 20, 0xFFE8E3F5);
            y += 8;
            round(g, x + 8, y - 3, w - 16, 14, 0x405EEAD4);
            g.drawCenteredString(font, "АКТИВНЫЕ (" + Events.ALL.size() + ")", width / 2, y, 0xFF5EEAD4);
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
