package com.avery.anbteditor.paper.gui;

import org.bukkit.Bukkit;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 統一管理選單 Inventory 與各槽位點擊事件綁定。
 */
public final class EditorMenuHolder implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> clickActions = new HashMap<>();

    public EditorMenuHolder(int rows, String title) {
        this.inventory = Bukkit.createInventory(this, rows * 9, GuiItems.parseAmpersand(title));
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void setButton(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
        inventory.setItem(slot, item);
        if (onClick != null) {
            clickActions.put(slot, onClick);
        } else {
            clickActions.remove(slot);
        }
    }

    public void handleClick(InventoryClickEvent event) {
        Consumer<InventoryClickEvent> action = clickActions.get(event.getRawSlot());
        if (action != null) {
            action.accept(event);
        }
    }
}
