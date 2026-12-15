package com.avery.anbteditor.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

import java.util.OptionalDouble;

/**
 * 實體與玩家 NBT 常用屬性視覺化編輯器。
 * 直接讀寫根 CompoundTag，並於套用後通知主視窗刷新樹狀結構。
 */
public final class EntityPropertiesScreen extends Screen {

    private final Screen parent;
    private final CompoundTag rootNbt;
    private final Runnable onApplied;
    private final OptionalDouble initialMaxHealth;
    private final String initialCustomNameDisplay;

    private EditBox customNameBox;
    private EditBox healthBox;
    private EditBox maxHealthBox;
    private EditBox xpLevelBox;
    private EditBox foodLevelBox;
    private EditBox airBox;
    private EditBox fireBox;

    private boolean customNameVisible;
    private boolean invulnerable;
    private boolean noGravity;
    private boolean silent;
    private boolean glowing;
    private boolean noAi;
    private boolean persistenceRequired;
    private String statusMessage = "";

    public EntityPropertiesScreen(Screen parent, CompoundTag rootNbt, Runnable onApplied) {
        super(Component.literal("實體 / 玩家 NBT 快捷編輯"));
        this.parent = parent;
        this.rootNbt = rootNbt;
        this.onApplied = onApplied;
        this.initialMaxHealth = readMaxHealth();
        this.initialCustomNameDisplay = readCustomNamePlain();

        this.customNameVisible = rootNbt.getBooleanOr("CustomNameVisible", false);
        this.invulnerable = rootNbt.getBooleanOr("Invulnerable", false);
        this.noGravity = rootNbt.getBooleanOr("NoGravity", false);
        this.silent = rootNbt.getBooleanOr("Silent", false);
        this.glowing = rootNbt.getBooleanOr("Glowing", false);
        this.noAi = rootNbt.getBooleanOr("NoAI", false);
        this.persistenceRequired = rootNbt.getBooleanOr("PersistenceRequired", false);
    }

    @Override
    protected void init() {
        clearWidgets();
        int leftX = 16;
        int colW = Math.min(230, (this.width - 48) / 2);
        int rightX = leftX + colW + 16;
        int y = 36;

        // 左欄：數值與名稱
        customNameBox = new EditBox(this.font, leftX, y + 10, colW, 18, Component.literal("CustomName"));
        customNameBox.setMaxLength(512);
        customNameBox.setValue(initialCustomNameDisplay);
        customNameBox.setHint(Component.literal("留空則移除 CustomName"));
        addRenderableWidget(customNameBox);
        y += 38;

        healthBox = new EditBox(this.font, leftX, y + 10, 108, 18, Component.literal("Health"));
        healthBox.setValue(String.valueOf(rootNbt.getFloatOr("Health", 20.0f)));
        addRenderableWidget(healthBox);

        maxHealthBox = new EditBox(this.font, leftX + 116, y + 10, 108, 18, Component.literal("MaxHealth"));
        maxHealthBox.setValue(initialMaxHealth.isPresent() ? formatDouble(initialMaxHealth.getAsDouble()) : "");
        maxHealthBox.setHint(Component.literal("留空自動同步"));
        addRenderableWidget(maxHealthBox);
        y += 38;

        airBox = new EditBox(this.font, leftX, y + 10, 108, 18, Component.literal("Air"));
        airBox.setValue(String.valueOf(rootNbt.getShortOr("Air", (short) 300)));
        addRenderableWidget(airBox);

        fireBox = new EditBox(this.font, leftX + 116, y + 10, 108, 18, Component.literal("Fire"));
        fireBox.setValue(String.valueOf(rootNbt.getShortOr("Fire", (short) -20)));
        addRenderableWidget(fireBox);
        y += 38;

        xpLevelBox = new EditBox(this.font, leftX, y + 10, 108, 18, Component.literal("XpLevel"));
        xpLevelBox.setValue(String.valueOf(rootNbt.getIntOr("XpLevel", 0)));
        addRenderableWidget(xpLevelBox);

        foodLevelBox = new EditBox(this.font, leftX + 116, y + 10, 108, 18, Component.literal("foodLevel"));
        foodLevelBox.setValue(String.valueOf(rootNbt.getIntOr("foodLevel", 20)));
        addRenderableWidget(foodLevelBox);

        // 右欄：布林開關
        int ry = 36;
        ry = addToggle(rightX, ry, colW, "永遠顯示名稱 (CustomNameVisible)", () -> customNameVisible, v -> customNameVisible = v);
        ry = addToggle(rightX, ry, colW, "無敵 (Invulnerable)", () -> invulnerable, v -> invulnerable = v);
        ry = addToggle(rightX, ry, colW, "無重力 (NoGravity)", () -> noGravity, v -> noGravity = v);
        ry = addToggle(rightX, ry, colW, "靜音 (Silent)", () -> silent, v -> silent = v);
        ry = addToggle(rightX, ry, colW, "發光 (Glowing)", () -> glowing, v -> glowing = v);
        ry = addToggle(rightX, ry, colW, "關閉 AI (NoAI)", () -> noAi, v -> noAi = v);
        addToggle(rightX, ry, colW, "不自然消失 (PersistenceRequired)", () -> persistenceRequired, v -> persistenceRequired = v);

        // 底部按鈕
        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("套用變更"), btn -> applyAndClose())
                .bounds(leftX, bottomY, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(leftX + 108, bottomY, 80, 20).build());
    }

    private int addToggle(
            int x,
            int y,
            int w,
            String label,
            java.util.function.BooleanSupplier getter,
            java.util.function.Consumer<Boolean> setter
    ) {
        addRenderableWidget(Button.builder(
                Component.literal(label + ": " + (getter.getAsBoolean() ? "§a開" : "§7關")),
                btn -> {
                    boolean next = !getter.getAsBoolean();
                    setter.accept(next);
                    btn.setMessage(Component.literal(label + ": " + (next ? "§a開" : "§7關")));
                }
        ).bounds(x, y, w, 20).build());
        return y + 24;
    }

    private void applyAndClose() {
        try {
            String name = customNameBox.getValue().trim();
            if (!name.equals(initialCustomNameDisplay)) {
                if (name.isEmpty()) {
                    rootNbt.remove("CustomName");
                } else {
                    rootNbt.putString("CustomName", name);
                }
            }

            float health = Float.parseFloat(healthBox.getValue().trim());
            if (health < 0) {
                statusMessage = "生命值不可小於 0";
                return;
            }

            String maxRaw = maxHealthBox.getValue().trim();
            if (!maxRaw.isEmpty()) {
                double maxHp = Double.parseDouble(maxRaw);
                if (maxHp <= 0) {
                    statusMessage = "最大生命值必須大於 0";
                    return;
                }
                // 若使用者只調高 Health 而未手動調高 MaxHealth，自動同步提高 max_health 以免被伺服器截斷
                if (health > maxHp && initialMaxHealth.isPresent() && Math.abs(maxHp - initialMaxHealth.getAsDouble()) < 1e-6) {
                    maxHp = health;
                }
                writeMaxHealth(maxHp);
            } else if (health > 20.0f) {
                writeMaxHealth(health);
            }

            rootNbt.putFloat("Health", health);
            rootNbt.putShort("Air", Short.parseShort(airBox.getValue().trim()));
            rootNbt.putShort("Fire", Short.parseShort(fireBox.getValue().trim()));

            if (rootNbt.contains("XpLevel") || !"0".equals(xpLevelBox.getValue().trim())) {
                rootNbt.putInt("XpLevel", Integer.parseInt(xpLevelBox.getValue().trim()));
            }
            if (rootNbt.contains("foodLevel") || !"20".equals(foodLevelBox.getValue().trim())) {
                rootNbt.putInt("foodLevel", Integer.parseInt(foodLevelBox.getValue().trim()));
            }

            setBoolOrRemove("CustomNameVisible", customNameVisible);
            setBoolOrRemove("Invulnerable", invulnerable);
            setBoolOrRemove("NoGravity", noGravity);
            setBoolOrRemove("Silent", silent);
            setBoolOrRemove("Glowing", glowing);
            setBoolOrRemove("NoAI", noAi);
            setBoolOrRemove("PersistenceRequired", persistenceRequired);

            onApplied.run();
            onClose();
        } catch (NumberFormatException e) {
            statusMessage = "數值格式錯誤: " + e.getMessage();
        }
    }

    private void setBoolOrRemove(String key, boolean val) {
        if (val) {
            rootNbt.putBoolean(key, true);
        } else {
            rootNbt.remove(key);
        }
    }

    private OptionalDouble readMaxHealth() {
        if (rootNbt.get("attributes") instanceof ListTag attrs) {
            for (Tag t : attrs) {
                if (t instanceof CompoundTag attr) {
                    String id = attr.getStringOr("id", "");
                    if ("minecraft:max_health".equals(id) || "max_health".equals(id)) {
                        return OptionalDouble.of(attr.getDoubleOr("base", 20.0));
                    }
                }
            }
        }
        return OptionalDouble.empty();
    }

    private void writeMaxHealth(double maxHealth) {
        ListTag attrs;
        if (rootNbt.get("attributes") instanceof ListTag existing) {
            attrs = existing;
        } else {
            attrs = new ListTag();
            rootNbt.put("attributes", attrs);
        }
        for (Tag t : attrs) {
            if (t instanceof CompoundTag attr) {
                String id = attr.getStringOr("id", "");
                if ("minecraft:max_health".equals(id) || "max_health".equals(id)) {
                    attr.putDouble("base", maxHealth);
                    return;
                }
            }
        }
        CompoundTag entry = new CompoundTag();
        entry.putString("id", "minecraft:max_health");
        entry.putDouble("base", maxHealth);
        attrs.add(entry);
    }

    private String readCustomNamePlain() {
        Tag tag = rootNbt.get("CustomName");
        if (tag == null) {
            return "";
        }
        return ComponentSerialization.CODEC.parse(NbtOps.INSTANCE, tag)
                .result()
                .map(Component::getString)
                .orElseGet(() -> rootNbt.getStringOr("CustomName", ""));
    }

    private static String formatDouble(double val) {
        if (val == Math.rint(val) && Math.abs(val) < 1e9) {
            return String.valueOf((long) val);
        }
        return String.valueOf(val);
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        int leftX = 16;
        graphics.text(this.font, "自訂名稱 (CustomName)", leftX, 36, 0xFFAAAAAA);
        graphics.text(this.font, "生命值 (Health)", leftX, 74, 0xFFAAAAAA);
        graphics.text(this.font, "最大生命 (MaxHealth)", leftX + 116, 74, 0xFFAAAAAA);
        graphics.text(this.font, "氧氣 (Air)", leftX, 112, 0xFFAAAAAA);
        graphics.text(this.font, "著火時間 (Fire)", leftX + 116, 112, 0xFFAAAAAA);
        graphics.text(this.font, "經驗等級 (XpLevel)", leftX, 150, 0xFFAAAAAA);
        graphics.text(this.font, "飢餓值 (foodLevel)", leftX + 116, 150, 0xFFAAAAAA);
        if (!statusMessage.isEmpty()) {
            graphics.centeredText(this.font, statusMessage, this.width / 2, this.height - 44, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
