package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.BattleModel;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [battle] The town's wars, written up: every war it has fought, from the first shot to the treaty, kept with the world on
 * its books (Ledger "pw.war.N"), with the war still going kept as it goes ("pw.open/&lt;enemy&gt;").
 *
 * <p>Each war: the enemy and the days; what it was for (the goal and the quarrel, from the war's books); how it ended
 * (victory, defeat, a treaty that gave part, or a stalemate) and the treaty's terms; what it cost in lives (killed,
 * wounded and taken, each side's, the fallen by name), in coin (the war footing's cost, the reparations and tribute paid
 * or received, what was taken, the siege damage mended) and in buildings (blocks broken, fires lit, mended); the land won
 * or lost; its battles, each with its summary and casualties, and the biggest one's map (where every company stood);
 * the commanders and the heroes; the casualties by kind of company; a timeline of everything worth telling; and the
 * memorial it left in the square. The town's totals over all of them head the page (the War Banner's Past wars, the
 * board's War room): wars fought, won and lost, lives lost all told, net cost. The chronicle says where to read it.
 */
public final class PastWars {

    private PastWars() {}

    static final int TIMELINE = 40, BATTLES = 10, HEROES = 8, FALLEN = 12, KEPT = 30;
    private static volatile long today;

    static void today(long day) {
        today = day;
    }

    // ------------------------------------------------------------------ the war going on

    static CompoundTag open(UUID us, UUID them) {
        String s = Ledger.note(us, "pw.open/" + them);
        CompoundTag t = null;
        if (s != null && !s.isEmpty()) {
            try {
                t = TagParser.parseTag(s);
            } catch (Exception ignored) {
                t = null;
            }
        }
        if (t == null) {
            t = new CompoundTag();
            t.putString("enemy", them.toString());
            t.putString("enemyName", Villages.name(them));
            long began = Wars.since(us, them);
            t.putLong("began", began < 0 ? today : began);
        }
        return t;
    }

    static void keep(UUID us, UUID them, CompoundTag t) {
        Ledger.note(us, "pw.open/" + them, t.toString());
    }

    static void push(CompoundTag t, String key, String line, int most) {
        ListTag l = t.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) if (l.getString(i).equals(line)) return;
        l.add(StringTag.valueOf(line));
        while (l.size() > most) l.remove(0);
        t.put(key, l);
    }

    /** Something worth telling, on the timeline of every war the town is in. */
    static void event(UUID town, String kind, String text) {
        for (UUID them : Wars.enemies(town)) {
            CompoundTag t = open(town, them);
            push(t, "timeline", "day " + today + ": " + text, TIMELINE);
            if (kind.equals("fire")) t.putInt("fires", t.getInt("fires") + 1);
            keep(town, them, t);
        }
    }

    /** A commander of the town's in this war, and its way. */
    static void commander(UUID town, UUID enemy, String name, String way) {
        if (!Wars.atWar(town, enemy)) return;
        CompoundTag t = open(town, enemy);
        push(t, "commanders", name + " (" + way + ")", 6);
        keep(town, enemy, t);
    }

    /** A hero of the town's in this war. */
    static void hero(UUID town, UUID enemy, String name) {
        if (!Wars.atWar(town, enemy)) return;
        CompoundTag t = open(town, enemy);
        push(t, "heroes", name, HEROES);
        keep(town, enemy, t);
    }

    /**
     * A battle fought (Battles.record): each side's killed, wounded and taken, by kind of company; its summary; the map of
     * where each company stood (for the biggest battle).
     */
    static void battle(ServerLevel level, Campaigns.Campaign c, Battles.Battle b) {
        if (b.side[0] == null || b.side[1] == null) return;
        int[][] tally = new int[2][3];
        CompoundTag[] kinds = { new CompoundTag(), new CompoundTag() };
        for (int i = 0; i < 2; i++) {
            for (Armies.Fighter f : b.side[i].fighters) {
                int k = f.dead ? 0 : f.order == Armies.Order.CAPTIVE ? 2 : f.order == Armies.Order.YIELDED || f.tended ? 1 : -1;
                if (k < 0) continue;
                tally[i][k]++;
                Companies.Company co = Companies.companyOf(f.id);
                String kind = co != null ? co.kind.name() : kindByRole(f.role);
                CompoundTag kt = kinds[i].getCompound(kind);
                kt.putInt(k == 0 ? "killed" : k == 1 ? "wounded" : "taken", kt.getInt(k == 0 ? "killed" : k == 1 ? "wounded" : "taken") + 1);
                kinds[i].put(kind, kt);
            }
            // Those beaten on paper past the drawn ones: wounded, by the model.
            if (b.down[i] > tally[i][0] + tally[i][1] + tally[i][2]) tally[i][1] += b.down[i] - (tally[i][0] + tally[i][1] + tally[i][2]);
        }
        CompoundTag map = snapshot(b);
        long day = level.getDayTime() / 24000L;
        for (int i = 0; i < 2; i++) {
            UUID us = b.side[i].town, them = b.side[1 - i].town;
            CompoundTag t = open(us, them);
            CompoundTag one = new CompoundTag();
            one.putString("name", Battles.capital(c.name));
            one.putLong("day", day);
            one.putString("result", b.winner < 0 ? "drawn" : b.winner == i ? "won" : "lost");
            one.putString("summary", String.join(" ", b.story));
            one.putIntArray("ours", tally[i]);
            one.putIntArray("theirs", tally[1 - i]);
            one.putBoolean("siege", b.assault);
            ListTag bl = t.getList("battles", Tag.TAG_COMPOUND);
            bl.add(one);
            while (bl.size() > BATTLES) bl.remove(0);
            t.put("battles", bl);
            add(t, "killed", tally[i][0]);
            add(t, "wounded", tally[i][1]);
            add(t, "taken", tally[i][2]);
            add(t, "killedThem", tally[1 - i][0]);
            add(t, "woundedThem", tally[1 - i][1]);
            add(t, "takenThem", tally[1 - i][2]);
            mergeKinds(t, "kinds", kinds[i]);
            mergeKinds(t, "kindsThem", kinds[1 - i]);
            int size = b.side[0].fighters.size() + b.side[1].fighters.size();
            if (size >= t.getInt("mapSize")) {
                CompoundTag m = map.copy();
                m.putBoolean("flip", i == 1);
                t.put("map", m);
                t.putInt("mapSize", size);
            }
            if (b.winner == i) t.putInt("won", t.getInt("won") + 1);
            else if (b.winner >= 0) t.putInt("lost", t.getInt("lost") + 1);
            keep(us, them, t);
        }
    }

    static String kindByRole(BattleModel.Role r) {
        return switch (r) {
            case ARCHER -> "ARCHERS";
            case RIDER -> "CAVALRY";
            case MEDIC -> "MEDICS";
            default -> "MILITIA";
        };
    }

    static void add(CompoundTag t, String k, int n) {
        t.putInt(k, t.getInt(k) + n);
    }

    static void mergeKinds(CompoundTag t, String key, CompoundTag add) {
        CompoundTag have = t.getCompound(key);
        for (String k : add.getAllKeys()) {
            CompoundTag a = add.getCompound(k), h = have.getCompound(k);
            for (String f : a.getAllKeys()) h.putInt(f, h.getInt(f) + a.getInt(f));
            have.put(k, h);
        }
        t.put(key, have);
    }

    /** Where each company stood as the battle was fought: x and z off its middle, which side, its kind, its strength. */
    static CompoundTag snapshot(Battles.Battle b) {
        CompoundTag m = new CompoundTag();
        ListTag l = new ListTag();
        double cx = b.centre.getX(), cz = b.centre.getZ();
        for (int i = 0; i < 2; i++) {
            for (Companies.Company co : Companies.of(b.side[i].town)) {
                CompoundTag k = new CompoundTag();
                k.putFloat("x", (float) (co.x - cx));
                k.putFloat("z", (float) (co.z - cz));
                k.putInt("side", i);
                k.putString("mark", co.kind.mark);
                k.putInt("men", co.start);
                l.add(k);
            }
        }
        m.put("companies", l);
        m.putString("name", b.c.name);
        return m;
    }

    /** Coin received by {@code to} from {@code from} under the war's treaty (reparations, tribute). */
    static void money(UUID to, UUID from, int coins) {
        if (coins <= 0) return;
        bump(to, from, "received", coins);
        bump(from, to, "paid", coins);
    }

    /**
     * One of the town's fallen in this war (WarAndPeace.fallen): on the war's own record as it happens, so the record names
     * exactly the dead of this war (not anybody lost to the same enemy since the day it began: two wars in a day, a skirmish
     * the day before the peace).
     */
    static void fell(UUID us, UUID them, String name) {
        if (!Wars.atWar(us, them)) return;
        CompoundTag t = open(us, them);
        ListTag l = t.getList("fallen", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) if (l.getString(i).equals(name)) return;
        if (l.size() < FALLEN) l.add(StringTag.valueOf(name));
        t.put("fallen", l);
        add(t, "fell", 1);
        keep(us, them, t);
    }

    /** Land won by {@code w} from {@code l}, in words. */
    static void land(UUID w, UUID l, String words) {
        set(w, l, "land", "won: " + words);
        set(l, w, "land", "lost: " + words);
    }

    /** The town's siege damage mended since its last war. */
    static void mended(UUID town, int blocks) {
        CompoundTag r = latest(town);
        if (r == null) return;
        r.putInt("mended", blocks);
        save(town, r.getInt("index"), r);
    }

    /** A number on the war with this enemy: on its record if it is over, else on the war going on. */
    /**
     * [warcommand] A war's coin, all told: what came in under the treaty and in plunder, less what was paid under it, the
     * footing, and the army's own bill (pay, kit, bread, sellswords).
     */
    public static int net(CompoundTag r) {
        return r.getInt("received") + r.getInt("plunder") - r.getInt("paid") - r.getInt("spending") - armyCost(r);
    }

    /** [warcommand] What the war's armies cost in pay, kit, bread and sellswords. */
    public static int armyCost(CompoundTag r) {
        return r.getInt("wages") + r.getInt("kit") + r.getInt("rations") + r.getInt("mercs");
    }

    static void bump(UUID us, UUID them, String key, int n) {
        if (Wars.atWar(us, them)) {
            CompoundTag t = open(us, them);
            add(t, key, n);
            keep(us, them, t);
            return;
        }
        CompoundTag r = latestWith(us, them);
        if (r == null) return;
        add(r, key, n);
        save(us, r.getInt("index"), r);
    }

    static void set(UUID us, UUID them, String key, String v) {
        if (Wars.atWar(us, them)) {
            CompoundTag t = open(us, them);
            t.putString(key, v);
            keep(us, them, t);
            return;
        }
        CompoundTag r = latestWith(us, them);
        if (r == null) return;
        r.putString(key, v);
        save(us, r.getInt("index"), r);
    }

    // ------------------------------------------------------------------ the war over

    /**
     * Peace made (WarAndPeace.makePeace): the war written up on both towns' books, its outcome by the terms, its costs,
     * the fallen by name from the war's books, the memorial.
     */
    static void closed(ServerLevel level, UUID aggressor, UUID defender, long day, WarAndPeace.Terms terms, String text, int repaid, String how) {
        for (UUID us : new UUID[]{ aggressor, defender }) {
            UUID them = us.equals(aggressor) ? defender : aggressor;
            CompoundTag t = open(us, them);
            WarBooks.Book book = WarBooks.book(us, them);
            t.putLong("ended", day);
            t.putLong("days", Math.max(0, day - t.getLong("began")));
            t.putString("cause", cause(book));
            t.putBoolean("aggressor", book != null && book.aggressor);
            t.putInt("spending", book == null ? 0 : book.cost);
            String outcome;
            if (terms.share() >= 2) outcome = us.equals(aggressor) ? "VICTORY" : "DEFEAT";
            else if (terms.share() == 1) outcome = "TREATY";
            else if (repaid > 0) outcome = us.equals(defender) ? "VICTORY" : "DEFEAT";
            else outcome = "STALEMATE";
            t.putString("outcome", outcome);
            t.putString("terms", text);
            t.putString("how", how);
            if (terms.coins() > 0 && terms.share() > 0) {
                if (us.equals(aggressor)) add(t, "received", terms.coins());
                else add(t, "paid", terms.coins());
            }
            if (repaid > 0) {
                if (us.equals(defender)) add(t, "received", repaid);
                else add(t, "paid", repaid);
            }
            if (!t.contains("land") && text.contains("land")) {
                for (String part : text.split("; ")) if (part.contains("land") || part.contains("border")) t.putString("land", part);
            }
            if (!t.contains("fallen")) t.put("fallen", new ListTag());        // the war's own dead, written as they fell (fell)
            t.putInt("killed", Math.max(t.getInt("killed"), t.getInt("fell")));  // the lives line counts every one of them, in battle or out
            t.putInt("broken", WarDamage.waiting(us));
            t.putString("memorial", "a plaque for the war with " + Villages.name(them) + " in the square, and Remembrance Day each year");
            int n = (int) WarBooks.num(Ledger.note(us, "pw.count"), 0);
            t.putInt("index", n);
            save(us, n, t);
            Ledger.note(us, "pw.count", Integer.toString(n + 1));
            Ledger.forget(us, "pw.open/" + them);
            if (n >= KEPT) Ledger.forget(us, "pw.war." + (n - KEPT));
            Villages.tell(us, day, "the war with " + Villages.name(them) + " is written up in the town's war record ("
                + outcome.toLowerCase(java.util.Locale.ROOT) + "): the board's War room, and the War Banner's Past wars");
        }
    }

    /** Whose war, and what for, in a line: "ours, for tribute (twenty coins)", "theirs, to stand firm against Mossbury's demands". */
    static String cause(@Nullable WarBooks.Book book) {
        if (book == null) return "";
        String words = book.goal.words, text = book.goalText.isEmpty() ? "" : WarBooks.clean(book.goalText);
        String why = text.startsWith("to ") ? text                                  // the defender's own words say it all
            : (words.startsWith("to ") ? words : "for " + words) + (text.isEmpty() || text.equals(words) ? "" : " (" + text + ")");
        return (book.aggressor ? "ours, " : "theirs, ") + why;
    }

    static void save(UUID town, int index, CompoundTag t) {
        Ledger.note(town, "pw.war." + index, t.toString());
    }

    @Nullable
    static CompoundTag record(UUID town, int index) {
        String s = Ledger.note(town, "pw.war." + index);
        if (s == null || s.isEmpty()) return null;
        try {
            return TagParser.parseTag(s);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    static CompoundTag latest(UUID town) {
        int n = (int) WarBooks.num(Ledger.note(town, "pw.count"), 0);
        return n == 0 ? null : record(town, n - 1);
    }

    @Nullable
    static CompoundTag latestWith(UUID us, UUID them) {
        int n = (int) WarBooks.num(Ledger.note(us, "pw.count"), 0);
        for (int i = n - 1; i >= Math.max(0, n - KEPT); i--) {
            CompoundTag r = record(us, i);
            if (r != null && r.getString("enemy").equals(them.toString())) return r;
        }
        return null;
    }

    // ------------------------------------------------------------------ the page

    /** The Past wars page: the totals, then every war (newest first), each in full (the after-action report is the same record). */
    public static CompoundTag page(@Nullable UUID town) {
        CompoundTag p = new CompoundTag();
        ListTag wars = new ListTag();
        int fought = 0, won = 0, lost = 0, lives = 0, net = 0;
        if (town != null) {
            for (UUID them : Wars.enemies(town)) {
                CompoundTag t = open(town, them).copy();
                t.putString("outcome", "ONGOING");
                t.putLong("days", Math.max(0, today - t.getLong("began")));
                wars.add(t);
            }
            int n = (int) WarBooks.num(Ledger.note(town, "pw.count"), 0);
            for (int i = n - 1; i >= Math.max(0, n - KEPT); i--) {
                CompoundTag r = record(town, i);
                if (r == null) continue;
                wars.add(r);
            }
            for (int i = 0; i < wars.size(); i++) {
                CompoundTag r = wars.getCompound(i);
                if (!r.getString("outcome").equals("ONGOING")) fought++;
                if (r.getString("outcome").equals("VICTORY")) won++;
                if (r.getString("outcome").equals("DEFEAT")) lost++;
                lives += r.getInt("killed");
                net += net(r);
            }
        }
        p.putInt("fought", fought);
        p.putInt("won", won);
        p.putInt("lost", lost);
        p.putInt("lives", lives);
        p.putInt("net", net);
        p.put("wars", wars);
        p.putString("town", town == null ? "" : Villages.name(town));
        return p;
    }

    /** Tests: the town's wars on record. */
    public static int countForTests(UUID town) {
        return (int) WarBooks.num(Ledger.note(town, "pw.count"), 0);
    }

    /** Tests: one war's record. */
    @Nullable
    public static CompoundTag recordForTests(UUID town, int index) {
        return record(town, index);
    }

    /** Tests: the war going on, as written so far. */
    public static CompoundTag openForTests(UUID us, UUID them) {
        return open(us, them);
    }
}
