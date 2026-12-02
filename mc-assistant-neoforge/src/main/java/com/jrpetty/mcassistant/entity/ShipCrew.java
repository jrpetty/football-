package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [harbour] A ship's company: her captain, her hands and (on a brig or a merchantman) her cook. They are seafarers
 * (Visitors.Kind.SEAFARER): signed on at her home port, paid out of her earnings, never on any town's roll, dressed in a coat
 * of her colours. They live aboard: the captain on the quarterdeck by the wheel, the cook in the galley, the hands about the
 * deck and the hatch, and they sail with her, standing where they stood when she cast off. They come aboard when she is first
 * manned (out of the harbour office, by the gangplank) and go with her when she goes; they are never moved anywhere in sight.
 *
 * <p>A player can sign on too (the job board's sailor's, captain's and cook's cards: JobCards).
 */
public final class ShipCrew {

    private ShipCrew() {}

    static final String PREFIX = "crew:";

    private static final String[] FIRST = { "Jack", "Tom", "Will", "Ned", "Harry", "Kit", "Abel", "Silas", "Josiah", "Ben", "Matt", "Sam",
        "Nell", "Bess", "Meg", "Kate", "Moll", "Ann" };
    private static final String[] LAST = { "Hawser", "Bowline", "Penhallow", "Tregear", "Shotton", "Fairweather", "Gosling", "Marlow", "Trevenna",
        "Pascoe", "Kettle", "Lamb", "Rowe", "Starling" };

    /** Her company's posts: the captain's, the cook's, then the hands'. */
    static List<String> posts(ShipClass k) {
        List<String> out = new ArrayList<>();
        out.add("captain");
        if (k.cook) out.add("cook");
        int hands = Math.min(k.crew - out.size(), 4);
        for (int i = 0; i < hands; i++) out.add("sailor");
        return out;
    }

    /** Where a post stands aboard (her frame). */
    static int[] post(Ships.Ship s, String role, int i) {
        ShipDesign.Plan p = s.plan();
        int[] deck = p.stands.getOrDefault("deck", new int[]{ p.gangway[0], 0, p.mainDeck + 1 });
        return switch (role) {
            case "captain" -> p.stands.getOrDefault("quarterdeck", new int[]{ p.wheel[0] - 1, 0, p.wheel[2] });
            case "cook" -> p.stands.getOrDefault("galley", deck);
            default -> new int[]{ deck[0] + (i % 2 == 0 ? 2 : -2) + i / 2, (i % 2 == 0 ? 1 : -1) * Math.max(0, p.half - 2), deck[2] };
        };
    }

    /** Her company, those about now. */
    static List<VillageFolkEntity> about(ServerLevel level, Ships.Ship s) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (UUID u : s.crew) if (level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive()) out.add(f);
        return out;
    }

    /** A hand of hers (to land a catch), or null. */
    @Nullable
    static VillageFolkEntity hand(ServerLevel level, Ships.Ship s) {
        List<VillageFolkEntity> a = about(level, s);
        return a.isEmpty() ? null : a.get(a.size() - 1);
    }

    /** [Ships.moored] Her company kept: any short (a new ship, or one lost ashore) signed on and come aboard, unseen or from the office. */
    static void keep(ServerLevel level, Villages.Village v, Ships.Ship s) {
        if (!s.home.equals(s.port)) return;                                    // she ships new hands only at home
        List<VillageFolkEntity> have = about(level, s);
        s.crew.removeIf(u -> !(level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive()));
        List<String> posts = posts(s.kind);
        if (have.size() >= posts.size()) return;
        String role = posts.get(have.size());
        int[] at = post(s, role, have.size());
        BlockPos aboard = Ships.place(s, at[0], at[1], at[2]);
        BlockPos from = aboard;
        if (Blink.seenAt(level, aboard.getX(), aboard.getZ(), 0)) {
            // In sight: the new hand comes out of the harbour office and walks aboard.
            OfficeDoor office = OfficeDoor.of(s.home);
            if (office == null) return;
            from = office.door;
        }
        VillageFolkEntity f = spawn(level, s, from, role);
        if (f != null) s.crew.add(f.getUUID());
        Ships.dirty();
    }

    /** The harbour office's door, where new hands come out from. */
    private record OfficeDoor(BlockPos door) {
        @Nullable
        static OfficeDoor of(UUID town) {
            com.jrpetty.mcassistant.village.Ledger.Building b = Villages.builtStructure(town, Harbours.OFFICE);
            return b == null ? null : new OfficeDoor(b.anchor().above());
        }
    }

    /** Her company put aboard her where they stand (a ship coming in out of sight of land: they were aboard all the way). */
    static void spawnAboard(ServerLevel level, Ships.Ship s, @Nullable ShipEntity e) {
        discard(level, s);
        List<String> posts = posts(s.kind);
        for (int i = 0; i < posts.size(); i++) {
            int[] at = post(s, posts.get(i), i);
            BlockPos p;
            if (e != null) {
                double h = Math.toRadians(e.heading());
                double u = at[0] - 0.5 + 0.5, w = at[1];
                double x = e.getX() + u * Math.cos(h) - w * Math.sin(h), z = e.getZ() + u * Math.sin(h) + w * Math.cos(h);
                p = BlockPos.containing(x, e.getY() + at[2], z);
            } else {
                p = Ships.place(s, at[0], at[1], at[2]);
            }
            VillageFolkEntity f = spawn(level, s, p, posts.get(i));
            if (f == null) continue;
            s.crew.add(f.getUUID());
            if (e != null) e.board(f);
        }
        Ships.dirty();
    }

    /** Her company gone with her (out of sight). */
    static void discard(ServerLevel level, Ships.Ship s) {
        for (UUID u : s.crew) {
            Entity e = level.getEntity(u);
            if (e != null) {
                e.stopRiding();
                e.discard();
            }
        }
        s.crew.clear();
        Ships.dirty();
    }

    /** All hands aboard to cast off: they are aboard already (they live aboard); any ashore is called back. */
    static void allAboard(ServerLevel level, Ships.Ship s) {
        for (VillageFolkEntity f : about(level, s)) {
            if (!Ships.onBoard(level, s, f)) FolkTalk.speak(f, "Coming aboard!");
        }
    }

    static VillageFolkEntity spawn(ServerLevel level, Ships.Ship s, BlockPos at, String role) {
        VillageFolkEntity f = McAssistantMod.VILLAGE_FOLK.get().create(level);
        if (f == null) return null;
        RandomSource r = level.getRandom();
        long day = level.getDayTime() / 24000L;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360.0F, 0.0F);
        String name = FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)];
        f.rename(name + " (" + (role.equals("captain") ? "captain" : role.equals("cook") ? "ship's cook" : "able seaman") + ")");
        f.addTag(Visitors.TAG);
        f.setPersistenceRequired();
        f.life().roll(r, null, null);
        f.persona().roll(r, f.life(), AssistantEntity.StationTask.NONE, day, "of the company of " + s.name + ", out of " + Villages.name(s.home));
        f.setItemSlot(EquipmentSlot.CHEST, ForeignShips.dyed(Items.LEATHER_CHESTPLATE, s.colour.getTextureDiffuseColor()));
        if (role.equals("captain")) f.setItemSlot(EquipmentSlot.HEAD, ForeignShips.dyed(Items.LEATHER_HELMET, 0x1D2440));
        f.setDropChance(EquipmentSlot.CHEST, 0.0F);
        f.setDropChance(EquipmentSlot.HEAD, 0.0F);
        Visitors.Visit vis = new Visitors.Visit();
        vis.kind = Visitors.Kind.SEAFARER;
        vis.town = s.port == null ? s.home : s.port;
        vis.edge = at.immutable();
        vis.name = name;
        vis.arrived = day;
        vis.leave = Long.MAX_VALUE / 4;
        vis.stage = "stay";
        vis.told = true;
        vis.wares = PREFIX + s.id + ":" + role;
        vis.seen = level.getGameTime();
        Visitors.save(f, vis);
        level.addFreshEntity(f);
        return f;
    }

    // ------------------------------------------------------------------ their day (Seafarers hands them over)

    static boolean is(Visitors.Visit vis) {
        return vis.wares != null && vis.wares.startsWith(PREFIX);
    }

    @Nullable
    static Ships.Ship shipOf(ServerLevel level, Visitors.Visit vis) {
        String[] p = vis.wares.substring(PREFIX.length()).split(":");
        try {
            return Ships.get(level, UUID.fromString(p[0]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String role(Visitors.Visit vis) {
        String[] p = vis.wares.substring(PREFIX.length()).split(":");
        return p.length > 1 ? p[1] : "sailor";
    }

    /** Their day: at their posts aboard while she is moored; still while she sails. True (let go) only if she is gone from the books. */
    static boolean stay(ServerLevel level, Villages.Village town, VillageFolkEntity f, Visitors.Visit vis, long day, long t) {
        vis.seen = level.getGameTime();
        Ships.Ship s = shipOf(level, vis);
        if (s == null || s.state == Ships.State.WRECKED || !s.crew.contains(f.getUUID())) {
            f.discard();
            return false;
        }
        if (f.isPassenger() || !s.blocks()) return false;
        if (Docks.carrying(f.getUUID())) return false;                       // [harbour] working her cargo for want of the town's dockers
        int i = s.crew.indexOf(f.getUUID());
        String role = role(vis);
        int[] at = post(s, role, Math.max(0, i - (s.kind.cook ? 2 : 1)));
        BlockPos spot = Ships.place(s, at[0], at[1], at[2]);
        Visitors.walk(f, level, spot, 1.5, 0.5D, vis.walk);
        long now = level.getGameTime();
        if (now - vis.lastSaid > 1400L && t < 12500L && f.getRandom().nextInt(3) == 0) {
            vis.lastSaid = now;
            FolkTalk.speak(f, line(f.getRandom(), role, s));
        }
        return false;
    }

    /** What they say about the deck: dry, and in their trade's words. */
    static String line(RandomSource r, String role, Ships.Ship s) {
        String port = s.dest == null ? "wherever the owners say" : Villages.name(s.dest);
        return switch (role) {
            case "captain" -> FolkTalk.pick(r, "Glass is steady. We sail for " + port + " when she's loaded.",
                "She answers the helm like a lady. Most days.", "Mind the paint. It cost more than you.",
                "Cargo in, cargo out. The sea doesn't care which.", "If you're not crew, you're ballast. Ballast keeps out of the way.",
                "Fair wind for " + port + ", if it holds. It won't.", "Every plank of her is accounted for. Every plank.");
            case "cook" -> FolkTalk.pick(r, "Salt beef again. Nobody's died of it yet.", "The galley fire stays lit, storm or no storm.",
                "Biscuit's fresh. Fresh for biscuit.", "You want soup, you bring your own bowl.", "Hard tack keeps. That's the best I'll say for it.",
                "Fish on Fridays. And Thursdays. And most days.");
            default -> FolkTalk.pick(r, "Coil that down, would you? No, the other way.", "She's tight. Not a drop in the hold.",
                "Hands to the capstan in an hour.", "Another day, another knot.", "Seen worse weather. Seen better pay.",
                "Don't whistle aboard. Brings the wind. The wrong one.", "The hold's dry. The crew isn't.");
        };
    }

    /** The top of their card. */
    static String doing(ServerLevel level, Visitors.Visit vis) {
        Ships.Ship s = shipOf(level, vis);
        String name = s == null ? "her ship" : s.name;
        return switch (role(vis)) {
            case "captain" -> "In command of " + name;
            case "cook" -> "Cook aboard " + name;
            default -> "An able seaman aboard " + name;
        };
    }

    /** Their card's lines: her name, her kind, where she sails. */
    static String card(ServerLevel level, Visitors.Visit vis) {
        Ships.Ship s = shipOf(level, vis);
        if (s == null) return "Of a ship's company.";
        return "Ship: " + s.name + " (" + s.kind.label + ", of " + Villages.name(s.home) + ")\n" + Ships.doing(level, s);
    }

    /** What they say when spoken to. */
    static String talk(ServerLevel level, VillageFolkEntity f, Player p, Visitors.Visit vis) {
        Ships.Ship s = shipOf(level, vis);
        if (s == null) return "Between ships, as it happens.";
        return line(f.getRandom(), role(vis), s);
    }
}
