package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * [mayor] The way to the top for a player in each form of government, the same influence driving every one of them.
 * <ul>
 * <li><b>A democracy, an elected leader:</b> stand for the council at an election (a seat at thirty-five influence), then for
 *     mayor (sixty, and the town's trust: [mayortrust] MayorPath). A council seat is one way of having served the town first.</li>
 * <li><b>A council of elders:</b> ask the elders for a seat among them (thirty-five influence, an honoured guest): the eldest
 *     five vote on it. Then stand for speaker when they choose one; only an elder may.</li>
 * <li><b>A guild republic:</b> ask the masters for a seat on the guild (thirty-five influence, and a business of your own, a
 *     master's title in a trade or a hundred coins about you): the masters vote. Then stand for guildmaster.</li>
 * <li><b>A commune:</b> ask the town to make you its quarter's delegate (thirty-five influence): a show of hands. Delegates
 *     stand for steward.</li>
 * <li><b>A lordship:</b> offer the lord your service as its reeve (forty-five influence): the lord takes you on if it likes
 *     you. A lord with no heir and no partner names its reeve to the seat (sixty-five influence), and the reeve founds a house of
 *     its own. Marrying into the house, or the town voting the lord out, still open it too.</li>
 * <li><b>The chaplain's rule:</b> become the chapel's warden (thirty-five influence; the chaplain must think well of you). At a
 *     chaplain's death the chapel names a warden of sixty-five influence before any other.</li>
 * <li><b>A planned state:</b> work for the state (ten of work in your influence), and the chair puts you on the committee.
 *     At the next congress a committee member of sixty-five influence is made chair.</li>
 * <li><b>Military rule:</b> drill with the militia and earn your deeds (six), and the general gives you a commission. The
 *     senior officer of sixty-five influence takes command when the general goes.</li>
 * </ul>
 * Whoever stands for the top seat, or is next in line for it, needs the town's trust besides (MayorPath: a citizen long
 * enough, honoured, a clean record, service, a nomination paper of folk who trust it); the first steps do not.
 * Every ask is a button on the Council chamber and the influence page (a body's vote, or one ruler's yes), once in three days.
 */
public final class FormPaths {

    private FormPaths() {}

    /** The post that is this form's first step up, or null where the council is stood for at an election. */
    @Nullable
    public static CivicPosts.Post step(UUID village) {
        if (Identity.neutral()) return null;
        return switch (Government.of(village)) {
            case COUNCIL -> CivicPosts.Post.ELDER;
            case GUILD -> CivicPosts.Post.GUILD;
            case COMMUNE -> CivicPosts.Post.DELEGATE;
            case LORD -> CivicPosts.Post.REEVE;
            case CHAPLAIN -> CivicPosts.Post.WARDEN;
            case PLANNED -> CivicPosts.Post.COMMITTEE;
            case JUNTA -> CivicPosts.Post.OFFICER;
            default -> null;
        };
    }

    /** How a player could come to lead here, in a line. */
    public static String route(UUID village) {
        String title = Government.title(village);
        int council = Influence.councilNeeds(), leader = Influence.leaderNeeds(), succeed = MayorPath.succeedNeeds(), reeve = InfluenceMath.REEVE;
        String trust = " and the town's trust (a citizen " + MayorConfig.citizenDays() + " days, " + MayorConfig.leaderStanding().words
            + ", a clean record, " + (MayorConfig.serviceFirst() ? "some service, " : "") + "and townsfolk to back you)";
        if (Identity.neutral()) return "Become a citizen, earn " + council + " influence and stand for the council or serve the town; then, with "
            + leader + " influence" + trust + ", stand for " + title + ".";
        return switch (Government.of(village)) {
            case DEMOCRACY, REEVE -> "Become a citizen, earn " + council + " influence and stand for the council at an election, or serve the town "
                + "another way; then, with " + leader + " influence" + trust + ", stand for " + title + ".";
            case COUNCIL -> "Earn " + council + " influence and the town's honour, and ask the elders for a seat among them; only an elder may stand "
                + "for speaker, with " + leader + " influence" + trust + ".";
            case GUILD -> "Earn " + council + " influence and a business, a master's title or a purse of a hundred coins, and ask the masters for a seat "
                + "on the guild; then stand for guildmaster, with " + leader + " influence" + trust + ".";
            case COMMUNE -> "Earn " + council + " influence and ask the town to make you its quarter's delegate; delegates stand for steward, with "
                + leader + " influence" + trust + ".";
            case LORD -> "Earn " + reeve + " influence and offer the lord your service as its reeve. A lord with no heir names its reeve to the seat ("
                + succeed + " influence" + trust + "). Marrying into the house, or the town voting its lord out, open it too.";
            case CHAPLAIN -> "Earn " + council + " influence and become the chapel's warden; at the chaplain's death the chapel names a warden of "
                + succeed + " influence" + trust + ".";
            case PLANNED -> "Work for the state, earn " + council + " influence and a seat on the committee; at the next congress a member of "
                + succeed + " influence" + trust + " is made chair.";
            case JUNTA -> "Drill with the militia, earn your deeds and " + council + " influence, and take a commission; the senior officer of "
                + succeed + " influence" + trust + " takes command when the general goes.";
        };
    }

    /** The steps of the route, each with whether it is done, for the influence page. */
    public static List<String[]> steps(ServerLevel level, UUID village, UUID player) {
        List<String[]> out = new ArrayList<>();
        Influence.View iv = Influence.of(level, village, player);
        int infl = iv.total();
        boolean citizen = Citizens.is(village, player);
        out.add(new String[]{ "A citizen of " + Villages.name(village), citizen ? "1" : "0" });
        CivicPosts.Post step = step(village);
        String title = Government.title(village);
        if (step == null) {
            out.add(new String[]{ "Influence " + Influence.councilNeeds() + ": stand for the council", infl >= Influence.councilNeeds() ? "1" : "0" });
            out.add(new String[]{ "Served the town (a council seat, a post, the jury roll, the militia...)", MayorPath.service(village, player) != null ? "1" : "0" });
            out.add(trusted(level, village, player, "stand for " + title, false));
        } else {
            int need = needFor(step);
            out.add(new String[]{ "Influence " + need + ": ask to be " + step.words, infl >= need ? "1" : "0" });
            out.add(new String[]{ "Hold the " + step.words, CivicPosts.holds(village, player, step) ? "1" : "0" });
            boolean elected = Government.holdsElections(village);
            out.add(elected ? trusted(level, village, player, "stand for " + title, false)
                : trusted(level, village, player, "next in line when the seat falls empty", true));
        }
        out.add(new String[]{ capital(title) + " of " + Villages.name(village), PlayerLeader.leads(village, player) ? "1" : "0" });
        return out;
    }

    /** [mayortrust] The town's trust, as one step: how many of its requirements are met (MayorPath, the one rule). */
    static String[] trusted(ServerLevel level, UUID village, UUID player, String what, boolean successor) {
        List<MayorPath.Check> checks = MayorPath.checks(level, village, player, successor);
        int met = 0;
        for (MayorPath.Check c : checks) if (c.met()) met++;
        return new String[]{ "The town's trust, to " + what + " (" + met + " of " + checks.size() + ": the campaign page has the list)", met == checks.size() ? "1" : "0" };
    }

    /** The influence a form's first step wants: the reeve's a little more than the rest. */
    static int needFor(CivicPosts.Post step) {
        return step == CivicPosts.Post.REEVE ? InfluenceMath.REEVE : Influence.councilNeeds();
    }

    /** The ask for this form's first step, as a button on a page (or a line saying why not). */
    static void askButton(ServerLevel level, UUID village, Player p, LifePage page) {
        CivicPosts.Post step = step(village);
        if (step == null) return;
        if (CivicPosts.holds(village, p.getUUID(), step)) {
            page.text("You are " + Villages.name(village) + "'s " + step.words + ".", 1);
            return;
        }
        String why = whyNot(level, village, p, step);
        page.buttons().button(askLabel(step), "ask", LifePage.args("post", step.name()), why == null, why == null ? "" : why).primary();
    }

    static String askLabel(CivicPosts.Post step) {
        return switch (step) {
            case ELDER -> "Ask the elders for a seat";
            case GUILD -> "Ask the masters for a guild seat";
            case DELEGATE -> "Ask to be the quarter's delegate";
            case REEVE -> "Offer the lord your service";
            case WARDEN -> "Offer to be the chapel's warden";
            case COMMITTEE -> "Ask for a committee seat";
            case OFFICER -> "Ask for a commission";
            default -> "Ask for the post";
        };
    }

    /** Why this player may not ask for the post now, or null. */
    @Nullable
    static String whyNot(ServerLevel level, UUID village, Player p, CivicPosts.Post step) {
        UUID me = p.getUUID();
        if (!Citizens.is(village, me)) return "only a citizen is given a post. Ask any folk if you may live here.";
        long day = Civics.day(level);
        if (Laws.owes(village, me) > 0 || Laws.banished(village, me, day)) return "not while you owe the town.";
        Influence.View iv = Influence.of(level, village, me);
        int need = needFor(step);
        if (iv.total() < need) return "influence " + iv.total() + " of the " + need + " it wants.";
        switch (step) {
            case ELDER -> {
                if (!Standing.of(village, me, level.getGameTime()).title().atLeast(Standing.Title.HONOURED)) return "the elders seat only an honoured guest of the town.";
            }
            case GUILD -> {
                boolean firm = false;
                for (Business b : Businesses.all(village)) if (b.ownedBy(me)) firm = true;
                String trade = PlayerTrades.title(me);
                boolean master = trade != null && trade.startsWith("Master");
                if (!firm && !master && Market.coinsHeld(p) < 100) return "the guild seats an owner, a master of a trade, or a purse of a hundred coins.";
            }
            case COMMITTEE -> {
                if (iv.of(Influence.Source.WORK) < 10) return "the committee seats those who work for the state: ten of work in your influence (" + iv.of(Influence.Source.WORK) + ").";
            }
            case OFFICER -> {
                if (!Belonging.inMilitia(village, me)) return "commissions go to those who drill with the militia (the Town Hall's Duties tab).";
                if (iv.of(Influence.Source.DEEDS) < 6) return "the general commissions those who've proved themselves: six of deeds (" + iv.of(Influence.Source.DEEDS) + ").";
            }
            default -> { }
        }
        String last = Ledger.note(village, "form.asked." + me);
        try {
            if (last != null && !last.isEmpty() && day - Long.parseLong(last) < 3) return "you asked on day " + last + "; ask again from day " + (Long.parseLong(last) + 3) + ".";
        } catch (NumberFormatException ignored) { }
        return null;
    }

    /** The ask: the elders, the masters or the town vote on it, or the one who rules says yes or no. */
    public static String ask(ServerLevel level, Villages.Village v, Player p, String postName) {
        UUID id = v.id(), me = p.getUUID();
        CivicPosts.Post step = step(id);
        if (step == null || !step.name().equalsIgnoreCase(postName)) return "!There's no such post to ask for here: " + route(id);
        if (CivicPosts.holds(id, me, step)) return "!You are " + Villages.name(id) + "'s " + step.words + " already.";
        String why = whyNot(level, id, p, step);
        if (why != null) return "!Not yet: " + why;
        long day = Civics.day(level);
        Ledger.note(id, "form.asked." + me, Long.toString(day));
        int infl = Influence.score(level, id, me);
        String name = p.getName().getString();
        List<VillageFolkEntity> body = new ArrayList<>();
        VillageFolkEntity ruler = Identity.leader(id);
        switch (step) {
            case ELDER, GUILD, DELEGATE -> body.addAll(Elections.voters(id));
            default -> { if (ruler != null) body.add(ruler); }
        }
        if (body.isEmpty()) return "!There's nobody to ask just now: the seat is empty. Wait for the town to fill it.";
        int yes = 0, no = 0;
        VillageFolkEntity voice = body.get(0);
        for (VillageFolkEntity f : body) {
            int aff = f.persona().affinity(me);
            int noise = Math.floorMod(Objects.hash(f.getUUID(), me, day, step), 9) - 4;
            boolean aye = switch (step) {
                case ELDER -> aff >= 20 || aff >= 0 && infl >= 50;
                case GUILD -> aff + noise >= 10;
                case DELEGATE -> aff + noise >= 15;
                case REEVE -> aff >= 25;
                case WARDEN -> aff >= 20;
                default -> aff >= 15;
            };
            if (aye) yes++;
            else no++;
        }
        boolean carried = yes > no;
        String said = MayorLines.say(level.getRandom(), carried ? MayorLines.Kind.SEAT_ASKED_YES : MayorLines.Kind.SEAT_ASKED_NO, name,
            Government.title(id), Villages.name(id), "");
        FolkTalk.speak(voice, said);
        String count = body.size() > 1 ? " (" + yes + " to " + no + ")" : "";
        if (!carried) {
            Villages.tell(id, day, name + " asked to be " + Villages.name(id) + "'s " + step.words + " and was refused" + count);
            return "!" + voice.displayNameCap() + ": \"" + said + "\"" + count;
        }
        String how = switch (step) {
            case ELDER -> "seated by the elders' vote" + count;
            case GUILD -> "seated by the masters' vote" + count;
            case DELEGATE -> "chosen by a show of hands" + count;
            case REEVE -> "taken into service by " + capital(Government.title(id)) + " " + voice.displayNameCap();
            case WARDEN -> "named by the chaplain";
            case COMMITTEE -> "appointed by the chair";
            case OFFICER -> "commissioned by the general";
            default -> "appointed";
        };
        CivicPosts.grant(level, id, step, me, name, true, how);
        return voice.displayNameCap() + ": \"" + said + "\" You are " + Villages.name(id) + "'s new " + step.title.toLowerCase(java.util.Locale.ROOT) + "." + count;
    }

    /** May this player stand for the leader of a council, a guild or a commune? Null if it may, else why not (Government.standBarred). */
    @Nullable
    static String standNeeds(UUID village, UUID player) {
        CivicPosts.Post step = step(village);
        if (step == null || !Government.holdsElections(village)) return null;
        if (CivicPosts.holds(village, player, step)) return null;
        String name = Villages.name(village);
        return switch (step) {
            case ELDER -> "Only an elder stands for speaker in " + name + ". Ask the elders for a seat first (the Council chamber).";
            case GUILD -> "Only a master of the guild stands for guildmaster in " + name + ". Ask the masters for a seat first (the Council chamber).";
            case DELEGATE -> "Only a delegate stands for steward in " + name + ". Ask the town to make you its quarter's delegate first (the Council chamber).";
            default -> null;
        };
    }

    // ------------------------------------------------------------------ the seat empty, where nobody votes

    /**
     * Who of the players takes an empty seat in a town that does not vote (Government): the lord's reeve (a lord with no
     * heir), the chapel's warden, a member of the committee, the senior officer; the influence of succession and the town's
     * trust ([mayortrust] MayorPath.successorBarred), the most influential of them first.
     */
    @Nullable
    static CivicPosts.Holder successor(ServerLevel level, UUID village, Government.Form form) {
        CivicPosts.Post post = switch (form) {
            case LORD -> CivicPosts.Post.REEVE;
            case CHAPLAIN -> CivicPosts.Post.WARDEN;
            case PLANNED -> CivicPosts.Post.COMMITTEE;
            case JUNTA -> CivicPosts.Post.OFFICER;
            default -> null;
        };
        if (post == null) return null;
        CivicPosts.Holder best = null;
        int top = MayorPath.succeedNeeds() - 1;
        for (CivicPosts.Holder h : CivicPosts.holders(village, post)) {
            if (!h.player() || MayorPath.successorBarred(level, village, h.id()) != null) continue;
            int infl = Influence.score(level, village, h.id());
            if (infl > top) { top = infl; best = h; }
        }
        return best;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
