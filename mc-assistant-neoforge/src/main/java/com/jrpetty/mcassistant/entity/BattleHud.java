package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.net.BattleHudPayload;
import com.jrpetty.mcassistant.village.BattleModel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] The war HUD's numbers, on the server: for every fight going on (a campaign's armies out, a siege's works, or
 * companies facing each other), both sides as they stand, sent a few times a second to the players near it (within
 * {@link #RANGE} blocks of its middle, or inside either town while it is at war), and a word to hide it to a player who
 * has left.
 *
 * <p>Each side: its army's name and town, its colour and crest (its banner), its commander (name, character, and the
 * folk's id so the client can draw its face), its men mustered and on their feet, its killed, wounded and taken (counted
 * off the fighters themselves, so they are the casualties the battle has really had), its worth in coin (each man's keep,
 * what he wears and carries at the town's prices, its engines), its morale and whether it is steady, wavering or running,
 * and its siege works. Then the fight's objective and how it stands ("Siege of Alderton: day 3, east wall breached 40%",
 * "Field battle at Hartford Field"), how long it has gone on, a besieged town's food in days, and the latest of both
 * sides' news.
 *
 * <p>Its cost: nothing with no fight; with one, a look at its fighters and the players near it every quarter second, the
 * worth reckoned every two seconds.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class BattleHud {

    private BattleHud() {}

    /** How near a fight a player must be to see its HUD (blocks). */
    public static final double RANGE = 160.0;
    /** How often (ticks) it is sent. */
    static final int EVERY = 5;

    /** When each fight was first seen (game time), and its sides' strength then. */
    private static final Map<String, Long> SINCE = new ConcurrentHashMap<>();
    private static final Map<String, int[]> MUSTERED = new ConcurrentHashMap<>();
    private static final Map<UUID, int[]> WORTH = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> WORTH_AT = new ConcurrentHashMap<>();
    /** The players shown a HUD at the last send (a word to hide it goes to those no longer near). */
    private static final Set<UUID> SHOWN = ConcurrentHashMap.newKeySet();

    public static void resetForTests() {
        SINCE.clear();
        MUSTERED.clear();
        WORTH.clear();
        WORTH_AT.clear();
        SHOWN.clear();
    }

    /** A fight: its two towns (the first the one that took the field), its armies (either may be missing), its middle. */
    public record Fight(UUID a, UUID b, @Nullable Armies.Army armyA, @Nullable Armies.Army armyB, BlockPos centre, @Nullable Campaigns.Campaign campaign) {
        String key() { return Ledger.pair(a, b); }
    }

    /** Every fight going on in this level. */
    public static List<Fight> fights(ServerLevel level) {
        Map<String, Fight> out = new LinkedHashMap<>();
        for (Campaigns.Campaign c : Campaigns.active()) {
            Villages.Village v = c.town(0);
            if (v == null || !v.dim().equals(level.dimension())) continue;
            if (c.armies[0] == null && c.armies[1] == null) continue;
            if (c.stage == Campaigns.Stage.NOTICE || c.stage == Campaigns.Stage.DONE) continue;
            out.put(Ledger.pair(c.a, c.b), new Fight(c.a, c.b, c.armies[0], c.armies[1], centre(level, c), c));
        }
        // Companies facing each other with no campaign over them (staged, or a skirmish).
        for (Companies.Company co : Companies.all()) {
            Armies.Army a = Companies.army(co);
            if (a == null) continue;
            String key = Ledger.pair(a.town, a.enemy);
            if (out.containsKey(key)) continue;
            Villages.Village v = Villages.get(a.town);
            if (v == null || !v.dim().equals(level.dimension())) continue;
            Armies.Army other = null;
            for (Companies.Company o : Companies.of(a.enemy)) { other = Companies.army(o); if (other != null) break; }
            out.put(key, new Fight(a.town, a.enemy, a, other, BlockPos.containing(co.x, 64, co.z), null));
        }
        return new ArrayList<>(out.values());
    }

    /** Where a campaign's fight is: the battle's field, the siege's camp, the column's head. */
    static BlockPos centre(ServerLevel level, Campaigns.Campaign c) {
        if (c.battle != null) return c.battle.centre;
        if (c.stage == Campaigns.Stage.SIEGE_CAMP || c.stage == Campaigns.Stage.ASSAULT || c.stage == Campaigns.Stage.PACK) return c.gate != null ? c.gate : c.head(0);
        if (c.armies[0] != null && !c.ways.get(0).isEmpty()) return c.head(0);
        Villages.Village v = c.town(0);
        return v == null ? BlockPos.ZERO : v.centre();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        long tick = event.getServer().getTickCount();
        if (tick % EVERY != 0) return;
        com.jrpetty.mcassistant.Guard.run("battle hud", () -> {
            ServerLevel ow = event.getServer().overworld();
            PastWars.today(ow.getDayTime() / 24000L);
            WarCommand.tick(ow.getGameTime());
            Set<UUID> now = new HashSet<>();
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (level.players().isEmpty()) continue;
                List<Fight> fs = fights(level);
                if (fs.isEmpty()) continue;
                for (ServerPlayer p : level.players()) {
                    Fight f = nearest(level, p, fs);
                    if (f == null) continue;
                    CompoundTag st = state(level, f);
                    st.put("bar", WarBar.page(level, p));                // [warcommand] the war bar's options, for this player
                    PacketDistributor.sendToPlayer(p, new BattleHudPayload(st));
                    now.add(p.getUUID());
                }
            }
            for (UUID id : SHOWN) {
                if (now.contains(id)) continue;
                ServerPlayer p = event.getServer().getPlayerList().getPlayer(id);
                if (p != null) PacketDistributor.sendToPlayer(p, new BattleHudPayload(new CompoundTag()));
            }
            SHOWN.clear();
            SHOWN.addAll(now);
        });
    }

    /** The fight this player is near (in range of its middle, or inside either town at war), the nearest; else null. */
    @Nullable
    public static Fight nearest(ServerLevel level, ServerPlayer p, List<Fight> fs) {
        Fight best = null;
        double bd = Double.MAX_VALUE;
        Villages.Village in = Villages.nearest(level, p.blockPosition(), Villages.VILLAGE_RANGE);
        for (Fight f : fs) {
            double dx = f.centre.getX() + 0.5 - p.getX(), dz = f.centre.getZ() + 0.5 - p.getZ(), d = dx * dx + dz * dz;
            boolean inside = in != null && (in.id().equals(f.a) || in.id().equals(f.b)) && Wars.atWar(f.a, f.b);
            if (d > RANGE * RANGE && !inside) continue;
            if (d < bd) { bd = d; best = f; }
        }
        return best;
    }

    /** The HUD's state for one fight. */
    public static CompoundTag state(ServerLevel level, Fight f) {
        CompoundTag t = new CompoundTag();
        long now = level.getGameTime();
        String key = f.key();
        long since = SINCE.computeIfAbsent(key, k -> now);
        int[] mustered = MUSTERED.computeIfAbsent(key, k -> new int[]{ size(f.armyA), size(f.armyB) });
        if (mustered[0] == 0) mustered[0] = size(f.armyA);
        if (mustered[1] == 0) mustered[1] = size(f.armyB);
        t.putString("key", key);
        t.putLong("elapsed", now - since);
        SiegeWorks.Siege siege = SiegeWorks.of(f.a);
        boolean besieging = siege != null || f.campaign != null && (f.campaign.stage == Campaigns.Stage.SIEGE_CAMP || f.campaign.stage == Campaigns.Stage.ASSAULT
            || f.campaign.stage == Campaigns.Stage.SIEGE_MARCH);
        t.putString("objective", objective(level, f, siege, besieging, since));
        t.putBoolean("siege", besieging);
        if (besieging) t.putDouble("food", Math.round(Blockades.foodDays(level, f.b) * 10) / 10.0);
        ListTag sides = new ListTag();
        sides.add(side(level, f.a, f.armyA, mustered[0], f.campaign, 0));
        sides.add(side(level, f.b, f.armyB, mustered[1], f.campaign, 1));
        t.put("sides", sides);
        ListTag news = new ListTag();
        List<WarCommand.News> all = new ArrayList<>(WarCommand.news(f.a));
        for (WarCommand.News n : WarCommand.news(f.b)) if (all.stream().noneMatch(m -> m.text().equals(n.text()))) all.add(n);
        all.sort((x, y) -> Long.compare(x.at(), y.at()));
        for (int i = Math.max(0, all.size() - 5); i < all.size(); i++) news.add(StringTag.valueOf(all.get(i).text()));
        t.put("news", news);
        return t;
    }

    static int size(@Nullable Armies.Army a) {
        return a == null ? 0 : a.size();
    }

    static String objective(ServerLevel level, Fight f, @Nullable SiegeWorks.Siege s, boolean besieging, long since) {
        Campaigns.Campaign c = f.campaign;
        String an = Villages.name(f.a), bn = Villages.name(f.b);
        if (besieging) {
            long days = Math.max(1, (level.getGameTime() - since) / 24000L + 1);
            StringBuilder sb = new StringBuilder("Siege of " + bn + ": day " + days);
            if (s != null) {
                var wear = com.jrpetty.mcassistant.entity.siege.SiegeApi.wallWear(level, s.defender);   // [siege] the wall worn by the engines
                if (s.mine != null && s.mine.fired) sb.append(", ").append(wallSide(s.mine.face)).append(" wall breached ").append(s.breachPercent).append("%");
                else if (s.wallTop != null) sb.append(", a breach in the ").append(s.wallSide).append(" wall");
                else if (wear != null && wear.percent() >= 10) sb.append(", the ").append(wear.side()).append(" wall breaking (").append(wear.percent()).append("%)");
                else if (s.tower != null) sb.append(s.tower.docked() ? ", the tower at the wall" : ", the tower " + (int) Math.ceil(s.tower.s) + " blocks out");
            }
            if (c != null && c.stage == Campaigns.Stage.ASSAULT) sb.append(", the assault");
            return sb.toString();
        }
        if (c != null) {
            String field = c.ground == null ? "the field" : c.ground.name();
            return switch (c.stage) {
                case BATTLE -> "Field battle at " + field;
                case MARCH -> an + " marches on " + bn;
                case CAMP -> "Camped on " + field + ": battle at dawn";
                case MUSTER -> an + " musters for war";
                case AFTER -> "After the battle of " + field;
                case HOME -> "The armies march home";
                case PACK -> "The siege over: the engines being packed up";
                default -> an + " against " + bn;
            };
        }
        return "Skirmish: " + an + " against " + bn;
    }

    static String wallSide(SiegeWorks.Face f) {
        return switch (f.in().getOpposite()) {
            case NORTH -> "north";
            case SOUTH -> "south";
            case EAST -> "east";
            default -> "west";
        };
    }

    /** One side's numbers. */
    static CompoundTag side(ServerLevel level, UUID town, @Nullable Armies.Army a, int mustered, @Nullable Campaigns.Campaign c, int i) {
        CompoundTag s = new CompoundTag();
        s.putString("town", Villages.name(town));
        s.putString("name", Villages.name(town) + (c != null && c.stage.ordinal() >= Campaigns.Stage.SIEGE_MARCH.ordinal() && i == 1 ? "'s garrison" : "'s army"));
        Heraldry.Design d = Heraldry.design(town);
        DyeColor field = d == null ? DyeColor.BLUE : d.field();
        DyeColor worn = a == null ? field : WarDress.fieldOf(a);              // the army's colours as dressed (each side its own)
        s.putInt("colour", worn.getTextureDiffuseColor() & 0xFFFFFF);
        ItemStack crest = d == null ? new ItemStack(Heraldry.bannerItem(field)) : Heraldry.item(level, town, d);
        s.put("crest", crest.save(level.registryAccess()));
        int alive = 0, killed = 0, wounded = 0, taken = 0;
        String captain = "", style = "";
        int captainId = -1;
        if (a != null) {
            for (Armies.Fighter f : a.fighters) {
                if (f.role == BattleModel.Role.MEDIC) continue;
                if (f.dead) killed++;
                else if (f.order == Armies.Order.CAPTIVE) taken++;
                else if (f.order == Armies.Order.YIELDED || f.tended) wounded++;
                else alive++;
            }
            alive += a.behind;
            Armies.Fighter cap = a.officer(Armies.Rank.CAPTAIN);
            if (cap != null) {
                captain = cap.what();
                if (level.getEntity(cap.id) instanceof VillageFolkEntity e) {
                    captainId = e.getId();
                    s.putUUID("captainUuid", e.getUUID());
                }
            }
            List<Companies.Company> cos = Companies.of(town);
            if (!cos.isEmpty()) style = cos.get(0).style.words;
        }
        s.putString("captain", captain);
        s.putString("style", style);
        s.putInt("captainId", captainId);
        s.putInt("mustered", Math.max(mustered, alive + killed + wounded + taken));
        s.putInt("alive", alive);
        s.putInt("killed", killed);
        s.putInt("wounded", wounded);
        s.putInt("taken", taken);
        s.putInt("worth", worth(level, town, a));
        int morale = a == null ? 0 : Math.max(0, Math.min(100, a.morale));
        int routed = 0, shaken = 0, n = 0;
        for (Companies.Company co : Companies.of(town)) {
            n++;
            if (co.spirit == Companies.Spirit.ROUTED) routed++;
            else if (co.spirit == Companies.Spirit.SHAKEN) shaken++;
        }
        boolean running = a != null && (n > 0 && routed * 2 >= n || c != null && c.battle != null && c.battle.over() && c.battle.winner() == 1 - i
            && c.battle.outcome() == BattleModel.Outcome.ROUT);
        s.putInt("morale", morale);
        s.putString("spirit", running ? "ROUTING" : morale < 35 || shaken > 0 || routed > 0 ? "WAVERING" : "STEADY");
        SiegeWorks.Siege siege = SiegeWorks.of(town);
        int works = siege == null ? 0 : siege.engines.size() + (siege.tower != null ? 1 : 0) + siege.ladders.size() + (siege.mine != null ? 1 : 0);
        s.putInt("engines", works);
        s.putString("works", siege == null ? "" : SiegeWorks.worksNow(level, siege));   // [siege408] each engine by what it is at
        s.putString("orders", WarOrders.hudWords(town));                     // [warcommand] the commander's standing order
        s.putString("formation", a == null ? "" : a.formation.words);
        s.putInt("unpaid", (int) WarBooks.num(com.jrpetty.mcassistant.village.Ledger.note(town, "war.arrears"), 0));
        s.putInt("hungry", (int) WarBooks.num(com.jrpetty.mcassistant.village.Ledger.note(town, "war.hungry"), 0));
        return s;
    }

    /** The army's worth in coin: each man's keep (ten), what he wears and carries at the going prices, its siege works. Kept two seconds. */
    static int worth(ServerLevel level, UUID town, @Nullable Armies.Army a) {
        if (a == null) return 0;
        long now = level.getGameTime();
        Long at = WORTH_AT.get(town);
        int[] have = WORTH.get(town);
        if (at != null && have != null && now - at < 40) return have[0];
        double sum = 0;
        for (Armies.Fighter f : a.fighters) {
            if (f.down() || f.role == BattleModel.Role.MEDIC) continue;
            sum += 10;
            if (level.getEntity(f.id) instanceof VillageFolkEntity e) {
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack s = e.getItemBySlot(slot);
                    if (!s.isEmpty() && !WarDress.lent(s)) sum += Prices.of(s);
                }
            } else sum += f.power * 4;
        }
        sum += a.behindPower * 4 + a.behind * 10;
        SiegeWorks.Siege siege = SiegeWorks.of(town);
        if (siege != null) sum += siege.engines.size() * 150 + (siege.tower != null ? 120 : 0) + siege.ladders.size() * 15;
        int v = (int) Math.round(sum);
        WORTH.put(town, new int[]{ v });
        WORTH_AT.put(town, now);
        return v;
    }

    /** Tests: the HUD a player would be sent now (empty if none). */
    public static CompoundTag forTests(ServerLevel level, ServerPlayer p) {
        Fight f = nearest(level, p, fights(level));
        return f == null ? new CompoundTag() : state(level, f);
    }

    /** Tests: the HUD a spot would be shown (as if a player stood there), with no player. */
    public static CompoundTag atForTests(ServerLevel level, BlockPos at) {
        Fight best = null;
        double bd = Double.MAX_VALUE;
        for (Fight f : fights(level)) {
            double d = f.centre.distSqr(at.atY(f.centre.getY()));
            if (d <= RANGE * RANGE && d < bd) { bd = d; best = f; }
        }
        return best == null ? new CompoundTag() : state(level, best);
    }

    private static final class Ledger {
        static String pair(UUID a, UUID b) { return com.jrpetty.mcassistant.village.Ledger.pair(a, b); }
    }
}
