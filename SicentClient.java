package com.sicent.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatAllowedCharacters;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.FOVUpdateEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

@Mod(modid = SicentClient.MODID, name = SicentClient.NAME, version = SicentClient.VERSION,
     clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
public class SicentClient {
    public static final String MODID = "sicentclient";
    public static final String NAME = "Sicent Client";
    public static final String VERSION = "1.0.0";

    public static final KeyBinding OPEN_GUI = new KeyBinding("Abrir ClickGUI", Keyboard.KEY_RSHIFT, "Sicent Client");
    public static final KeyBinding ZOOM = new KeyBinding("Zoom", Keyboard.KEY_C, "Sicent Client");
    public static final KeyBinding FREELOOK = new KeyBinding("Freelook", Keyboard.KEY_LMENU, "Sicent Client");

    @EventHandler
    public void init(FMLInitializationEvent e) {
        ClientRegistry.registerKeyBinding(OPEN_GUI);
        ClientRegistry.registerKeyBinding(ZOOM);
        ClientRegistry.registerKeyBinding(FREELOOK);

        ModuleManager.init();
        ConfigManager.load();

        MinecraftForge.EVENT_BUS.register(new ModuleManager());
        MinecraftForge.EVENT_BUS.register(this);

        Runtime.getRuntime().addShutdownHook(new Thread(ConfigManager::save));
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (OPEN_GUI.isPressed() && mc.currentScreen == null) {
            mc.displayGuiScreen(new ClickGui());
        }
    }
}

final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ConfigManager() {}

    private static File file() {
        return new File(Minecraft.getMinecraft().mcDataDir, "config/sicentclient.json");
    }

    public static void load() {
        File f = file();
        if (!f.exists()) return;
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
            JsonObject root = new JsonParser().parse(r).getAsJsonObject();
            for (HudModule m : ModuleManager.MODULES) {
                if (!root.has(m.id)) continue;
                JsonObject o = root.getAsJsonObject(m.id);
                if (o.has("enabled")) m.enabled = o.get("enabled").getAsBoolean();
                if (o.has("x")) m.x = o.get("x").getAsInt();
                if (o.has("y")) m.y = o.get("y").getAsInt();
                if (o.has("scale")) m.scale = o.get("scale").getAsFloat();
                m.loadExtra(o);
                m.onToggle(m.enabled);
            }
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    public static void save() {
        JsonObject root = new JsonObject();
        for (HudModule m : ModuleManager.MODULES) {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", m.enabled);
            o.addProperty("x", m.x);
            o.addProperty("y", m.y);
            o.addProperty("scale", m.scale);
            m.saveExtra(o);
            root.add(m.id, o);
        }
        File f = file();
        f.getParentFile().mkdirs();
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            GSON.toJson(root, w);
        } catch (IOException ex) {
            ex.printStackTrace();
        }
    }
}

final class GuiUtil {
    public static final int BG = 0xB8101014;
    public static final int CARD = 0xC01A1A22;
    public static final int CARD_HOVER = 0xD0262632;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int MUTED = 0xFF9A9AA6;
    public static final int ACCENT = 0xFF7C5CFF;
    public static final int OFF = 0xFF44444F;

    private GuiUtil() {}

    /** Retângulo com cantos arredondados (1.8.9 não tem primitiva nativa). */
    public static void roundRect(int x, int y, int w, int h, int r, int c) {
        r = Math.min(r, Math.min(w, h) / 2);
        Gui.drawRect(x, y + r, x + w, y + h - r, c);
        for (int i = 0; i < r; i++) {
            int inset = r - (int) Math.sqrt((double) r * r - (double) (r - i) * (r - i));
            Gui.drawRect(x + inset, y + i, x + w - inset, y + i + 1, c);
            Gui.drawRect(x + inset, y + h - 1 - i, x + w - inset, y + h - i, c);
        }
    }

    public static int lerp(int a, int b, float t) {
        int aa = lerpChannel((a >>> 24) & 255, (b >>> 24) & 255, t);
        int rr = lerpChannel((a >> 16) & 255, (b >> 16) & 255, t);
        int gg = lerpChannel((a >> 8) & 255, (b >> 8) & 255, t);
        int bb = lerpChannel(a & 255, b & 255, t);
        return (aa << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private static int lerpChannel(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }
}

abstract class HudModule {
    public final String id;
    public final String name;
    public boolean enabled;
    public int x, y;
    public float scale = 1f;

    protected final Minecraft mc = Minecraft.getMinecraft();
    /** Dimensões do último render, usadas pelo Editor de HUD. */
    protected int width = 40, height = 10;

    protected HudModule(String name, int x, int y) {
        this.name = name;
        this.id = name.toLowerCase().replace(" ", "");
        this.x = x;
        this.y = y;
    }

    public int getWidth() { return (int) (width * scale); }
    public int getHeight() { return (int) (height * scale); }

    /** Desenha em (0,0) já transformado. Deve atualizar width/height. */
    public abstract void render();

    public void tick() {}
    public void onToggle(boolean on) {}
    public void onRightClick() {}
    public boolean hasHud() { return true; }
    public String subtitle() { return ""; }

    public void loadExtra(JsonObject o) {}
    public void saveExtra(JsonObject o) {}

    protected void drawPanel(int w, int h) {
        width = w;
        height = h;
        GuiUtil.roundRect(0, 0, w, h, 3, GuiUtil.BG);
    }

    protected void text(String s, int px, int py, int color) {
        mc.fontRendererObj.drawStringWithShadow(s, px, py, color);
    }

    protected int textWidth(String s) {
        return mc.fontRendererObj.getStringWidth(s);
    }
}

final class ModuleManager {
    public static final List<HudModule> MODULES = new ArrayList<>();

    public static void init() {
        MODULES.add(new Modules.Fps());
        MODULES.add(new Modules.Cps());
        MODULES.add(new Modules.Keystrokes());
        MODULES.add(new Modules.ToggleMovement());
        MODULES.add(new Modules.Ping());
        MODULES.add(new Modules.Coords());
        MODULES.add(new Modules.Fullbright());
        MODULES.add(new Modules.Zoom());
        MODULES.add(new Modules.Freelook());
        MODULES.add(new Modules.TimeChanger());
    }

    public static <T extends HudModule> T get(Class<T> type) {
        for (HudModule m : MODULES) if (type.isInstance(m)) return type.cast(m);
        return null;
    }

    public static void drawModule(HudModule m) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(m.x, m.y, 0f);
        GlStateManager.scale(m.scale, m.scale, 1f);
        m.render();
        GlStateManager.popMatrix();
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.TEXT) return;
        for (HudModule m : MODULES) {
            if (m.enabled && m.hasHud()) drawModule(m);
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        for (HudModule m : MODULES) m.tick();
    }

    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        if (!e.buttonstate || (e.button != 0 && e.button != 1)) return;
        Modules.Cps cps = get(Modules.Cps.class);
        if (cps != null && cps.enabled) cps.click(e.button);
    }

    @SubscribeEvent
    public void onCameraSetup(EntityViewRenderEvent.CameraSetup e) {
        Modules.Freelook f = get(Modules.Freelook.class);
        if (f != null && f.enabled && f.isActive()) {
            e.setYaw(f.freeYaw);
            e.setPitch(f.freePitch);
        }
    }

    @SubscribeEvent
    public void onFov(FOVUpdateEvent e) {
        Modules.Zoom z = get(Modules.Zoom.class);
        if (z != null && z.enabled && z.factor() < 0.999f) {
            e.setNewfov(e.getFov() * z.factor());
        }
    }
}

final class Modules {
    private Modules() {}

    public static class Fps extends HudModule {
        public Fps() { super("FPS", 4, 4); }

        @Override public void render() {
            String s = "FPS: " + Minecraft.getDebugFPS();
            drawPanel(textWidth(s) + 10, 14);
            text(s, 5, 3, GuiUtil.TEXT);
        }
    }

    public static class Cps extends HudModule {
        private final Deque<Long> left = new ArrayDeque<>();
        private final Deque<Long> right = new ArrayDeque<>();

        public Cps() { super("CPS", 4, 22); }

        public void click(int button) {
            Deque<Long> d = button == 0 ? left : right;
            prune(d);
            d.addLast(System.currentTimeMillis());
        }

        private static void prune(Deque<Long> d) {
            long now = System.currentTimeMillis();
            while (!d.isEmpty() && now - d.peekFirst() > 1000) d.pollFirst();
        }

        @Override public void render() {
            prune(left);
            prune(right);
            String s = "CPS  L: " + left.size() + "   R: " + right.size();
            drawPanel(textWidth(s) + 10, 14);
            text(s, 5, 3, GuiUtil.TEXT);
        }
    }

    public static class Keystrokes extends HudModule {
        private final KeyBinding[] keys;
        private final String[] labels = {"W", "A", "S", "D", "LMB", "RMB", "SPACE"};
        private final int[][] rects = {
            {20, 0, 18, 18}, {0, 20, 18, 18}, {20, 20, 18, 18}, {40, 20, 18, 18},
            {0, 40, 28, 18}, {30, 40, 28, 18}, {0, 60, 58, 14}
        };
        private final float[] anim = new float[7];

        public Keystrokes() {
            super("Keystrokes", 4, 60);
            GameSettings g = Minecraft.getMinecraft().gameSettings;
            keys = new KeyBinding[]{
                g.keyBindForward, g.keyBindLeft, g.keyBindBack, g.keyBindRight,
                g.keyBindAttack, g.keyBindUseItem, g.keyBindJump
            };
            width = 58;
            height = 74;
        }

        @Override public void render() {
            for (int i = 0; i < keys.length; i++) {
                float target = keys[i].isKeyDown() ? 1f : 0f;
                anim[i] += (target - anim[i]) * 0.25f;
                int[] r = rects[i];
                GuiUtil.roundRect(r[0], r[1], r[2], r[3], 3,
                        GuiUtil.lerp(GuiUtil.BG, GuiUtil.ACCENT, anim[i]));
                int tw = textWidth(labels[i]);
                text(labels[i], r[0] + (r[2] - tw) / 2, r[1] + (r[3] - 8) / 2, GuiUtil.TEXT);
            }
        }
    }

    public static class ToggleMovement extends HudModule {
        private boolean sprintOn, sneakOn, wasSprint, wasSneak;

        public ToggleMovement() { super("ToggleSprint/Sneak", 4, 190); }

        private int sprintKey() { return mc.gameSettings.keyBindSprint.getKeyCode(); }
        private int sneakKey() { return mc.gameSettings.keyBindSneak.getKeyCode(); }

        @Override public void onToggle(boolean on) {
            if (!on) {
                sprintOn = sneakOn = false;
                KeyBinding.setKeyBindState(sprintKey(), Keyboard.isKeyDown(sprintKey()));
                KeyBinding.setKeyBindState(sneakKey(), Keyboard.isKeyDown(sneakKey()));
            }
        }

        @Override public void tick() {
            if (!enabled || mc.currentScreen != null) return;
            int sk = sprintKey(), nk = sneakKey();
            boolean s = Keyboard.isKeyDown(sk), n = Keyboard.isKeyDown(nk);
            if (s && !wasSprint) sprintOn = !sprintOn;
            if (n && !wasSneak) sneakOn = !sneakOn;
            wasSprint = s;
            wasSneak = n;
            KeyBinding.setKeyBindState(sk, sprintOn || s);
            KeyBinding.setKeyBindState(nk, sneakOn || n);
        }

        @Override public void render() {
            String a = "Sprint: " + (sprintOn ? "ATIVO" : "OFF");
            String b = "Agachar: " + (sneakOn ? "ATIVO" : "OFF");
            drawPanel(Math.max(textWidth(a), textWidth(b)) + 10, 24);
            text(a, 5, 3, sprintOn ? 0xFF55FF55 : GuiUtil.TEXT);
            text(b, 5, 13, sneakOn ? 0xFF55FF55 : GuiUtil.TEXT);
        }
    }

    public static class Ping extends HudModule {
        public Ping() { super("Ping", 4, 140); }

        @Override public void render() {
            String s;
            int color = GuiUtil.TEXT;
            if (mc.getCurrentServerData() == null) {
                s = "Ping: --";
            } else {
                long p = mc.getCurrentServerData().pingToServer;
                s = "Ping: " + p + " ms";
                color = p < 100 ? 0xFF55FF55 : p < 200 ? 0xFFFFFF55 : 0xFFFF5555;
            }
            drawPanel(textWidth(s) + 10, 14);
            text(s, 5, 3, color);
        }
    }

    public static class Coords extends HudModule {
        public Coords() { super("Coordenadas", 4, 160); }

        @Override public void render() {
            EntityPlayer p = mc.thePlayer;
            if (p == null || mc.theWorld == null) return;
            int x = (int) Math.floor(p.posX), y = (int) Math.floor(p.posY), z = (int) Math.floor(p.posZ);
            String biome = mc.theWorld.getBiomeGenForCoords(new BlockPos(x, y, z)).biomeName;
            String[] lines = {
                "X: " + x + "  Y: " + y + "  Z: " + z,
                "Bioma: " + biome,
                "Direção: " + direction(p.rotationYaw)
            };
            int maxW = 0;
            for (String l : lines) maxW = Math.max(maxW, textWidth(l));
            drawPanel(maxW + 10, lines.length * 10 + 6);
            for (int i = 0; i < lines.length; i++) text(lines[i], 5, 3 + i * 10, GuiUtil.TEXT);
        }

        static String direction(float yaw) {
            float a = ((yaw % 360) + 360) % 360;
            if (a >= 45 && a < 135) return "O";
            if (a >= 135 && a < 225) return "N";
            if (a >= 225 && a < 315) return "L";
            return "S";
        }
    }

    public static class Fullbright extends HudModule {
        private float saved = -1f;

        public Fullbright() { super("Fullbright", 0, 0); }
        @Override public boolean hasHud() { return false; }

        @Override public void onToggle(boolean on) {
            GameSettings g = mc.gameSettings;
            if (on) {
                if (saved < 0) saved = g.gammaSetting;
            } else if (saved >= 0) {
                g.gammaSetting = saved;
                saved = -1f;
            }
        }

        @Override public void tick() {
            if (enabled && mc.gameSettings.gammaSetting < 1000f) mc.gameSettings.gammaSetting = 1000f;
        }
    }

    public static class Zoom extends HudModule {
        private float current = 1f;

        public Zoom() { super("Zoom", 0, 0); }
        @Override public boolean hasHud() { return false; }

        @Override public void tick() {
            float target = enabled && SicentClient.ZOOM.isKeyDown() ? 0.25f : 1f;
            current += (target - current) * 0.2f;
        }

        public float factor() { return current; }
    }

    public static class Freelook extends HudModule {
        public float freeYaw, freePitch;
        private float lastYaw, lastPitch;
        private boolean active;

        public Freelook() { super("Freelook", 0, 0); }
        @Override public boolean hasHud() { return false; }
        public boolean isActive() { return active; }

        @Override public void tick() {
            EntityPlayer p = mc.thePlayer;
            if (p == null) return;
            boolean on = enabled && SicentClient.FREELOOK.isKeyDown() && mc.currentScreen == null;
            if (on) {
                if (!active) {
                    freeYaw = p.rotationYaw;
                    freePitch = p.rotationPitch;
                } else {
                    freeYaw += p.rotationYaw - lastYaw;
                    freePitch = Math.max(-90f, Math.min(90f, freePitch + (p.rotationPitch - lastPitch)));
                    p.rotationYaw = lastYaw;
                    p.rotationPitch = lastPitch;
                }
            }
            lastYaw = p.rotationYaw;
            lastPitch = p.rotationPitch;
            active = on;
        }
    }

    public static class TimeChanger extends HudModule {
        private static final long[] TIMES = {6000L, 12000L, 18000L};
        private static final String[] NAMES = {"Dia", "Pôr do sol", "Noite"};
        private int mode;

        public TimeChanger() { super("TimeChanger", 0, 0); }
        @Override public boolean hasHud() { return false; }

        public void cycleMode() { mode = (mode + 1) % TIMES.length; }
        @Override public String subtitle() { return NAMES[mode]; }
        @Override public void onRightClick() { cycleMode(); }

        @Override public void tick() {
            if (enabled && mc.theWorld != null) mc.theWorld.setWorldTime(TIMES[mode]);
        }

        @Override public void loadExtra(JsonObject o) {
            if (o.has("mode")) mode = Math.max(0, Math.min(TIMES.length - 1, o.get("mode").getAsInt()));
        }

        @Override public void saveExtra(JsonObject o) { o.addProperty("mode", mode); }
    }
}

class ClickGui extends GuiScreen {
    private static final int W = 360, H = 240, PAD = 10, CARD_H = 36, GAP = 6;
    private String search = "";
    private int px, py;

    @Override
    public void initGui() {
        px = (width - W) / 2;
        py = (height - H) / 2;
    }

    private List<HudModule> filtered() {
        List<HudModule> out = new ArrayList<>();
        String q = search.toLowerCase();
        for (HudModule m : ModuleManager.MODULES) {
            if (m.name.toLowerCase().contains(q)) out.add(m);
        }
        return out;
    }

    private int cardW() { return (W - PAD * 2 - GAP) / 2; }
    private int cardX(int i) { return px + PAD + (i % 2) * (cardW() + GAP); }
    private int cardY(int i) { return py + 56 + (i / 2) * (CARD_H + GAP); }
    private int editorY() { return py + H - PAD - 18; }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        drawDefaultBackground();
        GuiUtil.roundRect(px, py, W, H, 8, GuiUtil.BG);
        fontRendererObj.drawStringWithShadow("Sicent Client", px + PAD, py + PAD, GuiUtil.TEXT);

        GuiUtil.roundRect(px + PAD, py + 28, W - PAD * 2, 18, 4, 0xA0000000);
        boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
        String shown = search.isEmpty() ? "Pesquisar módulos..." : search + (caret ? "_" : "");
        fontRendererObj.drawStringWithShadow(shown, px + PAD + 6, py + 33,
                search.isEmpty() ? GuiUtil.MUTED : GuiUtil.TEXT);

        List<HudModule> list = filtered();
        for (int i = 0; i < list.size(); i++) {
            if (cardY(i) + CARD_H > editorY() - 4) break;
            HudModule m = list.get(i);
            int x = cardX(i), y = cardY(i), w = cardW();
            boolean hover = inside(mx, my, x, y, w, CARD_H);
            GuiUtil.roundRect(x, y, w, CARD_H, 6, hover ? GuiUtil.CARD_HOVER : GuiUtil.CARD);
            fontRendererObj.drawStringWithShadow(m.name, x + 8, y + 6, GuiUtil.TEXT);
            String sub = m.subtitle();
            if (!sub.isEmpty()) fontRendererObj.drawString(sub, x + 8, y + 19, GuiUtil.MUTED);

            int tx = x + w - 28, ty = y + CARD_H / 2 - 5;
            GuiUtil.roundRect(tx, ty, 20, 10, 5, m.enabled ? GuiUtil.ACCENT : GuiUtil.OFF);
            GuiUtil.roundRect(m.enabled ? tx + 11 : tx + 1, ty + 1, 8, 8, 4, 0xFFFFFFFF);
        }

        GuiUtil.roundRect(px + PAD, editorY(), W - PAD * 2, 18, 4, GuiUtil.ACCENT);
        drawCenteredString(fontRendererObj, "Editor de HUD", px + W / 2, editorY() + 5, GuiUtil.TEXT);
    }

    @Override
    protected void mouseClicked(int mx, int my, int btn) throws IOException {
        super.mouseClicked(mx, my, btn);
        if (btn == 0 && inside(mx, my, px + PAD, editorY(), W - PAD * 2, 18)) {
            mc.displayGuiScreen(new HudEditorScreen());
            return;
        }
        List<HudModule> list = filtered();
        for (int i = 0; i < list.size(); i++) {
            if (cardY(i) + CARD_H > editorY() - 4) break;
            if (inside(mx, my, cardX(i), cardY(i), cardW(), CARD_H)) {
                HudModule m = list.get(i);
                if (btn == 0) {
                    m.enabled = !m.enabled;
                    m.onToggle(m.enabled);
                } else if (btn == 1) {
                    m.onRightClick();
                }
                ConfigManager.save();
                return;
            }
        }
    }

    @Override
    protected void keyTyped(char c, int code) throws IOException {
        if (code == Keyboard.KEY_RSHIFT) {
            mc.displayGuiScreen(null);
            return;
        }
        if (code == Keyboard.KEY_BACK) {
            if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
            return;
        }
        if (ChatAllowedCharacters.isAllowedCharacter(c) && search.length() < 24) {
            search += c;
            return;
        }
        super.keyTyped(c, code);
    }

    @Override
    public void onGuiClosed() { ConfigManager.save(); }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}

class HudEditorScreen extends GuiScreen {
    private HudModule target;
    private boolean resizing;
    private int offX, offY, startMX, startMY;
    private float startScale;

    private HudModule hit(int mx, int my) {
        for (int i = ModuleManager.MODULES.size() - 1; i >= 0; i--) {
            HudModule m = ModuleManager.MODULES.get(i);
            if (!m.enabled || !m.hasHud()) continue;
            if (mx >= m.x && mx <= m.x + m.getWidth() && my >= m.y && my <= m.y + m.getHeight()) return m;
        }
        return null;
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        drawRect(0, 0, width, height, 0x90000000);
        drawCenteredString(fontRendererObj,
                "Editor de HUD: arraste para mover, use o canto para redimensionar", width / 2, 12, GuiUtil.TEXT);
        drawCenteredString(fontRendererObj, "ESC para salvar e sair", width / 2, 24, GuiUtil.MUTED);

        HudModule hovered = hit(mx, my);
        for (HudModule m : ModuleManager.MODULES) {
            if (!m.enabled || !m.hasHud()) continue;
            ModuleManager.drawModule(m);
            int w = m.getWidth(), h = m.getHeight();
            int col = (m == target || m == hovered) ? GuiUtil.ACCENT : 0x60FFFFFF;
            outline(m.x - 2, m.y - 2, w + 4, h + 4, col);
            drawRect(m.x + w - 4, m.y + h - 4, m.x + w, m.y + h, GuiUtil.ACCENT);
        }
    }

    private static void outline(int x, int y, int w, int h, int c) {
        drawRect(x, y, x + w, y + 1, c);
        drawRect(x, y + h - 1, x + w, y + h, c);
        drawRect(x, y, x + 1, y + h, c);
        drawRect(x + w - 1, y, x + w, y + h, c);
    }

    @Override
    protected void mouseClicked(int mx, int my, int btn) throws IOException {
        super.mouseClicked(mx, my, btn);
        if (btn != 0) return;
        HudModule m = hit(mx, my);
        if (m == null) return;
        target = m;
        if (mx >= m.x + m.getWidth() - 6 && my >= m.y + m.getHeight() - 6) {
            resizing = true;
            startScale = m.scale;
            startMX = mx;
            startMY = my;
        } else {
            offX = mx - m.x;
            offY = my - m.y;
        }
    }

    @Override
    protected void mouseClickMove(int mx, int my, int btn, long timeSinceLastClick) {
        if (target == null) return;
        if (resizing) {
            float s = startScale + ((mx - startMX) + (my - startMY)) / 150f;
            target.scale = Math.max(0.5f, Math.min(3f, s));
        } else {
            target.x = clamp(mx - offX, 0, width - target.getWidth());
            target.y = clamp(my - offY, 0, height - target.getHeight());
        }
    }

    @Override
    protected void mouseReleased(int mx, int my, int state) {
        target = null;
        resizing = false;
    }

    @Override
    public void onGuiClosed() { ConfigManager.save(); }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
