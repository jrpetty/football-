package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayor] The Mayor's desk (page "desk"): a player who leads a town governs it here, from the Town Hall's Office tab, the
 * talk menu, or the Seal of Office it is handed when it is sworn in. Every power is the leader's own (PlayerLeader), with
 * the town answering each one: approval moves, and the folk say what they think, dryly.
 *
 * <ul>
 * <li><b>The office:</b> approval, the promises and how they stand, the steward, the term (and the limit, if the world sets
 *     one), the oath if not yet taken, and stepping down.</li>
 * <li><b>The town:</b> the plan, the next building, the tithe and the wages. A tithe raised or wages cut costs approval; the
 *     reverse wins a little.</li>
 * <li><b>The laws:</b> in a democracy a law goes to the council, the leader's vote counting twice (CouncilChamber); elsewhere
 *     the leader decrees it. A law the town does not want costs approval.</li>
 * <li><b>The people:</b> the steward, the chief constable, the treasurer (a folk or a player), and one co-opted councillor.
 *     A choice the town thinks well of wins approval; one it does not, the opposite.</li>
 * <li><b>The purse:</b> the treasury and the wage bill; a festival out of the treasury (it keeps a festival promise), a
 *     holiday tomorrow (welcome unless the larder is low), a bonus for the watch, coin for the public works.</li>
 * <li><b>Abroad:</b> an envoy's answer, and a question put to the whole town.</li>
 * </ul>
 * Away three days and more, the steward runs things and approval slips the faster; a mayor arrested is a scandal, and one
 * convicted is out of office (MayorDesk.convicted).
 */
public final class MayorDesk implements PlayerLife.Page {

    // ------------------------------------------------------------------ the term

    /** Terms in a row this player has led this town. */
    public static int terms(UUID village, UUID player) {
        String s = Ledger.note(village, "civic.terms." + player);
        try { return s == null || s.isEmpty() ? 0 : Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    /** Has the player who leads served the most terms in a row the world allows? */
    public static boolean termLimited(UUID village, UUID player) {
        int limit = MayorConfig.termLimit();
        return limit > 0 && PlayerLeader.leads(village, player) && terms(village, player) >= limit;
    }

    /** Into office (PlayerLeader.take): the term counted, the seal and the oath. */
    static void tookOffice(ServerLevel level, Villages.Village v, UUID player, String name, boolean again, long day) {
        UUID id = v.id();
        Ledger.note(id, "civic.terms." + player, Integer.toString(again ? terms(id, player) + 1 : 1));
        if (Ledger.note(id, "civic.record." + player) == null || Ledger.note(id, "civic.record." + player).isEmpty()) {
            Ledger.note(id, "civic.record." + player, "0|0");
        }
        if (again) return;
        Ledger.note(id, "civic.sworn", "");
        Influence.stir(id, player);
        Player p = level.getPlayerByUUID(player);
        if (p instanceof ServerPlayer sp && Hustings.atTheBoard(id, sp)) CivicCues.after(level, 80, () -> swearIn(level, v, sp));
        else if (p != null) p.sendSystemMessage(Component.literal("Come to the board (or the hall) in " + Villages.name(id)
            + " to be sworn in: the Mayor's desk has the button.").withStyle(ChatFormatting.GOLD));
    }

    /** Out of office: the count of terms starts again. */
    static void leftOffice(UUID village, @Nullable UUID player) {
        if (player != null) Ledger.note(village, "civic.terms." + player, "");
        Ledger.note(village, "civic.sworn", "");
        Ledger.note(village, "civic.awaydays", "");
    }

    public static boolean sworn(UUID village, UUID player) {
        String s = Ledger.note(village, "civic.sworn");
        return s != null && s.startsWith(player.toString());
    }

    // ------------------------------------------------------------------ the oath

    /**
     * Sworn in at the board or the hall: the steward (or the eldest folk there) calls the player up and asks the oath, the
     * player answers, the bell and a salute, the Seal of Office handed over and a cheer or two. The beats are a couple of
     * seconds apart (CivicCues). What is said.
     */
    public static String swearIn(ServerLevel level, Villages.Village v, ServerPlayer p) {
        UUID id = v.id(), me = p.getUUID();
        if (!PlayerLeader.leads(id, me)) return "!Only the one the town chose is sworn in.";
        if (sworn(id, me)) return "!You've taken the oath already. Once is binding enough.";
        if (!Hustings.atTheBoard(id, p)) return "!The oath is taken at the board or in the hall. Walk there (the Town Hall's Show me points the way).";
        Ledger.note(id, "civic.sworn", me + "|" + Civics.day(level));
        String name = p.getName().getString(), title = Government.title(id), town = Villages.name(id);
        BlockPos at = p.blockPosition();
        VillageFolkEntity officiant = PlayerLeader.steward(id);
        if (officiant == null || officiant.distanceToSqr(p) > 32 * 32) {
            int oldest = -1;
            for (VillageFolkEntity f : Elections.voters(id)) {
                if (f.distanceToSqr(p) < 24 * 24 && f.ageYears() > oldest) { oldest = f.ageYears(); officiant = f; }
            }
        }
        final VillageFolkEntity o = officiant;
        if (o != null) {
            o.getNavigation().stop();
            o.getLookControl().setLookAt(p, 30.0F, 30.0F);
        }
        Villages.tell(id, Civics.day(level), name + " was sworn in as " + title + " at the board");
        CivicCues.after(level, 1, () -> {
            if (o != null) CivicCues.folkSays(o, MayorLines.say(level.getRandom(), MayorLines.Kind.OATH_CALL, name, title, town, ""));
            level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.5F, 1.0F);
        });
        CivicCues.after(level, 50, () -> {
            if (o != null) CivicCues.folkSays(o, MayorLines.say(level.getRandom(), MayorLines.Kind.OATH_ASK, name, title, town, ""));
        });
        CivicCues.after(level, 110, () -> CivicCues.playerSays(level, at, name, FolkTalk.pick(level.getRandom(), "I do.", "I do. So help me.",
            "I do, and I'll try.", "I do. Most days.", "I do, and I mean it.", "I do. Let's get on with it.")));
        CivicCues.after(level, 150, () -> {
            if (o != null) CivicCues.folkSays(o, MayorLines.say(level.getRandom(), MayorLines.Kind.OATH_DONE, name, title, town, ""));
            level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2.0F, 1.0F);
            level.playSound(null, at, SoundEvents.BELL_RESONATE, SoundSource.NEUTRAL, 1.5F, 1.0F);
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1.8, p.getZ(), 30, 0.4, 0.6, 0.4, 0.25);
            FireworkShows.salute(level, v, at, 3);
            giveSeal(p, id);
            Advancements.grant(p, "village/sworn_in");
            Citizens.refresh(p);
            approvalShift(level, id, 3, null);
        });
        CivicCues.after(level, 190, () -> {
            int said = 0;
            for (VillageFolkEntity f : Elections.voters(id)) {
                if (f == o || f.isSleeping() || f.distanceToSqr(p) > 20 * 20 || said >= 3) continue;
                f.getLookControl().setLookAt(p, 30.0F, 30.0F);
                FolkTalk.speak(f, MayorLines.say(level.getRandom(), MayorLines.Kind.OATH_CHEER, name, title, town, ""));
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getY() + 2.1, f.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
                said++;
            }
        });
        return "The oath, at the board. The town's eyes are on you.";
    }

    /** [organic] The seal struck by the smith of its recipe's makings out of the stores (gold, honeycomb for the wax, red dye,
     *  string for the ribbon), all or none. */
    private static boolean sealOfMakings(net.minecraft.server.level.ServerLevel level, Villages.Village v) {
        net.minecraft.world.item.Item[] makings = { Items.GOLD_INGOT, Items.HONEYCOMB, Items.RED_DYE, Items.STRING };
        for (net.minecraft.world.item.Item it : makings) if (Market.stock(level, v.id(), s -> s.is(it)) < 1) return false;
        for (net.minecraft.world.item.Item it : makings) if (!TownWork.take(level, v, s -> s.is(it), 1)) return false;
        Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(com.jrpetty.mcassistant.item.MayorItems.SEAL_OF_OFFICE.get()));
        return true;
    }

    /** The Seal of Office into the player's pack, marked with the town (it opens this desk). [organic] One the town's smith has
     *  made (of the stores' gold, wax and ribbon: TownWork.makeOrTake), never one out of nothing: with none to be had, the
     *  player is told so (the desk opens from the talk menu all the same) and asks for it again at the desk. */
    static void giveSeal(ServerPlayer p, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null || !(p.level() instanceof net.minecraft.server.level.ServerLevel sl)
                || !TownWork.makeOrTake(sl, v, com.jrpetty.mcassistant.item.MayorItems.SEAL_OF_OFFICE.get()) && !sealOfMakings(sl, v)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("The seal isn't made yet: the stores are short of its gold, wax or ribbon.")
                .withStyle(net.minecraft.ChatFormatting.GRAY), false);
            return;
        }
        ItemStack seal = new ItemStack(com.jrpetty.mcassistant.item.MayorItems.SEAL_OF_OFFICE.get());
        CompoundTag t = new CompoundTag();
        t.putString("mca_seal_town", village.toString());
        t.putString("mca_seal_townName", Villages.name(village));
        t.putString("mca_seal_title", Government.title(village));
        seal.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        if (!p.getInventory().add(seal)) p.drop(seal, false);
    }

    // ------------------------------------------------------------------ approval, and the town's word on it

    /** Approval moved by so much; a folk or two says so, if there is a line to say. */
    static void approvalShift(ServerLevel level, UUID village, int delta, @Nullable MayorLines.Kind line) {
        if (PlayerLeader.leaderId(village) == null) return;
        if (delta != 0) PlayerLeader.approval(village, PlayerLeader.approval(village) + delta);
        if (line != null) murmur(level, village, line, "", 2);
    }

    /** A few folk, awake and about, say a line of this kind (each a different way). */
    static void murmur(ServerLevel level, UUID village, MayorLines.Kind line, String what, int most) {
        String name = PlayerLeader.leaderName(village), title = Government.title(village), town = Villages.name(village);
        int said = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            if (said >= most || f.isSleeping()) continue;
            if (level.getRandom().nextInt(2) != 0) continue;
            FolkTalk.speak(f, MayorLines.say(level.getRandom(), line, name, title, town, what));
            said++;
        }
    }

    // ------------------------------------------------------------------ the powers, as the desk's buttons call them

    @Nullable
    static Villages.Village ruled(ServerPlayer p) {
        UUID id = PlayerLeader.townLedBy(p.getUUID());
        return id == null ? null : Villages.get(id);
    }

    public static String tithe(ServerLevel level, ServerPlayer p, int to) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        int was = PlayerLeader.titheRate(v.id());
        String said = PlayerLeader.tithe(level, p, to);
        int now = PlayerLeader.titheRate(v.id());
        if (now > was) approvalShift(level, v.id(), -Math.max(1, (now - was) / 2 + (now > Pledges.TITHE_USUAL ? 1 : 0)), MayorLines.Kind.TITHE_UP);
        else if (now < was) approvalShift(level, v.id(), Math.max(1, (was - now) / 3), MayorLines.Kind.TITHE_DOWN);
        return said;
    }

    public static String wages(ServerLevel level, ServerPlayer p, int to) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        int was = PlayerLeader.wageRate(v.id());
        String said = PlayerLeader.wages(level, p, to);
        int now = PlayerLeader.wageRate(v.id());
        if (now > was) approvalShift(level, v.id(), Math.max(1, (now - was) / 5), MayorLines.Kind.WAGES_UP);
        else if (now < was) approvalShift(level, v.id(), -Math.max(1, (was - now) / 3), MayorLines.Kind.WAGES_DOWN);
        return said;
    }

    /** A law: to the council in a democracy (the leader's vote counting twice), decreed elsewhere; the town's liking for it felt. */
    public static String law(ServerLevel level, ServerPlayer p, LawBook.Law l, int value) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        if (Identity.known(id) == null) return "!The town's law-book is written on its first morning; the laws can be changed after that.";
        if (!Identity.neutral() && Government.of(id) == Government.Form.DEMOCRACY && Factions.memberFolk(id).size() >= 3) {
            return CouncilChamber.tableLaw(level, v, p, l, value);
        }
        int share = CouncilChamber.popular(level, id, l, value);
        String said = LawBook.set(level, v, l, value, capital(Government.title(id)) + " " + p.getName().getString() + " decreed it");
        approvalShift(level, id, (share - 50) / 8, share >= 50 ? MayorLines.Kind.LAW_GLAD : MayorLines.Kind.LAW_SOUR);
        return said + " " + share + " in the hundred of the town would have it so.";
    }

    /** What the town makes of one: the folk's average liking (a player's, the town's standing score). */
    static int esteem(ServerLevel level, UUID village, UUID who) {
        VillageFolkEntity f = Elections.loaded(village, who);
        if (f == null) return Standing.of(village, who, level.getGameTime()).score();
        int sum = 0, n = 0;
        for (VillageFolkEntity o : Elections.voters(village)) {
            if (o == f) continue;
            sum += o.life().affinity(who);
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    /** The posts the leader gives here, in the order the desk shows them. */
    static final String[] APPOINTS = { "STEWARD", "CONSTABLE", "TREASURER", "COUNCILLOR" };

    /** Who may be put in a post: folk of the right sort, and citizen players of twenty influence (in town). */
    static List<String[]> candidates(ServerLevel level, UUID village, String post) {
        List<String[]> out = new ArrayList<>();
        if (!post.equals("COUNCILLOR")) {
            List<VillageFolkEntity> pool = post.equals("STEWARD") ? Council.members(village) : Elections.voters(village);
            UUID leader = PlayerLeader.leaderId(village);
            for (VillageFolkEntity f : pool) {
                if (f.getUUID().equals(leader) || f.isBaby()) continue;
                AssistantEntity.StationTask t = f.stationTask();
                boolean fits = switch (post) {
                    case "CONSTABLE" -> t == AssistantEntity.StationTask.GUARD;
                    case "TREASURER" -> t == AssistantEntity.StationTask.SHOP || t == AssistantEntity.StationTask.STORE || Values.top(f) == Values.Value.WEALTH;
                    default -> true;
                };
                if (fits && out.size() < 5) out.add(new String[]{ f.getUUID().toString(), f.displayNameCap(), "0" });
            }
        }
        if (post.equals("STEWARD")) return out;
        int first = 0;                                                      // [belong94] the players first: only the first few are shown, and those were all folk
        for (ServerPlayer o : level.getServer().getPlayerList().getPlayers()) {
            if (PlayerLeader.leads(village, o.getUUID()) || !Citizens.is(village, o.getUUID())) continue;
            if (Influence.score(level, village, o.getUUID()) < InfluenceMath.APPOINT) continue;
            out.add(first++, new String[]{ o.getUUID().toString(), Belonging.called(o), "1" });
        }
        return out;
    }

    /** Somebody into a post (the steward, the chief constable, the treasurer, a co-opted councillor); the town's view felt. */
    public static String appoint(ServerLevel level, ServerPlayer p, String post, UUID who) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        String name = null;
        boolean player = false;
        for (String[] c : candidates(level, id, post)) {
            if (c[0].equals(who.toString())) { name = c[1]; player = "1".equals(c[2]); }
        }
        if (name == null) return "!They can't be given that post: " + (post.equals("COUNCILLOR") ? "a citizen player of twenty influence, in town." : "not one of the folk for it.");
        String by = capital(Government.title(id)) + " " + p.getName().getString();
        String said;
        switch (post) {
            case "STEWARD" -> {
                Ledger.note(id, "civic.steward", who + "|" + name);
                Villages.tell(id, Civics.day(level), by + " made " + name + " steward");
                said = name + " is your steward: they speak for you at the gatherings, and run the town when you leave it to them.";
            }
            case "COUNCILLOR" -> said = CouncilChamber.coopt(level, id, who, name, by);
            default -> {
                CivicPosts.Post pp = CivicPosts.Post.named(post);
                if (pp == null) return "!No such post.";
                CivicPosts.grant(level, id, pp, who, name, player, "appointed by " + by);
                said = name + " is " + Villages.name(id) + "'s " + pp.words + ".";
            }
        }
        if (said.startsWith("!")) return said;
        int e = esteem(level, id, who);
        int delta = InfluenceMath.clamp(e / 10.0, -6, 4);
        murmur(level, id, e >= 10 ? MayorLines.Kind.APPOINT_GOOD : MayorLines.Kind.APPOINT_BAD, name, 1);
        approvalShift(level, id, delta, null);
        return said + (e >= 10 ? " The town approves." : e < 0 ? " The town is not keen." : "");
    }

    public static String dismiss(ServerLevel level, ServerPlayer p, String post, UUID who) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        CivicPosts.Post pp = CivicPosts.Post.named(post);
        if (pp == null) return "!No such post.";
        boolean was = CivicPosts.revoke(level, v.id(), pp, who, "dismissed by " + PlayerLeader.leaderName(v.id()));
        return was ? "Dismissed." : "!They don't hold it.";
    }

    /** A festival tonight, on the treasury (fifteen coins): the folk who love a feast love it; it keeps a festival promise. */
    public static String festival(ServerLevel level, ServerPlayer p) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        long day = Civics.day(level);
        String last = Ledger.note(id, "civic.festival");
        try { if (last != null && !last.isEmpty() && day - Long.parseLong(last) < 4) return "!The town feasted on day " + last + ". Even it needs a rest from merriment."; }
        catch (NumberFormatException ignored) { }
        if (Ledger.coins(id) < 15) return "!The treasury can't run to a festival: it holds " + Ledger.coins(id) + " of the fifteen coins.";
        Ledger.takeCoins(id, 15);
        Ledger.note(id, "civic.festival", Long.toString(day));
        Gatherings.sponsor(id, PlayerLeader.leaderName(id), day);
        Villages.tell(id, day, capital(Government.title(id)) + " " + PlayerLeader.leaderName(id) + " called a festival tonight, on the treasury");
        Market.assemblyNews(id, "A festival tonight, on the town: " + PlayerLeader.leaderName(id) + "'s treat.");
        int fun = 0, all = 0;
        for (VillageFolkEntity f : Elections.voters(id)) { all++; if (Values.weight(f, Values.Value.LEISURE) >= 30) fun++; }
        approvalShift(level, id, 3 + (all > 0 && fun * 3 >= all ? 2 : 0), MayorLines.Kind.FESTIVAL);
        return "A festival tonight, on the treasury (fifteen coins). The town will be at the tables by dusk.";
    }

    /** Tomorrow a holiday (once a week): welcome, unless the larder is low. */
    public static String holiday(ServerLevel level, ServerPlayer p) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        long day = Civics.day(level);
        String last = Ledger.note(id, "civic.holiday");
        try { if (last != null && !last.isEmpty() && day - Long.parseLong(last) < 6) return "!The town had a holiday on day " + last + ". Once a week will do."; }
        catch (NumberFormatException ignored) { }
        Ledger.note(id, "civic.holiday", Long.toString(day + 1));
        Villages.tell(id, day, capital(Government.title(id)) + " " + PlayerLeader.leaderName(id) + " declared tomorrow, day " + (day + 1) + ", a holiday");
        Market.assemblyNews(id, "Tomorrow is a holiday, by order of the " + Government.title(id) + ". Rest, or don't; nobody's counting.");
        Leader.Plan plan = Leader.plan(id);
        if (plan == Leader.Plan.FAMINE || plan == Leader.Plan.SHORT) {
            approvalShift(level, id, -4, MayorLines.Kind.HOLIDAY_SOUR);
            return "Tomorrow is a holiday. With the larder as it is, not everyone's pleased.";
        }
        approvalShift(level, id, 2, MayorLines.Kind.HOLIDAY_GLAD);
        murmur(level, id, MayorLines.Kind.HOLIDAY_SOUR, "", 1);
        return "Tomorrow, day " + (day + 1) + ", is a holiday: the town keeps it as a day of rest.";
    }

    /** Is this day a holiday the leader declared (RestDay)? */
    public static boolean holiday(@Nullable UUID village, long day) {
        if (village == null) return false;
        String s = Ledger.note(village, "civic.holiday");
        return s != null && !s.isEmpty() && s.equals(Long.toString(day)) && PlayerLeader.leaderId(village) != null;
    }

    /** Two coins from the treasury for each of the watch. */
    public static String watchBonus(ServerLevel level, ServerPlayer p) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        List<VillageFolkEntity> watch = new ArrayList<>();
        for (VillageFolkEntity f : Elections.voters(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) watch.add(f);
        if (watch.isEmpty()) return "!The town keeps no watch to pay.";
        int cost = watch.size() * 2;
        if (Ledger.coins(id) < cost) return "!The treasury can't run to it: " + cost + " coins wanted, " + Ledger.coins(id) + " held.";
        Ledger.takeCoins(id, cost);
        for (VillageFolkEntity f : watch) {
            f.earn(2);
            f.persona().feelFor(p.getUUID(), p.getName().getString(), 3);
        }
        Villages.tell(id, Civics.day(level), PlayerLeader.leaderName(id) + " paid the watch a bonus of two coins each");
        approvalShift(level, id, 1, MayorLines.Kind.BONUS);
        return "Two coins each to the " + watch.size() + " of the watch, out of the treasury (" + cost + ").";
    }

    /** Treasury coin into the public works fund (twenty). */
    public static String works(ServerLevel level, ServerPlayer p) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        if (!PublicFund.open(id)) return "!There's no public works fund open in " + Villages.name(id) + " just now.";
        if (Ledger.coins(id) < 20) return "!The treasury holds " + Ledger.coins(id) + "; twenty are wanted.";
        Ledger.takeCoins(id, 20);
        PublicFund.give(level, v, "the treasury", 20);
        approvalShift(level, id, 1, null);
        return "Twenty coins from the treasury to the public works fund: " + PublicFund.held(id) + " of " + PublicFund.NEEDED + " raised.";
    }

    /** Step down, gracefully: the steward speaks for the town and an election follows in two days. */
    public static String stepDown(ServerLevel level, ServerPlayer p) {
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        long day = Civics.day(level);
        String name = PlayerLeader.leaderName(id), title = Government.title(id);
        murmur(level, id, MayorLines.Kind.STEP_DOWN, "", 2);
        PlayerLeader.leave(level, v, day, "stepped down");
        Villages.elderGone(id, p.getUUID());
        Elections.vacancy(level, id, name, day);
        for (VillageFolkEntity f : Elections.voters(id)) f.persona().feelFor(p.getUUID(), p.getName().getString(), 1);
        Influence.stir(id, p.getUUID());
        return "You've stepped down as " + title + " of " + Villages.name(id) + ". The town thinks the better of you for going with grace.";
    }

    // ------------------------------------------------------------------ the morning (PlayerLeader.judge)

    /** The leader away: the steward runs things, approval slips the faster; and the council's confidence looked at. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        UUID leader = PlayerLeader.leaderId(id);
        if (leader == null) return;
        String seen = Ledger.note(id, "civic.seen");
        long last;
        try { last = seen == null || seen.isEmpty() ? PlayerLeader.since(id) : Long.parseLong(seen); } catch (NumberFormatException e) { last = day; }
        long away = PlayerAway.dayFor(leader, day) - last;                  // [belong94] only days in the game
        if (away >= 3) {
            PlayerLeader.approval(id, PlayerLeader.approval(id) - 1);
            if (away == 3 || away % 4 == 0) murmur(level, id, MayorLines.Kind.ABSENT, "", 1);
            String plan = Ledger.note(id, "civic.plan");
            if (away >= 5 && plan != null && !plan.equals("steward")) {
                Ledger.note(id, "civic.plan", "steward");
                Villages.tell(id, day, "with " + PlayerLeader.leaderName(id) + " away, the steward took the town's plan in hand");
            }
        }
        Ledger.note(id, "civic.awaydays", Long.toString(Math.max(0, away)));
        CouncilChamber.morning(level, v, day);
    }

    /** Tests: the morning's look at a leader away, as on this day. */
    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        morning(level, v, day);
    }

    /** Tests: approval set outright. */
    public static void approvalForTests(UUID village, int n) {
        PlayerLeader.approval(village, n);
    }

    /** Tests: the day the leader was last seen in its town. */
    public static void seenForTests(UUID village, long day) {
        Ledger.note(village, "civic.seen", Long.toString(day));
    }

    // ------------------------------------------------------------------ the law and the office (Justice, Arrests, Laws)

    /** Convicted in a town's court: out of office there and out of every post, and a scandal. */
    public static void convicted(UUID village, UUID player, String charge) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ServerLevel level = server.overworld();
        Villages.Village v = Villages.get(village);
        if (v == null) return;
        long day = Civics.day(level);
        Influence.scandal(level, village, player, 20);
        if (PlayerLeader.leads(village, player)) {
            String name = PlayerLeader.leaderName(village);
            murmur(level, village, MayorLines.Kind.ARREST, "", 2);
            PlayerLeader.leave(level, v, day, "were convicted of " + charge.toLowerCase(Locale.ROOT).replace('_', ' '));
            Villages.elderGone(village, player);
            Elections.vacancy(level, village, name, day);
        }
        CivicPosts.revokeAll(level, village, player, "convicted in the town's court");
        String s = Ledger.note(village, "civic.seat");
        if (s != null && s.startsWith(player.toString())) Ledger.note(village, "civic.seat", "");
        CouncilChamber.withdraw(level, village, player);
        Hustings.withdraw(level, village, player, "");
    }

    /** Arrested in a town it leads: a scandal, and approval falls hard (it is not out until the court says so). */
    public static void arrested(ServerLevel level, Villages.Village v, Player p) {
        UUID id = v.id();
        if (!PlayerLeader.leads(id, p.getUUID())) return;
        Influence.scandal(level, id, p.getUUID(), 10);
        approvalShift(level, id, -15, MayorLines.Kind.ARREST);
        Villages.tell(id, Civics.day(level), capital(Government.title(id)) + " " + PlayerLeader.leaderName(id) + " was arrested by the watch");
        Market.assemblyNews(id, "The " + Government.title(id) + " was taken in by the watch. The steward speaks for the town meanwhile.");
    }

    /** Fined under the town's laws while leading it: a smaller scandal. */
    public static void fined(ServerLevel level, Villages.Village v, Player p, String what) {
        UUID id = v.id();
        if (!PlayerLeader.leads(id, p.getUUID()) && !CouncilChamber.isCouncillor(id, p.getUUID())) return;
        Influence.scandal(level, id, p.getUUID(), 6);
        if (PlayerLeader.leads(id, p.getUUID())) approvalShift(level, id, -6, MayorLines.Kind.ARREST);
    }

    // ------------------------------------------------------------------ the page

    static final String[][] TABS = { { "office", "Office" }, { "town", "Town" }, { "laws", "Laws" }, { "people", "People" }, { "purse", "Purse" },
        { "abroad", "Abroad" } };

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = ruled(p);
        if (v == null) {
            LifePage page = new LifePage("desk", "The Mayor's desk", "You don't lead a town", p.registryAccess());
            page.text("The desk is for a town's leader. Stand at an election (your Campaign page), or take the path your town's government opens "
                + "(your influence page).", 4);
            page.buttons().button("Your influence", "open", LifePage.args("p", "influence")).button("Campaign", "open", LifePage.args("p", "campaign"));
            return page;
        }
        UUID id = v.id(), me = p.getUUID();
        String title = Government.title(id), town = Villages.name(id);
        long day = Civics.day(level);
        LifePage page = new LifePage("desk", capital(title) + "'s desk · " + town, capital(title) + " " + PlayerLeader.leaderName(id) + " · approval "
            + PlayerLeader.approval(id) + "%", p.registryAccess());
        if (c.tab.isEmpty()) c.tab = "today";                                                // [mayorduty] the order of the day first
        for (String[] t : DutyDesk.TABS) page.tab(t[0], t[1], c.tab.equals(t[0]));          // [mayorduty] Today, Duties, Problems, Record
        for (String[] t : TABS) page.tab(t[0], t[1], c.tab.equals(t[0]));
        TownHall.confirmBox(page, c);
        if (DutyDesk.ours(c.tab)) { DutyDesk.build(level, p, v, page, c.tab); return page; }  // [mayorduty]
        switch (c.tab) {
            case "town" -> townTab(level, p, v, page);
            case "laws" -> lawsTab(level, p, v, page);
            case "people" -> peopleTab(level, p, v, page);
            case "purse" -> purseTab(level, p, v, page);
            case "abroad" -> abroadTab(level, p, v, page);
            default -> officeTab(level, p, v, page, day);
        }
        return page;
    }

    private void officeTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page, long day) {
        UUID id = v.id(), me = p.getUUID();
        String title = Government.title(id);
        TownHall.hint(p, page, "mayor.desk", "Your desk: the town's plan, its purse, its laws and its people. Everything you do here, the folk notice, "
            + "and your approval moves with it. Under thirty, they call a recall vote.");
        int appr = PlayerLeader.approval(id);
        page.bar("Approval", appr / 100.0, appr + "%" + (appr < PlayerLeader.RECALL_AT + 10 ? " (a recall under " + PlayerLeader.RECALL_AT + ")" : ""));
        page.text("The town's contentment: " + Contentment.score(id) + ". Approval drifts toward it, and slips while you're away.", 4);
        if (!sworn(id, me)) {
            page.row(new ItemStack(Items.BELL), "Take the oath", "At the board or in the hall: the steward swears you in, and hands you the Seal of Office.", "")
                .button("Take the oath", "oath", null, Hustings.atTheBoard(id, p), "Walk to the board or the hall first").primary();
        }
        VillageFolkEntity s = PlayerLeader.steward(id);
        page.row(new ItemStack(Items.PLAYER_HEAD), "Steward: " + (s == null ? "none yet" : s.displayNameCap()), "Speaks for you at the gatherings, runs the day when you're away.", "");
        TownMindPage.deskSummary(level, p, v, page);                        // [mayormind] the town's mind, your style, wages by trade
        page.heading("Your promises");
        List<Pledges.Promise> list = PlayerLeader.promises(id);
        if (list.isEmpty()) page.text("None made. The town judges you on your record all the same.", 4);
        for (Pledges.Promise pr : list) {
            ItemStack icon = new ItemStack(pr.state == Pledges.State.KEPT ? Items.LIME_DYE : pr.state == Pledges.State.BROKEN ? Items.RED_DYE : Items.YELLOW_DYE);
            page.row(icon, capital(pr.pledge.words(id)), pr.line(id), pr.state.name().toLowerCase(Locale.ROOT));
        }
        page.heading("The term");
        int limit = MayorConfig.termLimit();
        page.text("Term " + terms(id, me) + (limit > 0 ? " of at most " + limit + " in a row" : "") + ". Next election: day " + Elections.nextVote(id, day) + ".", 0);
        String due = Ledger.note(id, "civic.recall");
        if (due != null && !due.isEmpty()) page.text("A recall vote is called for day " + due.split("\\|")[0] + ". Keep a promise, quickly.", 2);
        page.buttons().button("The council chamber", "open", LifePage.args("p", "council")).button("Your influence", "open", LifePage.args("p", "influence"))
            .button("Step down", "resign", null);
    }

    private void townTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        page.heading("The plan");
        String plan = Ledger.note(id, "civic.plan");
        Orders.Order o = Orders.current(id);
        page.text("Now: " + (plan == null || plan.isEmpty() || plan.equals("steward") ? "left to the steward" : plan) + (o == null ? "" : " (" + o.title + ")") + ".", 0);
        String[] plans = { "steward", "food", "growth", "defence", "trade", "steady" };
        String[] words = { "Left to the steward", "Food first", "Growth", "Defence", "Trade", "Steady" };
        page.choice("plan", "The plan", plans, words, plan == null || plan.isEmpty() ? "steward" : plan);
        page.buttons().button("Set the plan", "plan", null).primary();
        page.heading("The next building");
        String next = Villages.nextProject(id);
        page.text("Next to go up: " + (next == null ? "nothing yet" : Villages.spoken(next)) + ".", 0);
        int shown = 0;
        LifePage.Row builds = null;
        for (String w : Villages.projectsWanted(id)) {
            if (w.equals(next) || shown >= 3) continue;
            if (builds == null) builds = page.buttons();
            builds.button("Build " + Villages.spoken(w), "build", LifePage.args("what", w));
            shown++;
        }
        page.heading("The tithe and the wages");
        int tithe = PlayerLeader.titheRate(id), wage = PlayerLeader.wageRate(id);
        page.bar("Tithe", tithe / (double) PlayerLeader.TITHE_MOST, tithe + " in the hundred (the town's own: " + Pledges.TITHE_USUAL + ")");
        page.bar("Wages", (wage - PlayerLeader.WAGES_LEAST) / (double) (PlayerLeader.WAGES_MOST - PlayerLeader.WAGES_LEAST), wage + " in the hundred");
        page.text("A tithe raised or wages cut costs you approval; the folk feel both in their purses, the Merchants most.", 4);
        page.buttons().button("Tithe -2", "tithe", LifePage.args("d", -2)).button("Tithe +2", "tithe", LifePage.args("d", 2))
            .button("Wages -5", "wages", LifePage.args("d", -5)).button("Wages +5", "wages", LifePage.args("d", 5));
    }

    private void lawsTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        boolean book = Identity.known(id) != null;
        boolean council = !Identity.neutral() && Government.of(id) == Government.Form.DEMOCRACY && Factions.memberFolk(id).size() >= 3;
        page.heading("The laws");
        page.text(council ? "In a democracy the council votes the laws: you put a change to it, and your vote counts twice."
            : "You decree the laws here. A law most of the town doesn't want costs you approval.", 4);
        if (!book) page.text("The town's law-book is written on its first morning; the laws can be changed after that.", 4);
        for (LawBook.Law l : LawBook.Law.values()) {
            int now = LawBook.value(id, l);
            int nx = (now + 1) % l.options.length;
            int share = book ? CouncilChamber.popular(level, id, l, nx) : 50;
            page.row(new ItemStack(Items.BOOK), capital(l.name) + ": " + l.option(now), "Next: " + l.option(nx) + " (" + share + "% would have it).", "")
                .button(council ? "Put it" : "Change", "law", LifePage.args("law", l.name(), "n", nx), book, "The law-book isn't written yet");
        }
    }

    private void peopleTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        page.heading("Your appointments");
        page.text("The town watches who you pick. Someone it thinks well of wins you approval; someone it doesn't, the opposite.", 4);
        for (String post : APPOINTS) {
            String label = switch (post) {
                case "STEWARD" -> "Steward";
                case "CONSTABLE" -> "Chief constable";
                case "TREASURER" -> "Treasurer";
                default -> "Co-opted councillor";
            };
            String now;
            UUID held = null;                                               // [belong94] who may be let go from it
            if (post.equals("STEWARD")) {
                VillageFolkEntity s = PlayerLeader.steward(id);
                now = s == null ? "nobody" : s.displayNameCap();
            } else if (post.equals("COUNCILLOR")) {
                String co = "nobody";
                for (CivicPosts.Holder h : CivicPosts.holders(id, CivicPosts.Post.COUNCILLOR)) if (h.how().startsWith("co-opted")) { co = h.name(); held = h.id(); }
                now = co;
            } else {
                CivicPosts.Holder h = CivicPosts.holder(id, CivicPosts.Post.valueOf(post));
                now = h == null ? "nobody" : h.name();
                held = h == null ? null : h.id();
            }
            LifePage.Row who = page.row(new ItemStack(Items.NAME_TAG), label + ": " + now, "", "");
            if (held != null) who.button("Dismiss", "dismiss", LifePage.args("post", post, "who", held.toString()));   // [belong94] there was no button for it
            int shown = 0;
            LifePage.Row row = null;
            for (String[] c : candidates(level, id, post)) {
                if (shown++ >= 4) break;
                if (row == null) row = page.buttons();
                row.button(c[1] + ("1".equals(c[2]) ? " (player)" : ""), "appoint", LifePage.args("post", post, "who", c[0]));
            }
            if (shown == 0) page.text("Nobody suitable just now" + (post.equals("COUNCILLOR") ? ": a citizen player of twenty influence, in town." : "."), 4);
        }
    }

    private void purseTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        int coins = Ledger.coins(id), bill = Market.wageBill(id);
        page.heading("The treasury");
        page.row(new ItemStack(Items.GOLD_INGOT), coins + " coins in the treasury", "A day's wages at the standard rate: about " + bill + ". Tithe "
            + PlayerLeader.titheRate(id) + " in the hundred; wages " + PlayerLeader.wageRate(id) + ".", bill > 0 ? (coins / Math.max(1, bill)) + " days" : "");
        // [glue5] the purse's two books, side by side: what the taxes buy, and the treasury's accounts and its Lab
        page.buttons().button("Services: the departments, sick pay, closures", "go", LifePage.args("p", "services"))   // [services]
            .button("The treasury: accounts and the Lab", "treasury", null);
        page.heading("Spending");
        page.row(new ItemStack(Items.CAKE), "A festival tonight", "Fifteen coins from the treasury. The town loves a feast; it keeps a festival promise.", "15c")
            .button("Call a festival", "festival", null, coins >= 15, "The treasury can't run to it");
        page.row(new ItemStack(Items.WHITE_BED), "A holiday tomorrow", "A day of rest. Welcome, unless the larder's low.", "")
            .button("Declare a holiday", "holiday", null);
        page.row(new ItemStack(Items.IRON_SWORD), "A bonus for the watch", "Two coins each, from the treasury.", "")
            .button("Pay the watch", "bonus", null);
        page.row(new ItemStack(Items.EMERALD), "The public works", PublicFund.open(id) ? "Twenty coins to the fund: " + PublicFund.held(id) + " of " + PublicFund.NEEDED + " raised."
            : "No fund open just now.", "20c").button("Fund the works", "works", null, PublicFund.open(id) && coins >= 20, "No fund open, or the treasury is short");
    }

    private void abroadTab(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        VillageFolkEntity envoy = Envoys.waitingAt(level, v);
        page.heading("Envoys");
        if (envoy != null && envoy.trip() != null && envoy.trip().errand != null) {
            page.row(new ItemStack(Items.WHITE_BANNER), envoy.displayNameCap() + " has come " + envoy.trip().errand.purpose, "Your answer is the town's, given at the board.", "")
                .button("Yes", "envoy", LifePage.args("yes", true)).button("No", "envoy", LifePage.args("yes", false));
        } else page.text("No envoy waits. When one comes you're told, and the answer is here.", 4);
        page.heading("Put a question to the town");
        List<String> qv = new ArrayList<>(), ql = new ArrayList<>();
        for (String w : Villages.projectsWanted(id)) { qv.add("should we build " + Villages.spoken(w)); ql.add("Build " + Villages.spoken(w) + "?"); if (qv.size() > 5) break; }
        for (Orders.Order o : Orders.Order.values()) { qv.add(o.title.toLowerCase(Locale.ROOT)); ql.add(o.title + "?"); }
        page.choice("q", "The question", qv.toArray(new String[0]), ql.toArray(new String[0]), qv.isEmpty() ? "" : qv.get(0));
        page.buttons().button("Put it to the town", "referendum", null).primary();
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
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
        CompoundTag f = args.getCompound("f");
        if (action.equals("tab")) { c.tab = args.getString("tab"); return ""; }
        if (action.equals("hint")) { Belonging.dismissHint(p.getUUID(), args.getString("id")); return ""; }
        if (action.equals("open")) { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
        Villages.Village v = ruled(p);
        if (v == null) return "!You don't lead a town.";
        UUID id = v.id();
        String duty = DutyDesk.act(level, p, v, action, args);                               // [mayorduty] the job's buttons
        if (duty != null) return duty;
        switch (action) {
            case "oath" -> { return swearIn(level, v, p); }
            case "treasury" -> { TreasuryPage.open(p, v, "Accounts"); return "#open:"; }   // [glue5] the Policy Lab's screen
            case "plan" -> {
                String plan = f.getString("plan").isEmpty() ? args.getString("plan") : f.getString("plan");
                return PlayerLeader.plan(level, p, plan.isEmpty() ? "steward" : plan);
            }
            case "build" -> { return PlayerLeader.build(level, p, args.getString("what")); }
            case "tithe" -> {
                int to = args.contains("to") ? num(args, "to") : PlayerLeader.titheRate(id) + num(args, "d");
                return tithe(level, p, Math.max(PlayerLeader.TITHE_LEAST, Math.min(PlayerLeader.TITHE_MOST, to)));
            }
            case "wages" -> {
                int to = args.contains("to") ? num(args, "to") : PlayerLeader.wageRate(id) + num(args, "d");
                return wages(level, p, Math.max(PlayerLeader.WAGES_LEAST, Math.min(PlayerLeader.WAGES_MOST, to)));
            }
            case "law" -> {
                LawBook.Law l = LawBook.Law.named(args.getString("law"));
                if (l == null) return "!No such law.";
                int n = num(args, "n");
                if (!args.getBoolean("sure")) return TownHall.ask(c, "law", LifePage.args("law", l.name(), "n", n), "Make it the law: " + l.name + ", "
                    + l.option(n) + "? The town will feel it.", "Yes");
                return law(level, p, l, n);
            }
            case "appoint" -> {
                UUID who;
                try { who = UUID.fromString(args.getString("who")); } catch (IllegalArgumentException e) { return "!Choose someone."; }
                return appoint(level, p, args.getString("post"), who);
            }
            case "dismiss" -> {
                UUID who;
                try { who = UUID.fromString(args.getString("who")); } catch (IllegalArgumentException e) { return "!Choose someone."; }
                return dismiss(level, p, args.getString("post"), who);
            }
            case "festival" -> { return festival(level, p); }
            case "holiday" -> { return holiday(level, p); }
            case "bonus" -> { return watchBonus(level, p); }
            case "works" -> { return works(level, p); }
            case "envoy" -> { return PlayerLeader.envoy(level, p, args.getBoolean("yes")); }
            case "referendum" -> {
                String q = f.getString("q").isEmpty() ? args.getString("q") : f.getString("q");
                if (q.isEmpty()) return "!Choose a question.";
                return PlayerLeader.referendum(level, p, q);
            }
            case "resign" -> {
                if (!args.getBoolean("sure")) return TownHall.ask(c, "resign", new CompoundTag(), "Step down as " + Government.title(id) + " of "
                    + Villages.name(id) + "? The town chooses again in two days. It can't be taken back.", "Yes, step down");
                return stepDown(level, p);
            }
            default -> { return null; }
        }
    }

    /** A number from a button's arguments, sent as a number or as words. */
    static int num(CompoundTag args, String k) {
        if (args.contains(k, net.minecraft.nbt.Tag.TAG_STRING)) {
            try { return Integer.parseInt(args.getString(k).trim()); } catch (NumberFormatException e) { return 0; }
        }
        return args.getInt(k);
    }
}
