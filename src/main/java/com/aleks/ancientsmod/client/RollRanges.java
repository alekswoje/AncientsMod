package com.aleks.ancientsmod.client;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.Window;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hides the grey roll ranges on rolled items ("+4.7 to maximum Life (4-6)") unless Alt is held,
 * the way Path of Exile shows them on Alt. With Alt held each range also gets the roll's place
 * in it, "(4-6) [85%]".
 *
 * <p>The server always writes the ranges into the lore, so players without the mod keep seeing
 * them. A grey run that is nothing but ranges ({@code (4-6)}, {@code (10-20, 2-4)}) is dropped, and
 * so is a range inside grey text that follows its rolled number. A range that stands in for the
 * number, as on an unrolled trim in /trims ({@code deal (10-20)% less Damage}), stays, and so do
 * other grey brackets such as {@code (0 / 14,200)}. Registered after the wiki
 * tooltip, which snapshots the tooltip while Alt is held, so the pinned copy keeps its ranges.
 */
public final class RollRanges {

    private static final String NUM = "\\d+(?:\\.\\d+)?%?";
    private static final String RANGE = NUM + "\\s*-\\s*" + NUM;
    private static final Pattern RANGES = Pattern.compile("\\s*\\(" + RANGE + "(?:,\\s*" + RANGE + ")*\\)");

    private static final Pattern ONE_RANGE = Pattern.compile("(\\d+(?:\\.\\d+)?)%?\\s*-\\s*(\\d+(?:\\.\\d+)?)%?");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Pattern TAGS = Pattern.compile("\\[[^\\]]*\\]");

    private static final TextColor GRAY = TextColor.fromFormatting(Formatting.GRAY);
    private static final TextColor DARK_GRAY = TextColor.fromFormatting(Formatting.DARK_GRAY);

    public static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (!ServerAllowlist.isAllowed()) return;
            boolean alt = isAltDown();
            for (int i = 1; i < lines.size(); i++) {
                Text changed = alt ? withPercents(lines.get(i)) : strip(lines.get(i));
                if (changed != null) lines.set(i, changed);
            }
        });
    }

    /** The line without its range runs, or with each range's roll % when Alt is held. */
    public static Text unlessAlt(Text line) {
        Text changed = isAltDown() ? withPercents(line) : strip(line);
        return changed != null ? changed : line;
    }

    /**
     * The line with a coloured "[85%]" after each range run: where the rolled number sits in
     * its range, 0% at the bottom, 100% at the top. Null when the line has no range, or no
     * number in front of a range falls inside it.
     *
     * <p>The rolled number is the first one before the range that lies inside it, skipping
     * bracket tags such as "[T3]", so "5% more Damage to enemies below 30% Life (4-6)" reads
     * the 5 and not the 30. A run with several ranges ("(10-20, 2-4)") takes one number per
     * range, in order.
     */
    static Text withPercents(Text line) {
        boolean[] changed = {false};
        StringBuilder before = new StringBuilder();
        MutableText out = Text.empty();
        line.visit((style, str) -> {
            if (str.isEmpty()) return Optional.empty();
            out.append(Text.literal(str).setStyle(style));
            if (isGrey(style)) {
                Matcher runs = RANGES.matcher(str);
                while (runs.find()) {
                    String prefix = before + str.substring(0, runs.start());
                    Text tag = percentTag(prefix, runs.group());
                    if (tag != null) {
                        out.append(tag);
                        changed[0] = true;
                    }
                }
            }
            before.append(str);
            return Optional.empty();
        }, Style.EMPTY);
        return changed[0] ? out : null;
    }

    private static Text percentTag(String prefix, String rangeRun) {
        List<Double> numbers = new ArrayList<>();
        Matcher n = NUMBER.matcher(TAGS.matcher(prefix).replaceAll(" "));
        while (n.find()) numbers.add(Double.parseDouble(n.group()));
        MutableText tag = Text.empty();
        int next = 0;
        boolean any = false;
        Matcher r = ONE_RANGE.matcher(rangeRun);
        while (r.find()) {
            double lo = Double.parseDouble(r.group(1));
            double hi = Double.parseDouble(r.group(2));
            if (hi <= lo) continue;
            double slack = (hi - lo) * 0.05 + 0.01;
            Integer pct = null;
            while (next < numbers.size()) {
                double v = numbers.get(next++);
                if (v >= lo - slack && v <= hi + slack) {
                    pct = (int) Math.round(Math.max(0, Math.min(1, (v - lo) / (hi - lo))) * 100);
                    break;
                }
            }
            if (pct == null) continue;
            tag.append(Text.literal(any ? "/" : " [").formatted(Formatting.DARK_GRAY));
            tag.append(Text.literal(pct + "%").formatted(percentColor(pct)));
            any = true;
        }
        if (!any) return null;
        return tag.append(Text.literal("]").formatted(Formatting.DARK_GRAY));
    }

    private static Formatting percentColor(int pct) {
        if (pct >= 90) return Formatting.GOLD;
        if (pct >= 67) return Formatting.GREEN;
        if (pct >= 34) return Formatting.YELLOW;
        return Formatting.RED;
    }

    /** The line without its range runs, or null when it has none. */
    static Text strip(Text line) {
        boolean[] changed = {false};
        StringBuilder before = new StringBuilder();
        MutableText out = Text.empty();
        line.visit((style, str) -> {
            if (str.isEmpty()) return Optional.empty();
            String kept = str;
            if (isGrey(style)) {
                kept = stripRun(before.toString(), str);
                if (!kept.equals(str)) changed[0] = true;
            }
            before.append(str);
            if (!kept.isEmpty()) out.append(Text.literal(kept).setStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return changed[0] ? out : null;
    }

    /** One grey run without the ranges that only annotate a roll. {@code before} is the line up to it. */
    static String stripRun(String before, String run) {
        Matcher m = RANGES.matcher(run);
        if (m.replaceAll("").isBlank()) return m.replaceAll("");
        m.reset();
        StringBuilder kept = new StringBuilder();
        int from = 0;
        while (m.find()) {
            boolean annotates = !run.startsWith("%", m.end())
                    && percentTag(before + run.substring(0, m.start()), m.group()) != null;
            if (!annotates) continue;
            kept.append(run, from, m.start());
            from = m.end();
        }
        return kept.append(run, from, run.length()).toString();
    }

    private static boolean isGrey(Style style) {
        TextColor c = style.getColor();
        return GRAY.equals(c) || DARK_GRAY.equals(c);
    }

    private static boolean isAltDown() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) return false;
        Window window = client.getWindow();
        if (window == null) return false;
        return InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_ALT)
                || InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_ALT);
    }

    private RollRanges() {}
}
