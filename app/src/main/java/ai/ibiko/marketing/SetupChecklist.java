package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.List;

/** What is left to set up before Ibiko can market the business well, in the order to do it. Pure Java. */
public final class SetupChecklist {
    private SetupChecklist() {
    }

    /** One line of the checklist. */
    public static final class Item {
        public final String key, label;
        public final boolean done;

        Item(String key, String label, boolean done) {
            this.key = key;
            this.label = label;
            this.done = done;
        }
    }

    /** The checklist from what is saved: a business, a product with a photo, a goal, a network and a first live post. */
    public static List<Item> of(boolean business, boolean productWithPhoto, boolean goal, boolean network, boolean testPosted) {
        List<Item> out = new ArrayList<Item>();
        out.add(new Item("business", "Tell Ibiko about your business", business));
        out.add(new Item("product", "Add a product with its photo and price", productWithPhoto));
        out.add(new Item("goal", "Set this month's goal", goal));
        out.add(new Item("network", "Connect your Facebook Page", network));
        out.add(new Item("test", "Send one test post", testPosted));
        return out;
    }

    public static int done(List<Item> items) {
        int n = 0;
        for (Item i : items) {
            n += i.done ? 1 : 0;
        }
        return n;
    }

    /** The first thing not done, or null when all are. */
    public static Item next(List<Item> items) {
        for (Item i : items) {
            if (!i.done) {
                return i;
            }
        }
        return null;
    }
}
