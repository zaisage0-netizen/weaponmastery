package th.rpgme.mastery;

import com.mojang.datafixers.util.Either;
import net.minecraft.client.Minecraft;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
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

    private static final long SCROLL_PAUSE = 2000, SCROLL_STEP = 600;
    private static ItemStack scrollStack;
    private static long scrollStart, scrollSeen;

    // tooltip ยาวเกินจอ: ชื่ออยู่นิ่ง ที่เหลือเลื่อนลงแล้วเลื่อนขึ้นเองทีละบรรทัด
    // ทำตอนวาดเท่านั้น รายการ tooltip จริง (เช่นที่ใช้ค้นหาไอเท็ม) ยังครบ
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGather(RenderTooltipEvent.GatherComponents event) {
        ItemStack stack = event.getItemStack();
        if (!WeaponMastery.isWeapon(stack)) return;

        List<Either<FormattedText, TooltipComponent>> lines = event.getTooltipElements();
        // เผื่อที่ด้านบนล่างไว้ให้กรอบและเอฟเฟกต์
        int visible = Math.max(6, Math.min(18, (event.getScreenHeight() - 80) / 10));
        int hidden = lines.size() - 1 - visible;
        if (hidden <= 0) return;

        long now = System.currentTimeMillis();
        if (stack != scrollStack || now - scrollSeen > 250) {
            scrollStack = stack;
            scrollStart = now;
        }
        scrollSeen = now;

        // ล็อกความกว้างตามบรรทัดที่ยาวสุด กรอบจะได้ไม่ขยับตอนเลื่อน
        Font font = Minecraft.getInstance().font;
        int widest = 0;
        for (Either<FormattedText, TooltipComponent> line : lines) {
            widest = Math.max(widest, line.left().map(font::width).orElse(0));
        }
        int offset = scrollOffset(now - scrollStart, hidden);
        List<Either<FormattedText, TooltipComponent>> shown = new ArrayList<>();
        FormattedText name = lines.get(0).left().orElse(null);
        if (name instanceof Component title) {
            int spaces = (widest - font.width(title)) / Math.max(1, font.width(" "));
            shown.add(Either.left(title.copy().append(" ".repeat(Math.max(0, spaces)))));
        } else {
            shown.add(lines.get(0));
        }
        shown.addAll(lines.subList(1 + offset, 1 + offset + visible));
        lines.clear();
        lines.addAll(shown);
    }

    // หยุดบนสุด -> เลื่อนลง -> หยุดล่างสุด -> เลื่อนขึ้น วนไป
    static int scrollOffset(long elapsed, int hidden) {
        long travel = hidden * SCROLL_STEP;
        long t = elapsed % (2 * (SCROLL_PAUSE + travel));
        if (t < SCROLL_PAUSE) return 0;
        t -= SCROLL_PAUSE;
        if (t < travel) return (int) (t / SCROLL_STEP) + 1;
        t -= travel;
        if (t < SCROLL_PAUSE) return hidden;
        t -= SCROLL_PAUSE;
        return hidden - 1 - (int) (t / SCROLL_STEP);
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
            if (g < 7) plate(gui, mx, bottom, main);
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
        // ขั้น 4+: ดาบสองข้าง ยาวและหรูขึ้นตามขั้น
        if (g >= 4) {
            int length = Math.min(bottom - top + 16, 36 + g * 9);
            int y = (top + bottom) / 2 - length / 2;
            int out = g >= 8 ? 22 : 19;
            sword(gui, left - out, y, length, g, grade.from(), time, -1);
            sword(gui, right + out, y, length, g, grade.from(), time, 1);
        }
        // ขั้น 7+: ดาบไขว้ใต้กรอบ
        if (g >= 7) crossedSwords(gui, (left + right) / 2, bottom + 12, 8 + g, grade.from());
        // ขั้น 5+: มงกุฎ
        if (g >= 5) crown(gui, (left + right) / 2, top - 1, g, grade.from(), time);
        // ขั้น 6+: ถ่านไฟและละอองลอยขึ้น
        if (g >= 6) embers(gui, left, top, right, bottom, grade.from(), g, time);
    }

    static void aura(GuiGraphics gui, int left, int top, int right, int bottom, int rgb, int g, long time) {
        double pulse = 0.5 + 0.5 * Math.sin(time / 600.0);
        int layers = 4 + (g - 5) / 2;
        for (int i = 1; i <= layers; i++) {
            int color = (int) ((90 + 130 * pulse) / Math.sqrt(i)) << 24 | rgb;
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
            for (int tail = 0; tail < 18; tail++) {
                int d = (int) Math.floorMod(head - tail * 2, (long) around);
                int x, y;
                if (d < width) { x = left + d; y = top; }
                else if (d < width + height) { x = right; y = top + d - width; }
                else if (d < 2 * width + height) { x = right - (d - width - height); y = bottom; }
                else { x = left; y = bottom - (d - 2 * width - height); }
                rect(gui, x - 2, y - 2, x + 2, y + 2, (90 - tail * 5) << 24 | 0xFFC860);
                rect(gui, x - 1, y - 1, x + 2, y + 2, (255 - tail * 14) << 24 | 0xFFF0C0);
            }
        }
    }

    // ตำแหน่งคำนวณจากเวลา จึงไม่ต้องเก็บสถานะอนุภาค และไม่ลอยทับข้อความ
    static void embers(GuiGraphics gui, int left, int top, int right, int bottom, int rgb, int g, long time) {
        int count = (g - 5) * 14;
        for (int i = 0; i < count; i++) {
            int period = 2200 + i * 373 % 1600;
            float phase = ((time + i * 977L) % period) / (float) period;
            int sway = (int) Math.round(Math.sin(phase * 6.28 + i) * 2);
            int x, y;
            int out = 4 + i * 7 % 26;          // ลอยเฉพาะสองข้าง
            x = (i % 2 == 0 ? left - out : right + out) + sway;
            y = bottom - (int) (phase * (bottom - top + 12));
            int base = i % 5 == 0 ? rgb : i % 2 == 0 ? 0xE08A3A : 0xB8432A;
            int size = i % 4 == 0 ? 3 : 2;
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

    // ดาบโบราณตั้งปลายขึ้น ขั้น 4-10 รูปทรงต่างกัน (dir = ด้านนอกของกรอบ)
    static void sword(GuiGraphics gui, int cx, int y, int length, int g, int rgb, long time, int dir) {
        int color = 0xFF000000 | rgb, dark = 0xFF1A1714;
        int grip = 7 + g / 2, guard = y + length - grip - 6, n = guard - y;
        double pulse = 0.5 + 0.5 * Math.sin(time / 500.0);
        if (g >= 7) rect(gui, cx - 7, y + 6, cx + 8, guard, (int) (25 + 55 * pulse) << 24 | rgb);

        for (int i = 0; i < n; i++) {
            double f = i / (double) n;
            int w, shift = 0;
            switch (g) {
                case 4 -> w = Math.min(i / 2, 2 + (int) Math.round(2 * Math.sin(Math.PI * f)));   // ทรงใบไม้
                case 5 -> w = Math.min(i / 2, 3);                                                // ดาบอัศวิน
                case 6 -> { w = Math.min(i / 3, 3); shift = dir * (int) Math.round(7 * (1 - f) * (1 - f)); }  // ดาบโค้ง
                case 7 -> { w = Math.min(i / 2, 3); shift = i > 4 ? (int) Math.round(2 * Math.sin(i * 0.45)) : 0; }  // ดาบคลื่น
                case 8 -> w = Math.min(i, 5);                                                    // ดาบใหญ่สลักรูน
                case 9 -> w = Math.min(i / 2, 4) + (i > 8 && i % 9 < 3 ? 3 - i % 9 : 0);         // ดาบหยัก
                default -> w = Math.min(i / 2, 6);                                               // ดาบเทพ
            }
            int x = cx + shift, row = y + i;
            rect(gui, x - w - 1, row, x + w + 2, row + 1, dark);
            rect(gui, x - w, row, x, row + 1, 0xFFD6D2C6);
            rect(gui, x + 1, row, x + w + 1, row + 1, 0xFF7C7A72);
            rect(gui, x, row, x + 1, row + 1, i > 5 ? color : 0xFFD6D2C6);
            if (g == 8 && i > 8 && i % 8 < 3) rect(gui, x - 1 - i % 8 % 2, row, x + 2 + i % 8 % 2, row + 1, 0xFFFFE9B0);
            if (g >= 10 && i > 6) rect(gui, x - 1, row, x + 2, row + 1, (int) (140 + 115 * pulse) << 24 | 0xFFF6D0);
        }

        switch (g) {
            case 4 -> rect(gui, cx - 6, guard, cx + 7, guard + 3, color);
            case 5 -> {
                rect(gui, cx - 8, guard, cx + 9, guard + 3, color);
                diamond(gui, cx - 9, guard + 1, 2, color);
                diamond(gui, cx + 9, guard + 1, 2, color);
            }
            case 6 -> {
                diamond(gui, cx, guard + 2, 5, color);
                rect(gui, cx + dir * 7, guard + 2, cx + dir * 7 + 1, guard + grip + 4, color);
                rect(gui, Math.min(cx, cx + dir * 7), guard + grip + 4, Math.max(cx, cx + dir * 7) + 1, guard + grip + 5, color);
            }
            case 7 -> {
                for (int k = -10; k <= 10; k++) {
                    int dy = (int) Math.round(4 * Math.sin(k * Math.PI / 10));
                    rect(gui, cx + k, guard - dy, cx + k + 1, guard - dy + 3, color);
                }
            }
            case 8 -> {
                for (int k = 0; k <= 11; k++) {
                    rect(gui, cx - k, guard - k / 2, cx - k + 1, guard - k / 2 + 4, color);
                    rect(gui, cx + k, guard - k / 2, cx + k + 1, guard - k / 2 + 4, color);
                }
            }
            case 9 -> {
                for (int k = 0; k <= 13; k++) {
                    int top = guard - k * 2 / 3, tall = k % 4 == 1 ? 8 : 3;
                    rect(gui, cx - k, top, cx - k + 1, top + tall, color);
                    rect(gui, cx + k, top, cx + k + 1, top + tall, color);
                }
                diamond(gui, cx, guard + 1, 3, 0xFFFF6A3C);
                rect(gui, cx, guard - 1, cx + 1, guard + 4, dark);
            }
            default -> {
                for (int r = 0; r < 3; r++) {
                    for (int k = 2; k <= 14 - r * 3; k++) {
                        int top = guard + r * 3 - k * (3 - r) / 3;
                        rect(gui, cx - k, top, cx - k + 1, top + 2, color);
                        rect(gui, cx + k, top, cx + k + 1, top + 2, color);
                    }
                }
                diamond(gui, cx, guard + 2, 4, color);
                diamond(gui, cx, guard + 2, 2, 0xFFFFFFFF);
                for (int k = 0; k < 3; k++) {          // เศษแสงลอยข้างใบดาบ
                    int bob = (int) Math.round(Math.sin(time / 400.0 + k * 2) * 3);
                    diamond(gui, cx + dir * 11, y + n / 5 + k * n / 4 + bob, 2, 0xFFFFF0C0);
                }
            }
        }

        int end = guard + 4 + grip;
        rect(gui, cx - 1, guard + 4, cx + 2, end, 0xFF4A2A20);
        for (int row = guard + 5; row < end; row += 3) rect(gui, cx - 1, row, cx + 2, row + 1, 0xFF8A6A40);
        switch (g) {
            case 5 -> { diamond(gui, cx, end + 2, 3, color); diamond(gui, cx, end + 2, 1, dark); }
            case 6 -> {
                diamond(gui, cx, end + 1, 2, color);
                int sway = (int) Math.round(Math.sin(time / 500.0) * 2);
                for (int k = 0; k < 8; k++) rect(gui, cx + sway * k / 7, end + 3 + k, cx + sway * k / 7 + 2, end + 4 + k, 0xFFB0352F);
            }
            case 8 -> { diamond(gui, cx, end + 2, 4, color); diamond(gui, cx, end + 2, 1, 0xFFE0453C); }
            case 9 -> {
                diamond(gui, cx, end + 2, 3, color);
                rect(gui, cx - 5, end + 2, cx - 3, end + 7, color);
                rect(gui, cx + 4, end + 2, cx + 6, end + 7, color);
            }
            case 10 -> { diamond(gui, cx, end + 3, 4, color); diamond(gui, cx, end + 3, 2, 0xFFFFFFFF); }
            default -> diamond(gui, cx, end + 2, 3, color);
        }
    }

    static void crossedSwords(GuiGraphics gui, int cx, int cy, int size, int rgb) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = -size; i <= size; i++) {
                int x = cx + side * i, y = cy + i / 2;
                rect(gui, x - 1, y - 1, x + 2, y + 2, 0xFF1A1714);
                rect(gui, x, y, x + 1, y + 1, i < size - 6 ? 0xFFD6D2C6 : 0xFF8A6A40);
            }
            int gx = cx + side * (size - 6), gy = cy + (size - 6) / 2;
            rect(gui, gx - 1, gy - 4, gx + 2, gy + 5, 0xFF000000 | rgb);
        }
        diamond(gui, cx, cy, 3, 0xFF000000 | rgb);
    }

    // มงกุฎ: ขั้นสูงขึ้นกว้างขึ้น สูงขึ้น ยอดมากขึ้น
    static void crown(GuiGraphics gui, int cx, int base, int g, int rgb, long time) {
        int color = 0xFF000000 | rgb;
        int half = 10 + (g - 5) * 4;
        int height = 7 + (g - 5) * 2;
        int points = g >= 9 ? 7 : g >= 7 ? 5 : 3;
        if (g >= 9) {
            int alpha = (int) (50 + 40 * Math.sin(time / 500.0));
            diamond(gui, cx, base - height / 2 - 4, height, alpha << 24 | rgb);
        }
        rect(gui, cx - half - 1, base - 6, cx + half + 2, base + 1, 0xFF1A1714);
        rect(gui, cx - half, base - 5, cx + half + 1, base, color);
        for (int p = 0; p < points; p++) {
            int x = cx - half + 2 + p * (2 * half - 4) / (points - 1);
            int tall = height - Math.abs(p - points / 2) * 2;
            tall = Math.max(4, tall);
            for (int row = 0; row < tall; row++) {
                int w = (tall - row) * 3 / tall;
                rect(gui, x - w, base - 6 - row, x + w + 1, base - 5 - row, color);
            }
            diamond(gui, x, base - 6 - tall, 1, 0xFFFFF0C0);
        }
        for (int x = cx - half + 4; x <= cx + half - 4; x += 8) {
            rect(gui, x - 1, base - 4, x + 2, base - 1, g >= 8 ? 0xFFE0453C : 0xFF2A2620);
        }
        if (g >= 10) {
            int bob = (int) Math.round(Math.sin(time / 400.0) * 2);
            diamond(gui, cx, base - height - 12 + bob, 3, 0xFFFFF0C0);
        }
    }

    static void diamond(GuiGraphics gui, int x, int y, int r, int color) {
        for (int i = -r; i <= r; i++) {
            int half = r - Math.abs(i);
            rect(gui, x - half, y + i, x + half + 1, y + i + 1, color);
        }
    }
}
