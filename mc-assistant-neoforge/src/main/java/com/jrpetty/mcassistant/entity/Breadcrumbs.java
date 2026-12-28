package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.block.ClueBlock;
import com.jrpetty.mcassistant.detective.EvidencePlan;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lead;
import com.jrpetty.mcassistant.item.DetectiveItems;
import com.jrpetty.mcassistant.item.EvidenceBagItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * [detective] What a crime leaves behind, and finding it.
 *
 * <p><b>Laying it.</b> When a deed is done, every clue it could leave is drafted from the truth (the culprit's own facts,
 * the way it ran, why it did it, what it used and took): boot prints with their size and heading, a scrap of its clothes
 * or of its colour on a fence, a few of its hairs, a note that gives away a motive (an IOU, a threat, a bitter letter),
 * the splinters of a lock forced with the tools of its trade, blood with its drops leading off, the weapon or the goods
 * hidden in its own chest, what a fence or a drinker or a shopkeeper noticed, the hour (who wasn't abed). Each is a
 * partial pointer, always true of the culprit. The evidence profile (EvidencePlan) then chooses which of them this crime
 * actually leaves, so some leave one kind of evidence, some plenty, some only faint threads that cross at the culprit;
 * the rest are never laid. What is chosen is put in the world (traces on the ground, a thing in a chest) or in somebody's
 * memory, in an order that leads from the scene outwards, each clue's words pointing to where the next lies.
 *
 * <p><b>Finding it.</b> Right-click a trace to look closer: its words, where it points, and a sealed evidence bag with
 * its chain of custody (the case, what, where, when, by whom); the board gets the find as a note. A magnifying glass
 * picks out every trace nearby. A police search of a house finds what is hidden in it. The watch finds them too, as it
 * works the case, and writes them up.
 */
public final class Breadcrumbs {

    private Breadcrumbs() {}

    /** A clue that could be laid: what it tells, how it reads, where it goes. */
    record Draft(EvidencePlan.Option opt, String text, String hint, @Nullable BlockPos at, @Nullable UUID holder, String holderName,
                 String evidence, @Nullable ClueBlock.Trace trace, String place, int order) {}

    // ------------------------------------------------------------------ laying it

    static void lay(ServerLevel level, Villages.Village v, Mystery m, VillageFolkEntity f, @Nullable VillageFolkEntity victim, BlockPos to,
                    double heading, RandomSource r) {
        Long seed = SEED_FOR_TESTS;
        Random jr = seed != null ? new Random(seed * 31 + m.culprit().hashCode()) : new Random(r.nextLong());
        List<Draft> drafts = drafts(level, v, m, f, victim, to, heading, jr);
        if (ONLY_FOR_TESTS != null) drafts.removeIf(d -> !ONLY_FOR_TESTS.contains(d.opt().kind()));
        List<EvidencePlan.Option> opts = new ArrayList<>();
        for (Draft d : drafts) opts.add(d.opt());
        int[] w = DetectiveConfig.weights();
        EvidencePlan.Profile want = EvidencePlan.roll(jr, new EvidencePlan.Weights(w[0], w[1], w[2], w[3]), mods(level, f, m));
        if (PROFILE_FOR_TESTS != null) want = PROFILE_FOR_TESTS;
        EvidencePlan.Plan plan = EvidencePlan.plan(want, opts, m.suspects, m.truth, jr);
        if (LOG_FOR_TESTS) {
            StringBuilder sb = new StringBuilder("[MCA-DETECTIVE] case " + m.id + " wanted " + want + ", got " + plan.profile() + "; could leave:");
            for (EvidencePlan.Option o : opts) sb.append(' ').append(o.kind()).append(o.strong() ? "*" : "").append(o.forced() ? "!" : "")
                .append('=').append(com.jrpetty.mcassistant.detective.Lead.narrow(m.suspects, o.leads()).size());
            com.mojang.logging.LogUtils.getLogger().info(sb.toString());
        }
        m.profile = plan.profile();
        List<Draft> chosen = new ArrayList<>();
        for (EvidencePlan.Option o : plan.chosen()) for (Draft d : drafts) if (d.opt() == o) chosen.add(d);
        chosen.sort((a, b) -> Integer.compare(a.order(), b.order()));
        // What it took or used goes where the chosen clues say: its chest, the fence, or gone for good.
        boolean home = false, fence = false;
        for (Draft d : chosen) {
            if (d.place().equals("chest")) home = true;
            if (d.opt().kind().equals("goods_fence")) fence = true;
        }
        if (!home) {
            m.lootAt = null;
            m.loot = fence ? "" : "";
        }
        for (int i = 0; i < chosen.size(); i++) {
            Draft d = chosen.get(i);
            String hint = d.hint();
            if (hint.isEmpty() && i + 1 < chosen.size()) hint = pointer(level, v, chosen.get(i + 1));
            Mystery.Clue c = new Mystery.Clue(i + 1, d.opt().kind(), d.text(), hint, d.opt().leads(), d.opt().strong(), d.at(), d.holder(),
                d.holderName(), d.evidence());
            m.clues.add(c);
            place(level, m, c, d, f, to, heading);
        }
        findable(level, m, chosen, victim, f);
        // A violent crime leaves blood whether or not it is a clue the plan chose.
        // [health380] Beside the spot where something dropped or a footprint already lies on it: there was none at all then.
        if (m.kind.violent()) {
            for (int[] o : new int[][]{ { 0, 0 }, { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
                if (trace(level, m, m.where.offset(o[0], 0, o[1]), ClueBlock.Trace.BLOOD, Direction.NORTH, -1)) break;
            }
        }
        Detective.changed();
    }

    /** What tips this crime's evidence profile: the culprit's care, the crime, the hour, the weather. */
    static EvidencePlan.Mods mods(ServerLevel level, VillageFolkEntity f, Mystery m) {
        double careful = 0;
        var marks = Temperament.marks(f);
        if (marks.contains(Temperament.Mark.CLEVER)) careful += 0.5;
        if (marks.contains(Temperament.Mark.SHREWD)) careful += 0.4;
        if (marks.contains(Temperament.Mark.THRIFTY)) careful += 0.2;
        if (marks.contains(Temperament.Mark.CARELESS)) careful -= 0.6;
        if (marks.contains(Temperament.Mark.RECKLESS)) careful -= 0.4;
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return new EvidencePlan.Mods(careful, m.kind.severity, t >= 13000 && t <= 23000, level.isRaining());
    }

    /** Every clue this crime could leave, all of them read off the truth. */
    static List<Draft> drafts(ServerLevel level, Villages.Village v, Mystery m, VillageFolkEntity f, @Nullable VillageFolkEntity victim, BlockPos to,
                              double heading, Random r) {
        List<Draft> out = new ArrayList<>();
        Facts t = m.truth;
        String dir = Lead.compass(heading);
        boolean night = Math.floorMod(level.getDayTime(), 24000L) >= 13000;
        BlockPos home = f.getHome();
        // The witnesses: what each really saw. They cannot be unseen, so they are always in.
        for (Mystery.Sighting s : m.sightings) {
            if (s.recall.detail() < 1) continue;
            List<Lead> leads = Lead.of(s.recall, t);
            if (leads.isEmpty()) continue;
            String said = s.recall.describe(new Random(s.who.hashCode() ^ m.id));
            out.add(new Draft(new EvidencePlan.Option("witness", leads, s.recall.named, true), s.name + " saw it: \"" + said + "\"", "",
                null, s.who, s.name, "", null, s.player ? "none" : "holder", 40));
        }
        // Boot prints, unless the rain is on them.
        if (!level.isRaining()) {
            int b = t.boot();
            boolean blur = night || m.profile == EvidencePlan.Profile.SUBTLE || r.nextInt(3) == 0;
            Lead boot = blur ? Lead.boot(Math.max(4, b - 1), Math.min(10, b + 1)) : Lead.boot(b, b);
            List<Lead> leads = List.of(boot, Lead.heading(m.where.getX(), m.where.getZ(), heading, "off to the " + dir));
            out.add(new Draft(new EvidencePlan.Option("footprints", leads, false, false), "Muddy boot prints, " + (blur ? "about a size " + b
                + ", give or take" : "a size " + b) + ", heading off to the " + dir + ".", "", m.where, null, "", "cast", ClueBlock.Trace.FOOTPRINT,
                "trail", 20));
            if (home != null) {
                out.add(new Draft(new EvidencePlan.Option("trail", List.of(Lead.named(t.id(), t.name())), true, false),
                    "Boot prints, a size " + b + ", all the way from " + m.place + " to " + t.name() + "'s door.", "", m.where, null, "", "cast",
                    ClueBlock.Trace.FOOTPRINT, "door", 21));
            }
        }
        // A scrap of its clothes.
        if (t.colour() >= 0 && r.nextBoolean()) {
            out.add(new Draft(new EvidencePlan.Option("cloth", List.of(Lead.colour(t.colour())), false, false),
                "A torn thread of " + t.colourWord() + "-dyed cloth, snagged where somebody pushed past in a hurry.", "", null, null, "", "cloth",
                ClueBlock.Trace.CLOTH, "along", 25));
        } else if (!t.trade().isEmpty()) {
            out.add(new Draft(new EvidencePlan.Option("cloth", List.of(Lead.trade(t.trade(), t.outfit())), false, false),
                "A scrap torn from " + t.outfit() + ", caught where somebody pushed past in a hurry.", "", null, null, "", "cloth",
                ClueBlock.Trace.CLOTH, "along", 25));
        }
        // The outfit, changed out of on the way and stuffed out of sight (in a hedge, by the water): the clothes the witnesses saw.
        if (!t.trade().isEmpty() || t.colour() >= 0) {
            List<Lead> leads = new ArrayList<>();
            if (!t.trade().isEmpty()) leads.add(Lead.trade(t.trade(), t.outfit()));
            if (t.colour() >= 0) leads.add(Lead.colour(t.colour()));
            out.add(new Draft(new EvidencePlan.Option("ditched", leads, false, false), "A bundle of clothes stuffed out of sight: "
                + (t.trade().isEmpty() ? "plain clothes" : t.outfit()) + (t.colour() >= 0 ? ", with " + t.colourWord() + " about it" : "")
                + ". Somebody changed in a hurry.", "", null, null, "", "cloth", ClueBlock.Trace.BUNDLE, "ditch", 30));
        }
        if (t.hair() >= 0 && !t.hooded()) {
            out.add(new Draft(new EvidencePlan.Option("hair", List.of(Lead.hair(t.hair())), false, false),
                "A few " + t.hairWord() + " hairs, caught on a splinter.", "", m.where, null, "", "hair", ClueBlock.Trace.HAIR, "scene", 12));
        }
        // A note that gives away why.
        Set<UUID> why = motiveSet(level, v, m, victim);
        if (why.contains(t.id())) {
            out.add(new Draft(new EvidencePlan.Option("note", List.of(Lead.motive(why, "had a reason: " + m.motive.words)), false, false),
                noteText(m, r), "", m.where, null, "", "note", ClueBlock.Trace.NOTE, "scene", 10));
        }
        // The lock, forced with the tools of a trade.
        if (m.kind == Mystery.Kind.BURGLARY || m.kind == Mystery.Kind.SHOPLIFTING) {
            String[] tool = toolOf(t.trade());
            Set<UUID> group = new HashSet<>();
            for (Facts s : m.suspects) if (toolOf(s.trade())[0].equals(tool[0])) group.add(s.id());
            out.add(new Draft(new EvidencePlan.Option("lock", List.of(Lead.motive(group, "forced with " + tool[1])), false, false),
                "The lock's been forced, with " + tool[1] + " by the marks. The sort of thing a " + tool[0] + " carries.", "", m.where, null, "",
                "lock", ClueBlock.Trace.SPLINTERS, "scene", 11));
        }
        // [crimescene] Something of its trade dropped in the struggle or the hurry: the sort of thing one trade carries.
        if (m.kind.violent() || m.kind == Mystery.Kind.BURGLARY) {
            String[] tool = toolOf(t.trade());
            Set<UUID> group = new HashSet<>();
            for (Facts s : m.suspects) if (toolOf(s.trade())[0].equals(tool[0])) group.add(s.id());
            out.add(new Draft(new EvidencePlan.Option("tool", List.of(Lead.motive(group, "carries a " + tool[0] + "'s things")), false, false),
                droppedOf(tool[0]) + " The sort of thing a " + tool[0] + " has about them.", "", m.where, null, "", "goods", ClueBlock.Trace.TOOL,
                "scene", 13));
        }
        // Blood, and its drops leading off.
        if (m.kind.violent()) {
            List<Lead> leads = new ArrayList<>(List.of(Lead.heading(m.where.getX(), m.where.getZ(), heading, "off to the " + dir)));
            if (t.limp()) leads.add(Lead.limp());
            out.add(new Draft(new EvidencePlan.Option("blood", leads, false, false), "Blood on the ground, and drops leading off to the " + dir
                + (t.limp() ? ". Somebody was hurt, and limping." : "."), "", m.where, null, "", "blood", ClueBlock.Trace.BLOOD, "drops", 15));
        }
        // The weapon or the goods, hidden in its own chest.
        if (m.lootAt != null && (m.kind.violent() || m.kind == Mystery.Kind.SHOPLIFTING || m.kind == Mystery.Kind.BURGLARY)) {
            String what = m.kind.violent() ? cap(m.secret.replace("the ", "")) + ", with stains on it" : cap(m.goods);
            out.add(new Draft(new EvidencePlan.Option(m.kind.violent() ? "weapon" : "goods_home", List.of(Lead.named(t.id(), t.name())), true, false),
                what + ", hidden in " + t.name() + "'s chest.", "", m.lootAt, null, "", m.kind.violent() ? "weapon" : "goods", null, "chest", 90));
        }
        // What a fence, a drinker or a shopkeeper noticed.
        VillageFolkEntity fence = trader(level, v, f, victim, r);
        if (fence != null && (m.kind == Mystery.Kind.SHOPLIFTING || m.kind == Mystery.Kind.BURGLARY)) {
            List<Lead> leads = new ArrayList<>(List.of(Lead.sex(t.male())));
            if (!t.trade().isEmpty()) leads.add(Lead.trade(t.trade(), t.outfit()));
            out.add(new Draft(new EvidencePlan.Option("goods_fence", leads, false, false), fence.displayNameCap() + " bought " + m.goods
                + " off a " + t.sexWord() + (t.trade().isEmpty() ? "" : " in " + t.outfit()) + ". \"Didn't ask a name. I never do.\"", "",
                null, fence.getUUID(), fence.displayNameCap(), "goods", null, "holder", 60));
        }
        VillageFolkEntity drinker = trader(level, v, f, victim == null ? fence : victim, r);
        if (drinker != null && drinker != fence) {
            out.add(new Draft(new EvidencePlan.Option("boast", List.of(Lead.sex(t.male()), Lead.height(t.heightCoarse())), false, false),
                drinker.displayNameCap() + " heard somebody bragging over a drink about " + m.place + ": \"A " + t.sexWord() + ", "
                    + Facts.HEIGHT_COARSE[t.heightCoarse()] + ". Had their back to me.\"", "", null, drinker.getUUID(), drinker.displayNameCap(), "", null,
                "holder", 65));
        }
        if (m.coins >= 3 && fence != null) {
            out.add(new Draft(new EvidencePlan.Option("spending", List.of(Lead.named(t.id(), t.name())), true, false), fence.displayNameCap()
                + ": \"" + t.name() + " paid me in coin yesterday, a fistful of it. " + t.name() + " never has coin.\"", "", null, fence.getUUID(),
                fence.displayNameCap(), "", null, "holder", 70));
        }
        // The hour: whoever did it was neither abed nor away.
        Set<UUID> accounted = new HashSet<>();
        for (Facts s : m.suspects) if (s.accounted()) accounted.add(s.id());
        if (!accounted.isEmpty()) {
            out.add(new Draft(new EvidencePlan.Option("hour", List.of(Lead.unaccounted(accounted, "out and about at the hour")), false, false),
                "It happened " + (night ? "in the small hours" : "in broad daylight") + ": whoever did it was up and about, not abed or away.",
                "", m.where, null, "", "", null, "none", 5));
        }
        return out;
    }

    /** Who shares the motive the note gives away (the culprit among them, or the note is not laid). */
    static Set<UUID> motiveSet(ServerLevel level, Villages.Village v, Mystery m, @Nullable VillageFolkEntity victim) {
        Set<UUID> out = new HashSet<>();
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity o) || o.isBaby() || o.isShowcase()) continue;
            if (victim != null && o == victim) continue;
            boolean has = switch (m.motive) {
                case DEBT -> Bank.worthOf(o) < 0;
                case DESPERATION -> Wealth.tier(o) == Wealth.Tier.POOR || o.meals().missedInRow() >= 2 || o.purse() < 3;
                case GREED -> Values.weight(o, Values.Value.WEALTH) > 55;
                case GRUDGE, JEALOUSY -> victim != null && o.life().affinity(victim.getUUID()) <= -30;
                case THRILL -> o.persona().mood() < 50;
            };
            if (has) out.add(o.getUUID());
        }
        return out;
    }

    static String noteText(Mystery m, Random r) {
        String v = m.victimName.isEmpty() ? "them" : m.victimName;
        return switch (m.motive) {
            case DEBT -> "A crumpled IOU to " + v + ", the sum underlined twice. Unsigned.";
            case GRUDGE -> "A note in a heavy hand: \"You had this coming, " + v + ".\" Never delivered.";
            case JEALOUSY -> "An unsent letter, pages of it, all about " + v + " and how unfair it all is.";
            case DESPERATION -> "A scrap of paper: a list of debts, every line crossed out, none of them paid.";
            case GREED -> "A page torn from a ledger: somebody's sums of what " + v + " owns, and what it would fetch.";
            case THRILL -> "A note with a rough sketch of " + m.place + " and an X on it. Somebody was pleased with themselves.";
        };
    }

    /** A trade's tools, as a forced lock shows them: {the trade's word, the tool}. */
    static String[] toolOf(String trade) {
        return switch (trade) {
            case "MINE", "CAVE" -> new String[]{ "miner", "a pick's point" };
            case "SMITH", "SMELT", "GOLEMS", "REDSTONE" -> new String[]{ "smith", "a chisel" };
            case "WOOD", "FLETCHER" -> new String[]{ "woodworker", "an axe blade" };
            case "FARM", "RANCH", "BEEKEEP" -> new String[]{ "farmhand", "a hoe's edge" };
            case "FISH", "DIVER", "FERRY" -> new String[]{ "fisher", "a gutting knife" };
            default -> new String[]{ "townsfolk", "a kitchen knife" };
        };
    }

    /** [crimescene] A dropped thing's name for its bag: its words up to the first comma or stop ("A stub of miner's candle"). */
    static String droppedName(String text) {
        int i = text.length();
        for (char ch : new char[]{ ',', '.' }) { int k = text.indexOf(ch); if (k > 0 && k < i) i = k; }
        return text.substring(0, i).trim();
    }

    /** [crimescene] What a trade drops in a hurry, in words. */
    static String droppedOf(String trade) {
        return switch (trade) {
            case "miner" -> "A stub of miner's candle, trodden into the ground.";
            case "smith" -> "A scorched leather glove, the forge kind, dropped and not missed.";
            case "woodworker" -> "A whittling knife and a curl of fresh shavings, left behind.";
            case "farmhand" -> "A seed-sack's drawstring, knotted the way farmhands knot them.";
            case "fisher" -> "A coil of fishing line, the hook still on it. Careless.";
            default -> "A button, torn off. An ordinary button. Annoyingly ordinary.";
        };
    }

    /** A shopkeeper, storekeeper or tavern hand to have noticed something (not the culprit or the victim). */
    @Nullable
    static VillageFolkEntity trader(ServerLevel level, Villages.Village v, VillageFolkEntity f, @Nullable VillageFolkEntity not, Random r) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity o) || o == f || o == not || o.isBaby() || o.isShowcase() || !o.isAlive()) continue;
            AssistantEntity.StationTask t = o.stationTask();
            if (t == AssistantEntity.StationTask.SHOP || t == AssistantEntity.StationTask.STORE || t == AssistantEntity.StationTask.BREW
                || t == AssistantEntity.StationTask.COOK || t == AssistantEntity.StationTask.BANK) out.add(o);
        }
        return out.isEmpty() ? null : out.get(r.nextInt(out.size()));
    }

    /** Where the next clue lies, in words, for the clue before it to point to. */
    static String pointer(ServerLevel level, Villages.Village v, Draft next) {
        if (next.holder() != null && next.place().equals("holder")) {
            return switch (next.opt().kind()) {
                case "witness" -> "Somebody was about. " + next.holderName() + " might have seen something.";
                case "goods_fence" -> "Stolen things get sold. " + next.holderName() + " buys and sells.";
                case "boast" -> "Folk talk over a drink. " + next.holderName() + " hears a lot.";
                case "spending" -> "Somebody's spending. " + next.holderName() + " would notice.";
                default -> "Ask " + next.holderName() + ".";
            };
        }
        return switch (next.place()) {
            case "trail", "door" -> "Look at the ground round about.";
            case "along", "drops" -> "Whoever it was went that way in a hurry.";
            case "ditch" -> "Somebody may have changed out of their clothes on the way. Look in the hedges and by the water.";
            case "chest" -> "What was used or taken is somewhere. Homes get searched.";
            default -> "There's more to find at the scene.";
        };
    }

    /** Put a chosen clue in the world. */
    static void place(ServerLevel level, Mystery m, Mystery.Clue c, Draft d, VillageFolkEntity f, BlockPos to, double heading) {
        Direction face = Direction.fromYRot(heading);
        switch (d.place()) {
            case "trail", "door" -> {
                double dist = Math.sqrt(m.where.distSqr(to));
                double len = d.place().equals("door") ? Math.max(2, dist - 1) : Math.min(16, Math.max(6, dist * 0.6));
                BlockPos from = m.forced != null ? m.forced : m.where;
                int y = from.getY();
                for (double s = 1.5; s <= len; s += 2.0) {
                    double k = s / Math.max(1, dist);
                    BlockPos p = BlockPos.containing(from.getX() + (to.getX() - from.getX()) * k, y + 3,
                        from.getZ() + (to.getZ() - from.getZ()) * k);
                    BlockPos laid = traceAt(level, m, p, ClueBlock.Trace.FOOTPRINT, face, c.n);
                    if (laid != null) y = laid.getY();                  // the trail follows the ground, up a slope or down a step
                }
            }
            case "drops" -> {
                trace(level, m, m.where, ClueBlock.Trace.BLOOD, face, c.n);
                double dist = Math.sqrt(m.where.distSqr(to));
                for (double s = 3; s <= Math.min(12, dist); s += 3) {
                    double k = s / Math.max(1, dist);
                    trace(level, m, BlockPos.containing(m.where.getX() + (to.getX() - m.where.getX()) * k, m.where.getY() + 2,
                        m.where.getZ() + (to.getZ() - m.where.getZ()) * k), ClueBlock.Trace.BLOOD, face, c.n);
                }
            }
            case "ditch" -> {
                double dist = Math.sqrt(m.where.distSqr(to));
                BlockPos spot = null;
                for (double k = 0.4; k <= 0.85 && spot == null; k += 0.15) {
                    BlockPos mid = BlockPos.containing(m.where.getX() + (to.getX() - m.where.getX()) * k, m.where.getY() + 2,
                        m.where.getZ() + (to.getZ() - m.where.getZ()) * k);
                    spot = hidingPlace(level, mid);
                }
                if (spot == null) spot = BlockPos.containing(m.where.getX() + (to.getX() - m.where.getX()) * Math.min(0.6, 8.0 / Math.max(1, dist)),
                    m.where.getY() + 2, m.where.getZ() + (to.getZ() - m.where.getZ()) * Math.min(0.6, 8.0 / Math.max(1, dist)));
                trace(level, m, spot, ClueBlock.Trace.BUNDLE, face, c.n);
            }
            case "along" -> {
                double dist = Math.sqrt(m.where.distSqr(to));
                double k = Math.min(0.5, 6.0 / Math.max(1, dist));
                BlockPos mid = BlockPos.containing(m.where.getX() + (to.getX() - m.where.getX()) * k, m.where.getY() + 2,
                    m.where.getZ() + (to.getZ() - m.where.getZ()) * k);
                BlockPos by = byFence(level, mid);
                trace(level, m, by != null ? by : mid, ClueBlock.Trace.CLOTH, face, c.n);
            }
            case "scene" -> {
                if (d.trace() != null) {
                    BlockPos in = d.opt().kind().equals("lock") && m.forced != null ? Scene.inside(level, m.forced, m.where) : null;
                    if (in != null && trace(level, m, in.above(), d.trace(), face, c.n)) break;   // the lock forced is the door's
                    BlockPos near = m.where.offset(level.getRandom().nextInt(3) - 1, 1, level.getRandom().nextInt(3) - 1);
                    trace(level, m, near, d.trace(), face, c.n);
                }
            }
            case "chest" -> {
                // The thing itself goes there when the culprit gets home with it (Misdeeds.home); nothing to lay now.
            }
            default -> { }
        }
    }

    /** Open ground beside a hedge, a bush or the water near here: where clothes get stuffed out of sight. */
    @Nullable
    static BlockPos hidingPlace(ServerLevel level, BlockPos near) {
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-4, -3, -4), near.offset(4, 2, 4))) {
            BlockState s = level.getBlockState(p);
            boolean cover = s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
                || s.is(net.minecraft.world.level.block.Blocks.TALL_GRASS) || s.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
            if (!cover) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = p.relative(d);
                if (level.getBlockState(q).isAir() && ClueBlock.firm(level, q.below())) return q.immutable();
            }
        }
        return null;
    }

    /** The ground beside a fence near here, if there is one. */
    @Nullable
    static BlockPos byFence(ServerLevel level, BlockPos near) {
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-4, -3, -4), near.offset(4, 2, 4))) {
            if (!(level.getBlockState(p).getBlock() instanceof FenceBlock)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = p.relative(d);
                if (level.getBlockState(q).isAir() && ClueBlock.firm(level, q.below())) return q.immutable();
            }
        }
        return null;
    }

    /**
     * One trace on the ground at the first open spot at or under this one (none on water, none in a wall, never over
     * anything but open air or a tuft of grass, which is written down and comes back). True if it was laid.
     */
    static boolean trace(ServerLevel level, Mystery m, BlockPos at, ClueBlock.Trace kind, Direction face, int clue) {
        return traceAt(level, m, at, kind, face, clue) != null;
    }

    @Nullable
    static BlockPos traceAt(ServerLevel level, Mystery m, BlockPos at, ClueBlock.Trace kind, Direction face, int clue) {
        BlockPos.MutableBlockPos p = at.mutable();
        for (int i = 0; i < 8; i++) {
            BlockState here = level.getBlockState(p), under = level.getBlockState(p.below());
            if (here.getBlock() instanceof ClueBlock) return null;          // another trace (perhaps another case's) is here
            if (Scene.open(level, p) && ClueBlock.firm(level, p.below())) {
                Scene.set(level, m, p, DetectiveItems.CLUE.get().defaultBlockState().setValue(ClueBlock.TRACE, kind).setValue(ClueBlock.FACING, face), 3);
                m.traces.put(p.asLong(), Math.max(0, clue));
                return p.immutable();
            }
            if (!here.getFluidState().isEmpty()) return null;              // water: no trace on it, none under it
            p.move(0, -1, 0);
        }
        return null;
    }

    /** Where the clues that lie in the world are laid: those that could not be laid where they belong (water, walls). */
    static final java.util.Set<String> LAID = java.util.Set.of("trail", "door", "drops", "ditch", "along", "scene");

    /**
     * [crimescene] Every clue the plan chose can be found: one that lies in the world but found no ground where it belonged
     * (all water, all wall) is laid on the nearest open ground round the spot instead; if there is none at all, it is
     * kept in the memory of whoever was nearest (the victim, else a neighbour), to be told when asked.
     */
    static void findable(ServerLevel level, Mystery m, List<Draft> chosen, @Nullable VillageFolkEntity victim, VillageFolkEntity culprit) {
        for (int i = 0; i < m.clues.size(); i++) {
            Mystery.Clue c = m.clues.get(i);
            Draft d = i < chosen.size() ? chosen.get(i) : null;
            if (d == null || !LAID.contains(d.place()) || d.trace() == null && !d.place().equals("trail") && !d.place().equals("door")
                && !d.place().equals("drops")) continue;
            if (m.traces.containsValue(c.n)) continue;
            ClueBlock.Trace kind = d.trace() != null ? d.trace() : d.place().equals("drops") ? ClueBlock.Trace.BLOOD : ClueBlock.Trace.FOOTPRINT;
            boolean laid = false;
            for (int r = 1; r <= 6 && !laid; r++) {
                for (int dx = -r; dx <= r && !laid; dx++) {
                    for (int dz = -r; dz <= r && !laid; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        laid = trace(level, m, m.where.offset(dx, 3, dz), kind, Direction.NORTH, c.n);
                    }
                }
            }
            if (laid) continue;
            VillageFolkEntity keeper = victim != null && victim.isAlive() ? victim : null;
            if (keeper == null) {
                for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, new net.minecraft.world.phys.AABB(m.where).inflate(48),
                        o -> o.isAlive() && !o.isBaby() && !o.isShowcase() && !m.culprits.contains(o.getUUID()))) {
                    if (keeper == null || o.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(m.where))
                        < keeper.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(m.where))) keeper = o;
                }
            }
            if (keeper == null) continue;
            Mystery.Clue held = new Mystery.Clue(c.n, c.kind, keeper.displayNameCap() + " noticed it: " + c.text, c.hint, c.leads, c.strong, null,
                keeper.getUUID(), keeper.displayNameCap(), c.evidence);
            m.clues.set(i, held);
        }
    }

    /** Take a case's traces up (the scene cleaned, the rain). */
    static void clear(ServerLevel level, Mystery m, boolean footprintsOnly) {
        List<Long> gone = new ArrayList<>();
        for (Long l : m.traces.keySet()) {
            BlockPos p = BlockPos.of(l);
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof ClueBlock)) { gone.add(l); continue; }
            if (footprintsOnly && s.getValue(ClueBlock.TRACE) != ClueBlock.Trace.FOOTPRINT) continue;
            Scene.unset(level, m, p);
            gone.add(l);
        }
        for (Long l : gone) m.traces.remove(l);
        Detective.changed();
    }

    // ------------------------------------------------------------------ finding it

    /**
     * A player looks closer at a trace: a short reveal (a dry line, a sound, a glint), its words, what it suggests, where it
     * points next, and the evidence bagged with its chain of custody. The scene's own marks (a scuff, spilt things, broken
     * glass, a spot of blood that is not a clue) get a dry word of their own and point at nobody.
     */
    public static void examine(ServerLevel level, ServerPlayer p, BlockPos pos, BlockState state) {
        Mystery m = caseAt(pos);
        ClueBlock.Trace kind = state.getValue(ClueBlock.TRACE);
        if (m == null) {
            level.removeBlock(pos, false);
            p.displayClientMessage(Component.literal("Just dirt, now. Whatever it was is long cold."), true);
            return;
        }
        int n = m.traces.getOrDefault(pos.asLong(), 0);
        Mystery.Clue c = n > 0 ? m.clue(n) : null;
        Random r = new Random(level.getGameTime() ^ pos.asLong());
        if (c == null) {
            p.displayClientMessage(Component.literal(com.jrpetty.mcassistant.detective.Lines.pick(r, switch (kind) {
                case SCUFF -> com.jrpetty.mcassistant.detective.Lines.SCUFF;
                case SPILL -> com.jrpetty.mcassistant.detective.Lines.SPILL;
                case SHARDS -> com.jrpetty.mcassistant.detective.Lines.SHARDS;
                case BLOOD -> com.jrpetty.mcassistant.detective.Lines.BLOOD;
                default -> com.jrpetty.mcassistant.detective.Lines.NOTHING_MUCH;
            })).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            level.sendParticles(p, ParticleTypes.SMOKE, false, pos.getX() + 0.5, pos.getY() + 0.15, pos.getZ() + 0.5, 4, 0.2, 0.02, 0.2, 0.005);
            level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.6F, 1.0F);
            return;
        }
        boolean fresh = !c.found;
        if (fresh) found(level, m, c, p);
        // The reveal: a dry word over the hotbar, a chime and a glint where it lies.
        p.displayClientMessage(Component.literal(com.jrpetty.mcassistant.detective.Lines.pick(r, fresh ? com.jrpetty.mcassistant.detective.Lines.REVEAL
            : com.jrpetty.mcassistant.detective.Lines.SEEN)).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
        level.sendParticles(ParticleTypes.WAX_ON, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, fresh ? 12 : 4, 0.3, 0.1, 0.3, 0.02);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, fresh ? 5 : 1, 0.15, 0.25, 0.15, 0.01);
        level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.7F, 1.1F);
        if (fresh) level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.4F);
        p.sendSystemMessage(Component.literal("[Case " + m.id + ", evidence " + c.n + "] ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal(c.text).withStyle(ChatFormatting.WHITE)));
        String sug = suggests(c);
        if (!sug.isEmpty()) p.sendSystemMessage(Component.literal("  Suggests: " + sug).withStyle(ChatFormatting.YELLOW));
        if (!c.hint.isEmpty()) p.sendSystemMessage(Component.literal("  " + c.hint).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        if (fresh && !c.evidence.isEmpty()) {
            give(level, p, m, c, Justice.placeOf(level, Villages.get(m.village), pos));
            level.playSound(null, p.blockPosition(), SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 0.8F, 1.0F);
            if (kind != ClueBlock.Trace.FOOTPRINT && kind != ClueBlock.Trace.BLOOD) {
                m.traces.remove(pos.asLong());
                Scene.unset(level, m, pos);
            }
        }
    }

    /** What a clue suggests, in words: whoever did it, as its leads have it ("boot size 7; wears red"). */
    public static String suggests(Mystery.Clue c) {
        List<String> out = new ArrayList<>();
        for (Lead l : c.leads) {
            String w = l.label();
            if (w == null || w.isEmpty()) continue;
            if (l.type() == Lead.Type.HEADING) w = "went " + w.replaceFirst("^lives ", "");
            if (!out.contains(w)) out.add(w);
        }
        return out.isEmpty() ? "" : "whoever did it " + (out.size() == 1 ? "" : "- ") + String.join("; ", out) + ".";
    }

    /** A clue found by someone (a player, a guard): on the board as a note, its followers told. */
    static void found(ServerLevel level, Mystery m, Mystery.Clue c, @Nullable net.minecraft.world.entity.Entity by) {
        if (c.found) return;
        c.found = true;
        c.foundAt = level.getDayTime();
        if (by instanceof ServerPlayer p) {
            c.foundBy = p.getName().getString();
            c.foundById = p.getUUID();
            c.foundByPlayer = true;
            m.followers.add(p.getUUID());
        } else if (by instanceof VillageFolkEntity g) {
            c.foundBy = g.displayNameCap();
            c.foundById = g.getUUID();
        } else c.foundBy = "the watch";
        Detective.note(m, by, (c.holder != null ? "" : "Found: ") + c.text, !(by instanceof ServerPlayer));
        Detective.changed();
    }

    /** A sealed evidence bag of a clue, with its chain of custody, into the player's pack. */
    static void give(ServerLevel level, ServerPlayer p, Mystery m, Mystery.Clue c, String where) {
        String what = switch (c.evidence) {
            case "cast" -> "Cast of a boot print";
            case "blood" -> "Blood sample";
            case "cloth" -> "Scrap of cloth";
            case "note" -> "Note";
            case "lock" -> "Splinters of a forced lock";
            case "hair" -> "A few hairs";
            case "weapon" -> cap(m.secret.replace("the ", ""));
            case "goods" -> c.kind.equals("tool") || c.kind.equals("dropped") ? droppedName(c.text) : cap(m.goods);
            default -> "Evidence";
        };
        if (what.isBlank()) what = "Evidence";
        String when = Detective.when(level.getDayTime());
        ItemStack bag = EvidenceBagItem.sealed(DetectiveItems.EVIDENCE_BAG.get(), m.id, c.n, c.evidence, what, where, p.getName().getString(), when);
        EvidenceBagItem.suggests(bag, suggests(c));
        if (!p.getInventory().add(bag)) p.drop(bag, false);
        m.evidence.add(c.evidence + "|" + what + "|" + where + "|" + p.getName().getString() + "|" + when);
        Detective.changed();
    }

    @Nullable
    static Mystery caseAt(BlockPos pos) {
        long l = pos.asLong();
        for (Mystery m : Detective.all()) if (m.traces.containsKey(l)) return m;
        return null;
    }

    /** The magnifying glass: every trace within sixteen blocks picked out, for this player only. */
    public static void magnify(ServerLevel level, ServerPlayer p) {
        int prints = 0, other = 0;
        List<String> kinds = new ArrayList<>();
        for (Mystery m : Detective.all()) {
            if (!m.status.current()) continue;
            for (Long l : m.traces.keySet()) {
                BlockPos at = BlockPos.of(l);
                if (at.distSqr(p.blockPosition()) > 16 * 16) continue;
                BlockState s = level.getBlockState(at);
                if (!(s.getBlock() instanceof ClueBlock)) continue;
                level.sendParticles(p, ParticleTypes.END_ROD, true, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, 4, 0.15, 0.2, 0.15, 0.01);
                ClueBlock.Trace t = s.getValue(ClueBlock.TRACE);
                if (t == ClueBlock.Trace.FOOTPRINT) prints++;
                else {
                    other++;
                    String w = t.getSerializedName();
                    if (!kinds.contains(w)) kinds.add(w);
                }
            }
            if (m.lootAt != null && m.lootAt.distSqr(p.blockPosition()) <= 10 * 10 && PlayerLaw.sworn(m.village, p.getUUID())) {
                level.sendParticles(p, ParticleTypes.WAX_ON, true, m.lootAt.getX() + 0.5, m.lootAt.getY() + 1.0, m.lootAt.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.01);
            }
        }
        String said = prints + other == 0 ? "Nothing here but the usual dirt."
            : (prints > 0 ? prints + (prints == 1 ? " boot print" : " boot prints") : "") + (prints > 0 && other > 0 ? ", and " : "")
            + (other > 0 ? other + " other " + (other == 1 ? "trace" : "traces") + " (" + String.join(", ", kinds) + ")" : "") + ". Right-click one to look closer.";
        p.displayClientMessage(Component.literal(said), true);
        level.playSound(null, p.blockPosition(), SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.8F, 1.0F);
    }

    static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ for the tests

    @Nullable static volatile EvidencePlan.Profile PROFILE_FOR_TESTS;
    static volatile boolean LOG_FOR_TESTS;
    @Nullable static volatile Long SEED_FOR_TESTS;
    @Nullable static volatile java.util.Set<String> ONLY_FOR_TESTS;

    public static void profileForTests(@Nullable EvidencePlan.Profile p) { PROFILE_FOR_TESTS = p; }
}
