package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.AnimConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * [vision27] For filming the mod in a developer's own client, and nowhere else: none of it runs unless the game was
 * started with {@code -Dmcassistant.cinedev=FILE}. Each time the file changes, its lines are carried out once, in order:
 *
 * <pre>
 *   orbit X Y Z RADIUS HEIGHT SPEED [ENTITY]    an orbit (CinemaCam), round a point or an entity id
 *   follow ID | nearest | pa                     follow a folk (pa: the nearest Player AI Assistant)
 *   point X Y Z YAW PITCH                        a fly-through point (clear: points cleared)
 *   path SECONDS [loop]                          fly the points
 *   happening | heart R H SPEED                  ask the server (as the screen's button) / orbit the town's heart
 *   stop                                         end the shot
 *   lens DEG / clean on|off / plates FULL|NAME|LOOK|OFF / clock world|wall
 *   record DIR                                   every frame drawn written to DIR as a numbered PNG, with frames.txt (the
 *                                                world's time of each, in ticks, to make a steady clip of it); record off
 *   screen camera | none                         the camera screen opened (for its pictures), or closed
 *   rclick                                       a right-click where the crosshair is, as the player's own hand
 *   aim A B Y | aim wheel | aim stand S DA DB DY | aim off   [harbour] look at a point in a ship's frame (or her wheel's, or off
 *                                                one of her stands), held
 *   click use|attack                             a mouse button, as pressed (the ship's hands take it as a player's)
 *   helmkeys F S | helmkeys off                  the helmsman's keys held (at her wheel)
 * </pre>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT)
public final class CineDev {

    private CineDev() {}

    @Nullable
    private static final String FILE = System.getProperty("mcassistant.cinedev");
    private static long stamp = Long.MIN_VALUE;
    private static int every;

    @Nullable private static Path recordDir;
    @Nullable private static Writer times;
    private static int frame;
    private static ExecutorService writer;
    private static final AtomicInteger PENDING = new AtomicInteger();

    /** [harbour] Where the player looks, held: a ship's cell in her frame (a, b, y), or her wheel (NaN first). */
    @Nullable private static double[] aim;
    @Nullable private static String aimAt;

    /** Before the keys are handled: his look turned onto the cell aimed at, on the nearest ship, where she is now. */
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        double[] t = aim;
        Minecraft mc = Minecraft.getInstance();
        if (t == null || mc.player == null || mc.level == null) return;
        com.jrpetty.mcassistant.entity.ShipEntity best = null;
        for (com.jrpetty.mcassistant.entity.ShipEntity e : mc.level.getEntitiesOfClass(com.jrpetty.mcassistant.entity.ShipEntity.class, mc.player.getBoundingBox().inflate(64)))
            if (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = e;
        if (best == null) return;
        double a = t[0], b = t[1], y = t[2];
        String from = aimAt;
        int[] base = from == null ? null : from.equals("wheel") ? best.plan().wheel : best.plan().stands.get(from);
        if (from != null && base == null) return;
        if (base != null) {
            a += base[0]; b += base[1]; y += base[2];
        }
        Vec3 at = com.jrpetty.mcassistant.entity.DeckWalk.toWorld(best.getX(), best.getY(), best.getZ(), best.heading(), new Vec3(a, y, b));
        Vec3 d = at.subtract(mc.player.getEyePosition());
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        mc.player.setYRot(yaw);
        mc.player.setYHeadRot(yaw);
        mc.player.setXRot(pitch);
    }

    /** Client ticks with a level, counted here (CineDev's recording clock). */
    private static long clientTicks;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level != null && !Minecraft.getInstance().isPaused()) clientTicks++;
        if (FILE == null || ++every % 5 != 0) return;
        try {
            Path p = Path.of(FILE);
            long t = Files.exists(p) ? Files.getLastModifiedTime(p).toMillis() : 0L;
            if (t == stamp) return;
            boolean first = stamp == Long.MIN_VALUE;
            stamp = t;
            if (!first && t != 0L) run(Files.readAllLines(p));
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().warn("[vision27] cinedev: {}", e.toString());
        }
    }

    private static void run(List<String> lines) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        for (String line : lines) {
            String[] w = line.trim().split("\\s+");
            if (w.length == 0 || w[0].isEmpty() || w[0].startsWith("#")) continue;
            switch (w[0]) {
                case "orbit" -> {
                    CinemaCam.radius = f(w[4]);
                    CinemaCam.height = f(w[5]);
                    CinemaCam.speed = f(w[6]);
                    CinemaCam.orbit(new Vec3(d(w[1]), d(w[2]), d(w[3])), w.length > 7 ? Integer.parseInt(w[7]) : -1, "");
                }
                case "heart" -> {
                    CinemaCam.radius = f(w[1]);
                    CinemaCam.height = f(w[2]);
                    CinemaCam.speed = f(w[3]);
                    Vec3 h = CameraClient.heart();
                    if (h != null) CinemaCam.orbit(h, -1, "");
                    else CameraClient.ask("info", 0, 0);
                }
                case "follow" -> {
                    int id = -1;
                    if (w[1].equals("pa") && mc.level != null && mc.player != null) {     // [pa33g] the nearest Player AI Assistant
                        double best = Double.MAX_VALUE;
                        for (Entity e : mc.level.entitiesForRendering()) {
                            if (e instanceof com.jrpetty.mcassistant.pa.PlayerAssistantEntity a && a.distanceToSqr(mc.player) < best) {
                                best = a.distanceToSqr(mc.player);
                                id = a.getId();
                            }
                        }
                    } else if (w[1].equals("me") && mc.player != null) {             // [wpe] the player itself (in irons, in the dock)
                        id = mc.player.getId();
                    } else if (w[1].equals("ship") && mc.level != null && mc.player != null) {   // [harbour] the nearest ship under sail
                        double best = Double.MAX_VALUE;
                        for (Entity e : mc.level.entitiesForRendering()) {
                            if (e instanceof com.jrpetty.mcassistant.entity.ShipEntity sh && sh.distanceToSqr(mc.player) < best) {
                                best = sh.distanceToSqr(mc.player);
                                id = sh.getId();
                            }
                        }
                    } else if (w[1].equals("player") && w.length > 2 && mc.level != null) {  // [suspects] another player, by its name
                        for (net.minecraft.world.entity.player.Player o : mc.level.players()) if (o.getGameProfile().getName().equals(w[2])) { id = o.getId(); break; }
                        w = java.util.Arrays.copyOfRange(w, 1, w.length);
                    } else if (w[1].equals("named") && w.length > 2 && mc.level != null) {   // [detective] the folk whose name holds this
                        for (Entity e : mc.level.entitiesForRendering()) {
                            if (e instanceof VillageFolkEntity f && f.getDisplayName().getString().contains(w[2])) { id = f.getId(); break; }
                        }
                        w = java.util.Arrays.copyOfRange(w, 1, w.length);
                    } else if (w[1].equals("nearest") && mc.level != null && mc.player != null) {
                        double best = Double.MAX_VALUE;
                        for (Entity e : mc.level.entitiesForRendering()) {
                            if (e instanceof VillageFolkEntity f && !f.isBaby() && !f.isSleeping() && f.distanceToSqr(mc.player) < best) {
                                best = f.distanceToSqr(mc.player);
                                id = f.getId();
                            }
                        }
                    } else {
                        id = Integer.parseInt(w[1]);
                    }
                    if (w.length > 2) CinemaCam.followDist = f(w[2]);
                    if (w.length > 3) CinemaCam.followHeight = f(w[3]);
                    CinemaCam.follow(id, "");
                }
                case "near" -> {
                    // near ACT R H SPEED [follow]: round (or behind) the nearest folk at this act ("walking": on the move;
                    // "any": anything but standing about), for the close-up review.
                    VillageFolkEntity f = nearestAt(mc, w[1]);
                    if (f == null) {
                        com.mojang.logging.LogUtils.getLogger().info("[vision27] cinedev: nobody at {}", w[1]);
                        continue;
                    }
                    com.mojang.logging.LogUtils.getLogger().info("[vision27] cinedev: near {} -> {} #{} at {}", w[1], f.clientName(), f.getId(),
                        com.jrpetty.mcassistant.entity.FolkAction.Act.of(f.animSeen().act));
                    if (w.length > 5 && w[5].equals("follow")) {
                        CinemaCam.followDist = f(w[2]);
                        CinemaCam.followHeight = f(w[3]);
                        CinemaCam.follow(f.getId(), "");
                    } else {
                        CinemaCam.radius = f(w[2]);
                        CinemaCam.height = f(w[3]);
                        CinemaCam.speed = f(w[4]);
                        CinemaCam.orbit(f.position(), f.getId(), "");
                    }
                }
                case "acts" -> {
                    java.util.Map<String, Integer> n = new java.util.TreeMap<>();
                    if (mc.level != null) for (Entity e : mc.level.entitiesForRendering()) {
                        if (e instanceof VillageFolkEntity f) n.merge(com.jrpetty.mcassistant.entity.FolkAction.Act.of(f.animSeen().act).name()
                            + (f.animSeen().gaitSpeed > 1.2F ? "+walk" : ""), 1, Integer::sum);
                    }
                    com.mojang.logging.LogUtils.getLogger().info("[vision27] cinedev: acts {}", n);
                }
                case "point" -> CinemaCam.POINTS.add(new CinemaCam.Point(new Vec3(d(w[1]), d(w[2]), d(w[3])), f(w[4]), f(w[5])));
                case "clear" -> CinemaCam.POINTS.clear();
                case "path" -> {
                    CinemaCam.pathSeconds = f(w[1]);
                    CinemaCam.loop = w.length > 2 && w[2].equals("loop");
                    CinemaCam.flyThrough();
                }
                case "happening" -> CameraClient.ask("happening", 0, 0);
                case "info" -> CameraClient.ask("info", 0, 0);
                case "lapse" -> CameraClient.ask("timelapse", Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                case "stop" -> CinemaCam.stop();
                case "lens" -> CinemaCam.lens = f(w[1]);
                case "clean" -> {
                    CinemaCam.clean = w[1].equals("on");
                    if (CinemaCam.active()) mc.options.hideGui = CinemaCam.clean;
                }
                case "plates" -> AnimConfig.setPlates(AnimConfig.Plates.valueOf(w[1].toUpperCase(Locale.ROOT)));
                case "clock" -> CinemaCam.worldClock = w[1].equals("world");
                case "record" -> record(w[1].equals("off") ? null : Path.of(w[1]));
                case "screen" -> {
                    if (w[1].equals("camera")) CameraScreen.open(); else mc.setScreen(null);
                }
                case "hud" -> mc.options.hideGui = w[1].equals("off");
                case "hint" -> CinemaCam.hints(w[1].equals("on"));
                case "side" -> CinemaCam.followSide = w[1].equals("on");
                // [ui29] gui N (0 = auto) / size W H: the GUI scale and the window, for checking every screen at each
                case "gui" -> {
                    mc.options.guiScale().set(Integer.parseInt(w[1]));
                    mc.resizeDisplay();
                }
                case "size" -> mc.getWindow().setWindowed(Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                case "close" -> mc.setScreen(null);
                // [siege] the player's own right-click, for filming a hand at work: one click, or held down (a winch)
                case "use" -> net.minecraft.client.KeyMapping.click(mc.options.keyUse.getKey());
                case "hold" -> mc.options.keyUse.setDown(w[1].equals("on"));
                case "deckwalk" -> {                                                // [harbour] walk a ship's deck under way, to her (u, w)
                    if (w[1].equals("clear")) DeckWalkClient.clearRoute(); else DeckWalkClient.route(d(w[1]), d(w[2]));
                }
                case "aim" -> {                                                     // [harbour] look at a ship's cell (a b y, her frame) or her wheel; off
                    if (w[1].equals("off")) aim = null;
                    else if (w[1].equals("wheel")) { aimAt = "wheel"; aim = w.length > 4 ? new double[]{ d(w[2]), d(w[3]), d(w[4]) } : new double[]{ 0, 0, 0.5 }; }   // aim wheel [DA DB DY]
                    else if (w[1].equals("stand")) { aimAt = w[2]; aim = new double[]{ d(w[3]), d(w[4]), d(w[5]) }; }   // aim stand deck DA DB DY
                    else { aimAt = null; aim = new double[]{ d(w[1]), d(w[2]), d(w[3]) }; }
                }
                case "click" -> net.minecraft.client.KeyMapping.click((w[1].equals("attack") ? mc.options.keyAttack : mc.options.keyUse).getKey());   // [harbour] as a mouse button
                case "helmkeys" -> {                                                // [harbour] the helmsman's keys held: forward strafe (each -1..1), or off
                    if (w[1].equals("off")) DeckWalkClient.rigKeys(null); else DeckWalkClient.rigKeys(new float[]{ f(w[1]), f(w[2]) });
                }
                case "persp" -> mc.options.setCameraType(net.minecraft.client.CameraType.valueOf(w[1].toUpperCase(Locale.ROOT)));   // [wpe] FIRST_PERSON, THIRD_PERSON_BACK, THIRD_PERSON_FRONT
                case "page" -> LifeClient.open(w[1]);                               // a player page, as its button asks
                case "lifeact" -> {                                                 // [wpa] a page's button: page action k=v...
                    net.minecraft.nbt.CompoundTag args = new net.minecraft.nbt.CompoundTag();
                    net.minecraft.nbt.CompoundTag f = new net.minecraft.nbt.CompoundTag();
                    for (int i = 3; i < w.length; i++) {
                        int eq = w[i].indexOf('=');
                        if (eq < 0) continue;
                        String k = w[i].substring(0, eq), v = w[i].substring(eq + 1).replace('_', ' ');
                        if (k.startsWith("f.")) f.putString(k.substring(2), v);
                        else if (v.equals("true") || v.equals("false")) args.putBoolean(k, Boolean.parseBoolean(v));
                        else args.putString(k, v);
                    }
                    if (!f.isEmpty()) args.put("f", f);
                    com.jrpetty.mcassistant.net.LifeNetwork.act(w[1], w[2], args);
                }
                case "cmd" -> com.jrpetty.mcassistant.net.LifeNetwork.command(line.trim().substring(4));
                case "ask" -> { if (mc.screen instanceof TalkScreen t) t.devSay(line.trim().substring(4)); }   // [detective] said to the folk in talk
                case "open" -> open(mc, w[1]);
                case "rclick" -> {                                                  // [crimescene] a right-click where the crosshair is (a clue looked at)
                    if (mc.player != null && mc.gameMode != null && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                        && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                        mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                        mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                }
                case "eclick" -> {                                                  // [suspects] a right-click on whoever the crosshair is on (a player, a folk)
                    if (mc.player != null && mc.gameMode != null && mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit) {
                        mc.gameMode.interact(mc.player, hit.getEntity(), net.minecraft.world.InteractionHand.MAIN_HAND);
                        mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                }
                case "waiting" -> { mc.setScreen(null); Waiting.start(line.trim().substring(8)); }   // the "opening..." line, as on a slow server
                case "city" -> { if (mc.screen instanceof CityScreen c) c.devPage(line.trim().substring(5).replace('_', ' ')); }
                // [ui53] the board test: a click on the Folk page's heading N, where it is drawn; the wheel N notches down
                // (up if negative); a click at GUI X Y
                case "cityhead" -> { if (mc.screen instanceof CityScreen c) c.devFolkHead(Integer.parseInt(w[1])); }
                case "cityscroll" -> {                                              // a notch at a time, as the wheel
                    int n = Integer.parseInt(w[1]);
                    for (int i = 0; i < Math.abs(n) && mc.screen instanceof CityScreen c; i++) c.mouseScrolled(c.width / 2.0, c.height / 2.0, 0, -Math.signum(n));
                }
                case "scroll" -> {                                                  // [wpa] any screen's wheel, a notch at a time
                    int n = Integer.parseInt(w[1]);
                    for (int i = 0; i < Math.abs(n) && mc.screen != null; i++) mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, 0, -Math.signum(n));
                }
                case "cursor" -> {                                                  // the pointer, at GUI X Y
                    double px = d(w[1]) * mc.getWindow().getGuiScale(), py = d(w[2]) * mc.getWindow().getGuiScale();
                    org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), px, py);
                    try {                                                           // a window with no focus hears no move
                        for (String f : new String[]{ "xpos", "ypos" }) {
                            java.lang.reflect.Field fl = net.minecraft.client.MouseHandler.class.getDeclaredField(f);
                            fl.setAccessible(true);
                            fl.setDouble(mc.mouseHandler, f.equals("xpos") ? px : py);
                        }
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        com.mojang.logging.LogUtils.getLogger().warn("[ui53] cinedev cursor: {}", e.toString());
                    }
                }
                case "cityclick" -> { if (mc.screen != null) { mc.screen.mouseClicked(d(w[1]), d(w[2]), 0); if (mc.screen != null) mc.screen.mouseReleased(d(w[1]), d(w[2]), 0); } }   // a press and its release (a container screen puts down a carried stack on the release)
                case "gov" -> GovScreen.dev(line.trim().substring(4).trim());          // [featcivic] the Town Hall: open TAB | tab TAB | hint on|off
                default -> com.mojang.logging.LogUtils.getLogger().warn("[vision27] cinedev: what is '{}'?", w[0]);
            }
        }
        com.mojang.logging.LogUtils.getLogger().info("[vision27] cinedev: ran {} lines", lines.size());
    }

    /** [ui29] Open a screen the way its key or button does, for the screen audit's pictures. */
    private static void open(Minecraft mc, String what) {
        switch (what) {
            case "city" -> CityScreen.request();
            case "village" -> VillageScreen.request();
            case "plots" -> PlotsClient.requestOpen();
            case "finance" -> FinanceClient.open(null);
            case "favourites" -> FavouritesClient.open(null, null);
            case "camera" -> CameraScreen.open();
            case "admin" -> AdminClient.open("");
            case "crew" -> mc.setScreen(new CrewScreen());
            case "map" -> mc.setScreen(new MapScreen());
            case "totals" -> mc.setScreen(new TotalsScreen());
            case "blockbook" -> mc.setScreen(new BlockBookScreen());
            case "emote" -> mc.setScreen(new EmoteWheelScreen());
            case "found" -> FoundingClient.ask("open", "board");
            case "use" -> { if (mc.player != null && mc.gameMode != null) mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND); }
            case "profile", "talk" -> {
                if (mc.player == null || mc.level == null || mc.gameMode == null) return;
                VillageFolkEntity best = null;
                double bestD = 36.0;
                for (Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof VillageFolkEntity f && !f.isBaby() && !f.isSleeping() && f.distanceToSqr(mc.player) < bestD) {
                        bestD = f.distanceToSqr(mc.player);
                        best = f;
                    }
                }
                if (best == null) return;
                if (what.equals("profile")) FolkProfileScreen.openEntity(best.getId(), null, null);
                else mc.gameMode.interact(mc.player, best, net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            default -> com.mojang.logging.LogUtils.getLogger().warn("[ui29] cinedev: no screen '{}'", what);
        }
    }

    private static float f(String s) { return Float.parseFloat(s); }

    @Nullable
    private static VillageFolkEntity nearestAt(Minecraft mc, String what) {
        if (mc.level == null || mc.player == null) return null;
        String want = what.toUpperCase(Locale.ROOT);
        Vec3 from = mc.gameRenderer.getMainCamera().getPosition();
        VillageFolkEntity best = null;
        double bestD = 96.0 * 96.0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof VillageFolkEntity f) || !f.isAlive()) continue;
            com.jrpetty.mcassistant.entity.FolkAction.Act a = com.jrpetty.mcassistant.entity.FolkAction.Act.of(f.animSeen().act);
            boolean ok = switch (want) {
                case "WALKING" -> f.animSeen().gaitSpeed > 1.2F && !f.isBaby();
                case "RUNNING" -> f.animSeen().gaitSpeed > 3.8F;
                case "CHILD" -> f.isBaby() && a != com.jrpetty.mcassistant.entity.FolkAction.Act.SLEEP;
                case "ANY" -> a != com.jrpetty.mcassistant.entity.FolkAction.Act.NONE && a != com.jrpetty.mcassistant.entity.FolkAction.Act.SLEEP;
                default -> a.name().equals(want);
            };
            if (!ok) continue;
            double d = f.distanceToSqr(from);
            if (d < bestD) { bestD = d; best = f; }
        }
        return best;
    }

    private static double d(String s) { return Double.parseDouble(s); }

    private static void record(@Nullable Path dir) throws IOException {
        if (times != null) {
            times.close();
            times = null;
        }
        recordDir = dir;
        frame = 0;
        if (dir == null) return;
        Files.createDirectories(dir);
        times = Files.newBufferedWriter(dir.resolve("frames.txt"));
        if (writer == null) writer = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "cinedev-writer"); t.setDaemon(true); return t; });
    }

    /** Each frame drawn, as it is (the HUD and all), with the world's time it shows. */
    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Post event) {
        Path dir = recordDir;
        Minecraft mc = Minecraft.getInstance();
        if (dir == null || times == null || mc.level == null) return;
        if (PENDING.get() > 24) return;                                // the disk behind: skip rather than run out of memory
        // The client's own ticks (not the level's clock, which the server's time packets set back and forth every second),
        // and the part of a tick this frame is drawn at: a clock that only runs forward, as the frame shows it.
        double world = clientTicks + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int n = frame++;
        // [harbour] the nearest ship as drawn in this frame (x, z, heading), to check her motion frame by frame
        String ship = "";
        if (mc.player != null) {
            float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            com.jrpetty.mcassistant.entity.ShipEntity best = null;
            for (com.jrpetty.mcassistant.entity.ShipEntity e : mc.level.getEntitiesOfClass(com.jrpetty.mcassistant.entity.ShipEntity.class, mc.player.getBoundingBox().inflate(160)))
                if (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = e;
            if (best != null) {
                Vec3 at = best.getPosition(pt);
                ship = String.format(Locale.ROOT, " %.4f %.4f %.3f", at.x, at.z, net.minecraft.util.Mth.rotLerp(pt, best.headingO, best.heading()));
            }
        }
        try {
            times.write(String.format(Locale.ROOT, "%06d %.4f %d%s%n", n, world, System.nanoTime() / 1_000_000L, ship));
        } catch (IOException ignored) {
            // The list is a help, not the pictures.
        }
        NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        PENDING.incrementAndGet();
        writer.submit(() -> {
            try (img) {
                img.writeToFile(dir.resolve(String.format(Locale.ROOT, "f%06d.png", n)));
            } catch (IOException e) {
                com.mojang.logging.LogUtils.getLogger().warn("[vision27] cinedev frame {}: {}", n, e.toString());
            } finally {
                PENDING.decrementAndGet();
            }
        });
    }
}
