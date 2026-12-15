package com.avery.anbteditor.paper.gui;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 動態讀取伺服器 Enchantment 註冊表的分頁附魔編輯器（絕不硬編碼附魔清單）。
 */
public final class EnchantmentPickerGui {

    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ItemEditorGui parent;
    private final ChatInputManager chatInput;
    private final int page;

    public EnchantmentPickerGui(ItemEditorGui parent, ChatInputManager chatInput, int page) {
        this.parent = parent;
        this.chatInput = chatInput;
        this.page = Math.max(0, page);
    }

    public void open(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() == Material.AIR) {
            player.closeInventory();
            player.sendMessage(Component.text("[ANbtEditor] 主手沒有物品。", NamedTextColor.RED));
            return;
        }

        List<Enchantment> allEnchants = new ArrayList<>();
        RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).forEach(allEnchants::add);
        allEnchants.sort(Comparator.comparing(e -> e.getKey().toString()));

        int perPage = CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) allEnchants.size() / perPage));
        int currentPage = Math.min(page, totalPages - 1);

        EditorMenuHolder menu = new EditorMenuHolder(6, "&5&l附魔編輯器 &8(" + (currentPage + 1) + "/" + totalPages + ")");
        GuiItems.fillBorder(menu.getInventory());

        int start = currentPage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= allEnchants.size()) {
                break;
            }
            Enchantment ench = allEnchants.get(idx);
            int level = hand.getEnchantmentLevel(ench);
            boolean active = level > 0;

            List<String> lore = List.of(
                    "&7ID: &f" + ench.getKey(),
                    "&7目前等級: " + (active ? "&a" + level : "&8未套用"),
                    "",
                    "&e左鍵: &f+1 等級",
                    "&e右鍵: &f-1 等級",
                    "&eShift+左鍵: &f輸入指定等級",
                    "&cShift+右鍵: &f移除附魔"
            );

            Component title = Component.text(active ? "✦ " : "", NamedTextColor.LIGHT_PURPLE)
                    .append(ench.description().color(active ? NamedTextColor.AQUA : NamedTextColor.WHITE));

            menu.setButton(CONTENT_SLOTS[i], GuiItems.button(
                    active ? Material.ENCHANTED_BOOK : Material.BOOK,
                    title,
                    lore,
                    active
            ), event -> {
                ItemStack current = player.getInventory().getItemInMainHand();
                if (current.getType() == Material.AIR) {
                    player.closeInventory();
                    return;
                }
                int curLevel = current.getEnchantmentLevel(ench);
                if (event.isShiftClick() && event.isRightClick()) {
                    current.removeEnchantment(ench);
                    open(player);
                } else if (event.isShiftClick() && event.isLeftClick()) {
                    chatInput.requestInput(player, "設定附魔等級 (" + ench.getKey().getKey() + ")", "請輸入 0 ~ 255 的整數（0 代表移除）", input -> {
                        try {
                            int parsed = Integer.parseInt(input);
                            ItemStack target = player.getInventory().getItemInMainHand();
                            if (target.getType() != Material.AIR) {
                                if (parsed <= 0) {
                                    target.removeEnchantment(ench);
                                } else {
                                    target.addUnsafeEnchantment(ench, Math.min(255, parsed));
                                }
                            }
                        } catch (NumberFormatException ex) {
                            player.sendMessage(Component.text("[ANbtEditor] 請輸入有效的整數。", NamedTextColor.RED));
                        }
                        open(player);
                    }, () -> open(player));
                } else if (event.isLeftClick()) {
                    current.addUnsafeEnchantment(ench, Math.min(255, curLevel + 1));
                    open(player);
                } else if (event.isRightClick()) {
                    if (curLevel <= 1) {
                        current.removeEnchantment(ench);
                    } else {
                        current.addUnsafeEnchantment(ench, curLevel - 1);
                    }
                    open(player);
                }
            });
        }

        if (currentPage > 0) {
            menu.setButton(45, GuiItems.button(Material.ARROW, "&e◀ 上一頁", List.of()),
                    e -> new EnchantmentPickerGui(parent, chatInput, currentPage - 1).open(player));
        }

        menu.setButton(49, GuiItems.button(Material.BARRIER, "&c返回物品編輯", List.of()),
                e -> parent.open(player));

        if (currentPage + 1 < totalPages) {
            menu.setButton(53, GuiItems.button(Material.ARROW, "&e下一頁 ▶", List.of()),
                    e -> new EnchantmentPickerGui(parent, chatInput, currentPage + 1).open(player));
        }

        player.openInventory(menu.getInventory());
    }
}
