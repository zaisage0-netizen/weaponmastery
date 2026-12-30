package th.rpgme.mastery;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import org.joml.Vector2ic;

@EventBusSubscriber(modid = "weaponmastery", value = Dist.CLIENT)
public class TooltipFrame {
    static int gradeOf(ItemStack stack) {
        int xp = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(WeaponMastery.TAG);
        return WeaponMastery.grade(WeaponMastery.progress(xp)[0]);
    }

    @SubscribeEvent
    static void colors(RenderTooltipEvent.Color event) {
        if (!WeaponMastery.isWeapon(event.getItemStack())) return;
        int g = gradeOf(event.getItemStack());
        WeaponMastery.Grade grade = WeaponMastery.GRADES[g - 1];
        event.setBorderStart(0xFF000000 | grade.from());
        event.setBorderEnd(0xFF000000 | grade.to());
        event.setBackgroundStart(0xF0000000 | shade(grade.from(), 0.14f));
        event.setBackgroundEnd(0xF0000000 | shade(grade.to(), 0.05f));
    }

    static int shade(int rgb, float f) {
        return (int) (((rgb >> 16) & 0xFF) * f) << 16
                | (int) (((rgb >> 8) & 0xFF) * f) << 8
                | (int) ((rgb & 0xFF) * f);
    }

    // ของตกแต่งรอบกรอบ วาดที่ z สูงกว่าพื้นหลัง tooltip
    @SubscribeEvent
    static void ornaments(RenderTooltipEvent.Pre event) {
        if (!WeaponMastery.isWeapon(event.getItemStack())) return;
        int g = gradeOf(event.getItemStack());
        if (g < 4 || event.getComponents().isEmpty()) return;

        int w = 0, h = event.getComponents().size() == 1 ? -2 : 0;
        for (ClientTooltipComponent c : event.getComponents()) {
            w = Math.max(w, c.getWidth(event.getFont()));
            h += c.getHeight();
        }
        Vector2ic pos = event.getTooltipPositioner().positionTooltip(
                event.getScreenWidth(), event.getScreenHeight(), event.getX(), event.getY(), w, h);

        int left = pos.x() - 5, top = pos.y() - 5, right = pos.x() + w + 5, bottom = pos.y() + h + 5;
        WeaponMastery.Grade grade = WeaponMastery.GRADES[g - 1];
        int main = 0xFF000000 | grade.from();
        int accent = 0xFF000000 | grade.to();
        GuiGraphics gui = event.getGraphics();

        long time = System.currentTimeMillis();
        // ขั้น 5+: ออร่าเต้นช้าๆ
        if (g >= 5) aura(gui, left, top, right, bottom, grade.from(), g, time);
        // ขั้น 6+: โซ่ตามขอบ
        if (g >= 6) chains(gui, left, top, right, bottom);
        // ขั้น 8+: หมุดโลหะสลักกลางขอบทั้งสี่
        if (g >= 8) {
            int mx = (left + right) / 2, my = (top + bottom) / 2;
            plate(gui, mx, top, main);
            plate(gui, mx, bottom, main);
            plate(gui, left, my, main);
            plate(gui, right, my, main);
        }

        // ขั้น 4+: มุมรูปตัว L
        corner(gui, left, top, 1, 1, main);
        corner(gui, right, top, -1, 1, main);
        corner(gui, left, bottom, 1, -1, accent);
        corner(gui, right, bottom, -1, -1, accent);

        // ขั้น 5+: แสงวิ่งตามขอบ
        if (g >= 5) runningLight(gui, left, top, right, bottom, g, time);
        // ขั้น 7+: ถ่านไฟและละอองลอยขึ้น
        if (g >= 7) embers(gui, left, top, right, bottom, grade.from(), g, time);
    }

    static void aura(GuiGraphics gui, int left, int top, int right, int bottom, int rgb, int g, long time) {
        double pulse = 0.5 + 0.5 * Math.sin(time / 600.0);
        int layers = 2 + (g - 5) / 2;
        for (int i = 1; i <= layers; i++) {
            int color = (int) ((40 + 70 * pulse) / i) << 24 | rgb;
            int l = left - i * 2, t = top - i * 2, r = right + i * 2, b = bottom + i * 2;
            rect(gui, l, t, r, t + 2, color);
            rect(gui, l, b - 2, r, b, color);
            rect(gui, l, t + 2, l + 2, b - 2, color);
            rect(gui, r - 2, t + 2, r, b - 2, color);
        }
    }

    static void chains(GuiGraphics gui, int left, int top, int right, int bottom) {
        for (int x = left + 12, i = 0; x + 6 <= right - 12; x += 5, i++) {
            link(gui, x, top, i, true);
            link(gui, x, bottom, i, true);
        }
        for (int y = top + 12, i = 0; y + 6 <= bottom - 12; y += 5, i++) {
            link(gui, left, y, i, false);
            link(gui, right, y, i, false);
        }
    }

    // ข้อโซ่สลับกัน: วงหันหน้า กับ วงหันข้าง
    static void link(GuiGraphics gui, int x, int y, int i, boolean horizontal) {
        int iron = 0xFF8A8A86, shadow = 0xFF45453F;
        int length = 6, half = i % 2 == 0 ? 2 : 1;
        if (horizontal) {
            rect(gui, x, y - half, x + length, y - half + 1, iron);
            rect(gui, x, y + half, x + length, y + half + 1, shadow);
            if (i % 2 == 0) {
                rect(gui, x, y - 1, x + 1, y + 2, iron);
                rect(gui, x + length - 1, y - 1, x + length, y + 2, shadow);
            }
        } else {
            rect(gui, x - half, y, x - half + 1, y + length, iron);
            rect(gui, x + half, y, x + half + 1, y + length, shadow);
            if (i % 2 == 0) {
                rect(gui, x - 1, y, x + 2, y + 1, iron);
                rect(gui, x - 1, y + length - 1, x + 2, y + length, shadow);
            }
        }
    }

    // หมุดสี่เหลี่ยมข้าวหลามตัด สลักร่องกลาง
    static void plate(GuiGraphics gui, int x, int y, int color) {
        for (int i = -4; i <= 4; i++) {
            int half = 4 - Math.abs(i);
            rect(gui, x - half, y + i, x + half + 1, y + i + 1, color);
        }
        rect(gui, x - 1, y - 1, x + 2, y + 2, 0xFF2A2620);
        rect(gui, x, y, x + 1, y + 1, 0xFFD8CFB8);
    }

    static void runningLight(GuiGraphics gui, int left, int top, int right, int bottom, int g, long time) {
        int width = right - left, height = bottom - top;
        int around = 2 * (width + height);
        if (around <= 0) return;
        int count = 1 + (g - 5) / 2;
        for (int i = 0; i < count; i++) {
            long head = time / 14 + (long) i * around / count;
            for (int tail = 0; tail < 12; tail++) {
                int d = (int) Math.floorMod(head - tail * 2, (long) around);
                int x, y;
                if (d < width) { x = left + d; y = top; }
                else if (d < width + height) { x = right; y = top + d - width; }
                else if (d < 2 * width + height) { x = right - (d - width - height); y = bottom; }
                else { x = left; y = bottom - (d - 2 * width - height); }
                rect(gui, x - 1, y - 1, x + 1, y + 1, (220 - tail * 18) << 24 | 0xFFE9B0);
            }
        }
    }

    // ตำแหน่งคำนวณจากเวลา จึงไม่ต้องเก็บสถานะอนุภาค และไม่ลอยทับข้อความ
    static void embers(GuiGraphics gui, int left, int top, int right, int bottom, int rgb, int g, long time) {
        int count = (g - 6) * 9;
        for (int i = 0; i < count; i++) {
            int period = 2200 + i * 373 % 1600;
            float phase = ((time + i * 977L) % period) / (float) period;
            int sway = (int) Math.round(Math.sin(phase * 6.28 + i) * 2);
            int x, y;
            if (i % 3 == 0) {          // เหนือขอบบน
                x = left + i * 53 % Math.max(1, right - left) + sway;
                y = top - 4 - (int) (phase * 24);
            } else {                   // สองข้าง
                int out = 5 + i * 7 % 13;
                x = (i % 3 == 1 ? left - out : right + out) + sway;
                y = bottom - (int) (phase * (bottom - top + 12));
            }
            int base = i % 5 == 0 ? rgb : i % 2 == 0 ? 0xE08A3A : 0xB8432A;
            int size = i % 4 == 0 ? 2 : 1;
            rect(gui, x, y, x + size, y + size, (int) ((1 - phase) * 255) << 24 | base);
        }
    }

    static void rect(GuiGraphics gui, int x1, int y1, int x2, int y2, int color) {
        gui.fill(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), 450, color);
    }

    static void corner(GuiGraphics gui, int x, int y, int dx, int dy, int color) {
        rect(gui, x, y, x + dx * 9, y + dy * 2, color);
        rect(gui, x, y, x + dx * 2, y + dy * 9, color);
    }
}
