package ai.roleplay.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.WindowInsets
import ai.roleplay.di.AppContainer
import ai.roleplay.ui.theme.RSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 用户画像（批次2 / RP 核心）：声明用户的姓名/性别/身份/与角色关系/补充，
 * 持久化于 AppSettings，由 RoleplayPromptBuilder 注入系统提示词——AI 由此知道「用户是谁」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonaScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var identity by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf("") }
    var savedTip by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val p = withContext(Dispatchers.IO) { container.appSettings.persona }
        name = p.name; gender = p.gender; identity = p.identity; relation = p.relation; extra = p.extra
        loaded = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("用户画像") },
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(RSpacing.screenH)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(RSpacing.x3),
        ) {
            Text(
                "以下内容会注入系统提示词，让 AI 知道你是谁。留空则不注入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("姓名 / 昵称") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("性别", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(RSpacing.x1)) {
                listOf("" to "保密", "男" to "男", "女" to "女", "其他" to "其他").forEach { (value, label) ->
                    FilterChip(
                        selected = gender == value,
                        onClick = { gender = value },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            OutlinedTextField(
                value = identity, onValueChange = { identity = it },
                label = { Text("身份 / 设定（如：宗门内门弟子、侦探、转学生）") },
                minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = relation, onValueChange = { relation = it },
                label = { Text("与角色的关系（如：师徒、对手、陌生人）") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = extra, onValueChange = { extra = it },
                label = { Text("其他补充（可选）") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            container.appSettings.persona = ai.roleplay.data.settings.AppSettings.Persona(
                                name = name, gender = gender, identity = identity,
                                relation = relation, extra = extra,
                            )
                        }
                        savedTip = true
                        scope.launch { delay(1500); savedTip = false }
                    }
                },
                enabled = loaded,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存") }
            if (savedTip) {
                Text("已保存，下次生成即生效。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}