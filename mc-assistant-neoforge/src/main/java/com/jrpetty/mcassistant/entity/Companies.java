package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.BattleModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] An army's companies: the unit a commander orders about, and what keeps a company a company.
 *
 * <p><b>The companies.</b> When an army takes the field (Campaigns' muster, or the defenders at their gate) its fighters
 * are told off into companies by what they carry: the <b>shields</b> (a shield in hand), the <b>pikes</b> (a polearm),
 * the <b>militia</b> (a blade and nothing else), the <b>archers</b> (bows and crossbows), the <b>cavalry</b> (up on the
 * town's horses), the <b>engineers</b> (for a siege: the ladders, the tower, the mine and the engines; a few of the line's
 * weakest) and the <b>medics</b>. A company is a dozen at most (bigger kinds split), and never more than the config's
 * battleScale all told: the rest fight on paper beside them. Each has a sergeant if it has one among it, and a standard:
 * one of its men (never a shield, if it has any other) carries a banner on its pole, the army's colour with the
 * company's charge (archers a chevron, shields a cross, pikes a pale, cavalry a bend, engineers a field of bricks,
 * militia a border, medics a red cross on white), lent for the campaign and taken back after it (WarDress).
 *
 * <p><b>The shapes.</b> Each kind has its own: the shields lock into a <b>shield wall</b>, two deep and shoulder to
 * shoulder, shields up while it holds; the pikes form a hollow <b>square</b> facing every way; the archers an open
 * <b>line</b> of two staggered ranks; the cavalry a <b>wedge</b>; the militia a plain line; the engineers and medics a
 * loose knot. On the march every company goes in <b>column</b>, three abreast, its standard at its head (Campaigns).
 *
 * <p><b>Orders.</b> Hold; move here (the company walks there in its shape: its mark moves on only while most of its men
 * keep up, so the shape holds the whole way); fall back (the same, facing the enemy, stepping back); charge (at a run
 * at the nearest enemy company, or a place, each man at the nearest of theirs once close; the cavalry throw up dust);
 * volley (the archers draw together and loose a high arc at a place, over a wall if need be; Barrages); deploy (the
 * engineers to the siege works: SiegeWorks); fire at (the engineers' engines at a place: SiegeApi). A company with an
 * order of its own is <b>commanded</b>: the battle's conductor (Battles) leaves its men to it, till it is told to rejoin
 * the line. Orders come from a player who leads the town (or one fighting in that company, or an operator) with the War
 * Banner (WarCommand), and from the army's own Captain by its character (WarCommand.captain): a reckless one charges,
 * a timid one holds and falls back early, a shrewd one goes round the flank and keeps a reserve.
 *
 * <p><b>Morale.</b> Each company has its own, from its army's: every man of it beaten down shakes it (an officer or its
 * standard more), so do arrows falling on it, an enemy on its flank or behind it, and a company of its own running; it
 * steadies a little while nothing happens. Under its breaking point (by its Captain's character: a reckless one's men
 * stand longer, a timid one's go sooner) with a quarter of its men down, it <b>routs</b>: everybody for home, the standard
 * with them, and the companies near it shaken. Its rout shakes the whole army (Battles' own reckoning).
 *
 * <p><b>Its cost.</b> Nothing with no army in the field. With one, a company's beat twice a second (a few dozen numbers
 * and a map look-up for each of its men); a company nobody is near (no player within battleView) beats every two
 * seconds and leaves its men to the fighter's own catch-up (Armies.walk). Kept with nothing: the companies are told off
 * again from the army after a restart, their orders forgotten.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Companies {

    private Companies() {}

    /** A company's kind. */
    public enum Kind {
        MILITIA("militia", "M", Shape.LINE),
        SHIELDS("shields", "S", Shape.SHIELD_WALL),
        PIKES("pikes", "P", Shape.PIKE_SQUARE),
        ARCHERS("archers", "A", Shape.ARCHER_LINE),
        CAVALRY("cavalry", "C", Shape.WEDGE),
        ENGINEERS("engineers", "E", Shape.LOOSE),
        MEDICS("medics", "+", Shape.LOOSE);

        public final String words, mark;
        public final Shape shape;

        Kind(String words, String mark, Shape shape) {
            this.words = words;
            this.mark = mark;
            this.shape = shape;
        }

        /** Does it fight hand to hand when it charges? */
        public boolean melee() { return this == MILITIA || this == SHIELDS || this == PIKES || this == CAVALRY; }
    }

    /** How a company stands. */
    public enum Shape {
        COLUMN("in column"), LINE("in line"), SHIELD_WALL("in a shield wall"), PIKE_SQUARE("in a pike square"),
        ARCHER_LINE("in an open line"), WEDGE("in a wedge"), LOOSE("loose");

        public final String words;
        Shape(String words) { this.words = words; }
    }

    /** What a company has been told to do. */
    public enum Order {
        HOLD("hold"), MOVE("move"), VOLLEY("volley"), CHARGE("charge"), FALL_BACK("fall back"), DEPLOY("deploy"), FIRE_AT("fire at"), REJOIN("rejoin the line");

        public final String words;
        Order(String words) { this.words = words; }
    }

    /** How a company's nerve stands. */
    public enum Spirit { STEADY, SHAKEN, ROUTED }

    /** How its Captain fights (WarCommand.captain), read off its character (Temperament). */
    public enum Style {
        RECKLESS("reckless: charges early, stands long"), CAUTIOUS("cautious: holds, volleys, falls back early"),
        CUNNING("cunning: goes round the flank, keeps a reserve"), STEADY("steady: by the book");

        public final String words;
        Style(String words) { this.words = words; }
    }

    /** The most in one company. */
    public static final int MOST = 12;
    /** A company's beat (ticks) when watched; and when nobody is near. */
    static final int BEAT = 10, FAR_BEAT = 40;
    /** Its mark's step a beat: in step, at a run (a charge), back (falling back). */
    static final double STEP = 0.6, RUN = 2.2, BACK = 0.45;
    /** Most of its men within this of their places, or the mark waits for them. */
    static final double KEEP_UP = 2.6;
    static final double KEEP_SHARE = 0.65;
    /** How close a charge gets before each man goes at the nearest of theirs. */
    static final double CLOSE = 7.0;
    /** Morale knocks: a man down, an officer or the standard down, an enemy on the flank, a company of ours running. */
    static final int DOWN_KNOCK = 7, OFFICER_KNOCK = 12, FLANK_KNOCK = 12, ROUT_KNOCK = 12;

    /** One company. */
    public static final class Company {
        final String id;
        final UUID town;
        final Kind kind;
        final List<UUID> men = new ArrayList<>();
        @Nullable UUID bearer, leader;
        Shape shape;
        Order order = Order.HOLD;
        /** Its mark (the middle of its front rank) and which way it faces (a unit vector), and where it is going. */
        double x, z, fx = 0, fz = 1, gx, gz;
        @Nullable BlockPos target;
        @Nullable String targetCompany;
        int morale = 60, start, lost, flankKnocks;
        Spirit spirit = Spirit.STEADY;
        Style style = Style.STEADY;
        boolean commanded, reserve, placed;
        /** Who gave its last order, and when; how many volleys it has loosed; fire arrows. */
        String orderedBy = "";
        long orderedAt, lastBeat, drawAt = -1, lastVolley = -1000;
        int volleys;
        boolean fireArrows;
        /** Players fighting in its ranks. */
        final List<UUID> players = new ArrayList<>();

        Company(String id, UUID town, Kind kind) {
            this.id = id;
            this.town = town;
            this.kind = kind;
            this.shape = kind.shape;
        }

        public String id() { return id; }
        public UUID town() { return town; }
        public Kind kind() { return kind; }
        public Shape shape() { return shape; }
        public Order order() { return order; }
        public Spirit spirit() { return spirit; }
        public Style style() { return style; }
        public int morale() { return morale; }
        public boolean commanded() { return commanded; }
        public List<UUID> men() { return men; }
        @Nullable public UUID bearer() { return bearer; }
        public double x() { return x; }
        public double z() { return z; }
        public double[] facing() { return new double[]{ fx, fz }; }
        public double[] goal() { return new double[]{ gx, gz }; }
        @Nullable public BlockPos target() { return target; }
        public int volleys() { return volleys; }
        public int lost() { return lost; }
        public int start() { return start; }
        /** Its next volleys lit, or not (the War Banner's fire box). */
        public void fireArrows(boolean on) { fireArrows = on; }

        /** "Ashby's archers (2)". */
        public String name() {
            return Villages.name(town) + "'s " + kind.words + (id.endsWith("1") ? "" : " (" + id.substring(id.length() - 1) + ")");
        }

        /** Its men on their feet in the field. */
        int standing() {
            int n = 0;
            for (UUID id : men) {
                Armies.Fighter f = Armies.fighter(id);
                if (f != null && !f.down()) n++;
            }
            return n;
        }

        /** The breaking point of its nerve, by its Captain's way. */
        int breaking() {
            return switch (style) {
                case RECKLESS -> 15;
                case CAUTIOUS -> 32;
                case CUNNING -> 24;
                case STEADY -> 25;
            };
        }
    }

    /** Every company in the field, by its army's town. */
    private static final Map<UUID, List<Company>> FORMED = new ConcurrentHashMap<>();
    /** Every man under a company, to his company. */
    private static final Map<UUID, Company> OF = new ConcurrentHashMap<>();

    public static void resetForTests() {
        FORMED.clear();
        OF.clear();
        watchForTests = null;
    }

    /** The town's companies in the field (empty with none). */
    public static List<Company> of(UUID town) {
        List<Company> l = FORMED.get(town);
        return l == null ? List.of() : l;
    }

    /** Has the town's army been told off into companies (even into none)? */
    public static boolean formed(UUID town) {
        return FORMED.containsKey(town);
    }

    /** Every company in the field. */
    public static List<Company> all() {
        List<Company> out = new ArrayList<>();
        for (List<Company> l : FORMED.values()) out.addAll(l);
        return out;
    }

    /** A company by its id ("A2"), in any town's army. */
    @Nullable
    public static Company byId(String id) {
        for (List<Company> l : FORMED.values()) for (Company c : l) if (c.id.equalsIgnoreCase(id)) return c;
        return null;
    }

    /** The company this man is in, or null. */
    @Nullable
    public static Company companyOf(UUID man) {
        return man == null ? null : OF.get(man);
    }

    /** [warcommand] A man gone from the army (a deserter): out of his company for good. */
    static void dropMan(UUID man) {
        Company c = OF.remove(man);
        if (c == null) return;
        c.men.remove(man);
        if (man.equals(c.leader)) c.leader = null;
        if (man.equals(c.bearer)) c.bearer = null;
    }

    /** Has this fighter's company orders of its own (the battle's conductor leaves it be)? */
    public static boolean commanded(UUID man) {
        if (OF.isEmpty()) return false;
        Company c = OF.get(man);
        return c != null && (c.commanded || c.spirit == Spirit.ROUTED);
    }

    // ------------------------------------------------------------------ telling off

    /**
     * Tell the army off into its companies (again, if it was: who is in what as it stands now). The kind of each man by
     * what it carries; the standards lent and handed out; the Captain's way read. Its companies.
     */
    public static List<Company> form(ServerLevel level, Armies.Army a, boolean siege) {
        disband(level, a.town, false);
        Map<Kind, List<Armies.Fighter>> by = new LinkedHashMap<>();
        for (Kind k : Kind.values()) by.put(k, new ArrayList<>());
        int cap = WarSafety.scale(), n = 0;
        List<Armies.Fighter> line = new ArrayList<>();
        for (Armies.Fighter f : a.fighters) {
            if (f.dead || f.order == Armies.Order.CAPTIVE) continue;
            if (f.rank == Armies.Rank.CAPTAIN || f.rank == Armies.Rank.BEARER) continue;   // the Captain and the army's standard stand apart
            if (n >= cap) break;
            n++;
            Kind k = kindOf(level, f);
            if (k == Kind.MILITIA || k == Kind.SHIELDS) line.add(f);
            by.get(k).add(f);
        }
        // A siege wants engineers: the weakest of the militia (else the shields), three to six of them.
        if (siege && by.get(Kind.ENGINEERS).isEmpty()) {
            List<Armies.Fighter> pool = new ArrayList<>(by.get(Kind.MILITIA));
            if (pool.size() < 3) pool.addAll(by.get(Kind.SHIELDS));
            pool.sort((x, y) -> Integer.compare(x.power, y.power));
            int want = Math.max(3, Math.min(6, pool.size() / 3));
            for (int i = 0; i < want && i < pool.size(); i++) {
                Armies.Fighter f = pool.get(i);
                by.get(Kind.MILITIA).remove(f);
                by.get(Kind.SHIELDS).remove(f);
                by.get(Kind.ENGINEERS).add(f);
            }
        }
        Style style = styleOf(level, a);
        List<Company> out = new ArrayList<>();
        String letter = letterFor(a.town);
        int seq = 0;
        for (Map.Entry<Kind, List<Armies.Fighter>> e : by.entrySet()) {
            List<Armies.Fighter> fs = e.getValue();
            if (fs.isEmpty()) continue;
            int parts = (fs.size() + MOST - 1) / MOST;
            for (int p = 0; p < parts; p++) {
                seq++;
                Company c = new Company(letter + seq, a.town, e.getKey());
                c.style = style;
                c.morale = Math.max(30, Math.min(95, a.morale + (style == Style.RECKLESS ? 8 : style == Style.CAUTIOUS ? -4 : 0)));
                int from = p * fs.size() / parts, to = (p + 1) * fs.size() / parts;
                for (Armies.Fighter f : fs.subList(from, to)) {
                    c.men.add(f.id);
                    OF.put(f.id, c);
                    if (f.rank == Armies.Rank.SERGEANT && c.leader == null) c.leader = f.id;
                }
                c.start = c.men.size();
                out.add(c);
            }
        }
        // The weakest company of the line held back as the reserve (an army of three companies and more).
        if (out.size() >= 3) {
            Company weakest = null;
            for (Company c : out) if (c.kind == Kind.MILITIA && (weakest == null || c.men.size() < weakest.men.size())) weakest = c;
            if (weakest != null) weakest.reserve = true;
        }
        FORMED.put(a.town, out);
        Armies.Fighter chief = a.officer(Armies.Rank.CAPTAIN);
        if (chief != null) PastWars.commander(a.town, a.enemy, chief.what(), style.words.split(":")[0]);
        for (Company c : out) standard(level, a, c);
        place(level, a, out);
        Villages.Village home = Villages.get(a.town);
        if (home != null && !out.isEmpty()) {
            FeatHints.hint(level, a.town, home.centre(), "battle_companies", "The army is told off into companies, each under its banner. "
                + "A War Banner (a gold ingot, a banner, a stick) gives them orders; the board's War room shows the field.");
        }
        return out;
    }

    /**
     * [siege408] The fighting done and the army turning for home: every company falls in again, the ones that broke and the ones
     * under somebody's own orders too (columnOrder leaves both out, and they stood on at the enemy's gate while the rest went home).
     */
    static void fallIn(Armies.Army a) {
        for (Company c : FORMED.getOrDefault(a.town, List.of())) {
            c.commanded = false;
            c.orderedBy = "";
            c.order = Order.HOLD;
            c.target = null;
            c.targetCompany = null;
            c.spirit = Spirit.STEADY;
        }
        for (Armies.Fighter f : a.fighters) {
            if (f.dead || f.order != Armies.Order.ROUT && f.order != Armies.Order.ENGAGE) continue;
            f.order = Armies.Order.PLACE;
            f.foe = null;
        }
    }

    /** The company letters: each town's its own, by its name's first letter (two towns alike get the next free one). */
    static String letterFor(UUID town) {
        String name = Villages.name(town);
        char ch = name.isEmpty() ? 'X' : Character.toUpperCase(name.charAt(0));
        if (ch < 'A' || ch > 'Z') ch = 'X';
        for (int i = 0; i < 26; i++) {
            char c = (char) ('A' + (ch - 'A' + i) % 26);
            boolean used = false;
            for (Map.Entry<UUID, List<Company>> e : FORMED.entrySet()) {
                if (e.getKey().equals(town)) continue;
                for (Company co : e.getValue()) if (co.id.charAt(0) == c) used = true;
            }
            if (!used) return String.valueOf(c);
        }
        return String.valueOf(ch);
    }

    /** What a man is, by its kit and its place. */
    static Kind kindOf(ServerLevel level, Armies.Fighter f) {
        if (f.role == BattleModel.Role.MEDIC) return Kind.MEDICS;
        if (f.role == BattleModel.Role.ARCHER) return Kind.ARCHERS;
        if (f.role == BattleModel.Role.RIDER) return Kind.CAVALRY;
        Entity e = level.getEntity(f.id);
        if (e instanceof VillageFolkEntity g) {
            if (g.isPassenger()) return Kind.CAVALRY;
            if (g.getMainHandItem().getItem() instanceof com.jrpetty.mcassistant.item.PolearmItem
                || g.countMatching(s -> s.getItem() instanceof com.jrpetty.mcassistant.item.PolearmItem) > 0) return Kind.PIKES;
            if (g.getOffhandItem().getItem() instanceof ShieldItem) return Kind.SHIELDS;
        }
        return Kind.MILITIA;
    }

    /** The army's Captain's way of fighting, by its character (and, with no Captain about, its town's temper). */
    static Style styleOf(ServerLevel level, Armies.Army a) {
        Armies.Fighter cap = a.officer(Armies.Rank.CAPTAIN);
        if (cap != null && level.getEntity(cap.id) instanceof VillageFolkEntity e) {
            EnumSet<Temperament.Mark> m = Temperament.marks(e);
            if (m.contains(Temperament.Mark.RECKLESS) || m.contains(Temperament.Mark.QUARRELSOME)) return Style.RECKLESS;
            if (m.contains(Temperament.Mark.TIMID)) return Style.CAUTIOUS;
            if (m.contains(Temperament.Mark.SHREWD) || m.contains(Temperament.Mark.CLEVER)) return Style.CUNNING;
        }
        if (a.boldness >= 2) return Style.RECKLESS;
        if (a.boldness <= -2) return Style.CAUTIOUS;
        return a.cunning ? Style.CUNNING : Style.STEADY;
    }

    /** The army's companies out of the field: their standards back, their men the conductor's again. */
    public static void disband(ServerLevel level, UUID town, boolean undressStandards) {
        List<Company> l = FORMED.remove(town);
        if (l == null) return;
        for (Company c : l) {
            for (UUID m : c.men) {
                OF.remove(m, c);
                Armies.Fighter f = Armies.fighter(m);
                if (f != null) f.climb = false;
            }
            if (undressStandards && c.bearer != null && level.getEntity(c.bearer) instanceof VillageFolkEntity e) WarDress.undress(e);
        }
    }

    // ------------------------------------------------------------------ the standards

    /** The company's charge on its banner. */
    static ResourceKey<BannerPattern> charge(Kind k) {
        return switch (k) {
            case ARCHERS -> BannerPatterns.TRIANGLE_BOTTOM;
            case SHIELDS -> BannerPatterns.STRAIGHT_CROSS;
            case PIKES -> BannerPatterns.STRIPE_CENTER;
            case CAVALRY -> BannerPatterns.STRIPE_DOWNRIGHT;
            case ENGINEERS -> BannerPatterns.BRICKS;
            case MEDICS -> BannerPatterns.STRAIGHT_CROSS;
            default -> BannerPatterns.BORDER;
        };
    }

    /** A company's banner: the army's colour (white for the medics) with its charge in a colour that shows on it. */
    public static ItemStack banner(ServerLevel level, DyeColor field, Kind k) {
        DyeColor base = k == Kind.MEDICS ? DyeColor.WHITE : field;
        DyeColor on = k == Kind.MEDICS ? DyeColor.RED : light(base) ? DyeColor.BLACK : DyeColor.WHITE;
        ItemStack s = new ItemStack(Heraldry.bannerItem(base));
        var reg = level.registryAccess().registryOrThrow(Registries.BANNER_PATTERN);
        var holder = reg.getHolder(charge(k));
        if (holder.isPresent()) s.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers.Builder().add(holder.get(), on).build());
        return s;
    }

    static boolean light(DyeColor c) {
        return switch (c) {
            case WHITE, YELLOW, LIME, LIGHT_GRAY, PINK, LIGHT_BLUE, ORANGE -> true;
            default -> false;
        };
    }

    /** One of the company carries its banner (lent over whatever was in its other hand); none for a company of one. */
    static void standard(ServerLevel level, Armies.Army a, Company c) {
        if (c.men.size() < 2) return;
        UUID pick = null;
        for (UUID m : c.men) {
            if (!(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            if (m.equals(c.leader)) continue;
            if (c.kind == Kind.ARCHERS || !(e.getOffhandItem().getItem() instanceof ShieldItem)) { pick = m; break; }
            if (pick == null) pick = m;
        }
        if (pick == null || !(level.getEntity(pick) instanceof VillageFolkEntity e)) return;
        c.bearer = pick;
        if (e.getOffhandItem().getItem() instanceof BannerItem && WarDress.dressed(e.getOffhandItem())) return;
        ItemStack flag = banner(level, WarDress.fieldOf(a), c.kind);
        e.setItemSlot(EquipmentSlot.OFFHAND, WarDress.lendOver(level.registryAccess(), flag, e.getOffhandItem().copy()));
    }

    // ------------------------------------------------------------------ the shapes

    /**
     * The mark of the k-th of n in this shape: {across (to its right), depth (forward +), turn (degrees off the
     * company's facing, for a square's faces)}.
     */
    public static double[] slot(Shape s, int k, int n) {
        switch (s) {
            case COLUMN -> {
                int abreast = 3, row = k / abreast, col = k % abreast;
                return new double[]{ (col - 1) * 1.5, -row * 1.8, 0 };
            }
            case SHIELD_WALL -> {
                int per = Math.max(1, (n + 1) / 2), row = k / per, col = k % per;
                int inRow = Math.min(per, n - row * per);
                return new double[]{ (col - (inRow - 1) / 2.0) * 0.95, -row * 1.1, 0 };
            }
            case PIKE_SQUARE -> {
                int side = Math.max(1, (n + 3) / 4), face = k / side, at = k % side;
                double half = Math.max(1.2, side * 0.6);
                double along = (at - (side - 1) / 2.0) * 1.2;
                return switch (face) {
                    case 0 -> new double[]{ along, 0, 0 };
                    case 1 -> new double[]{ half, -half + along, -90 };
                    case 2 -> new double[]{ -along, -2 * half, 180 };
                    default -> new double[]{ -half, -half - along, 90 };
                };
            }
            case ARCHER_LINE -> {
                int per = Math.max(1, (n + 1) / 2), row = k / per, col = k % per;
                int inRow = Math.min(per, n - row * per);
                return new double[]{ (col - (inRow - 1) / 2.0) * 1.7 + (row % 2) * 0.85, -row * 1.6, 0 };
            }
            case WEDGE -> {
                int r = (int) Math.floor((Math.sqrt(8.0 * k + 1) - 1) / 2), first = r * (r + 1) / 2, at = k - first;
                return new double[]{ (at - r / 2.0) * 2.2, -r * 2.4, 0 };
            }
            case LOOSE -> {
                int per = Math.max(1, (int) Math.ceil(Math.sqrt(n))), row = k / per, col = k % per;
                double jitter = ((k * 37) % 7 - 3) * 0.15;
                return new double[]{ (col - (per - 1) / 2.0) * 2.4 + jitter, -row * 2.4 - jitter, 0 };
            }
            default -> {
                int per = Math.max(1, Math.min(8, (n + 1) / 2)), row = k / per, col = k % per;
                int inRow = Math.min(per, n - row * per);
                return new double[]{ (col - (inRow - 1) / 2.0) * 1.35, -row * 1.5, 0 };
            }
        }
    }

    /** How far each man is from where his shape wants him, at worst and on average, now (blocks): the shape held? */
    public static double[] spread(ServerLevel level, Company c) {
        double worst = 0, sum = 0;
        int n = 0;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || !f.placed || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            double dx = e.getX() - f.tx, dz = e.getZ() - f.tz, d = Math.sqrt(dx * dx + dz * dz);
            worst = Math.max(worst, d);
            sum += d;
            n++;
        }
        return new double[]{ worst, n == 0 ? 0 : sum / n, n };
    }

    /** The army's companies drawn up round its Captain (or the mark given): the line in front, archers behind, the cavalry on the right. */
    static void place(ServerLevel level, Armies.Army a, List<Company> cos) {
        double ox = 0, oz = 0, fx = 0, fz = 1;
        int n = 0;
        for (Armies.Fighter f : a.fighters) {
            if (!f.placed) continue;
            ox += f.tx;
            oz += f.tz;
            n++;
        }
        if (n > 0) { ox /= n; oz /= n; } else {
            Villages.Village v = Villages.get(a.town);
            if (v != null) { ox = v.centre().getX() + 0.5; oz = v.centre().getZ() + 0.5; }
        }
        Villages.Village enemy = Villages.get(a.enemy);
        if (enemy != null) {
            double dx = enemy.centre().getX() - ox, dz = enemy.centre().getZ() - oz, d = Math.sqrt(dx * dx + dz * dz);
            if (d > 1) { fx = dx / d; fz = dz / d; }
        }
        array(cos, ox, oz, fx, fz);
    }

    /** The companies' marks round a point, facing that way: the line abreast in front, the archers behind, the rest on the wings and back. */
    public static void array(List<Company> cos, double ox, double oz, double fx, double fz) {
        double rx = -fz, rz = fx;
        List<Company> front = new ArrayList<>(), back = new ArrayList<>(), right = new ArrayList<>(), rear = new ArrayList<>();
        for (Company c : cos) {
            if (c.reserve || c.kind == Kind.MEDICS || c.kind == Kind.ENGINEERS) rear.add(c);
            else if (c.kind == Kind.ARCHERS) back.add(c);
            else if (c.kind == Kind.CAVALRY) right.add(c);
            else front.add(c);
        }
        row(front, ox, oz, fx, fz, rx, rz, 0, 11);
        row(back, ox, oz, fx, fz, rx, rz, -6, 13);
        row(rear, ox, oz, fx, fz, rx, rz, -14, 10);
        double w = Math.max(10, front.size() * 6 + 6);
        row(right, ox + rx * w, oz + rz * w, fx, fz, rx, rz, -3, 9);
    }

    static void row(List<Company> cos, double ox, double oz, double fx, double fz, double rx, double rz, double depth, double gap) {
        for (int i = 0; i < cos.size(); i++) {
            Company c = cos.get(i);
            double across = (i - (cos.size() - 1) / 2.0) * gap;
            c.x = c.gx = ox + rx * across + fx * depth;
            c.z = c.gz = oz + rz * across + fz * depth;
            c.fx = fx;
            c.fz = fz;
        }
    }

    // ------------------------------------------------------------------ orders

    /**
     * Give a company an order (from a player, a Captain or the siege works): to a place (move, fall back, charge, volley,
     * fire at, deploy) or none (hold, rejoin). It is commanded from now on (rejoin hands it back to the battle's
     * conductor). The order in words, as given.
     */
    public static String order(ServerLevel level, Company c, Order o, @Nullable BlockPos at, @Nullable String targetCompany, String by) {
        if (c.spirit == Spirit.ROUTED) return c.name() + " is running and hears nothing";
        long now = level.getGameTime();
        c.order = o;
        c.orderedBy = by;
        c.orderedAt = now;
        c.commanded = o != Order.REJOIN;
        c.target = at;
        c.targetCompany = targetCompany;
        c.volleys = 0;
        c.drawAt = -1;
        if (at != null && o != Order.VOLLEY && o != Order.FIRE_AT) {
            c.gx = at.getX() + 0.5;
            c.gz = at.getZ() + 0.5;
            double dx = c.gx - c.x, dz = c.gz - c.z, d = Math.sqrt(dx * dx + dz * dz);
            if (d > 1.5 && o != Order.FALL_BACK) { c.fx = dx / d; c.fz = dz / d; }
        }
        if (at != null && (o == Order.VOLLEY || o == Order.FIRE_AT)) {
            double dx = at.getX() + 0.5 - c.x, dz = at.getZ() + 0.5 - c.z, d = Math.sqrt(dx * dx + dz * dz);
            if (d > 1.5) { c.fx = dx / d; c.fz = dz / d; }
            c.gx = c.x;
            c.gz = c.z;
        }
        if (o == Order.HOLD) { c.gx = c.x; c.gz = c.z; }
        if (o == Order.REJOIN) {
            for (UUID m : c.men) {
                Armies.Fighter f = Armies.fighter(m);
                if (f != null && f.order == Armies.Order.ENGAGE) f.order = Armies.Order.PLACE;
            }
        }
        if (o == Order.CHARGE) {
            if (c.kind == Kind.CAVALRY || c.style == Style.RECKLESS) shoutIn(level, c, CHARGE_LINES);
            else shoutIn(level, c, ADVANCE_LINES);
        } else if (o == Order.HOLD && c.kind == Kind.SHIELDS) shoutIn(level, c, LOCK_LINES);
        else if (o == Order.FALL_BACK) shoutIn(level, c, BACK_LINES);
        else if (o == Order.MOVE) shoutIn(level, c, MOVE_LINES);
        return c.name() + ": " + o.words + (at == null ? "" : " (" + at.getX() + ", " + at.getZ() + ")");
    }

    // ------------------------------------------------------------------ the beat

    /** The companies' beat, a tick at a time: each company in its own time (a company in a battle beats with the battle). */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (FORMED.isEmpty()) return;
        long tick = event.getServer().getTickCount();
        com.jrpetty.mcassistant.Guard.run("companies", () -> {
            for (Map.Entry<UUID, List<Company>> e : FORMED.entrySet()) {
                Villages.Village v = Villages.get(e.getKey());
                ServerLevel level = v == null ? null : event.getServer().getLevel(v.dim());
                if (level == null) continue;
                if (inBattle(e.getKey())) continue;                                   // the battle's beat carries it
                for (Company c : new ArrayList<>(e.getValue())) {
                    int every = watched(level, c) ? BEAT : FAR_BEAT;
                    if ((tick + Math.floorMod(c.id.hashCode(), BEAT)) % every != 0) continue;
                    beat(level, c, level.getGameTime());
                }
                WarCommand.captain(level, e.getKey(), e.getValue());
            }
        });
    }

    /** Is the town's army in a battle being fought in full (whose beat beats its companies)? */
    static boolean inBattle(UUID town) {
        Campaigns.Campaign cp = Campaigns.ofTown(town);
        return cp != null && cp.battle != null && cp.battle.detailed() && !cp.battle.over();
    }

    /** The battle's beat (Battles.Battle.beat): both armies' companies. */
    static void battleBeat(ServerLevel level, Battles.Battle b) {
        if (FORMED.isEmpty()) return;
        long now = level.getGameTime();
        for (Armies.Army a : b.side) {
            if (a == null) continue;
            List<Company> l = FORMED.get(a.town);
            if (l == null) continue;
            for (Company c : new ArrayList<>(l)) beat(level, c, now);
            WarCommand.captain(level, a.town, l);
        }
    }

    @Nullable static Boolean watchForTests;

    /** Tests: every company watched (true: beaten twice a second), or as the players are (null). */
    public static void watchForTests(@Nullable Boolean on) {
        watchForTests = on;
    }

    /** Is anybody near enough to see this company? */
    static boolean watched(ServerLevel level, Company c) {
        if (watchForTests != null) return watchForTests;
        return level.getNearestPlayer(c.x, level.getSeaLevel(), c.z, com.jrpetty.mcassistant.AssistantConfig.battleView(), false) != null
            || level.getNearestPlayer(c.x, 100, c.z, com.jrpetty.mcassistant.AssistantConfig.battleView(), false) != null;
    }

    /** One company's beat: its losses and its nerve; then, commanded, its order; its men their places. */
    static void beat(ServerLevel level, Company c, long now) {
        long dt = c.lastBeat == 0 ? BEAT : Math.max(1, Math.min(FAR_BEAT, now - c.lastBeat));
        c.lastBeat = now;
        nerve(level, c, now);
        if (c.spirit == Spirit.ROUTED) {
            run(level, c);
            return;
        }
        if (!c.commanded) {
            follow(level, c);                                                    // the conductor (or the march) has its men
            return;
        }
        if (SiegeWorks.climbing(c)) return;                                      // going up the works: the climb has its men
        double scale = dt / (double) BEAT;
        switch (c.order) {
            case MOVE -> {
                c.shape = c.kind.shape == Shape.PIKE_SQUARE && dist(c) > 6 ? Shape.LINE : c.kind.shape;
                step(level, c, STEP * scale, true);
            }
            case FALL_BACK -> step(level, c, BACK * scale, false);
            case CHARGE -> charge(level, c, scale, now);
            case VOLLEY -> Barrages.companyBeat(level, c, now);
            case DEPLOY, FIRE_AT -> SiegeWorks.companyBeat(level, c, now);
            default -> c.shape = c.kind.shape;
        }
        boolean works = c.kind == Kind.ENGINEERS && (c.order == Order.DEPLOY || c.order == Order.FIRE_AT);   // the works place their own hands
        if (!works && (c.order != Order.CHARGE || dist(c) > CLOSE)) placeMen(level, c);
        shields(level, c);
    }

    static double dist(Company c) {
        double dx = c.gx - c.x, dz = c.gz - c.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** The mark on toward its goal by this much, while most of its men keep up: the shape held all the way. */
    static void step(ServerLevel level, Company c, double by, boolean faceWay) {
        double d = dist(c);
        if (d < 0.2) {
            if (c.order == Order.MOVE || c.order == Order.FALL_BACK) {
                c.order = Order.HOLD;
                c.shape = c.kind.shape;
            }
            return;
        }
        if (!keptUp(level, c)) return;                                           // the mark waits for the stragglers
        double s = Math.min(by, d), ux = (c.gx - c.x) / d, uz = (c.gz - c.z) / d;
        c.x += ux * s;
        c.z += uz * s;
        if (faceWay) { c.fx = ux; c.fz = uz; }
        if (watched(level, c) && (level.getGameTime() / BEAT) % 4 == 0 && (c.kind == Kind.SHIELDS || c.kind == Kind.PIKES || c.kind == Kind.MILITIA)) {
            Armies.drum(level, BlockPos.containing(c.x, groundY(level, c.x, c.z), c.z), (level.getGameTime() / BEAT) % 8 == 0);
        }
    }

    /** Are most of its men within KEEP_UP of their places? */
    static boolean keptUp(ServerLevel level, Company c) {
        int seen = 0, near = 0;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || !f.placed || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            seen++;
            double dx = e.getX() - f.tx, dz = e.getZ() - f.tz;
            if (dx * dx + dz * dz <= KEEP_UP * KEEP_UP) near++;
        }
        return seen == 0 || near >= Math.ceil(seen * KEEP_SHARE);
    }

    /** Its men their places in its shape, round its mark. */
    static void placeMen(ServerLevel level, Company c) {
        List<Armies.Fighter> fs = new ArrayList<>();
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || f.order == Armies.Order.ROUT) continue;
            if (f.climb) continue;                                               // on a ladder: the siege works have it
            fs.add(f);
        }
        // The leader in the middle of the front, the standard behind it.
        fs.sort((p, q) -> Integer.compare(rankFirst(c, p), rankFirst(c, q)));
        double rx = -c.fz, rz = c.fx;
        float yaw = Armies.yawTo(c.fx, c.fz);
        boolean run = c.order == Order.CHARGE;
        for (int k = 0; k < fs.size(); k++) {
            Armies.Fighter f = fs.get(k);
            double[] s = slot(c.shape, k, fs.size());
            if (f.order == Armies.Order.ENGAGE && !run) f.order = Armies.Order.PLACE;
            f.place(level, c.x + rx * s[0] + c.fx * s[1], c.z + rz * s[0] + c.fz * s[1], yaw + (float) s[2]);
            f.speed = run ? (c.kind == Kind.CAVALRY ? 1.6 : 1.25) : c.order == Order.FALL_BACK ? 0.6 : 0.75;
            f.sit = false;
        }
        c.placed = true;
    }

    static int rankFirst(Company c, Armies.Fighter f) {
        if (f.id.equals(c.leader)) return c.shape == Shape.PIKE_SQUARE ? 0 : 1;
        if (f.id.equals(c.bearer)) return 2;
        return 3;
    }

    /** Shields up while a shield wall or a square holds, or arrows are coming. */
    static void shields(ServerLevel level, Company c) {
        boolean up = (c.order == Order.HOLD || c.order == Order.MOVE && c.kind == Kind.SHIELDS) && (c.shape == Shape.SHIELD_WALL || c.shape == Shape.PIKE_SQUARE)
            || Barrages.incoming(c, level.getGameTime());
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down()) continue;
            if (f.shieldUp != up && up && level.getEntity(m) instanceof VillageFolkEntity e && e.getOffhandItem().getItem() instanceof ShieldItem && !f.id.equals(c.bearer)) {
                f.shieldUp = true;
                if (c.kind == Kind.SHIELDS && watched(level, c)) {
                    level.playSound(null, e.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.NEUTRAL, 0.5F, 0.7F + level.getRandom().nextFloat() * 0.2F);
                }
            } else if (!up) f.shieldUp = false;
        }
    }

    /** At a run at the nearest of theirs: close in, then each man at the nearest of theirs; the cavalry throw up the dust. */
    static void charge(ServerLevel level, Company c, double scale, long now) {
        Company foe = c.targetCompany == null ? nearestEnemy(c) : byId(c.targetCompany);
        if (foe != null && foe.spirit != Spirit.ROUTED && foe.standing() > 0) {
            c.gx = foe.x;
            c.gz = foe.z;
        }
        double d = dist(c);
        if (d > CLOSE) {
            double s = Math.min(RUN * scale, d), ux = (c.gx - c.x) / d, uz = (c.gz - c.z) / d;
            c.x += ux * s;
            c.z += uz * s;
            c.fx = ux;
            c.fz = uz;
            c.shape = c.kind == Kind.CAVALRY ? Shape.WEDGE : c.kind.shape == Shape.PIKE_SQUARE ? Shape.LINE : c.kind.shape;
            placeMen(level, c);
            if (c.kind == Kind.CAVALRY) dust(level, c);
            return;
        }
        if (!c.kind.melee()) {                                                   // archers and engineers do not close: they stand
            c.order = Order.HOLD;
            return;
        }
        // Into them: each man at the nearest of theirs.
        List<Armies.Fighter> theirs = new ArrayList<>();
        for (Armies.Fighter f : enemiesNear(level, c, 16)) theirs.add(f);
        if (theirs.isEmpty()) {
            c.order = Order.HOLD;
            c.gx = c.x;
            c.gz = c.z;
            return;
        }
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || f.id.equals(c.bearer) || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            Armies.Fighter cur = f.foe == null ? null : Armies.fighter(f.foe);
            if (f.order == Armies.Order.ENGAGE && cur != null && !cur.down()) continue;
            Armies.Fighter best = null;
            double bd = Double.MAX_VALUE;
            for (Armies.Fighter o : theirs) {
                Entity oe = level.getEntity(o.id);
                if (oe == null) continue;
                double dd = oe.distanceToSqr(e);
                if (dd < bd) { bd = dd; best = o; }
            }
            if (best == null) continue;
            f.order = Armies.Order.ENGAGE;
            f.foe = best.id;
            f.speed = 1.25;
        }
        if (c.kind == Kind.CAVALRY) dust(level, c);
        if (now % 40 < BEAT && watched(level, c)) {
            level.playSound(null, BlockPos.containing(c.x, groundY(level, c.x, c.z) + 1, c.z), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 1.5F, 0.8F);
        }
    }

    /** The dust a charge throws up, and the hooves. */
    static void dust(ServerLevel level, Company c) {
        if (!watched(level, c)) return;
        for (UUID m : c.men) {
            if (!(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            Entity mount = e.getVehicle();
            Entity at = mount == null ? e : mount;
            BlockPos under = at.blockPosition().below();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(under)), at.getX(), at.getY() + 0.1, at.getZ(), 6, 0.5, 0.05, 0.5, 0.1);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.getX() - c.fx * 1.2, at.getY() + 0.3, at.getZ() - c.fz * 1.2, 1, 0.3, 0.1, 0.3, 0.005);
            if (level.getRandom().nextInt(3) == 0) level.playSound(null, at.blockPosition(), SoundEvents.HORSE_GALLOP, SoundSource.NEUTRAL, 1.0F, 0.9F);
        }
    }

    /** Not commanded: the battle's conductor or the march places its men; the company's mark follows them, for the map. */
    static void follow(ServerLevel level, Company c) {
        double sx = 0, sz = 0;
        int n = 0;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || !f.placed) continue;
            sx += f.tx;
            sz += f.tz;
            n++;
        }
        if (n == 0) return;
        double nx = sx / n, nz = sz / n, dx = nx - c.x, dz = nz - c.z, d = Math.sqrt(dx * dx + dz * dz);
        if (d > 0.3 && d < 30) { c.fx = dx / d; c.fz = dz / d; }
        c.x = c.gx = nx;
        c.z = c.gz = nz;
    }

    // ------------------------------------------------------------------ nerve

    /** Its losses counted and its nerve shaken (or steadied); under its breaking point with a quarter down, it routs. */
    static void nerve(ServerLevel level, Company c, long now) {
        int down = 0, officers = 0;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down()) {
                down++;
                if (f != null && (m.equals(c.leader) || m.equals(c.bearer))) officers++;
            }
        }
        if (down > c.lost) {
            int fresh = down - c.lost;
            c.morale -= fresh * DOWN_KNOCK + (officers > 0 && c.lost == 0 ? OFFICER_KNOCK : 0);
            c.lost = down;
        }
        // An enemy company close on its flank or behind it.
        Company e = nearestEnemy(c);
        if (e != null && e.spirit != Spirit.ROUTED) {
            double dx = e.x - c.x, dz = e.z - c.z, d = Math.sqrt(dx * dx + dz * dz);
            double ahead = d < 0.01 ? 1 : (dx * c.fx + dz * c.fz) / d;
            if (d < 10 && ahead < 0.2 && c.flankKnocks < 2 && c.shape != Shape.PIKE_SQUARE) {
                c.flankKnocks++;
                c.morale -= FLANK_KNOCK;
                if (watched(level, c)) shoutIn(level, c, FLANK_LINES);
            }
        }
        if (down == c.lost && c.order != Order.CHARGE && c.morale < 60 && now % 40 < BEAT) c.morale++;
        c.morale = Math.max(0, Math.min(100, c.morale));
        Spirit was = c.spirit;
        if (c.spirit != Spirit.ROUTED) {
            boolean bled = c.start > 0 && down * 4 >= c.start;
            if (c.morale <= c.breaking() && bled || c.standing() == 0 && c.start > 0) rout(level, c);
            else c.spirit = c.morale <= c.breaking() + 15 ? Spirit.SHAKEN : Spirit.STEADY;
        }
        if (was == Spirit.STEADY && c.spirit == Spirit.SHAKEN && watched(level, c)) shoutIn(level, c, SHAKEN_LINES);
    }

    /** The company breaks: everybody for home, its standard with it; the army shaken, and its neighbours. */
    static void rout(ServerLevel level, Company c) {
        c.spirit = Spirit.ROUTED;
        c.commanded = true;
        c.order = Order.FALL_BACK;
        shoutIn(level, c, ROUT_LINES);
        Armies.Army a = army(c);
        if (a != null) a.morale = Math.max(0, a.morale - ROUT_KNOCK);
        for (Company o : of(c.town)) {
            if (o == c || o.spirit == Spirit.ROUTED) continue;
            double dx = o.x - c.x, dz = o.z - c.z;
            if (dx * dx + dz * dz < 20 * 20) o.morale -= ROUT_KNOCK / 2;
        }
        WarCommand.note(c.town, "rout", c.name() + " broke and ran");
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down()) continue;
            f.order = Armies.Order.ROUT;
            f.foe = null;
            f.shieldUp = false;
            f.climb = false;
        }
        run(level, c);
    }

    /** The routed run for home, flat out, away from the enemy. */
    static void run(ServerLevel level, Company c) {
        // Away from the enemy (its nearest company), else for home, else back the way it faced.
        Villages.Village home = Villages.get(c.town);
        Company foe = nearestEnemy(c);
        double hx, hz;
        if (foe != null) { hx = c.x + (c.x - foe.x); hz = c.z + (c.z - foe.z); }
        else if (home != null && home.centre().distToCenterSqr(c.x, home.centre().getY(), c.z) > 30 * 30) { hx = home.centre().getX() + 0.5; hz = home.centre().getZ() + 0.5; }
        else { hx = c.x - c.fx * 60; hz = c.z - c.fz * 60; }
        double dx = hx - c.x, dz = hz - c.z, d = Math.max(1, Math.sqrt(dx * dx + dz * dz));
        double ux = dx / d, uz = dz / d;
        int k = 0;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            f.order = Armies.Order.ROUT;
            double lead = 30;
            f.place(level, e.getX() + ux * lead + ((k % 3) - 1) * 1.5, e.getZ() + uz * lead + ((k / 3) % 3 - 1) * 1.5, Armies.yawTo(ux, uz));
            f.speed = 1.3;
            k++;
        }
        c.x += ux * RUN;
        c.z += uz * RUN;
    }

    /** Shake every company near a spot (an engine's stone, a wall come down): by so much within so far. */
    public static void shakeNear(ServerLevel level, double x, double z, double reach, int by) {
        shakeNear(x, z, reach, by);
    }

    /** The same, from anywhere (an engine's landing heard by the siege side). */
    public static void shakeNear(double x, double z, double reach, int by) {
        for (Company c : all()) {
            double dx = c.x - x, dz = c.z - z;
            if (dx * dx + dz * dz <= reach * reach) c.morale = Math.max(0, c.morale - by);
        }
    }

    // ------------------------------------------------------------------ the enemy

    @Nullable
    static Armies.Army army(Company c) {
        Campaigns.Campaign cp = Campaigns.ofTown(c.town);
        if (cp != null) for (Armies.Army a : cp.armies) if (a != null && a.town.equals(c.town)) return a;
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f != null && f.army != null) return f.army;
        }
        return null;
    }

    /** The enemy's nearest company on its feet, or null. */
    @Nullable
    static Company nearestEnemy(Company c) {
        Armies.Army a = army(c);
        if (a == null) return null;
        Company best = null;
        double bd = Double.MAX_VALUE;
        for (Company o : of(a.enemy)) {
            if (o.spirit == Spirit.ROUTED || o.standing() == 0) continue;
            double dx = o.x - c.x, dz = o.z - c.z, d = dx * dx + dz * dz;
            if (d < bd) { bd = d; best = o; }
        }
        return best;
    }

    /** The enemy's fighters on their feet within this of the company's mark. */
    static List<Armies.Fighter> enemiesNear(ServerLevel level, Company c, double reach) {
        List<Armies.Fighter> out = new ArrayList<>();
        Armies.Army a = army(c);
        if (a == null) return out;
        for (Armies.Fighter f : Armies.inField()) {
            if (f.army == null || !f.army.town.equals(a.enemy) || f.down() || f.role == BattleModel.Role.MEDIC) continue;
            Entity en = level.getEntity(f.id);
            if (en == null) continue;
            double dx = en.getX() - c.x, dz = en.getZ() - c.z;
            if (dx * dx + dz * dz <= reach * reach) out.add(f);
        }
        return out;
    }

    static double groundY(ServerLevel level, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        return Arrived.here(level, bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) : level.getSeaLevel();
    }

    // ------------------------------------------------------------------ the march

    /**
     * The column's order (Campaigns.column): company after company, each with its standard at its head and a gap of a
     * rank behind it (a null in the list), the Captain and the army's standard first; those of no company (more than
     * the companies hold) at the tail. Commanded companies are left out: they go where they were told.
     */
    static List<Armies.Fighter> columnOrder(Armies.Army a, List<Armies.Fighter> conductors) {
        List<Company> cos = FORMED.get(a.town);
        if (cos == null || cos.isEmpty()) return conductors;
        List<Armies.Fighter> out = new ArrayList<>();
        java.util.Set<UUID> taken = new java.util.HashSet<>();
        for (Armies.Fighter f : conductors) {
            if (f.rank == Armies.Rank.CAPTAIN || f.rank == Armies.Rank.BEARER) { out.add(f); taken.add(f.id); }
        }
        // The scouts out ahead are not in the column; the cavalry first, then the line, the archers, the engineers, the medics.
        List<Company> sorted = new ArrayList<>(cos);
        sorted.sort((p, q) -> Integer.compare(columnRank(p.kind), columnRank(q.kind)));
        for (Company c : sorted) {
            if (c.commanded || c.spirit == Spirit.ROUTED) { taken.addAll(c.men); continue; }
            int before = out.size();
            List<Armies.Fighter> mine = new ArrayList<>();
            for (UUID m : c.men) {
                Armies.Fighter f = Armies.fighter(m);
                if (f == null || taken.contains(m) || !conductors.contains(f) || MarchTrain.scout(m)) continue;
                mine.add(f);
            }
            mine.sort((p, q) -> Integer.compare(m(c, p), m(c, q)));
            for (Armies.Fighter f : mine) { out.add(f); taken.add(f.id); }
            if (out.size() > before) { out.add(null); out.add(null); out.add(null); }    // a rank's gap between companies
        }
        for (Armies.Fighter f : conductors) if (!taken.contains(f.id) && !MarchTrain.scout(f.id)) out.add(f);
        return out;
    }

    private static int m(Company c, Armies.Fighter f) {
        return f.id.equals(c.bearer) ? 0 : f.id.equals(c.leader) ? 1 : 2;
    }

    static int columnRank(Kind k) {
        return switch (k) {
            case CAVALRY -> 0;
            case SHIELDS -> 1;
            case PIKES -> 2;
            case MILITIA -> 3;
            case ARCHERS -> 4;
            case ENGINEERS -> 5;
            case MEDICS -> 6;
        };
    }

    // ------------------------------------------------------------------ voices

    static final String[] CHARGE_LINES = { "Charge!", "At them! Now!", "For the town — charge!", "Ride them down!", "Forward, and don't stop!",
        "Now we find out. Charge!", "Go! Go! Go!" };
    static final String[] ADVANCE_LINES = { "Forward, in step.", "Advance! Keep the line.", "On them, steady now.", "Shields up, and forward.",
        "Walk, don't run. Then run.", "Together, lads. Forward." };
    static final String[] LOCK_LINES = { "Lock shields!", "Shields! Close up!", "Shoulder to shoulder.", "Nobody steps back. Lock!",
        "Wall! Make a wall!", "Rims together, heads down." };
    static final String[] BACK_LINES = { "Fall back! Face them!", "Back, slowly, slowly.", "Give ground. Keep your shields up.", "Step back. Don't turn round.",
        "Back to the line, in order.", "Easy. Backwards. Together." };
    static final String[] MOVE_LINES = { "Company, march.", "Keep your dressing.", "In step. Left, right.", "Eyes front, mind your spacing.",
        "Move, and stay together.", "Banner leads. We follow." };
    static final String[] FLANK_LINES = { "They're on our flank!", "Behind us! Turn!", "Watch the side!", "Our flank — who's watching our flank?",
        "They've got round us!", "Face left! Face left!" };
    static final String[] SHAKEN_LINES = { "Hold. Hold!", "Steady, steady.", "Nobody runs yet.", "That was close. Stand.",
        "Keep your feet.", "We've had worse days. Probably." };
    static final String[] ROUT_LINES = { "Run!", "It's over — back, back!", "Every man for himself!", "I'm not dying in a field!",
        "Home! Make for home!", "They've broken us!", "Drop it and run!" };

    /** One of the company says it aloud (its leader, else its standard, else whoever is first). */
    static void shoutIn(ServerLevel level, Company c, String[] lines) {
        UUID who = c.leader != null ? c.leader : c.bearer != null ? c.bearer : c.men.isEmpty() ? null : c.men.get(0);
        if (who == null || !(level.getEntity(who) instanceof VillageFolkEntity e)) return;
        Armies.shout(e, lines[level.getRandom().nextInt(lines.length)]);
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the company's men's places (x, z) now. */
    public static List<double[]> placesForTests(Company c) {
        List<double[]> out = new ArrayList<>();
        for (UUID m : c.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f != null && f.placed) out.add(new double[]{ f.tx, f.tz });
        }
        return out;
    }

    /** Tests: the company's morale set. */
    public static void moraleForTests(Company c, int m) {
        c.morale = m;
    }

    /** Tests: a beat now. */
    public static void beatForTests(ServerLevel level, Company c) {
        beat(level, c, level.getGameTime());
    }

    /** Tests: form the companies of a town's army in the field. */
    public static List<Company> formForTests(ServerLevel level, Armies.Army a, boolean siege) {
        return form(level, a, siege);
    }

    /** Tests: so many of the company beaten down (they yield). */
    public static int woundForTests(ServerLevel level, Company c, int n) {
        int done = 0;
        for (UUID m : c.men) {
            if (done >= n) break;
            Armies.Fighter f = Armies.fighter(m);
            if (f == null || f.down() || m.equals(c.leader) || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
            Armies.yieldNow(e, f, null);
            done++;
        }
        return done;
    }

    /** Tests: put a company's mark here, facing that way. */
    public static void markForTests(Company c, double x, double z, double fx, double fz) {
        c.x = c.gx = x;
        c.z = c.gz = z;
        c.fx = fx;
        c.fz = fz;
    }
}
