package dev.peanuts.axiso;

import java.util.ArrayList;
import java.util.List;

/**
 * Benchmark plan: the small list of setting sets one automatic benchmark loop runs, one after the other
 * (Axiso 2.0, Adaptive Performance Engine). A plan has at most {@link #MAX_RUNS} steps:
 * <ol>
 * <li>The game's current settings (always first).</li>
 * <li>The lowest resolution preset the game offers, when that is not the current preset.</li>
 * <li>The lowest frame rate cap the game offers that is not the current cap.</li>
 * </ol>
 * A step names a resolution preset id (empty: the game's current preset) and a frame rate cap in FPS
 * ({@link #CURRENT_CAP}: the game's current cap). A plan never changes the GPU driver: a driver change is the
 * player's own choice on the game's page. Pure Java: Axiso3JvmTest drives it.
 */
public final class BenchmarkPlan {
    /** The most runs one automatic loop makes */
    public static final int MAX_RUNS = 3;
    /** capFps of a step that keeps the game's current frame rate cap */
    public static final int CURRENT_CAP = -1;

    /** One run of the loop: a resolution preset and a frame rate cap */
    public static final class Step {
        /** The resolution preset id; empty keeps the game's current preset */
        public final String presetId;
        /** The preset's player label; empty when presetId is empty */
        public final String presetLabel;
        /** The frame rate cap in FPS; {@link #CURRENT_CAP} keeps the game's current cap */
        public final int capFps;

        Step(String presetId, String presetLabel, int capFps) {
            this.presetId = presetId == null ? "" : presetId;
            this.presetLabel = presetLabel == null ? "" : presetLabel;
            this.capFps = capFps;
        }

        /** Whether the step runs the game's settings as they are now */
        public boolean isCurrent() { return presetId.isEmpty() && capFps == CURRENT_CAP; }

        /** What the run changes, in player words: "Current settings", or "Resolution 720p, 30 fps cap" */
        public String label() {
            List<String> parts = new ArrayList<>();
            if (!presetId.isEmpty()) parts.add("Resolution " + (presetLabel.isEmpty() ? presetId : presetLabel));
            if (capFps != CURRENT_CAP) parts.add(capFps > 0 ? capFps + " fps cap" : "no frame rate cap");
            return parts.isEmpty() ? "Current settings" : String.join(", ", parts);
        }

        /** The step as one token: preset id and cap */
        public String key() { return presetId + "|" + capFps; }
    }

    private BenchmarkPlan() {}

    /**
     * Builds the plan for one game.
     * @param currentPresetId the resolution preset the game uses now (empty: none, or a profile without presets)
     * @param presets the game's resolution presets as {id, label} pairs; null or empty leaves resolution out
     * @param currentCapFps the frame rate cap the game uses now, in FPS (0: no cap)
     * @param capsFps the frame rate caps the game offers, in FPS; null or empty leaves the cap out
     */
    public static List<Step> build(String currentPresetId, List<String[]> presets, int currentCapFps, List<Integer> capsFps) {
        String current = currentPresetId == null ? "" : currentPresetId;
        int now = Math.max(0, currentCapFps);
        List<Step> out = new ArrayList<>();
        out.add(new Step("", "", CURRENT_CAP));
        String[] low = lowest(presets);
        if (low != null && !low[0].equals(current)) {
            String label = low.length > 1 && low[1] != null && !low[1].isEmpty() ? low[1] : low[0];
            out.add(new Step(low[0], label, CURRENT_CAP));
        }
        if (capsFps != null) {
            int pick = -1;
            for (Integer c : capsFps) {
                if (c == null || c <= 0 || c == now) continue;
                if (pick < 0 || c < pick) pick = c;
            }
            if (pick > 0) out.add(new Step("", "", pick));
        }
        return out.size() > MAX_RUNS ? new ArrayList<>(out.subList(0, MAX_RUNS)) : out;
    }

    /** The plan as lines for the player, one a line */
    public static String text(List<Step> steps) {
        StringBuilder b = new StringBuilder();
        if (steps != null) {
            int n = 0;
            for (Step s : steps) {
                if (s == null) continue;
                b.append(++n).append(". ").append(s.label()).append('\n');
            }
        }
        return b.toString().trim();
    }

    /** The lowest preset: the one whose label starts with the smallest number ("720p"), else the last listed */
    static String[] lowest(List<String[]> presets) {
        if (presets == null) return null;
        String[] last = null;
        String[] low = null;
        int lowN = Integer.MAX_VALUE;
        for (String[] p : presets) {
            if (p == null || p.length < 1 || p[0] == null || p[0].isEmpty()) continue;
            last = p;
            int n = height(p.length > 1 ? p[1] : p[0]);
            if (n > 0 && n < lowN) {
                lowN = n;
                low = p;
            }
        }
        return low != null ? low : last;
    }

    /** The height in a preset label such as "720p" or "Handheld 720p": 0 when the label has none */
    static int height(String label) {
        if (label == null) return 0;
        int i = 0;
        while (i < label.length() && !Character.isDigit(label.charAt(i))) i++;
        int j = i;
        while (j < label.length() && Character.isDigit(label.charAt(j))) j++;
        if (j == i || j >= label.length() || (label.charAt(j) != 'p' && label.charAt(j) != 'P')) return 0;
        try {
            return Integer.parseInt(label.substring(i, j));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
