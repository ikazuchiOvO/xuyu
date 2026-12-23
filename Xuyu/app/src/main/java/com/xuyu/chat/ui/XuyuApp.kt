package com.xuyu.chat.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuyu.chat.ui.components.AppIcons
import com.xuyu.chat.ui.components.TemplateHostView
import com.xuyu.chat.ui.screens.ApiEditScreen
import com.xuyu.chat.ui.screens.ApiProfilesScreen
import com.xuyu.chat.ui.screens.CharacterDetailScreen
import com.xuyu.chat.ui.screens.CharacterEditScreen
import com.xuyu.chat.ui.screens.CharactersScreen
import com.xuyu.chat.ui.screens.ChatScreen
import com.xuyu.chat.ui.screens.HomeScreen
import com.xuyu.chat.ui.screens.PresetEditScreen
import com.xuyu.chat.ui.screens.PresetSettingsScreen
import com.xuyu.chat.ui.screens.PromptSettingsScreen
import com.xuyu.chat.ui.screens.SettingsScreen
import com.xuyu.chat.ui.theme.XuyuTheme

@Composable
fun XuyuRoot(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    XuyuTheme(settings = state.settings) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          Box(Modifier.fillMaxSize()) {
            LaunchedEffect(Unit) {
                vm.events.collect { event ->
                    when (event) {
                        is UiEvent.Notice -> Toast.makeText(context, event.text, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (!state.loaded) {
                LoadingBrand()
            } else {
                val stack = state.nav.stack
                BackHandler(enabled = stack.isNotEmpty()) { vm.pop() }
                when (val top = stack.lastOrNull()) {
                    null -> MainTabs(vm, state)
                    is Route.ChatDetail -> ChatScreen(vm, state, top.chatId)
                    is Route.CharacterDetail -> CharacterDetailScreen(vm, state, top.characterId)
                    is Route.CharacterEdit -> CharacterEditScreen(vm, top.characterId)
                    is Route.ApiProfiles -> ApiProfilesScreen(vm, state)
                    is Route.ApiEdit -> ApiEditScreen(vm, state, top.profileId)
                    Route.PromptSettings -> PromptSettingsScreen(vm, state)
                    Route.PresetSettings -> PresetSettingsScreen(vm, state)
                    is Route.PresetEdit -> PresetEditScreen(vm, state, top.presetId)
                }
            }
            // 隐藏的提示词模板宿主（EJS 引擎），全应用共享一个 WebView
            TemplateHostView()
          }
        }
    }
}

@Composable
private fun LoadingBrand() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(AppIcons.Sparkle, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("絮语", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("正在整理书架…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
        }
    }
}

@Composable
private fun MainTabs(vm: AppViewModel, state: AppState) {
    val tab = state.nav.tab
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier.navigationBarsPadding()
            ) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { vm.selectTab(0) },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "对话") },
                    label = { Text("对话") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { vm.selectTab(1) },
                    icon = { Icon(Icons.Rounded.Face, contentDescription = "角色") },
                    label = { Text("角色") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { vm.selectTab(2) },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = "设置") },
                    label = { Text("设置") }
                )
            }
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (tab) {
                0 -> HomeScreen(vm, state)
                1 -> CharactersScreen(vm, state)
                else -> SettingsScreen(vm, state)
            }
        }
    }
}