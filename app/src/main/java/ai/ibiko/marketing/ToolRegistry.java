package ai.ibiko.marketing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The marketing tools the agent can use, by name, and how they are described to the brain. */
public final class ToolRegistry {
    private final Map<String, Tool> tools = new LinkedHashMap<String, Tool>();

    public ToolRegistry add(Tool t) {
        if (tools.containsKey(t.name())) {
            throw new IllegalArgumentException("two tools named " + t.name());
        }
        tools.put(t.name(), t);
        return this;
    }

    public Tool get(String name) {
        return name == null ? null : tools.get(name.trim().toLowerCase(java.util.Locale.ROOT));
    }

    public List<Tool> all() {
        return new ArrayList<Tool>(tools.values());
    }

    /** One line a tool, for the brain: "post [PUBLISH]: posts the words … (args: network, text)". */
    public String describe() {
        StringBuilder s = new StringBuilder();
        for (Tool t : tools.values()) {
            s.append("- ").append(t.name()).append(" [").append(t.permission()).append("]: ").append(t.schema()).append('\n');
        }
        return s.toString();
    }
}
