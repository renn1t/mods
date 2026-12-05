package ru.prikol;

import com.mojang.brigadier.context.CommandContext;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class Prikol implements ModInitializer {
    public static final int DURATION = 30 * 20;  // прикол идёт 30 секунд
    public static final int PERIOD = 45 * 20;    // новый прикол каждые 45 секунд

    private static boolean on;
    private static int clock, now, wallSafe, current = -1;
    private static UUID first, second;
    private static final Events.Ctx CTX = new Events.Ctx();
    private static final Deque<Integer> BAG = new ArrayDeque<>();
    private static final Map<UUID, Integer> PROTECT = new HashMap<>();
    private static final Map<UUID, Integer> JUMPS = new HashMap<>();
    private static final Map<UUID, Boolean> SNEAK = new HashMap<>();
    private static final Map<UUID, Vec3> SAFE = new HashMap<>();
    private static final Random R = new Random();

    /** Нет урона за падение, вызванное приколом: защита держится до приземления. */
    static void protect(ServerPlayer p) { PROTECT.put(p.getUUID(), now + 20); }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(Hud.TYPE, Hud.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> { stop(server); Blocks2.restoreAll(); });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer p)) return true;
            // чтобы не задохнуться в блоках после смены размера или клетки
            if (source.is(DamageTypes.IN_WALL) && (current >= 0 || now < wallSafe)) return false;
            if (PROTECT.getOrDefault(p.getUUID(), 0) < now) return true;
            return !(source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.FLY_INTO_WALL));
        });

        AttackEntityCallback.EVENT.register((player, world, hand, target, hit) -> {
            if (on && player instanceof ServerPlayer p && target instanceof ServerPlayer other) {
                if (current >= 0 && Events.ALL.get(current).name().equals("Горячая картошка")) {
                    ServerPlayer[] pair = CTX.both();
                    if (pair[CTX.holder].getUUID().equals(p.getUUID())) CTX.holder = 1 - CTX.holder;
                }
                // пассивка: пощёчина иногда запускает друга
                if (R.nextInt(8) == 0) { Events.toss(other, 0, 1.2, 0); Events.sound(other, SoundEvents.SLIME_SQUISH, 1.5f); }
            }
            return InteractionResult.PASS;
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
            if (on && player instanceof ServerPlayer p) passive(p, state);
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> dispatcher.register(
            Commands.literal("prikol")
                .then(Commands.literal("start").executes(c -> command(c, "start")))
                .then(Commands.literal("stop").executes(c -> command(c, "stop")))
                .then(Commands.literal("next").executes(c -> command(c, "next")))));
    }

    private int command(CommandContext<CommandSourceStack> c, String what) {
        MinecraftServer server = c.getSource().getServer();
        if (what.equals("stop")) { stop(server); on = false; send(server); say(server, "Приколы выключены."); }
        if (what.equals("start")) { stop(server); on = true; clock = PERIOD - 100; say(server, "Приколы включены! Первый через 5 секунд."); }
        if (what.equals("next") && on) { stop(server); clock = PERIOD; }
        return 1;
    }

    private static void say(MinecraftServer server, String text) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            p.sendSystemMessage(Component.literal("✦ " + text).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    private static ServerPlayer other(ServerPlayer p) {
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) if (o != p) return o;
        return null;
    }

    private static void note(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.YELLOW), true);
    }

    /** Пассивные механики: работают всегда, пока приколы включены. */
    private static void passive(ServerPlayer p, BlockState s) {
        ServerPlayer f = other(p);
        if (f == null || f.isSpectator()) return;
        if (s.is(BlockTags.LEAVES) && R.nextInt(4) == 0) {
            Blocks2.hole(f); protect(f); note(f, "Друг тронул листву... держись!");
        } else if (s.is(BlockTags.LOGS) && R.nextInt(6) == 0) {
            Events.toss(f, 0, 1.3, 0); note(f, "Дерево мстит: полетели!");
        } else if ((s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE)) && R.nextInt(25) == 0) {
            Events.sound(f, SoundEvents.CREEPER_PRIMED, 1f); note(f, "Тс-с... кто это шипит?");
        } else if ((s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK)) && R.nextInt(10) == 0) {
            Events.spawn(EntityType.CHICKEN, f, 0, 2, 0); note(f, "Из земли друга вылезла твоя курица");
        } else if ((s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL)) && R.nextInt(10) == 0) {
            Events.effect(f, MobEffects.BLINDNESS, 0, 60); note(f, "Песок в глаза!");
        } else if (s.is(BlockTags.FLOWERS)) {
            Events.effect(f, MobEffects.CONFUSION, 0, 120); note(f, "Апчхи, аллергия на цветочки друга");
        } else if ((s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.COPPER_ORES)) && R.nextInt(3) == 0) {
            Events.effect(f, MobEffects.MOVEMENT_SPEED, 3, 100); note(f, "Друг нашёл руду, ты в восторге!");
        } else if (s.is(BlockTags.DIAMOND_ORES)) {
            Events.toss(f, 0, 2.0, 0); note(f, "АЛМАЗЫ! Салют из тебя!");
        }
    }

    private void tick(MinecraftServer server) {
        now++;
        Blocks2.tick();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        for (ServerPlayer p : players) {
            UUID id = p.getUUID();
            if (p.onGround()) SAFE.put(id, p.position());
            else if (PROTECT.getOrDefault(id, 0) >= now) PROTECT.put(id, Math.max(PROTECT.get(id), now + 10));
            // спасатели: поймать до того, как пустота начнёт убивать
            if (on && p.getY() < p.serverLevel().getMinBuildHeight() - 8 && SAFE.containsKey(id)) {
                Vec3 s = SAFE.get(id);
                protect(p);
                p.fallDistance = 0;
                p.setDeltaMovement(Vec3.ZERO);
                Blocks2.restoreAll();
                p.teleportTo(s.x, s.y + 1.5, s.z);
                note(p, "Спасатели успели!");
            }
        }
        if (on) game(server, players);
        if (now % 5 == 0) send(server);
    }

    private void game(MinecraftServer server, List<ServerPlayer> players) {
        if (players.size() < 2) { if (current >= 0) stop(server); clock = 0; return; }
        if (current >= 0) {
            CTX.a = server.getPlayerList().getPlayer(first);
            CTX.b = server.getPlayerList().getPlayer(second);
            if (CTX.a == null || CTX.b == null || !CTX.a.isAlive() || !CTX.b.isAlive()) { stop(server); return; }
        }
        clock++;
        if (clock >= PERIOD) { begin(server, players); return; }
        if (current < 0) { edges(players.get(0), players.get(1)); return; }

        edges(CTX.a, CTX.b);
        // высокие прыжки от этих приколов тоже не должны ранить
        String name = Events.ALL.get(current).name();
        if (name.equals("Кенгуру") || name.equals("Лунная прогулка")) {
            if (CTX.jumpA) protect(CTX.a);
            if (CTX.jumpB) protect(CTX.b);
        }
        CTX.t++;
        Events.ALL.get(current).tick().accept(CTX);
        if (CTX.t >= DURATION) {
            Events.ALL.get(current).end().accept(CTX);
            stop(server);
        }
    }

    private void edges(ServerPlayer a, ServerPlayer b) {
        CTX.jumpA = jumped(a); CTX.jumpB = jumped(b);
        CTX.sneakA = sneaked(a); CTX.sneakB = sneaked(b);
    }
    private boolean jumped(ServerPlayer p) {
        int v = p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
        Integer old = JUMPS.put(p.getUUID(), v);
        return old != null && v > old;
    }
    private boolean sneaked(ServerPlayer p) {
        boolean v = p.isShiftKeyDown();
        Boolean old = SNEAK.put(p.getUUID(), v);
        return v && Boolean.FALSE.equals(old);
    }

    private void begin(MinecraftServer server, List<ServerPlayer> players) {
        clock = 0;  // таймер начинается заново
        stop(server);
        List<ServerPlayer> pick = new ArrayList<>(players);
        pick.removeIf(p -> p.isSpectator() || !p.isAlive());
        if (pick.size() < 2) return;
        Collections.shuffle(pick);
        if (BAG.isEmpty()) {  // без повторов, пока не выпадут все
            List<Integer> all = new ArrayList<>();
            for (int i = 0; i < Events.ALL.size(); i++) all.add(i);
            Collections.shuffle(all);
            BAG.addAll(all);
        }
        current = BAG.pop();
        CTX.a = pick.get(0); CTX.b = pick.get(1); CTX.t = 0;
        first = CTX.a.getUUID(); second = CTX.b.getUUID();
        edges(CTX.a, CTX.b);

        Events.Ev e = Events.ALL.get(current);
        for (ServerPlayer p : players) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(e.name()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(e.desc())));
            p.sendSystemMessage(Component.literal("▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬").withStyle(ChatFormatting.DARK_PURPLE));
            p.sendSystemMessage(Component.literal("✦ " + e.name()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            p.sendSystemMessage(Component.literal(e.desc()).withStyle(ChatFormatting.WHITE));
            if (e.roles()) {
                p.sendSystemMessage(Component.literal("Мучитель: " + CTX.a.getScoreboardName()).withStyle(ChatFormatting.RED));
                p.sendSystemMessage(Component.literal("Жертва: " + CTX.b.getScoreboardName()).withStyle(ChatFormatting.AQUA));
            }
            Events.sound(p, SoundEvents.PLAYER_LEVELUP, 1.5f);
        }
        e.start().accept(CTX);
    }

    private static void stop(MinecraftServer server) {
        if (current >= 0) wallSafe = now + 100;
        current = -1;
        Events.cleanup(server.getPlayerList().getPlayers().toArray(new ServerPlayer[0]));
    }

    private static void send(MinecraftServer server) {
        boolean roles = current >= 0 && Events.ALL.get(current).roles();
        Hud hud = new Hud(on, current, current < 0 ? 0 : DURATION - CTX.t, Math.max(0, PERIOD - clock),
            roles ? CTX.a.getScoreboardName() : "", roles ? CTX.b.getScoreboardName() : "");
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (ServerPlayNetworking.canSend(p, Hud.TYPE)) ServerPlayNetworking.send(p, hud);
    }
}
