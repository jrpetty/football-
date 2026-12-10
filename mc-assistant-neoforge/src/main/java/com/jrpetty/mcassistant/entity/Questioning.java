package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.detective.Tells;
import com.jrpetty.mcassistant.item.EvidenceBagItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] Questioning a folk about a case, from the talk menu's Case group: light questions ("Where were you last
 * night?", "Know anything about the trouble?", "Did you see what happened?", "Whose is this?" with evidence in hand),
 * a firmer follow-up ("Come on. The truth, now."), and the accusation (Accusations).
 *
 * <p><b>The rule that makes it fair.</b> The guilty never lie their way clear: every light question gets at least one
 * tell you can read, one spoken and one seen (Tells): the slip of the tongue (the weapon nobody mentioned), the glance
 * towards where the loot is hidden (it really looks there), the alibi too quick and too complete, the eyes on the
 * ground, the sweat. Pressed after that, it cracks; pressed again, it confesses, and names an accomplice if it had one
 * ("it was his idea"). The innocent are honestly confused, give an alibi that holds (who they were with, by name), and
 * tell what they saw if they saw something: a witness's description is always its own, true as far as it goes.
 */
final class Questioning {

    private Questioning() {}

    /** A guilty folk's eyes: where to look, till when (a glance towards the loot, away from the player). */
    record Look(Vec3 at, int until) {}

    static final Map<UUID, Look> LOOKS = new ConcurrentHashMap<>();
    /** Folk who have stormed off from a player: whom, and till when they won't talk to them. */
    static final Map<UUID, Object[]> STORMED = new ConcurrentHashMap<>();

    static void resetForTests() {
        LOOKS.clear();
        STORMED.clear();
    }

    // ------------------------------------------------------------------ the talk menu

    /** The talk screen's flags: "case" (a case open in its town), "evidence" (a bag in hand), "accusedby", "police". */
    static String contextFlags(VillageFolkEntity f, ServerPlayer p) {
        UUID village = f.ownerId();
        if (village == null) return "";
        StringBuilder sb = new StringBuilder();
        boolean open = false, accused = false;
        for (Mystery m : Detective.current(village)) {
            if (m.reported) open = true;
            if (f.getUUID().equals(m.accused) && p.getUUID().equals(m.accusedBy)) accused = true;
        }
        CompoundTag pl = Detective.player(p.getUUID());
        if (pl.getCompound("wronged").contains(f.getStringUUID())) accused = true;
        if (open) sb.append(" case");
        if (EvidenceBagItem.sealed(p.getMainHandItem())) sb.append(" evidence");
        if (accused) sb.append(" accusedby");
        if (Accusations.police(village, p)) sb.append(" police");
        for (Mystery m : Detective.current(village)) if (m.alibis.containsValue(f.getUUID())) { sb.append(" alibi"); break; }
        return sb.toString();
    }

    /** The Case group's phrases. Null for anything else. */
    @Nullable
    static String heard(VillageFolkEntity f, ServerPlayer p, String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty() || f.isBaby()) return null;
        if (t.contains("crime board")) {
            CrimeBoard.open(p, f.blockPosition(), -1);
            return FolkTalk.pick(f.getRandom(), "There's a board at the watch house. Here's what's on it.", "Everything that's going on. Have a look.",
                "The watch pins it all up. Have a read.", "Here. Don't let it keep you up at night.", "It's not a cheerful read.", "Here you go.");
        }
        // [crimefix] Asleep: nothing is answered, nothing confessed, nobody searched, till it is woken some other way.
        if (f.isSleeping() && caseWords(t)) return asleep(f);
        if (t.contains("sorry i accused") || t.contains("sorry for accusing")) return Accusations.apologise(f, p);
        if (t.contains("i'm accusing you") || t.startsWith("i accuse")) return Accusations.ask(f, p);
        if (t.contains("search your house") || t.contains("search your home")) return Accusations.search(f, p);
        if (t.contains("compensation")) return Accusations.compensate(f, p);
        if (t.contains("vouch for")) return vouch(f, p);
        Tells.Ask ask = t.contains("where were you") ? Tells.Ask.WHERE : t.contains("know anything about") ? Tells.Ask.KNOW
            : t.contains("whose is this") ? Tells.Ask.WHOSE : t.contains("see what happened") ? Tells.Ask.SAW : null;
        boolean press = t.contains("the truth, now") || t.contains("tell me the truth") || t.contains("i know it was you");
        if (ask == null && !press) return null;
        if (stormed(f, p)) return FolkTalk.pick(f.getRandom(), "I'm not talking to you.", "Go away.", "We're done.", "...", "Not now. Not with you.", "Leave me be.");
        Mystery m = caseFor(f, p);
        if (m == null) return Lines.fill(Lines.pick(new Random(), Lines.CONFUSED), "case", "what");
        String said = press ? press(f, p, m) : ask(f, p, m, ask);
        int working = Detective.player(p.getUUID()).getInt("working");
        if (said != null && working > 0 && working != m.id && Detective.get(working) != null && Detective.get(working).status.current()
                && !EvidenceBagItem.sealed(p.getMainHandItem())) {
            said = "If it's " + spoken(m) + " you mean: " + said;          // [crimefix] not the case the player is on: it says which
        }
        Mystery other = press ? null : alsoKnows(f, p, m);
        if (other != null && said != null) said += " " + Lines.fill(FolkTalk.pick(f.getRandom(), "I saw something of {case} too, if that's any use.",
            "There's {case} as well. I saw some of that.", "Ask me about {case} another time. I was there for that too.",
            "And I know a bit about {case}, if you want it.", "That's not the only thing I saw. There's {case}.",
            "I could tell you about {case} too. Show me something from it and I will."), "case", spoken(other));
        return said;
    }

    /** The phrases of the Case group (a question, a press, an accusation, a search, a vouch, the compensation, an apology). */
    static boolean caseWords(String t) {
        return t.contains("sorry i accused") || t.contains("sorry for accusing") || t.contains("i'm accusing you") || t.startsWith("i accuse")
            || t.contains("search your house") || t.contains("search your home") || t.contains("compensation") || t.contains("vouch for")
            || t.contains("where were you") || t.contains("know anything about") || t.contains("whose is this") || t.contains("see what happened")
            || t.contains("the truth, now") || t.contains("tell me the truth") || t.contains("i know it was you");
    }

    /** A sleeper spoken to about a case. */
    static String asleep(VillageFolkEntity f) {
        return FolkTalk.pick(f.getRandom(), "Zzz... mm. Not now. Morning.", "...Hm? No. Sleeping. Ask me in the morning.",
            "*snores, and rolls over*", "Mmf. Whatever it is, it'll keep till daylight.", "...Go away. It's the middle of the night.",
            "Zzz. *mutters something about turnips*", "Not... now. Asleep. Very asleep.");
    }

    /**
     * Which case: the one the evidence in hand is from; else the one this folk has to do with (it saw it, it holds
     * something for it, it was robbed or hurt in it), the one the player is working first among those; else the one the
     * player is working; else the town's latest. (Having done it is no tie: that would give it away.)
     */
    @Nullable
    static Mystery caseFor(VillageFolkEntity f, ServerPlayer p) {
        ItemStack held = p.getMainHandItem();
        if (EvidenceBagItem.sealed(held)) {
            Mystery m = Detective.get(EvidenceBagItem.tag(held).getInt("case"));
            if (m != null) return m;
        }
        UUID village = f.ownerId();
        int working = Detective.player(p.getUUID()).getInt("working");
        Mystery w = working > 0 ? Detective.get(working) : null;
        if (w != null && (!w.status.current() || !w.village.equals(village))) w = null;
        if (village == null) return w;
        if (w != null && knows(f, w)) return w;
        for (Mystery m : Detective.current(village)) if (m.reported && knows(f, m)) return m;
        if (w != null) return w;
        for (Mystery m : Detective.current(village)) if (m.reported) return m;
        return null;
    }

    /** It has to do with the case: saw it, holds a clue to it, or was its victim. */
    static boolean knows(VillageFolkEntity f, Mystery m) {
        if (f.getUUID().equals(m.victim) || m.sighting(f.getUUID()) != null) return true;
        for (Mystery.Clue c : m.clues) if (f.getUUID().equals(c.holder)) return true;
        return false;
    }

    /** Another open case this folk knows something of besides the one asked about (it says so), or null. */
    @Nullable
    static Mystery alsoKnows(VillageFolkEntity f, ServerPlayer p, Mystery asked) {
        UUID village = f.ownerId();
        if (village == null || asked.guilty(f.getUUID())) return null;
        for (Mystery m : Detective.current(village)) {
            if (m.id == asked.id || !m.reported || m.guilty(f.getUUID()) || !knows(f, m) || f.getUUID().equals(m.victim)) continue;
            boolean untold = false;
            for (Mystery.Clue c : m.clues) if (f.getUUID().equals(c.holder) && !c.found) untold = true;
            if (untold) return m;
        }
        return null;
    }

    /** "The bakery till", "Mara's murder": how the case is spoken of. */
    static String spoken(Mystery m) {
        return switch (m.kind) {
            case MURDER -> "what happened to " + m.victimName;
            case ASSAULT -> "the attack on " + m.victimName;
            case PICKPOCKET -> m.victimName + "'s purse";
            default -> "the " + m.kind.word + " at " + m.place;
        };
    }

    static String ask(VillageFolkEntity f, ServerPlayer p, Mystery m, Tells.Ask ask) {
        Random r = new Random(f.getRandom().nextLong());
        m.asked.merge(f.getUUID(), 1, Integer::sum);
        Detective.changed();                                                 // [crimefix] asking doesn't follow the case: the board's Follow does
        String caseWords = spoken(m);
        if (m.guilty(f.getUUID())) {
            List<Tells.Tell> tells = new java.util.ArrayList<>(Tells.light(r, ask, m.secret, m.lootAt != null ? m.loot : ""));
            // Now and then the guilty name a friend for an alibi; the friend, asked, won't bear it out.
            if (ask == Tells.Ask.WHERE && r.nextBoolean()) {
                UUID friendId = m.alibis.containsKey(f.getUUID()) ? m.alibis.get(f.getUUID()) : friendOf(f, m, false);
                if (friendId != null) {
                    m.alibis.put(f.getUUID(), friendId);
                    m.falseAlibis.add(f.getUUID());
                    tells.set(0, new Tells.Tell(Tells.Kind.QUICK, Lines.fill(Lines.pick(r, Lines.FALSE_FRIEND), "friend", nameOf(m, p.serverLevel(), friendId))));
                }
            }
            show(f, p, m, tells);
            Detective.note(m, p, "Asked " + f.displayNameCap() + " " + askWords(ask) + ". " + noteOf(tells), false);
            return Tells.say(tells);
        }
        // What it holds for the case (it saw it; it heard a boast; it bought the goods): told now it is asked.
        if (ask != Tells.Ask.WHERE) {
            // [crimescene] What it has not told yet first: a fence who bought the goods and saw the coin spent tells both, in turn.
            List<Mystery.Clue> held = new java.util.ArrayList<>();
            for (Mystery.Clue c : m.clues) if (f.getUUID().equals(c.holder)) held.add(c);
            held.sort((a, b) -> Boolean.compare(a.found, b.found));
            for (Mystery.Clue c : held) {
                boolean fresh = !c.found;
                Breadcrumbs.found(p.serverLevel(), m, c, p);
                Mystery.Sighting s = m.sighting(f.getUUID());
                if (s != null) s.told = true;
                String said = c.kind.equals("witness") && s != null ? s.recall.describe(new Random(f.getUUID().hashCode() ^ m.id)) : quoteOf(c.text);
                if (s != null && Panic.shakenNow(f, p.serverLevel())) said = Lines.pick(r, Lines.SHAKEN) + " " + said;
                return fresh ? said : said + " " + FolkTalk.pick(f.getRandom(), "I've said all this already.", "Same as I told you before.", "That's all I know.",
                    "I'll tell you again, but it won't change.", "Nothing new. Same story.",
                    "You've heard it. That's what happened.");
            }
        }
        return switch (ask) {
            case WHERE -> alibi(f, p, m, r);
            case KNOW -> Lines.fill(Lines.pick(r, Lines.KNOW_NOTHING), "case", cap(caseWords));
            case WHOSE -> Lines.pick(r, Lines.NEVER_SEEN);
            case SAW -> FolkTalk.pick(f.getRandom(), "I didn't see a thing. Wish I had.", "Nothing. I was " + doing(f, m) + ".",
                "Sorry. I only heard about it after.", "No. And I'd tell you if I had.", "Not a thing. Ask around the " + m.place + ".",
                "I wasn't there. Honestly.");
        };
    }

    /** The innocent's alibi: where it was (true: asleep, away, at work), and who can say so. */
    static String alibi(VillageFolkEntity f, ServerPlayer p, Mystery m, Random r) {
        Facts s = m.suspect(f.getUUID());
        String where = s != null && s.accounted() ? (Math.floorMod(m.time, 24000L) >= 13000 ? "asleep in my own bed" : "out at the far end of the lands")
            : doing(f, m);
        UUID friendId = friendOf(f, m, true);
        String friend = friendId == null ? null : nameOf(m, p.serverLevel(), friendId);
        if (friend == null) return sentence(Lines.fill(Lines.pick(r, Lines.ALIBI_ALONE), "alibi", where));
        m.alibis.put(f.getUUID(), friendId);
        Detective.changed();
        return sentence(Lines.fill(Lines.pick(r, Lines.ALIBI), "alibi", where, "friend", friend));
    }

    /**
     * Somebody it would name as having been with it. The innocent name only who really was: the partner abed with it at
     * night, else whoever stood nearest it at the hour (within sixteen blocks), never one of the culprits; nobody, if it
     * was alone. The guilty name a friend who was in fact elsewhere (and who, asked, won't bear it out).
     */
    @Nullable
    static UUID friendOf(VillageFolkEntity f, Mystery m, boolean honest) {
        UUID partner = f.life().partner();
        Facts s = m.suspect(f.getUUID());
        BlockPos mine = m.stoodAt(f.getUUID());
        if (honest) {
            Facts p = partner == null ? null : m.suspect(partner);
            if (p != null && s != null && s.accounted() && p.accounted() && !m.guilty(partner)) return partner;
            if (mine != null) {
                UUID best = null;
                double bd = 16 * 16 + 1;
                for (Facts o : m.suspects) {
                    if (o.id().equals(f.getUUID()) || m.culprits.contains(o.id())) continue;
                    BlockPos at = m.stoodAt(o.id());
                    if (at == null) continue;
                    double d = at.distSqr(mine);
                    if (d < bd) { bd = d; best = o.id(); }
                }
                return best;
            }
            // A case from before positions were kept: the old way.
            if (p != null && !m.guilty(partner)) return partner;
            for (Facts o : m.suspects) {
                if (o.id().equals(f.getUUID()) || m.culprits.contains(o.id())) continue;
                if (s != null && o.trade().equals(s.trade())) return o.id();
            }
            return null;
        }
        // The guilty: a friend it was not with (far off at the hour), else anybody who wasn't in it.
        UUID any = null;
        if (partner != null && m.suspect(partner) != null && !m.culprits.contains(partner) && far(m, mine, partner)) return partner;
        for (Facts o : m.suspects) {
            if (o.id().equals(f.getUUID()) || m.culprits.contains(o.id())) continue;
            if (any == null) any = o.id();
            if (s != null && o.trade().equals(s.trade()) && far(m, mine, o.id())) return o.id();
        }
        for (Facts o : m.suspects) if (!m.culprits.contains(o.id()) && far(m, mine, o.id())) return o.id();
        return any;
    }

    private static boolean far(Mystery m, @Nullable BlockPos mine, UUID other) {
        BlockPos at = m.stoodAt(other);
        return mine == null || at == null || at.distSqr(mine) > 16 * 16;
    }

    static String nameOf(Mystery m, ServerLevel level, UUID who) {
        Facts s = m.suspect(who);
        return s != null ? s.name() : Mischief.nameOf(level, m.village, who);
    }

    /** "Can you vouch for anybody?": the friend an alibi named, asked. A true one it confirms; a lie it can't. */
    static String vouch(VillageFolkEntity f, ServerPlayer p) {
        UUID village = f.ownerId();
        StringBuilder said = new StringBuilder();
        Random r = new Random(f.getRandom().nextLong());
        if (village != null) for (Mystery m : Detective.current(village)) {
            for (java.util.Map.Entry<UUID, UUID> e : m.alibis.entrySet()) {
                if (!e.getValue().equals(f.getUUID())) continue;
                String who = nameOf(m, p.serverLevel(), e.getKey());
                boolean lie = m.falseAlibis.contains(e.getKey());
                String line = Lines.fill(Lines.pick(r, lie ? Lines.ALIBI_FALSE : Lines.ALIBI_TRUE), "name", who);
                Detective.note(m, p, lie ? who + "'s alibi doesn't hold: " + f.displayNameCap() + " says they weren't together."
                    : f.displayNameCap() + " confirms " + who + "'s alibi.", false);
                if (said.length() > 0) said.append(' ');
                said.append(line);
            }
        }
        if (said.length() == 0) return FolkTalk.pick(f.getRandom(), "Vouch for who? Nobody's said they were with me.", "Nobody's named me, as far as I know.",
            "I've not been anybody's alibi. Yet.", "Who says they were with me?", "Nobody's mentioned me. Should they have?", "Not that I know of.");
        return said.toString();
    }

    /** Where its work had it, in its own words. */
    static String doing(VillageFolkEntity f, Mystery m) {
        AssistantEntity.StationTask t = f.stationTask();
        if (t == null) return "about the town";
        return switch (t) {
            case FARM -> "out in the fields";
            case SMITH, SMELT -> "at the forge";
            case MINE, CAVE -> "down the mine";
            case COOK, BREW -> "in the kitchen";
            case FISH, DIVER, FERRY -> "out on the water";
            case WOOD -> "in the woods";
            case SHOP -> "behind my counter";
            case STORE, HAUL -> "at the stores";
            case GUARD -> "on my rounds";
            case RANCH -> "with the animals";
            case TAILOR -> "at my sewing";
            case HEAL -> "with my patients";
            default -> "at my work";
        };
    }

    /** First letter up, the rest as it stands. */
    static String sentence(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Pressed: the guilty crack, then confess (and name an accomplice); the innocent bristle. */
    static String press(VillageFolkEntity f, ServerPlayer p, Mystery m) {
        Random r = new Random(f.getRandom().nextLong());
        int n = m.pressed.merge(f.getUUID(), 1, Integer::sum);
        Detective.changed();
        if (!m.guilty(f.getUUID())) {
            f.persona().feelFor(p.getUUID(), p.getName().getString(), -2);
            return FolkTalk.pick(f.getRandom(), "I've told you everything. Twice.", "The truth? That is the truth.", "Are you calling me a liar?",
                "I don't know what more you want from me.", "Ask me again and I'll walk off.", "I'm not your culprit. Sorry to disappoint.");
        }
        sweat(p.serverLevel(), f);
        if (m.confessed && f.getUUID().equals(m.accused)) {
            return FolkTalk.pick(f.getRandom(), "I've told you. It was me. What more do you want?", "I said it already. Write it down.",
                "Yes. Still me. That hasn't changed.", "Do you want it in writing? Fine. It was me.", "I confessed. Leave it.", "It was me. Again.");
        }
        boolean asked = m.asked.getOrDefault(f.getUUID(), 0) > 0;
        if (n < 2 && !(asked && n >= 1 && m.weight() >= 2)) {
            Detective.note(m, p, "Pressed " + f.displayNameCap() + ". Starting to crack.", false);
            return Lines.pick(r, Lines.CRACKING) + " " + Lines.pick(r, Lines.SWEAT);
        }
        return confess(p.serverLevel(), f, p, m, r);
    }

    /** It owns up: why, and who else; the case has its suspect. */
    static String confess(ServerLevel level, VillageFolkEntity f, @Nullable ServerPlayer p, Mystery m, Random r) {
        m.confessed = true;
        String said = Lines.fill(Lines.pick(r, Lines.CONFESS), "why", m.motive.owned);
        int me = m.culprits.indexOf(f.getUUID());
        if (m.culprits.size() > 1) {
            String other = m.culpritNames.get(me == 0 ? 1 : 0);
            said += " " + Lines.fill(Lines.pick(r, Lines.BLAME), "other", other);
        }
        UUID main = me == 0 ? f.getUUID() : m.culprits.get(0);
        Casework.name(level, m, f.getUUID(), f.displayNameCap(), p == null ? null : p.getUUID());
        Detective.note(m, p, f.displayNameCap() + " confessed" + (m.culprits.size() > 1 ? ", and named " + m.culpritNames.get(me == 0 ? 1 : 0) : "") + ".", p == null);
        if (p != null) {
            m.followers.add(p.getUUID());
            CrimeBoard.solvedBy(m, p);
        }
        Detective.changed();
        return said;
    }

    /** The tells, seen: a bead of sweat, eyes away from the player, a look towards the loot. */
    static void show(VillageFolkEntity f, ServerPlayer p, Mystery m, List<Tells.Tell> tells) {
        for (Tells.Tell t : tells) {
            switch (t.kind()) {
                case SWEAT -> sweat(p.serverLevel(), f);
                case GLANCE -> {
                    if (m.lootAt != null) LOOKS.put(f.getUUID(), new Look(Vec3.atCenterOf(m.lootAt), f.tickCount + 50));
                }
                case EYES -> {
                    Vec3 away = f.position().add(f.position().subtract(p.position()).normalize().scale(4)).add(0, -0.5, 0);
                    LOOKS.put(f.getUUID(), new Look(away, f.tickCount + 50));
                }
                default -> FolkAction.mark(f, FolkAction.Mark.SWEAT);
            }
        }
    }

    static void sweat(ServerLevel level, VillageFolkEntity f) {
        FolkAction.mark(f, FolkAction.Mark.SWEAT);
        level.sendParticles(ParticleTypes.SPLASH, f.getX(), f.getEyeY() + 0.25, f.getZ(), 8, 0.2, 0.1, 0.2, 0.05);
    }

    static String askWords(Tells.Ask a) {
        return switch (a) {
            case WHERE -> "where they were";
            case KNOW -> "what they knew";
            case WHOSE -> "about the evidence";
            case SAW -> "what they saw";
        };
    }

    static String noteOf(List<Tells.Tell> tells) {
        StringBuilder sb = new StringBuilder();
        for (Tells.Tell t : tells) {
            String w = switch (t.kind()) {
                case SLIP -> "Mentioned something nobody had told them.";
                case QUICK -> "Alibi came out too fast and too neat.";
                case DODGE -> "Changed the subject.";
                case GLANCE -> "Kept glancing off somewhere.";
                case EYES -> "Wouldn't meet my eye.";
                case SWEAT -> "Sweating.";
            };
            if (sb.length() > 0) sb.append(' ');
            sb.append(w);
        }
        return sb.toString();
    }

    static String quoteOf(String clueText) {
        int i = clueText.indexOf('"');
        return i >= 0 ? clueText.substring(i).replace("\"", "") : clueText;
    }

    static boolean stormed(VillageFolkEntity f, ServerPlayer p) {
        Object[] s = STORMED.get(f.getUUID());
        return s != null && p.getUUID().equals(s[0]) && f.tickCount < (Integer) s[1];
    }

    // ------------------------------------------------------------------ the folk's part (Detective's hold)

    @Nullable
    static String hold(VillageFolkEntity f, ServerLevel level) {
        Look l = LOOKS.get(f.getUUID());
        if (l != null) {
            if (f.tickCount > l.until()) LOOKS.remove(f.getUUID());
            else {
                f.getLookControl().setLookAt(l.at().x, l.at().y, l.at().z, 40F, 40F);
                return "fidgeting";
            }
        }
        Object[] s = STORMED.get(f.getUUID());
        if (s != null && f.tickCount < (Integer) s[1] - 400 && s.length > 2 && s[2] instanceof BlockPos to) {
            if (f.blockPosition().distSqr(to) > 4) {
                if (f.getNavigation().isDone()) f.walkTo(to, 1.0);
                return "storming off";
            }
        }
        return null;
    }

    static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
