package ai.roleplay.core.model

/**
 * 模型厂商识别与名称美化。
 * - of(): 分组键（原始前缀，无前缀归「其他」）
 * - vendorName(): 厂商正式名称（DeepSeek/MiniMax/OpenAI…），未知前缀首字母大写
 * - pretty(): 从标识符推导人类可读模型名（minimax-m3.1-flash → MiniMax M3.1 Flash）
 */
object ModelVendor {

    private val VENDOR_NAMES = mapOf(
        "deepseek" to "DeepSeek",
        "minimax" to "MiniMax",
        "openai" to "OpenAI",
        "anthropic" to "Anthropic",
        "meta-llama" to "Meta Llama",
        "meta" to "Meta",
        "google" to "Google",
        "gemini" to "Google Gemini",
        "qwen" to "Qwen",
        "alibaba" to "Alibaba",
        "tongyi" to "Tongyi",
        "moonshotai" to "MoonshotAI",
        "moonshot" to "Moonshot AI",
        "z-ai" to "Z.ai",
        "zhipu" to "Zhipu",
        "thudm" to "Zhipu",
        "nvidia" to "NVIDIA",
        "nvidia-nim" to "NVIDIA NIM",
        "microsoft" to "Microsoft",
        "mistralai" to "Mistral AI",
        "mistral" to "Mistral AI",
        "x-ai" to "xAI",
        "xai" to "xAI",
        "x.ai" to "xAI",
        "grok" to "xAI",
        "baidu" to "Baidu",
        "tencent" to "Tencent",
        "bytedance" to "ByteDance",
        "byteplus" to "BytePlus",
        "openrouter" to "OpenRouter",
        "modelscope" to "ModelScope",
        "amazon" to "Amazon",
        "cohere" to "Cohere",
        "ai21" to "AI21",
        "perplexity" to "Perplexity",
        "internlm" to "InternLM",
        "01-ai" to "01.AI",
        "baichuan" to "Baichuan",
        "stepfun" to "StepFun",
        "hunyuan" to "Hunyuan",
        "doubao" to "Doubao",
        "groq" to "Groq",
        "cerebras" to "Cerebras",
        "fireworks" to "Fireworks AI",
        "together" to "Together AI",
        "deepinfra" to "DeepInfra",
        "hyperbolic" to "Hyperbolic",
        "novita" to "NovitaAI",
        "sambanova" to "SambaNova",
        "liquid" to "Liquid AI",
        "replicate" to "Replicate",
        "huggingface" to "Hugging Face",
        "vllm" to "vLLM",
        "sglang" to "SGLang",
        "ollama" to "Ollama",
        "lmstudio" to "LM Studio",
        "minicpm" to "MiniCPM",
        "yi" to "Yi",
        "other" to "其他",
        "其他" to "其他",
    )

    /** 分组键：`/` 前缀原样；无前缀归「其他」。 */
    fun of(model: String): String =
        if (model.contains('/')) model.substringBefore('/') else "其他"

    /** 厂商正式名称。入参可以是模型 id 或 of() 返回的分组键。 */
    fun vendorName(vendorKey: String): String {
        if (vendorKey == "其他") return "其他"
        val lower = vendorKey.lowercase()
        VENDOR_NAMES[lower]?.let { return it }
        return vendorKey.replaceFirstChar { it.uppercase() }
    }

    /** 厂商显示名（从模型 id 推导）。 */
    fun vendorNameOfModel(model: String): String = vendorName(of(model))

    /** 纯净模型标识符：去掉 `/` 前的厂商前缀（用于详情小字行）。 */
    fun cleanId(model: String): String =
        if (model.contains('/')) model.substringAfter('/') else model

    /** 思考档位候选（探测与编辑页共用）。 */
    val REASONING_LEVELS = listOf("low", "medium", "high", "xhigh", "max")

    private val WORD_OVERRIDES = mapOf(
        "deepseek" to "DeepSeek",
        "minimax" to "MiniMax",
        "chatglm" to "ChatGLM",
        "openai" to "OpenAI",
        "abab" to "abab",
        "gpt" to "GPT",
        "ai" to "AI",
        "glm" to "GLM",
        "llm" to "LLM",
        "vlm" to "VLM",
        "tts" to "TTS",
        "asr" to "ASR",
        "api" to "API",
        "moe" to "MoE",
        "ocr" to "OCR",
        "xl" to "XL",
        "xxl" to "XXL",
        "qwq" to "QwQ",
        "o1" to "o1",
        "o3" to "o3",
        "o4" to "o4",
        "kotoba" to "Kotoba",
        "nemotron" to "Nemotron",
        "codestral" to "Codestral",
    )

    /**
     * 从标识符推导人类可读模型名（纯函数，单测覆盖）：
     * minimax-m3.1-flash → MiniMax M3.1 Flash
     * deepseek-ai/deepseek-r1 → DeepSeek R1
     * openai/gpt-4o-mini → GPT 4o Mini
     */
    fun pretty(model: String): String {
        val name = if (model.contains('/')) model.substringAfter('/') else model
        return name.split('-', '_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { tokenWord(it) }
    }

    private fun tokenWord(token: String): String {
        val lower = token.lowercase()
        WORD_OVERRIDES[lower]?.let { return it }
        // 字母开头+数字尾：r1→R1, v3→V3, m3.1→M3.1, k2→K2
        Regex("^([a-z]+)([0-9].*)$").find(lower)?.let { m ->
            val w = WORD_OVERRIDES[m.groupValues[1]] ?: m.groupValues[1].replaceFirstChar { c -> c.uppercase() }
            return w + m.groupValues[2]
        }
        // 数字开头（4o、3.5、32b）：保持原样
        if (lower.first().isDigit()) return token
        return lower.replaceFirstChar { it.uppercase() }
    }

    /** 行标题：用户自定义名优先，否则从标识符美化。 */
    fun displayTitle(configuredName: String?, model: String): String {
        val name = configuredName?.takeIf { it.isNotBlank() } ?: model
        return if (name == model) pretty(model) else name
    }
}