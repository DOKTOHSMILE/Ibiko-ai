package ai.ibiko.social.campaign;

import java.util.List;

/**
 * A WhatsApp reply drafted for the owner to send from their own WhatsApp: the customer's message goes in, the answer
 * comes back from the business's facts and the real product list (never a made-up price, stock or promise). Ibiko
 * does not send it: the owner copies it or shares it into the chat. Pure Java.
 */
public final class ReplyDraft {
    private ReplyDraft() {
    }

    /** The request: the business, its products, how it talks, then the customer's message. */
    static String prompt(Brand b, List<Product> products, String product, String message) {
        StringBuilder s = new StringBuilder("The business: ").append(b == null ? "a small business" : b.business()).append('\n');
        if (b != null && !b.facts.isEmpty()) {
            s.append("Facts it may state: ").append(b.facts).append('\n');
        }
        if (b != null && !b.avoid.isEmpty()) {
            s.append("Never say: ").append(b.avoid).append('\n');
        }
        s.append("Products:\n");
        int n = 0;
        for (Product p : products) {
            if (product.isEmpty() || p.id.equals(product)) {
                s.append("- ").append(p.line()).append('\n');
                if (!p.faqs.trim().isEmpty()) {
                    s.append("  The owner's answers: ").append(p.faqs.trim().replaceAll("\\s*\\n\\s*", " | ")).append('\n');
                }
                if (++n >= 25) {
                    break;
                }
            }
        }
        if (n == 0) {
            s.append("- (none listed: do not state any price)\n");
        }
        if (b != null && b.whatsapp != null && !b.whatsapp.isEmpty()) {
            s.append("The business's WhatsApp: ").append(b.whatsapp).append('\n');
        }
        s.append("\nThe customer wrote:\n").append(message == null ? "" : message.trim())
                .append("\n\nWrite the business's reply.");
        return s.toString();
    }

    /** The system words: the sales assistant's rules, in the business's language when it has one. */
    static String system(Brand b) {
        String lang = CampaignPlanner.language(b == null ? "" : b.voice);
        return SalesBot.SYSTEM + (lang.isEmpty() ? "" : lang.replace("every post", "the reply").replace("Write in", "Reply in"));
    }

    /** The draft, or null when the brain gave nothing usable. Off the main thread. */
    public static SalesBot.Draft draft(CampaignPlanner.Brain brain, Brand b, List<Product> products, String product, String message) {
        if (brain == null || message == null || message.trim().isEmpty()) {
            return null;
        }
        return SalesBot.read(brain.ask(system(b), prompt(b, products, product == null ? "" : product, message), 400));
    }
}
