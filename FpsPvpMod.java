package br.fpspvp;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderBlockOverlayEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

@Mod(modid = FpsPvpMod.MODID,
        name = FpsPvpMod.NAME,
        version = FpsPvpMod.VERSION,
        clientSideOnly = true,
        acceptableRemoteVersions = "*",
        acceptedMinecraftVersions = "[1.8.9]")
public class FpsPvpMod {
    public static final String MODID = "fpspvpboost";
    public static final String NAME = "FPS PvP Boost";
    public static final String VERSION = "1.0.0";

    public static final String KEY_CATEGORY = "FPS PvP Boost";
    public static final KeyBinding KEY_MENU = new KeyBinding("Abrir menu", Keyboard.KEY_RSHIFT, KEY_CATEGORY);
    public static final KeyBinding KEY_ZOOM = new KeyBinding("Zoom", Keyboard.KEY_C, KEY_CATEGORY);
    public static final KeyBinding KEY_FULLBRIGHT = new KeyBinding("Liga/desliga Fullbright", Keyboard.KEY_NONE, KEY_CATEGORY);

    /** Usado pelo comando /fpspvp: o menu abre no proximo tick (depois do chat fechar). */
    public static volatile boolean openMenuRequested = false;

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        ModConfig.init(event.getModConfigurationDirectory());
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        ClientRegistry.registerKeyBinding(KEY_MENU);
        ClientRegistry.registerKeyBinding(KEY_ZOOM);
        ClientRegistry.registerKeyBinding(KEY_FULLBRIGHT);

        MinecraftForge.EVENT_BUS.register(new Features());
        MinecraftForge.EVENT_BUS.register(new Hud());

        ClientCommandHandler.instance.registerCommand(new CommandBase() {
            @Override
            public String getCommandName() {
                return "fpspvp";
            }

            @Override
            public List<String> getCommandAliases() {
                return Collections.singletonList("fpm");
            }

            @Override
            public String getCommandUsage(ICommandSender sender) {
                return "/fpspvp - abre o menu do FPS PvP Boost";
            }

            @Override
            public int getRequiredPermissionLevel() {
                return 0;
            }

            @Override
            public boolean canCommandSenderUseCommand(ICommandSender sender) {
                return true;
            }

            @Override
            public void processCommand(ICommandSender sender, String[] args) {
                openMenuRequested = true;
            }
        });
    }
}

/**
 * Uma opcao do mod: ou liga/desliga (toggle) ou um seletor que cicla entre valores.
 */
final class Setting {
    public final String key;
    public final String label;
    public final String category;

    private final String[] names;
    private final int[] values;
    private final boolean toggle;
    private int index;

    private Setting(String key, String label, String category, int def,
                    String[] names, int[] values, boolean toggle) {
        this.key = key;
        this.label = label;
        this.category = category;
        this.names = names;
        this.values = values;
        this.toggle = toggle;
        this.index = def;
    }

    public static Setting toggle(String key, String label, String category, boolean def) {
        return new Setting(key, label, category, def ? 1 : 0,
                new String[]{"OFF", "ON"}, new int[]{0, 1}, true);
    }

    public static Setting cycle(String key, String label, String category, int defIndex,
                                String[] names, int[] values) {
        return new Setting(key, label, category, defIndex, names, values, false);
    }

    /** Para toggles: true se ligado. */
    public boolean on() {
        return values[index] != 0;
    }

    /** Para seletores: o valor numerico da escolha atual. */
    public int value() {
        return values[index];
    }

    public void next() {
        index = (index + 1) % names.length;
    }

    public String display() {
        String n = names[index];
        if (toggle) {
            n = (index == 1 ? "\u00a7a" : "\u00a7c") + n;
        }
        return label + ": " + n;
    }

    void load(String raw) {
        try {
            int i = Integer.parseInt(raw.trim());
            if (i >= 0 && i < names.length) {
                index = i;
            }
        } catch (NumberFormatException ignored) {
            // mantem o padrao
        }
    }

    String save() {
        return String.valueOf(index);
    }
}

/**
 * Todas as opcoes do mod. Salvas em config/fpspvpboost.properties.
 */
final class ModConfig {
    private static final List<Setting> ALL = new ArrayList<Setting>();
    private static File file;

    // ---------------------------------------------------------------- FPS
    public static final Setting DYNAMIC_FPS = reg(Setting.toggle(
            "dynamicFps", "FPS din\u00e2mico (janela em 2\u00ba plano)", "FPS", true));
    public static final Setting UNFOCUSED_FPS = reg(Setting.cycle(
            "unfocusedFps", "FPS em 2\u00ba plano", "FPS", 1,
            new String[]{"5", "10", "20", "30"}, new int[]{5, 10, 20, 30}));
    public static final Setting NO_WEATHER = reg(Setting.toggle(
            "noWeather", "Sem chuva/neve", "FPS", false));
    public static final Setting NO_SHADOWS = reg(Setting.toggle(
            "noShadows", "Sem sombras de entidades", "FPS", false));
    public static final Setting CULL_DIST = reg(Setting.cycle(
            "cullDist", "Ocultar mobs longe (blocos)", "FPS", 0,
            new String[]{"OFF", "16", "32", "48", "64"}, new int[]{0, 16, 32, 48, 64}));

    // -------------------------------------------------------------- Visual
    public static final Setting FULLBRIGHT = reg(Setting.toggle(
            "fullbright", "Fullbright", "Visual", false));
    public static final Setting NO_FIRE = reg(Setting.toggle(
            "noFire", "Sem fogo na tela", "Visual", true));
    public static final Setting TIME = reg(Setting.cycle(
            "time", "Hora do dia (s\u00f3 visual)", "Visual", 0,
            new String[]{"OFF", "Dia", "P\u00f4r do sol", "Noite"},
            new int[]{-1, 1000, 12500, 18000}));
    public static final Setting ZOOM_LEVEL = reg(Setting.cycle(
            "zoomLevel", "Zoom (tecla C)", "Visual", 2,
            new String[]{"2x", "3x", "4x", "6x", "8x"}, new int[]{2, 3, 4, 6, 8}));
    public static final Setting ZOOM_SMOOTH = reg(Setting.toggle(
            "zoomSmooth", "Zoom com c\u00e2mera suave", "Visual", true));

    // ----------------------------------------------------------------- HUD
    public static final Setting HUD_FPS = reg(Setting.toggle("hudFps", "Mostrar FPS", "HUD", true));
    public static final Setting HUD_CPS = reg(Setting.toggle("hudCps", "Mostrar CPS", "HUD", true));
    public static final Setting HUD_PING = reg(Setting.toggle("hudPing", "Mostrar Ping", "HUD", true));
    public static final Setting HUD_COORDS = reg(Setting.toggle("hudCoords", "Mostrar coordenadas", "HUD", false));
    public static final Setting HUD_SCALE = reg(Setting.cycle(
            "hudScale", "Tamanho do HUD", "HUD", 1,
            new String[]{"75%", "100%", "125%", "150%"}, new int[]{75, 100, 125, 150}));
    public static final Setting HUD_BG = reg(Setting.toggle("hudBg", "Fundo do texto", "HUD", false));
    public static final Setting HUD_SHADOW = reg(Setting.toggle("hudShadow", "Sombra no texto", "HUD", true));

    // ----------------------------------------------------------------- PvP
    public static final Setting AUTO_SPRINT = reg(Setting.toggle(
            "autoSprint", "Sprint autom\u00e1tico", "PvP", false));
    public static final Setting PVP_REACH = reg(Setting.toggle("pvpReach", "Mostrar Reach", "PvP", true));
    public static final Setting PVP_COMBO = reg(Setting.toggle("pvpCombo", "Contador de Combo", "PvP", true));
    public static final Setting PVP_TARGET = reg(Setting.toggle("pvpTarget", "Vida do alvo", "PvP", true));
    public static final Setting PVP_ARMOR = reg(Setting.toggle("pvpArmor", "Status da armadura", "PvP", true));
    public static final Setting PVP_POTIONS = reg(Setting.toggle("pvpPotions", "Efeitos de po\u00e7\u00e3o", "PvP", true));
    public static final Setting PVP_KEYS = reg(Setting.toggle("pvpKeys", "Keystrokes (WASD/CPS)", "PvP", false));

    private ModConfig() {
    }

    private static Setting reg(Setting s) {
        ALL.add(s);
        return s;
    }

    public static List<Setting> all() {
        return Collections.unmodifiableList(ALL);
    }

    public static void init(File configDir) {
        file = new File(configDir, "fpspvpboost.properties");
        load();
        save(); // cria o arquivo com os padroes na primeira vez
    }

    public static void load() {
        if (file == null || !file.exists()) {
            return;
        }
        Properties p = new Properties();
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            p.load(in);
        } catch (IOException e) {
            return;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nada a fazer
                }
            }
        }
        for (Setting s : ALL) {
            String v = p.getProperty(s.key);
            if (v != null) {
                s.load(v);
            }
        }
    }

    public static void save() {
        if (file == null) {
            return;
        }
        Properties p = new Properties();
        for (Setting s : ALL) {
            p.setProperty(s.key, s.save());
        }
        FileOutputStream out = null;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            out = new FileOutputStream(file);
            p.store(out, "FPS PvP Boost - indice da opcao escolhida");
        } catch (IOException ignored) {
            // config e best-effort
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                    // nada a fazer
                }
            }
        }
    }
}

/**
 * Funcoes de FPS e visual. Tudo e feito por eventos do Forge (sem alterar bytecode),
 * entao funciona com o Forge 1.8.9 normal, inclusive no PojavLauncher.
 */
class Features {
    private static final int MENU_BUTTON_ID = 7777;

    private final Minecraft mc = Minecraft.getMinecraft();

    // FPS dinamico
    private boolean wasUnfocused = false;
    private int savedFps = 260;

    // Fullbright
    private boolean fullbrightActive = false;
    private float savedGamma = 1.0F;

    // Sprint
    private boolean sprintForced = false;

    // Zoom
    private boolean zooming = false;
    private boolean smoothApplied = false;
    private boolean savedSmooth = false;
    private float zoomUser = 1.0F;
    private float zoomTarget = 1.0F;
    private float zoomCurrent = 1.0F;

    // ------------------------------------------------------------------ tick

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }

        boolean menuKey = FpsPvpMod.KEY_MENU.isPressed();
        if ((menuKey && mc.currentScreen == null) || FpsPvpMod.openMenuRequested) {
            FpsPvpMod.openMenuRequested = false;
            mc.displayGuiScreen(new GuiModMenu(mc.currentScreen));
        }
        while (FpsPvpMod.KEY_FULLBRIGHT.isPressed()) {
            ModConfig.FULLBRIGHT.next();
            ModConfig.save();
        }

        handleDynamicFps();
        handleFullbright();
        handleShadows();
        handleWorld();
        handleSprint();
        handleZoomState();
    }

    private void handleDynamicFps() {
        boolean unfocused = ModConfig.DYNAMIC_FPS.on() && !Display.isActive();
        if (unfocused && !wasUnfocused) {
            savedFps = mc.gameSettings.limitFramerate;
            mc.gameSettings.limitFramerate = ModConfig.UNFOCUSED_FPS.value();
            wasUnfocused = true;
        } else if (!unfocused && wasUnfocused) {
            mc.gameSettings.limitFramerate = savedFps;
            wasUnfocused = false;
        }
    }

    private void handleFullbright() {
        GameSettings gs = mc.gameSettings;
        if (ModConfig.FULLBRIGHT.on()) {
            if (!fullbrightActive) {
                savedGamma = gs.gammaSetting;
                fullbrightActive = true;
            }
            gs.gammaSetting = 1000.0F;
        } else if (fullbrightActive) {
            gs.gammaSetting = savedGamma;
            fullbrightActive = false;
        }
    }

    private void handleShadows() {
        if (ModConfig.NO_SHADOWS.on()) {
            mc.gameSettings.entityShadows = false;
        }
    }

    private void handleWorld() {
        if (mc.theWorld == null) {
            return;
        }
        if (ModConfig.NO_WEATHER.on()) {
            mc.theWorld.setRainStrength(0.0F);
            mc.theWorld.setThunderStrength(0.0F);
        }
        int t = ModConfig.TIME.value();
        if (t >= 0) {
            mc.theWorld.setWorldTime(t);
        }
    }

    private void handleSprint() {
        if (mc.thePlayer == null) {
            return;
        }
        int code = mc.gameSettings.keyBindSprint.getKeyCode();
        if (ModConfig.AUTO_SPRINT.on() && mc.currentScreen == null) {
            boolean go = mc.gameSettings.keyBindForward.isKeyDown()
                    && !mc.thePlayer.isSneaking()
                    && !mc.thePlayer.isUsingItem();
            if (go) {
                KeyBinding.setKeyBindState(code, true);
                sprintForced = true;
            } else if (sprintForced) {
                KeyBinding.setKeyBindState(code, false);
                sprintForced = false;
            }
        } else if (sprintForced) {
            KeyBinding.setKeyBindState(code, false);
            sprintForced = false;
        }
    }

    private void handleZoomState() {
        boolean want = FpsPvpMod.KEY_ZOOM.isKeyDown() && mc.currentScreen == null && mc.thePlayer != null;
        if (want && !zooming) {
            zooming = true;
            zoomUser = ModConfig.ZOOM_LEVEL.value();
            if (ModConfig.ZOOM_SMOOTH.on()) {
                savedSmooth = mc.gameSettings.smoothCamera;
                mc.gameSettings.smoothCamera = true;
                smoothApplied = true;
            }
        } else if (!want && zooming) {
            zooming = false;
            if (smoothApplied) {
                mc.gameSettings.smoothCamera = savedSmooth;
                smoothApplied = false;
            }
        }
        zoomTarget = zooming ? zoomUser : 1.0F;
    }

    // ------------------------------------------------------------------ zoom

    @SubscribeEvent
    public void onFov(EntityViewRenderEvent.FOVModifier e) {
        zoomCurrent += (zoomTarget - zoomCurrent) * 0.35F;
        if (Math.abs(zoomTarget - zoomCurrent) < 0.001F) {
            zoomCurrent = zoomTarget;
        }
        if (zoomCurrent > 1.001F) {
            e.fov = e.fov / zoomCurrent;
        }
    }

    /** Roda do mouse ajusta o zoom enquanto a tecla esta pressionada. */
    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        if (zooming && e.dwheel != 0) {
            zoomUser += e.dwheel > 0 ? 0.5F : -0.5F;
            if (zoomUser < 1.5F) {
                zoomUser = 1.5F;
            }
            if (zoomUser > 20.0F) {
                zoomUser = 20.0F;
            }
            e.setCanceled(true);
        }
    }

    // ---------------------------------------------------------- render hooks

    /** Esconde mobs/armor stands distantes (nunca jogadores). */
    @SubscribeEvent
    @SuppressWarnings("rawtypes")
    public void onRenderLiving(RenderLivingEvent.Pre e) {
        int dist = ModConfig.CULL_DIST.value();
        if (dist <= 0) {
            return;
        }
        EntityLivingBase en = e.entity;
        if (en instanceof EntityPlayer || mc.getRenderViewEntity() == null) {
            return;
        }
        if (en.getDistanceToEntity(mc.getRenderViewEntity()) > dist) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onBlockOverlay(RenderBlockOverlayEvent e) {
        if (ModConfig.NO_FIRE.on() && e.overlayType == RenderBlockOverlayEvent.OverlayType.FIRE) {
            e.setCanceled(true);
        }
    }

    // ------------------------------------------- botao "FPS PvP" nas telas

    @SubscribeEvent
    public void onGuiInit(GuiScreenEvent.InitGuiEvent.Post e) {
        if (e.gui instanceof GuiIngameMenu || e.gui instanceof GuiVideoSettings || e.gui instanceof GuiMainMenu) {
            e.buttonList.add(new GuiButton(MENU_BUTTON_ID, 4, 4, 80, 20, "FPS PvP"));
        }
    }

    @SubscribeEvent
    public void onGuiAction(GuiScreenEvent.ActionPerformedEvent.Post e) {
        if (e.button != null && e.button.id == MENU_BUTTON_ID) {
            mc.displayGuiScreen(new GuiModMenu(e.gui));
        }
    }

    // --------------------------------------------------------------- presets

    /** 0 = Max FPS, 1 = Equilibrado, 2 = Qualidade. */
    public static void applyPreset(int preset) {
        Minecraft mc = Minecraft.getMinecraft();
        GameSettings gs = mc.gameSettings;
        // renderDist, fancy, ambientOcclusion, particles, shadows, mipmaps, viewBobbing
        int[][] p = {
                {6, 0, 0, 2, 0, 0, 0},
                {10, 0, 1, 1, 0, 2, 1},
                {16, 1, 2, 0, 1, 4, 1}
        };
        int[] v = p[preset];
        int oldMip = gs.mipmapLevels;

        gs.renderDistanceChunks = v[0];
        gs.fancyGraphics = v[1] == 1;
        gs.ambientOcclusion = v[2];
        gs.particleSetting = v[3];
        gs.entityShadows = v[4] == 1;
        gs.mipmapLevels = v[5];
        gs.viewBobbing = v[6] == 1;
        gs.limitFramerate = 260; // 260 = ilimitado
        gs.enableVsync = false;
        Display.setVSyncEnabled(false);

        if (oldMip != gs.mipmapLevels) {
            mc.getTextureMapBlocks().setMipmapLevels(gs.mipmapLevels);
            mc.refreshResources();
        }
        if (mc.theWorld != null) {
            mc.renderGlobal.loadRenderers();
        }
        gs.saveOptions();
    }
}

/**
 * HUD de PvP: FPS, CPS, ping, coordenadas, reach, combo, vida do alvo,
 * armadura, efeitos de pocao e keystrokes.
 */
class Hud {
    private final Minecraft mc = Minecraft.getMinecraft();

    private final LinkedList<Long> leftClicks = new LinkedList<Long>();
    private final LinkedList<Long> rightClicks = new LinkedList<Long>();

    private int combo = 0;
    private long lastHit = 0L;
    private double lastReach = 0.0D;
    private long lastReachTime = 0L;
    private EntityLivingBase target = null;
    private long targetTime = 0L;

    // ------------------------------------------------------------ tracking

    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        if (!e.buttonstate) {
            return;
        }
        long now = System.currentTimeMillis();
        if (e.button == 0) {
            leftClicks.add(now);
        } else if (e.button == 1) {
            rightClicks.add(now);
        }
    }

    private int cps(LinkedList<Long> clicks) {
        long now = System.currentTimeMillis();
        while (!clicks.isEmpty() && now - clicks.getFirst() > 1000L) {
            clicks.removeFirst();
        }
        return clicks.size();
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || mc.thePlayer == null) {
            return;
        }
        // tomou dano => combo zerado
        if (mc.thePlayer.hurtTime > 0 && mc.thePlayer.hurtTime == mc.thePlayer.maxHurtTime) {
            combo = 0;
        }
        if (combo > 0 && System.currentTimeMillis() - lastHit > 3000L) {
            combo = 0;
        }
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        if (e.entityPlayer != mc.thePlayer) {
            return;
        }
        long now = System.currentTimeMillis();
        combo++;
        lastHit = now;
        if (e.target instanceof EntityLivingBase) {
            target = (EntityLivingBase) e.target;
            targetTime = now;
        }
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && mop.hitVec != null) {
            lastReach = mop.hitVec.distanceTo(mc.thePlayer.getPositionEyes(1.0F));
            lastReachTime = now;
        }
    }

    // ------------------------------------------------------------- render

    @SubscribeEvent
    public void onRender(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null
                || mc.gameSettings.hideGUI || mc.gameSettings.showDebugInfo) {
            return;
        }
        float scale = ModConfig.HUD_SCALE.value() / 100.0F;
        ScaledResolution sr = new ScaledResolution(mc);
        int w = (int) (sr.getScaledWidth() / scale);
        int h = (int) (sr.getScaledHeight() / scale);

        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1.0F);
        drawInfo();
        drawPotions(w);
        drawArmor(w, h);
        drawKeys(h);
        drawTarget(w, h);
        GlStateManager.popMatrix();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void text(String s, int x, int y, int color) {
        mc.fontRendererObj.drawString(s, x, y, color, ModConfig.HUD_SHADOW.on());
    }

    private void drawInfo() {
        List<String> lines = new ArrayList<String>();
        if (ModConfig.HUD_FPS.on()) {
            lines.add("FPS: " + Minecraft.getDebugFPS());
        }
        if (ModConfig.HUD_CPS.on()) {
            lines.add("CPS: " + cps(leftClicks) + " | " + cps(rightClicks));
        }
        if (ModConfig.HUD_PING.on()) {
            int ping = ping();
            if (ping >= 0) {
                lines.add("Ping: " + ping + " ms");
            }
        }
        if (ModConfig.HUD_COORDS.on()) {
            lines.add("XYZ: " + (int) Math.floor(mc.thePlayer.posX) + " "
                    + (int) Math.floor(mc.thePlayer.posY) + " "
                    + (int) Math.floor(mc.thePlayer.posZ)
                    + " (" + mc.thePlayer.getHorizontalFacing().getName() + ")");
        }
        if (ModConfig.PVP_REACH.on()) {
            boolean recent = System.currentTimeMillis() - lastReachTime < 3000L;
            lines.add("Reach: " + (recent ? String.format(Locale.US, "%.2f", lastReach) : "-"));
        }
        if (ModConfig.PVP_COMBO.on()) {
            lines.add("Combo: " + combo);
        }

        FontRenderer font = mc.fontRendererObj;
        int y = 4;
        for (String line : lines) {
            if (ModConfig.HUD_BG.on()) {
                Gui.drawRect(2, y - 1, 6 + font.getStringWidth(line), y + 9, 0x60000000);
            }
            text(line, 4, y, 0xFFFFFF);
            y += 11;
        }
    }

    private int ping() {
        NetHandlerPlayClient nh = mc.getNetHandler();
        if (nh == null || mc.isSingleplayer()) {
            return -1;
        }
        NetworkPlayerInfo info = nh.getPlayerInfo(mc.thePlayer.getUniqueID());
        return info == null ? -1 : info.getResponseTime();
    }

    private void drawPotions(int w) {
        if (!ModConfig.PVP_POTIONS.on()) {
            return;
        }
        Collection<PotionEffect> effects = mc.thePlayer.getActivePotionEffects();
        FontRenderer font = mc.fontRendererObj;
        int y = 4;
        for (PotionEffect pe : effects) {
            String s = I18n.format(pe.getEffectName()) + " " + (pe.getAmplifier() + 1)
                    + " \u00a77" + Potion.getDurationString(pe);
            int tw = font.getStringWidth(s);
            if (ModConfig.HUD_BG.on()) {
                Gui.drawRect(w - tw - 6, y - 1, w - 2, y + 9, 0x60000000);
            }
            text(s, w - tw - 4, y, 0xFFFFFF);
            y += 11;
        }
    }

    private void drawArmor(int w, int h) {
        if (!ModConfig.PVP_ARMOR.on()) {
            return;
        }
        int rows = 0;
        for (int i = 3; i >= 0; i--) {
            if (mc.thePlayer.inventory.armorInventory[i] != null) {
                rows++;
            }
        }
        if (rows == 0) {
            return;
        }
        int x = w - 62;
        int y = h - 4 - rows * 18 - 22;
        for (int i = 3; i >= 0; i--) {
            ItemStack st = mc.thePlayer.inventory.armorInventory[i];
            if (st == null) {
                continue;
            }
            GlStateManager.enableRescaleNormal();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            RenderHelper.enableGUIStandardItemLighting();
            mc.getRenderItem().renderItemAndEffectIntoGUI(st, x, y);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.disableBlend();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

            if (st.isItemStackDamageable()) {
                int left = st.getMaxDamage() - st.getItemDamage();
                float ratio = left / (float) st.getMaxDamage();
                int color = ratio > 0.5F ? 0x55FF55 : (ratio > 0.25F ? 0xFFFF55 : 0xFF5555);
                text(String.valueOf(left), x + 20, y + 4, color);
            }
            y += 18;
        }
    }

    private void drawKeys(int h) {
        if (!ModConfig.PVP_KEYS.on()) {
            return;
        }
        net.minecraft.client.settings.GameSettings gs = mc.gameSettings;
        int x = 4;
        int y = h - 70;
        box(x + 22, y, 20, 20, "W", gs.keyBindForward.isKeyDown(), null);
        box(x, y + 22, 20, 20, "A", gs.keyBindLeft.isKeyDown(), null);
        box(x + 22, y + 22, 20, 20, "S", gs.keyBindBack.isKeyDown(), null);
        box(x + 44, y + 22, 20, 20, "D", gs.keyBindRight.isKeyDown(), null);
        box(x, y + 44, 31, 20, "LMB", gs.keyBindAttack.isKeyDown(), String.valueOf(cps(leftClicks)));
        box(x + 33, y + 44, 31, 20, "RMB", gs.keyBindUseItem.isKeyDown(), String.valueOf(cps(rightClicks)));
    }

    private void box(int x, int y, int bw, int bh, String label, boolean down, String sub) {
        FontRenderer font = mc.fontRendererObj;
        Gui.drawRect(x, y, x + bw, y + bh, down ? 0xA0FFFFFF : 0x80000000);
        int color = down ? 0x000000 : 0xFFFFFF;
        if (sub == null) {
            font.drawString(label, x + (bw - font.getStringWidth(label)) / 2, y + (bh - 8) / 2, color, false);
        } else {
            font.drawString(label, x + (bw - font.getStringWidth(label)) / 2, y + 2, color, false);
            font.drawString(sub, x + (bw - font.getStringWidth(sub)) / 2, y + 11, color, false);
        }
    }

    private void drawTarget(int w, int h) {
        if (!ModConfig.PVP_TARGET.on() || target == null || target.isDead
                || System.currentTimeMillis() - targetTime > 4000L) {
            return;
        }
        float hp = Math.max(0.0F, target.getHealth());
        float max = Math.max(1.0F, target.getMaxHealth());
        float ratio = Math.min(1.0F, hp / max);
        String label = target.getName() + "  " + String.format(Locale.US, "%.1f", hp) + " HP";
        FontRenderer font = mc.fontRendererObj;
        int bw = Math.max(100, font.getStringWidth(label) + 8);
        int x = w / 2 - bw / 2;
        int y = h / 2 + 24;
        Gui.drawRect(x, y, x + bw, y + 22, 0x80000000);
        text(label, w / 2 - font.getStringWidth(label) / 2, y + 3, 0xFFFFFF);
        Gui.drawRect(x + 4, y + 14, x + bw - 4, y + 18, 0xFF333333);
        int color = ratio > 0.5F ? 0xFF55FF55 : (ratio > 0.25F ? 0xFFFFFF55 : 0xFFFF5555);
        Gui.drawRect(x + 4, y + 14, x + 4 + (int) ((bw - 8) * ratio), y + 18, color);
    }
}

/**
 * Menu do mod. Abas: FPS, Visual, HUD, PvP. Cada botao cicla a opcao ao clicar/tocar.
 * Feito so com botoes grandes para funcionar bem no toque (PojavLauncher).
 */
class GuiModMenu extends GuiScreen {
    private static final String[] TABS = {"FPS", "Visual", "HUD", "PvP"};
    private static final int ID_TAB = 1000;
    private static final int ID_PRESET = 2000;
    private static final int ID_DONE = 3000;

    private static int currentTab = 0;

    private final GuiScreen parent;
    private final List<Setting> shown = new ArrayList<Setting>();
    private String status = "";

    public GuiModMenu(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        shown.clear();

        int tabW = 70;
        int gap = 4;
        int totalW = TABS.length * (tabW + gap) - gap;
        int tx = width / 2 - totalW / 2;
        for (int i = 0; i < TABS.length; i++) {
            GuiButton tab = new GuiButton(ID_TAB + i, tx + i * (tabW + gap), 28, tabW, 20, TABS[i]);
            tab.enabled = i != currentTab;
            buttonList.add(tab);
        }

        for (Setting s : ModConfig.all()) {
            if (s.category.equals(TABS[currentTab])) {
                shown.add(s);
            }
        }

        int bw = 150;
        int startX = width / 2 - bw - 3;
        int startY = 56;
        for (int i = 0; i < shown.size(); i++) {
            int x = startX + (i % 2) * (bw + 6);
            int y = startY + (i / 2) * 24;
            buttonList.add(new GuiButton(i, x, y, bw, 20, shown.get(i).display()));
        }

        if (currentTab == 0) {
            int y = startY + ((shown.size() + 1) / 2) * 24 + 6;
            String[] names = {"Preset: Max FPS", "Preset: Equilibrado", "Preset: Qualidade"};
            int pw = 100;
            int px = width / 2 - (3 * pw + 8) / 2;
            for (int i = 0; i < 3; i++) {
                buttonList.add(new GuiButton(ID_PRESET + i, px + i * (pw + 4), y, pw, 20, names[i]));
            }
        }

        buttonList.add(new GuiButton(ID_DONE, width / 2 - 100, height - 26, 200, 20, "Conclu\u00eddo"));
    }

    @Override
    protected void actionPerformed(GuiButton b) throws IOException {
        if (b.id >= ID_TAB && b.id < ID_TAB + TABS.length) {
            currentTab = b.id - ID_TAB;
            status = "";
            initGui();
        } else if (b.id == ID_DONE) {
            ModConfig.save();
            mc.displayGuiScreen(parent);
        } else if (b.id >= ID_PRESET && b.id < ID_PRESET + 3) {
            Features.applyPreset(b.id - ID_PRESET);
            status = "Preset aplicado!";
        } else if (b.id >= 0 && b.id < shown.size()) {
            Setting s = shown.get(b.id);
            s.next();
            b.displayString = s.display();
            ModConfig.save();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) { // ESC
            ModConfig.save();
            mc.displayGuiScreen(parent);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, "FPS PvP Boost", width / 2, 10, 0xFFFFFF);
        if (!status.isEmpty()) {
            drawCenteredString(fontRendererObj, status, width / 2, height - 40, 0x55FF55);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void onGuiClosed() {
        ModConfig.save();
    }
}
