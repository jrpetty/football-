package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.InventionTree.Invention;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Locale;

/**
 * [citizen2] Your say in town (page "say"): the things a citizen puts in, by buttons. Before it these were done only by typing
 * a command (a server may ban them) or from a book page with no buttons: urging the taxes lower or higher, the leader's own
 * tax levers, an invention suggested to the scholars (or, for the leader, picked), sponsored or given a book, coin given to
 * the town's wonder, a knight's style and its vote on the taxes, and how a border crossed is told.
 * <ul>
 * <li><b>Taxes:</b> each lever as it stands; Urge lower, Urge higher (said to the town, heard and passed on); the leader's
 *     rates 0 to 3 on each lever.</li>
 * <li><b>Learning:</b> what the scholars are at and how far; the inventions open now, each with Suggest (or Pick, the
 *     leader's); sponsor them; give the book in your hand.</li>
 * <li><b>The wonder:</b> how it stands, and coin given to it.</li>
 * <li><b>A knight's:</b> Sir, Dame or Knight; its vote on the taxes.</li>
 * <li><b>Borders:</b> told on the screen, above the hotbar, or not at all.</li>
 * </ul>
 */
public final class YourSay implements PlayerLife.Page {

    static final String[][] TABS = { { "taxes", "Taxes" }, { "learning", "Learning" }, { "wonder", "The wonder" }, { "knight", "A knight's" }, { "borders", "Borders" } };
    static final String[] GIFTS = { "5", "10", "20", "50" };

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        LifePage page = new LifePage("say", "Your say in town", v == null ? "No town near" : "What you put to " + Villages.name(v.id()) + ", and what you put in", p.registryAccess());
        if (c.tab.isEmpty()) c.tab = "taxes";
        for (String[] t : TABS) page.tab(t[0], t[1], c.tab.equals(t[0]));
        if (v == null) { page.text("Walk into a town to have a say in it.", 4); return page; }
        PropertyBook.confirmBox(page, c);
        switch (c.tab) {
            case "learning" -> learning(level, p, v, page);
            case "wonder" -> wonder(level, v, page);
            case "knight" -> knight(p, v, page);
            case "borders" -> borders(p, page);
            default -> taxes(p, v, page);
        }
        return page;
    }

    void taxes(ServerPlayer p, Villages.Village v, LifePage page) {
        boolean leads = PlayerLeader.leads(v.id(), p.getUUID());
        page.heading("The taxes as they stand");
        for (TaxBook.Lever l : TaxBook.Lever.values()) {
            int r = TaxBook.rate(v.id(), l);
            LifePage.Row row = page.row(new ItemStack(Items.GOLD_NUGGET), Commerce.capital(l.words), l.does + ".", TaxBook.words(l, r));
            if (leads) for (int n = 0; n <= 3; n++) row.button(Integer.toString(n), "set", LifePage.args("lever", l.name(), "rate", n), n != r, "It stands at " + n);
        }
        page.text(leads ? "Yours to set, 0 (none) to 3 (heavy). The town feels each change, and says so."
            : "The council sets them. You can tell the town what you think: it's heard, and passed on.", 4);
        boolean live = CivicLand.live();
        String notYet = "The town levies no taxes yet: nothing to urge";
        page.buttons().button("The taxes should be lower", "urge", LifePage.args("way", "lower"), live, notYet)
            .button("The taxes should be higher", "urge", LifePage.args("way", "higher"), live, notYet);
        page.buttons().button("Pay what I owe", "pay", null);
    }

    void learning(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        boolean leads = PlayerLeader.leads(v.id(), p.getUUID());
        Invention now = Inventions.current(v.id());
        page.heading("The scholars");
        page.text(now == null ? "The scholars aren't at anything just now; the next choice is made in the morning."
            : "At " + now.title + ": " + Inventions.progress(v.id()) + " of " + now.cost + " learning, about "
            + Inventions.daysLeft(level, v.id(), level.getDayTime() / 24000L) + " days to go.", 4);
        List<Invention> open = Inventions.openNow(v.id());
        page.heading(leads ? "Open now: pick the next" : "Open now: suggest one");
        if (open.isEmpty()) page.text("Nothing new is open to the town yet.", 4);
        int shown = 0;
        for (Invention i : open) {
            if (shown++ >= 10) break;
            page.row(new ItemStack(Items.WRITABLE_BOOK), i.title, i.effect + " (" + i.cost + " learning).", i == now ? "under way" : "")
                .button(leads ? "Pick" : "Suggest", leads ? "pick" : "suggest", LifePage.args("id", i.id()), i != now, "The scholars are at it");
        }
        page.heading("Help them along");
        page.choice("coins", "Sponsor", GIFTS, TradeDesk.labels(GIFTS, "c"), "10");
        ItemStack held = p.getMainHandItem();
        boolean book = held.is(Items.BOOK) || held.is(Items.WRITTEN_BOOK) || held.is(Items.ENCHANTED_BOOK) || held.is(Items.WRITABLE_BOOK);
        page.buttons().button("Sponsor", "sponsor", null, now != null, "The scholars have nothing in hand to sponsor yet").primary()
            .button("Give the book in my hand", "give", null, book, "Hold a book (plain, written or enchanted)");
    }

    void wonder(ServerLevel level, Villages.Village v, LifePage page) {
        page.heading("The town's wonder");
        for (String line : TownWonders.status(level, v)) page.text(line, 4);
        page.choice("coins", "Give", GIFTS, TradeDesk.labels(GIFTS, "c"), "10");
        page.buttons().button("Give it to the wonder", "wonder", null).primary();
    }

    void knight(ServerPlayer p, Villages.Village v, LifePage page) {
        page.heading("A knight's own");
        if (!Knights.isKnight(v.id(), p.getUUID())) {
            page.text("You're not a knight of " + Villages.name(v.id()) + ". The leader dubs those who serve the town well; "
                + "a knight keeps a retinue, a manor, a style and a vote on the taxes.", 4);
            return;
        }
        page.text("Your style: " + Knights.style(p.getUUID()).word + ".", 4);
        LifePage.Row r = page.buttons();
        for (Knights.Style s : Knights.Style.values()) r.button(s.word, "style", LifePage.args("s", s.name()), Knights.style(p.getUUID()) != s, "It's yours already");
        page.heading("Your vote on the taxes");
        page.buttons().button("Lower", "kvote", LifePage.args("c", -1)).button("Keep", "kvote", LifePage.args("c", 0)).button("Raise", "kvote", LifePage.args("c", 1));
        page.buttons().button("Retinue and manor: the Town Hall's Office tab", "hall", null);
    }

    void borders(ServerPlayer p, LifePage page) {
        page.heading("Crossing a border");
        String now = Borders.notices(p);
        page.text("When you cross from one town's land to another's: " + (now.equals("off") ? "you aren't told." : now.equals("bar") ? "you're told above the hotbar."
            : "you're told across the screen."), 4);
        page.buttons().button("Across the screen", "notices", LifePage.args("m", "title"), !now.equals("title"), "That's how it is")
            .button("Above the hotbar", "notices", LifePage.args("m", "bar"), !now.equals("bar"), "That's how it is")
            .button("Not at all", "notices", LifePage.args("m", "off"), !now.equals("off"), "That's how it is");
    }

    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) return "!No town here.";
        String common = PropertyBook.common(p, c, action, args, this);
        if (common != null) return common;
        CompoundTag f = args.getCompound("f");
        switch (action) {
            case "urge" -> {
                if (!CivicLand.live()) return "!The town levies no taxes yet: there's nothing to urge.";
                VillageFolkEntity folk = null;
                for (AssistantEntity a : Villages.folkOf(v.id())) if (a instanceof VillageFolkEntity x && !x.isBaby()) { folk = x; break; }
                if (folk == null) return "!There's nobody of the town to tell.";
                String said = CivicLand.talk(folk, p, args.getString("way").equals("lower") ? "The taxes should be lower" : "The taxes should be higher");
                return said == null ? "Nobody's listening just now." : folk.displayNameCap() + ": " + said;
            }
            case "set" -> {
                if (!PlayerLeader.leads(v.id(), p.getUUID())) return "!Only the one who leads the town sets the taxes.";
                TaxBook.Lever l = TaxBook.Lever.named(args.getString("lever").toLowerCase(Locale.ROOT));
                if (l == null) return "!Which tax?";
                int now = TaxBook.set(level, v, l, Math.max(0, Math.min(3, args.getInt("rate"))), "by the word of " + p.getGameProfile().getName());
                return Villages.name(v.id()) + "'s " + l.words + " is " + TaxBook.words(l, now) + ".";
            }
            case "pay" -> { return TaxBook.pay(level, v.id(), p); }
            case "suggest", "pick" -> {
                Invention i = invention(args.getString("id"));
                if (i == null) return "!No such invention.";
                if (action.equals("pick")) {
                    if (!PlayerLeader.leads(v.id(), p.getUUID())) return "!Only the town's leader chooses what its scholars take up. Suggest it instead.";
                    return Inventions.pick(level, v.id(), i, p.getGameProfile().getName());
                }
                return Inventions.suggest(level, v, p.getGameProfile().getName(), i);
            }
            case "sponsor" -> {
                int n = ShopPage.parse(f.getString("coins"), 10);
                if (n > 20 && !args.getBoolean("sure")) return PropertyBook.ask(c, "sponsor", LifePage.args("f", f), "Give " + n + "c to the scholars?", "Sponsor " + n + "c");
                return Inventions.sponsor(level, v, p, n);
            }
            case "give" -> { return Inventions.donate(level, v, p, p.getMainHandItem()); }
            case "wonder" -> {
                int n = ShopPage.parse(f.getString("coins"), 10);
                if (n > 20 && !args.getBoolean("sure")) return PropertyBook.ask(c, "wonder", LifePage.args("f", f), "Give " + n + "c to the town's wonder?", "Give " + n + "c");
                return TownWonders.donate(level, v, p, n);
            }
            case "style" -> {
                Knights.Style s = Knights.Style.named(args.getString("s").toLowerCase(Locale.ROOT));
                return s == null ? "!Sir, Dame or Knight?" : Knights.setStyle(p, s);
            }
            case "kvote" -> { return Knights.vote(v.id(), p.getUUID(), args.getInt("c")); }
            case "notices" -> {
                String m = args.getString("m");
                if (!m.equals("off") && !m.equals("bar")) m = "title";
                Borders.notices(p, m);
                return switch (m) {
                    case "off" -> "You won't be told when you cross a border.";
                    case "bar" -> "You'll be told above your hotbar when you cross a border.";
                    default -> "You'll be told across the screen when you cross a border.";
                };
            }
            case "hall" -> { TownHall.open(p, "office"); return "#open:"; }
            default -> { return null; }
        }
    }

    static Invention invention(String id) {
        for (Invention i : Invention.values()) if (i.id().equals(id)) return i;
        return null;
    }
}
