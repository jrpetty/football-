package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.StorehouseBlock;
import com.jrpetty.mcassistant.block.StorehouseBlockEntity;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Belonging;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Careers;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.Influence;
import com.jrpetty.mcassistant.entity.JobAdverts;
import com.jrpetty.mcassistant.entity.JobCards;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MayorDesk;
import com.jrpetty.mcassistant.entity.Newcomer;
import com.jrpetty.mcassistant.entity.PayTerms;
import com.jrpetty.mcassistant.entity.PlayerAway;
import com.jrpetty.mcassistant.entity.PlayerFarms;
import com.jrpetty.mcassistant.entity.PlayerHiring;
import com.jrpetty.mcassistant.entity.PlayerJobs;
import com.jrpetty.mcassistant.entity.PlayerLeader;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Provenance;
import com.jrpetty.mcassistant.entity.ShiftRole;
import com.jrpetty.mcassistant.entity.Shifts;
import com.jrpetty.mcassistant.entity.Standing;
import com.jrpetty.mcassistant.entity.TownLife;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkLife;
import com.jrpetty.mcassistant.entity.WorkShifts;
import com.jrpetty.mcassistant.entity.WorkWay;
import com.jrpetty.mcassistant.entity.WorkWorth;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.WorkMath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * [belong94] A player joining a town that is there already, and being somebody in it.
 *
 * <ul>
 * <li><b>be01</b>: a player who has told the town their name is called by it, out loud and in the chronicle.</li>
 * <li><b>be02</b>: meeting more folk never lowers what the town thinks of you; making an enemy does.</li>
 * <li><b>be03</b>: signing the book: somebody says so, others come over, and the player is known at once.</li>
 * <li><b>be04</b>: back again and not on the book: asked if they're stopping, once a day, three times in all.</li>
 * <li><b>be05</b>: out of the game: what was earned doesn't fade, the office isn't held against them, and the news is kept.</li>
 * <li><b>be06</b>: a street named after a player, once, and told.</li>
 * <li><b>be07</b>: out in the wild, the nearest town and the way to it, first on the page.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BelongGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 77000;

    private record Town(UUID id, Villages.Village v, BlockPos heart, StorehouseBlockEntity store, List<VillageFolkEntity> folk) {}

    private static Town town(GameTestHelper helper, int x, int n) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        Shifts.resetForTests();
        WorkShifts.resetForTests();
        PlayerFarms.resetForTests();
        PlayerHiring.resetForTests();
        level.setDayTime(2000L);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a village");
        first.ensurePersona();
        folk.add(first);
        UUID id = first.ownerId();
        for (int i = 1; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.south(2 + (i % 5)).east(i / 5), 0.0F);
            helper.assertTrue(f != null && id.equals(f.ownerId()), "folk " + i);
            f.ensurePersona();
            f.setJob(StationTask.NONE);
            folk.add(f);
        }
        StorehouseBlockEntity store = storehouse(helper, level, heart, 8, 8);
        for (BlockPos p : Villages.storeChests(level, id)) {
            if (level.getBlockEntity(p) instanceof ChestBlockEntity c && c != (Object) store) {
                c.clearContent();
                level.removeBlock(p, false);
            }
        }
        Villages.forgetStores(id);
        Villages.ageForTests(id, Villages.Age.IRON);
        Ledger.addCoins(id, 400);
        return new Town(id, Villages.get(id), heart, store, folk);
    }

    private static StorehouseBlockEntity storehouse(GameTestHelper helper, ServerLevel level, BlockPos heart, int dx, int dz) {
        BlockPos origin = Kit.surface(level, heart.getX() + dx, heart.getZ() + dz);
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-1, 0, -1), origin.offset(3, 4, 3))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        net.minecraft.world.level.block.state.BlockState unit = StorehouseBlock.loose();
        StorehouseBlock.hintFront(Direction.SOUTH);
        try {
            for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) level.setBlock(origin.offset(x, y, z), unit, 3);
        } finally {
            StorehouseBlock.hintFront(null);
        }
        BlockPos door = origin.offset(StorehouseBlock.doorOffset(Direction.SOUTH));
        helper.assertTrue(level.getBlockEntity(door) instanceof StorehouseBlockEntity s && s.isStore(), "a storehouse stands");
        return (StorehouseBlockEntity) level.getBlockEntity(door);
    }

    private static void fill(UUID id, StorehouseBlockEntity store, ItemStack... goods) {
        for (ItemStack g : goods) {
            ItemStack left = g.copy();
            while (!left.isEmpty()) {
                int slot = -1;
                for (int i = 0; i < store.getContainerSize(); i++) if (store.getItem(i).isEmpty()) { slot = i; break; }
                if (slot < 0) break;
                store.setItem(slot, left.split(left.getMaxStackSize()));
            }
        }
        store.setChanged();
        Villages.forgetStock();
        Villages.forgetStores(id);
        com.jrpetty.mcassistant.entity.Budget.forget(id);
    }

    private static ServerPlayer player(GameTestHelper helper, Town t, BlockPos at, int coins) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.getAbilities().instabuild = false;
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        p.getInventory().clearContent();
        if (coins > 0) p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), coins));
        for (VillageFolkEntity f : t.folk()) f.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 60);
        Standing.stir(t.id(), p.getUUID());
        return p;
    }

    private static int carried(ServerPlayer p, Predicate<ItemStack> what) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && what.test(s)) n += s.getCount();
        return n;
    }

    private static int coins(ServerPlayer p) {
        return carried(p, s -> s.is(McAssistantMod.VILLAGE_COIN.get()));
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static boolean pageHas(CompoundTag page, String t, String text) {
        ListTag bl = page.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < bl.size(); i++) {
            CompoundTag b = bl.getCompound(i);
            if (!b.getString("t").equals(t)) continue;
            String s = b.getString("text") + b.getString("title") + b.getString("l");
            if (s.contains(text)) return true;
        }
        return false;
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be01_called_by_name")
    public static void be01_called_by_name(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8902000, 3);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = player(helper, t, t.heart(), 0);
            String user = p.getGameProfile().getName();
            Belonging.resetAllForTests();                              // (every test's player has the one username: another test had given it a name)
            Belonging.register(p, t.v());
            String before = Belonging.asKnown("Morning, " + user + "!", false);
            String said = Belonging.setIdentity(p, "Jane", "Miller", "", 30, "", "");
            String loud = Belonging.asKnown("Morning, " + user + "! That's " + user + "'s, not " + user + "x.", false);
            Villages.tell(t.id(), day(level), user + " did a thing");
            List<Chronicle.Entry> l = Chronicle.of(t.id());
            String last = l.isEmpty() ? "" : l.get(l.size() - 1).text();
            Kit.log("[VT] be01 '" + said + "' | before '" + before + "' | '" + loud + "' | chronicle '" + last + "'");
            Belonging.resetForTests(p.getUUID());
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(before.contains(user), "no name given yet: the username");
            helper.assertTrue(loud.equals("Morning, Jane! That's Jane's, not " + user + "x."), "by the first name out loud, whole words only: " + loud);
            helper.assertTrue(last.equals("Jane Miller did a thing"), "by the whole name in the chronicle: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be02_never_the_worse")
    public static void be02_never_the_worse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8906000, 14);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.teleportTo(t.heart().getX() + 0.5, t.heart().getY(), t.heart().getZ() + 0.5);
            String me = p.getGameProfile().getName();
            for (int i = 0; i < 5; i++) t.folk().get(i).persona().feelFor(p.getUUID(), me, 90);
            Standing.stir(t.id(), p.getUUID());
            Standing.View hero = Standing.of(t.id(), p.getUUID(), level.getGameTime());
            for (int i = 5; i < 13; i++) t.folk().get(i).persona().feelFor(p.getUUID(), me, 2);     // eight who have only said hello
            Standing.stir(t.id(), p.getUUID());
            Standing.View met = Standing.of(t.id(), p.getUUID(), level.getGameTime());
            for (int i = 9; i < 14; i++) t.folk().get(i).persona().feelFor(p.getUUID(), me, -100);   // and five made enemies of
            Standing.stir(t.id(), p.getUUID());
            Standing.View hated = Standing.of(t.id(), p.getUUID(), level.getGameTime());
            Kit.log("[VT] be02 " + hero.title() + " " + hero.score() + " -> " + met.title() + " " + met.score() + " -> " + hated.title() + " " + hated.score());
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(hero.title() == Standing.Title.HERO, "five who think the world of them: a hero, " + hero.title());
            helper.assertTrue(met.title() == Standing.Title.HERO && met.score() >= hero.score(), "and still one after meeting eight more: " + met.title() + " " + met.score());
            helper.assertTrue(hated.score() < met.score() && !hated.title().atLeast(Standing.Title.HERO), "enemies count: " + hated.title() + " " + hated.score());
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be03_taken_in")
    public static void be03_taken_in(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8910000, 6);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.teleportTo(t.heart().getX() + 0.5, t.heart().getY(), t.heart().getZ() + 0.5);
            int before = Standing.of(t.id(), p.getUUID(), level.getGameTime()).knownBy();
            String said = Belonging.register(p, t.v());
            Standing.View now = Standing.of(t.id(), p.getUUID(), level.getGameTime());
            int contacts = 0;
            for (VillageFolkEntity f : t.folk()) if (com.jrpetty.mcassistant.entity.Witness.contact(f, p.getUUID())) contacts++;
            Kit.log("[VT] be03 '" + said + "' known by " + before + " -> " + now.knownBy() + ", contacts " + contacts + ", score " + now.score());
            Belonging.resetForTests(p.getUUID());
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(before == 0 && now.knownBy() >= 3, "a few came over to say hello: known by " + now.knownBy());
            helper.assertTrue(contacts >= 3, "and they know the player for themselves: " + contacts);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be04_stopping_then")
    public static void be04_stopping_then(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8914000, 3);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = player(helper, t, t.heart(), 0);
            boolean first = Newcomer.visiting(p, t.id());                   // the arrival card's visit: not asked
            Belonging.markArrivedForTests(p.getUUID(), t.id());
            int asked = 0;
            boolean twice = false;
            for (int i = 0; i < 5; i++) {
                level.setDayTime(level.getDayTime() + 24000L);
                if (Newcomer.visiting(p, t.id())) asked++;
                twice |= Newcomer.visiting(p, t.id());
            }
            Kit.log("[VT] be04 first visit " + first + "; asked " + asked + " times over five days; twice in a day " + twice);
            Belonging.resetForTests(p.getUUID());
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(!first && asked == 3 && !twice, "asked three times in all, once a day: " + asked);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be05_out_of_the_game")
    public static void be05_out_of_the_game(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8918000, 6);
        helper.runAtTickTime(5, () -> {
            level.setDayTime(50 * 24000L + 2000L);
            ServerPlayer p = player(helper, t, t.heart(), 0);
            Belonging.register(p, t.v());
            Influence.workedForTests(level, t.id(), p.getUUID(), 10);
            Influence.seenForTests(t.id(), p.getUUID(), day(level));
            double had = Influence.earnedForTests(t.id(), p.getUUID(), "workdays", day(level));
            String made = PlayerLeader.appointByAdmin(level, t.v(), p);
            int appr0 = PlayerLeader.approvalOf(t.id());
            PlayerAway.leftForTests(p, day(level));
            double off = Influence.earnedForTests(t.id(), p.getUUID(), "workdays", day(level) + 10);
            boolean stood = PlayerAway.stoodInForTests(t.id(), day(level) + 10), late = PlayerAway.stoodInForTests(t.id(), day(level) + 40);
            for (int i = 1; i <= 10; i++) MayorDesk.morningForTests(level, t.v(), day(level) + i);
            int appr1 = PlayerLeader.approvalOf(t.id());
            PlayerAway.tellForTests(p.getUUID(), "Something happened.");
            int kept = PlayerAway.lettersForTests(p.getUUID());
            PlayerAway.backForTests(p, day(level) + 10);
            double back = Influence.earnedForTests(t.id(), p.getUUID(), "workdays", day(level) + 10);
            double gone = Influence.earnedForTests(t.id(), p.getUUID(), "workdays", day(level) + 20);        // in the game, and nowhere near the town
            Kit.log("[VT] be05 '" + made + "' work " + had + " -> off ten days " + off + " -> back " + back + " -> ten more in the game, away " + gone
                + "; approval " + appr0 + " -> " + appr1 + "; stood in " + stood + " after forty " + late + "; letters " + kept + " -> " + PlayerAway.lettersForTests(p.getUUID()));
            Belonging.resetForTests(p.getUUID());
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(had >= 10 && off == had && back == had, "nothing fades while logged off: " + had + " " + off + " " + back);
            helper.assertTrue(gone < back, "it does for one who is in the game and stays away: " + gone);
            helper.assertTrue(stood && !late, "the steward stands in, for a fortnight");
            helper.assertTrue(appr1 == appr0, "nothing held against them: " + appr0 + " -> " + appr1);
            helper.assertTrue(kept == 1 && PlayerAway.lettersForTests(p.getUUID()) == 0, "the news kept, and told once");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be06_a_street_of_your_own")
    public static void be06_a_street_of_your_own(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8922000, 3);
        helper.runAtTickTime(5, () -> {
            java.util.UUID me = java.util.UUID.randomUUID();
            String street = TownLife.honourForTests(level, t.v(), me, "Jane Miller");
            String again = TownLife.honourForTests(level, t.v(), me, "Jane Miller");
            String other = TownLife.honourForTests(level, t.v(), java.util.UUID.randomUUID(), "Bob");
            Kit.log("[VT] be06 " + street + ", again " + again + ", another's " + other + "; on the books " + TownLife.streetOf(t.id(), me));
            helper.assertTrue(street != null && street.startsWith("Miller "), "a street of theirs: " + street);
            helper.assertTrue(again == null && street.equals(TownLife.streetOf(t.id(), me)), "one each");
            helper.assertTrue(other != null && other.startsWith("Bob "), "and another for the next: " + other);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be07_the_way_to_town")
    public static void be07_the_way_to_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8926000, 3);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            BlockPos out = Kit.surface(level, t.heart().getX() - 480, t.heart().getZ());
            p.teleportTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
            Villages.Village v = Newcomer.nearest(p);
            String way = v == null ? "" : Newcomer.wayForTests(p, v);
            PlayerLife.open(p, "life", null);
            String page = PlayerLife.pageForTests(p).toString();
            Kit.log("[VT] be07 nearest " + (v == null ? "none" : Villages.name(v.id())) + " " + way);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(v != null && way.contains("480 blocks") && way.contains("east"), "the nearest town and the way: " + way);
            helper.assertTrue(page.contains("totown") && page.contains(Villages.name(v.id())), "on the page out in the wild");
            helper.succeed();
        });
    }
}
