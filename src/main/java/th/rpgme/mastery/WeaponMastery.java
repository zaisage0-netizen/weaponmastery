package th.rpgme.mastery;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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

    record Grade(String name, ChatFormatting color, String lore) {}

    static final Grade[] GRADES = {
        new Grade("ดาบสามัญ (Common)", ChatFormatting.GRAY, "เหล็กธรรมดาที่ยังไม่รู้จักมือเจ้าของ"),
        new Grade("ดาบชั้นดี (Fine)", ChatFormatting.WHITE, "คมเริ่มตอบรับจังหวะของผู้ใช้"),
        new Grade("ดาบชั้นยอด (Master)", ChatFormatting.GREEN, "ผ่านการต่อสู้จนช่างตีดาบยังต้องยอมรับ"),
        new Grade("ดาบชั้นเลิศ (Superior)", ChatFormatting.AQUA, "นักเดินทางเริ่มเล่าขานถึงคมดาบนี้"),
        new Grade("ดาบชั้นสูง (Noble)", ChatFormatting.BLUE, "ศักดิ์ศรีของนักรบสถิตอยู่ในใบดาบ"),
        new Grade("ดาบราชัน (Royal)", ChatFormatting.DARK_PURPLE, "คู่ควรแก่มือของผู้ปกครองสนามรบ"),
        new Grade("ดาบจักรพรรดิ (Imperial)", ChatFormatting.LIGHT_PURPLE, "เพียงชักออกจากฝัก ศัตรูก็ชะงัก"),
        new Grade("ดาบตำนาน (Legendary)", ChatFormatting.GOLD, "ชื่อของมันถูกจารึกไว้ข้ามยุคสมัย"),
        new Grade("ดาบเทพนิยาย (Mythical)", ChatFormatting.RED, "ผู้คนไม่แน่ใจว่ามันมีอยู่จริง จนได้เห็นกับตา"),
        new Grade("ดาบศักดิ์สิทธิ์ (Divine)", ChatFormatting.YELLOW, "ดาบกับผู้ใช้หลอมเป็นหนึ่งเดียว")
    };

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
        lines.add(Component.literal("ขั้น " + g + " " + now.name()).withStyle(now.color(), ChatFormatting.BOLD));
        lines.add(Component.literal(now.lore()).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        String progressText = p[0] >= MAX_LEVEL ? "เต็มแล้ว" : p[1] + "/" + need(p[0]) + " XP";
        lines.add(Component.literal("ความชำนาญเลเวล " + p[0] + " (" + progressText + ")").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("ดาเมจ +" + Math.round((g - 1) * DAMAGE_PER_GRADE * 100)
                + "%  ความเร็วตี +" + Math.round((g - 1) * SPEED_PER_GRADE * 100) + "%").withStyle(now.color()));
        if (g < GRADES.length) {
            lines.add(Component.literal("เงื่อนไขขั้นถัดไป: ใช้อาวุธนี้ฆ่ามอนจนถึงเลเวล " + g * LEVELS_PER_GRADE)
                    .withStyle(ChatFormatting.GRAY));
        }
        return lines;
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
            player.sendSystemMessage(Component.empty().append(weapon.getHoverName())
                    .append(" เลื่อนเป็นขั้น " + g + " " + GRADES[g - 1].name())
                    .withStyle(GRADES[g - 1].color()));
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
        tooltip.set(0, tooltip.get(0).copy().withStyle(GRADES[grade(progress(xp)[0]) - 1].color()));
        tooltip.addAll(1, describe(xp));
    }

    private void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mastery").executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            ItemStack weapon = player.getMainHandItem();
            if (!isWeapon(weapon)) {
                player.sendSystemMessage(Component.literal("ถืออาวุธไว้ในมือก่อน"));
                return 0;
            }
            describe(data(player).getInt(key(weapon))).forEach(player::sendSystemMessage);
            return 1;
        }));
    }
}
