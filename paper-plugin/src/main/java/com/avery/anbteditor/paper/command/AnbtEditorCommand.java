package com.avery.anbteditor.paper.command;

import com.avery.anbteditor.paper.gui.BlockEditorGui;
import com.avery.anbteditor.paper.gui.ChatInputManager;
import com.avery.anbteditor.paper.gui.EntityPlayerGui;
import com.avery.anbteditor.paper.gui.GuiItems;
import com.avery.anbteditor.paper.gui.ItemEditorGui;
import com.avery.anbteditor.paper.gui.MainMenuGui;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetLocator;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * `/anbteditor` 指令處理器，讓未安裝客戶端模組的玩家也能操作視覺化 GUI 與 SNBT。
 */
public final class AnbtEditorCommand implements TabExecutor {

    private final ChatInputManager chatInput;
    private final MainMenuGui mainMenu;

    public AnbtEditorCommand(ChatInputManager chatInput, MainMenuGui mainMenu) {
        this.chatInput = chatInput;
        this.mainMenu = mainMenu;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("[ANbtEditor] 此指令僅限玩家在遊戲內使用。", NamedTextColor.RED));
            return true;
        }
        if (NbtTargetHandler.computeCapabilityMask(player) == 0 && !player.hasPermission("anbteditor.use")) {
            player.sendMessage(Component.text("[ANbtEditor] 權限不足。", NamedTextColor.RED));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            mainMenu.open(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "item" -> handleItem(player);
            case "entity" -> handleEntity(player);
            case "block" -> handleBlock(player);
            case "player" -> handlePlayer(player, args);
            case "snbt" -> handleSnbt(player, args);
            case "help" -> sendHelp(player, label);
            default -> {
                player.sendMessage(Component.text("[ANbtEditor] 未知子指令，輸入 /" + label + " help 查看說明。", NamedTextColor.RED));
                yield true;
            }
        };
    }

    private boolean handleItem(Player player) {
        if (!NbtTargetHandler.hasPermission(player, TargetType.INVENTORY_SLOT)) {
            player.sendMessage(Component.text("[ANbtEditor] 權限不足 (anbteditor.use.item)", NamedTextColor.RED));
            return true;
        }
        new ItemEditorGui(mainMenu, chatInput).open(player);
        return true;
    }

    private boolean handleEntity(Player player) {
        if (!NbtTargetHandler.hasPermission(player, TargetType.ENTITY_UUID)) {
            player.sendMessage(Component.text("[ANbtEditor] 權限不足 (anbteditor.use.entity)", NamedTextColor.RED));
            return true;
        }
        Entity target = MainMenuGui.rayTraceEntity(player);
        if (target == null) {
            player.sendMessage(Component.text("[ANbtEditor] 準心 12 格內找不到任何實體。", NamedTextColor.RED));
            return true;
        }
        if (target instanceof Player tp && !tp.getUniqueId().equals(player.getUniqueId()) && !player.isOp()) {
            player.sendMessage(Component.text("[ANbtEditor] 僅 OP 可編輯其他玩家資料。", NamedTextColor.RED));
            return true;
        }
        new EntityPlayerGui(mainMenu, chatInput, target).open(player);
        return true;
    }

    private boolean handleBlock(Player player) {
        if (!NbtTargetHandler.hasPermission(player, TargetType.BLOCK_POS)) {
            player.sendMessage(Component.text("[ANbtEditor] 權限不足 (anbteditor.use.block)", NamedTextColor.RED));
            return true;
        }
        Block target = MainMenuGui.rayTraceBlock(player);
        if (target == null) {
            player.sendMessage(Component.text("[ANbtEditor] 準心 12 格內找不到方塊。", NamedTextColor.RED));
            return true;
        }
        new BlockEditorGui(mainMenu, chatInput, target).open(player);
        return true;
    }

    private boolean handlePlayer(Player player, String[] args) {
        if (!NbtTargetHandler.hasPermission(player, TargetType.PLAYER_UUID)) {
            player.sendMessage(Component.text("[ANbtEditor] 權限不足 (anbteditor.use.player)", NamedTextColor.RED));
            return true;
        }
        Player target = player;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                player.sendMessage(Component.text("[ANbtEditor] 找不到線上玩家: " + args[1], NamedTextColor.RED));
                return true;
            }
            if (!target.getUniqueId().equals(player.getUniqueId()) && !player.isOp()) {
                player.sendMessage(Component.text("[ANbtEditor] 僅 OP 可編輯其他玩家資料。", NamedTextColor.RED));
                return true;
            }
        }
        new EntityPlayerGui(mainMenu, chatInput, target).open(player);
        return true;
    }

    private boolean handleSnbt(Player player, String[] args) {
        if (args.length < 3) {
            player.sendMessage(Component.text("[ANbtEditor] 用法: /anbteditor snbt <get|merge|set> <item|entity|block|player> [snbt...]", NamedTextColor.YELLOW));
            return true;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        String targetKind = args[2].toLowerCase(Locale.ROOT);

        TargetLocator locator = resolveLocator(player, targetKind);
        if (locator == null) {
            return true;
        }

        if (action.equals("get")) {
            GuiItems.sendSnbtToChat(player, targetKind, locator);
            return true;
        }

        if (!action.equals("merge") && !action.equals("set")) {
            player.sendMessage(Component.text("[ANbtEditor] 動作僅支援 get / merge / set。", NamedTextColor.RED));
            return true;
        }
        if (args.length < 4) {
            player.sendMessage(Component.text("[ANbtEditor] 請提供 SNBT 內容。", NamedTextColor.RED));
            return true;
        }
        String snbt = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
        try {
            String msg = NbtTargetHandler.applySnbt(player, locator, snbt, action.equals("merge"));
            player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
        } catch (TargetException te) {
            player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
        }
        return true;
    }

    private TargetLocator resolveLocator(Player player, String targetKind) {
        return switch (targetKind) {
            case "item" -> new TargetLocator(TargetType.INVENTORY_SLOT, player.getInventory().getHeldItemSlot(), null, 0, 0, 0);
            case "entity" -> {
                Entity entity = MainMenuGui.rayTraceEntity(player);
                if (entity == null) {
                    player.sendMessage(Component.text("[ANbtEditor] 準心 12 格內找不到任何實體。", NamedTextColor.RED));
                    yield null;
                }
                yield new TargetLocator(TargetType.ENTITY_UUID, -1, entity.getUniqueId(), 0, 0, 0);
            }
            case "block" -> {
                Block block = MainMenuGui.rayTraceBlock(player);
                if (block == null) {
                    player.sendMessage(Component.text("[ANbtEditor] 準心 12 格內找不到方塊。", NamedTextColor.RED));
                    yield null;
                }
                yield new TargetLocator(TargetType.BLOCK_POS, -1, null, block.getX(), block.getY(), block.getZ());
            }
            case "player" -> new TargetLocator(TargetType.PLAYER_UUID, -1, player.getUniqueId(), 0, 0, 0);
            default -> {
                player.sendMessage(Component.text("[ANbtEditor] 目標類型僅支援 item / entity / block / player。", NamedTextColor.RED));
                yield null;
            }
        };
    }

    private boolean sendHelp(Player player, String label) {
        player.sendMessage(Component.text("═══ ANbtEditor 指令說明 ═══", NamedTextColor.GOLD));
        player.sendMessage(Component.text("/" + label + " - 開啟主選單 GUI", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/" + label + " item - 直接編輯主手物品", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/" + label + " entity - 編輯準心指向的實體", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/" + label + " block - 編輯準心指向的方塊實體", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/" + label + " player [玩家] - 編輯自己或指定玩家", NamedTextColor.YELLOW));
        player.sendMessage(Component.text("/" + label + " snbt <get|merge|set> <item|entity|block|player> [snbt]", NamedTextColor.YELLOW));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            return filterPrefix(args[0], List.of("gui", "item", "entity", "block", "player", "snbt", "help"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("snbt")) {
            return filterPrefix(args[1], List.of("get", "merge", "set"));
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("snbt")) {
            return filterPrefix(args[2], List.of("item", "entity", "block", "player"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("player") && sender.isOp()) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return filterPrefix(args[1], names);
        }
        return List.of();
    }

    private static List<String> filterPrefix(String token, List<String> candidates) {
        String lower = token.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String c : candidates) {
            if (c.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(c);
            }
        }
        return out;
    }
}
