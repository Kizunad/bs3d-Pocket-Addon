package dev.kizuna.bs3d.pocket.smoke;

import dev.kizuna.backpack3d.protocol.pb.VolumeProtocol.Container;
import dev.kizuna.bs3d.pocket.api.PocketSlots;
import dev.kizuna.bs3d.vanilla.client.VanillaClient;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** 旧存档整理与死亡掉落：数量以口袋、随身容器和地面实体合计核对，任何一件都不能消失。 */
final class LegacyProbe {
    private static final int SETTLE_TICKS = 40;
    private static final int LEGACY_TOTAL = PocketFixture.LEGACY_STACKS * PocketFixture.FULL_STACK;
    private static final int POCKET_TOTAL = PocketFixture.LEGACY_ROOM * PocketFixture.FULL_STACK;
    private static final int LAST_DEATH_STEP = 3;
    private static final String RESPAWN_KEY = "deathScreen.respawn";
    private final Evidence evidence = new Evidence();
    private boolean armed;
    private boolean legacyShot;
    private int ticks;
    private int deathStep;
    private int carriedBeforeDeath;
    private Map<Item, Integer> beforeDeath;

    boolean arm(Minecraft client) {
        // 口袋只留三个空格，确认同步后再下线，让夹具在保存前写入旧槽位。
        if (!armed) {
            client.getConnection().sendCommand("pocket-fixture legacy");
            armed = true;
            return false;
        }
        var inventory = client.player.getInventory();
        return SmokeStacks.empty(inventory, 0, PocketSlots.AVAILABLE_SLOTS) == PocketFixture.LEGACY_ROOM;
    }

    boolean migrated(Minecraft client, int overlays) {
        // 重登后鹅卵石依次进入口袋、随身容器、脚边，合计不变且提示只出现一次。
        if (client.gui.screen() != null) {
            // 地形加载页关闭前实体可能已同步，等回到游戏画面再截图核对。
            ticks = 0;
            return false;
        }
        var inventory = client.player.getInventory();
        int pocket = SmokeStacks.count(inventory, Items.COBBLESTONE, 0, PocketSlots.AVAILABLE_SLOTS);
        int carried = SmokeStacks.carried(Items.COBBLESTONE);
        int ground = SmokeStacks.ground(client).getOrDefault(Items.COBBLESTONE, 0);
        if (pocket + carried + ground != LEGACY_TOTAL || overlays == 0) {
            ticks = 0;
            return false;
        }
        ticks++;
        if (!legacyShot) {
            // 动作栏提示只停留数秒，数量首次对齐后的下一帧就截图。
            legacyShot = evidence.captured(client, "pocket-legacy.png");
        }
        if (!legacyShot || ticks < SETTLE_TICKS) {
            return false;
        }
        SmokeInput.require(SmokeStacks.removedEmpty(inventory), "旧槽位物品没有迁出");
        SmokeInput.require(pocket == POCKET_TOTAL, "口袋空位没有先被填满");
        SmokeInput.require(carried > 0, "随身容器没有接收口袋放不下的物品");
        SmokeInput.require(ground > 0, "随身容器放不下的物品没有掉在脚边");
        SmokeInput.require(overlays == 1, "迁移提示没有恰好出现一次");
        return true;
    }

    boolean death(Minecraft client) {
        // 返回 true 表示死亡掉落与重生检查完成。
        boolean done = switch (deathStep) {
            case 0 -> kill(client);
            case 1 -> dropped(client);
            case 2 -> respawn(client);
            case 3 -> respawned(client);
            default -> throw new IllegalStateException("未知死亡验收步骤");
        };
        if (done) {
            // 每过一步记一行，超时的时候能从日志看出停在哪一步。
            System.out.println("POCKET_SMOKE_DEATH step " + deathStep + " done");
            deathStep++;
            ticks = 0;
        }
        return deathStep > LAST_DEATH_STEP;
    }

    private boolean kill(Minecraft client) {
        // 记录库存与地面合计；随身容器由 bs3d 整件落成地面背包，不算进掉落物。
        var inventory = SmokeStacks.inventory(client.player.getInventory());
        beforeDeath = SmokeStacks.sum(inventory, SmokeStacks.ground(client));
        carriedBeforeDeath = SmokeStacks.carried(Items.COBBLESTONE);
        client.getConnection().sendCommand("kill");
        return true;
    }

    private boolean dropped(Minecraft client) {
        // 死亡页出现后，地面每种物品的数量都要等于死亡前库存加地面。
        if (!(client.gui.screen() instanceof DeathScreen)) {
            return false;
        }
        if (!SmokeStacks.ground(client).equals(beforeDeath)) {
            return false;
        }
        return evidence.captured(client, "pocket-death.png");
    }

    private static boolean respawn(Minecraft client) {
        // 等原版重生按钮启用后点击它。
        if (!(client.gui.screen() instanceof DeathScreen screen)) {
            throw new IllegalStateException("死亡页提前关闭");
        }
        var button = screen.children().stream()
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(LegacyProbe::respawnButton)
                .findFirst()
                .orElseThrow();
        if (!button.active) {
            return false;
        }
        int x = button.getX() + button.getWidth() / 2;
        int y = button.getY() + button.getHeight() / 2;
        SmokeInput.click(screen, new int[] {x, y});
        return true;
    }

    private static boolean respawnButton(Button button) {
        if (button.getMessage().getContents() instanceof TranslatableContents content) {
            return content.getKey().equals(RESPAWN_KEY);
        }
        return false;
    }

    private boolean respawned(Minecraft client) {
        // 重生后旧槽仍为空。keepInventory 关着时，BS3D 把身上的容器整件落成地面背包（BS3D 1b4bc3d，12-03），
        // 所以重生后身上不该再有容器；灵草囊连同里面的鹅卵石留在死亡点。
        if (!client.player.isAlive() || client.gui.screen() instanceof DeathScreen) {
            return false;
        }
        var state = VanillaClient.instance().volume().state();
        long worn = state.getContainersList().stream().filter(Container::getWorn).count();
        if (worn != 0) {
            if (ticks++ % 100 == 0) {
                System.out.println("POCKET_SMOKE_DEATH 重生后身上还有 " + worn + " 件容器，等快照");
            }
            return false;
        }
        System.out.println(
                "POCKET_SMOKE_DEATH 重生后身上没有容器；快照里附近容器的鹅卵石 "
                        + SmokeStacks.carried(Items.COBBLESTONE)
                        + "，死亡前随身 "
                        + carriedBeforeDeath);
        SmokeInput.require(SmokeStacks.removedEmpty(client.player.getInventory()), "重生后旧槽位持有物品");
        return true;
    }
}
