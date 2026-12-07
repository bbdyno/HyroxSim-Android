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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxTheme
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.WearSyncBridge
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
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
import com.bbdyno.hyroxsim.feature.venuesim.VenueSimulationScreen
import com.bbdyno.hyroxsim.nav.Route
import com.bbdyno.hyroxsim.sync.garmin.GarminBridge
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var garminBridge: GarminBridge
    @Inject lateinit var wearSyncBridge: WearSyncBridge
    @Inject lateinit var subscription: SubscriptionRepository
    @Inject lateinit var workouts: WorkoutRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bar = SystemBarStyle.dark(0xFF090A0F.toInt())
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
        HyroxDivision.fromRaw(intent.getStringExtra(EXTRA_DEBUG_SEED) ?: "")?.let { division ->
            lifecycleScope.launch(Dispatchers.IO) {
                DebugSeeder.races(division, System.currentTimeMillis()).forEach { workouts.save(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "0.0.0"
        garminBridge.sendHello(versionName)
        wearSyncBridge.refreshStatus()
        wearSyncBridge.pushSyncState()
    }

    private companion object {
        const val EXTRA_DEBUG_TIER = "debug_tier"
        const val EXTRA_DEBUG_PLANS = "debug_plans"
        const val EXTRA_DEBUG_SEED = "debug_seed"
    }
}

private data class BottomTab(
    val routePattern: String,
    val targetRoute: String,
    val labelRes: Int,
    val icon: ImageVector,
    val tag: String,
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HyroxRootNav(subscription: SubscriptionRepository) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val replayWorkoutId = backStackEntry?.arguments?.getString("workoutId")

    val tabs = listOf(
        BottomTab(Route.HOME, Route.HOME, R.string.nav_home, Icons.Rounded.Home, "tab_home"),
        BottomTab(Route.ARENA, Route.arena(), R.string.nav_arena, Icons.Rounded.Map, "tab_arena"),
        BottomTab(Route.HISTORY, Route.HISTORY, R.string.nav_history, Icons.Rounded.History, "tab_history"),
        BottomTab(Route.SETTINGS, Route.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, "tab_settings"),
    )

    val showBottomBar = currentRoute in setOf(Route.HOME, Route.HISTORY, Route.SETTINGS) ||
        (currentRoute == Route.ARENA && replayWorkoutId == null)

    fun switchTab(target: String) {
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openPaywall(feature: PremiumFeature?) = navController.navigateOnce(Route.paywall(feature?.raw))

    fun openPremium(feature: PremiumFeature, route: String) {
        if (subscription.gate.allows(feature)) navController.navigateOnce(route) else openPaywall(feature)
    }

    val pushIn: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(tween(240)) { w -> w } }
    val pushOut: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(tween(240)) { w -> -w / 4 } }
    val popIn: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(tween(240)) { w -> -w / 4 } }
    val popOut: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(tween(240)) { w -> w } }

    Scaffold(
        containerColor = HyroxColors.Background,
        bottomBar = {
            if (showBottomBar) {
                ApexBottomBar(
                    tabs = tabs,
                    currentRoute = currentRoute,
                    onSelect = { tab -> switchTab(tab.targetRoute) },
                )
            }
        },
        modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Route.HOME,
            enterTransition = pushIn,
            exitTransition = pushOut,
            popEnterTransition = popIn,
            popExitTransition = popOut,
            modifier = Modifier
                .fillMaxSize()
                .background(HyroxColors.Background)
                .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp),
        ) {
            composable(
                route = Route.HOME,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
            ) {
                HomeRoute(
                    navigation = HomeNavigation(
                        onOpenDetail = { navController.navigateOnce(Route.templateDetail(it)) },
                        onStart = { navController.navigateOnce(Route.activeWorkout(it)) },
                        onOpenGoal = { navController.navigateOnce(Route.goalSetup(it)) },
                        onOpenBuilder = { navController.navigateOnce(Route.BUILDER) },
                        onOpenHistory = { switchTab(Route.HISTORY) },
                        onOpenLevel = { openPremium(PremiumFeature.LevelAssessment, Route.level()) },
                        onOpenRaceArchive = { navController.navigateOnce(Route.RACE_ARCHIVE) },
                        onOpenTrainingPlan = { openPremium(PremiumFeature.TrainingPlan, Route.TRAINING_PLAN) },
                        onOpenTeamStrategy = { openPremium(PremiumFeature.TeamStrategy, Route.teamStrategy(it)) },
                        onOpenSettings = { switchTab(Route.SETTINGS) },
                        onOpenPaywall = ::openPaywall,
                        onOpenArena = { switchTab(Route.arena()) },
                    ),
                )
            }
            composable(
                route = Route.ARENA,
                arguments = listOf(
                    navArgument("venueId") { type = NavType.StringType; nullable = true },
                    navArgument("workoutId") { type = NavType.StringType; nullable = true },
                ),
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
            ) { entry ->
                val venueId = entry.arguments?.getString("venueId")
                val workoutId = entry.arguments?.getString("workoutId")
                VenueSimulationScreen(
                    venueId = venueId,
                    workoutId = workoutId,
                    onBack = if (workoutId != null) ({ navController.popBackStack() }) else null,
                )
            }
            composable(
                route = Route.SETTINGS,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
            ) {
                SettingsRoute(
                    onBack = null,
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
            composable(
                route = Route.HISTORY,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
            ) {
                HistoryRoute(
                    onBack = null,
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
                    onOpenArenaReplay = { navController.navigateOnce(Route.arena(workoutId = it)) },
                    onOpenPaywall = ::openPaywall,
                )
            }
            composable(
                route = Route.PAYWALL,
                arguments = listOf(navArgument("feature") { type = NavType.StringType; nullable = true }),
                enterTransition = { slideInVertically(tween(280)) { h -> h } },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { slideOutVertically(tween(240)) { h -> h } },
            ) { entry ->
                PaywallRoute(
                    triggerRaw = entry.arguments?.getString("feature"),
                    onClose = {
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
}

@Composable
private fun ApexBottomBar(
    tabs: List<BottomTab>,
    currentRoute: String?,
    onSelect: (BottomTab) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(HyroxColors.Background)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        val shape = RoundedCornerShape(24.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(HyroxColors.Surface, shape)
                .border(0.5.dp, HyroxColors.CardRim, shape)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = currentRoute == tab.routePattern
                val pillShape = RoundedCornerShape(18.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(if (selected) HyroxColors.Accent.copy(alpha = 0.14f) else Color.Transparent, pillShape)
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .padding(vertical = 6.dp)
                        .testTag(tab.tag),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = stringResource(tab.labelRes),
                        tint = if (selected) HyroxColors.Accent else HyroxColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(tab.labelRes),
                        style = HyroxType.caption(9, 0.5, FontWeight.Bold),
                        color = if (selected) HyroxColors.Accent else HyroxColors.TextSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun NavHostController.navigateOnce(route: String) {
    navigate(route) { launchSingleTop = true }
}
