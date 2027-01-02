package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.village.SiegeSpec;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [battle] Operator staging for the pictures (/village battle works &lt;scene&gt;), on a battle staged first with /village battle
 * stage: the companies ordered about and the siege works laid on the field between the lines, so each can be filmed.
 * Nothing here runs in a game by itself, and only an operator can call it.
 *
 * <ul>
 * <li><b>wall</b>: a stretch of town wall (stone bricks, crenellated, a gatehouse's murder hole) across the field, on the
 *     defenders' side, with a timber hut thatched in hay behind it.</li>
 * <li><b>shieldwall</b>: the attackers' shield companies stood loose, then locking into a wall.</li>
 * <li><b>volley</b> / <b>fire</b>: the attackers' archers loosing over the wall at the defenders (fire: lit, at the hut).</li>
 * <li><b>tower</b>: a siege tower built out from the wall and pushed up to it by the engineers; its bridge drops.</li>
 * <li><b>ladders</b>: two scaling ladders carried up and swung against the wall; <b>assault</b>: a company sent up them.</li>
 * <li><b>mine</b>: the sappers' gallery dug and fired under the wall.</li>
 * <li><b>oil</b>: boiling oil poured from the murder hole.</li>
 * <li><b>train</b>: siege engines put up before the wall (a mangonel and a ballista, laid on the wall by the gate, and a
 *     ram set on the gate, its leaves hung in the arch), crewed out of the attackers' line, firing at will.</li>
 * <li><b>cavalry</b>: the attackers' line mounted on lent horses (taken back after) and sent in at a charge.</li>
 * <li><b>screen</b>: the War Banner's screen opened for the operator.</li>
 * <li><b>treaty</b>: the staged war ended on a drafted treaty (its record on both towns' Past wars).</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class BattleStage {

    private BattleStage() {}

    private static final List<Object[]> LATER = new ArrayList<>();
    private static final List<UUID> HORSES = new ArrayList<>();
    private static SiegeWorks.Face face;
    private static BlockPos hut, murder, gateFront;

    static void later(long at, Runnable r) {
        synchronized (LATER) {
            LATER.add(new Object[]{ at, r });
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (LATER.isEmpty()) return;
        long now = e.getServer().overworld().getGameTime();
        List<Runnable> due = new ArrayList<>();
        synchronized (LATER) {
            LATER.removeIf(o -> {
                if ((long) o[0] > now) return false;
                due.add((Runnable) o[1]);
                return true;
            });
        }
        for (Runnable r : due) com.jrpetty.mcassistant.Guard.run("battle stage", r);
    }

    /** A scene on the staged campaign nearest this player. Lines saying what was done. */
    public static List<String> scene(ServerPlayer p, String what) {
        List<String> out = new ArrayList<>();
        ServerLevel level = p.serverLevel();
        Campaigns.Campaign c = null;
        double best = Double.MAX_VALUE;
        for (Campaigns.Campaign k : Campaigns.active()) {
            if (k.ground == null) continue;
            double d = k.ground.centre().distSqr(p.blockPosition());
            if (d < best) { best = d; c = k; }
        }
        if (c == null || c.armies[0] == null || c.armies[1] == null) {
            out.add("NO-STAGE stage a battle first (/village battle stage lineup)");
            return out;
        }
        Campaigns.Campaign cp = c;
        Armies.Army att = c.armies[0], def = c.armies[1];
        boolean engineers = false;
        for (Companies.Company k : Companies.of(att.town)) if (k.kind == Companies.Kind.ENGINEERS) engineers = true;
        if (!engineers) Companies.form(level, att, true);                      // the attackers with engineers for the works
        if (Companies.of(def.town).isEmpty()) Companies.form(level, def, false);
        WarCommand.captainsForTests(false);
        long now = level.getGameTime();
        double ax = c.ground.ax(), az = c.ground.az();                      // from side 0 toward side 1
        BlockPos centre = c.ground.centre();
        switch (what) {
            case "wall" -> {
                out.add(wall(level, centre, ax, az));
                // The defenders behind their wall: the line a few blocks in, the archers close behind the parapet.
                Direction in = Direction.getNearest(ax, 0, az);
                BlockPos inside = centre.relative(in, 9 + 6);
                List<Companies.Company> mine = Companies.of(def.town);
                for (int i = 0; i < mine.size(); i++) {
                    Companies.Company co = mine.get(i);
                    int back = co.kind == Companies.Kind.ARCHERS ? 0 : 5;
                    BlockPos to = inside.relative(in, back).relative(in.getClockWise(), (i - mine.size() / 2) * 6);
                    Companies.order(level, co, Companies.Order.FALL_BACK, to, null, "the Captain");   // back behind the wall, still facing it
                    co.fx = -in.getStepX();
                    co.fz = -in.getStepZ();
                }
                out.add(mine.size() + " of the defenders' companies sent behind the wall");
            }
            case "shieldwall" -> {
                for (Companies.Company co : Companies.of(att.town)) {
                    if (co.kind != Companies.Kind.SHIELDS && co.kind != Companies.Kind.MILITIA && co.kind != Companies.Kind.PIKES) continue;
                    co.commanded = true;
                    co.order = Companies.Order.MOVE;
                    co.shape = Companies.Shape.LOOSE;
                    co.gx = co.x + ax * 3;
                    co.gz = co.z + az * 3;
                    Companies.placeMen(level, co);
                    later(now + 70, () -> {
                        co.shape = co.kind.shape;
                        Companies.order(level, co, Companies.Order.HOLD, null, null, "the Captain");
                        Companies.shoutIn(level, co, Companies.LOCK_LINES);
                    });
                    out.add(co.name() + ": loose, locking in 3 seconds");
                }
            }
            case "volley", "fire" -> {
                boolean fire = what.equals("fire");
                for (Companies.Company co : Companies.of(att.town)) {
                    if (co.kind != Companies.Kind.ARCHERS) continue;
                    BlockPos at;
                    if (fire && hut != null) at = hut.above(3);
                    else {
                        Companies.Company foe = Companies.nearestEnemy(co);
                        at = foe == null ? centre.offset((int) (ax * 12), 0, (int) (az * 12)) : BlockPos.containing(foe.x, 0, foe.z);
                    }
                    at = new BlockPos(at.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()), at.getZ());
                    for (UUID m : co.men) if (level.getEntity(m) instanceof VillageFolkEntity e && e.countMatching(s -> s.is(Items.ARROW)) < 16) e.insertGiven(new ItemStack(Items.ARROW, 32));
                    Companies.order(level, co, Companies.Order.VOLLEY, at, null, "the Captain");
                    co.fireArrows = fire;
                    out.add(co.name() + (fire ? ": fire arrows at " : ": volley at ") + at.toShortString());
                }
                if (fire) WarSafety.damageForTests(true);
            }
            case "tower", "ladders", "mine", "assault" -> {
                if (face == null) out.add(wall(level, centre, ax, az));
                SiegeWorks.Siege s = SiegeWorks.begin(att.town, def.town);
                Direction along = face.in().getClockWise();
                if (what.equals("tower") && s.tower == null) {
                    SiegeWorks.Face tf = SiegeWorks.findFace(level, face.out(30).relative(along, 6), face.column().relative(along, 6).relative(face.in(), 4));
                    if (tf != null) {
                        ItemStack flag = Campaigns.bannerOf(level, att);
                        if (flag == null) flag = Companies.banner(level, WarDress.fieldOf(att), Companies.Kind.ENGINEERS);
                        s.tower = SiegeWorks.Tower.build(level, att.town, tf, flag);
                    }
                    out.add(tf == null ? "NO wall face for the tower" : "the tower built at " + tf.out(23).toShortString());
                }
                if (what.equals("ladders") && s.ladders.isEmpty()) {
                    for (int k : new int[]{ -5, -9 }) {
                        SiegeWorks.Face lf = SiegeWorks.findFace(level, face.out(20).relative(along, k), face.column().relative(along, k).relative(face.in(), 4));
                        if (lf != null) s.ladders.add(new SiegeWorks.Ladder(lf));
                    }
                    out.add(s.ladders.size() + " ladders to carry up");
                }
                if (what.equals("mine") && s.mine == null) {
                    WarSafety.damageForTests(true);
                    SiegeWorks.Face mf = SiegeWorks.findFace(level, face.out(20).relative(along, -2), face.column().relative(along, -2).relative(face.in(), 4));
                    if (mf != null) s.mine = new SiegeWorks.Mine(mf);
                    out.add(mf == null ? "NO wall face for the mine" : "the sappers dig at " + mf.out(6).toShortString());
                }
                for (Companies.Company co : Companies.of(att.town)) if (co.kind == Companies.Kind.ENGINEERS) Companies.order(level, co, Companies.Order.DEPLOY, null, null, "the Captain");
                if (what.equals("assault")) {
                    for (Companies.Company co : Companies.of(att.town)) {
                        if (!co.kind.melee() || co.kind == Companies.Kind.CAVALRY) continue;
                        out.add(co.name() + ": " + SiegeWorks.assault(level, s, co) + " sent up the works");
                    }
                }
            }
            case "train" -> {
                if (face == null) out.add(wall(level, centre, ax, az));
                SiegeWorks.Siege s = SiegeWorks.begin(att.town, def.town);
                com.jrpetty.mcassistant.entity.siege.SiegeConfig.spawnRadiusForTests = 0;   // the staging ground is by the world's spawn
                WarSafety.damageForTests(true);
                Direction in = face.in(), out2 = in.getOpposite(), along = in.getClockWise();
                BlockPos gate = gateFront.relative(in);                            // the arch's outer face: two leaves of fence gate, two high
                for (int a = 0; a <= 1; a++) for (int y = 0; y < 2; y++) {
                    level.setBlock(gate.relative(along, a).above(y), Blocks.OAK_FENCE_GATE.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, out2), 2);
                }
                SiegeWorks.listen();
                List<VillageFolkEntity> hands = SiegeWorks.trainHands(level, att);
                for (Armies.Fighter f : att.fighters) {                             // a small staged army: anyone of the line not an officer
                    if (hands.size() >= 9) break;
                    if (f.down() || f.rank != Armies.Rank.NONE || !(level.getEntity(f.id) instanceof VillageFolkEntity e) || hands.contains(e) || SiegeApi.isCrew(e)) continue;
                    hands.add(e);
                }
                float yaw = out2.getOpposite().toYRot();
                Object[][] kinds = { { SiegeSpec.Engine.MANGONEL, 34, 9 }, { SiegeSpec.Engine.BALLISTA, 30, -10 }, { SiegeSpec.Engine.RAM, 9, 0 } };
                for (Object[] k : kinds) {
                    SiegeSpec.Engine kind = (SiegeSpec.Engine) k[0];
                    BlockPos at = gate.relative(out2, (int) k[1]).relative(along, (int) k[2]);
                    at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
                    SiegeEngineEntity e = SiegeApi.place(level, SiegeApi.Engine.valueOf(kind.name()), Vec3.atBottomCenterOf(at), yaw, att.town, null);
                    if (e == null) { out.add("NO " + kind.title); continue; }
                    s.engines.add(e.getUUID());
                    List<VillageFolkEntity> crew = new ArrayList<>();
                    while (crew.size() < kind.crew && !hands.isEmpty()) crew.add(hands.remove(0));
                    SiegeApi.crew(e, crew);
                    if (kind == SiegeSpec.Engine.RAM) {
                        out.add("the ram (" + crew.size() + " hands) on the gate: " + SiegeApi.ram(e, gate));
                    } else {
                        SiegeApi.stock(e, kind == SiegeSpec.Engine.BALLISTA ? SiegeApi.Ammo.BOLT : SiegeApi.Ammo.STONE, 16);
                        Vec3 mark = Vec3.atCenterOf(gate.relative(along, (int) k[2] > 0 ? 5 : -5).above(3));
                        SiegeApi.target(e, mark);
                        SiegeApi.fireAtWill(e);
                        out.add(kind.title + " (" + crew.size() + " hands) at " + at.toShortString() + " laid on " + BlockPos.containing(mark).toShortString());
                    }
                }
            }
            case "oil" -> {
                if (face == null) out.add(wall(level, centre, ax, az));
                SiegeWorks.pour(level, murder, gateFront, face.in().getOpposite());
                out.add("oil poured at " + gateFront.toShortString());
            }
            case "cavalry" -> {
                Companies.Company co = null;
                for (Companies.Company k : Companies.of(att.town)) if (k.kind == Companies.Kind.CAVALRY || co == null && k.kind == Companies.Kind.MILITIA) co = k;
                if (co == null) for (Companies.Company k : Companies.of(att.town)) if (k.kind == Companies.Kind.SHIELDS) co = k;
                if (co == null) { out.add("NO line company to mount"); break; }
                int n = 0;
                for (UUID m : co.men) {
                    if (!(level.getEntity(m) instanceof VillageFolkEntity e) || e.isPassenger()) continue;
                    Horse h = EntityType.HORSE.create(level);
                    if (h == null) continue;
                    h.moveTo(e.getX(), e.getY(), e.getZ(), e.getYRot(), 0);
                    h.setTamed(true);
                    h.equipSaddle(new ItemStack(Items.SADDLE), null);
                    h.addTag("mca_stage_horse");
                    level.addFreshEntity(h);
                    HORSES.add(h.getUUID());
                    if (Riding.mount(e, h)) n++;
                }
                Companies.Company foe = Companies.nearestEnemy(co);
                Companies.Company fco = co;
                later(now + 30, () -> {
                    fco.shape = Companies.Shape.WEDGE;
                    Companies.order(level, fco, Companies.Order.CHARGE, null, foe == null ? null : foe.id, "the Captain");
                });
                out.add(co.name() + ": " + n + " mounted, charging " + (foe == null ? "ahead" : foe.name()));
            }
            case "where" -> {                                                      // every company's mark, for the cameras
                for (Companies.Company co : Companies.all()) out.add(String.format(java.util.Locale.ROOT, "CO %s %s %.0f %.0f %s %d", co.id, co.kind, co.x, co.z,
                    co.town.equals(att.town) ? "att" : "def", co.standing()));
            }
            case "go" -> {                                                         // the staged campaign let go on from where it stands (the march goes on)
                Campaigns.holdForTests(cp, false);
                out.add("let go at " + cp.stage());
            }
            case "screen" -> PacketDistributor.sendToPlayer(p, new com.jrpetty.mcassistant.net.BattleScreenPayload(WarCommand.screen(p)));
            case "treaty" -> {
                Treaties.Treaty t = Treaties.draft(att.town, def.town, 1.9, WarAndPeace.Goal.TRIBUTE, false);
                out.add("signed: " + Treaties.sign(level, t, level.getDayTime() / 24000L, "on the field"));
            }
            case "end" -> {
                for (UUID h : HORSES) { var e = level.getEntity(h); if (e != null) e.discard(); }
                HORSES.clear();
                SiegeWorks.Siege staged = SiegeWorks.of(att.town);
                if (staged != null) {                                              // the staged engines were put up free: struck, not stored
                    for (UUID id : staged.engines) if (level.getEntity(id) instanceof SiegeEngineEntity en) { SiegeApi.release(en); en.discard(); }
                    staged.engines.clear();
                }
                com.jrpetty.mcassistant.entity.siege.SiegeConfig.spawnRadiusForTests = null;
                SiegeWorks.end(level, att.town);
                face = null;
                WarCommand.captainsForTests(null);                                  // the Captains their own again
                out.add("the works struck, the horses back");
            }
            default -> out.add("A scene: wall, shieldwall, volley, fire, tower, ladders, assault, mine, oil, train, cavalry, go, screen, treaty, end.");
        }
        return out;
    }

    /** A stretch of town wall across the field on the defenders' side, a gatehouse in it, a hut behind. */
    static String wall(ServerLevel level, BlockPos centre, double ax, double az) {
        Direction in = Direction.getNearest(ax, 0, az);
        Direction along = in.getClockWise();
        BlockPos base = centre.relative(in, 9);
        // The ground out in front of it (not the top of a wall staged there before), and the footprint cleared over it.
        BlockPos before = base.relative(in.getOpposite(), 4);
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, before.getX(), before.getZ());
        for (int a = -18; a <= 18; a++) for (int d = -1; d < 4; d++) for (int y = g; y < g + 24; y++) {
            level.setBlock(base.relative(along, a).relative(in, d).atY(y), Blocks.AIR.defaultBlockState(), 2);
        }
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState(), mossy = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        for (int a = -16; a <= 16; a++) {
            for (int d = 0; d < 3; d++) {
                BlockPos col = base.relative(along, a).relative(in, d);
                int h = 5;
                for (int y = g - 1; y < g + h; y++) level.setBlock(col.atY(y), (a * 7 + y * 3 + d) % 11 == 0 ? mossy : brick, 2);
                for (int y = g + h; y < g + h + 3; y++) level.setBlock(col.atY(y), Blocks.AIR.defaultBlockState(), 2);
                if (d == 0 && Math.floorMod(a, 2) == 0) level.setBlock(col.atY(g + h), brick, 2);
            }
        }
        // A gatehouse at the middle: an arch two wide through the wall, a murder hole over it.
        for (int a = 0; a <= 1; a++) for (int d = 0; d < 3; d++) for (int y = g; y < g + 3; y++) level.setBlock(base.relative(along, a).relative(in, d).atY(y), Blocks.AIR.defaultBlockState(), 2);
        murder = base.relative(in, 1).atY(g + 5);
        level.setBlock(murder.below(), Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(murder.below().below(), Blocks.AIR.defaultBlockState(), 2);
        gateFront = base.relative(in.getOpposite(), 1).atY(g);
        // A timber hut thatched in hay, behind the wall.
        hut = base.relative(in, 9).relative(along, 5).atY(g);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y < 18; y++) level.setBlock(hut.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        int hg = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hut.getX(), hut.getZ());
        hut = hut.atY(hg);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            for (int y = 0; y < 3; y++) if (Math.abs(x) == 2 || Math.abs(z) == 2) level.setBlock(hut.offset(x, y, z), (Math.abs(x) == 2 && Math.abs(z) == 2) ? Blocks.SPRUCE_LOG.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState(), 2);
            level.setBlock(hut.offset(x, 3, z), Blocks.HAY_BLOCK.defaultBlockState(), 2);
            if (Math.abs(x) <= 1 && Math.abs(z) <= 1) level.setBlock(hut.offset(x, 4, z), Blocks.HAY_BLOCK.defaultBlockState(), 2);
        }
        face = SiegeWorks.findFace(level, base.relative(in.getOpposite(), 25).relative(along, 6), base.relative(along, 6).relative(in, 4));
        return "the wall across the field at " + base.toShortString() + " facing " + in.getOpposite() + "; the hut at " + hut.toShortString();
    }
}
