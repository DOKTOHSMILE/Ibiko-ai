package ai.ibiko.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A long list in a reply (posts, results, steps) shown as a grid of short tiles instead of a long scroll: each tile
 * the start of one item, a tap showing all of it. Short lists stay as they are.
 */
public final class ListGrid {
    /** A list this long or longer becomes a grid. */
    public static final int FROM = 5;
    private static final Pattern ITEM = Pattern.compile("^\\s{0,3}(?:[-*•]|\\d{1,3}[.)])\\s+(.*)$");

    private ListGrid() {
    }

    /** One part of a reply: words as they are, or a list's items. */
    public static final class Block {
        public final String text;
        public final List<String> items;

        Block(String text, List<String> items) {
            this.text = text;
            this.items = items;
        }

        public boolean grid() {
            return items != null;
        }
    }

    /** The reply in order: words, and each list of {@link #FROM} or more items as one grid block. */
    public static List<Block> blocks(String text) {
        List<Block> out = new ArrayList<Block>();
        if (text == null) {
            return out;
        }
        String[] lines = text.split("\n", -1);
        StringBuilder words = new StringBuilder();
        int i = 0;
        while (i < lines.length) {
            List<String> items = new ArrayList<String>();
            int j = i;
            while (j < lines.length) {
                Matcher m = ITEM.matcher(lines[j]);
                if (m.matches()) {
                    items.add(m.group(1).trim());
                    j++;
                } else if (!items.isEmpty() && lines[j].startsWith("  ") && !lines[j].trim().isEmpty()) {
                    // an item's next line (its link, its detail), indented under it
                    int last = items.size() - 1;
                    items.set(last, items.get(last) + "\n" + lines[j].trim());
                    j++;
                } else {
                    break;
                }
            }
            if (items.size() >= FROM) {
                flush(out, words);
                out.add(new Block(null, items));
                i = j;
            } else {
                int end = Math.max(j, i + 1);
                for (int k = i; k < end; k++) {
                    words.append(lines[k]).append('\n');
                }
                i = end;
            }
        }
        flush(out, words);
        return out;
    }

    private static void flush(List<Block> out, StringBuilder words) {
        String w = words.toString().trim();
        if (!w.isEmpty()) {
            out.add(new Block(w, null));
        }
        words.setLength(0);
    }

    /** What a tile shows: [a short line above, if the item has one ("Mon 3 Dec · facebook · posted"), the start of the rest]. */
    public static String[] tile(String item) {
        String first = item.split("\n", 2)[0].replaceAll("\\[([^\\]]+)]\\([^)]*\\)", "$1").replaceAll("[*_`]", "");
        String head = "", rest = first;
        int colon = first.indexOf(": ");
        if (colon > 0 && colon <= 60) {
            head = first.substring(0, colon).trim();
            rest = first.substring(colon + 2).trim();
        }
        if (rest.length() > 90) {
            rest = rest.substring(0, 88).trim() + "…";
        }
        return new String[] {head, rest};
    }
}
