package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorDutyConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayorduty] The order of the day: each morning, two to five things for the one who leads to decide, drawn from the town as
 * it is (a petition on the board, two folk who can't abide each other, the builders' next plan, the steward's accounts, the
 * watch short of hands, a sentence the court has passed, a merchant at the gate, an envoy waiting, a building finished, a
 * wedding, a death, a birth). Each has its choices, each choice its cost and its good; the parties' opinions move, approval
 * with them, and the record keeps what was decided and how it landed.
 *
 * <p>Left undecided past its day, an item lapses with a consequence of its own kind: the petitioners sour, the feud goes on,
 * the family notes who was not at the graveside. Where the leader has not been seen since it was posted, the steward decides
 * it instead, the safe middling way, and the town thinks less of a leader whose deputy does its work.
 */
public final class Docket {

    private Docket() {}

    public enum Kind {
        PETITION("A petition", Items.PAPER), DISPUTE("A dispute", Items.OAK_FENCE), PLAN("A sign-off: the builders' plan", Items.BRICKS),
        ACCOUNTS("A sign-off: the steward's accounts", Items.WRITABLE_BOOK), WATCH("A sign-off: the watch", Items.IRON_SWORD),
        PARDON("The court", Items.IRON_BARS), LICENCE("A visitor: a merchant", Items.EMERALD), ENVOY("A visitor: an envoy", Items.WHITE_BANNER),
        RIBBON("A ceremony: an opening", Items.RED_WOOL), WEDDING("A ceremony: a wedding", Items.POPPY), FUNERAL("A ceremony: a funeral", Items.WITHER_ROSE),
        BABY("A ceremony: a new baby", Items.EGG), STATUE("An honour", Items.CHISELED_STONE_BRICKS);

        public final String label;
        final Item icon;

        Kind(String label, Item icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    /** One way of deciding it: its word on the button, what it costs and does, and whether it can be done now. */
    public record Option(String key, String label, String does, boolean ok, String why) {}

    static final String[] DISPUTES = { "boundary", "debt", "noise", "fence" };

    // ------------------------------------------------------------------ the list

    static ListTag items(UUID village) {
        return DutyBook.list(village, "docket");
    }

    public static List<CompoundTag> open(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : items(village)) if (t instanceof CompoundTag c) out.add(c);
        return out;
    }

    @Nullable
    static CompoundTag byId(UUID village, int id) {
        for (Tag t : items(village)) if (t instanceof CompoundTag c && c.getInt("id") == id) return c;
        return null;
    }

    /** On the desk now, or decided in the last four days (the same two folk are not back on the desk the morning after). */
    static boolean has(UUID village, Kind k, String key) {
        for (CompoundTag c : open(village)) if (c.getString("kind").equals(k.name()) && c.getString("key").equals(key)) return true;
        CompoundTag done = Civics.sub(DutyBook.book(village), "decided");
        String dk = k.name() + "|" + key;
        if (!done.contains(dk)) return false;
        Drawing now = Drawing.NOW;
        return now.day < 0 || now.day - done.getLong(dk) < 4;
    }

    /** The day the morning's docket is being drawn up (for has()). */
    static final class Drawing {
        static final Drawing NOW = new Drawing();
        volatile long day = -1;
    }

    static Kind kind(CompoundTag c) {
        try { return Kind.valueOf(c.getString("kind")); } catch (IllegalArgumentException e) { return Kind.PETITION; }
    }

    static CompoundTag post(ServerLevel level, UUID village, Kind k, String key, String title, String sub, int days) {
        CompoundTag c = new CompoundTag();
        long day = Civics.day(level);
        c.putInt("id", DutyBook.nextId(village));
        c.putString("kind", k.name());
        c.putString("key", key);
        c.putString("title", title);
        c.putString("sub", sub);
        c.putLong("day", day);
        c.putLong("due", day + days);
        items(village).add(c);
        DutyBook.changed();
        return c;
    }

    static void remove(UUID village, CompoundTag c) {
        CompoundTag done = Civics.sub(DutyBook.book(village), "decided");
        done.putLong(c.getString("kind") + "|" + c.getString("key"), c.getLong("due"));
        for (String k : new ArrayList<>(done.getAllKeys())) if (c.getLong("due") - done.getLong(k) > 10) done.remove(k);
        ListTag l = items(village);
        for (int i = l.size() - 1; i >= 0; i--) if (l.getCompound(i).getInt("id") == c.getInt("id")) l.remove(i);
        DutyBook.changed();
    }

    // ------------------------------------------------------------------ the pending ceremonies (hooks)

    /** A building finished (Villages.noteProject): an opening to perform. */
    static void raised(UUID village, String structure, BlockPos at) {
        if (structure.equals("colony") || structure.equals("guesthouse")) return;
        pend(village, "RIBBON", structure + "|" + at.asLong() + "|" + Villages.spoken(structure));
    }

    /** A folk died (Gatherings.mourn): a funeral to attend. */
    static void died(UUID village, String name) {
        pend(village, "FUNERAL", name);
    }

    /** A baby born (Church.born): a family to welcome. */
    static void born(VillageFolkEntity child) {
        if (child.ownerId() == null) return;
        pend(child.ownerId(), "BABY", child.getUUID() + "|" + child.displayNameCap());
    }

    private static void pend(UUID village, String kind, String what) {
        if (!DutyBook.playerLed(village)) return;
        ListTag l = DutyBook.list(village, "pending");
        l.add(StringTag.valueOf(kind + "|" + what));
        while (l.size() > 12) l.remove(0);
        DutyBook.changed();
    }

    // ------------------------------------------------------------------ the morning

    /**
     * The morning's docket: what is past its day lapses (or the steward takes it), then new items from the town's own state,
     * two to five, the ceremonies first. The number posted.
     */
    static int morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        Drawing.NOW.day = day;
        for (CompoundTag c : open(id)) if (day > c.getLong("due")) lapse(level, v, c, day);
        List<Runnable> found = new ArrayList<>();
        List<Runnable> ceremonies = new ArrayList<>();
        ListTag pending = DutyBook.list(id, "pending");
        while (!pending.isEmpty()) {
            String[] p = pending.getString(0).split("\\|");
            pending.remove(0);
            switch (p[0]) {
                case "RIBBON" -> { if (p.length >= 4) ceremonies.add(() -> ribbon(level, id, p[1], BlockPos.of(Long.parseLong(p[2])), p[3])); }
                case "FUNERAL" -> { if (p.length >= 2) ceremonies.add(() -> funeral(level, id, p[1])); }
                case "BABY" -> { if (p.length >= 3) ceremonies.add(() -> baby(level, id, p[1], p[2])); }
                default -> { }
            }
        }
        Gatherings.Wedding w = Gatherings.wedding(id);
        if (w != null && !has(id, Kind.WEDDING, w.names()) && !w.names().equals(DutyBook.book(id).getString("wed"))) {
            ceremonies.add(() -> {
                DutyBook.book(id).putString("wed", w.names());
                post(level, id, Kind.WEDDING, w.names(), "The wedding of " + w.names(), "They've asked you to officiate, this evening at the board. "
                    + "Be there at dusk; or send the steward (they'd rather it were you).", 1)
                    .putString("a", w.a() + "|" + w.b());
            });
        }
        int before = open(id).size();
        for (Runnable r : ceremonies) r.run();
        // The rest: what the town's state brings up, in no fixed order.
        found.add(() -> petition(level, v));
        found.add(() -> dispute(level, v));
        found.add(() -> plan(level, v));
        found.add(() -> accounts(level, v, day));
        found.add(() -> watch(level, v, day));
        found.add(() -> pardon(level, v));
        found.add(() -> licence(level, v, day));
        found.add(() -> envoy(level, v));
        Collections.shuffle(found, new java.util.Random(id.getLeastSignificantBits() ^ day));
        int most = MayorDutyConfig.docketMost();
        for (Runnable r : found) {
            if (open(id).size() - before >= most || open(id).size() >= most + 3) break;
            r.run();
        }
        // Two at least on a morning when the town has anything at all for the desk: the steward's accounts are always there.
        if (open(id).size() - before < 2 && day - DutyBook.book(id).getLong("filled") >= 3) {
            DutyBook.book(id).putLong("filled", day);
            accounts(level, v, -1);
        }
        return open(id).size() - before;
    }

    // ------------------------------------------------------------------ what the town brings up

    static void petition(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        List<CompoundTag> list = Petitions.in(id, Petitions.OPEN);
        if (list.isEmpty()) {
            List<VillageFolkEntity> folk = Civics.grown(id);
            Collections.shuffle(folk, new java.util.Random(level.getGameTime()));
            for (int i = 0; i < Math.min(4, folk.size()) && list.isEmpty(); i++) {
                CompoundTag c = Petitions.raiseFor(level, v, folk.get(i), Civics.day(level));
                if (c != null) list.add(c);
            }
        }
        for (CompoundTag p : list) {
            String key = Integer.toString(p.getInt("n"));
            if (has(id, Kind.PETITION, key)) continue;
            Petitions.Kind k = Petitions.kind(p);
            CompoundTag c = post(level, id, Kind.PETITION, key, p.getString("byName") + " asks for " + p.getString("words"),
                Petitions.signed(p) + " names to it. Approve it on the treasury and it's built this week from the stores; put it to the council; or turn it down.", 2);
            c.putString("a", p.getString("by"));
            c.putString("an", p.getString("byName"));
            c.putInt("coins", petitionCost(k));
            return;
        }
    }

    static int petitionCost(Petitions.Kind k) {
        return switch (k) {
            case BENCH -> 4;
            case LIGHT -> 6;
            case WELL -> 12;
            case ROAD -> 8;
        };
    }

    static void dispute(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        for (CompoundTag c : open(id)) if (kind(c) == Kind.DISPUTE) return;
        List<VillageFolkEntity> folk = Civics.grown(id);
        VillageFolkEntity a = null, b = null;
        int worst = -12;
        for (VillageFolkEntity x : folk) {
            for (VillageFolkEntity y : folk) {
                if (x == y || x.getUUID().compareTo(y.getUUID()) > 0) continue;
                int s = x.life().affinity(y.getUUID()) + y.life().affinity(x.getUUID());
                if (s < worst) { worst = s; a = x; b = y; }
            }
        }
        if (a == null) return;
        String key = a.getUUID() + "|" + b.getUUID();
        String about = DISPUTES[Math.floorMod(key.hashCode() + (int) Civics.day(level), DISPUTES.length)];
        String an = a.displayNameCap(), bn = b.displayNameCap();
        String sub = switch (about) {
            case "boundary" -> an + " says " + bn + "'s garden has crept a yard over the line. " + bn + " says the line was never where " + an + " thinks.";
            case "debt" -> an + " lent " + bn + " " + debt(a, b) + " coins and wants them back; " + bn + " says it was a gift.";
            case "noise" -> an + " can't sleep for " + bn + "'s hammering after dark. " + bn + " says work is work.";
            default -> an + " says " + bn + " broke the fence between them; " + bn + " says it fell down on its own.";
        };
        CompoundTag c = post(level, id, Kind.DISPUTE, key, an + " and " + bn + ": a " + about, sub, 1);
        c.putString("a", a.getUUID().toString());
        c.putString("an", an);
        c.putString("b", b.getUUID().toString());
        c.putString("bn", bn);
        c.putString("about", about);
    }

    static int debt(VillageFolkEntity a, VillageFolkEntity b) {
        return 3 + Math.floorMod(a.getUUID().hashCode() ^ b.getUUID().hashCode(), 6);
    }

    static void plan(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        String next = Villages.nextProject(id);
        if (next == null || has(id, Kind.PLAN, next) || next.equals(DutyBook.book(id).getString("signed"))) return;
        List<String> wanted = Villages.projectsWanted(id);
        String alt = null;
        for (String w : wanted) if (!w.equals(next)) { alt = w; break; }
        CompoundTag c = post(level, id, Kind.PLAN, next, "The builders want " + Villages.spoken(next) + " signed off",
            "The plans are drawn; they'd like your name on them before the first stone. "
                + (alt == null ? "" : "Some would rather " + Villages.spoken(alt) + " went first."), 2);
        if (alt != null) c.putString("alt", alt);
    }

    static void accounts(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (has(id, Kind.ACCOUNTS, "week")) return;
        if (day >= 0 && day % 7 != 5) return;
        VillageFolkEntity s = PlayerLeader.steward(id);
        int coins = Ledger.coins(id), bill = Market.wageBill(id);
        CompoundTag c = post(level, id, Kind.ACCOUNTS, "week", "The steward's accounts", (s == null ? "The town's books" : s.displayNameCap() + "'s books")
            + ": " + coins + " coins in the treasury, about " + bill + " a day in wages. Sign them, or go through them line by line at the hall.", 2);
        if (s != null) {
            c.putString("a", s.getUUID().toString());
            c.putString("an", s.displayNameCap());
        }
    }

    static int guards(UUID village) {
        int n = 0;
        for (VillageFolkEntity f : Civics.grown(village)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) n++;
        return n;
    }

    static int crimesThisWeek(UUID village, long day) {
        int n = 0;
        for (Crime.Case c : Crime.cases(village)) if (c.stage() != Crime.Stage.UNNOTICED && day - c.day <= 7) n++;
        return n;
    }

    static void watch(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (has(id, Kind.WATCH, "hands")) return;
        int g = guards(id), grown = DutyBook.grown(id);
        if (g == 0 || grown < 6) return;
        int crimes = crimesThisWeek(id, day);
        if (g * 8 >= grown && crimes < 2 && !Raids.raided(id)) return;
        VillageFolkEntity chief = null;
        for (VillageFolkEntity f : Civics.grown(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) { chief = f; break; }
        CompoundTag c = post(level, id, Kind.WATCH, "hands", "The watch asks for more hands", g + " on the watch for " + grown + " folk"
            + (crimes > 0 ? ", and " + crimes + " crimes this week" : "") + ". Two more, one more, or none: each hand off its trade is wages and work lost.", 2);
        if (chief != null) {
            c.putString("a", chief.getUUID().toString());
            c.putString("an", chief.displayNameCap());
        }
    }

    static void pardon(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = Civics.day(level), now = level.getDayTime();
        for (Crime.Case k : Crime.cases(id)) {
            if (k.stage() != Crime.Stage.CONVICTED || k.accused() == null || day - k.closedDay > 1) continue;
            String key = Integer.toString(k.id);
            if (has(id, Kind.PARDON, key) || !Crime.known(k.accused())) continue;
            CompoundTag r = Crime.folk(k.accused());
            if (r.getString("sentence").isEmpty() || r.getLong("until") <= now) continue;
            CompoundTag c = post(level, id, Kind.PARDON, key, k.accusedName() + " asks for a pardon",
                "Guilty of " + k.kind.word + "; sentenced: " + k.sentence() + ". Pardon, halve it, or let it stand. "
                    + (k.victim() == null ? "" : k.victimName + " is watching to see what you do."), 1);
            c.putString("a", k.accused().toString());
            c.putString("an", k.accusedName());
            if (k.victim() != null) {
                c.putString("b", k.victim().toString());
                c.putString("bn", k.victimName);
            }
            return;
        }
    }

    static void licence(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (has(id, Kind.LICENCE, "market") || day - DutyBook.book(id).getLong("licenced") < 5 || DutyBook.grown(id) < 6) return;
        Villages.Village from = DutyBook.neighbour(v);
        if (from == null || Math.floorMod(id.hashCode() + day * 7, 3) != 0) return;
        int fee = 6 + Math.min(10, Ledger.coins(from.id()) / 50);
        CompoundTag c = post(level, id, Kind.LICENCE, "market", "A merchant from " + Villages.name(from.id()) + " asks for a market licence",
            "A stall on the square for a market day tomorrow. A fee of " + fee + " coins from " + Villages.name(from.id()) + "'s purse, or let them trade free "
                + "(the traders like it), or send them home.", 1);
        c.putString("from", from.id().toString());
        c.putInt("coins", fee);
    }

    static void envoy(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        VillageFolkEntity e = Envoys.waitingAt(level, v);
        if (e == null || e.trip() == null || e.trip().errand == null) return;
        if (e.trip().errand == Envoys.Errand.TRADE || e.trip().errand == Envoys.Errand.WAR) return;
        String key = e.getUUID().toString();
        if (has(id, Kind.ENVOY, key)) return;
        String from = Villages.name(e.trip().from);
        CompoundTag c = post(level, id, Kind.ENVOY, key, e.displayNameCap() + " of " + from + " has come " + e.trip().errand.purpose,
            "Your answer is the town's, given at the board. Yes or no; the town will hear it either way.", 1);
        c.putString("a", key);
        c.putString("an", e.displayNameCap());
    }

    static void ribbon(ServerLevel level, UUID village, String structure, BlockPos at, String words) {
        String key = structure + "@" + at.asLong();
        if (has(village, Kind.RIBBON, key)) return;
        CompoundTag c = post(level, village, Kind.RIBBON, key, MayorDesk.capital(words) + " is finished",
            "The builders would like it opened. Walk there and cut the ribbon; the folk will come to see. Three days, then they open it themselves.", 3);
        c.putLong("at", at.asLong());
        c.putString("what", words);
    }

    static void funeral(ServerLevel level, UUID village, String name) {
        if (has(village, Kind.FUNERAL, name)) return;
        post(level, village, Kind.FUNERAL, name, "The funeral of " + name, "This evening, at the board (or the chapel). A word from you would be noticed; "
            + "so would your absence.", 1).putString("what", name);
    }

    static void baby(ServerLevel level, UUID village, String child, String name) {
        if (has(village, Kind.BABY, child)) return;
        CompoundTag c = post(level, village, Kind.BABY, child, "A baby: " + name, "Born yesterday. Call on the family (walk to the little one) "
            + "with the town's gift of two coins from the treasury, or send a note.", 2);
        c.putString("a", child);
        c.putString("an", name);
    }

    // ------------------------------------------------------------------ the choices

    /** The ways of deciding this item, as the page shows them. */
    public static List<Option> options(ServerLevel level, @Nullable ServerPlayer p, UUID village, CompoundTag c) {
        List<Option> out = new ArrayList<>();
        int coins = Ledger.coins(village), cost = c.getInt("coins");
        String an = c.getString("an"), bn = c.getString("bn");
        boolean council = Council.members(village).size() >= 3;
        switch (kind(c)) {
            case PETITION -> {
                out.add(new Option("yes", "Approve (" + cost + "c)", cost + " coins from the treasury buys what the stores lack; built this week. "
                    + an + " and the signers think better of you.", coins >= cost, "The treasury holds " + coins));
                out.add(new Option("council", "Put to the council", "No coin from you; the council votes, and if it carries it goes on the works. "
                    + "Slower, and it may fail.", council, "The town has no council of three yet"));
                out.add(new Option("no", "Turn it down", "Nothing spent. " + an + " and the signers sour.", true, ""));
            }
            case DISPUTE -> {
                String about = c.getString("about");
                if (about.equals("arrears")) {                                   // [wpc-let] a landlord and a tenant behind with the rent
                    out.add(new Option("a", "For " + an, "The household is put out of the house. " + an + " is pleased; " + bn + " and its neighbours are not.", true, ""));
                    out.add(new Option("b", "For " + bn, "The arrears are written off; " + bn + " stays. " + an + " sours, and landlords take note.", true, ""));
                    out.add(new Option("split", "Split it", "Half of what is owed paid now, the rest forgiven; the household stays.", true, ""));
                    break;
                }
                out.add(new Option("a", "For " + an, an + " is pleased; " + bn + " is not." + (about.equals("debt") ? " " + bn + " pays it back from its purse."
                    : about.equals("fence") ? " " + bn + " mends the fence (two planks from its share of the stores)." : ""), true, ""));
                out.add(new Option("b", "For " + bn, bn + " is pleased; " + an + " is not." + (about.equals("debt") ? " The debt is written off." : ""), true, ""));
                out.add(new Option("split", "Split it", "Neither is happy, neither is angry. They may even speak again."
                    + (about.equals("debt") ? " Half the debt paid." : ""), true, ""));
            }
            case PLAN -> {
                out.add(new Option("yes", "Sign it off", "The builders go ahead, gladly.", true, ""));
                String alt = c.getString("alt");
                out.add(new Option("alt", alt.isEmpty() ? "Send it back" : "Put " + Villages.spoken(alt) + " first",
                    alt.isEmpty() ? "The builders grumble and redraw." : "The builders do as they're told; those who wanted the first plan sour a little.",
                    true, ""));
            }
            case ACCOUNTS -> {
                boolean here = p != null && Hustings.atTheBoard(village, p);
                out.add(new Option("sign", "Sign them", "Quick. The steward is glad of the trust.", true, ""));
                out.add(new Option("audit", "Go through them", "At the hall, line by line. If anybody's had their hand in the till, you'll find it.",
                    here, "Walk to the hall (or the board) first"));
            }
            case WATCH -> {
                out.add(new Option("two", "Two more", "Two hands from the busiest trades to the watch. Safer streets, less work done.", true, ""));
                out.add(new Option("one", "One more", "One hand to the watch.", true, ""));
                out.add(new Option("no", "No", "The watch makes do. The guards notice.", true, ""));
            }
            case PARDON -> {
                out.add(new Option("pardon", "Pardon", an + " goes free today. Its friends warm to you; " + (bn.isEmpty() ? "the watch" : bn) + " cools.", true, ""));
                out.add(new Option("halve", "Halve it", "Half the time left, served. Mercy, but not too much.", true, ""));
                out.add(new Option("stand", "Let it stand", "The court's word holds.", true, ""));
            }
            case LICENCE -> {
                out.add(new Option("fee", "Licence, fee " + cost + "c", cost + " coins into the treasury; a market tomorrow.", true, ""));
                out.add(new Option("free", "Licence, free", "A market tomorrow, no fee. The traders like it; " + Villages.name(uuidOr(c.getString("from"), village))
                    + " remembers it kindly.", true, ""));
                out.add(new Option("no", "Send them home", "No market. The traders grumble.", true, ""));
            }
            case ENVOY -> {
                out.add(new Option("yes", "Yes", "The town says yes at the board.", true, ""));
                out.add(new Option("no", "No", "The town says no at the board.", true, ""));
            }
            case RIBBON -> {
                BlockPos at = BlockPos.of(c.getLong("at"));
                boolean near = p != null && p.blockPosition().closerThan(at, 12);
                int far = p == null ? 0 : (int) Math.sqrt(p.blockPosition().distSqr(at));
                out.add(new Option("cut", "Cut the ribbon", "The folk gather; a short speech. The builders and the town think better of you.", near,
                    "Walk to it first (" + far + " blocks)"));
                out.add(new Option("steward", "Send the steward", "Opened without you. A little less goodwill.", true, ""));
            }
            case WEDDING -> {
                long t = level.getDayTime() % 24000L;
                boolean here = p != null && Hustings.atTheBoard(village, p) && t >= 11000L && t < 15000L;
                out.add(new Option("officiate", "Officiate", "At the board at dusk. The couple and their friends won't forget it.", here,
                    "At the board, at dusk (from late afternoon till early night)"));
                out.add(new Option("steward", "Send the steward", "The steward officiates. Fine, if forgettable.", true, ""));
            }
            case FUNERAL -> {
                long t = level.getDayTime() % 24000L;
                boolean here = p != null && (Hustings.atTheBoard(village, p) || near(p, village, "chapel") || near(p, village, "graveyard"));
                out.add(new Option("attend", "Attend and speak", "A short word. The family notices.", here && t >= 9000L,
                    "At the board, the chapel or the graveyard, from the afternoon"));
                out.add(new Option("note", "Send a note", "A note and the town's sympathy. Better than nothing.", true, ""));
            }
            case BABY -> {
                VillageFolkEntity child = DutyBook.folk(level, c.getString("a"));
                boolean near = p != null && child != null && p.distanceToSqr(child) < 10 * 10;
                out.add(new Option("visit", "Call with a gift (2c)", "Two coins from the treasury to the parents, in person.", near && coins >= 2,
                    child == null ? "The family isn't about" : coins < 2 ? "The treasury is empty" : "Walk to the little one first"));
                out.add(new Option("note", "Send a note", "Congratulations, in writing.", true, ""));
            }
            case STATUE -> {
                out.add(new Option("statue", "Accept a statue", "Raised by the hall of the stores' own stone (or bought in): eleven blocks and a plaque.", true, ""));
                out.add(new Option("plaque", "A plaque will do", "A sign on the hall, of the stores' wood. Modest; the town likes modest.", true, ""));
                out.add(new Option("decline", "Decline", "No monument. They'll like you for it, and say so.", true, ""));
            }
        }
        return out;
    }

    static boolean near(ServerPlayer p, UUID village, String structure) {
        BlockPos at = Villages.builtAt(village, structure);
        return at != null && p.blockPosition().closerThan(at, 16);
    }

    static UUID uuidOr(String s, UUID or) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return or; }
    }

    /** The leader decides an item (the desk's button). What to tell it ("!" a refusal). */
    public static String decide(ServerLevel level, ServerPlayer p, Villages.Village v, int id, String opt) {
        UUID village = v.id();
        CompoundTag c = byId(village, id);
        if (c == null) return "!That's been dealt with already.";
        Option o = null;
        for (Option x : options(level, p, village, c)) if (x.key().equals(opt)) o = x;
        if (o == null) return "!No such choice.";
        if (!o.ok()) return "!" + o.why() + ".";
        String said = apply(level, v, c, opt, false, p);
        if (said.startsWith("!")) return said;
        remove(village, c);
        MayorDuty.didSomething(level, village, 1);
        return said;
    }

    /**
     * What a choice does. {@code steward}: the steward is deciding it, the leader not by (half the good, a point the less).
     * Returns what is said.
     */
    static String apply(ServerLevel level, Villages.Village v, CompoundTag c, String opt, boolean steward, @Nullable ServerPlayer p) {
        UUID village = v.id();
        long day = Civics.day(level);
        String an = c.getString("an"), bn = c.getString("bn"), title = c.getString("title");
        UUID a = uuidOr(c.getString("a").split("\\|")[0], null), b = uuidOr(c.getString("b"), null);
        String by = steward ? "the steward" : "you";
        int appr = 0, feelA = 0, feelB = 0;
        DutyLines.Kind lineA = null, lineB = null;
        String what = "", said;
        List<UUID> parties = new ArrayList<>();
        if (a != null) parties.add(a);
        if (b != null) parties.add(b);
        switch (kind(c)) {
            case PETITION -> {
                CompoundTag pet = Petitions.byId(village, Integer.parseInt(c.getString("key")));
                if (pet == null || !Petitions.OPEN.equals(pet.getString("state"))) return "!The petition's no longer open.";
                what = pet.getString("words");
                for (Tag t : pet.getList("names", Tag.TAG_STRING)) parties.add(uuidOr(t.getAsString().split("\\|", 2)[0], village));
                switch (opt) {
                    case "yes" -> {
                        int cost = c.getInt("coins");
                        if (Ledger.coins(village) < cost) return "!The treasury holds " + Ledger.coins(village) + " of the " + cost + " coins.";
                        Ledger.takeCoins(village, cost);
                        String bought = buyMakings(level, v, Petitions.kind(pet), cost);
                        Petitions.approve(level, v, pet, steward ? "the steward" : DutyBook.styled(village));
                        appr = 3; feelA = 5; lineA = DutyLines.Kind.PETITION_YES;
                        said = "Approved: " + what + ", on the treasury (" + cost + " coins" + (bought.isEmpty() ? "" : "; bought in: " + bought)
                            + "). It goes on the town's works.";
                    }
                    case "council" -> {
                        int[] vote = DutyBook.councilVote(level, village, Values.Value.HOMES, Petitions.signed(pet) * 3, what);
                        if (vote[0] > vote[1]) {
                            Petitions.approve(level, v, pet, "the council");
                            appr = 1; feelA = 2; lineA = DutyLines.Kind.TO_COUNCIL;
                            said = "Put to the council: carried, " + vote[0] + " to " + vote[1] + ". " + MayorDesk.capital(what) + " goes on the works.";
                        } else {
                            appr = -1; feelA = -2; lineA = DutyLines.Kind.TO_COUNCIL;
                            pet.putString("state", Petitions.LAPSED);
                            pet.putLong("lapsed", day);
                            Civics.changed();
                            said = "Put to the council: lost, " + vote[0] + " to " + vote[1] + ". The petition falls.";
                        }
                    }
                    default -> {
                        pet.putString("state", Petitions.LAPSED);
                        pet.putLong("lapsed", day);
                        Civics.changed();
                        appr = -2; feelA = -5; lineA = DutyLines.Kind.PETITION_NO;
                        said = "Turned down: " + what + ".";
                    }
                }
                for (UUID u : parties) if (!u.equals(a)) DutyBook.feel(level, village, u, feelA / 2);
            }
            case DISPUTE -> {
                String about = c.getString("about");
                VillageFolkEntity fa = Civics.find(level, a), fb = Civics.find(level, b);
                what = "the " + about + " between " + an + " and " + bn;
                int owed = fa != null && fb != null ? debt(fa, fb) : 0;
                switch (opt) {
                    case "a" -> {
                        feelA = 6; feelB = -6; lineA = DutyLines.Kind.RULED_FOR; lineB = DutyLines.Kind.RULED_AGAINST;
                        if (about.equals("debt") && fa != null && fb != null) { int k = Math.min(owed, fb.purse()); if (k > 0 && fb.spend(k)) fa.earn(k); }
                        if (about.equals("fence")) TownWork.take(level, v, s -> s.is(ItemTags.PLANKS), 2);
                        if (fa != null && fb != null) fb.life().feel(a, an, -4);
                        said = "You found for " + an + ".";
                    }
                    case "b" -> {
                        feelA = -6; feelB = 6; lineA = DutyLines.Kind.RULED_AGAINST; lineB = DutyLines.Kind.RULED_FOR;
                        if (fa != null && fb != null) fa.life().feel(b, bn, -4);
                        said = "You found for " + bn + ".";
                    }
                    default -> {
                        feelA = 1; feelB = 1; lineA = DutyLines.Kind.SPLIT; lineB = DutyLines.Kind.SPLIT;
                        if (about.equals("debt") && fa != null && fb != null) { int k = Math.min(owed / 2, fb.purse()); if (k > 0 && fb.spend(k)) fa.earn(k); }
                        if (fa != null && fb != null) { fa.life().feel(b, bn, 8); fb.life().feel(a, an, 8); }
                        appr = 1;
                        said = "You split it between " + an + " and " + bn + ". They may yet speak again.";
                    }
                }
                if (about.equals("arrears")) Landlords.ruled(level, v, c, opt);     // [wpc-let] the house: put out, written off, or split
            }
            case PLAN -> {
                String next = c.getString("key");
                what = Villages.spoken(next);
                if (opt.equals("yes")) {
                    DutyBook.book(village).putString("signed", next);
                    Villages.request(village, next);
                    appr = 1;
                    for (VillageFolkEntity f : Civics.grown(village)) if (Values.top(f) == Values.Value.PROGRESS || Values.top(f) == Values.Value.HOMES) DutyBook.feel(level, village, f.getUUID(), 2);
                    said = "Signed off: " + what + ". The builders get on with it.";
                } else {
                    String alt = c.getString("alt");
                    if (!alt.isEmpty()) {
                        Villages.request(village, alt);
                        DutyBook.book(village).putString("signed", alt);
                        said = MayorDesk.capital(Villages.spoken(alt)) + " goes first; " + what + " after.";
                    } else said = "Sent back to be redrawn.";
                    appr = -1;
                }
            }
            case ACCOUNTS -> {
                what = "the week's accounts";
                if (opt.equals("audit")) {
                    appr = 1;
                    String found = Troubles.audit(level, v);
                    said = "You went through the books at the hall. " + found;
                    DutyBook.influence(level, village, 1);
                } else {
                    feelA = 2;
                    said = "Signed. The steward looks relieved.";
                }
            }
            case WATCH -> {
                what = "the watch's hands";
                int n = opt.equals("two") ? 2 : opt.equals("one") ? 1 : 0;
                int moved = toWatch(level, village, n);
                if (n == 0) { feelA = -3; appr = -1; said = "The watch makes do."; }
                else {
                    feelA = 3;
                    appr = 1;
                    Crime.deterred(village, day, "the leader put more hands on the watch");
                    said = moved + (moved == 1 ? " hand goes" : " hands go") + " to the watch.";
                }
            }
            case PARDON -> {
                what = "the sentence on " + an;
                if (c.getBoolean("player")) {                                // [citizen2] a player's plea: its cell, not a folk's record
                    String done = Pardons.decide(level, a, opt);
                    switch (done) {
                        case "pardoned" -> { feelB = -8; lineB = DutyLines.Kind.PARDON; appr = -1; said = an + " is pardoned, and walks out today."; }
                        case "halved" -> { feelB = -2; appr = 1; said = an + "'s sentence is halved."; }
                        default -> { feelB = 4; lineB = DutyLines.Kind.NO_PARDON; appr = 1; said = "The sentence on " + an + " stands."; }
                    }
                    if (done.isEmpty()) said = an + " is out already; nothing to decide.";
                    break;
                }
                VillageFolkEntity f = Civics.find(level, a);
                CompoundTag r = a != null && Crime.known(a) ? Crime.folk(a) : null;
                long now = level.getDayTime();
                switch (opt) {
                    case "pardon" -> {
                        if (r != null) r.putLong("until", now);
                        Crime.changed();
                        feelA = 10; feelB = -8; lineA = DutyLines.Kind.PARDON; lineB = DutyLines.Kind.PARDON;
                        appr = -1;
                        if (f != null) f.persona().remember(day, "the " + DutyBook.title(village) + " pardoned me", 6);
                        said = an + " is pardoned, and free today.";
                    }
                    case "halve" -> {
                        if (r != null && r.getLong("until") > now) r.putLong("until", now + (r.getLong("until") - now) / 2);
                        Crime.changed();
                        feelA = 4; feelB = -2; lineA = DutyLines.Kind.PARDON;
                        appr = 1;
                        said = an + "'s sentence is halved.";
                    }
                    default -> {
                        feelA = -3; feelB = 4; lineB = DutyLines.Kind.NO_PARDON;
                        appr = 1;
                        said = "The sentence stands.";
                    }
                }
            }
            case LICENCE -> {
                UUID from = uuidOr(c.getString("from"), null);
                what = "a market licence";
                DutyBook.book(village).putLong("licenced", day);
                switch (opt) {
                    case "fee", "free" -> {
                        MarketDays.declare(village, day + 1, MarketDays.Kind.EXTRA);
                        if (opt.equals("fee") && from != null) {
                            int fee = Math.min(c.getInt("coins"), Ledger.coins(from));
                            if (fee > 0) { Ledger.takeCoins(from, fee); Ledger.addCoins(village, fee); }
                            said = "Licensed: a market tomorrow, and " + fee + " coins to the treasury from the merchant's purse.";
                        } else {
                            if (from != null) Ledger.relate(village, from, 3);
                            appr = 1;
                            said = "Licensed, free: a market tomorrow.";
                        }
                        for (VillageFolkEntity f : Civics.grown(village)) if (Values.top(f) == Values.Value.WEALTH) DutyBook.feel(level, village, f.getUUID(), 2);
                    }
                    default -> {
                        for (VillageFolkEntity f : Civics.grown(village)) if (Values.top(f) == Values.Value.WEALTH) DutyBook.feel(level, village, f.getUUID(), -2);
                        said = "The merchant is sent home.";
                    }
                }
            }
            case ENVOY -> {
                what = "the envoy";
                if (p != null) said = PlayerLeader.envoy(level, p, opt.equals("yes"));
                else {
                    Ledger.note(village, "civic.envoy." + c.getString("key"), opt.equals("yes") ? "yes" : "no");
                    said = "The steward gave the envoy the town's answer: " + opt + ".";
                }
            }
            case RIBBON -> {
                what = c.getString("what");
                if (opt.equals("cut") && p != null) {
                    ribbonCeremony(level, v, p, BlockPos.of(c.getLong("at")), what);
                    appr = 3;
                    DutyBook.influence(level, village, 1);
                    said = "You cut the ribbon: " + what + " is open.";
                } else {
                    said = MayorDesk.capital(what) + " was opened by the steward.";
                }
            }
            case WEDDING -> {
                what = "the wedding of " + c.getString("key");
                String[] two = c.getString("a").split("\\|");
                parties.clear();
                parties.addAll(DutyBook.uuids(two));
                if (opt.equals("officiate") && p != null) {
                    appr = 2;
                    final String w = what;
                    Ledger.note(village, "duty.officiant", day + "|" + p.getName().getString());
                    CivicCues.playerSays(level, p.blockPosition(), p.getName().getString(),
                        DutyLines.say(level.getRandom(), DutyLines.Kind.WEDDING, p.getName().getString(), DutyBook.title(village), Villages.name(village), ""));
                    level.playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.2F, 1.2F);
                    CivicCues.after(level, 40, () -> DutyBook.witnesses(level, village, p, DutyLines.Kind.RIBBON_CHEER, w, 2));
                    for (UUID u : parties) DutyBook.feel(level, village, u, 8);
                    said = "You officiated at " + what + ".";
                } else {
                    for (UUID u : parties) DutyBook.feel(level, village, u, 1);
                    said = "The steward officiated at " + what + ".";
                }
            }
            case FUNERAL -> {
                what = c.getString("what");
                if (opt.equals("attend") && p != null) {
                    appr = 2;
                    DutyBook.feelAll(village, 1);
                    CivicCues.playerSays(level, p.blockPosition(), p.getName().getString(),
                        DutyLines.say(level.getRandom(), DutyLines.Kind.FUNERAL, p.getName().getString(), DutyBook.title(village), Villages.name(village), what));
                    said = "You spoke at " + what + "'s funeral.";
                } else said = "A note to " + what + "'s family, with the town's sympathy.";
            }
            case BABY -> {
                what = "the new baby, " + an;
                VillageFolkEntity child = Civics.find(level, a);
                parties.clear();
                if (child != null) parties.addAll(child.parentIds());
                if (opt.equals("visit") && p != null && Ledger.coins(village) >= 2) {
                    Ledger.takeCoins(village, 2);
                    int each = 0;
                    for (UUID u : parties) {
                        VillageFolkEntity par = Civics.find(level, u);
                        if (par != null && each < 2) { par.earn(each == 0 ? 1 : 1); each++; }
                        DutyBook.feel(level, village, u, 6);
                    }
                    if (each < 2) Ledger.addCoins(village, 2 - each);
                    appr = 2;
                    DutyBook.parties(level, village, parties, DutyLines.Kind.BABY, "");
                    said = "You called on " + an + "'s family with the town's gift.";
                } else {
                    for (UUID u : parties) DutyBook.feel(level, village, u, 1);
                    said = "A note of congratulations to " + an + "'s family.";
                }
            }
            case STATUE -> {
                what = "a monument";
                switch (opt) {
                    case "statue" -> {
                        String r = MayorDuty.raiseStatue(level, v, false);
                        if (r.startsWith("!")) return r;
                        said = r;
                    }
                    case "plaque" -> {
                        String r = MayorDuty.raiseStatue(level, v, true);
                        if (r.startsWith("!")) return r;
                        appr = 1;
                        said = r;
                    }
                    default -> {
                        appr = 3;
                        DutyBook.feelAll(village, 2);
                        said = "You declined a monument. The town thinks the more of you for it.";
                    }
                }
            }
            default -> said = "";
        }
        if (steward) appr = appr / 2 - 1;
        if (steward) { feelA /= 2; feelB /= 2; }
        DutyBook.feel(level, village, a, feelA);
        DutyBook.feel(level, village, b, feelB);
        if (!steward) {
            if (lineA != null && a != null) DutyBook.parties(level, village, List.of(a), lineA, what);
            if (lineB != null && b != null) DutyBook.parties(level, village, List.of(b), lineB, what);
        } else DutyBook.parties(level, village, parties, DutyLines.Kind.STEWARD_CALL, what);
        String landed = feelA > 0 && feelB < 0 ? an + " pleased, " + bn + " not" : feelA < 0 && feelB > 0 ? bn + " pleased, " + an + " not"
            : appr > 0 ? "well received" : appr < 0 ? "badly received" : "taken in its stride";
        DutyBook.approval(level, village, appr, (steward ? "the steward: " : "") + kind(c).label.toLowerCase(Locale.ROOT).replace("a sign-off: ", "") + " (" + shorten(what) + ")");
        DutyBook.record(level, village, title + ": " + said, landed, appr, steward ? "the steward" : DutyBook.styled(village), parties);
        Villages.tell(village, day, (steward ? "the steward" : DutyBook.styled(village)) + " decided: " + shorten(title) + " (" + opt + ")");
        if (steward) DutyBook.away(level, village, "the steward decided " + shorten(title) + ": " + said);
        return said;
    }

    static String shorten(String s) {
        return s.length() > 60 ? s.substring(0, 57) + "..." : s;
    }

    /**
     * The makings a petition's works will want, bought into the stores where they are short (TownImports: out of other towns'
     * stores, paid to their treasuries), and the rest of the coin set aside paid to the hand who will do the work. The coin
     * was taken from the treasury by the caller; all of it goes somewhere real. What was bought, in words.
     */
    static String buyMakings(ServerLevel level, Villages.Village v, Petitions.Kind k, int coins) {
        UUID id = v.id();
        Ledger.addCoins(id, coins);                                          // back in, for TownImports to pay out of the treasury
        int before = Ledger.coins(id);
        List<String> got = new ArrayList<>();
        if (!Petitions.afford(level, v, k)) {
            switch (k) {
                case BENCH -> buy(level, v, Items.OAK_PLANKS, 2, 1, got);
                case LIGHT -> { buy(level, v, Items.TORCH, 1, 1, got); buy(level, v, Items.OAK_PLANKS, 2, 1, got); }
                case WELL -> {
                    buy(level, v, Items.COBBLESTONE, 8, 2, got);
                    if (Market.stock(level, id, s -> s.is(Items.BUCKET) || s.is(Items.WATER_BUCKET)) == 0) buy(level, v, Items.BUCKET, 1, 3, got);
                }
                default -> { }
            }
        }
        int spent = Math.max(0, before - Ledger.coins(id));
        int wage = Math.max(0, Math.min(Ledger.coins(id), coins - spent));
        if (wage > 0) {
            VillageFolkEntity hand = null;
            for (VillageFolkEntity f : Civics.grown(id)) if (hand == null || f.stationTask() == AssistantEntity.StationTask.HAUL) hand = f;
            if (hand != null) {
                Ledger.takeCoins(id, wage);
                hand.earn(wage);
            }
        }
        return String.join(", ", got);
    }

    private static void buy(ServerLevel level, Villages.Village v, Item item, int n, int price, List<String> got) {
        if (Market.stock(level, v.id(), s -> s.is(item)) >= n) return;
        TownImports.Bought b = TownImports.buy(level, v, item, n, price, 1, true);
        if (b.lots() > 0) got.add(b.items() + " " + new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT) + " from " + b.from());
    }

    /** Hands from the busiest trades to the watch. How many moved. */
    static int toWatch(ServerLevel level, UUID village, int n) {
        int moved = 0;
        java.util.Map<AssistantEntity.StationTask, Integer> count = new java.util.EnumMap<>(AssistantEntity.StationTask.class);
        List<VillageFolkEntity> folk = Civics.grown(village);
        for (VillageFolkEntity f : folk) count.merge(f.stationTask(), 1, Integer::sum);
        folk.sort((x, y) -> count.getOrDefault(y.stationTask(), 0) - count.getOrDefault(x.stationTask(), 0));
        for (VillageFolkEntity f : folk) {
            if (moved >= n) break;
            AssistantEntity.StationTask t = f.stationTask();
            if (t == AssistantEntity.StationTask.GUARD || t == AssistantEntity.StationTask.NONE && count.getOrDefault(t, 0) < 1 || f.isOld() || count.getOrDefault(t, 0) < 2) continue;
            f.setJob(AssistantEntity.StationTask.GUARD);
            count.merge(t, -1, Integer::sum);
            moved++;
        }
        return moved;
    }

    /** The opening: the folk near come to see, the leader says a line, the bell, the cheer. */
    static void ribbonCeremony(ServerLevel level, Villages.Village v, ServerPlayer p, BlockPos at, String what) {
        UUID village = v.id();
        String name = p.getName().getString();
        int came = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            if (came >= 6 || f.isSleeping() || f.distanceToSqr(at.getX(), at.getY(), at.getZ()) > 48 * 48) continue;
            f.getNavigation().moveTo(at.getX() + 0.5 + (came % 3) - 1, at.getY(), at.getZ() + 2.5 + came / 3, 0.7);
            came++;
        }
        level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.4F, 1.1F);
        CivicCues.after(level, 40, () -> CivicCues.playerSays(level, p.blockPosition(), name,
            DutyLines.say(level.getRandom(), DutyLines.Kind.RIBBON, name, DutyBook.title(village), Villages.name(village), what)));
        CivicCues.after(level, 70, () -> {
            level.playSound(null, p.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0F, 1.0F);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, 20, 1.2, 0.6, 1.2, 0.05);
            FireworkShows.salute(level, v, at, 1);
        });
        CivicCues.after(level, 100, () -> DutyBook.witnesses(level, village, p, DutyLines.Kind.RIBBON_CHEER, what, 3));
        Villages.tell(village, Civics.day(level), name + " opened " + what);
    }

    // ------------------------------------------------------------------ lapsing

    /** Past its day: the steward takes it if the leader has not been about since it was posted; else it lapses, with its consequence. */
    static void lapse(ServerLevel level, Villages.Village v, CompoundTag c, long day) {
        UUID village = v.id();
        remove(village, c);
        boolean seen = MayorDuty.seenSince(village, c.getLong("day"));
        Kind k = kind(c);
        if (k == Kind.PARDON && c.getBoolean("player") && seen) Pardons.decide(level, uuidOr(c.getString("a"), null), "stand");   // [citizen2] ignored: it stands
        if (!seen && k != Kind.STATUE) {
            String opt = switch (k) {
                case PETITION -> "council";
                case DISPUTE -> "split";
                case PLAN -> "yes";
                case ACCOUNTS -> "sign";
                case WATCH -> "one";
                case PARDON -> "stand";
                case LICENCE -> "fee";
                case ENVOY -> "no";
                case RIBBON, WEDDING -> "steward";
                default -> "note";
            };
            if (k == Kind.PETITION && Council.members(village).size() < 3) opt = "no";
            String said = apply(level, v, c, opt, true, null);
            if (said.startsWith("!")) DutyBook.record(level, village, c.getString("title"), "lapsed", 0, "nobody", null);
            MayorDuty.stewardCount(village);
            return;
        }
        // Left on the desk while the leader was about: ignored, and it shows.
        String an = c.getString("an"), bn = c.getString("bn");
        UUID a = uuidOr(c.getString("a").split("\\|")[0], null), b = uuidOr(c.getString("b"), null);
        int appr;
        String landed;
        switch (k) {
            case PETITION -> {
                appr = -2; landed = an + " and the signers sour";
                DutyBook.feel(level, village, a, -4);
                CompoundTag pet = Petitions.byId(village, Integer.parseInt(c.getString("key")));
                if (pet != null) for (Tag t : pet.getList("names", Tag.TAG_STRING)) DutyBook.feel(level, village, uuidOr(t.getAsString().split("\\|", 2)[0], village), -2);
            }
            case DISPUTE -> {
                appr = -1; landed = "the quarrel goes on";
                DutyBook.feel(level, village, a, -3);
                DutyBook.feel(level, village, b, -3);
                VillageFolkEntity fa = Civics.find(level, a), fb = Civics.find(level, b);
                if (fa != null && fb != null) { fa.life().feel(b, bn, -5); fb.life().feel(a, an, -5); }
            }
            case WATCH -> { appr = -1; landed = "the watch feels unheard"; DutyBook.feel(level, village, a, -3); }
            case RIBBON -> { appr = -2; landed = "the builders opened it themselves"; }
            case WEDDING -> { appr = -2; landed = "the couple noticed who wasn't there"; for (UUID u : DutyBook.uuids(c.getString("a").split("\\|"))) DutyBook.feel(level, village, u, -4); }
            case FUNERAL -> { appr = -3; landed = "the family noticed who wasn't there"; DutyBook.feelAll(village, -1); }
            case BABY -> { appr = -1; landed = "the parents noticed"; }
            case LICENCE -> { appr = -1; landed = "the merchant went elsewhere"; }
            case STATUE -> { appr = 0; landed = "the offer lapsed"; }
            default -> { appr = -1; landed = "left undone"; }
        }
        String what = c.getString("title");
        if (k != Kind.STATUE) {
            DutyBook.approval(level, village, appr, "ignored: " + shorten(what));
            MayorDuty.neglect(level, village, 1, "ignored " + shorten(what));
            List<UUID> ps = new ArrayList<>();
            if (a != null) ps.add(a);
            if (b != null) ps.add(b);
            DutyBook.parties(level, village, ps, DutyLines.Kind.IGNORED, what.toLowerCase(Locale.ROOT));
        }
        DutyBook.record(level, village, what + ": left undecided", landed, appr, "nobody", null);
    }

    // ------------------------------------------------------------------ the morning's word

    static void ping(ServerLevel level, UUID village, int fresh) {
        ServerPlayer p = DutyBook.leader(level, village);
        if (p == null || fresh <= 0) return;
        int all = open(village).size();
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("The order of the day in " + Villages.name(village) + ": " + all
            + (all == 1 ? " thing" : " things") + " on your desk (the Seal of Office, or the Town Hall's Office tab).").withStyle(ChatFormatting.GOLD));
        level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
    }
}
