//! The AI providers Fud AI knows. Models and their quirks come from the catalog the phone apps
//! share (`assets/ai_provider_catalog.json`); the rest is here.
use std::{collections::HashMap, sync::LazyLock};

use serde::Deserialize;
use serde_json::{Value, json};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Key,
    Local,
    Custom,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Format {
    Gemini,
    OpenAi,
    Anthropic,
    /// Only turns speech into text.
    Speech,
}

/// One entry of the shared catalog.
#[derive(Clone, Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Shared {
    id: String,
    #[serde(rename = "baseURL")]
    base_url: String,
    photo_models: Vec<String>,
    text_models: Vec<String>,
    thinking_models: Vec<String>,
    reasoning_effort: HashMap<String, String>,
    tools_without_reasoning: Vec<String>,
    responses_for_tools_prefixes: Vec<String>,
    completion_token_prefixes: Vec<String>,
    optional_reasoning_models: Vec<String>,
    text_only_models: Vec<String>,
    replacements: HashMap<String, String>,
    max_photos: Option<usize>,
    max_photos_by_model: HashMap<String, usize>,
    max_request_bytes: Option<usize>,
}

#[derive(Debug)]
pub struct Provider {
    pub id: &'static str,
    pub name: &'static str,
    pub kind: Kind,
    pub format: Format,
    pub base_url: String,
    pub key_url: &'static str,
    pub env: &'static [&'static str],
    pub free: bool,
    pub note: &'static str,
    /// What an address looks like, when the person has to write it.
    pub address_hint: &'static str,
    pub default_model: String,
    pub shared: Shared,
}

/// What the phone's names are here.
const PHONE: [Row; 18] = [
    row(
        "gemini",
        "Google Gemini",
        "Google Gemini",
        "https://aistudio.google.com/apikey",
        &["GEMINI_API_KEY", "GOOGLE_API_KEY"],
        "Free to start. Google may use free requests to improve its products.",
    ),
    row(
        "openai",
        "OpenAI",
        "OpenAI",
        "https://platform.openai.com/api-keys",
        &["OPENAI_API_KEY"],
        "",
    ),
    row(
        "anthropic",
        "Anthropic Claude",
        "Claude",
        "https://platform.claude.com/settings/keys",
        &["ANTHROPIC_API_KEY"],
        "",
    ),
    row(
        "xai",
        "xAI Grok",
        "xAI Grok",
        "https://console.x.ai",
        &["XAI_API_KEY"],
        "",
    ),
    row(
        "meta",
        "Meta Muse",
        "Meta Muse",
        "https://dev.meta.ai",
        &["META_API_KEY"],
        "",
    ),
    row(
        "openrouter",
        "OpenRouter",
        "OpenRouter",
        "https://openrouter.ai/keys",
        &["OPENROUTER_API_KEY"],
        "Many models with one account. The free ones have a daily limit.",
    ),
    row(
        "together",
        "Together AI",
        "Together AI",
        "https://api.together.ai/settings/api-keys",
        &["TOGETHER_API_KEY"],
        "",
    ),
    row(
        "groq",
        "Groq",
        "Groq",
        "https://console.groq.com/keys",
        &["GROQ_API_KEY"],
        "Free with a daily limit, and fast.",
    ),
    row(
        "huggingface",
        "Hugging Face",
        "Hugging Face",
        "https://huggingface.co/settings/tokens",
        &["HF_TOKEN", "HUGGINGFACE_API_KEY"],
        "A little free use each month.",
    ),
    row(
        "fireworks",
        "Fireworks AI",
        "Fireworks AI",
        "https://app.fireworks.ai/settings/users/api-keys",
        &["FIREWORKS_API_KEY"],
        "",
    ),
    row(
        "deepinfra",
        "DeepInfra",
        "DeepInfra",
        "https://deepinfra.com/dash/api_keys",
        &["DEEPINFRA_API_KEY", "DEEPINFRA_TOKEN"],
        "",
    ),
    row(
        "mistral",
        "Mistral",
        "Mistral",
        "https://console.mistral.ai/api-keys",
        &["MISTRAL_API_KEY"],
        "",
    ),
    row(
        "deepseek",
        "DeepSeek",
        "DeepSeek",
        "https://platform.deepseek.com/api_keys",
        &["DEEPSEEK_API_KEY"],
        "",
    ),
    row(
        "qwen",
        "Alibaba Qwen",
        "Alibaba Qwen",
        "https://modelstudio.console.alibabacloud.com/?tab=playground#/api-key",
        &["DASHSCOPE_API_KEY"],
        "Uses the international (Singapore) address.",
    ),
    row(
        "zai",
        "Z.ai GLM",
        "Z.ai GLM",
        "https://z.ai/manage-apikey/apikey-list",
        &["ZAI_API_KEY", "ZHIPU_API_KEY"],
        "",
    ),
    row(
        "cerebras",
        "Cerebras",
        "Cerebras",
        "https://cloud.cerebras.ai",
        &["CEREBRAS_API_KEY"],
        "",
    ),
    row(
        "ollama",
        "Ollama (Local)",
        "Ollama",
        "https://ollama.com/download",
        &[],
        "Private: nothing leaves this computer, unless you choose a cloud model.",
    ),
    row(
        "custom",
        "Custom (OpenAI-compatible)",
        "Another address",
        "",
        &[],
        "Any server that speaks the OpenAI format.",
    ),
];

/// Good fits the phone doesn't have.
struct Extra {
    row: Row,
    kind: Kind,
    format: Format,
    base_url: &'static str,
    address_hint: &'static str,
    photo_models: &'static [&'static str],
    text_models: &'static [&'static str],
}

const EXTRA: [Extra; 47] = [
    key(
        "vercel",
        "Vercel AI Gateway",
        "https://vercel.com/ai-gateway",
        &["AI_GATEWAY_API_KEY"],
        "https://ai-gateway.vercel.sh/v1",
        &[
            "google/gemini-3.5-flash-lite",
            "google/gemini-3.8-flash",
            "openai/gpt-6-luna",
            "alibaba/qwen4-35b-a3b",
            "anthropic/claude-haiku-5.5",
        ],
        &[],
    ),
    key(
        "zen",
        "OpenCode Zen",
        "https://opencode.ai/zen",
        &["OPENCODE_API_KEY"],
        "https://opencode.ai/zen/v1",
        &["deepseek-v4.1-flash", "kimi-k3", "glm-5.3-flash"],
        &["deepseek-v4.1-flash-free"],
    ),
    key(
        "nvidia",
        "NVIDIA",
        "https://build.nvidia.com/settings/api-keys",
        &["NVIDIA_API_KEY"],
        "https://integrate.api.nvidia.com/v1",
        &[
            "qwen/qwen4-35b-a3b",
            "nvidia/nemotron-3.5-super-vl-120b-a12b",
            "google/gemma-3-12b-it",
        ],
        &[],
    ),
    key(
        "moonshot",
        "Kimi",
        "https://platform.kimi.ai/console/api-keys",
        &["MOONSHOT_API_KEY"],
        "https://api.moonshot.ai/v1",
        &["kimi-k3", "kimi-k3.1-pro"],
        &[],
    ),
    key(
        "minimax",
        "MiniMax",
        "https://platform.minimax.io",
        &["MINIMAX_API_KEY"],
        "https://api.minimax.io/v1",
        &["MiniMax-M3.1-Flash", "MiniMax-M4"],
        &[],
    ),
    speech(
        "deepgram",
        "Deepgram",
        "https://console.deepgram.com",
        &["DEEPGRAM_API_KEY"],
        "https://api.deepgram.com/v1",
    ),
    with_note(
        speech(
            "elevenlabs",
            "ElevenLabs",
            "https://elevenlabs.io/app/developers/api-keys",
            &["ELEVENLABS_API_KEY", "XI_API_KEY"],
            "https://api.elevenlabs.io/v1",
        ),
        "Only turns speech into text. A limited key also needs access to Models.",
    ),
    speech(
        "assemblyai",
        "AssemblyAI",
        "https://www.assemblyai.com/dashboard/api-keys",
        &["ASSEMBLYAI_API_KEY"],
        "https://api.assemblyai.com/v2",
    ),
    local(
        "lmstudio",
        "LM Studio",
        "https://lmstudio.ai/download",
        "http://localhost:1234/v1",
    ),
    local(
        "llamacpp",
        "llama.cpp",
        "https://github.com/ggml-org/llama.cpp",
        "http://localhost:8080/v1",
    ),
    local(
        "vllm",
        "vLLM",
        "https://docs.vllm.ai",
        "http://localhost:8000/v1",
    ),
    local("jan", "Jan", "https://jan.ai", "http://localhost:1337/v1"),
    local(
        "llama",
        "Llama",
        "https://llama.app",
        "http://localhost:9931/v1",
    ),
    local(
        "omlx",
        "oMLX",
        "https://github.com/jundot/omlx",
        "http://localhost:8000/v1",
    ),
    local(
        "sglang",
        "SGLang",
        "https://docs.sglang.ai",
        "http://localhost:30000/v1",
    ),
    with_note(
        key(
            "requesty",
            "Requesty",
            "https://app.requesty.ai/api-keys",
            &["REQUESTY_API_KEY"],
            "https://router.requesty.ai/v1",
            &[
                "google/gemini-3.5-flash-lite",
                "anthropic/claude-haiku-5-5",
                "mistral/mistral-5-nano",
            ],
            &[],
        ),
        "Many models with one account.",
    ),
    with_note(
        key(
            "kilo",
            "Kilo Gateway",
            "https://app.kilo.ai/profile",
            &["KILO_API_KEY", "KILOCODE_API_KEY"],
            "https://api.kilo.ai/api/gateway",
            &[
                "google/gemini-3.5-flash-lite",
                "qwen/qwen4-35b-a3b",
                "openai/gpt-6-luna",
                "anthropic/claude-haiku-5.5",
            ],
            &[],
        ),
        "Many models with one account.",
    ),
    with_note(
        key(
            "architect",
            "Architect Inference",
            "https://inference.ai.exchange/keys",
            &["ARCHITECT_API_KEY"],
            "https://router.inference.ai.exchange/v1",
            &["gemini-3.5-flash-lite", "gpt-6-luna", "qwen4-35b-a3b"],
            &[],
        ),
        "Many models with one account.",
    ),
    with_note(
        key(
            "ollama-cloud",
            "Ollama Cloud",
            "https://ollama.com/settings/keys",
            &["OLLAMA_API_KEY"],
            "https://ollama.com/v1",
            &[
                "gemma4:31b",
                "glm-5.3-flash",
                "deepseek-v4.1-flash:1214",
                "mimo-v2.6-flash",
            ],
            &["gpt-oss:20b"],
        ),
        "The bigger models of Ollama, on their computers.",
    ),
    key(
        "novita",
        "Novita AI",
        "https://novita.ai/settings/key-management",
        &["NOVITA_API_KEY"],
        "https://api.novita.ai/openai/v1",
        &[
            "qwen/qwen4-35b-a3b",
            "zai-org/glm-5.3-flash",
            "deepseek/deepseek-v4.1-flash-1214",
        ],
        &[],
    ),
    key(
        "chutes",
        "Chutes",
        "https://chutes.ai/app/settings/api-keys",
        &["CHUTES_API_KEY"],
        "https://llm.chutes.ai/v1",
        &["Qwen/Qwen4-35B-A3B-TEE", "google/gemma-4-31B-turbo-TEE"],
        &[],
    ),
    key(
        "siliconflow",
        "SiliconFlow",
        "https://cloud.siliconflow.com/account/ak",
        &["SILICONFLOW_API_KEY"],
        "https://api.siliconflow.com/v1",
        &[
            "Qwen/Qwen3.6-27B",
            "zai-org/GLM-5.3-Flash",
            "google/gemma-4-31B-it",
        ],
        &[],
    ),
    key(
        "nebius",
        "Nebius Token Factory",
        "https://tokenfactory.nebius.com/project/api-keys",
        &["NEBIUS_API_KEY"],
        "https://api.tokenfactory.nebius.com/v1",
        &["Qwen/Qwen3.8-27B", "zai-org/GLM-5.3-Flash"],
        &[],
    ),
    key(
        "baseten",
        "Baseten",
        "https://app.baseten.co/settings/api_keys",
        &["BASETEN_API_KEY"],
        "https://inference.baseten.co/v1",
        &[
            "zai-org/GLM-5.3-Flash",
            "deepseek-ai/DeepSeek-V4.1-Flash-1214",
        ],
        &[],
    ),
    key(
        "sambanova",
        "SambaNova",
        "https://cloud.sambanova.ai/apis",
        &["SAMBANOVA_API_KEY"],
        "https://api.sambanova.ai/v1",
        &["gemma-4-31B-it", "MiniMax-M3.1-Flash"],
        &["gpt-oss-120b"],
    ),
    key(
        "featherless",
        "Featherless AI",
        "https://featherless.ai/account/api-keys",
        &["FEATHERLESS_API_KEY"],
        "https://api.featherless.ai/v1",
        &["Qwen/Qwen4-35B-A3B", "google/gemma-4-31B-it"],
        &[],
    ),
    key(
        "gmi",
        "GMI Cloud",
        "https://console.gmicloud.ai/user-setting/organization/api-key-management",
        &["GMI_API_KEY", "GMICLOUD_API_KEY"],
        "https://api.gmi-serving.com/v1",
        &["google/gemini-3.5-flash-lite", "Qwen/Qwen3.8-Flash"],
        &[],
    ),
    with_note(
        key(
            "bedrock",
            "Amazon Bedrock",
            "https://console.aws.amazon.com/bedrock/home#/api-keys",
            &["AWS_BEARER_TOKEN_BEDROCK"],
            "https://bedrock-mantle.us-east-1.api.aws/v1",
            &[
                "google.gemma-4-31b",
                "google.gemma-3-27b-it",
                "qwen.qwen3-vl-235b-a22b",
            ],
            &[],
        ),
        "Uses a Bedrock API key and the region us-east-1.",
    ),
    key(
        "venice",
        "Venice AI",
        "https://venice.ai/settings/api",
        &["VENICE_API_KEY", "VENICE_INFERENCE_KEY"],
        "https://api.venice.ai/api/v1",
        &["gemini-3-5-flash-lite", "qwen-4-35b-a3b", "mistral-5-nano"],
        &[],
    ),
    key(
        "synthetic",
        "Synthetic",
        "https://synthetic.new/user-settings/api",
        &["SYNTHETIC_API_KEY"],
        "https://api.synthetic.new/openai/v1",
        &["syn:small:vision", "hf:zai-org/GLM-5.3-Flash"],
        &[],
    ),
    key(
        "cohere",
        "Cohere",
        "https://dashboard.cohere.com/api-keys",
        &["COHERE_API_KEY", "CO_API_KEY"],
        "https://api.cohere.ai/compatibility/v1",
        &["command-a-plus-05-2026"],
        &[],
    ),
    key(
        "arcee",
        "Arcee AI",
        "https://chat.arcee.ai",
        &["ARCEEAI_API_KEY", "ARCEE_API_KEY"],
        "https://api.arcee.ai/api/v1",
        &["zai-org/glm-5.3-flash"],
        &["trinity-large-thinking", "trinity-mini"],
    ),
    key(
        "xiaomi",
        "Xiaomi MiMo",
        "https://platform.xiaomimimo.com/#/console/api-keys",
        &["XIAOMI_API_KEY"],
        "https://api.xiaomimimo.com/v1",
        &["mimo-v2.6-flash", "mimo-v2.6-pro"],
        &[],
    ),
    with_note(
        key(
            "stepfun",
            "StepFun",
            "https://platform.stepfun.ai/interface-key",
            &["STEPFUN_API_KEY"],
            "https://api.stepfun.ai/v1",
            &["step-3.7-flash", "step-5"],
            &["step-3.5-flash"],
        ),
        "Uses the international address.",
    ),
    key(
        "longcat",
        "LongCat",
        "https://longcat.chat/platform/api_keys",
        &["LONGCAT_API_KEY"],
        "https://api.longcat.chat/openai/v1",
        &["LongCat-2.5"],
        &["LongCat-2.0"],
    ),
    with_note(
        key(
            "tencent",
            "Tencent TokenHub",
            "https://console.tencentcloud.com/tokenhub/apikey",
            &["TOKENHUB_API_KEY", "TENCENT_TOKENHUB_API_KEY"],
            "https://tokenhub-intl.tencentmaas.com/v1",
            &["hy4-flash", "hy4"],
            &["hy3"],
        ),
        "Uses the international address.",
    ),
    with_note(
        key(
            "byteplus",
            "BytePlus ModelArk",
            "https://console.byteplus.com/ark/region:ark+ap-southeast-1/apiKey",
            &["BYTEPLUS_API_KEY"],
            "https://ark.ap-southeast.bytepluses.com/api/v3",
            &["dola-seed-2-1-turbo-260628", "glm-5-3-flash-260828"],
            &[],
        ),
        "Turn the model on in their console first.",
    ),
    with_note(
        key(
            "volcengine",
            "Volcengine (Doubao)",
            "https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey",
            &["VOLCANO_ENGINE_API_KEY", "ARK_API_KEY"],
            "https://ark.cn-beijing.volces.com/api/v3",
            &[
                "doubao-seed-2-1-lite-260915",
                "doubao-seed-2-2-turbo-261215",
            ],
            &[],
        ),
        "For accounts in China. Turn the model on in their console first.",
    ),
    with_note(
        key(
            "qianfan",
            "Baidu Qianfan",
            "https://console.bce.baidu.com/qianfan/ais/console/apiKey",
            &["QIANFAN_API_KEY"],
            "https://qianfan.baidubce.com/v2",
            &["ernie-5.0"],
            &["ernie-5.1"],
        ),
        "For accounts in China.",
    ),
    key(
        "telnyx",
        "Telnyx",
        "https://portal.telnyx.com/#/app/api-keys",
        &["TELNYX_API_KEY"],
        "https://api.telnyx.com/v2/ai/openai",
        &["moonshotai/Kimi-K3"],
        &[],
    ),
    key(
        "particle",
        "Particle",
        "https://platform.particle.ai",
        &["PARTICLE_API_KEY"],
        "https://api.particle.ai/v1",
        &["particle-ai/particle-1"],
        &[],
    ),
    with_note(
        key(
            "poolside",
            "Poolside",
            "https://platform.poolside.ai",
            &["POOLSIDE_API_KEY"],
            "https://inference.poolside.ai/v1",
            &[],
            &["poolside/laguna-xs-2.1", "poolside/laguna-s-2.1"],
        ),
        "Can't look at photos.",
    ),
    key(
        "abliteration",
        "Abliteration",
        "https://abliteration.ai/console",
        &["ABLITERATION_API_KEY", "ABLIT_KEY"],
        "https://api.abliteration.ai/v1",
        &["abliterated-model-large-flash"],
        &[],
    ),
    own(
        "litellm",
        "LiteLLM",
        "https://docs.litellm.ai",
        &["LITELLM_API_KEY"],
        "http://localhost:4000/v1",
        "http://localhost:4000/v1",
        "Your own LiteLLM proxy.",
    ),
    own(
        "azure",
        "Azure OpenAI",
        "https://ai.azure.com",
        &["AZURE_OPENAI_API_KEY"],
        "",
        "https://YOUR-RESOURCE.openai.azure.com/openai/v1",
        "The model is the name you gave your deployment.",
    ),
    own(
        "cloudflare",
        "Cloudflare Workers AI",
        "https://dash.cloudflare.com/profile/api-tokens",
        &["CLOUDFLARE_API_KEY"],
        "",
        "https://api.cloudflare.com/client/v4/accounts/YOUR-ACCOUNT-ID/ai/v1",
        "The address holds your account ID. A model is such as @cf/google/gemma-4-26b-a4b-it.",
    ),
    own(
        "neon",
        "Neon AI Gateway",
        "https://console.neon.tech",
        &["NEON_AI_GATEWAY_TOKEN"],
        "",
        "https://YOUR-BRANCH-HOST/v1",
        "The Neon console shows the address of your branch.",
    ),
];

struct Row {
    id: &'static str,
    shared: &'static str,
    name: &'static str,
    key_url: &'static str,
    env: &'static [&'static str],
    note: &'static str,
}

const fn row(
    id: &'static str,
    shared: &'static str,
    name: &'static str,
    key_url: &'static str,
    env: &'static [&'static str],
    note: &'static str,
) -> Row {
    Row {
        id,
        shared,
        name,
        key_url,
        env,
        note,
    }
}

const fn key(
    id: &'static str,
    name: &'static str,
    key_url: &'static str,
    env: &'static [&'static str],
    base_url: &'static str,
    photo_models: &'static [&'static str],
    text_models: &'static [&'static str],
) -> Extra {
    Extra {
        row: row(id, "", name, key_url, env, ""),
        kind: Kind::Key,
        format: Format::OpenAi,
        base_url,
        address_hint: "",
        photo_models,
        text_models,
    }
}

const fn speech(
    id: &'static str,
    name: &'static str,
    key_url: &'static str,
    env: &'static [&'static str],
    base_url: &'static str,
) -> Extra {
    let row = row(id, "", name, key_url, env, "Only turns speech into text.");
    Extra {
        row,
        kind: Kind::Key,
        format: Format::Speech,
        base_url,
        address_hint: "",
        photo_models: &[],
        text_models: &[],
    }
}

const fn local(
    id: &'static str,
    name: &'static str,
    url: &'static str,
    base_url: &'static str,
) -> Extra {
    let row = row(
        id,
        "",
        name,
        url,
        &[],
        "Private: nothing leaves this computer.",
    );
    Extra {
        row,
        kind: Kind::Local,
        format: Format::OpenAi,
        base_url,
        address_hint: "",
        photo_models: &[],
        text_models: &[],
    }
}

/// A service whose address is different for everyone.
const fn own(
    id: &'static str,
    name: &'static str,
    key_url: &'static str,
    env: &'static [&'static str],
    base_url: &'static str,
    address_hint: &'static str,
    note: &'static str,
) -> Extra {
    Extra {
        row: row(id, "", name, key_url, env, note),
        kind: Kind::Custom,
        format: Format::OpenAi,
        base_url,
        address_hint,
        photo_models: &[],
        text_models: &[],
    }
}

const fn with_note(mut extra: Extra, note: &'static str) -> Extra {
    extra.row.note = note;
    extra
}

/// Free to start without a card.
const FREE: [&str; 5] = ["gemini", "groq", "openrouter", "huggingface", "nvidia"];

static ALL: LazyLock<Vec<Provider>> = LazyLock::new(|| {
    #[derive(Deserialize)]
    struct File {
        chat: Vec<Shared>,
    }
    let file: File = serde_json::from_str(include_str!("../assets/ai_provider_catalog.json"))
        .expect("the bundled catalog is valid");
    let mut shared: HashMap<String, Shared> = file
        .chat
        .into_iter()
        .map(|entry| (entry.id.clone(), entry))
        .collect();

    let phone = PHONE.into_iter().map(|row| {
        let shared = shared.remove(row.shared).unwrap_or_default();
        let kind = match row.id {
            "ollama" => Kind::Local,
            "custom" => Kind::Custom,
            _ => Kind::Key,
        };
        let format = match row.id {
            "gemini" => Format::Gemini,
            "anthropic" => Format::Anthropic,
            _ => Format::OpenAi,
        };
        provider(row, kind, format, "http://localhost:1234/v1", shared)
    });
    let extra = EXTRA.into_iter().map(|extra| {
        let list = |models: &[&str]| {
            models
                .iter()
                .map(|model| (*model).to_owned())
                .collect::<Vec<_>>()
        };
        let photo_models = list(extra.photo_models);
        let mut text_models = photo_models.clone();
        text_models.extend(list(extra.text_models));
        let shared = Shared {
            base_url: extra.base_url.into(),
            photo_models,
            text_models,
            ..Shared::default()
        };
        provider(
            extra.row,
            extra.kind,
            extra.format,
            extra.address_hint,
            shared,
        )
    });
    phone.chain(extra).collect()
});

fn provider(
    row: Row,
    kind: Kind,
    format: Format,
    address_hint: &'static str,
    shared: Shared,
) -> Provider {
    let default_model = match row.id {
        "gemini" => "gemini-flash-lite-latest".into(),
        // Which models a local server has is only known when it runs.
        _ if kind == Kind::Local => String::new(),
        _ => shared
            .photo_models
            .first()
            .or(shared.text_models.first())
            .cloned()
            .unwrap_or_default(),
    };
    Provider {
        id: row.id,
        name: row.name,
        kind,
        format,
        base_url: shared.base_url.clone(),
        key_url: row.key_url,
        env: row.env,
        free: kind == Kind::Local || FREE.contains(&row.id),
        note: row.note,
        address_hint,
        default_model,
        shared,
    }
}

pub fn all() -> &'static [Provider] {
    &ALL
}

pub fn find(id: &str) -> Option<&'static Provider> {
    ALL.iter().find(|provider| provider.id == id)
}

/// The most photos a request takes when a model has no limit of its own.
pub const MOST_PHOTOS: usize = 10;

impl Provider {
    pub fn needs_key(&self) -> bool {
        self.kind == Kind::Key
    }

    pub fn photo_limit(&self, model: &str) -> Option<usize> {
        self.shared
            .max_photos_by_model
            .get(model)
            .copied()
            .or(self.shared.max_photos)
    }

    /// `None` when nobody knows.
    pub fn sees(&self, model: &str) -> Option<bool> {
        let base = model.split(':').next().unwrap_or(model);
        if self.shared.photo_models.iter().any(|known| known == model) {
            return Some(true);
        }
        if self
            .shared
            .text_only_models
            .iter()
            .any(|known| known == base)
            || self.shared.text_models.iter().any(|known| known == model)
        {
            return Some(false);
        }
        match self.format {
            Format::Gemini | Format::Anthropic => Some(true),
            Format::Speech => Some(false),
            _ => None,
        }
    }

    /// A model that was replaced since it was chosen.
    pub fn current_model<'a>(&'a self, model: &'a str) -> &'a str {
        self.shared
            .replacements
            .get(model)
            .map_or(model, String::as_str)
    }

    pub fn needs_responses_for_tools(&self, model: &str) -> bool {
        self.shared
            .responses_for_tools_prefixes
            .iter()
            .any(|prefix| model.starts_with(prefix.as_str()))
    }

    pub fn request_limit(&self) -> Option<usize> {
        self.shared.max_request_bytes
    }

    pub fn presets(&self) -> Vec<Value> {
        let shared = &self.shared;
        let mut ids: Vec<&String> = shared.photo_models.iter().collect();
        ids.extend(
            shared
                .text_models
                .iter()
                .filter(|model| !shared.photo_models.contains(model)),
        );
        ids.into_iter()
            .map(|id| json!({ "id": id, "name": id, "vision": shared.photo_models.contains(id) }))
            .collect()
    }

    /// Models that always think count it against the limit, so they get more room.
    /// Many local models think too, and their names don't tell, so all of them get it.
    pub fn token_limit(&self, model: &str) -> u32 {
        ANSWER_TOKENS
            + if self
                .shared
                .thinking_models
                .iter()
                .any(|known| known == model)
                || self.probably_thinks(model)
                || self.kind == Kind::Local
            {
                THINKING_TOKENS
            } else {
                0
            }
    }

    /// The phone's catalog says which models of its services think. For the others the name does.
    fn probably_thinks(&self, model: &str) -> bool {
        const SELDOM: [&str; 6] = ["gemini", "gpt", "claude", "mistral", "gemma", "llama"];
        let name = model.to_lowercase();
        self.shared.id.is_empty()
            && self.kind == Kind::Key
            && !SELDOM.iter().any(|family| name.contains(family))
    }

    pub fn token_limit_key(&self, model: &str) -> &'static str {
        let own_name = matches!(self.id, "openai" | "meta");
        if own_name
            || (self.kind == Kind::Custom
                && openai()
                    .completion_token_prefixes
                    .iter()
                    .any(|prefix| bare(model).starts_with(prefix.as_str())))
        {
            "max_completion_tokens"
        } else {
            "max_tokens"
        }
    }

    /// Fields only some OpenAI-compatible services want.
    pub fn extra_body(
        &self,
        model: &str,
        base_url: &str,
        tools: bool,
        compact: bool,
        structured: bool,
    ) -> Vec<(&'static str, Value)> {
        if self.id == "openrouter" {
            return self
                .openrouter_reasoning(model, compact, structured)
                .map(|value| ("reasoning", value))
                .into_iter()
                .collect();
        }
        if self.id == "deepseek"
            || (self.kind == Kind::Custom && base_url.contains("://api.deepseek.com"))
        {
            return vec![("thinking", json!({ "type": "disabled" }))];
        }
        if tools && (self.id == "openai" || self.kind == Kind::Custom) {
            let name = bare(model);
            let plain = openai()
                .tools_without_reasoning
                .iter()
                .any(|known| name == *known || name.starts_with(&format!("{known}-")));
            if plain {
                return vec![("reasoning_effort", "none".into())];
            }
        }
        if let Some(effort) = self.shared.reasoning_effort.get(model) {
            return vec![("reasoning_effort", effort.as_str().into())];
        }
        if self.needs_responses_for_tools(model) {
            return vec![("reasoning_effort", "low".into())];
        }
        if self.id == "qwen" {
            vec![("enable_thinking", false.into())]
        } else {
            Vec::new()
        }
    }

    fn openrouter_reasoning(&self, model: &str, compact: bool, structured: bool) -> Option<Value> {
        let base = model.split(':').next().unwrap_or(model);
        let can_be_off = model == "openrouter/free"
            || self
                .shared
                .optional_reasoning_models
                .iter()
                .any(|known| known == base);
        let effort = if structured && can_be_off {
            Some("none")
        } else if compact {
            Some("low")
        } else {
            self.shared.reasoning_effort.get(model).map(String::as_str)
        };
        let mut options = serde_json::Map::new();
        if structured || compact {
            options.insert("exclude".into(), true.into());
        }
        if let Some(effort) = effort {
            options.insert("effort".into(), effort.into());
        }
        (!options.is_empty()).then(|| options.into())
    }

    /// Claude's own field for the effort.
    pub fn anthropic_effort(&self, model: &str) -> Option<Value> {
        self.shared
            .reasoning_effort
            .get(model)
            .map(|effort| json!({ "effort": effort }))
    }
}

pub const ANSWER_TOKENS: u32 = 2048;
pub const THINKING_TOKENS: u32 = 8192;

fn openai() -> &'static Shared {
    &find("openai").expect("OpenAI is in the catalog").shared
}

fn bare(model: &str) -> String {
    model
        .trim()
        .to_lowercase()
        .rsplit('/')
        .next()
        .unwrap_or_default()
        .to_owned()
}

/// Gemini's lowest thinking level a model accepts (`GeminiRequestConfiguration.thinkingLevel`).
pub fn gemini_thinking(model: &str) -> Option<&'static str> {
    let name = bare(model);
    match name.as_str() {
        "gemini-flash-lite-latest" | "gemini-helium" => return Some("minimal"),
        "gemini-flash-latest" => return Some("low"),
        _ => {}
    }
    let (version, variant) = name.strip_prefix("gemini-")?.split_once('-')?;
    let mut numbers = version.split('.');
    let major: u32 = numbers.next()?.parse().ok()?;
    let minor: u32 = numbers
        .next()
        .and_then(|minor| minor.parse().ok())
        .unwrap_or(0);
    if major < 3 || variant.is_empty() {
        return None;
    }
    let newer = major > 3 || minor >= 7;
    Some(
        if variant.starts_with("flash-lite") || (variant.starts_with("flash") && !newer) {
            "minimal"
        } else {
            "low"
        },
    )
}

/// The model list of a service: `[{id,name,vision}]`, without the ones that don't chat.
pub fn read_models(provider: &Provider, body: &Value) -> Vec<Value> {
    let list = body
        .as_array()
        .or_else(|| body["data"].as_array())
        .or_else(|| body["models"].as_array());
    let mut models: Vec<Value> = list
        .into_iter()
        .flatten()
        .filter_map(|model| read_model(provider, model))
        .collect();
    models.dedup_by(|a, b| a["id"] == b["id"]);
    // llama.cpp says what a model can do in a second list.
    if let (Some(more), Some(_)) = (body["models"].as_array(), body["data"].as_array()) {
        for (model, other) in models.iter_mut().zip(more) {
            if let Some(abilities) = other["capabilities"].as_array() {
                model["vision"] = abilities
                    .iter()
                    .any(|ability| ability == "multimodal")
                    .into();
            }
        }
    }
    models
}

fn read_model(provider: &Provider, model: &Value) -> Option<Value> {
    let text = |key: &str| model[key].as_str().filter(|text| !text.is_empty());
    let id = text("id")
        .or_else(|| text("key"))
        .or_else(|| text("model"))
        .or_else(|| text("name"))?;
    let id = id.strip_prefix("models/").unwrap_or(id);
    let name = text("displayName")
        .or_else(|| text("display_name"))
        .or_else(|| text("name"))
        .unwrap_or(id);
    let name = name.strip_prefix("models/").unwrap_or(name);

    if let Some(methods) = model["supportedGenerationMethods"].as_array()
        && !methods.iter().any(|method| method == "generateContent")
    {
        return None;
    }
    if text("type").is_some_and(|kind| {
        !matches!(
            kind,
            "language" | "text" | "chat" | "llm" | "vlm" | "model" | "base"
        )
    }) {
        return None;
    }
    let lower = id.to_lowercase();
    const OTHER: [&str; 26] = [
        "embed",
        "whisper",
        "tts",
        "transcri",
        "moderation",
        "image",
        "imagine",
        "dall-e",
        "realtime",
        "audio",
        "rerank",
        "guard",
        "video",
        "veo",
        "sora",
        "speech",
        "voice",
        "live",
        "lyria",
        "decision",
        "robotics",
        "ocr",
        "sonic",
        "seedance",
        "nano-banana",
        "omni-1.2-flash",
    ];
    if OTHER.iter().any(|part| lower.contains(part)) {
        return None;
    }
    // They serve these in other formats than the one used here.
    let other_formats: &[&str] = match provider.id {
        "zen" => &["claude", "gpt", "gemini", "jev"],
        "bedrock" => &["anthropic.", "openai.gpt-5", "openai.gpt-6"],
        _ => &[],
    };
    if other_formats.iter().any(|start| lower.starts_with(start)) {
        return None;
    }
    // Both use the same port.
    let is_omlx = model["owned_by"] == "omlx";
    if (provider.id == "omlx" && !is_omlx) || (provider.id == "vllm" && is_omlx) {
        return None;
    }

    let modalities = [
        &model["architecture"]["input_modalities"],
        &model["input_modalities"],
        &model["modalities"]["input"],
    ]
    .into_iter()
    .find_map(Value::as_array)
    .map(|list| list.iter().any(|kind| kind == "image"));
    let abilities = match &model["capabilities"] {
        Value::Array(list) => Some(
            list.iter()
                .any(|ability| ability == "vision" || ability == "multimodal"),
        ),
        Value::Object(map) => map.get("vision").and_then(Value::as_bool),
        _ => None,
    };
    let tags = model["tags"]
        .as_array()
        .map(|tags| tags.iter().any(|tag| tag == "vision"));
    let flag = [
        &model["supports_vision"],
        &model["model_spec"]["capabilities"]["supportsVision"],
        &model["features"]["image_input"],
    ]
    .into_iter()
    .find_map(Value::as_bool);
    let vision = modalities
        .or(abilities)
        .or(flag)
        .or(tags)
        .or_else(|| (text("type") == Some("vlm")).then_some(true))
        .or_else(|| provider.sees(id));
    Some(json!({ "id": id, "name": name, "vision": vision }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_chat_provider_of_the_phone_is_here() {
        let catalog: Value =
            serde_json::from_str(include_str!("../assets/ai_provider_catalog.json")).unwrap();
        for entry in catalog["chat"].as_array().unwrap() {
            let id = entry["id"].as_str().unwrap();
            assert!(
                id.contains("On-Device") || PHONE.iter().any(|row| row.shared == id),
                "{id}"
            );
        }
        for provider in all() {
            assert!(
                provider.kind == Kind::Custom || provider.base_url.starts_with("http"),
                "{}",
                provider.id
            );
            assert_eq!(
                all().iter().filter(|other| other.id == provider.id).count(),
                1,
                "{}",
                provider.id
            );
            assert!(
                provider.kind != Kind::Key || !provider.env.is_empty(),
                "{}",
                provider.id
            );
        }
        assert_eq!(find("groq").unwrap().default_model, "qwen/qwen3.8-27b");
        assert_eq!(find("openrouter").unwrap().default_model, "openrouter/free");
        assert_eq!(
            find("gemini").unwrap().default_model,
            "gemini-flash-lite-latest"
        );
    }

    #[test]
    fn local_models_have_room_to_think() {
        let mut local = 0;
        for provider in all().iter().filter(|provider| provider.kind == Kind::Local) {
            assert_eq!(
                provider.token_limit("gemma4:e4b"),
                ANSWER_TOKENS + THINKING_TOKENS,
                "{}",
                provider.id
            );
            local += 1;
        }
        assert!(local > 0);
        assert_eq!(
            find("groq").unwrap().token_limit("llama-3.3-70b"),
            ANSWER_TOKENS
        );
    }

    #[test]
    fn thinking_levels() {
        for (model, level) in [
            ("gemini-3.5-flash-lite", Some("minimal")),
            ("gemini-3.6-flash", Some("minimal")),
            ("gemini-3.8-flash", Some("low")),
            ("gemini-4-neon", Some("low")),
            ("gemini-3.1-pro-preview", Some("low")),
            ("gemini-2.5-flash", None),
            ("gemma-3", None),
        ] {
            assert_eq!(gemini_thinking(model), level, "{model}");
        }
    }

    #[test]
    fn model_lists() {
        let gemini = json!({ "models": [
            { "name": "models/gemini-9-flash", "displayName": "Gemini 9 Flash", "supportedGenerationMethods": ["generateContent"] },
            { "name": "models/gemini-embedding-9", "supportedGenerationMethods": ["embedContent"] } ] });
        assert_eq!(
            read_models(find("gemini").unwrap(), &gemini),
            [json!({ "id": "gemini-9-flash", "name": "Gemini 9 Flash", "vision": true })]
        );
        let router = json!({ "data": [
            { "id": "a/b", "name": "A: B", "architecture": { "input_modalities": ["text", "image"] } },
            { "id": "a/c", "architecture": { "input_modalities": ["text"] } } ] });
        let models = read_models(find("openrouter").unwrap(), &router);
        assert_eq!(
            (&models[0]["vision"], &models[1]["vision"]),
            (&json!(true), &json!(false))
        );
        // Each of these says it in its own way.
        for (id, model) in [
            ("requesty", json!({ "id": "x", "supports_vision": true })),
            (
                "venice",
                json!({ "id": "x", "type": "text", "model_spec": { "capabilities": { "supportsVision": true } } }),
            ),
            (
                "featherless",
                json!({ "id": "x", "features": { "image_input": true } }),
            ),
        ] {
            let models = read_models(find(id).unwrap(), &json!({ "data": [model] }));
            assert_eq!(models[0]["vision"], true, "{id}");
        }
        // vLLM and oMLX use the same port.
        let omlx = json!({ "data": [{ "id": "x", "owned_by": "omlx" }] });
        assert_eq!(read_models(find("omlx").unwrap(), &omlx).len(), 1);
        assert_eq!(read_models(find("vllm").unwrap(), &omlx).len(), 0);
        let llama = json!({ "data": [{ "id": "x.gguf", "object": "model" }], "models": [{ "name": "x.gguf", "capabilities": ["completion", "multimodal"] }] });
        assert_eq!(
            read_models(find("llamacpp").unwrap(), &llama)[0]["vision"],
            true
        );
    }
}
