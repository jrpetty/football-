package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * [coin96] The pedlars who come to a town flush with coin.
 *
 * <p>Coin came into a town from the traders who buy its goods, and nothing much took it out again: by its sixty-eighth day
 * Foxford had twenty-four thousand coins about it, three and a half times what it had any use for, and its prices had gone up
 * with it. A town like that is where a pedlar goes. While there is more coin about than the town has use for (TownMint.excess),
 * the folk with the fullest purses spend a little each morning on things from away: a bolt of silk, a pound of tea. The coin
 * goes with the pedlar, a twentieth of what is over in a day at the most, and nobody spends what they live on. Nothing is made
 * of it but the pleasure: no goods come into the town's stores by this.
 */
public final class Pedlars {

    private Pedlars() {}

    /** Of the coin over what the town has use for, the share that may go in a morning. */
    static final int ONE_IN = 20;
    /** A folk buys only over this many days of its own wage (thirty coins at the least), and spends at most a sixth of the rest. */
    static final int KEEP_DAYS = 10, KEEP_LEAST = 30, SPEND_ONE_IN = 6;
    /** Days between the town's news of them. */
    static final int TOLD_EVERY = 4;

    private static final String[] WARES = {
        "a bolt of silk", "a pound of tea", "a paper of pins", "a painted fan", "a looking-glass", "a string of glass beads", "a tin of pepper",
        "a map of somewhere else", "a brass whistle", "a pair of gloves too good to wear", "a clock that nearly keeps time", "a bottle of scent",
        "six oranges, in paper", "a book with the end missing", "a hat" };

    private static final String[] SAYS = {
        "I bought %s. Don't ask what for.", "The pedlar had %s. Now I have.", "%s. I saw it and that was that.",
        "I've gone and got %s. It's come a long way, that.", "Look at that: %s. You can't get those here.",
        "I only went to look, and came home with %s.", "There's a pedlar in. I've got %s and no regrets, mostly." };

    /** The morning's trade: what the folk spent, in coins. */
    public static int morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (!EconomyEra.market(id) || !MarketMaker.live(id)) return 0;
        long over = TownMint.excess(id);
        if (over < ONE_IN) return 0;
        int budget = (int) Math.min(100_000, over / ONE_IN);
        List<VillageFolkEntity> rich = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && f.isAlive() && !f.isBaby() && spare(f) >= SPEND_ONE_IN) rich.add(f);
        rich.sort(Comparator.comparingInt(VillageFolkEntity::purse).reversed().thenComparing(AssistantEntity::getUUID));
        int spent = 0, buyers = 0;
        for (VillageFolkEntity f : rich) {
            if (spent >= budget) break;
            int pay = Math.min(budget - spent, spare(f) / SPEND_ONE_IN);
            if (pay <= 0 || !f.spend(pay)) continue;
            spent += pay;
            buyers++;
            int pick = Math.floorMod(f.getUUID().hashCode() + (int) day * 31, WARES.length);
            f.brain("bought " + WARES[pick] + " of a pedlar for " + pay + (pay == 1 ? " coin" : " coins"));
            if (Math.floorMod(f.getUUID().hashCode() + day, 4) == 0) {
                String said = String.format(SAYS[Math.floorMod(f.getUUID().hashCode() / 7 + (int) day, SAYS.length)], WARES[pick]);
                FolkTalk.speak(f, Character.toUpperCase(said.charAt(0)) + said.substring(1));
            }
        }
        if (spent <= 0) return 0;
        CoinCensus.flow(id, CoinCensus.Flow.IMPORT, spent);
        String told = Ledger.note(id, "pedlars.told");
        long last = -TOLD_EVERY;
        try { if (told != null) last = Long.parseLong(told); } catch (NumberFormatException ignored) { }
        if (day - last >= TOLD_EVERY || day < last) {
            Ledger.note(id, "pedlars.told", Long.toString(day));
            Villages.tell(id, day, "pedlars came to a town with money in its pockets: " + buyers + (buyers == 1 ? " of the folk" : " folk") + " spent " + spent
                + (spent == 1 ? " coin" : " coins") + " on things from away");
        }
        return spent;
    }

    /** What this folk has over what it lives on. */
    private static int spare(VillageFolkEntity f) {
        return f.purse() - Math.max(KEEP_LEAST, KEEP_DAYS * Math.max(1, Market.wage(f)));
    }
}
