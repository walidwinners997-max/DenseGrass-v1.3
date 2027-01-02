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
        super(Text.literal("Dense Grass v1.5"));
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

    private static String formatEnumName(Enum<?> e) {
        String[] parts = e.name().split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(' ');
            String p = parts[i];
            sb.append(p.charAt(0)).append(p.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private void registerOptions() {
        allRows.clear();

        // Tab 0: Grass Customization
        addBool(0, "Enable Dense Grass", () -> liveCfg.enabled, v -> liveCfg.enabled = v, () -> liveCfg.enabled = defCfg.enabled);
        addFloat(0, "Height", 0.30f, 3.00f, "x", () -> liveCfg.strandHeight, v -> liveCfg.strandHeight = v, () -> liveCfg.strandHeight = defCfg.strandHeight);
        addFloat(0, "Width", 0.40f, 2.50f, "x", () -> liveCfg.strandWidth, v -> liveCfg.strandWidth = v, () -> liveCfg.strandWidth = defCfg.strandWidth);
        addFloat(0, "Height Variation", 1.0f, 100.0f, "%", () -> liveCfg.heightVariance, v -> liveCfg.heightVariance = v, () -> liveCfg.heightVariance = defCfg.heightVariance);
        addInt(0, "Density", 8, 220, "x", () -> liveCfg.strandsPerBlock, v -> liveCfg.strandsPerBlock = v, () -> liveCfg.strandsPerBlock = defCfg.strandsPerBlock);
        allRows.add(new OptionRow(0, "Grass Style", () -> ButtonWidget.builder(Text.literal(formatEnumName(liveCfg.grassStyle)), b -> {
            DenseGrassConfig.GrassStyle[] vals = DenseGrassConfig.GrassStyle.values();
            liveCfg.grassStyle = vals[(liveCfg.grassStyle.ordinal() + 1) % vals.length];
            triggerInstantReload(); rebuildUI();
        }).build(), () -> liveCfg.grassStyle = defCfg.grassStyle));
        addInt(0, "Render Distance", 16, 80, "m", () -> liveCfg.viewRadiusBlocks, v -> liveCfg.viewRadiusBlocks = v, () -> liveCfg.viewRadiusBlocks = defCfg.viewRadiusBlocks);
        addBool(0, "Hide Vanilla Grass", () -> liveCfg.replaceVanillaGrass, v -> liveCfg.replaceVanillaGrass = v, () -> liveCfg.replaceVanillaGrass = defCfg.replaceVanillaGrass);

        // Tab 1: Lighting and Color
        addFloat(1, "Grass Uniformity", 0.00f, 1.00f, "%", () -> liveCfg.grassUniformity, v -> liveCfg.grassUniformity = v, () -> liveCfg.grassUniformity = defCfg.grassUniformity);
        addFloat(1, "Grass Color", -1.00f, 1.00f, "", () -> liveCfg.grassColor, v -> liveCfg.grassColor = v, () -> liveCfg.grassColor = defCfg.grassColor);
        addFloat(1, "Grass Root", 0.00f, 1.00f, "%", () -> liveCfg.grassRoot, v -> liveCfg.grassRoot = v, () -> liveCfg.grassRoot = defCfg.grassRoot);
        addFloat(1, "Tip Color", 0.00f, 0.80f, "%", () -> liveCfg.tipColor, v -> liveCfg.tipColor = v, () -> liveCfg.tipColor = defCfg.tipColor);

        // Tab 2: Grass Movement
        allRows.add(new OptionRow(2, "Grass Wind", () -> ButtonWidget.builder(Text.literal(formatEnumName(liveCfg.grassWind)), b -> {
            DenseGrassConfig.WindMode[] vals = DenseGrassConfig.WindMode.values();
            liveCfg.grassWind = vals[(liveCfg.grassWind.ordinal() + 1) % vals.length];
            triggerInstantReload(); rebuildUI();
        }).build(), () -> liveCfg.grassWind = defCfg.grassWind));
        addFloat(2, "Move Speed", 0.05f, 1.50f, "x", () -> liveCfg.moveSpeed, v -> liveCfg.moveSpeed = v, () -> liveCfg.moveSpeed = defCfg.moveSpeed);
        addFloat(2, "Move Strength", 0.00f, 1.50f, "x", () -> liveCfg.moveStrength, v -> liveCfg.moveStrength = v, () -> liveCfg.moveStrength = defCfg.moveStrength);

        // Tab 3: Effects & Audio
        addBool(3, "Grass Particles", () -> liveCfg.grassParticles, v -> liveCfg.grassParticles = v, () -> liveCfg.grassParticles = defCfg.grassParticles);
        allRows.add(new OptionRow(3, "Grass Vibe", () -> ButtonWidget.builder(Text.literal(formatEnumName(liveCfg.grassVibe)), b -> {
            DenseGrassConfig.GrassVibe[] vals = DenseGrassConfig.GrassVibe.values();
            liveCfg.grassVibe = vals[(liveCfg.grassVibe.ordinal() + 1) % vals.length];
            triggerInstantReload(); rebuildUI();
        }).build(), () -> liveCfg.grassVibe = defCfg.grassVibe));
        addFloat(3, "Grass Moving Sound", 0.00f, 1.00f, "%", () -> liveCfg.grassMovingSound, v -> liveCfg.grassMovingSound = v, () -> liveCfg.grassMovingSound = defCfg.grassMovingSound);
        addFloat(3, "Grass Walking Sound", 0.00f, 1.00f, "%", () -> liveCfg.grassWalkingSound, v -> liveCfg.grassWalkingSound = v, () -> liveCfg.grassWalkingSound = defCfg.grassWalkingSound);
        addBool(3, "Footprints", () -> liveCfg.footprints, v -> liveCfg.footprints = v, () -> liveCfg.footprints = defCfg.footprints);
        addFloat(3, "Footprints (Duration)", 1.0f, 25.0f, "s", () -> liveCfg.footprintsDuration, v -> liveCfg.footprintsDuration = v, () -> liveCfg.footprintsDuration = defCfg.footprintsDuration);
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
        String[] tabs = {"Grass Customization", "Lighting & Color", "Grass Movement", "Effects & Audio"};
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
