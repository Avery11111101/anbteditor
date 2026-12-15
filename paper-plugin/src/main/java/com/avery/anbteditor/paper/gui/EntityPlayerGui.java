package com.avery.anbteditor.paper.gui;

import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetLocator;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * 實體與玩家資料的視覺化屬性開關與 SNBT 編輯介面。
 */
public final class EntityPlayerGui {

    private final MainMenuGui mainMenu;
    private final ChatInputManager chatInput;
    private final Entity target;

    public EntityPlayerGui(MainMenuGui mainMenu, ChatInputManager chatInput, Entity target) {
        this.mainMenu = mainMenu;
        this.chatInput = chatInput;
        this.target = target;
    }

    public void open(Player player) {
        if (!target.isValid() && !(target instanceof Player p && p.isOnline())) {
            player.closeInventory();
            player.sendMessage(Component.text("[ANbtEditor] 目標已不存在或已離線。", NamedTextColor.RED));
            return;
        }

        boolean isPlayer = target instanceof Player;
        TargetLocator locator = new TargetLocator(
                isPlayer ? TargetType.PLAYER_UUID : TargetType.ENTITY_UUID,
                -1,
                target.getUniqueId(),
                0, 0, 0
        );

        String title = isPlayer ? "&d&l玩家編輯 &8- &f" + target.getName() : "&a&l實體編輯 &8- &f" + target.getType().name();
        EditorMenuHolder menu = new EditorMenuHolder(4, title);
        GuiItems.fillBorder(menu.getInventory());

        menu.setButton(10, GuiItems.button(
                Material.NAME_TAG,
                "&e自訂名稱 (CustomName)",
                List.of(
                        "&7目前: &f" + (target.customName() != null ? GuiItems.toAmpersand(target.customName()) : "&8無"),
                        "&7名稱恆亮: " + (target.isCustomNameVisible() ? "&a是" : "&c否"),
                        "",
                        "&e左鍵: &f修改自訂名稱",
                        "&e右鍵: &f切換名稱恆亮"
                )
        ), e -> {
            if (e.isRightClick()) {
                target.setCustomNameVisible(!target.isCustomNameVisible());
                open(player);
            } else {
                chatInput.requestInput(player, "設定自訂名稱", "支援 & 顏色碼，輸入 clear 清除", input -> {
                    target.customName(input.equalsIgnoreCase("clear") ? null : GuiItems.parseAmpersand(input));
                    open(player);
                }, () -> open(player));
            }
        });

        menu.setButton(11, GuiItems.button(
                Material.TOTEM_OF_UNDYING,
                "&e無敵狀態 (Invulnerable)",
                List.of("&7目前: " + (target.isInvulnerable() ? "&a開啟" : "&c關閉"), "", "&e▶ 點擊切換"),
                target.isInvulnerable()
        ), e -> {
            target.setInvulnerable(!target.isInvulnerable());
            open(player);
        });

        menu.setButton(12, GuiItems.button(
                Material.FEATHER,
                "&e無重力 (NoGravity)",
                List.of("&7目前: " + (!target.hasGravity() ? "&a開啟" : "&c關閉"), "", "&e▶ 點擊切換"),
                !target.hasGravity()
        ), e -> {
            target.setGravity(!target.hasGravity());
            open(player);
        });

        menu.setButton(13, GuiItems.button(
                Material.BELL,
                "&e靜音 (Silent)",
                List.of("&7目前: " + (target.isSilent() ? "&a開啟" : "&c關閉"), "", "&e▶ 點擊切換"),
                target.isSilent()
        ), e -> {
            target.setSilent(!target.isSilent());
            open(player);
        });

        menu.setButton(14, GuiItems.button(
                Material.GLOWSTONE_DUST,
                "&e發光效果 (Glowing)",
                List.of("&7目前: " + (target.isGlowing() ? "&a開啟" : "&c關閉"), "", "&e▶ 點擊切換"),
                target.isGlowing()
        ), e -> {
            target.setGlowing(!target.isGlowing());
            open(player);
        });

        if (target instanceof LivingEntity living) {
            AttributeInstance maxAttr = living.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxAttr != null ? maxAttr.getValue() : 20.0;
            menu.setButton(15, GuiItems.button(
                    Material.GOLDEN_APPLE,
                    "&c生命值 (Health)",
                    List.of("&7目前: &f" + String.format("%.1f / %.1f", living.getHealth(), maxHp), "", "&e▶ 點擊輸入數值")
            ), e -> chatInput.requestInput(player, "設定生命值", "輸入正數（若超過上限會同步提高 MaxHealth）", input -> {
                try {
                    double hp = Double.parseDouble(input);
                    if (hp <= 0) {
                        player.sendMessage(Component.text("[ANbtEditor] 生命值必須大於 0。", NamedTextColor.RED));
                    } else {
                        AttributeInstance attr = living.getAttribute(Attribute.MAX_HEALTH);
                        if (attr != null && hp > attr.getValue()) {
                            attr.setBaseValue(hp);
                        }
                        living.setHealth(hp);
                    }
                } catch (NumberFormatException ex) {
                    player.sendMessage(Component.text("[ANbtEditor] 請輸入有效的數字。", NamedTextColor.RED));
                }
                open(player);
            }, () -> open(player)));
        }

        if (target instanceof Mob mob) {
            boolean noAi = !mob.hasAI();
            boolean persistent = !mob.getRemoveWhenFarAway();
            menu.setButton(16, GuiItems.button(
                    Material.ZOMBIE_HEAD,
                    "&e生物 AI 與持久化",
                    List.of(
                            "&7NoAI: " + (noAi ? "&a開啟" : "&c關閉"),
                            "&7永久保留 (Persistent): " + (persistent ? "&a是" : "&c否"),
                            "",
                            "&e左鍵: &f切換 NoAI",
                            "&e右鍵: &f切換永久保留"
                    ),
                    noAi
            ), e -> {
                if (e.isRightClick()) {
                    mob.setRemoveWhenFarAway(!mob.getRemoveWhenFarAway());
                } else {
                    mob.setAI(!mob.hasAI());
                }
                open(player);
            });
        } else if (target instanceof Player tp) {
            menu.setButton(16, GuiItems.button(
                    Material.EXPERIENCE_BOTTLE,
                    "&b玩家狀態設定",
                    List.of(
                            "&7經驗等級: &f" + tp.getLevel(),
                            "&7飽食度: &f" + tp.getFoodLevel(),
                            "&7允許飛行: " + (tp.getAllowFlight() ? "&a是" : "&c否"),
                            "",
                            "&e左鍵: &f設定經驗等級",
                            "&e右鍵: &f切換允許飛行",
                            "&eShift+左鍵: &f補滿飽食與生命"
                    )
            ), e -> {
                if (e.isShiftClick() && e.isLeftClick()) {
                    tp.setFoodLevel(20);
                    tp.setSaturation(20f);
                    AttributeInstance attr = tp.getAttribute(Attribute.MAX_HEALTH);
                    if (attr != null) {
                        tp.setHealth(attr.getValue());
                    }
                    open(player);
                } else if (e.isRightClick()) {
                    tp.setAllowFlight(!tp.getAllowFlight());
                    open(player);
                } else {
                    chatInput.requestInput(player, "設定經驗等級", "請輸入非負整數", input -> {
                        try {
                            int lvl = Math.max(0, Integer.parseInt(input));
                            tp.setLevel(lvl);
                        } catch (NumberFormatException ex) {
                            player.sendMessage(Component.text("[ANbtEditor] 請輸入有效的整數。", NamedTextColor.RED));
                        }
                        open(player);
                    }, () -> open(player));
                }
            });
        }

        menu.setButton(20, GuiItems.button(
                Material.PAPER,
                "&a匯出 SNBT 到聊天欄",
                List.of("&7輸出完整 SNBT 並附帶「點擊複製」按鈕。")
        ), e -> {
            player.closeInventory();
            GuiItems.sendSnbtToChat(player, isPlayer ? "玩家 " + target.getName() : "實體 " + target.getType().name(), locator);
        });

        menu.setButton(22, GuiItems.button(
                Material.REPEATING_COMMAND_BLOCK,
                "&b合併 SNBT 補丁（推薦）",
                List.of("&7輸入部分 SNBT（如 &f{Glowing:1b}&7）", "&7局部套用至目標 NBT。")
        ), e -> chatInput.requestInput(player, "輸入要合併的 SNBT", "例如 {Invulnerable:1b, CustomName:'\"Boss\"'}", input -> {
            try {
                String msg = NbtTargetHandler.applySnbt(player, locator, input, true);
                player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
            } catch (TargetException te) {
                player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
            }
            open(player);
        }, () -> open(player)));

        menu.setButton(24, GuiItems.button(
                Material.COMMAND_BLOCK,
                "&6覆蓋完整 SNBT",
                List.of("&c注意：將以輸入的 SNBT 完整寫入目標。")
        ), e -> chatInput.requestInput(player, "輸入完整 SNBT", "請確認格式正確", input -> {
            try {
                String msg = NbtTargetHandler.applySnbt(player, locator, input, false);
                player.sendMessage(Component.text("[ANbtEditor] " + msg, NamedTextColor.GREEN));
            } catch (TargetException te) {
                player.sendMessage(Component.text("[ANbtEditor] 套用失敗: " + te.getMessage(), NamedTextColor.RED));
            }
            open(player);
        }, () -> open(player)));

        menu.setButton(31, GuiItems.button(Material.BARRIER, "&c返回主選單", List.of()),
                e -> mainMenu.open(player));

        player.openInventory(menu.getInventory());
    }
}
