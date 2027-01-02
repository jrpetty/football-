package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * [mayor] A player on the town's council: the first step up, below its leader.
 *
 * <p><b>Getting a seat.</b> Three ways. Stand for the council at an election (a citizen of thirty influence or more: the
 * Campaign page or the Council chamber), and at the count each voter approves or not, by what it thinks of the player and
 * how much the player counts for in the town; a third of the voters approving wins a seat, until the next count. Or lose
 * the race for leader well, and be offered a seat by the winner (Hustings). Or be co-opted by a player who leads (the
 * Mayor's desk). In towns with no council election, the elders, the guild or the town give a seat by their own vote
 * (FormPaths).
 *
 * <p><b>The seat.</b> A councillor's say counts on everything the council decides (the Council chamber, page "council"):
 * what goes up next of the town's extras (a councillor's vote: Council.vote), the taxes at the council's weekly sitting
 * (TaxBook, through Knights.says), a law put to the vote now (the councillor tables it; the council's folk vote as they
 * would, a democracy's on the party line), and, where the town elects its leader, a motion of no confidence in the leader:
 * carried, the leader is out and the town chooses again in two days. A council that has lost faith in a player who leads
 * (approval under thirty-five three mornings running) moves it of its own accord. A councillor may resign the seat.
 */
public final class CouncilChamber implements PlayerLife.Page {

    /** A player standing for the council at the next count. */
    public record Stand(UUID player, String name, long since) {}

    // ------------------------------------------------------------------ who sits

    /** Does this player sit on the council here (elected, co-opted, or at the winner's invitation)? */
    public static boolean isCouncillor(@Nullable UUID village, UUID player) {
        if (village == null) return false;
        if (CivicPosts.holds(village, player, CivicPosts.Post.COUNCILLOR)) return true;
        String s = Ledger.note(village, "civic.seat");
        return s != null && !s.isEmpty() && s.startsWith(player.toString());
    }

    /** The players who sit, by id and name. */
    public static List<CivicPosts.Holder> playerMembers(UUID village) {
        List<CivicPosts.Holder> out = new ArrayList<>(CivicPosts.holders(village, CivicPosts.Post.COUNCILLOR));
        String s = Ledger.note(village, "civic.seat");
        if (s != null && !s.isEmpty()) {
            String[] q = s.split("~");
            try {
                UUID who = UUID.fromString(q[0]);
                boolean there = false;
                for (CivicPosts.Holder h : out) if (h.id().equals(who)) there = true;
                if (!there && q.length >= 2) out.add(new CivicPosts.Holder(CivicPosts.Post.COUNCILLOR, who, q[1], q.length > 3 ? parse(q[3]) : 0,
                    true, "at " + (q.length > 2 ? q[2] : "the winner") + "'s invitation"));
            } catch (RuntimeException ignored) { }
        }
        return out;
    }

    private static long parse(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }

    /** The council's folk: a democracy's elected members (three or more), else the elder and the four most esteemed. */
    public static List<VillageFolkEntity> folkMembers(UUID village) {
        if (Government.of(village) == Government.Form.DEMOCRACY && !Identity.neutral()) {
            List<VillageFolkEntity> m = Factions.memberFolk(village);
            if (m.size() >= 3) return m;
        }
        return Council.members(village);
    }

    // ------------------------------------------------------------------ standing for the council

    public static List<Stand> stands(UUID village) {
        List<Stand> out = new ArrayList<>();
        String s = Ledger.note(village, "council.stand");
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            String[] q = one.split("~", -1);
            if (q.length < 3) continue;
            try { out.add(new Stand(UUID.fromString(q[0]), q[1], Long.parseLong(q[2]))); } catch (RuntimeException ignored) { }
        }
        return out;
    }

    static void saveStands(UUID village, List<Stand> list) {
        StringBuilder sb = new StringBuilder();
        for (Stand s : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(s.player()).append('~').append(s.name().replace("~", "-").replace(";", ",")).append('~').append(s.since());
        }
        Ledger.note(village, "council.stand", sb.toString());
    }

    public static boolean standing(UUID village, UUID player) {
        for (Stand s : stands(village)) if (s.player().equals(player)) return true;
        return false;
    }

    /** Why this player may not stand for the council here now, or null if it may. */
    @Nullable
    public static String whyNot(ServerLevel level, UUID village, Player p) {
        UUID me = p.getUUID();
        if (!Government.holdsElections(village)) return "nobody is elected in " + Villages.name(village) + ": " + FormPaths.route(village);
        Government.Form form = Government.of(village);
        if (!Identity.neutral() && (form == Government.Form.COUNCIL || form == Government.Form.GUILD || form == Government.Form.COMMUNE)) {
            return "the council here isn't stood for at an election: " + FormPaths.route(village);
        }
        if (!Citizens.is(village, me)) return "only a citizen stands for the council. Ask any folk if you may live here.";
        if (isCouncillor(village, me)) return "you sit on the council already.";
        if (PlayerLeader.leads(village, me)) return "you lead the town; the council answers to you.";
        long day = Civics.day(level);
        if (Laws.owes(village, me) > 0 || Laws.banished(village, me, day)) return "not while you owe the town. Settle up first.";
        int infl = Influence.score(level, village, me), need = Influence.councilNeeds();
        if (infl < need) return "you count for too little here yet: influence " + infl + " of the " + need + " a councillor needs. Your influence page says how to earn it.";
        String last = Ledger.note(village, "council.withdrew." + me);
        if (last != null && !last.isEmpty() && day - parse(last) < 2) return "you withdrew on day " + last + "; stand again from day " + (parse(last) + 2) + ".";
        return null;
    }

    /** "I'd like to stand for the council." From the Campaign page, the Council chamber, or said to any folk. */
    public static String stand(ServerLevel level, UUID village, Player p) {
        String why = whyNot(level, village, p);
        if (why != null) return "!You can't stand: " + why;
        if (standing(village, p.getUUID())) return "You're standing for the council already. The count is with the election on day "
            + Elections.nextVote(village, Civics.day(level)) + ".";
        List<Stand> list = stands(village);
        long day = Civics.day(level);
        list.add(new Stand(p.getUUID(), p.getName().getString(), day));
        saveStands(village, list);
        Villages.tell(village, day, p.getName().getString() + " put their name forward for the council");
        Elections.Campaign c = Elections.campaign(village);
        long vote = c != null && !c.counted ? c.voteDay : Elections.nextVote(village, day);
        return "Your name is down for the council. At the count on day " + vote + ", each voter approves you or not; a third of them "
            + "approving wins you a seat. Canvass, give, be seen.";
    }

    public static String withdraw(ServerLevel level, UUID village, UUID player) {
        List<Stand> list = stands(village);
        if (!list.removeIf(s -> s.player().equals(player))) return "!You weren't standing for the council.";
        saveStands(village, list);
        Ledger.note(village, "council.withdrew." + player, Long.toString(Civics.day(level)));
        return "Your name is off the list for the council.";
    }

    // ------------------------------------------------------------------ the count (Elections.count)

    /** How many seats the council has: a democracy's by its size, else five. */
    static int seats(UUID village, int voters) {
        return Government.of(village) == Government.Form.DEMOCRACY ? Factions.seatsFor(voters) : 5;
    }

    /** Would this folk approve this player for the council? */
    static boolean approves(ServerLevel level, VillageFolkEntity f, UUID player, int influence, long day) {
        double s = f.persona().affinity(player) * 0.6 + influence * 0.4 + (Math.floorMod(Objects.hash(f.getUUID(), player, day), 11) - 5) - 22;
        return s >= 0;
    }

    /**
     * The election counted: the council's term is over, so the seats of the last are given up, and each player who stood
     * is approved or not by every voter. A third approving wins a seat.
     */
    static void counted(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        List<CivicPosts.Holder> sat = CivicPosts.holders(id, CivicPosts.Post.COUNCILLOR);
        for (CivicPosts.Holder h : sat) CivicPosts.revoke(level, id, CivicPosts.Post.COUNCILLOR, h.id(), "the council's term ended with the election");
        List<Stand> list = stands(id);
        if (list.isEmpty()) return;
        List<VillageFolkEntity> voters = Elections.voters(id);
        int quota = Math.max(2, (int) Math.ceil(voters.size() * 0.3));
        int room = seats(id, voters.size()) - 1;
        for (Stand s : list) {
            if (!Citizens.is(id, s.player()) || PlayerLeader.leads(id, s.player()) || room <= 0) continue;
            int infl = Influence.score(level, id, s.player());
            int yes = 0;
            for (VillageFolkEntity f : voters) if (approves(level, f, s.player(), infl, day)) yes++;
            Player p = level.getPlayerByUUID(s.player());
            if (yes >= quota) {
                room--;
                CivicPosts.grant(level, id, CivicPosts.Post.COUNCILLOR, s.player(), s.name(), true, "elected, " + yes + " of " + voters.size() + " approving");
                if (p != null) p.sendSystemMessage(Component.literal("Elected to " + Villages.name(id) + "'s council: " + yes + " of " + voters.size()
                    + " voters approved you. " + MayorLines.say(level.getRandom(), MayorLines.Kind.SEAT_WON, s.name(), "", Villages.name(id), ""))
                    .withStyle(ChatFormatting.GOLD));
            } else {
                Villages.tell(id, day, s.name() + " stood for the council and was not elected (" + yes + " of " + voters.size() + " approving)");
                if (p != null) p.sendSystemMessage(Component.literal("Not elected to the council in " + Villages.name(id) + ": " + yes + " of "
                    + voters.size() + " approved, and you needed " + quota + ". Next time.").withStyle(ChatFormatting.GRAY));
            }
        }
        saveStands(id, new ArrayList<>());
    }

    /** Co-opted by the player who leads (the Mayor's desk): one seat at most, till the next count. */
    public static String coopt(ServerLevel level, UUID village, UUID who, String name, String by) {
        for (CivicPosts.Holder h : CivicPosts.holders(village, CivicPosts.Post.COUNCILLOR)) {
            if (h.how().startsWith("co-opted")) return "!The council has a co-opted member already: " + h.name() + ". Dismiss them first.";
        }
        if (isCouncillor(village, who)) return "!" + name + " sits on the council already.";
        CivicPosts.grant(level, village, CivicPosts.Post.COUNCILLOR, who, name, true, "co-opted by " + by);
        return name + " is co-opted to the council until the next count.";
    }

    // ------------------------------------------------------------------ the council's business

    /** The player's vote on what goes up next of the town's extras: its proposal, with a councillor's weight. */
    public static String buildVote(ServerLevel level, UUID village, Player p, String what) {
        if (!isCouncillor(village, p.getUUID()) && !PlayerLeader.leads(village, p.getUUID())) return "!Only a councillor votes in the chamber.";
        String b = Council.named(what);
        if (b == null) return "!The council decides among the café, the tavern, the smithy, the shop, the brewery, the library, the graveyard and the school.";
        if (Villages.hasBuilt(village, b) && !b.equals("graveyard")) return "!The town has " + Council.article(b) + " already.";
        Council.proposeAs(village, p.getUUID(), p.getName().getString(), b);
        String chosen = Council.revote(village);
        return "Your vote is for " + Council.article(b) + ". The council voted again: " + (chosen == null ? "no choice yet." : Council.article(chosen) + " goes up next of the extras.");
    }

    /** The player's vote at the council's tax sitting: lower, keep, raise. */
    public static String taxVote(ServerLevel level, UUID village, Player p, int choice) {
        if (!isCouncillor(village, p.getUUID()) && !PlayerLeader.leads(village, p.getUUID()) && !Knights.isKnight(village, p.getUUID())) {
            return "!Only a councillor votes on the taxes.";
        }
        return Knights.vote(village, p.getUUID(), choice);
    }

    /** A law tabled by a councillor and put to the council now: its folk vote as they would, and the mover's vote is aye. */
    public static String tableLaw(ServerLevel level, Villages.Village v, Player p, LawBook.Law l, int value) {
        UUID id = v.id(), me = p.getUUID();
        boolean leads = PlayerLeader.leads(id, me);
        if (!isCouncillor(id, me) && !leads) return "!Only a councillor tables a motion.";
        Identity.Rec r = Identity.known(id);
        if (r == null) return "!The town's law-book is written on its first morning; wait for it.";
        if (value < 0 || value >= l.options.length) return "!No such choice.";
        if (LawBook.value(id, l) == value) return "!That's the law already.";
        long day = Civics.day(level);
        String last = Ledger.note(id, "council.motion." + me);
        if (last != null && !last.isEmpty() && day - parse(last) < 2) return "!You tabled a motion on day " + last + ". Give the council a day's peace.";
        Ledger.note(id, "council.motion." + me, Long.toString(day));
        int ayes = leads ? 2 : 1, nays = 0;
        StringBuilder who = new StringBuilder();
        for (VillageFolkEntity f : folkMembers(id)) {
            if (f.getUUID().equals(me)) continue;
            boolean aye = LawBook.judge(level, f, l, value).aye() ^ Factions.whipAgainst(id, f, l, value);
            if (aye) ayes++;
            else nays++;
            if (who.length() < 160) who.append(who.length() == 0 ? "" : ", ").append(f.displayNameCap()).append(aye ? " aye" : " nay");
        }
        String name = p.getName().getString(), what = l.option(value);
        int share = popular(level, id, l, value);
        if (ayes > nays) {
            LawBook.enact(level, v, r, l, value, day, "the council voted " + ayes + " to " + nays + ", on " + name + "'s motion");
            reactToLaw(level, id, name, share);
            if (leads) MayorDesk.approvalShift(level, id, (share - 50) / 10, null);
            return "Carried, " + ayes + " to " + nays + ": " + l.name + " is now " + what + ". (" + who + ")";
        }
        LawBook.refuse(v, r, l, value, day, "the council voted down " + name + "'s motion on " + l.name + ", " + nays + " to " + ayes);
        return "Lost, " + ayes + " to " + nays + ": the law on " + l.name + " stays " + l.option(LawBook.value(id, l)) + ". (" + who + ")";
    }

    /** How many in the hundred of the town's voters would have the law so. */
    static int popular(ServerLevel level, UUID village, LawBook.Law l, int value) {
        int aye = 0, all = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            all++;
            if (LawBook.judge(level, f, l, value).aye()) aye++;
        }
        return all == 0 ? 50 : 100 * aye / all;
    }

    /** A law the town likes, or does not: a word or two in the square. */
    static void reactToLaw(ServerLevel level, UUID village, String name, int share) {
        int said = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            if (said >= 2 || f.isSleeping() || level.getRandom().nextInt(3) != 0) continue;
            FolkTalk.speak(f, MayorLines.say(level.getRandom(), share >= 50 ? MayorLines.Kind.LAW_GLAD : MayorLines.Kind.LAW_SOUR, name,
                Government.title(village), Villages.name(village), ""));
            said++;
        }
    }

    /**
     * No confidence in the leader, moved by a councillor (or by the council itself: {@code p} null): the council's folk vote
     * by how the town is doing under it and how they like it. Carried, the leader is out and the town chooses again.
     */
    public static String noConfidence(ServerLevel level, Villages.Village v, @Nullable Player p) {
        UUID id = v.id();
        if (!Government.holdsElections(id)) return "!A town that does not elect its leader cannot vote it out in the council.";
        UUID leader = Villages.elder(id);
        if (leader == null) return "!There's nobody in the chair to lose the council's confidence.";
        if (p != null && leader.equals(p.getUUID())) return "!You can't move no confidence in yourself. Step down instead (the Mayor's desk).";
        if (p != null && !isCouncillor(id, p.getUUID())) return "!Only a councillor moves no confidence.";
        long day = Civics.day(level);
        String last = Ledger.note(id, "council.noconf");
        if (last != null && !last.isEmpty() && day - parse(last) < 5) return "!The council voted on its confidence on day " + last + ". Not again so soon.";
        Ledger.note(id, "council.noconf", Long.toString(day));
        boolean player = PlayerLeader.leads(id, leader);
        int mood = player ? PlayerLeader.approval(id) : Contentment.score(id);
        String name = player ? PlayerLeader.leaderName(id) : Villages.elderName(id);
        int ayes = p != null ? 1 : 0, nays = 0;
        for (VillageFolkEntity f : folkMembers(id)) {
            if (f.getUUID().equals(leader)) { nays++; continue; }
            double s = (50 - mood) * 0.8 - (player ? f.persona().affinity(leader) : f.life().affinity(leader)) * 0.4
                + Math.floorMod(Objects.hash(f.getUUID(), day, "noconf"), 7) - 3;
            if (s > 0) ayes++;
            else nays++;
        }
        String mover = p == null ? "the council" : p.getName().getString();
        Villages.tell(id, day, "the council voted on its confidence in " + name + ", on " + mover + "'s motion: " + ayes + " to " + nays
            + (ayes > nays ? " against" : " for"));
        if (ayes <= nays) return "The motion failed, " + ayes + " to " + nays + ": " + name + " keeps the council's confidence.";
        for (VillageFolkEntity f : Elections.voters(id)) {
            if (!f.isSleeping() && level.getRandom().nextInt(4) == 0) {
                FolkTalk.speak(f, MayorLines.say(level.getRandom(), MayorLines.Kind.NO_CONFIDENCE, name, Government.title(id), Villages.name(id), ""));
                break;
            }
        }
        if (player) {
            PlayerLeader.leave(level, v, day, "lost the council's confidence, " + ayes + " to " + nays);
            Influence.scandal(level, id, leader, 8);
        }
        Villages.elderGone(id, leader);
        Elections.vacancy(level, id, name, day);
        return "Carried, " + ayes + " to " + nays + ": " + name + " no longer has the council's confidence, and the town will choose again.";
    }

    /** Give up the seat. */
    public static String resign(ServerLevel level, UUID village, Player p) {
        UUID me = p.getUUID();
        boolean any = CivicPosts.revoke(level, village, CivicPosts.Post.COUNCILLOR, me, "resigned the seat");
        String s = Ledger.note(village, "civic.seat");
        if (s != null && s.startsWith(me.toString())) { Ledger.note(village, "civic.seat", ""); any = true; }
        if (!any) return "!You don't sit on the council.";
        Influence.stir(village, me);
        if (p instanceof ServerPlayer sp) Citizens.refresh(sp);
        return "You've given up your seat on the council. The chamber will manage, somehow.";
    }

    // ------------------------------------------------------------------ the page

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) {
            LifePage page = new LifePage("council", "The council chamber", "No town near: walk into one", p.registryAccess());
            page.text("A town's council sits in its hall. Walk into a town and come back here.", 4);
            return page;
        }
        UUID id = v.id(), me = p.getUUID();
        String town = Villages.name(id);
        boolean seat = isCouncillor(id, me), leads = PlayerLeader.leads(id, me);
        LifePage page = new LifePage("council", town + " council chamber", seat ? "You sit on the council" : leads ? "You lead the town" : "The public gallery",
            p.registryAccess());
        TownHall.confirmBox(page, c);
        TownHall.hint(p, page, "mayor.council", "The council decides what goes up next of the town's extras, the taxes at its weekly sitting, the laws "
            + "(where the council votes them), and whether it still trusts the leader. A councillor's vote counts on all of it.");
        page.heading("Who sits");
        List<String> names = new ArrayList<>();
        for (VillageFolkEntity f : folkMembers(id)) names.add(f.displayNameCap() + (f.isElder() ? " (" + Government.title(id) + ")" : ""));
        for (CivicPosts.Holder h : playerMembers(id)) names.add(h.name() + " (" + h.how() + ")");
        page.text(names.isEmpty() ? "Nobody yet." : String.join(", ", names) + ".", 0);
        String last = Council.lastDecision(id);
        if (last != null) page.text("Last time, " + last + ".", 4);
        if (!seat && !leads) {
            page.heading("How to get a seat");
            int infl = Influence.score(level, id, me);
            String why = whyNot(level, id, p);
            if (Government.holdsElections(id) && (Identity.neutral() || !(Government.of(id) == Government.Form.COUNCIL || Government.of(id) == Government.Form.GUILD
                    || Government.of(id) == Government.Form.COMMUNE))) {
                page.text("Stand at the next election: each voter approves you or not, and a third of them approving wins you a seat. "
                    + "Or lose a race for " + Government.title(id) + " well, and the winner may offer you one. Or be co-opted by a player who leads.", 0);
                page.bar("Your influence", Math.min(1.0, infl / (double) Influence.councilNeeds()), infl + " / " + Influence.councilNeeds());
                if (standing(id, me)) page.buttons().button("Withdraw from the council race", "cwithdraw", null);
                else page.buttons().button("Stand for the council", "cstand", null, why == null, why == null ? "" : why).primary();
            } else {
                page.text(FormPaths.route(id), 0);
                FormPaths.askButton(level, id, p, page);
            }
            page.buttons().button("Your influence", "open", LifePage.args("p", "influence")).button("Campaign", "open", LifePage.args("p", "campaign"));
            return page;
        }
        // What goes up next.
        page.heading("What goes up next");
        List<String> extras = new ArrayList<>();
        for (String k : Council.CHOICES.keySet()) if (!Villages.hasBuilt(id, k) || k.equals("graveyard")) extras.add(k);
        page.text("The council chooses which of the extras goes up first. Your vote: " + (Council.proposalOf(id, me) == null ? "not cast"
            : Council.article(Council.proposalOf(id, me))) + ".", 0);
        int n = 0;
        LifePage.Row row = null;
        for (String k : extras) {
            if (n % 4 == 0) row = page.buttons();
            if (n++ >= 8) break;
            row.button(capital(Council.article(k)), "bvote", LifePage.args("what", k));
        }
        // The taxes.
        page.heading("The taxes");
        page.text(TaxBook.summary(id), 0);
        page.buttons().button("Vote to lower them", "tax", LifePage.args("c", -1)).button("Keep them", "tax", LifePage.args("c", 0))
            .button("Vote to raise them", "tax", LifePage.args("c", 1));
        // A law.
        page.heading("Table a law");
        if (Identity.known(id) == null) page.text("The town's law-book is written on its first morning; motions after that.", 4);
        else {
            List<String> vals = new ArrayList<>(), labels = new ArrayList<>();
            for (LawBook.Law l : LawBook.Law.values()) {
                int now = LawBook.value(id, l);
                for (int i = 0; i < l.options.length; i++) {
                    if (i == now) continue;
                    vals.add(l.name() + ":" + i);
                    labels.add(capital(l.name) + ": " + l.option(i));
                }
            }
            page.choice("motion", "The motion", vals.toArray(new String[0]), labels.toArray(new String[0]), vals.isEmpty() ? "" : vals.get(0));
            page.buttons().button("Put it to the council", "law", null).primary();
        }
        // Confidence.
        UUID leader = Villages.elder(id);
        if (Government.holdsElections(id) && leader != null && !leader.equals(me)) {
            String lname = PlayerLeader.leads(id, leader) ? PlayerLeader.leaderName(id) : Villages.elderName(id);
            page.heading("Confidence");
            page.text("If the council no longer trusts " + lname + ", it can vote them out; the town then chooses again in two days.", 4);
            page.buttons().button("Move no confidence in " + lname, "noconf", null);
        }
        if (seat) page.buttons().button("Resign my seat", "resign", null);
        page.buttons().button("Your influence", "open", LifePage.args("p", "influence")).button("The Town Hall", "open", LifePage.args("p", "hall"));
        return page;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        if (action.equals("confirm")) {
            if (!c.args.contains("ask")) return "!Nothing to confirm.";
            CompoundTag a = c.args.getCompound("ask");
            c.args.remove("ask");
            CompoundTag next = a.getCompound("args").copy();
            next.putBoolean("sure", true);
            return act(p, c, a.getString("a"), next);
        }
        if (action.equals("cancel")) { c.args.remove("ask"); return "Left as it was."; }
        c.args.remove("ask");
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) return "!No town near.";
        UUID id = v.id();
        CompoundTag f = args.getCompound("f");
        switch (action) {
            case "hint" -> { Belonging.dismissHint(p.getUUID(), args.getString("id")); return ""; }
            case "open" -> { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
            case "cstand" -> { return stand(level, id, p); }
            case "cwithdraw" -> { return withdraw(level, id, p.getUUID()); }
            case "ask" -> { return FormPaths.ask(level, v, p, args.getString("post")); }
            case "bvote" -> { return buildVote(level, id, p, args.getString("what")); }
            case "tax" -> { return taxVote(level, id, p, num(args, "c")); }
            case "law" -> {
                String m = f.getString("motion");
                if (m.isEmpty()) m = args.getString("motion");
                String[] q = m.split(":");
                LawBook.Law l = q.length == 2 ? LawBook.Law.named(q[0]) : null;
                if (l == null) return "!Choose a motion first.";
                int value;
                try { value = Integer.parseInt(q[1]); } catch (NumberFormatException e) { return "!Choose a motion first."; }
                return tableLaw(level, v, p, l, value);
            }
            case "noconf" -> {
                if (!args.getBoolean("sure")) return TownHall.ask(c, "noconf", new CompoundTag(), "Move no confidence in the town's leader? If it carries, "
                    + "they are out and the town chooses again. It can't be taken back.", "Yes, move it");
                return noConfidence(level, v, p);
            }
            case "resign" -> {
                if (!args.getBoolean("sure")) return TownHall.ask(c, "resign", new CompoundTag(), "Give up your seat on the council?", "Yes, resign");
                return resign(level, id, p);
            }
            default -> { return null; }
        }
    }

    // ------------------------------------------------------------------ the morning (MayorDesk.morning)

    /** A council that has lost faith in a player who leads moves no confidence itself (approval under 35, three mornings). */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        UUID leader = PlayerLeader.leaderId(id);
        if (leader == null || !Government.holdsElections(id)) return;
        String due = Ledger.note(id, "civic.recall");
        if (due != null && !due.isEmpty()) return;                          // the town's own recall comes first
        int low = (int) parse(Ledger.note(id, "council.lowdays") == null ? "0" : Ledger.note(id, "council.lowdays"));
        low = PlayerLeader.approval(id) < 35 ? low + 1 : 0;
        Ledger.note(id, "council.lowdays", Integer.toString(low));
        if (low >= 3 && folkMembers(id).size() >= 3) {
            Ledger.note(id, "council.lowdays", "0");
            String said = noConfidence(level, v, null);
            Player p = level.getPlayerByUUID(leader);
            if (p != null) p.sendSystemMessage(Component.literal("The council of " + Villages.name(id) + " moved no confidence in you: " + said)
                .withStyle(ChatFormatting.RED));
        }
    }

    /** The icon for a councillor on other pages. */
    static ItemStack icon() {
        return new ItemStack(Items.LECTERN);
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /** A number from a button's arguments, sent as a number or as words. */
    static int num(CompoundTag args, String k) {
        if (args.contains(k, net.minecraft.nbt.Tag.TAG_STRING)) {
            try { return Integer.parseInt(args.getString(k).trim()); } catch (NumberFormatException e) { return 0; }
        }
        return args.getInt(k);
    }
}
