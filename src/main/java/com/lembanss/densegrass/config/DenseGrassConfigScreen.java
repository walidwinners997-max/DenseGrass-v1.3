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
        super(Text.literal("Dense Grass v1.4 Pro"));
        this.parent = parent;
        this.liveCfg = DenseGrassConfig.get();
        this.backupCfg = liveCfg.copy();
        registerOptions();
    }

    private void triggerInstantReload() {
        if (this.client != null && this.client.world != null && this.client.player != null) {
            DenseGrassClient.reloadAroundPlayer(this.client);
        } else {
            DenseGrassClient.markDirty();
        }
    }

    private void registerOptions() {
        allRows.clear();

        // Tab 0: Shape & Density
        addBool(0, "Enable Dense Grass", () -> liveCfg.enabled, v -> liveCfg.enabled = v, () -> liveCfg.enabled = defCfg.enabled);
        allRows.add(new OptionRow(0, "Grass Blade Style", () -> ButtonWidget.builder(Text.literal(liveCfg.grassStyle.name()), b -> {
            DenseGrassConfig.GrassStyle[] vals = DenseGrassConfig.GrassStyle.values();
            liveCfg.grassStyle = vals[(liveCfg.grassStyle.ordinal() + 1) % vals.length];
            triggerInstantReload(); rebuildUI();
        }).build(), () -> liveCfg.grassStyle = defCfg.grassStyle));
        addInt(0, "Grass Density", 8, 220, "x", () -> liveCfg.strandsPerBlock, v -> liveCfg.strandsPerBlock = v, () -> liveCfg.strandsPerBlock = defCfg.strandsPerBlock);
        addFloat(0, "Grass Height", 0.30f, 3.00f, "x", () -> liveCfg.strandHeight, v -> liveCfg.strandHeight = v, () -> liveCfg.strandHeight = defCfg.strandHeight);
        addFloat(0, "Grass Width", 0.40f, 2.50f, "x", () -> liveCfg.strandWidth, v -> liveCfg.strandWidth = v, () -> liveCfg.strandWidth = defCfg.strandWidth);
        addFloat(0, "Height Variance", 1.0f, 100.0f, "%", () -> liveCfg.heightVariance, v -> liveCfg.heightVariance = v, () -> liveCfg.heightVariance = defCfg.heightVariance);
        addFloat(0, "Meadow Sparsity", 0.00f, 0.85f, "%", () -> liveCfg.meadowSparsity, v -> liveCfg.meadowSparsity = v, () -> liveCfg.meadowSparsity = defCfg.meadowSparsity);
        addInt(0, "Render Distance", 16, 80, "m", () -> liveCfg.viewRadiusBlocks, v -> liveCfg.viewRadiusBlocks = v, () -> liveCfg.viewRadiusBlocks = defCfg.viewRadiusBlocks);
        addBool(0, "Hide Vanilla Grass", () -> liveCfg.replaceVanillaGrass, v -> liveCfg.replaceVanillaGrass = v, () -> liveCfg.replaceVanillaGrass = defCfg.replaceVanillaGrass);

        // Tab 1: Color & Lighting
        addFloat(1, "Root Shadow", 0.00f, 0.90f, "%", () -> liveCfg.rootShadow, v -> liveCfg.rootShadow = v, () -> liveCfg.rootShadow = defCfg.rootShadow);
        addFloat(1, "Tip Color Reach", 0.00f, 0.70f, "%", () -> liveCfg.tipColorReach, v -> liveCfg.tipColorReach = v, () -> liveCfg.tipColorReach = defCfg.tipColorReach);
        addFloat(1, "Color Tint", -1.00f, 1.00f, "", () -> liveCfg.colorTint, v -> liveCfg.colorTint = v, () -> liveCfg.colorTint = defCfg.colorTint);
        addFloat(1, "Base Brightness", 0.40f, 1.40f, "%", () -> liveCfg.fieldBrightness, v -> liveCfg.fieldBrightness = v, () -> liveCfg.fieldBrightness = defCfg.fieldBrightness);
        addFloat(1, "Tip Brightness", 0.50f, 1.60f, "%", () -> liveCfg.tipBrightness, v -> liveCfg.tipBrightness = v, () -> liveCfg.tipBrightness = defCfg.tipBrightness);
        addInt(1, "Warm Color Shift", 0, 45, "deg", () -> liveCfg.hueShiftDeg, v -> liveCfg.hueShiftDeg = v, () -> liveCfg.hueShiftDeg = defCfg.hueShiftDeg);
        addFloat(1, "Gradient Curve", 0.30f, 3.00f, "", () -> liveCfg.gradientCurve, v -> liveCfg.gradientCurve = v, () -> liveCfg.gradientCurve = defCfg.gradientCurve);
        addBool(1, "Biome Color Sync", () -> liveCfg.biomeColorSync, v -> liveCfg.biomeColorSync = v, () -> liveCfg.biomeColorSync = defCfg.biomeColorSync);
        addBool(1, "Shader Shadow Sync", () -> liveCfg.shaderShadowSync, v -> liveCfg.shaderShadowSync = v, () -> liveCfg.shaderShadowSync = defCfg.shaderShadowSync);
        addBool(1, "Night & Torch Sync", () -> liveCfg.enableNightLighting, v -> liveCfg.enableNightLighting = v, () -> liveCfg.enableNightLighting = defCfg.enableNightLighting);

        // Tab 2: Wind Motion
        addFloat(2, "Wind Strength", 0.00f, 1.50f, "", () -> liveCfg.rippleStrength, v -> liveCfg.rippleStrength = v, () -> liveCfg.rippleStrength = defCfg.rippleStrength);
        addFloat(2, "Wind Speed", 0.05f, 1.50f, "x", () -> liveCfg.rippleSpeed, v -> liveCfg.rippleSpeed = v, () -> liveCfg.rippleSpeed = defCfg.rippleSpeed);
        addFloat(2, "Tip Flutter", 0.00f, 1.50f, "", () -> liveCfg.tipFlutter, v -> liveCfg.tipFlutter = v, () -> liveCfg.tipFlutter = defCfg.tipFlutter);
        addFloat(2, "Wind Sunlight Sheen", 0.00f, 1.50f, "", () -> liveCfg.windSheen, v -> liveCfg.windSheen = v, () -> liveCfg.windSheen = defCfg.windSheen);

        // Tab 3: Physics & Immersion
        addBool(3, "Carved Footpath", () -> liveCfg.carvedFootpath, v -> liveCfg.carvedFootpath = v, () -> liveCfg.carvedFootpath = defCfg.carvedFootpath);
        addFloat(3, "Step Push Force", 0.20f, 2.00f, "x", () -> liveCfg.trampleForce, v -> liveCfg.trampleForce = v, () -> liveCfg.trampleForce = defCfg.trampleForce);
        addFloat(3, "Path Recovery Time", 1.0f, 25.0f, "s", () -> liveCfg.pathRecoverySec, v -> liveCfg.pathRecoverySec = v, () -> liveCfg.pathRecoverySec = defCfg.pathRecoverySec);
        addFloat(3, "Footpath Width", 0.20f, 1.20f, "m", () -> liveCfg.pathWidth, v -> liveCfg.pathWidth = v, () -> liveCfg.pathWidth = defCfg.pathWidth);
        addBool(3, "Anti-Block Clipping", () -> liveCfg.antiClipping, v -> liveCfg.antiClipping = v, () -> liveCfg.antiClipping = defCfg.antiClipping);
        addBool(3, "Dirt Dust Particles", () -> liveCfg.enableDirtDust, v -> liveCfg.enableDirtDust = v, () -> liveCfg.enableDirtDust = defCfg.enableDirtDust);
        addFloat(3, "Grass Rustle Sound", 0.00f, 1.00f, "%", () -> liveCfg.grassRustleVolume, v -> liveCfg.grassRustleVolume = v, () -> liveCfg.grassRustleVolume = defCfg.grassRustleVolume);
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
        int pad = 16;
        int fullW = this.width - pad * 2;
        String[] tabs = {"1. Shape & Density", "2. Color & Light", "3. Wind Motion", "4. Physics & Audio"};
        int tabW = (fullW - 12) / 4;

        for (int t = 0; t != 4; t++) {
            final int idx = t;
            ButtonWidget tb = ButtonWidget.builder(Text.literal(tabs[t]), b -> {
                activeTab = idx; scrollOffset = 0; rebuildUI();
            }).dimensions(pad + t * (tabW + 4), 22, tabW, 18).build();
            tb.active = (activeTab != idx || !searchQuery.isEmpty());
            this.addDrawableChild(tb);
        }

        searchBox = new TextFieldWidget(this.textRenderer, pad, 44, fullW - 96, 16, Text.literal("Search..."));
        searchBox.setPlaceholder(Text.literal("Search options..."));
        searchBox.setText(searchQuery);
        searchBox.setChangedListener(s -> { searchQuery = s; scrollOffset = 0; rebuildUI(); });
        this.addDrawableChild(searchBox);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reload Grass"), b -> {
            triggerInstantReload();
        }).dimensions(this.width - pad - 92, 44, 92, 16).build());

        List<OptionRow> rows = getVisibleRows();
        int listTop = 66;
        int rowH = 21;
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
        int maxVisible = Math.max(1, (this.height - 96) / 21);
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
        context.fill(12, 63, this.width - 12, this.height - 28, 0x55000000);
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 8, 0xFFFFFF);

        List<OptionRow> rows = getVisibleRows();
        int maxVisible = Math.max(1, (this.height - 96) / 21);
        for (int i = 0; i != maxVisible && (i + scrollOffset) != rows.size(); i++) {
            OptionRow r = rows.get(i + scrollOffset);
            int y = 66 + i * 21;
            context.drawTextWithShadow(this.textRenderer, r.name, 24, y + 5, 0xE0E0E0);
        }
    }

    @Override
    public void close() {
        liveCfg.save();
        triggerInstantReload();
        if (this.client != null) this.client.setScreen(this.parent);
    }

    private class IntSlider extends SliderWidget {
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

    private class FloatSlider extends SliderWidget {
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
            if ("%".equals(suf)) {
                float pct = max <= 2.0f ? val * 100.0f : val;
                setMessage(Text.literal("Value: " + Math.round(pct) + "%"));
            } else {
                setMessage(Text.literal(String.format(Locale.ROOT, "Value: %.2f%s", val, suf)));
            }
        }

        @Override
        protected void applyValue() {
            onChange.accept((float) (min + this.value * (max - min)));
            DenseGrassClient.markDirty();
        }
    }
}
