package com.jrpetty.mcassistant;

import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

/**
 * [save489] One of the towns' books, kept with the world. There are more than fifty of them, the firms' alone four megabytes, and every five minutes the
 * game's own save packed each one small, wrote it and waited for the disk to say it was down, one after another, with the whole world standing still.
 *
 * <p>Now the server's own thread only copies the book out, as it stands at that moment; a hand of its own packs the copy and writes it. The way it is
 * written is the game's: to a file beside the old one, down on the disk, then put in its place, so there is always a whole book there, the old one or the new.
 * When the world is closing, or somebody asks for a save by name (save-all), the books are written there and then, as before, and nothing is left on the
 * desk when a world has closed. A book that could not be written is put down to be saved again.
 */
public abstract class SavedBook extends SavedData {

    private static final Logger LOG = LogUtils.getLogger();

    /** A book copied out, waiting to be written. */
    private static final class Copy extends ByteArrayOutputStream {
        final SavedData book;

        Copy(SavedData book, int room) {
            super(room);
            this.book = book;
        }
    }

    /** What waits to be written, the newest copy of each. */
    private static final Map<Path, Copy> DESK = new ConcurrentHashMap<>();
    /** How big each was last time, so the next copy has its room from the start. */
    private static final Map<Path, Integer> ROOM = new ConcurrentHashMap<>();
    private static ExecutorService hand;
    /** A save asked for by name: written there and then, till this tick of the server's. */
    private static volatile int atOnceTill = Integer.MIN_VALUE;

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (!isDirty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isRunning() || !server.isSameThread() || server.getTickCount() <= atOnceTill) {
            finish();                                        // an older copy never lands on top of this one
            super.save(file, registries);
            return;
        }
        Path path = file.toPath();
        Copy copy = new Copy(this, ROOM.getOrDefault(path, 1 << 12) + (1 << 12));
        try {
            CompoundTag tag = new CompoundTag();
            tag.put("data", save(new CompoundTag(), registries));
            NbtUtils.addCurrentDataVersion(tag);
            NbtIo.write(tag, new DataOutputStream(copy));
        } catch (IOException e) {
            finish();
            super.save(file, registries);
            return;
        }
        ROOM.put(path, copy.size());
        setDirty(false);
        DESK.put(path, copy);
        hand().execute(() -> write(path, server));
    }

    private static synchronized ExecutorService hand() {
        if (hand == null) {
            hand = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "mc-assistant-books");
                t.setDaemon(true);
                return t;
            });
        }
        return hand;
    }

    private static void write(Path path, MinecraftServer server) {
        Copy copy = DESK.remove(path);
        if (copy == null) return;                            // a newer copy went in its place, and is written already
        try {
            IOUtilities.atomicWrite(path, out -> pack(copy, out));
        } catch (Exception e) {
            LOG.error("[MCA-BOOKS] could not write {}: it is saved again next time", path.getFileName(), e);
            if (server != null) server.execute(copy.book::setDirty);
        }
    }

    private static void pack(ByteArrayOutputStream copy, OutputStream out) throws IOException {
        GZIPOutputStream zip = new GZIPOutputStream(out, 1 << 16);
        copy.writeTo(zip);
        zip.finish();
    }

    /** Wait until every book on the desk is written. */
    public static void finish() {
        ExecutorService h;
        synchronized (SavedBook.class) {
            h = hand;
            hand = null;
        }
        if (h == null) return;
        h.shutdown();
        try {
            while (!h.awaitTermination(30, TimeUnit.SECONDS)) LOG.warn("[MCA-BOOKS] still writing the towns' books: {} left", DESK.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Tests: how many copies wait to be written. */
    public static int waitingForTests() {
        return DESK.size();
    }

    /** Listens for the two moments the books are written there and then. (A class of its own: the event bus takes no listener whose parent listens too.) */
    public static final class Bell {

        private Bell() {}

        /** A save asked for by name (an operator before a copy is made of the world): everything is down when the game says so. */
        @SubscribeEvent
        public static void onCommand(CommandEvent event) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null && event.getParseResults().getReader().getString().contains("save-all")) atOnceTill = server.getTickCount() + 1;
        }

        @SubscribeEvent
        public static void onStopped(ServerStoppedEvent event) {
            finish();
            atOnceTill = Integer.MIN_VALUE;
            ROOM.clear();
        }
    }
}
