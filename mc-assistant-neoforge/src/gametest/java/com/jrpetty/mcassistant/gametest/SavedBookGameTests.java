package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.SavedBook;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** [save489] The towns' books, written by a hand of their own. */
@GameTestHolder(McAssistantMod.MODID)
@PrefixGameTestTemplate(false)
public final class SavedBookGameTests {

    private SavedBookGameTests() {}

    private static final String EMPTY = "empty";

    /** A book of the test's: lines enough to take a while to pack. */
    private static class Sheet extends SavedBook {
        int mark;

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider p) {
            tag.putInt("mark", mark);
            for (int i = 0; i < 30000; i++) tag.putString("line" + i, "day " + i + ": " + (i * 7919L % 104729) + " coins in the till, and mark " + mark);
            return tag;
        }
    }

    /** The same, as the game itself would have written it. */
    private static final class Plain extends SavedData {
        final Sheet of;

        Plain(Sheet of) { this.of = of; }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider p) {
            return of.save(tag, p);
        }
    }

    /**
     * sb01: a book saved twice in a tick: the newer is what lies in the file, whole, and the very same as the game would have written; nothing is left on the
     * desk or beside the file. One that cannot be written is put down to be saved again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sb01_books_written")
    public static void sb01_books_written(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        Path dir = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("sb01");
        Files.createDirectories(dir);
        File file = dir.resolve("sheet.dat").toFile(), plain = dir.resolve("plain.dat").toFile();
        Sheet s = new Sheet();
        s.mark = 1;
        s.setDirty();
        long t0 = System.nanoTime();
        s.save(file, level.registryAccess());
        boolean clean = !s.isDirty();
        s.mark = 2;
        s.setDirty();
        s.save(file, level.registryAccess());
        long ours = System.nanoTime() - t0;
        int waiting = SavedBook.waitingForTests();
        SavedBook.finish();
        Plain p = new Plain(s);
        p.setDirty();
        long t1 = System.nanoTime();
        p.save(plain, level.registryAccess());
        p.setDirty();
        p.save(plain, level.registryAccess());
        long games = System.nanoTime() - t1;
        CompoundTag got = NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap()), want = NbtIo.readCompressed(plain.toPath(), NbtAccounter.unlimitedHeap());
        long files;
        try (var all = Files.list(dir)) { files = all.count(); }
        Kit.log("sb01 two saves of a book: " + ours / 1000 + " us of the server's time, the game's way " + games / 1000 + " us; " + waiting + " on the desk then; mark "
            + got.getCompound("data").getInt("mark") + " in the file; " + files + " files");
        helper.assertTrue(clean, "saved, as far as the book knows");
        helper.assertTrue(got.getCompound("data").getInt("mark") == 2, "the newer of the two: " + got.getCompound("data").getInt("mark"));
        helper.assertTrue(got.equals(want), "the same as the game writes");
        helper.assertTrue(files == 2 && SavedBook.waitingForTests() == 0, "nothing left over: " + files);
        // No folder to write it in: still to be saved.
        Sheet lost = new Sheet();
        lost.setDirty();
        lost.save(dir.resolve("nowhere").resolve("sheet.dat").toFile(), level.registryAccess());
        SavedBook.finish();
        helper.succeedWhen(() -> helper.assertTrue(lost.isDirty(), "a book that could not be written is put down to be saved again"));
    }
}
