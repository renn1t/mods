package ru.prikol;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public final class Events {
    /** a и b: два игрока. Если roles = true, то a мучитель, b жертва. */
    public static final class Ctx {
        public ServerPlayer a, b;
        public int t;
        public boolean jumpA, jumpB, sneakA, sneakB;
        public int holder;
        ServerPlayer[] both() { return new ServerPlayer[] {a, b}; }
    }

    public record Ev(String name, String desc, boolean roles, Consumer<Ctx> start, Consumer<Ctx> tick, Consumer<Ctx> end) {}

    public static final List<Ev> ALL = new ArrayList<>();
    private static final Random R = new Random();
    private static final List<Entity> SPAWNED = new ArrayList<>();
    private static final Set<Holder<MobEffect>> EFFECTS = new HashSet<>();
    private static final Map<ResourceLocation, Holder<Attribute>> MODS = new HashMap<>();

    private static void add(String name, String desc, Consumer<Ctx> start, Consumer<Ctx> tick) {
        ALL.add(new Ev(name, desc, false, start, tick, c -> {}));
    }
    private static void role(String name, String desc, Consumer<Ctx> tick) {
        ALL.add(new Ev(name, desc, true, c -> {}, tick, c -> {}));
    }
    private static final Consumer<Ctx> NONE = c -> {};

    static void effect(ServerPlayer p, Holder<MobEffect> e, int amp, int ticks) {
        EFFECTS.add(e);
        p.addEffect(new MobEffectInstance(e, ticks, amp, false, false));
    }
    private static Consumer<Ctx> effects(Holder<MobEffect> e, int amp) {
        return c -> { for (ServerPlayer p : c.both()) effect(p, e, amp, Prikol.DURATION); };
    }
    private static void modify(ServerPlayer p, Holder<Attribute> attr, double amount) {
        AttributeInstance i = p.getAttribute(attr);
        if (i == null) return;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("prikol", "m" + attr.unwrapKey().map(k -> k.location().getPath().replace('.', '_')).orElse("x"));
        MODS.put(id, attr);
        i.removeModifier(id);
        i.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private static Consumer<Ctx> attrs(Holder<Attribute> attr, double amount) {
        return c -> { for (ServerPlayer p : c.both()) modify(p, attr, amount); };
    }
    static void sound(ServerPlayer p, SoundEvent s, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 1f, pitch);
    }
    static void toss(ServerPlayer p, double x, double y, double z) {
        Prikol.protect(p);
        p.setDeltaMovement(x, y, z);
        p.hurtMarked = true;
    }
    static Entity spawn(EntityType<?> type, ServerPlayer p, double dx, double dy, double dz) {
        Entity e = type.create(p.serverLevel());
        if (e == null) return null;
        e.moveTo(p.getX() + dx, p.getY() + dy, p.getZ() + dz, R.nextFloat() * 360, 0);
        p.serverLevel().addFreshEntity(e);
        SPAWNED.add(e);
        return e;
    }
    private static boolean near(Ctx c, double d) {
        return c.a.level() == c.b.level() && c.a.distanceTo(c.b) <= d;
    }
    private static void pull(ServerPlayer p, ServerPlayer to, double power) {
        if (p.level() != to.level()) return;
        var v = to.position().subtract(p.position()).normalize().scale(power);
        toss(p, v.x, v.y + 0.35, v.z);
    }
    private static void exchange(Ctx c) {
        ServerLevel la = c.a.serverLevel(), lb = c.b.serverLevel();
        double x = c.a.getX(), y = c.a.getY(), z = c.a.getZ();
        float yr = c.a.getYRot(), xr = c.a.getXRot();
        Prikol.protect(c.a); Prikol.protect(c.b);
        c.a.teleportTo(lb, c.b.getX(), c.b.getY(), c.b.getZ(), c.b.getYRot(), c.b.getXRot());
        c.b.teleportTo(la, x, y, z, yr, xr);
        sound(c.a, SoundEvents.ENDERMAN_TELEPORT, 1f);
        sound(c.b, SoundEvents.ENDERMAN_TELEPORT, 1f);
    }
    private static void turn(ServerPlayer p, float yaw, float pitch) {
        p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), yaw, pitch);
    }
    private static void shuffleHotbar(ServerPlayer p) {
        List<ItemStack> bar = new ArrayList<>();
        for (int i = 0; i < 9; i++) bar.add(p.getInventory().getItem(i));
        Collections.shuffle(bar);
        for (int i = 0; i < 9; i++) p.getInventory().setItem(i, bar.get(i));
    }

    static void cleanup(ServerPlayer[] players) {
        SPAWNED.forEach(Entity::discard);
        SPAWNED.clear();
        for (ServerPlayer p : players) {
            EFFECTS.forEach(p::removeEffect);
            MODS.forEach((id, attr) -> {
                AttributeInstance i = p.getAttribute(attr);
                if (i != null) i.removeModifier(id);
            });
            effect(p, MobEffects.SLOW_FALLING, 0, 120);
        }
    }

    static {
        // ===== СВЯЗКА =====
        add("Резиновая верёвка", "Отойдёте дальше 7 блоков, и вас швырнёт друг к другу.", NONE, c -> {
            if (c.t % 10 == 0 && !near(c, 7)) { pull(c.a, c.b, 1.1); pull(c.b, c.a, 1.1); sound(c.a, SoundEvents.SLIME_SQUISH, 0.7f); }
            if (c.t % 5 == 0 && near(c, 40)) for (int i = 1; i < 10; i++) {
                var v = c.a.position().lerp(c.b.position(), i / 10.0);
                c.a.serverLevel().sendParticles(ParticleTypes.END_ROD, v.x, v.y + 1, v.z, 1, 0, 0, 0, 0);
            }
        });
        add("Одинаковые полюса", "Вы магниты: подошли близко и разлетелись.", NONE, c -> {
            if (c.t % 10 == 0 && near(c, 4)) { pull(c.a, c.b, -1.4); pull(c.b, c.a, -1.4); sound(c.a, SoundEvents.ANVIL_LAND, 1.6f); }
        });
        add("Качели", "Один прыгнул, второй взлетел. Работает в обе стороны.", NONE, c -> {
            if (c.jumpA) toss(c.b, 0, 1.3, 0);
            if (c.jumpB) toss(c.a, 0, 1.3, 0);
        });
        add("Телепорт-пинг-понг", "Каждые 6 секунд вы меняетесь местами.", NONE, c -> { if (c.t % 120 == 60) exchange(c); });
        add("Неразлучники", "Рядом вы супербыстрые, врозь ползёте как черепахи.", NONE, c -> {
            for (ServerPlayer p : c.both()) {
                if (near(c, 4)) effect(p, MobEffects.MOVEMENT_SPEED, 2, 10);
                else effect(p, MobEffects.MOVEMENT_SLOWDOWN, 3, 10);
            }
        });
        add("Горячая картошка", "Ударь друга, чтобы передать картошку. Кто с ней в конце, тот улетает.",
            c -> c.holder = R.nextInt(2),
            c -> effect(c.both()[c.holder], MobEffects.GLOWING, 0, 5));
        ALL.set(ALL.size() - 1, new Ev(ALL.get(ALL.size() - 1).name(), ALL.get(ALL.size() - 1).desc(), false,
            ALL.get(ALL.size() - 1).start(), ALL.get(ALL.size() - 1).tick(),
            c -> { ServerPlayer p = c.both()[c.holder]; toss(p, 0, 2.2, 0); sound(p, SoundEvents.FIREWORK_ROCKET_BLAST, 1f); }));

        // ===== МУЧИТЕЛЬ И ЖЕРТВА =====
        role("Пульт катапульты", "Мучитель прыгает, жертва взлетает на 10 блоков.", c -> { if (c.jumpA) toss(c.b, 0, 1.3, 0); });
        role("Аркан", "Мучитель приседает, и жертва летит к нему.", c -> { if (c.sneakA) pull(c.b, c.a, 1.6); });
        role("Марионетка", "Куда смотрит мучитель, туда смотрит жертва.", c -> { if (c.t % 4 == 0) turn(c.b, c.a.getYRot(), c.a.getXRot()); });
        role("Радиоуправление", "Мучитель на шифте ведёт жертву туда, куда смотрит сам.", c -> {
            if (c.a.isShiftKeyDown() && c.t % 3 == 0) {
                var v = c.a.getLookAngle();
                toss(c.b, v.x * 0.45, c.b.getDeltaMovement().y, v.z * 0.45);
            }
        });
        role("Рука судьбы", "Мучитель приседает: у жертвы перемешивается хотбар.", c -> {
            if (c.sneakA) { shuffleHotbar(c.b); sound(c.b, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f); }
        });
        role("Выключатель", "Пока мучитель на шифте, жертва ничего не видит.", c -> {
            if (c.a.isShiftKeyDown()) effect(c.b, MobEffects.BLINDNESS, 0, 30);
        });
        role("Куриная пушка", "Мучитель прыгает: на голову жертве падают курицы.", c -> {
            if (c.jumpA) for (int i = 0; i < 3; i++) spawn(EntityType.CHICKEN, c.b, 0, 3, 0);
        });
        role("Клетка", "Мучитель приседает: жертва на 3 секунды в стеклянной клетке.", c -> {
            if (!c.sneakA) return;
            BlockPos f = c.b.blockPosition();
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL)
                for (int y = 0; y < 2; y++) Blocks2.place(c.b.serverLevel(), f.relative(d).above(y), Blocks.GLASS.defaultBlockState(), 60);
            Blocks2.place(c.b.serverLevel(), f.above(2), Blocks.GLASS.defaultBlockState(), 60);
        });

        // ===== МИР СОШЁЛ С УМА =====
        add("Чанк, прощай", "Чанк под ногами исчезает до бедрока и вырастает обратно, выталкивая вас наверх.",
            c -> Blocks2.chunk(R.nextBoolean() ? c.a : c.b), NONE);
        add("Минное поле дырок", "Каждые 8 секунд под одним из вас открывается дыра в пустоту. Спасатели поймают.", NONE, c -> {
            if (c.t % 160 == 40) Blocks2.hole(R.nextBoolean() ? c.a : c.b);
        });
        add("Каток", "Всё под ногами превращается в лёд.", NONE, c -> {
            for (ServerPlayer p : c.both()) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
                if (c.t % 3 == 0) Blocks2.paint(p.serverLevel(), p.blockPosition().offset(x, -1, z), Blocks.BLUE_ICE.defaultBlockState(), 60);
        });
        add("Батутный мир", "Пол стал слизью: прыг-скок.", NONE, c -> {
            for (ServerPlayer p : c.both()) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                if (p.onGround()) Blocks2.paint(p.serverLevel(), p.blockPosition().offset(x, -1, z), Blocks.SLIME_BLOCK.defaultBlockState(), 80);
        });
        add("Паутинный сюрприз", "В ногах то и дело появляется паутина.", NONE, c -> {
            if (c.t % 60 == 0) for (ServerPlayer p : c.both()) Blocks2.place(p.serverLevel(), p.blockPosition(), Blocks.COBWEB.defaultBlockState(), 40);
        });
        add("Радужные следы", "За вами остаётся стеклянный мост всех цветов.", NONE, c -> {
            var colors = new net.minecraft.world.level.block.Block[] {Blocks.RED_STAINED_GLASS, Blocks.YELLOW_STAINED_GLASS, Blocks.LIME_STAINED_GLASS, Blocks.BLUE_STAINED_GLASS};
            for (ServerPlayer p : c.both()) Blocks2.place(p.serverLevel(), p.blockPosition().below(), colors[(c.t / 5) % 4].defaultBlockState(), 60);
        });
        add("Гейзеры", "Каждые 5 секунд земля выстреливает вами в небо.", NONE, c -> {
            if (c.t % 100 == 50) for (ServerPlayer p : c.both()) { toss(p, 0, 1.8, 0); sound(p, SoundEvents.FIREWORK_ROCKET_BLAST, 0.6f); }
        });
        add("Ураган", "Ветер сносит вас в случайную сторону.", NONE, c -> {
            if (c.t % 50 == 0) {
                double x = R.nextDouble() * 2 - 1, z = R.nextDouble() * 2 - 1;
                for (ServerPlayer p : c.both()) toss(p, x, 0.5, z);
            }
        });

        // ===== ТЕЛО =====
        add("Гномы", "Вы крошечные.", attrs(Attributes.SCALE, -0.65), NONE);
        add("Великаны", "Вы огромные и никуда не влезаете.", attrs(Attributes.SCALE, 1.0), NONE);
        add("Лунная прогулка", "Гравитации почти нет.", attrs(Attributes.GRAVITY, -0.8), NONE);
        add("Свинцовые трусы", "Вы такие тяжёлые, что еле прыгаете.", attrs(Attributes.GRAVITY, 1.2), NONE);
        add("Длинные руки", "Ломаете и бьёте очень далеко.", c -> {
            attrs(Attributes.BLOCK_INTERACTION_RANGE, 3).accept(c);
            attrs(Attributes.ENTITY_INTERACTION_RANGE, 2).accept(c);
        }, NONE);
        add("Кенгуру", "Прыжки до небес.", effects(MobEffects.JUMP, 6), NONE);
        add("Энерджайзер", "Бегаете с бешеной скоростью.", effects(MobEffects.MOVEMENT_SPEED, 6), NONE);
        add("Кирка-бормашина", "Копаете мгновенно.", effects(MobEffects.DIG_SPEED, 9), NONE);
        add("Ватные руки", "Копаете мучительно долго.", effects(MobEffects.DIG_SLOWDOWN, 1), NONE);
        add("Кто выключил свет", "Темнота накатывает волнами.", effects(MobEffects.DARKNESS, 0), NONE);
        add("После карусели", "Всё плывёт перед глазами.", effects(MobEffects.CONFUSION, 0), NONE);
        add("Невидимки", "Ищите друг друга по звуку.", effects(MobEffects.INVISIBILITY, 0), NONE);
        add("Чих", "Апчхи! Отбрасывает назад и разворачивает.", NONE, c -> {
            if (c.t % 90 == 45) {
                ServerPlayer p = R.nextBoolean() ? c.a : c.b;
                sound(p, SoundEvents.PANDA_SNEEZE, 1f);
                turn(p, p.getYRot() + 180, 0);
                var v = p.getLookAngle();
                toss(p, v.x, 0.5, v.z);
            }
        });
        add("Горячие руки", "Хотбар перемешивается каждые 5 секунд.", NONE, c -> {
            if (c.t % 100 == 50) for (ServerPlayer p : c.both()) shuffleHotbar(p);
        });
        add("Замри!", "Прыгнул или присел: получай полёт.", NONE, c -> {
            if (c.t < 60) return;
            if (c.jumpA || c.sneakA) toss(c.a, 0, 1.6, 0);
            if (c.jumpB || c.sneakB) toss(c.b, 0, 1.6, 0);
        });

        // ===== ЖИВНОСТЬ И ШУМ =====
        add("Мама-овца", "Стадо овец считает вас мамой.", c -> {
            for (ServerPlayer p : c.both()) for (int i = 0; i < 5; i++) spawn(EntityType.SHEEP, p, i - 2, 0, 1);
        }, NONE);
        add("Дождь из лягушек", "Ква. Много ква.", NONE, c -> {
            if (c.t % 15 == 0) for (ServerPlayer p : c.both()) spawn(EntityType.FROG, p, R.nextInt(5) - 2, 6, R.nextInt(5) - 2);
        });
        add("Свиной эскорт", "Свиньи сыплются и визжат вокруг.", NONE, c -> {
            if (c.t % 60 == 0) for (ServerPlayer p : c.both()) { spawn(EntityType.PIG, p, 1, 1, 0); sound(p, SoundEvents.PIG_AMBIENT, 1.8f); }
        });
        add("Козий хор", "Каждый прыжок орёт козой.", NONE, c -> {
            if (c.jumpA) sound(c.a, SoundEvents.GOAT_SCREAMING_AMBIENT, 1.4f);
            if (c.jumpB) sound(c.b, SoundEvents.GOAT_SCREAMING_AMBIENT, 0.7f);
        });
        add("Это был крипер?", "За спиной шипит. Настоящий или нет?", NONE, c -> {
            if (c.t % 110 == 30) sound(R.nextBoolean() ? c.a : c.b, SoundEvents.CREEPER_PRIMED, 1f);
        });
        add("Праздничный пук", "Прыжки с конфетти и отрыжкой.", NONE, c -> {
            for (ServerPlayer p : c.both()) if (p == c.a ? c.jumpA : c.jumpB) {
                p.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY(), p.getZ(), 80, 0.5, 0.3, 0.5, 0.3);
                sound(p, SoundEvents.PLAYER_BURP, 0.6f);
            }
        });
    }
}
