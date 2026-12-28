/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LargeFlexibleTopAppBar
import me.rerere.rikkahub.utils.plus

@Composable
fun SettingDisplayPage() {
    val navController = LocalNavController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(stringResource(R.string.setting_display_page_title))
                },
                navigationIcon = {
                    BackButton()
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = settingsScaffoldContainerColor(CustomColors.topBarColors.containerColor)
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text("外观与体验") },
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayTheme) },
                        headlineContent = { Text("主题与材质") },
                        supportingContent = { Text("配色方案、主题包、毛玻璃与不透明度") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayIllustration) },
                        headlineContent = { Text("气泡与装饰") },
                        supportingContent = { Text("聊天配色、气泡装扮、贴纸与头像挂件") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayMessage) },
                        headlineContent = { Text("消息与排版") },
                        supportingContent = { Text("聊天模式、字体字号与代码块显示") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayCodeInteraction) },
                        headlineContent = { Text("交互与通用") },
                        supportingContent = { Text("发送、滚动、通知与启动选项") },
                    )
                }
            }
        }
    }
}
