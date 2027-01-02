package com.jrpetty.mcassistant.village;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** [ages7] The next age's wants (AgeTrack) in the town's books: the tag the board's Overview and its Next age page read. */
public final class AgeTrackTag {

    private AgeTrackTag() {}

    public static CompoundTag toTag(AgeTrack.Track t) {
        CompoundTag out = new CompoundTag();
        out.putString("age", t.age());
        out.putString("next", t.next());
        out.putString("work", t.greatWork());
        ListTag rows = new ListTag();
        for (AgeTrack.Row r : t.rows()) {
            CompoundTag c = new CompoundTag();
            c.putString("label", r.label());
            c.putString("what", r.what());
            c.putString("kind", r.kind().name());
            c.putInt("have", r.have());
            c.putInt("need", r.need());
            c.putInt("of", r.of());
            c.putString("state", r.state());
            rows.add(c);
        }
        out.put("rows", rows);
        return out;
    }

    public static AgeTrack.Track fromTag(CompoundTag tag) {
        List<AgeTrack.Row> rows = new ArrayList<>();
        ListTag list = tag.getList("rows", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            rows.add(new AgeTrack.Row(c.getString("label"), c.getString("what"), AgeTrack.kind(c.getString("kind")), c.getInt("have"), c.getInt("need"),
                c.getInt("of"), c.getString("state")));
        }
        return new AgeTrack.Track(tag.getString("age"), tag.getString("next"), rows, tag.getString("work"));
    }
}
