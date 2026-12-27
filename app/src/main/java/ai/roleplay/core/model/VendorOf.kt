package ai.roleplay.core.model
fun vendorOf(model: String): String = if (model.contains('/')) model.substringBefore('/') else "其他"
