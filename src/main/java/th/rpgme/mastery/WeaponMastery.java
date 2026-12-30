package th.rpgme.mastery;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

@Mod("weaponmastery")
public class WeaponMastery {
    // ปรับสมดุลได้ตรงนี้
    static final float DAMAGE_PER_GRADE = 0.03f;   // +3% ต่อขั้น
    static final double SPEED_PER_GRADE = 0.02;    // ความเร็วตี +2% ต่อขั้น
    static final int XP_STEP = 4;                  // เลเวล n ไป n+1 ใช้ XP = 4 * (n + 1)
    static final int LEVELS_PER_GRADE = 5;
    static final int MAX_LEVEL = 50;
    static final String TAG = "weaponmastery_xp";

    record Grade(String name, ChatFormatting color, int from, int to, String lore) {}

    static final Grade[] GRADES = {
        new Grade("Common Grade",    ChatFormatting.GRAY,         0x9E9E9E, 0x9E9E9E, "Plain steel that does not yet know its owner."),
        new Grade("Fine Grade",      ChatFormatting.WHITE,        0xF5F5F5, 0xF5F5F5, "The edge begins to answer your rhythm."),
        new Grade("Master Grade",    ChatFormatting.GREEN,        0x55FF7F, 0x55FF7F, "Battles have tempered it beyond a smith's craft."),
        new Grade("Superior Grade",  ChatFormatting.AQUA,         0x55FFFF, 0x3FBFFF, "Travellers have started to speak of this blade."),
        new Grade("Noble Grade",     ChatFormatting.BLUE,         0x5599FF, 0x5555FF, "A warrior's pride lives within the steel."),
        new Grade("Royal Grade",     ChatFormatting.DARK_PURPLE,  0x8A4DFF, 0xD26BFF, "Worthy of the ruler of a battlefield."),
        new Grade("Imperial Grade",  ChatFormatting.LIGHT_PURPLE, 0xFF5FD2, 0xB76BFF, "Drawing it alone makes enemies hesitate."),
        new Grade("Legendary Grade", ChatFormatting.GOLD,         0xFF9D00, 0xFFE066, "Its name is carved across the ages."),
        new Grade("Mythical Grade",  ChatFormatting.RED,          0xFF2D55, 0xFF9D3B, "Few believe it exists until they see it."),
        new Grade("Divine Grade",    ChatFormatting.YELLOW,       0xFFF3A6, 0xFFFFFF, "Blade and wielder have become one.")
    };

    static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    // ไล่สีทีละตัวอักษร ขั้น 8 ขึ้นไปสีจะไหล
    static MutableComponent fancy(String text, int g, boolean bold) {
        Grade grade = GRADES[g - 1];
        MutableComponent out = Component.empty();
        double shift = g >= 8 ? (System.currentTimeMillis() % 2000) / 2000.0 : 0;
        for (int i = 0; i < text.length(); i++) {
            double t = (double) i / Math.max(1, text.length() - 1);
            if (g >= 8) t = (t + shift) % 1.0;
            t = 1 - Math.abs(1 - 2 * t);   // ไปแล้วกลับ ไม่มีรอยต่อ
            int rgb = 0;
            for (int bits = 16; bits >= 0; bits -= 8) {
                int a = (grade.from() >> bits) & 0xFF, b = (grade.to() >> bits) & 0xFF;
                rgb |= (int) (a + (b - a) * t) << bits;
            }
            int color = rgb;
            out.append(Component.literal(String.valueOf(text.charAt(i)))
                    .withStyle(style -> style.withColor(color).withBold(bold).withItalic(false)));
        }
        return out;
    }

    static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath("weaponmastery", "attack_speed");

    public WeaponMastery() {
        NeoForge.EVENT_BUS.addListener(this::onDamage);
        NeoForge.EVENT_BUS.addListener(this::onDeath);
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onTooltip);
        NeoForge.EVENT_BUS.addListener(this::onCommands);
    }

    static boolean isWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem) return true;
        boolean[] found = {false};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE)) found[0] = true;
        });
        return found[0];
    }

    static String key(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    // เก็บไว้ใน PlayerPersisted เพื่อไม่ให้หายตอนตาย
    static CompoundTag data(Player player) {
        CompoundTag root = player.getPersistentData();
        CompoundTag kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        root.put(Player.PERSISTED_NBT_TAG, kept);
        CompoundTag mastery = kept.getCompound("weaponmastery");
        kept.put("weaponmastery", mastery);
        return mastery;
    }

    static int need(int level) { return XP_STEP * (level + 1); }

    static int[] progress(int xp) {
        int level = 0;
        while (level < MAX_LEVEL && xp >= need(level)) xp -= need(level++);
        return new int[]{level, xp};
    }

    static int grade(int level) { return Math.min(GRADES.length, level / LEVELS_PER_GRADE + 1); }

    static List<Component> describe(int xp) {
        int[] p = progress(xp);
        int g = grade(p[0]);
        Grade now = GRADES[g - 1];
        List<Component> lines = new ArrayList<>();
        lines.add(fancy("◆ " + now.name() + " ◆  " + ROMAN[g - 1], g, true));
        lines.add(fancy("★".repeat(g), g, false)
                .append(Component.literal("☆".repeat(GRADES.length - g)).withStyle(ChatFormatting.DARK_GRAY)));
        lines.add(Component.literal(now.lore()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        lines.add(divider());

        boolean max = p[0] >= MAX_LEVEL;
        int filled = max ? 20 : p[1] * 20 / need(p[0]);
        lines.add(label("Mastery  ", "Lv. " + p[0] + (max ? "  MAX" : "  (" + p[1] + "/" + need(p[0]) + " XP)")));
        lines.add(fancy("|".repeat(filled), g, true)
                .append(Component.literal("|".repeat(20 - filled)).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.BOLD)));
        lines.add(label("⚔ Damage        ", "+" + Math.round((g - 1) * DAMAGE_PER_GRADE * 100) + "%"));
        lines.add(label("⚡ Attack Speed  ", "+" + Math.round((g - 1) * SPEED_PER_GRADE * 100) + "%"));
        lines.add(divider());

        lines.add(g < GRADES.length
                ? Component.literal("Next: ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(GRADES[g].name()).withStyle(GRADES[g].color()))
                    .append(Component.literal(" at Lv. " + g * LEVELS_PER_GRADE).withStyle(ChatFormatting.DARK_GRAY))
                : fancy("✦ The highest grade ✦", g, true));
        return lines;
    }

    static Component divider() {
        return Component.literal("────────────────").withStyle(ChatFormatting.DARK_GRAY);
    }

    static Component label(String name, String value) {
        return Component.literal(name).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(value).withStyle(ChatFormatting.WHITE));
    }

    private void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        ItemStack weapon = event.getSource().getWeaponItem();
        if (!isWeapon(weapon)) return;
        int g = grade(progress(data(player).getInt(key(weapon)))[0]);
        event.setAmount(event.getAmount() * (1 + (g - 1) * DAMAGE_PER_GRADE));
    }

    private void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        if (event.getEntity() instanceof Player) return;
        ItemStack weapon = event.getSource().getWeaponItem();
        if (!isWeapon(weapon)) return;

        CompoundTag mastery = data(player);
        String key = key(weapon);
        int before = mastery.getInt(key);
        int after = before + Math.max(1, (int) (event.getEntity().getMaxHealth() / 4));
        mastery.putInt(key, after);

        int g = grade(progress(after)[0]);
        if (g > grade(progress(before)[0])) {
            player.sendSystemMessage(fancy("✦ GRADE UP! ✦ ", g, true)
                    .append(weapon.getHoverName().copy().withStyle(GRADES[g - 1].color()))
                    .append(Component.literal(" is now ").withStyle(ChatFormatting.GRAY))
                    .append(fancy(GRADES[g - 1].name(), g, true)));
        }
    }

    private void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack weapon = player.getMainHandItem();
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed == null) return;
        if (!isWeapon(weapon)) {
            speed.removeModifier(SPEED_ID);
            return;
        }
        int xp = data(player).getInt(key(weapon));
        int g = grade(progress(xp)[0]);
        speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_ID,
                (g - 1) * SPEED_PER_GRADE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));

        // ประทับ XP ลงบนอาวุธเพื่อให้ฝั่งผู้เล่นแสดงใน tooltip ได้
        CompoundTag tag = weapon.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.contains(TAG) || tag.getInt(TAG) != xp) {
            CustomData.update(DataComponents.CUSTOM_DATA, weapon, t -> t.putInt(TAG, xp));
        }
    }

    private void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!isWeapon(stack)) return;
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        int xp = tag.getInt(TAG);
        List<Component> tooltip = event.getToolTip();
        if (tooltip.isEmpty()) return;
        tooltip.set(0, fancy(stack.getHoverName().getString(), grade(progress(xp)[0]), true));
        tooltip.addAll(1, describe(xp));
    }

    private void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mastery").executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            ItemStack weapon = player.getMainHandItem();
            if (!isWeapon(weapon)) {
                player.sendSystemMessage(Component.literal("Hold a weapon first."));
                return 0;
            }
            describe(data(player).getInt(key(weapon))).forEach(player::sendSystemMessage);
            return 1;
        }));
    }
}
