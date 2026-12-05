package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.detective.Tells;
import com.jrpetty.mcassistant.item.DetectiveItems;
import com.jrpetty.mcassistant.item.EvidenceBagItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] Accusing somebody, searching a house, and the price of getting it wrong.
 * <ul>
 * <li><b>The accusation</b> (the talk menu's "I'm accusing you"): a confirm page first, showing who, of what, and what's
 *     at stake. The guilty deny it with their tells showing and, with a little evidence behind you, confess; the case has
 *     its suspect and the watch takes it in. The innocent are hurt or angry, and may storm off; they think a good deal
 *     less of you, and so do those who saw it (they tell others: witnesses only, as all word of a player goes); and a
 *     special constable who keeps getting it wrong is asked to hand back its badge. "I'm sorry I accused you" mends some
 *     of it.</li>
 * <li><b>A wrongful arrest</b> (an innocent taken in on a constable's badge) is worse: a much bigger drop, two strikes,
 *     and compensation owed (paid with "About that compensation..."); the watch lets them go.</li>
 * <li><b>The search</b>: anybody who is the police (a special constable, the watch) can search a house, no warrant:
 *     "I need to search your house", and each chest and barrel of it is gone through in turn (a progress bar), anything
 *     tied to a case highlighted, bagged and tagged to it, and the search written up on the board. Searching an innocent's
 *     house with nothing pointing there annoys them a little. Anybody else gets a polite no.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
final class Accusations {

    private Accusations() {}

    /** Police for the purposes of a search or an arrest: a sworn special constable of the town. A badge alone is not a
     *  warrant (one struck off has it taken back, and a found or kept one is only tin). */
    static boolean police(UUID village, ServerPlayer p) {
        return PlayerLaw.sworn(village, p.getUUID());
    }

    /** Is this folk tied to the case by what has been found (a clue found, and they among the few it leaves)? */
    static boolean tied(Mystery m, VillageFolkEntity f) {
        if (m.found().isEmpty()) return false;
        for (com.jrpetty.mcassistant.detective.Facts s : m.left()) if (s.id().equals(f.getUUID())) return true;
        return false;
    }

    // ------------------------------------------------------------------ the accusation

    /** "I'm accusing you": the confirm page. */
    static String ask(VillageFolkEntity f, ServerPlayer p) {
        Mystery m = Questioning.caseFor(f, p);
        if (m == null) return FolkTalk.pick(f.getRandom(), "Accusing me? Of what?", "Of what, exactly?", "There's nothing to accuse anybody of.",
            "I think you've had too much sun.", "Accuse away. Of what, though?", "You've lost me.");
        PlayerLife.open(p, "accuse", LifePage.args("folk", f.getId(), "case", m.id));
        return FolkTalk.pick(f.getRandom(), "...Go on, then. Say it.", "What's this about?", "You've got a look on your face.", "Accusing me?",
            "Careful what you say next.", "Oh?");
    }

    /** The accusation made, the confirm pressed. */
    static String accuse(ServerLevel level, VillageFolkEntity f, ServerPlayer p, Mystery m) {
        Random r = new Random(f.getRandom().nextLong());
        m.followers.add(p.getUUID());
        if (m.guilty(f.getUUID())) {
            if (m.confessed && f.getUUID().equals(m.accused)) return f.displayNameCap() + " has already confessed. The watch has it.";
            boolean enough = m.weight() >= 2 || m.pressed.getOrDefault(f.getUUID(), 0) > 0 || m.asked.getOrDefault(f.getUUID(), 0) > 0;
            List<Tells.Tell> tells = Tells.light(r, Tells.Ask.KNOW, m.secret, m.lootAt != null ? m.loot : "");
            Questioning.show(f, p, m, tells);
            Detective.note(m, p, p.getName().getString() + " accused " + f.displayNameCap() + " of " + m.kind.word + ".", false);
            String said;
            if (enough) said = Questioning.confess(level, f, p, m, r);
            else {
                Casework.name(level, m, f.getUUID(), f.displayNameCap(), p.getUUID());
                CrimeBoard.solvedBy(m, p);
                said = Tells.say(tells) + " " + FolkTalk.pick(f.getRandom(), "You can't prove a thing.", "I want to see your evidence.", "Prove it.",
                    "That's... that's ridiculous.", "Who told you that?", "I'm saying nothing.");
            }
            FolkTalk.speak(f, Tells.say(tells));
            return said;
        }
        // Wrong.
        f.persona().feelFor(p.getUUID(), p.getName().getString(), -25);
        Witness.dealt(f, p, Witness.Kind.FALSE_ACCUSATION, m.kind.word);
        Witness.seen(level, p, Witness.Kind.FALSE_ACCUSATION, m.kind.word, f, -6);
        Standing.stir(m.village, p.getUUID());
        CompoundTag pl = Detective.player(p.getUUID());
        CompoundTag wronged = pl.getCompound("wronged");
        wronged.putInt(f.getStringUUID(), wronged.getInt(f.getStringUUID()) + 1);
        pl.put("wronged", wronged);
        String key = "strikes:" + m.village;
        pl.putInt(key, pl.getInt(key) + 1);
        Detective.changed();
        String line = (r.nextBoolean() ? Lines.pick(r, Lines.UPSET) : Lines.pick(r, Lines.HURT));
        boolean storm = r.nextInt(3) > 0;
        if (storm) {
            line += " " + Lines.pick(r, Lines.STORM);
            BlockPos to = f.getHome() != null ? f.getHome() : Panic.away(level, f, p.position(), 12);
            Questioning.STORMED.put(f.getUUID(), new Object[]{ p.getUUID(), f.tickCount + 1200, to });
            f.stopTalking();
        }
        FolkAction.mark(f, FolkAction.Mark.ANGER);
        FolkTalk.speak(f, line);
        Detective.note(m, p, p.getName().getString() + " accused " + f.displayNameCap() + " of " + m.kind.word + ". " + f.displayNameCap()
            + " denies it, and nothing ties them to it.", false);
        strike(level, p, m.village, pl.getInt(key));
        if (police(m.village, p)) {                                         // a constable's accusation names its suspect, right or wrong
            m.accused = f.getUUID();
            m.accusedName = f.displayNameCap();
            m.accusedBy = p.getUUID();
            if (m.status == Mystery.Status.OPEN) m.status = Mystery.Status.SUSPECT;
            CrimeBoard.refresh(m.village);
        }
        return line;
    }

    /**
     * A strike against the player for a false accusation, counted whether or not it holds a badge (the watch keeps the
     * complaints); a sworn constable at the limit is struck off and its badge taken back. Every strike is said aloud.
     */
    static void strike(ServerLevel level, ServerPlayer p, UUID village, int strikes) {
        int most = DetectiveConfig.strikes();
        CompoundTag pl = Detective.player(p.getUUID());
        pl.putLong("strikeDay:" + village, level.getDayTime() / 24000L);
        Detective.changed();
        boolean sworn = PlayerLaw.sworn(village, p.getUUID());
        if (strikes >= most) {
            boolean badge = PlayerLaw.takeBadges(level, village, p) > 0;
            if (sworn) {
                PlayerLaw.revoke(level, village, p);
                p.sendSystemMessage(Component.literal("The watch has had enough complaints. " + Villages.name(village)
                    + " takes back your badge: you are no longer a special constable.").withStyle(ChatFormatting.RED));
            } else {
                p.sendSystemMessage(Component.literal("Another complaint goes to the watch of " + Villages.name(village) + ". False accusations: "
                    + strikes + ". " + (badge ? "The badge you carried is taken back. " : "") + "Nobody will swear you in for a while.")
                    .withStyle(ChatFormatting.RED));
            }
        } else if (sworn) {
            p.sendSystemMessage(Component.literal("A complaint goes to the watch. False accusations: " + strikes + " of " + most
                + " before they take back your badge.").withStyle(ChatFormatting.GOLD));
        } else {
            p.sendSystemMessage(Component.literal("A complaint about you goes to the watch. False accusations: " + strikes + " of " + most
                + " before the watch won't have you as a constable.").withStyle(ChatFormatting.GOLD));
        }
    }

    /** "I'm sorry I accused you." */
    static String apologise(VillageFolkEntity f, ServerPlayer p) {
        CompoundTag pl = Detective.player(p.getUUID());
        CompoundTag wronged = pl.getCompound("wronged");
        if (!wronged.contains(f.getStringUUID())) return FolkTalk.pick(f.getRandom(), "Sorry for what?", "You've nothing to be sorry for. That I know of.",
            "Accused me? When?", "No harm done.", "Hm? Oh. Fine.", "Apology accepted, for whatever it was.");
        wronged.remove(f.getStringUUID());
        pl.put("wronged", wronged);
        Questioning.STORMED.remove(f.getUUID());
        Detective.changed();
        boolean warm = f.persona().affinity(p.getUUID()) > -40;
        f.persona().feelFor(p.getUUID(), p.getName().getString(), warm ? 12 : 5);
        return Lines.pick(new Random(), warm ? Lines.APOLOGY_OK : Lines.APOLOGY_COLD);
    }

    /** The compensation a wrongful arrest owes, paid. */
    static String compensate(VillageFolkEntity f, ServerPlayer p) {
        CompoundTag pl = Detective.player(p.getUUID());
        CompoundTag owe = pl.getCompound("owe");
        int n = owe.getInt(f.getStringUUID());
        if (n <= 0) return FolkTalk.pick(f.getRandom(), "You don't owe me anything.", "Compensation? For what?", "We're square.",
            "Nothing owed.", "Keep your coin.", "No need.");
        int have = Market.coinsHeld(p);
        if (have <= 0) return "Come back when you've got the coin. " + n + ", we said.";
        int paid = Math.min(have, n);
        Market.payOut(p, paid);
        f.earn(paid);
        if (paid >= n) owe.remove(f.getStringUUID()); else owe.putInt(f.getStringUUID(), n - paid);
        pl.put("owe", owe);
        f.persona().feelFor(p.getUUID(), p.getName().getString(), paid >= n ? 10 : 3);
        Detective.changed();
        return paid >= n ? "That's square, then. I'll try to forget it." : "That's " + paid + ". You still owe " + (n - paid) + ".";
    }

    /**
     * From PlayerLaw's badge arrest: the charge, if this folk stands accused on one of the player's cases. {case, words,
     * until}: case 0 (a detective case is no petty case of the council's), and an end to the custody (two days, as the
     * watch's own arrests; the court hears it before). An innocent is not taken at all: {-1, why not}, and the price of
     * trying is paid (wrongArrest). Nothing is ever held on a badge with no end.
     */
    @Nullable
    static Object[] badgeCharge(ServerLevel level, ServerPlayer p, VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null) return null;
        for (Mystery m : Detective.current(village)) {
            if (!f.getUUID().equals(m.accused)) continue;
            if (!m.guilty(f.getUUID())) {
                String kind = m.kind.word;
                wrongArrest(level, p, f, m);
                return new Object[]{ -1, f.displayNameCap() + " won't come, and the watch won't hold them: nothing ties them to the " + kind
                    + " at " + m.place + ". A wrongful arrest: compensation owed, and a complaint to the court." };
            }
            Casework.arrested(level, m, p);
            return new Object[]{ 0, "suspicion of " + m.kind.word + " at " + m.place, level.getDayTime() + 24000L * 2 };
        }
        return null;
    }

    /** An innocent in irons: the bigger price. */
    static void wrongArrest(ServerLevel level, ServerPlayer p, VillageFolkEntity f, Mystery m) {
        f.persona().feelFor(p.getUUID(), p.getName().getString(), -40);
        Witness.seen(level, p, Witness.Kind.WRONGFUL_ARREST, m.kind.word, f, -10);
        Witness.dealt(f, p, Witness.Kind.WRONGFUL_ARREST, m.kind.word);
        Standing.stir(m.village, p.getUUID());
        CompoundTag pl = Detective.player(p.getUUID());
        CompoundTag owe = pl.getCompound("owe");
        owe.putInt(f.getStringUUID(), owe.getInt(f.getStringUUID()) + 10);
        pl.put("owe", owe);
        String key = "strikes:" + m.village;
        pl.putInt(key, pl.getInt(key) + 2);
        f.sayLater(Lines.pick(new Random(), Lines.WRONG_ARREST), 40);
        Detective.note(m, p, p.getName().getString() + " arrested " + f.displayNameCap() + ", who had nothing to do with it. A complaint has gone to the court.", false);
        m.accused = null;
        m.accusedName = "";
        if (m.status == Mystery.Status.SUSPECT) m.status = Mystery.Status.OPEN;
        CompoundTag c = WatchHouse.custodyOf(f.getUUID());
        if (c != null) { c.putLong("until", level.getDayTime() + 1200); Police.changed(); }
        p.sendSystemMessage(Component.literal("A wrongful arrest. " + f.displayNameCap() + " wants 10 coins compensation, and a complaint goes to the court.")
            .withStyle(ChatFormatting.RED));
        strike(level, p, m.village, pl.getInt(key));
        Detective.changed();
    }

    /** The accuse page (PlayerLife "accuse"): who, of what, and what's at stake. */
    static final class Page implements PlayerLife.Page {
        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            var e = p.serverLevel().getEntity(c.args.getInt("folk"));
            Mystery m = Detective.get(c.args.getInt("case"));
            if (!(e instanceof VillageFolkEntity f) || m == null) {
                LifePage page = new LifePage("accuse", "Nobody to accuse", "They've gone.", p.registryAccess());
                page.text("Find them again and ask.", 4);
                return page;
            }
            LifePage page = new LifePage("accuse", "Accuse " + f.displayNameCap() + "?", "Case " + m.id + ": " + m.title(), p.registryAccess());
            page.row(null, f.displayNameCap(), f.stationTask().title + ", " + f.ageYears() + " years", m.strength()).face(f);
            // [crimefix] More than one case open: which one, chosen here, not guessed.
            List<Mystery> open = new ArrayList<>();
            for (Mystery o : Detective.current(m.village)) if (o.reported) open.add(o);
            if (open.size() > 1) {
                page.heading("Which case?");
                LifePage.Row pick = page.buttons();
                for (Mystery o : open) {
                    var b = pick.button((o.id == m.id ? "> " : "") + "Case " + o.id + ": " + o.kind.word, "pick", LifePage.args("folk", f.getId(), "case", o.id));
                    if (o.id == m.id) b.primary();
                }
            }
            boolean tied = tied(m, f);
            int strikes = Detective.player(p.getUUID()).getInt("strikes:" + m.village);
            if (!tied) {
                page.box("Nothing ties them to it", List.of("Nothing you have found on case " + m.id + " points at " + f.displayNameCap() + ".",
                    "If you accuse them and you're wrong, it goes on your record as a false accusation (" + strikes + " so far)."), 0xFF8A2A1E);
            }
            page.heading("What's at stake");
            List<String> stake = new ArrayList<>();
            stake.add("If they did it: they'll crack, and the watch takes them in.");
            stake.add("If they didn't: they'll be hurt or angry, and think a good deal less of you.");
            stake.add("Folk who see it think less of you too, and they talk.");
            stake.add("False accusations so far: " + strikes + " of " + DetectiveConfig.strikes() + (police(m.village, p)
                ? " before the watch takes back your badge." : " before the watch won't swear you in."));
            if (police(m.village, p)) stake.add("Arresting the wrong person costs far more: compensation, and a complaint at court.");
            page.box("If you're wrong", stake, 0xFF8A2A1E);
            page.heading("What you have");
            page.text("Leads: " + m.strength() + ". " + m.found().size() + (m.found().size() == 1 ? " clue" : " clues") + " found, "
                + m.left().size() + (m.left().size() == 1 ? " suspect" : " suspects") + " they leave.", 0);
            page.buttons().button((tied ? "Accuse " : "Accuse anyway: ") + f.displayNameCap() + " of " + m.kind.word, "accuse",
                    LifePage.args("folk", f.getId(), "case", m.id)).primary()
                .button("Not yet", "cancel", null);
            return page;
        }

        @Override
        @Nullable
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            if (action.equals("cancel")) return "#close";
            if (action.equals("pick")) {
                c.args.putInt("folk", args.getInt("folk"));
                c.args.putInt("case", args.getInt("case"));
                return "";
            }
            if (!action.equals("accuse")) return null;
            var e = p.serverLevel().getEntity(args.getInt("folk"));
            Mystery m = Detective.get(args.getInt("case"));
            if (!(e instanceof VillageFolkEntity f) || m == null) return "!They've gone.";
            if (f.distanceTo(p) > 12) return "!Say it to their face: they're too far off.";
            String said = accuse(p.serverLevel(), f, p, m);
            p.sendSystemMessage(Component.literal(f.displayNameCap() + ": ").withStyle(ChatFormatting.YELLOW).append(Component.literal(said)));
            return "#close";
        }
    }

    // ------------------------------------------------------------------ the search

    /** A house being searched: whose, its containers, how far through, and what's turned up. */
    static final class Search {
        final UUID owner;
        final String ownerName;
        final BlockPos home;
        final List<BlockPos> boxes;
        final int caseId;
        final boolean grounds;
        int index, ticks;
        /** Begun (the constable at the house), and how long it has waited for that. */
        boolean started;
        int waited;
        final List<String> found = new ArrayList<>();

        Search(UUID owner, String ownerName, BlockPos home, List<BlockPos> boxes, int caseId, boolean grounds) {
            this.owner = owner;
            this.ownerName = ownerName;
            this.home = home;
            this.boxes = boxes;
            this.caseId = caseId;
            this.grounds = grounds;
        }
    }

    static final Map<UUID, Search> SEARCHES = new ConcurrentHashMap<>();
    static final int PER_BOX = 30;

    /** "I need to search your house." */
    static String search(VillageFolkEntity f, ServerPlayer p) {
        UUID village = f.ownerId();
        Random r = new Random(f.getRandom().nextLong());
        if (village == null) return "This isn't your town's business.";
        if (!police(village, p)) return Lines.pick(r, Lines.SEARCH_NOT_POLICE);
        BlockPos home = f.getHome();
        if (home == null) return FolkTalk.pick(f.getRandom(), "Search what? I've no house to search.", "I sleep where I can. Search that.",
            "I haven't got a house, constable.", "Nothing to search. Sorry to disappoint.", "You'd need me to have a house first.", "No house. No search.");
        List<BlockPos> boxes = new ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-7, -3, -7), home.offset(7, 4, 7))) {
            BlockEntity be = p.serverLevel().getBlockEntity(q);
            if (be instanceof Container && !(be instanceof net.minecraft.world.level.block.entity.HopperBlockEntity)) boxes.add(q.immutable());
            if (boxes.size() >= 8) break;
        }
        Mystery m = Questioning.caseFor(f, p);
        boolean grounds = m != null && (m.guilty(f.getUUID()) || m.left().stream().anyMatch(s -> s.id().equals(f.getUUID())) && m.found().size() > 0);
        if (m != null && m.found().isEmpty()) grounds = m.guilty(f.getUUID());
        SEARCHES.put(p.getUUID(), new Search(f.getUUID(), f.displayNameCap(), home, boxes, m == null ? 0 : m.id, grounds));
        if (!grounds) {
            f.persona().feelFor(p.getUUID(), p.getName().getString(), -4);
            Witness.dealt(f, p, Witness.Kind.SEARCHED, "");
        }
        if (p.blockPosition().distSqr(home) <= 14 * 14) {
            p.displayClientMessage(Component.literal("Searching " + f.displayNameCap() + "'s house: " + boxes.size() + (boxes.size() == 1 ? " chest" : " chests")
                + " and cupboards. Stay close."), true);
        } else {
            // Asked away from home (at work, in the street): the search waits for the constable to get there.
            p.sendSystemMessage(Component.literal(f.displayNameCap() + "'s house is " + (int) Math.sqrt(p.blockPosition().distSqr(home)) + " blocks off to the "
                + com.jrpetty.mcassistant.detective.Lead.compass(com.jrpetty.mcassistant.detective.Lead.headingOf(p.getBlockX(), p.getBlockZ(), home.getX(), home.getZ()))
                + ". The search starts when you get there (today).").withStyle(ChatFormatting.GOLD));
        }
        return Lines.pick(r, grounds ? Lines.SEARCH_OK : Lines.SEARCH_ANNOYED);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || SEARCHES.isEmpty()) return;
        Search s = SEARCHES.get(p.getUUID());
        if (s == null) return;
        com.jrpetty.mcassistant.Guard.run("a house searched", () -> step(p, s));
    }

    static void step(ServerPlayer p, Search s) {
        ServerLevel level = p.serverLevel();
        boolean near = p.blockPosition().distSqr(s.home) <= 14 * 14;
        if (!s.started) {
            if (!near) {
                if (++s.waited > 24000) {                                   // a day's leave to search, unused
                    SEARCHES.remove(p.getUUID());
                    p.displayClientMessage(Component.literal("You never went round to search " + s.ownerName + "'s house."), true);
                } else if (s.waited % 100 == 1) {
                    p.displayClientMessage(Component.literal(s.ownerName + "'s house: " + (int) Math.sqrt(p.blockPosition().distSqr(s.home)) + " blocks to the "
                        + com.jrpetty.mcassistant.detective.Lead.compass(com.jrpetty.mcassistant.detective.Lead.headingOf(p.getBlockX(), p.getBlockZ(),
                        s.home.getX(), s.home.getZ())) + ", to search.").withStyle(ChatFormatting.GOLD), true);
                }
                return;
            }
            s.started = true;
        }
        if (!near) {
            SEARCHES.remove(p.getUUID());
            p.displayClientMessage(Component.literal("Search abandoned: you walked off."), true);
            return;
        }
        if (s.index >= s.boxes.size()) {
            finish(p, s);
            return;
        }
        s.ticks++;
        BlockPos at = s.boxes.get(s.index);
        int bars = 10, done = Math.min(bars, s.ticks * bars / PER_BOX);
        String bar = "▮".repeat(done) + "▯".repeat(bars - done);
        p.displayClientMessage(Component.literal("Searching " + s.ownerName + "'s house: " + (s.index + 1) + " of " + s.boxes.size() + "  " + bar)
            .withStyle(ChatFormatting.GOLD), true);
        if (s.ticks == 1) level.playSound(null, at, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.1F);
        if (s.ticks % 8 == 0) level.sendParticles(p, ParticleTypes.SMOKE, true, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.01);
        if (s.ticks < PER_BOX) return;
        s.ticks = 0;
        s.index++;
        level.playSound(null, at, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 1.0F);
        if (!(level.getBlockEntity(at) instanceof Container c)) return;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack it = c.getItem(i);
            int id = Misdeeds.caseOf(it);
            if (id <= 0) continue;
            Mystery m = Detective.get(id);
            if (m == null) continue;
            c.setItem(i, ItemStack.EMPTY);
            c.setChanged();
            String what = it.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) ? it.getHoverName().getString()
                : (it.getCount() > 1 ? it.getCount() + " " : "") + it.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
            String kind = m.kind.violent() ? "weapon" : "goods";
            String where = "a chest in " + s.ownerName + "'s house";
            String when = Detective.when(level.getDayTime());
            ItemStack bag = EvidenceBagItem.sealed(DetectiveItems.EVIDENCE_BAG.get(), m.id, -1, kind, what, where, p.getName().getString(), when);
            if (!p.getInventory().add(bag)) p.drop(bag, false);
            m.evidence.add(kind + "|" + what + "|" + where + "|" + p.getName().getString() + "|" + when);
            level.sendParticles(ParticleTypes.WAX_ON, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, 14, 0.3, 0.3, 0.3, 0.05);
            level.playSound(null, at, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.4F, 1.6F);
            for (Mystery.Clue cl : m.clues) if ((cl.kind.equals("weapon") || cl.kind.equals("goods_home")) && !cl.found) Breadcrumbs.found(level, m, cl, p);
            s.found.add(what + " (case " + m.id + ")");
            p.sendSystemMessage(Component.literal("Found: " + what + ". Bagged and tagged to case " + m.id + ".").withStyle(ChatFormatting.GREEN));
        }
    }

    static void finish(ServerPlayer p, Search s) {
        SEARCHES.remove(p.getUUID());
        Mystery m = s.caseId > 0 ? Detective.get(s.caseId) : null;
        String words = p.getName().getString() + (PlayerLaw.sworn(m == null ? null : m.village, p.getUUID()) ? ", special constable," : "")
            + " searched " + s.ownerName + "'s house: " + (s.found.isEmpty() ? "found nothing." : "found " + String.join(", ", s.found) + ".");
        if (m != null) Detective.note(m, p, words, false);
        p.displayClientMessage(Component.literal(s.found.isEmpty() ? "Search done. Nothing." : "Search done.").withStyle(ChatFormatting.GOLD), true);
    }

    // ------------------------------------------------------------------ for the tests

    static boolean searchingForTests(UUID player) { return SEARCHES.containsKey(player); }
}
