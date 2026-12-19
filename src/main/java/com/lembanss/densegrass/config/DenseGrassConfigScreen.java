package com.lembanss.densegrass.config;

import com.lembanss.densegrass.DenseGrassClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class DenseGrassConfigScreen extends Screen {
    private final Screen parent;
    private final DenseGrassConfig liveCfg;
    private final DenseGrassConfig backupCfg;
    private final DenseGrassConfig defCfg = new DenseGrassConfig();
    private int activeTab = 0;
    private int scrollOffset = 0;
    private String searchQuery = "";
    private TextFieldWidget searchBox;

    private static class OptionRow {
        final int tab;
        final String name;
        final Supplier<ClickableWidget> controlFactory;
        final Runnable onReset;

        OptionRow(int tab, String name, Supplier<ClickableWidget> controlFactory, Runnable onReset) {
            this.tab = tab; this.name = name; this.controlFactory = controlFactory; this.onReset = onReset;
        }
    }

    private final List<OptionRow> allRows = new ArrayList<>();

    public DenseGrassConfigScreen(Screen parent) {
        super(Text.literal("Dense Grass v1.3 Pro"));
        this.parent = parent;
        this.liveCfg = DenseGrassConfig.get();
        this.backupCfg = liveCfg.copy();
        registerOptions();
    }

    private void triggerInstantReload() {
        DenseGrassClient.markDirty();
        if (this.client != null) {
            DenseGrassClient.reloadAroundPlayer(this.client);
        }
    }

    private void registerOptions() {
        allRows.clear();

        // 1. Style Grass
        addBool(0, "Enable Mod", () -> liveCfg.enabled, v -> liveCfg.enabled = v, () -> liveCfg.enabled = defCfg.enabled);
        allRows.add(new OptionRow(0, "Grass Shape Style", () -> ButtonWidget.builder(Text.literal(getStyleLabel()), b -> {
            DenseGrassConfig.GrassStyle[] vals = DenseGrassConfig.GrassStyle.values();
            liveCfg.grassStyle = vals[(liveCfg.grassStyle.ordinal() + 1) % vals.length];
            triggerInstantReload(); rebuildUI();
        }).build(), () -> liveCfg.grassStyle = defCfg.grassStyle));
        addBool(0, "Hide Vanilla Grass", () -> liveCfg.replaceVanillaGrass, v -> liveCfg.replaceVanillaGrass = v, () -> liveCfg.replaceVanillaGrass = defCfg.replaceVanillaGrass);

        // 2. Color Grass
        addFloat(1, "Color Shade (Blk-Wht)", -1.00f, 1.00f, "", () -> liveCfg.colorTint, v -> liveCfg.colorTint = v, () -> liveCfg.colorTint = defCfg.colorTint);
        addFloat(1, "Tip Color Reach %", 0.00f, 0.70f, "%", () -> liveCfg.tipColorReach, v -> liveCfg.tipColorReach = v, () -> liveCfg.tipColorReach = defCfg.tipColorReach);
        addFloat(1, "Field Brightness", 0.50f, 1.80f, "x", () -> liveCfg.fieldBrightness, v -> liveCfg.fieldBrightness = v, () -> liveCfg.fieldBrightness = defCfg.fieldBrightness);
        addFloat(1, "Tip Light Boost", 0.70f, 2.00f, "x", () -> liveCfg.tipBrightness, v -> liveCfg.tipBrightness = v, () -> liveCfg.tipBrightness = defCfg.tipBrightness);
        addInt(1, "Hue Shift Angle", 0, 35, " deg", () -> liveCfg.hueShiftDeg, v -> liveCfg.hueShiftDeg = v, () -> liveCfg.hueShiftDeg = defCfg.hueShiftDeg);
        addFloat(1, "Gradient Curve", 0.30f, 3.00f, "", () -> liveCfg.gradientCurve, v -> liveCfg.gradientCurve = v, () -> liveCfg.gradientCurve = defCfg.gradientCurve);
        addBool(1, "Biome Color Sync", () -> liveCfg.biomeColorSync, v -> liveCfg.biomeColorSync = v, () -> liveCfg.biomeColorSync = defCfg.biomeColorSync);
        addBool(1, "Shader Shadow Sync", () -> liveCfg.shaderShadowSync, v -> liveCfg.shaderShadowSync = v, () -> liveCfg.shaderShadowSync = defCfg.shaderShadowSync);
        addBool(1, "Night & Torch Light", () -> liveCfg.enableNightLighting, v -> liveCfg.enableNightLighting = v, () -> liveCfg.enableNightLighting = defCfg.enableNightLighting);

        // 3. Physical Grass
        addBool(2, "Carved Footpath", () -> liveCfg.carvedFootpath, v -> liveCfg.carvedFootpath = v, () -> liveCfg.carvedFootpath = defCfg.carvedFootpath);
        addFloat(2, "Footstep Force", 0.00f, 2.50f, "", () -> liveCfg.trampleForce, v -> liveCfg.trampleForce = v, () -> liveCfg.trampleForce = defCfg.trampleForce);
        addFloat(2, "Footpath Width", 0.25f, 1.10f, "m", () -> liveCfg.pathWidth, v -> liveCfg.pathWidth = v, () -> liveCfg.pathWidth = defCfg.pathWidth);
        addFloat(2, "Recovery Time", 0.50f, 12.0f, "s", () -> liveCfg.pathRecoverySec, v -> liveCfg.pathRecoverySec = v, () -> liveCfg.pathRecoverySec = defCfg.pathRecoverySec);
        addBool(2, "Anti-Clipping", () -> liveCfg.antiClipping, v -> liveCfg.antiClipping = v, () -> liveCfg.antiClipping = defCfg.antiClipping);

        // 4. Grass Movements
        addFloat(3, "Wind Speed", 0.10f, 3.00f, "x", () -> liveCfg.rippleSpeed, v -> liveCfg.rippleSpeed = v, () -> liveCfg.rippleSpeed = defCfg.rippleSpeed);
        addFloat(3, "Wind Strength", 0.00f, 1.80f, "", () -> liveCfg.rippleStrength, v -> liveCfg.rippleStrength = v, () -> liveCfg.rippleStrength = defCfg.rippleStrength);
        addFloat(3, "Tip Micro-Flutter", 0.00f, 1.20f, "", () -> liveCfg.tipFlutter, v -> liveCfg.tipFlutter = v, () -> liveCfg.tipFlutter = defCfg.tipFlutter);
        addFloat(3, "Wind Light Sheen", 0.00f, 1.00f, "", () -> liveCfg.windSheen, v -> liveCfg.windSheen = v, () -> liveCfg.windSheen = defCfg.windSheen);
        addFloat(3, "Grass Rustle Volume", 0.00f, 1.00f, "%", () -> liveCfg.grassRustleVolume, v -> liveCfg.grassRustleVolume = v, () -> liveCfg.grassRustleVolume = defCfg.grassRustleVolume);
        addBool(3, "Wind & Sprint Dust", () -> liveCfg.enableDirtDust, v -> liveCfg.enableDirtDust = v, () -> liveCfg.enableDirtDust = defCfg.enableDirtDust);

        // 5. Grass Customization
        addInt(4, "Grass Density", 8, 220, "", () -> liveCfg.strandsPerBlock, v -> { liveCfg.strandsPerBlock = v; triggerInstantReload(); }, () -> { liveCfg.strandsPerBlock = defCfg.strandsPerBlock; triggerInstantReload(); });
        addFloat(4, "Grass Height", 0.25f, 3.00f, "x", () -> liveCfg.strandHeight, v -> liveCfg.strandHeight = v, () -> liveCfg.strandHeight = defCfg.strandHeight);
        addFloat(4, "Height Variation", 1.00f, 100.0f, "x", () -> liveCfg.heightVariance, v -> liveCfg.heightVariance = v, () -> liveCfg.heightVariance = defCfg.heightVariance);
        addFloat(4, "Grass Thickness", 0.35f, 3.00f, "x", () -> liveCfg.strandWidth, v -> liveCfg.strandWidth = v, () -> liveCfg.strandWidth = defCfg.strandWidth);
        addFloat(4, "Meadow Sparsity", 0.00f, 0.70f, "", () -> liveCfg.meadowSparsity, v -> liveCfg.meadowSparsity = v, () -> liveCfg.meadowSparsity = defCfg.meadowSparsity);
        addInt(4, "View Radius", 16, 96, "m", () -> liveCfg.viewRadiusBlocks, v -> { liveCfg.viewRadiusBlocks = v; triggerInstantReload(); }, () -> { liveCfg.viewRadiusBlocks = defCfg.viewRadiusBlocks; triggerInstantReload(); });
    }
    private void addBool(int tab, String name, Supplier<Boolean> get, Consumer<Boolean> set, Runnable reset) {
        allRows.add(new OptionRow(tab, name, () -> {
            boolean val = get.get();
            return ButtonWidget.builder(Text.literal(val ? "§aYes" : "§cNo"), b -> {
                set.accept(!val); triggerInstantReload(); rebuildUI();
            }).build();
        }, reset));
    }

    private void addInt(int tab, String name, int min, int max, String suf, Supplier<Integer> get, Consumer<Integer> set, Runnable reset) {
        allRows.add(new OptionRow(tab, name, () -> new IntSlider(min, max, suf, get.get(), set), reset));
    }

    private void addFloat(int tab, String name, float min, float max, String suf, Supplier<Float> get, Consumer<Float> set, Runnable reset) {
        allRows.add(new OptionRow(tab, name, () -> new FloatSlider(min, max, suf, get.get(), set), reset));
    }

    private List<OptionRow> getVisibleRows() {
        List<OptionRow> list = new ArrayList<>();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        for (OptionRow r : allRows) {
            if (!q.isEmpty()) {
                if (r.name.toLowerCase(Locale.ROOT).contains(q)) list.add(r);
            } else if (r.tab == activeTab) {
                list.add(r);
            }
        }
        return list;
    }

    private void rebuildUI() {
        this.clearChildren();
        int pad = 14;
        int fullW = this.width - pad * 2;
        String[] tabs = {"1. Style Grass", "2. Color Grass", "3. Physical Grass", "4. Grass Movements", "5. Grass Customization"};
        int tabW = (fullW - 16) / 5;

        for (int t = 0; t != 5; t++) {
            final int idx = t;
            ButtonWidget tb = ButtonWidget.builder(Text.literal(tabs[t]), b -> {
                activeTab = idx; scrollOffset = 0; rebuildUI();
            }).dimensions(pad + t * (tabW + 4), 22, tabW, 18).build();
            tb.active = (activeTab != idx || !searchQuery.isEmpty());
            this.addDrawableChild(tb);
        }

        searchBox = new TextFieldWidget(this.textRenderer, pad + 20, 44, fullW - 40, 16, Text.literal("Search..."));
        searchBox.setPlaceholder(Text.literal("Search..."));
        searchBox.setText(searchQuery);
        searchBox.setChangedListener(s -> { searchQuery = s; scrollOffset = 0; rebuildUI(); });
        this.addDrawableChild(searchBox);

        List<OptionRow> rows = getVisibleRows();
        int listTop = 66;
        int rowH = 22;
        int maxVisible = Math.max(1, (this.height - 96) / rowH);
        if (scrollOffset > Math.max(0, rows.size() - maxVisible)) scrollOffset = Math.max(0, rows.size() - maxVisible);

        int ctrlX = this.width - pad - 156;
        int resetX = this.width - pad - 44;

        for (int i = 0; i != maxVisible && (i + scrollOffset) != rows.size(); i++) {
            OptionRow r = rows.get(i + scrollOffset);
            int y = listTop + i * rowH;
            ClickableWidget ctrl = r.controlFactory.get();
            ctrl.setPosition(ctrlX, y);
            ctrl.setWidth(108);
            ctrl.setHeight(18);
            this.addDrawableChild(ctrl);

            this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset"), b -> {
                r.onReset.run(); triggerInstantReload(); rebuildUI();
            }).dimensions(resetX, y, 44, 18).build());
        }

        int botY = this.height - 24;
        int botW = Math.min(180, (fullW - 12) / 2);
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Cancel"), b -> {
            liveCfg.copyFrom(backupCfg); triggerInstantReload();
            if (this.client != null) this.client.setScreen(this.parent);
        }).dimensions(this.width / 2 - botW - 4, botY, botW, 18).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Save & Quit"), b -> {
            liveCfg.save(); triggerInstantReload();
            if (this.client != null) this.client.setScreen(this.parent);
        }).dimensions(this.width / 2 + 4, botY, botW, 18).build());
    }
    @Override
    protected void init() { rebuildUI(); }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        List<OptionRow> rows = getVisibleRows();
        int maxVisible = Math.max(1, (this.height - 96) / 22);
        if (rows.size() > maxVisible) {
            scrollOffset = Math.max(0, Math.min(rows.size() - maxVisible, scrollOffset - (int) Math.signum(verticalAmount)));
            rebuildUI();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        context.fill(10, 62, this.width - 10, this.height - 28, 0x55000000);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0xFFFFFF);

        List<OptionRow> rows = getVisibleRows();
        int maxVisible = Math.max(1, (this.height - 96) / 22);
        for (int i = 0; i != maxVisible && (i + scrollOffset) != rows.size(); i++) {
            OptionRow r = rows.get(i + scrollOffset);
            int y = 66 + i * 22;
            context.drawTextWithShadow(this.textRenderer, r.name, 22, y + 5, 0xE0E0E0);
        }
    }

    @Override
    public void close() {
        liveCfg.save();
        triggerInstantReload();
        if (this.client != null) this.client.setScreen(this.parent);
    }

    private String getStyleLabel() {
        if (liveCfg.grassStyle == DenseGrassConfig.GrassStyle.BANDED_RIBBON) return "BANDED_RIBBON";
        if (liveCfg.grassStyle == DenseGrassConfig.GrassStyle.WILD_MEADOW) return "WILD_MEADOW";
        return "SILK_TAPERED";
    }

    private static class IntSlider extends SliderWidget {
        private final int min, max;
        private final String suf;
        private final Consumer<Integer> onChange;

        IntSlider(int min, int max, String suf, int cur, Consumer<Integer> onChange) {
            super(0, 0, 108, 18, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (cur - min) / (max - min))));
            this.min = min; this.max = max; this.suf = suf; this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.literal("Value: " + Math.round(min + this.value * (max - min)) + suf));
        }

        @Override
        protected void applyValue() {
            onChange.accept((int) Math.round(min + this.value * (max - min)));
            DenseGrassClient.markDirty();
        }
    }

    private static class FloatSlider extends SliderWidget {
        private final float min, max;
        private final String suf;
        private final Consumer<Float> onChange;

        FloatSlider(float min, float max, String suf, float cur, Consumer<Float> onChange) {
            super(0, 0, 108, 18, Text.empty(), Math.max(0.0, Math.min(1.0, (double) (cur - min) / (max - min))));
            this.min = min; this.max = max; this.suf = suf; this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            float val = (float) (min + this.value * (max - min));
            if ("%".equals(suf)) setMessage(Text.literal("Value: " + Math.round(val * 100.0f) + "%"));
            else setMessage(Text.literal(String.format(Locale.ROOT, "Value: %.2f%s", val, suf)));
        }

        @Override
        protected void applyValue() {
            onChange.accept((float) (min + this.value * (max - min)));
            DenseGrassClient.markDirty();
        }
    }
}
