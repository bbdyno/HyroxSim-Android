package com.bbdyno.hyroxsim

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxTheme
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import com.bbdyno.hyroxsim.feature.active.ActiveWorkoutRoute
import com.bbdyno.hyroxsim.feature.builder.BuilderRoute
import com.bbdyno.hyroxsim.feature.goalsetup.GoalSetupRoute
import com.bbdyno.hyroxsim.feature.history.HistoryRoute
import com.bbdyno.hyroxsim.feature.home.HomeNavigation
import com.bbdyno.hyroxsim.feature.home.HomeRoute
import com.bbdyno.hyroxsim.feature.home.TemplateDetailRoute
import com.bbdyno.hyroxsim.feature.level.LevelRoute
import com.bbdyno.hyroxsim.feature.paywall.PaywallRoute
import com.bbdyno.hyroxsim.feature.plan.TeamStrategyRoute
import com.bbdyno.hyroxsim.feature.plan.TrainingPlanRoute
import com.bbdyno.hyroxsim.feature.racearchive.RaceArchiveRoute
import com.bbdyno.hyroxsim.feature.racearchive.RaceEditorRoute
import com.bbdyno.hyroxsim.feature.settings.SettingsRoute
import com.bbdyno.hyroxsim.feature.summary.SummaryRoute
import com.bbdyno.hyroxsim.nav.Route
import com.bbdyno.hyroxsim.sync.garmin.GarminBridge
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var garminBridge: GarminBridge
    @Inject lateinit var subscription: SubscriptionRepository
    @Inject lateinit var workouts: WorkoutRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 앱은 항상 다크다. 시스템 바 아이콘도 밝게 고정한다.
        val bar = SystemBarStyle.dark(android.graphics.Color.BLACK)
        enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
        applyDebugExtras(intent)
        setContent {
            HyroxTheme {
                HyroxRootNav(subscription)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyDebugExtras(intent)
    }

    /**
     * 디버그 빌드 전용: 에뮬레이터에서 두 등급을 모두 시험할 수 있게 한다.
     *
     *     adb shell am start -n com.bbdyno.app.HyroxSim/com.bbdyno.hyroxsim.MainActivity \
     *         --es debug_tier subscriber      # free | subscriber | real
     *         --ez debug_plans true           # Play 에 못 닿을 때 예시 요금제로 페이월 배치 확인
     *         --es debug_seed menOpenSingle   # 그 디비전의 예시 완주 기록 5건 (80~95분)
     *
     * 릴리스 빌드에서는 읽지 않는다 (저장소도 따로 무시한다).
     */
    private fun applyDebugExtras(intent: Intent?) {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 || intent == null) return
        when (intent.getStringExtra(EXTRA_DEBUG_TIER)) {
            "free" -> subscription.setDebugOverride(AccessTier.Free)
            "subscriber" -> subscription.setDebugOverride(AccessTier.Subscriber)
            "real" -> subscription.setDebugOverride(null)
        }
        if (intent.hasExtra(EXTRA_DEBUG_PLANS)) {
            subscription.debugSamplePlans = intent.getBooleanExtra(EXTRA_DEBUG_PLANS, false)
        }
        // 예시 완주 기록 5건 (값은 디비전 raw, 예: menOpenSingle).
        HyroxDivision.fromRaw(intent.getStringExtra(EXTRA_DEBUG_SEED) ?: "")?.let { division ->
            lifecycleScope.launch(Dispatchers.IO) {
                DebugSeeder.races(division, System.currentTimeMillis()).forEach { workouts.save(it) }
            }
        }
    }

    /**
     * iOS `sceneDidBecomeActive` 에 해당한다. CIQ 메시지 채널은 꺼져 있는 워치 앱을 위해 쌓아
     * 두지 않으므로, 워치 앱이 닫혀 있을 때 보낸 hello 는 사라진다. 폰 앱이 앞으로 돌아온
     * 때가 사용자가 워치 앱을 여는 때와 가장 가까워서 여기서 다시 보낸다.
     */
    override fun onResume() {
        super.onResume()
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "0.0.0"
        garminBridge.sendHello(versionName)
    }

    private companion object {
        const val EXTRA_DEBUG_TIER = "debug_tier"
        const val EXTRA_DEBUG_PLANS = "debug_plans"
        const val EXTRA_DEBUG_SEED = "debug_seed"
    }
}

/**
 * 홈 하나를 뿌리로 두고 나머지를 그 위에 쌓는다 (iOS 와 같다 — 설정도 홈의 링크 줄에서 들어간다).
 * 구독이 필요한 화면은 여기서 한 번 걸러 페이월로 보낸다.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HyroxRootNav(subscription: SubscriptionRepository) {
    val navController = rememberNavController()

    fun openPaywall(feature: PremiumFeature?) = navController.navigateOnce(Route.paywall(feature?.raw))

    /** 구독자면 `route` 로, 아니면 그 기능을 맨 위에 올린 페이월로. */
    fun openPremium(feature: PremiumFeature, route: String) {
        if (subscription.gate.allows(feature)) navController.navigateOnce(route) else openPaywall(feature)
    }

    val pushIn: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(tween(260)) { w -> w } }
    val pushOut: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(tween(260)) { w -> -w / 4 } }
    val popIn: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(tween(260)) { w -> -w / 4 } }
    val popOut: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(tween(260)) { w -> w } }

    NavHost(
        navController = navController,
        startDestination = Route.HOME,
        enterTransition = pushIn,
        exitTransition = pushOut,
        popEnterTransition = popIn,
        popExitTransition = popOut,
        // 테스트 태그를 리소스 ID 로 내보낸다 — UI 자동화(uiautomator)가 화면 요소를 이름으로 찾는다.
        modifier = Modifier.fillMaxSize().background(HyroxColors.Background).semantics { testTagsAsResourceId = true },
    ) {
        composable(Route.HOME) {
            HomeRoute(
                navigation = HomeNavigation(
                    onOpenDetail = { navController.navigateOnce(Route.templateDetail(it)) },
                    onStart = { navController.navigateOnce(Route.activeWorkout(it)) },
                    onOpenGoal = { navController.navigateOnce(Route.goalSetup(it)) },
                    onOpenBuilder = { navController.navigateOnce(Route.BUILDER) },
                    onOpenHistory = { navController.navigateOnce(Route.HISTORY) },
                    onOpenLevel = { openPremium(PremiumFeature.LevelAssessment, Route.level()) },
                    onOpenRaceArchive = { navController.navigateOnce(Route.RACE_ARCHIVE) },
                    onOpenTrainingPlan = { openPremium(PremiumFeature.TrainingPlan, Route.TRAINING_PLAN) },
                    onOpenTeamStrategy = { openPremium(PremiumFeature.TeamStrategy, Route.teamStrategy(it)) },
                    onOpenSettings = { navController.navigateOnce(Route.SETTINGS) },
                    onOpenPaywall = ::openPaywall,
                ),
            )
        }
        composable(Route.SETTINGS) {
            SettingsRoute(
                onBack = { navController.popBackStack() },
                onOpenPaywall = { openPaywall(null) },
            )
        }
        composable(
            route = Route.TEMPLATE_DETAIL,
            arguments = listOf(navArgument("templateKey") { type = NavType.StringType }),
        ) { entry ->
            val key = entry.arguments?.getString("templateKey") ?: return@composable
            TemplateDetailRoute(
                routeKey = key,
                onBack = { navController.popBackStack() },
                onStart = { navController.navigateOnce(Route.activeWorkout(it)) },
                onOpenGoal = { navController.navigateOnce(Route.goalSetup(it)) },
            )
        }
        composable(Route.BUILDER) {
            BuilderRoute(
                onBack = { navController.popBackStack() },
                onOpenPaywall = { openPaywall(PremiumFeature.UnlimitedTemplates) },
            )
        }
        composable(Route.HISTORY) {
            HistoryRoute(
                onBack = { navController.popBackStack() },
                onOpenSummary = { navController.navigateOnce(Route.summary(it)) },
                onOpenPaywall = { openPaywall(PremiumFeature.UnlimitedHistory) },
            )
        }
        composable(
            route = Route.ACTIVE_WORKOUT,
            arguments = listOf(navArgument("templateKey") { type = NavType.StringType }),
        ) { entry ->
            val key = entry.arguments?.getString("templateKey") ?: return@composable
            ActiveWorkoutRoute(
                templateKey = key,
                onFinished = { workoutId ->
                    // 운동 화면을 걷어 내고, 저장된 기록이 있으면 요약을 그 자리에 올린다.
                    navController.popBackStack(Route.HOME, inclusive = false)
                    if (workoutId != null) navController.navigate(Route.summary(workoutId))
                },
            )
        }
        composable(
            route = Route.GOAL_SETUP,
            arguments = listOf(navArgument("templateKey") { type = NavType.StringType }),
        ) { entry ->
            val key = entry.arguments?.getString("templateKey") ?: return@composable
            GoalSetupRoute(templateId = key, onBack = { navController.popBackStack() })
        }
        composable(
            route = Route.SUMMARY,
            arguments = listOf(navArgument("workoutId") { type = NavType.StringType }),
        ) { entry ->
            val workoutId = entry.arguments?.getString("workoutId") ?: return@composable
            SummaryRoute(
                workoutId = workoutId,
                onBack = { navController.popBackStack() },
                onOpenLevel = { openPremium(PremiumFeature.LevelAssessment, Route.level(workoutId = it)) },
                onOpenPaywall = ::openPaywall,
            )
        }
        composable(
            route = Route.PAYWALL,
            arguments = listOf(navArgument("feature") { type = NavType.StringType; nullable = true }),
            // 페이월은 아래에서 올라오는 모달처럼 보인다.
            enterTransition = { slideInVertically(tween(280)) { h -> h } },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { slideOutVertically(tween(240)) { h -> h } },
        ) { entry ->
            PaywallRoute(
                triggerRaw = entry.arguments?.getString("feature"),
                onClose = {
                    // 구독 확인과 닫기 버튼이 겹쳐도 한 번만 걷어 낸다.
                    if (navController.currentDestination?.route == Route.PAYWALL) navController.popBackStack()
                },
            )
        }
        composable(
            route = Route.LEVEL,
            arguments = listOf(
                navArgument("workoutId") { type = NavType.StringType; nullable = true },
                navArgument("raceId") { type = NavType.StringType; nullable = true },
            ),
        ) { entry ->
            LevelRoute(
                workoutId = entry.arguments?.getString("workoutId"),
                raceId = entry.arguments?.getString("raceId"),
                onBack = { navController.popBackStack() },
            )
        }
        composable(Route.RACE_ARCHIVE) {
            RaceArchiveRoute(
                onBack = { navController.popBackStack() },
                onOpenEditor = { navController.navigateOnce(Route.raceEditor(it)) },
                onOpenPaywall = ::openPaywall,
            )
        }
        composable(
            route = Route.RACE_EDITOR,
            arguments = listOf(navArgument("resultId") { type = NavType.StringType; nullable = true }),
        ) { entry ->
            RaceEditorRoute(
                resultId = entry.arguments?.getString("resultId"),
                onBack = { navController.popBackStack() },
                onShowLevel = { raceId ->
                    // 저장은 끝났다. 편집 화면을 걷고 수준(또는 페이월)을 올린다.
                    navController.popBackStack()
                    openPremium(PremiumFeature.LevelAssessment, Route.level(raceId = raceId))
                },
            )
        }
        composable(Route.TRAINING_PLAN) {
            TrainingPlanRoute(
                onBack = { navController.popBackStack() },
                onOpenTemplate = { navController.navigateOnce(Route.templateDetail(it)) },
            )
        }
        composable(
            route = Route.TEAM_STRATEGY,
            arguments = listOf(navArgument("division") { type = NavType.StringType; nullable = true }),
        ) { entry ->
            TeamStrategyRoute(
                divisionRaw = entry.arguments?.getString("division"),
                onBack = { navController.popBackStack() },
            )
        }
    }
}

/** 같은 화면이 두 번 쌓이지 않게 한다 (빠른 두 번 탭). */
private fun NavHostController.navigateOnce(route: String) {
    navigate(route) { launchSingleTop = true }
}
