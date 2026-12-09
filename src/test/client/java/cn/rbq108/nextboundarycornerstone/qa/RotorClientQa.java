package cn.rbq108.nextboundarycornerstone.qa;

import cn.rbq108.nextboundarycornerstone.VariableLibrary.GlobalVariables;
import cn.rbq108.nextboundarycornerstone.core.Keybinds;
import cn.rbq108.nextboundarycornerstone.motion.gravity.CreateGravity;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

import java.nio.file.Files;
import java.nio.file.Path;

public final class RotorClientQa {
    private static boolean kick;
    private final long started = System.nanoTime();
    private int connections, supportedTicks;
    private Vector3f firstUp;
    private boolean rotated, rejoined, kickSent, finished;

    RotorClientQa() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    public static boolean isHeld(KeyMapping mapping) { return kick && mapping == Keybinds.B_UP; }

    private void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var client = Minecraft.getInstance();
        try {
            require(System.nanoTime() - started < 235_000_000_000L, "client timed out");
            client.options.pauseOnLostFocus = false;
            client.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            client.options.renderDistance().set(4);
            if (client.screen != null && client.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen")) {
                client.setScreen(new TitleScreen());
            }
            if (client.screen instanceof TitleScreen && client.getOverlay() == null && (connections == 0 || rejoined && connections == 1)) {
                ConnectScreen.startConnecting(client.screen, client, ServerAddress.parseString("127.0.0.1:25581"),
                        new ServerData("Rotor QA", "127.0.0.1:25581", ServerData.Type.OTHER), false, null);
                connections++;
            }
            kick = false;
            boolean pilot = client.getUser().getName().equals("RotorPilot");
            var player = client.player;
            if (player != null && client.screen == null && CreateGravity.supportedPlayer(player)) {
                supportedTicks++;
                var up = GlobalVariables.currentQuat.transform(new Vector3f(0, 1, 0));
                if (firstUp == null) firstUp = up;
                rotated |= firstUp.dot(up) < .25f;
                if (pilot && !kickSent && Files.exists(Path.of("../kick"))) {
                    kick = true;
                    kickSent = true;
                }
            }
            if (!pilot && !rejoined && player != null && Files.exists(Path.of("../reconnect"))) {
                require(!CreateGravity.supportedPlayer(player), "client support persisted after disassembly");
                rejoined = true;
                client.level.disconnect();
                client.disconnect(new TitleScreen());
            }
            Path report = Path.of("../report.txt");
            if (Files.exists(report)) {
                var result = Files.readString(report);
                require(result.startsWith("PASS "), result);
                require(supportedTicks >= 75 && rotated && (pilot ? kickSent : rejoined && connections == 2),
                        "insufficient client coverage: supported=" + supportedTicks + " rotated=" + rotated + " connections=" + connections);
                finish(client, "PASS supportedTicks=" + supportedTicks + " rotated=" + rotated + " connections=" + connections);
            }
        } catch (Throwable failure) {
            LogUtils.getLogger().error("Rotor client QA failed", failure);
            finish(client, "FAIL " + failure);
        }
    }

    private void finish(Minecraft client, String result) {
        finished = true;
        try {
            Files.writeString(Path.of("report.txt"), result + "\n");
        } catch (Exception failure) {
            LogUtils.getLogger().error("Cannot save rotor client QA report", failure);
        }
        client.stop();
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
