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
        int mid = (left + right) / 2;
        WeaponMastery.Grade grade = WeaponMastery.GRADES[g - 1];
        int main = 0xFF000000 | grade.from();
        int accent = 0xFF000000 | grade.to();
        GuiGraphics gui = event.getGraphics();

        // ขั้น 4+: มุมรูปตัว L
        corner(gui, left, top, 1, 1, main);
        corner(gui, right, top, -1, 1, main);
        corner(gui, left, bottom, 1, -1, accent);
        corner(gui, right, bottom, -1, -1, accent);

        int white = 0xFFF0F4FF;
        int cy = top - 3;

        // ขั้น 8+: ปีกใบมีดหลังตราดาบ
        if (g >= 8) {
            for (int side = -1; side <= 1; side += 2) {
                for (int f = 0; f < 4; f++) {
                    int y = cy - 6 + f * 3, len = 22 - f * 4;
                    rect(gui, mid + side * 8, y, mid + side * (8 + len), y + 2, f % 2 == 0 ? main : accent);
                    rect(gui, mid + side * (8 + len), y - 1, mid + side * (11 + len), y + 1, white);
                }
            }
        }
        // ขั้น 5+: ดาบไขว้กลางขอบบน
        if (g >= 5) {
            crossedSword(gui, mid, cy, 1, white, main);
            crossedSword(gui, mid, cy, -1, white, main);
            diamond(gui, mid, cy, 3, accent);
        }
        // ขั้น 6+: ดาบแนวนอนคู่ที่ขอบล่าง
        if (g >= 6) {
            for (int side = -1; side <= 1; side += 2) {
                rect(gui, mid + side * 4, bottom - 2, mid + side * 9, bottom, accent);      // ด้าม
                rect(gui, mid + side * 9, bottom - 5, mid + side * 11, bottom + 3, main);   // กระบัง
                rect(gui, mid + side * 11, bottom - 2, mid + side * 30, bottom, white);     // ใบ
                rect(gui, mid + side * 30, bottom - 1, mid + side * 34, bottom, white);     // ปลาย
            }
            diamond(gui, mid, bottom - 1, 3, main);
        }
        // ขั้น 7+: ดาบใหญ่ขนาบสองข้าง
        if (g >= 7) {
            sideSword(gui, left - 6, top, bottom, white, main, accent);
            sideSword(gui, right + 6, top, bottom, white, main, accent);
        }
        // ขั้น 10: มงกุฎเหนือดาบไขว้
        if (g >= 10) {
            int y = cy - 16;
            rect(gui, mid - 8, y, mid + 9, y + 3, main);
            for (int x = -8; x <= 6; x += 7) {
                rect(gui, mid + x, y - 4, mid + x + 3, y, main);
                diamond(gui, mid + x + 1, y - 6, 1, white);
            }
        }
        // ขั้น 10: ประกายแสงวิ่งรอบกรอบ
        if (g >= 10) {
            int width = right - left, height = bottom - top;
            int around = 2 * (width + height);
            for (int i = 0; i < 4; i++) {
                int d = (int) ((System.currentTimeMillis() / 12 + (long) i * around / 4) % around);
                int x, y;
                if (d < width) { x = left + d; y = top; }
                else if (d < width + height) { x = right; y = top + d - width; }
                else if (d < 2 * width + height) { x = right - (d - width - height); y = bottom; }
                else { x = left; y = bottom - (d - 2 * width - height); }
                diamond(gui, x, y, 2, 0xFFFFFFFF);
            }
        }
    }

    static void rect(GuiGraphics gui, int x1, int y1, int x2, int y2, int color) {
        gui.fill(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), 450, color);
    }

    static void corner(GuiGraphics gui, int x, int y, int dx, int dy, int color) {
        rect(gui, x, y, x + dx * 9, y + dy * 2, color);
        rect(gui, x, y, x + dx * 2, y + dy * 9, color);
    }

    // ดาบเฉียง ด้ามอยู่ล่าง ปลายชี้ขึ้นไปฝั่งตรงข้าม
    static void crossedSword(GuiGraphics gui, int cx, int cy, int dir, int blade, int hilt) {
        for (int i = -10; i <= 11; i++) {
            int x = cx + dir * i, y = cy - i;
            rect(gui, x, y, x + 2, y + 2, i < -5 ? hilt : blade);
        }
        for (int k = -3; k <= 3; k++) {          // กระบังดาบ ตั้งฉากกับใบ
            int x = cx + dir * (-5 + k), y = cy + 5 + k;
            rect(gui, x, y, x + 2, y + 2, hilt);
        }
        diamond(gui, cx - dir * 11, cy + 11, 2, hilt);
    }

    static void sideSword(GuiGraphics gui, int x, int top, int bottom, int blade, int hilt, int gem) {
        diamond(gui, x, top - 2, 2, gem);                          // หัวด้าม
        rect(gui, x - 1, top, x + 2, top + 7, hilt);               // ด้าม
        rect(gui, x - 5, top + 7, x + 6, top + 9, gem);            // กระบัง
        rect(gui, x - 2, top + 9, x + 3, bottom - 4, hilt);        // ใบ
        rect(gui, x, top + 9, x + 1, bottom - 4, blade);           // สันดาบ
        for (int i = 0; i < 3; i++) {                              // ปลายแหลม
            rect(gui, x - 2 + i, bottom - 4 + i * 2, x + 3 - i, bottom - 2 + i * 2, blade);
        }
    }

    static void diamond(GuiGraphics gui, int x, int y, int r, int color) {
        for (int i = -r; i <= r; i++) {
            int half = r - Math.abs(i);
            rect(gui, x - half, y + i, x + half + 1, y + i + 1, color);
        }
    }
}
