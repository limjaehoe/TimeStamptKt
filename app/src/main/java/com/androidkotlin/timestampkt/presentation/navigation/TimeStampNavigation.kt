package com.androidkotlin.timestampkt.presentation.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.androidkotlin.timestampkt.data.preferences.SettingsManager
import com.androidkotlin.timestampkt.presentation.calendar.CalendarScreen
import com.androidkotlin.timestampkt.presentation.leave.LeaveScreen
import com.androidkotlin.timestampkt.presentation.leave.LeaveViewModel
import com.androidkotlin.timestampkt.presentation.main.MainScreen
import com.androidkotlin.timestampkt.presentation.main.MainViewModel
import com.androidkotlin.timestampkt.presentation.main.rememberPhotoCapture
import com.androidkotlin.timestampkt.presentation.settings.SettingsScreen

// 네비게이션 경로를 상수로 정의
sealed class Screen(val route: String, val icon: ImageVector, val label: String) {
    object Home : Screen("home", Icons.Default.Home, "출근 기록")
    object Calendar : Screen("calendar", Icons.Default.CalendarMonth, "캘린더")
    object Leave : Screen("leave", Icons.Default.EventNote, "연차 관리")
    object Settings : Screen("settings", Icons.Default.Settings, "설정")
}

// 모든 화면 목록
val items = listOf(
    Screen.Home,
    Screen.Calendar,
    Screen.Leave,
    Screen.Settings
)

@Composable
fun TimeStampNavigation(
    viewModel: MainViewModel,
    leaveViewModel: LeaveViewModel,
    settingsManager: SettingsManager,
    darkModeEnabled: Boolean,
    onDarkModeChange: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val takePhoto = rememberPhotoCapture(viewModel)
    val photoPrompt by viewModel.photoPrompt.collectAsState()
    val operationMessage by viewModel.operationMessage.collectAsState()

    LaunchedEffect(operationMessage) {
        operationMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearOperationMessage()
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination

                items.forEach { screen ->
                    NavigationBarItem(
                        icon = { Icon(screen.icon, contentDescription = null) },
                        label = { Text(screen.label) },
                        selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                        onClick = {
                            navController.navigate(screen.route) {
                                // 네비게이션 중복 방지 및 최적화
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                // 같은 항목 재선택 시 중복 스택 방지
                                launchSingleTop = true
                                // 탭 간 상태 유지
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Home.route) {
                MainScreen(
                    viewModel = viewModel,
                    settingsManager = settingsManager,
                    onTakePhoto = takePhoto,
                    // 더 이상 설정 화면으로 이동하는 콜백이 필요 없음
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) }
                )
            }
            composable(Screen.Calendar.route) {
                CalendarScreen(
                    mainViewModel = viewModel,
                    leaveViewModel = leaveViewModel
                )
            }
            composable(Screen.Leave.route) {
                LeaveScreen(viewModel = leaveViewModel)
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = viewModel,
                    settingsManager = settingsManager,
                    // 뒤로가기 버튼 동작 변경
                    onBackClick = { navController.navigateUp() },
                    darkModeEnabled = darkModeEnabled,
                    onDarkModeChange = onDarkModeChange
                )
            }
        }
    }

    photoPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.setPhotoPrompt(null) },
            title = { Text(if (prompt.record == null) "출근 기록이 없어요" else "${prompt.type.label} 사진 촬영") },
            text = {
                Text(if (prompt.record == null) "사진을 연결할 날짜의 출근 기록이 없어요."
                    else "출근 기록에 ${prompt.type.label} 사진을 추가할까요?")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setPhotoPrompt(null)
                    prompt.record?.let { takePhoto(it, prompt.type) }
                }) { Text(if (prompt.record == null) "확인" else "촬영") }
            },
            dismissButton = {
                if (prompt.record != null) {
                    TextButton(onClick = { viewModel.setPhotoPrompt(null) }) { Text("나중에") }
                }
            }
        )
    }
}
