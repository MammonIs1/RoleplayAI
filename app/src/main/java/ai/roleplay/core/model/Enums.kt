package ai.roleplay.core.model

/** 发言者类型。USER 之外统一映射为模型侧 assistant（见 ContextBuilder）。 */
enum class SpeakerType { USER, CHARACTER, AGENT, NARRATOR, JUDGE, SYSTEM, TOOL }

/** 消息版本来源。编辑=USER_EDIT，重新生成=AI_GENERATION，用户主动插入=INSERT。 */
enum class VersionSource { USER_INPUT, USER_EDIT, AI_GENERATION, IMPORT, INSERT }

/** 会话模式。 */
enum class ConversationMode { CHAT, ROLEPLAY, GROUP, ARENA, CUSTOM }