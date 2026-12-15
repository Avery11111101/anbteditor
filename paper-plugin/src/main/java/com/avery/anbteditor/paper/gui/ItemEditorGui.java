package com.avery.anbteditor.paper.gui;

import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetLocator;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 為主手物品提供視覺化編輯與 SNBT 讀寫介面。
 */
public final class ItemEditorGui {

    private final MainMenuGui mainMenu;
    private final ChatInputManager chatInput;

    public ItemEditorGui(MainMenuGui mainMenu, ChatInputManager chatInput) {
        this.mainMenu = mainMenu;
        this.chatInput = chatInput;
    }

    public void open(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() == Material.AIR) {
            player.closeInventory();
            player.sendMessage(Component.text("[ANbtEditor] 請先將要編輯的物品拿在主手上。", NamedTextColor.RED));
            return;
        }

        ItemMeta meta = hand.getItemMeta();
        int slot = player.getInventory().getHeldItemSlot();
        TargetLocator locator = new TargetLocator(TargetType.INVENTORY_SLOT, slot, null, 0, 0, 0);

        EditorMenuHolder menu = new EditorMenuHolder(5, "&b&l物品編輯器 &8- &f" + hand.getType().name());
        GuiItems.fillBorder(menu.getInventory());

        menu.setButton(4, hand.clone(), null);

        String currentName = (meta != null && meta.hasDisplayName()) ? GuiItems.toAmpersand(meta.displayName()) : "&8(預設名稱)";
        menu.setButton(19, GuiItems.button(
                Material.NAME_TAG,
                "&e修改顯示名稱",
                List.of("&7目前: &f" + currentName, "", "&e▶ 點擊輸入新名稱（支援 & 顏色碼）", "&7輸入 &cclear &7可恢復預設")
        ), e -> chatInput.requestInput(player, "修改物品顯示名稱", "支援 & 顏色碼，例如 &b&l神劍；輸入 clear 可清除名稱", input -> {
            ItemStack target = player.getInventory().getItemInMainHand();
            if (target.getType() != Material.AIR) {
                ItemMeta m = target.getItemMeta();
                if (m != null) {
                    m.displayName(input.equalsIgnoreCase("clear") ? null : GuiItems.parseAmpersand(input));
                    target.setItemMeta(m);
                }
            }
            open(player);
        }, () -> open(player)));

        int loreCount = (meta != null && meta.hasLore() && meta.lore() != null) ? meta.lore().size() : 0;
        menu.setButton(20, GuiItems.button(
                Material.WRITABLE_BOOK,
                "&e編輯 Lore 說明",
                List.of("&7目前行數: &f" + loreCount, "", "&e左鍵: &f新增一行 Lore", "&e右鍵: &f刪除最後一行", "&cShift+右鍵: &f清空所有 Lore")
        ), e -> {
            ItemStack target = player.getInventory().getItemInMainHand();
            ItemMeta m = target.getItemMeta();
            if (target.getType() == Material.AIR || m == null) {
                return;
            }
            List<Component> lore = m.hasLore() && m.lore() != null ? new ArrayList<>(m.lore()) : new ArrayList<>();
            if (e.isShiftClick() && e.isRightClick()) {
                m.lore(null);
                target.setItemMeta(m);
                open(player);
            } else if (e.isRightClick()) {
                if (!lore.isEmpty()) {
                    lore.remove(lore.size() - 1);
                    m.lore(lore.isEmpty() ? null : lore);
                    target.setItemMeta(m);
                }
                open(player);
            } else if (e.isLeftClick()) {
                chatInput.requestInput(player, "新增 Lore 說明行", "支援 & 顏色碼", input -> {
                    ItemStack t = player.getInventory().getItemInMainHand();
                    ItemMeta tm = t.getItemMeta();
                    if (t.getType() != Material.AIR && tm != null) {
                        List<Component> cur = tm.hasLore() && tm.lore() != null ? new ArrayList<>(tm.lore()) : new ArrayList<>();
                        cur.add(GuiItems.parseAmpersand(input));
                        tm.lore(cur);
                        t.setItemMeta(tm);
                    }
                    open(player);
                }, () -> open(player));
            }
        });

        menu.setButton(21, GuiItems.button(
                Material.CHEST,
                "&e調整物品數量",
                List.of("&7目前數量: &f" + hand.getAmount(), "", "&e左鍵: &f+1  &e右鍵: &f-1", "&eShift+左鍵: &f設為 64", "&eShift+右鍵: &f設為 1")
        ), e -> {
            ItemStack target = player.getInventory().getItemInMainHand();
            if (target.getType() == Material.AIR) {
                return;
            }
            int next = target.getAmount();
            if (e.isShiftClick() && e.isLeftClick()) {
                next = 64;
            } else if (e.isShiftClick() && e.isRightClick()) {
                next = 1;
            } else if (e.isLeftClick()) {
                next = Math.min(99, next + 1);
            } else if (e.isRightClick()) {
                next = Math.max(1, next - 1);
            }
            target.setAmount(next);
            open(player);
        });

        boolean unbreakable = meta != null && meta.isUnbreakable();
        menu.setButton(22, GuiItems.button(
                Material.BEDROCK,
                "&e無法破壞 (Unbreakable)",
                List.of("&7目前狀態: " + (unbreakable ? "&a開啟" : "&c關閉"), "", "&e▶ 點擊切換"),
                unbreakable
        ), e -> {
            ItemStack target = player.getInventory().getItemInMainHand();
            ItemMeta m = target.getItemMeta();
            if (m != null) {
                m.setUnbreakable(!m.isUnbreakable());
                target.setItemMeta(m);
            }
            open(player);
        });

        menu.setButton(23, GuiItems.button(
                Material.ENCHANTING_TABLE,
                "&d附魔編輯器",
                List.of("&7目前附魔數量: &f" + hand.getEnchantments().size(), "", "&e▶ 點擊開啟附魔清單")
        ), e -> new EnchantmentPickerGui(this, chatInput, 0).open(player));

        boolean glint = hasGlintOverride(meta);
        boolean hideEnchants = meta != null && meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS);
        menu.setButton(24, GuiItems.button(
                Material.NETHER_STAR,
                "&e外觀與提示切換",
                List.of(
                        "&7發光覆蓋: " + (glint ? "&a強制發光" : "&7預設"),
                        "&7隱藏附魔字樣: " + (hideEnchants ? "&a是" : "&c否"),
                        "",
                        "&e左鍵: &f切換強制發光",
                        "&e右鍵: &f切換隱藏附魔"
                ),
                glint
        ), e -> {
            ItemStack target = player.getInventory().getItemInMainHand();
            ItemMeta m = target.getItemMeta();
            if (m != null) {
                if (e.isLeftClick()) {
                    m.setEnchantmentGlintOverride(hasGlintOverride(m) ? null : Boolean.TRUE);
                } else if (e.isRightClick()) {
                    if (m.hasItemFlag(ItemFlag.HIDE_ENCHANTS)) {
                        m.removeItemFlags(ItemFlag.HIDE_ENCHANTS);
                    } else {
                        m.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                    }
                }
                target.setItemMeta(m);
            }
            open(player);
        });

        boolean isDamageable = meta instanceof Damageable;
        menu.setButton(25, GuiItems.button(
                Material.ANVIL,
                "&e耐久度修復",
                List.of(
                        isDamageable ? "&7目前損耗: &f" + ((Damageable) meta).getDamage() : "&8此物品無耐久度",
                        "",
                        "&e▶ 點擊修復至滿耐久"
                )
        ), e -> {
            ItemStack target = player.getInventory().getItemInMainHand();
            ItemMeta m = target.getItemMeta();
            if (m instanceof Damageable d) {
                d.setDamage(0);
                target.setItemMeta(m);
            }
            open(player);
        });

        menu.setButton(29, GuiItems.button(
                Material.PAPER,
                "&a匯出 SNBT 到聊天欄",
                List.of("&7在聊天欄顯示此物品的 SNBT，", "&7並附帶「點擊複製」按鈕。")
        ), e -> {
            player.closeInventory();
            GuiItems.sendSnbtToChat(player, "主手物品", locator);
        });

        menu.setButton(31, GuiItems.button(
                Material.COMMAND_BLOCK,
                "&6套用完整 SNBT（覆蓋）",
                List.of("&7在聊天欄輸入完整 CompoundTag SNBT", "&7以取代目前的物品資料。")
        ), e -> chatInput.requestInput(player, "輸入完整物品 SNBT", "需為 {...} 格式，建議先匯出修改後貼上", input -> {
            try {
                String msg = NbtTargetHandler.applySnbt(player, locator, input, false);
                player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
            } catch (TargetException te) {
                player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
            }
            open(player);
        }, () -> open(player)));

        menu.setButton(33, GuiItems.button(
                Material.REPEATING_COMMAND_BLOCK,
                "&b合併 SNBT 補丁（局部修改）",
                List.of("&7在聊天欄輸入部分 SNBT，", "&7與現有物品 NBT 合併套用。")
        ), e -> chatInput.requestInput(player, "輸入要合併的物品 SNBT", "例如 {count:10}", input -> {
            try {
                String msg = NbtTargetHandler.applySnbt(player, locator, input, true);
                player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
            } catch (TargetException te) {
                player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
            }
            open(player);
        }, () -> open(player)));

        menu.setButton(40, GuiItems.button(Material.BARRIER, "&c返回主選單", List.of()),
                e -> mainMenu.open(player));

        player.openInventory(menu.getInventory());
    }

    private static boolean hasGlintOverride(ItemMeta meta) {
        return meta != null && meta.hasEnchantmentGlintOverride() && Boolean.TRUE.equals(meta.getEnchantmentGlintOverride());
    }
}
