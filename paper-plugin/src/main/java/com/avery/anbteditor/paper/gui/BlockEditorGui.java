package com.avery.anbteditor.paper.gui;

import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetLocator;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * 方塊實體的 SNBT 檢視與修改介面。
 */
public final class BlockEditorGui {

    private final MainMenuGui mainMenu;
    private final ChatInputManager chatInput;
    private final Block block;

    public BlockEditorGui(MainMenuGui mainMenu, ChatInputManager chatInput, Block block) {
        this.mainMenu = mainMenu;
        this.chatInput = chatInput;
        this.block = block;
    }

    public void open(Player player) {
        TargetLocator locator = new TargetLocator(TargetType.BLOCK_POS, -1, null, block.getX(), block.getY(), block.getZ());

        try {
            // 先預先檢查是否為有效方塊實體
            NbtTargetHandler.readRawNbt(player, locator);
        } catch (TargetException te) {
            player.closeInventory();
            player.sendMessage(Component.text("[ANbtEditor] " + te.getMessage(), NamedTextColor.RED));
            return;
        }

        EditorMenuHolder menu = new EditorMenuHolder(3, "&e&l方塊實體 &8- &f" + block.getType().name());
        GuiItems.fillBorder(menu.getInventory());

        menu.setButton(4, GuiItems.button(
                block.getType().isItem() ? block.getType() : Material.CHEST,
                "&e方塊資訊",
                List.of("&7類型: &f" + block.getType(), "&7座標: &f" + block.getX() + ", " + block.getY() + ", " + block.getZ())
        ), null);

        menu.setButton(11, GuiItems.button(
                Material.PAPER,
                "&a匯出 SNBT 到聊天欄",
                List.of("&7輸出方塊實體 SNBT 並附帶「點擊複製」。")
        ), e -> {
            player.closeInventory();
            GuiItems.sendSnbtToChat(player, "方塊實體 (" + block.getX() + ", " + block.getY() + ", " + block.getZ() + ")", locator);
        });

        menu.setButton(13, GuiItems.button(
                Material.REPEATING_COMMAND_BLOCK,
                "&b合併 SNBT 補丁",
                List.of("&7輸入部分 SNBT，與現有方塊資料合併。")
        ), e -> chatInput.requestInput(player, "輸入要合併的方塊實體 SNBT", "例如 {CustomName:'\"我的箱子\"'}", input -> {
            try {
                String msg = NbtTargetHandler.applySnbt(player, locator, input, true);
                player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
            } catch (TargetException te) {
                player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
            }
            open(player);
        }, () -> open(player)));

        menu.setButton(15, GuiItems.button(
                Material.COMMAND_BLOCK,
                "&6覆蓋完整 SNBT",
                List.of("&c注意：將覆蓋此方塊實體的完整 NBT。")
        ), e -> chatInput.requestInput(player, "輸入完整方塊實體 SNBT", "請確認格式正確", input -> {
            try {
                String msg = NbtTargetHandler.applySnbt(player, locator, input, false);
                player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
            } catch (TargetException te) {
                player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
            }
            open(player);
        }, () -> open(player)));

        menu.setButton(22, GuiItems.button(Material.BARRIER, "&c返回主選單", List.of()),
                e -> mainMenu.open(player));

        player.openInventory(menu.getInventory());
    }
}
