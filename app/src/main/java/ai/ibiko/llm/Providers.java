package ai.ibiko.llm;

/**
 * The brains the user can choose, as on the AI providers sheet: the one on this phone, and the APIs. Each API has
 * its address, a strong model for real work and a fast one for simple questions; every field can be changed, and "Custom gateway" takes any
 * OpenAI-compatible address (OpenRouter, LiteLLM, a self-hosted server). Pure Java.
 */
public enum Providers {
    ON_PHONE("On this device", null, "", "", "", 0,
            "Ibiko's own model, " + ModelSpec.WEIGHTS + ". Works offline after a one-time download."),
    ANTHROPIC("Anthropic (Claude)", RemoteBrain.Protocol.ANTHROPIC, "https://api.anthropic.com/v1", "claude-opus-5-5", "claude-haiku-5-5", 1_000_000,
            "Claude models. Key from console.anthropic.com."),
    OPENAI("OpenAI", RemoteBrain.Protocol.OPENAI, "https://api.openai.com/v1", "gpt-5", "gpt-5-mini", 400_000,
            "GPT models. Key from platform.openai.com."),
    GEMINI("Google Gemini", RemoteBrain.Protocol.OPENAI, "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash",
            "gemini-2.5-flash-lite", 1_000_000, "Gemini through Google's OpenAI-compatible endpoint. Free tier with daily limits."
            + " Key from aistudio.google.com.", true),
    DEEPSEEK("DeepSeek", RemoteBrain.Protocol.OPENAI, "https://api.deepseek.com/v1", "deepseek-reasoner", "deepseek-chat", 128_000,
            "DeepSeek models (text only: images are described to it in words). Key from platform.deepseek.com."),
    OPENROUTER("OpenRouter", RemoteBrain.Protocol.OPENAI, "https://openrouter.ai/api/v1", "openai/gpt-5", "openai/gpt-5-mini", 400_000,
            "Hundreds of models behind one key; the ones ending in :free cost nothing, with daily limits. Key from openrouter.ai.", true),
    GROQ("Groq", RemoteBrain.Protocol.OPENAI, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "llama-3.1-8b-instant", 131_072,
            "Very fast open models (Llama, Qwen, GPT-OSS). Free tier with per-minute and daily limits. Key from console.groq.com.", true),
    CEREBRAS("Cerebras", RemoteBrain.Protocol.OPENAI, "https://api.cerebras.ai/v1", "gpt-oss-120b", "llama3.1-8b", 65_536,
            "Among the fastest replies there are. Free tier with daily token limits. Key from cloud.cerebras.ai.", true),
    NVIDIA("NVIDIA", RemoteBrain.Protocol.OPENAI, "https://integrate.api.nvidia.com/v1", "nvidia/llama-3.3-nemotron-super-49b-v1",
            "meta/llama-3.1-8b-instruct", 131_072, "Nemotron and other open models on NVIDIA's servers. Free credits for"
            + " developers. Key from build.nvidia.com.", true),
    MISTRAL("Mistral", RemoteBrain.Protocol.OPENAI, "https://api.mistral.ai/v1", "mistral-medium-latest", "mistral-small-latest", 128_000,
            "Mistral's models; the free Experiment plan has rate limits. Key from console.mistral.ai.", true),
    GITHUB("GitHub Models", RemoteBrain.Protocol.OPENAI, "https://models.github.ai/inference", "openai/gpt-4.1", "openai/gpt-4.1-mini",
            128_000, "GPT, Llama, DeepSeek and more, free with daily limits for any GitHub account. Key: a GitHub token with"
            + " the models permission (github.com/settings/tokens).", true),
    CUSTOM("Custom gateway", RemoteBrain.Protocol.OPENAI, "", "", "", 128_000,
            "Any gateway in OpenAI's or Anthropic's format: OpenRouter, LiteLLM, a Claude relay, or a self-hosted endpoint."),
    IBIKO_SERVER("Ibiko server", RemoteBrain.Protocol.OPENAI, "", "qwen3-14b", "", 16_384,
            "Ibiko's own online model: a big model (Qwen3 14B, 32B…) on your Ibiko server. No key: the app signs in to"
                    + " the server it already uses.");

    public final String title, address, model, about;
    /** The faster, cheaper model for simple questions ("" = use {@link #model} for everything). */
    public final String fast;
    public final RemoteBrain.Protocol protocol;
    /** The model's context window in tokens, for the Usage screen (changeable for a custom model). */
    public final int window;
    /** Whether it has a free tier (listed under "Free tiers"): its limits run out, and the next provider takes over. */
    public final boolean free;

    Providers(String title, RemoteBrain.Protocol protocol, String address, String model, String fast, int window, String about) {
        this(title, protocol, address, model, fast, window, about, false);
    }

    Providers(String title, RemoteBrain.Protocol protocol, String address, String model, String fast, int window, String about,
            boolean free) {
        this.free = free;
        this.title = title;
        this.fast = fast;
        this.protocol = protocol;
        this.address = address;
        this.model = model;
        this.window = window;
        this.about = about;
    }

    public boolean api() {
        return protocol != null;
    }

    /** Other models worth offering for this provider in the model picker (the user can type any). */
    public String[] suggestions() {
        switch (this) {
            case ANTHROPIC:
                return new String[]{"claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5", "claude-fable-5-1"};
            case OPENAI:
                return new String[]{"gpt-5-mini", "gpt-5", "gpt-4.1-mini", "gpt-4o-mini"};
            case GEMINI:
                return new String[]{"gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite"};
            case GROQ:
                return new String[]{"llama-3.3-70b-versatile", "openai/gpt-oss-120b", "qwen/qwen3-32b", "llama-3.1-8b-instant"};
            case CEREBRAS:
                return new String[]{"gpt-oss-120b", "qwen-3-32b", "llama-3.3-70b", "llama3.1-8b"};
            case NVIDIA:
                return new String[]{"nvidia/llama-3.3-nemotron-super-49b-v1", "deepseek-ai/deepseek-r1", "qwen/qwen3-235b-a22b",
                        "meta/llama-3.1-8b-instruct"};
            case MISTRAL:
                return new String[]{"mistral-medium-latest", "mistral-small-latest", "codestral-latest", "mistral-large-latest"};
            case GITHUB:
                return new String[]{"openai/gpt-4.1", "openai/gpt-4.1-mini", "deepseek/DeepSeek-V3-0324", "meta/Llama-4-Scout-17B-16E-Instruct"};
            case DEEPSEEK:
                return new String[]{"deepseek-reasoner", "deepseek-chat"};
            case OPENROUTER:
                return new String[]{"deepseek/deepseek-chat-v3-0324:free", "meta-llama/llama-3.3-70b-instruct:free", "openai/gpt-5-mini", "anthropic/claude-sonnet-5-5", "google/gemini-2.5-flash",
                        "meta-llama/llama-3.3-70b-instruct", "deepseek/deepseek-chat"};
            default:
                return new String[0];
        }
    }

    public static Providers named(String name) {
        for (Providers p : values()) {
            if (p.name().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return ON_PHONE;
    }
}
