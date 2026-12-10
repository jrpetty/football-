package com.jrpetty.mcassistant.menu;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * The screen menu behind the right-click GUI. Lays out the assistant's pack as a
 * player's (27 and a hotbar row of 9 under them; a Player AI Assistant's 27 only),
 * its equipment (6, a column on the right: armour, then both hands) and the player's
 * own inventory, and routes the
 * on-screen control buttons (Stop / Follow / Stay / Guard / Deposit / Come)
 * through clickMenuButton so they run server-side on the real entity.
 */
public class AssistantMenu extends AbstractContainerMenu {

    // Button id fired by the screen's Stash widget (AssistantActions.STASH).
    public static final int BTN_DEPOSIT = 4;

    /** [pack36] Where things sit: the pack's 27 from y 18, its hotbar row at 76, the gear column at x 178. */
    public static final int HOTBAR_Y = 76, GEAR_X = 178;

    private final Container container;
    @Nullable private final AssistantEntity assistant;
    /** How many of the container's slots are its pack (36, or 27); the {@link AssistantInventoryContainer#EQUIP} after are its gear. */
    private final int pack;

    // ----- server-side constructor (has the real entity) -----
    public AssistantMenu(int containerId, Inventory playerInv, AssistantEntity assistant) {
        this(containerId, playerInv, assistant, new AssistantInventoryContainer(assistant), assistant.getInventoryItems().size());
    }

    // ----- client-side constructor (entity id arrives in the buffer) -----
    public AssistantMenu(int containerId, Inventory playerInv, RegistryFriendlyByteBuf buf) {
        this(containerId, playerInv, resolve(playerInv, buf.readVarInt()), null, buf.readVarInt());
    }

    private AssistantMenu(int containerId, Inventory playerInv, @Nullable AssistantEntity assistant, @Nullable Container serverContainer, int pack) {
        super(com.jrpetty.mcassistant.McAssistantMod.ASSISTANT_MENU.get(), containerId);
        this.assistant = assistant;
        // The server says how big the pack is, so both sides lay out the same slots even before the entity is known here.
        this.pack = pack;
        this.container = serverContainer != null ? serverContainer
            : (assistant != null && assistant.getInventoryItems().size() == pack ? new AssistantInventoryContainer(assistant)
                : new net.minecraft.world.SimpleContainer(pack + AssistantInventoryContainer.EQUIP));

        // Pack: 3 rows x 9 top-left, and the hotbar row (slots 27..35) under them, as a player's inventory.
        for (int i = 0; i < pack; i++) {
            int row = i / 9, col = i % 9;
            this.addSlot(new Slot(container, i, 8 + col * 18, row < 3 ? 18 + row * 18 : HOTBAR_Y + (row - 3) * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return mayHandle(playerInv.player);
                }

                @Override
                public boolean mayPickup(Player player) {
                    return mayHandle(player);
                }
            });
        }

        // Equipment: a column of 6 on the right (helmet, chest, legs, boots, main hand, off hand).
        for (int i = 0; i < AssistantInventoryContainer.EQUIP; i++) {
            final EquipmentSlot eq = AssistantInventoryContainer.EQUIPMENT[i];
            this.addSlot(new Slot(container, pack + i, GEAR_X, 18 + i * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return mayHandle(playerInv.player) && acceptsEquipment(assistant, eq, stack);
                }

                @Override
                public boolean mayPickup(Player player) {
                    return mayHandle(player);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }

        // Player inventory (3 rows) + hotbar. Left low enough for two button rows.
        int invY = 150; // leaves room for the specialisation + area rows above ([screens13] the empty band taken out: fits 240 high)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, invY + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, invY + 58));
        }
    }

    @Nullable
    private static AssistantEntity resolve(Inventory playerInv, int entityId) {
        Entity e = playerInv.player.level().getEntity(entityId);
        return e instanceof AssistantEntity a ? a : null;
    }

    private static boolean acceptsEquipment(@Nullable AssistantEntity assistant, EquipmentSlot slot, ItemStack stack) {
        if (stack.isEmpty()) return true;
        if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) return true;
        // Armor slots: only accept an item that would actually go in that slot.
        if (assistant != null) {
            return assistant.getEquipmentSlotForItem(stack) == slot;
        }
        return true;
    }

    /** How many slots of its pack the screen draws (36, or a Player AI Assistant's 27). */
    public int pack() {
        return pack;
    }

    @Nullable
    public AssistantEntity getAssistant() {
        return assistant;
    }

    /** May this player put things in and take things out? Only the owner may.
     *  Anyone else is looking through a window: a settlement's people can be
     *  inspected by whoever walks up, and must not be robbed by them. */
    private boolean mayHandle(@Nullable Player player) {
        if (assistant == null || player == null) return true;
        // The owner is not known to the client, so only the server can say no;
        // a refused click is put right by the server's next sync.
        if (player.level().isClientSide) return true;
        return assistant.isOwner(player);
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        // One implementation of every order, shared with the Orders screen.
        if (assistant == null) return false;
        return com.jrpetty.mcassistant.AssistantActions.apply(assistant, player, id);
    }

    // Shift-click movement between the assistant's slots and the player's.
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        if (!mayHandle(player)) return result;              // look, don't touch
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) return result;

        ItemStack stack = slot.getItem();
        result = stack.copy();

        final int assistantEnd = pack + AssistantInventoryContainer.EQUIP; // 42 (a Player AI Assistant's 33)
        final int playerEnd = this.slots.size(); // and the player's 36

        if (index < assistantEnd) {
            // From the assistant -> into the player's inventory.
            if (!this.moveItemStackTo(stack, assistantEnd, playerEnd, true)) return ItemStack.EMPTY;
        } else {
            // From the player -> try the assistant's pack.
            if (!this.moveItemStackTo(stack, 0, pack, false)) return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return result;
    }
}
