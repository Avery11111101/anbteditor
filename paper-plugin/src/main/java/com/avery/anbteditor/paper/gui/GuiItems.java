package com.avery.anbteditor.paper.gui;

import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetLocator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 提供選單圖示建構、顏色字串轉換與聊天欄 SNBT 輸出工具。
 */
public final class GuiItems {

    private static final LegacyComponentSerializer AMPERSAND = LegacyComponentSerializer.legacyAmpersand();

    private GuiItems() {
    }

    public static ItemStack button(Material material, String name, List<String> loreLines) {
        return button(material, AMPERSAND.deserialize(name), loreLines, false);
    }

    public static ItemStack button(Material material, String name, List<String> loreLines, boolean glow) {
        return button(material, AMPERSAND.deserialize(name), loreLines, glow);
    }

    public static ItemStack button(Material material, Component name, List<String> loreLines, boolean glow) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(noItalic(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(noItalic(AMPERSAND.deserialize(line)));
                }
                meta.lore(lore);
            }
            if (glow) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public static ItemStack filler() {
        return button(Material.GRAY_STAINED_GLASS_PANE, "&8 ", List.of());
    }

    public static void fillBorder(Inventory inv) {
        int size = inv.getSize();
        ItemStack pane = filler();
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == (size / 9) - 1 || col == 0 || col == 8) {
                if (inv.getItem(i) == null) {
                    inv.setItem(i, pane);
                }
            }
        }
    }

    public static Component parseAmpersand(String input) {
        return noItalic(AMPERSAND.deserialize(input));
    }

    public static String toAmpersand(Component component) {
        if (component == null) {
            return "";
        }
        return AMPERSAND.serialize(component);
    }

    public static Component noItalic(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static void sendSnbtToChat(Player player, String title, TargetLocator locator) {
        try {
            String snbt = NbtTargetHandler.readSnbt(player, locator);
            String preview = snbt.length() > 300 ? snbt.substring(0, 300) + "... (" + snbt.length() + " 字元)" : snbt;
            Component copyBtn = Component.text("[點擊複製完整 SNBT]", NamedTextColor.GREEN, TextDecoration.BOLD)
                    .clickEvent(ClickEvent.copyToClipboard(snbt))
                    .hoverEvent(HoverEvent.showText(Component.text("點擊複製到剪貼簿", NamedTextColor.GRAY)));

            player.sendMessage(Component.text("▶ [ANbtEditor] " + title + " SNBT ", NamedTextColor.GOLD).append(copyBtn));
            player.sendMessage(Component.text(preview, NamedTextColor.GRAY));
        } catch (TargetException te) {
            player.sendMessage(Component.text("[ANbtEditor] 讀取失敗: " + te.getMessage(), NamedTextColor.RED));
        }
    }
}
