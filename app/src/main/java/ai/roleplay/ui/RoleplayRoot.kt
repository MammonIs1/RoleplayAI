package ai.roleplay.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults

import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ai.roleplay.RoleplayApp
// P2-1：底导航颜色改用主题色（见下），RColors 直接引用已移除。
import ai.roleplay.ui.chat.ChatScreen
import ai.roleplay.ui.theme.RMotion
import ai.roleplay.ui.chats.ChatsScreen
import ai.roleplay.ui.characters.CharactersScreen
import ai.roleplay.ui.world.WorldsScreen
import ai.roleplay.ui.agents.AgentsScreen
import ai.roleplay.ui.memory.MemoryManageScreen
import ai.roleplay.ui.settings.ProvidersScreen
import ai.roleplay.ui.stats.StatsScreen

object Routes {
    const val CHATS = "chats"
    const val CHAT = "chat/{convId}"
    fun chat(convId: String) = "chat/$convId"
    const val CHARACTERS = "characters"
    const val WORLDS = "worlds"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val PROVIDERS = "providers"
    const val PROVIDER = "provider/{providerId}"
    const val MODEL = "model/{configId}"
    const val DATA = "data"
    const val AGENTS = "agents"
    const val MEMORY = "memory"
    const val PROMPT = "prompt"
    const val KNOWLEDGE = "knowledge"
    const val PERSONA = "persona"
    const val RENDER_TEST = "render-test"
    const val TOOL_SERVICES = "tool-services"
    const val CANVAS = "canvas/{convId}/{messageId}"
    fun canvas(convId: String, messageId: String) = "canvas/$convId/$messageId"
}

@Composable
fun RoleplayRoot() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as RoleplayApp).container }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in setOf(Routes.CHATS, Routes.CHARACTERS, Routes.WORLDS, Routes.SETTINGS)

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    NavigationBarItem(
                        selected = currentRoute == Routes.CHATS,
                        onClick = { navController.navigateTab(Routes.CHATS) },
                        colors = itemColors,
                        icon = { Icon(Icons.Filled.Forum, contentDescription = null) },
                        label = { Text("会话") },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.CHARACTERS,
                        onClick = { navController.navigateTab(Routes.CHARACTERS) },
                        colors = itemColors,
                        icon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        label = { Text("角色") },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.WORLDS,
                        onClick = { navController.navigateTab(Routes.WORLDS) },
                        colors = itemColors,
                        icon = { Icon(Icons.Filled.Public, contentDescription = null) },
                        label = { Text("世界") },
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SETTINGS,
                        onClick = { navController.navigateTab(Routes.SETTINGS) },
                        colors = itemColors,
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text("设置") },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.CHATS,
            modifier = Modifier.padding(innerPadding),
            // P3-7：页面转场（淡入淡出 + 微位移）；批次3阶段1：时长与曲线统一取 RMotion 令牌。
            enterTransition = { fadeIn(tween(durationMillis = RMotion.normal, easing = RMotion.easing)) + slideInHorizontally(tween(durationMillis = RMotion.normal, easing = RMotion.easing)) { it / 12 } },
            exitTransition = { fadeOut(tween(durationMillis = RMotion.fast, easing = RMotion.easing)) },
            popEnterTransition = { fadeIn(tween(durationMillis = RMotion.normal, easing = RMotion.easing)) },
            popExitTransition = { fadeOut(tween(durationMillis = RMotion.fast, easing = RMotion.easing)) + slideOutHorizontally(tween(durationMillis = RMotion.normal, easing = RMotion.easing)) { it / 12 } },
        ) {
            composable(Routes.CHATS) {
                ChatsScreen(container) { convId -> navController.navigate(Routes.chat(convId)) { launchSingleTop = true } }
            }
            composable(
                route = Routes.CHAT,
                arguments = listOf(navArgument("convId") { type = NavType.StringType }),
            ) { entry ->
                val convId = entry.arguments?.getString("convId").orEmpty()
                ChatScreen(
                    container, convId,
                    onBack = { navController.popBackStack() },
                    onOpenModelEdit = { navController.navigate("model/$it") { launchSingleTop = true } },
                    onOpenProviders = { navController.navigate(Routes.PROVIDERS) { launchSingleTop = true } },
                    onOpenCharacters = { navController.navigate(Routes.CHARACTERS) { launchSingleTop = true } },
                    onOpenPersona = { navController.navigate(Routes.PERSONA) { launchSingleTop = true } },
                    onOpenCanvas = { mid -> navController.navigate(Routes.canvas(convId, mid)) { launchSingleTop = true } },
                )
            }
            composable(
                route = Routes.CANVAS,
                arguments = listOf(
                    navArgument("convId") { type = NavType.StringType },
                    navArgument("messageId") { type = NavType.StringType },
                ),
            ) { entry ->
                val convId = entry.arguments?.getString("convId").orEmpty()
                val messageId = entry.arguments?.getString("messageId").orEmpty()
                ai.roleplay.ui.canvas.CanvasScreen(container, convId, messageId, onBack = { navController.popBackStack() })
            }
            composable(Routes.CHARACTERS) { CharactersScreen(container) }
            composable(Routes.WORLDS) { WorldsScreen(container) }
            composable(Routes.SETTINGS) {
                ai.roleplay.ui.settings.SettingsHome(
                    onOpenProviders = { navController.navigate(Routes.PROVIDERS) { launchSingleTop = true } },
                    onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                    onOpenData = { navController.navigate(Routes.DATA) { launchSingleTop = true } },
                    onOpenAgents = { navController.navigate(Routes.AGENTS) { launchSingleTop = true } },
                    onOpenMemory = { navController.navigate(Routes.MEMORY) { launchSingleTop = true } },
                    onOpenPrompt = { navController.navigate(Routes.PROMPT) { launchSingleTop = true } },
                    onOpenKnowledge = { navController.navigate(Routes.KNOWLEDGE) { launchSingleTop = true } },
                    onOpenPersona = { navController.navigate(Routes.PERSONA) { launchSingleTop = true } },
                    onOpenRenderTest = { navController.navigate(Routes.RENDER_TEST) { launchSingleTop = true } },
                    onOpenToolServices = { navController.navigate(Routes.TOOL_SERVICES) { launchSingleTop = true } },
                )
            }
            composable(Routes.DATA) {
                ai.roleplay.ui.data.DataManageScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.AGENTS) {
                AgentsScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.MEMORY) {
                MemoryManageScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.PROMPT) {
                ai.roleplay.ui.prompt.PromptAndAppearanceScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.KNOWLEDGE) {
                ai.roleplay.ui.knowledge.KnowledgeScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.PERSONA) {
                ai.roleplay.ui.settings.PersonaScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.RENDER_TEST) {
                ai.roleplay.ui.settings.RenderTestScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.TOOL_SERVICES) {
                ai.roleplay.ui.settings.ToolServicesScreen(container, onBack = { navController.popBackStack() })
            }
            composable(Routes.PROVIDERS) {
                ProvidersScreen(
                    container,
                    onBack = { navController.popBackStack() },
                    onOpenDetail = { navController.navigate("provider/$it") { launchSingleTop = true } },
                    onOpenStats = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                )
            }
            composable(
                route = Routes.PROVIDER,
                arguments = listOf(navArgument("providerId") { type = NavType.StringType }),
            ) { entry ->
                val pid = entry.arguments?.getString("providerId").orEmpty()
                ai.roleplay.ui.settings.ProviderDetailScreen(
                    container, pid,
                    onBack = { navController.popBackStack() },
                    onOpenModel = { navController.navigate("model/$it") { launchSingleTop = true } },
                )
            }
            composable(
                route = Routes.MODEL,
                arguments = listOf(navArgument("configId") { type = NavType.StringType }),
            ) { entry ->
                val mid = entry.arguments?.getString("configId").orEmpty()
                ai.roleplay.ui.settings.ModelEditScreen(container, mid, onBack = { navController.popBackStack() })
            }
            composable(Routes.STATS) { StatsScreen(container, onBack = { navController.popBackStack() }) }
        }
    }
}

/** 底部导航切换：单顶层 + 状态保存恢复。 */
private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(Routes.CHATS) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
