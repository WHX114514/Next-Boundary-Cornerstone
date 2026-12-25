package cn.rbq108.nextboundarycornerstone.ServeMiao;

import cn.rbq108.nextboundarycornerstone.main;
import cn.rbq108.nextboundarycornerstone.VariableLibrary.GlobalVariables;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;




@EventBusSubscriber(modid = main.MODID)
public class AllowFly {

    private static final String FLIGHT_GRANTED = main.MODID + ".flight_granted";

    /** Restore only flight permission granted by this mod when leaving zero gravity. */
    public static void updateFlightPermission(Player player, boolean granted) {
        var data = player.getPersistentData();
        var abilities = player.getAbilities();
        boolean changed = false;
        if (granted && !abilities.mayfly) {
            data.putBoolean(FLIGHT_GRANTED, true);
            abilities.mayfly = true;
            changed = true;
        } else if (!granted && data.getBoolean(FLIGHT_GRANTED)) {
            data.remove(FLIGHT_GRANTED);
            if (!player.isCreative() && !player.isSpectator()) {
                abilities.mayfly = false;
                abilities.flying = false;
                changed = true;
            }
        } else if (!abilities.mayfly && abilities.flying && !player.isCreative() && !player.isSpectator()) {
            abilities.flying = false;
            changed = true;
        }
        if (changed) player.onUpdateAbilities();
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        Player player = event.player;

        /*不是这个if在这有任何卵用吗？
        if (!player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
        }*//*else{
            player.getAbilities().mayfly = false;
            player.onUpdateAbilities();
        }*/
        /*GameType gameMode = null;
        if (Minecraft.getInstance().gameMode != null) {
            gameMode = Minecraft.getInstance().gameMode.getPlayerMode();
        }

        Caused by: java.lang.RuntimeException: Attempted to load class net/minecraft/client/Minecraft for invalid dist DEDICATED_SERVER
        显然，这坨东西在服务端会崩溃
        */
        //我写的这是啥？

        // 核心同步：如果当前是在服务端，且重力控制权在核心前置手中，主动通过 setNoGravity 维持玩家重力状态
        if (!player.level().isClientSide) {
            boolean isSpectatorAndRestored = cn.rbq108.nextboundarycornerstone.ServeMiao.communication.NetworkHandler.isSpectatorAndRestored(player);
            if (GlobalVariables.B_CanBackpackGrantGravity && !isSpectatorAndRestored) {
                boolean isWearingBackpack = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)
                        .is(cn.rbq108.nextboundarycornerstone.main.BASIC_BACKPACK.get());
                boolean isInSpace = player.level().dimension().location().getPath().equals("space");
                boolean shouldBeZeroG = cn.rbq108.nextboundarycornerstone.VariableLibrary.debug.FORCE_LOW_GRAVITY || isWearingBackpack || isInSpace;
                if (player.isNoGravity() != shouldBeZeroG) {
                    player.setNoGravity(shouldBeZeroG);
                }
            }
        }

        updateFlightPermission(player, false);
        /*GameType gameMode = GameType.SURVIVAL;
        // 逻辑：(开启了低重力) 或者 (是创造模式) 或者 (是旁观者模式) → 这三种情况都必须能飞
        boolean targetMayFly = GlobalVariables.B_LowGravity || player.isCreative() || player.isSpectator();

        if (player.getAbilities().mayfly != targetMayFly) {
            player.getAbilities().mayfly = targetMayFly;
            if (!targetMayFly) {
                player.getAbilities().flying = false;
            }

            player.onUpdateAbilities();
        }*/
        /*
        boolean canFly = GlobalVariables.B_LowGravity || player.isCreative() || player.isSpectator();

        if (player.getAbilities().mayfly != canFly) {
            player.getAbilities().mayfly = canFly;
            // 如果失去了飞行权限，强制停止飞行状态，防止生存模式卡在半空
            if (!canFly) player.getAbilities().flying = false;

            player.onUpdateAbilities();
        }/*
        if (player instanceof ServerPlayer serverPlayer) {
            gameMode = serverPlayer.gameMode.getGameModeForPlayer();
        } else if (player.level().isClientSide) {

        }
        if (GlobalVariables.B_LowGravity) {
            player.getAbilities().flying = true;
            player.getAbilities().mayfly = true;//zheli!

            player.onUpdateAbilities();
        } else if (GlobalVariables.B_LowGravity == false && (gameMode == GameType.SURVIVAL || gameMode == GameType.ADVENTURE)) {
            //player.getAbilities().flying = false;//false;刚注释掉的，我发现这行启用创造就会飞不了
            player.getAbilities().mayfly = true;//false;

            //System.out.println("设置后(调用前)1: " + player.getAbilities().mayfly);
            //可能是时序问题？注释掉这两个println后就没用了，必须加一个sleep才能用，或者重新把这个println弄回来？
            //try { Thread.sleep(1); } catch (InterruptedException e) {}
            player.onUpdateAbilities();
            //System.out.println("调用后2: " + player.getAbilities().mayfly);

        }*/


        /*
        if (GlobalVariables.B_LowGravity) {
            if (!player.getAbilities().mayfly) {
                player.getAbilities().mayfly = true;
                player.onUpdateAbilities();
            }
        } else {
            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }*/
    }
}


/*public class AllowFly {

    /*
     *
     *
     *
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        Player player = event.player;


        if (GlobalVariables.B_LowGravity) {

            if (!player.getAbilities().mayfly) {
                player.getAbilities().mayfly = true;


                player.onUpdateAbilities();
            }
        }

        else {
            // 创造模式和旁观模式不归咱们管喵
            if (!player.isCreative() && !player.isSpectator()) {
                if (player.getAbilities().mayfly) {
                    player.getAbilities().mayfly = false;
                    player.getAbilities().flying = false; // 关掉开关后强制落地姿态
                    player.onUpdateAbilities();
                }
            }
        }
    }
}*/

//下面这一坨tm是啥啊
/*

 *
package cn.rbq108.test.ServeMiao;

import cn.rbq108.test.main;
import cn.rbq108.test.VariableLibrary.GlobalVariables;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;


@EventBusSubscriber(modid = main.MODID)
public class AllowFly {

    /**

     * 只要玩家的 mayfly 属性为 true，服务器的anti-fly就不执行
     *
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        Player player = event.player;


        if (GlobalVariables.B_LowGravity) {


            if (!player.getAbilities().mayfly) {

                player.getAbilities().mayfly = true;


                player.onUpdateAbilities();
            }

        } else {


            if (!player.isCreative() && !player.isSpectator() && player.getAbilities().mayfly) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false; // 落地时停止飞行姿态
                player.onUpdateAbilities();
            }
        }
    }
}*/
