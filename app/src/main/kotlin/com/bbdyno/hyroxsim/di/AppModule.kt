package com.bbdyno.hyroxsim.di

import android.content.Context
import android.content.pm.ApplicationInfo
import com.bbdyno.hyroxsim.core.billing.BillingGateway
import com.bbdyno.hyroxsim.core.billing.PlayBillingGateway
import com.bbdyno.hyroxsim.core.billing.PrefsTierCache
import com.bbdyno.hyroxsim.core.billing.SubscriptionRepository
import com.bbdyno.hyroxsim.core.pacedata.PaceDataRepository
import com.bbdyno.hyroxsim.core.pacedata.PrefsPaceDataRefreshLog
import com.bbdyno.hyroxsim.core.pacedata.UrlConnectionPaceDataHttpClient
import com.bbdyno.hyroxsim.core.persistence.ProfileStore
import com.bbdyno.hyroxsim.core.persistence.RaceResultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import com.bbdyno.hyroxsim.core.domain.PacePlanner
import com.bbdyno.hyroxsim.core.domain.WearSyncBridge
import com.bbdyno.hyroxsim.core.persistence.HyroxDatabase
import com.bbdyno.hyroxsim.core.persistence.WorkoutCheckpointStore
import com.bbdyno.hyroxsim.core.persistence.dao.GoalDao
import com.bbdyno.hyroxsim.core.persistence.dao.TemplateDao
import com.bbdyno.hyroxsim.core.persistence.dao.WorkoutDao
import com.bbdyno.hyroxsim.core.persistence.repository.GoalRepository
import com.bbdyno.hyroxsim.core.persistence.repository.TemplateRepository
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutRepository
import com.bbdyno.hyroxsim.sync.GarminPairingCoordinator
import com.bbdyno.hyroxsim.sync.PhoneWearSyncManager
import com.bbdyno.hyroxsim.sync.garmin.GarminBridge
import com.bbdyno.hyroxsim.sync.garmin.GarminGoalSyncService
import com.bbdyno.hyroxsim.sync.garmin.GarminImportService
import com.bbdyno.hyroxsim.sync.garmin.GarminTemplateSyncService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): HyroxDatabase =
        HyroxDatabase.create(context)

    @Provides
    fun provideWorkoutDao(db: HyroxDatabase): WorkoutDao = db.workoutDao()

    @Provides
    fun provideTemplateDao(db: HyroxDatabase): TemplateDao = db.templateDao()

    @Provides
    fun provideGoalDao(db: HyroxDatabase): GoalDao = db.goalDao()

    @Provides
    @Singleton
    fun provideCheckpointStore(@ApplicationContext context: Context): WorkoutCheckpointStore =
        WorkoutCheckpointStore(context)

    @Provides
    @Singleton
    fun provideWorkoutRepository(dao: WorkoutDao): WorkoutRepository = WorkoutRepository(dao)

    @Provides
    @Singleton
    fun provideTemplateRepository(dao: TemplateDao): TemplateRepository = TemplateRepository(dao)

    @Provides
    @Singleton
    fun provideGoalRepository(dao: GoalDao): GoalRepository = GoalRepository(dao)

    @Provides
    @Singleton
    fun provideGarminBridge(@ApplicationContext context: Context): GarminBridge =
        GarminBridge.provide(context)

    @Provides
    @Singleton
    fun provideGarminTemplateSyncService(bridge: GarminBridge): GarminTemplateSyncService =
        GarminTemplateSyncService(bridge)

    @Provides
    @Singleton
    fun provideGarminGoalSyncService(bridge: GarminBridge): GarminGoalSyncService =
        GarminGoalSyncService(bridge)

    @Provides
    @Singleton
    fun provideGarminImportService(
        bridge: GarminBridge,
        workouts: WorkoutRepository,
    ): GarminImportService = GarminImportService(
        bridge = bridge,
        onImport = { workout -> workouts.save(workout) },
    )

    @Provides
    @Singleton
    fun providePacePlanner(): PacePlanner = PacePlanner.loadBundled()

    /** 앱 수명 동안 도는 작업용 스코프 (구독 확인, 기록 표 갱신). */
    @Provides
    @Singleton
    fun provideAppScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideBillingGateway(@ApplicationContext context: Context): BillingGateway = PlayBillingGateway(context)

    @Provides
    @Singleton
    fun provideSubscriptionRepository(
        @ApplicationContext context: Context,
        gateway: BillingGateway,
        scope: CoroutineScope,
    ): SubscriptionRepository = SubscriptionRepository(
        gateway = gateway,
        cache = PrefsTierCache(context),
        scope = scope,
        // 등급 강제는 디버그 빌드에서만 듣는다.
        debugOverridesEnabled = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
    )

    @Provides
    @Singleton
    fun providePaceDataRepository(@ApplicationContext context: Context): PaceDataRepository = PaceDataRepository(
        cacheDirectory = File(context.filesDir, "pace-data"),
        http = UrlConnectionPaceDataHttpClient(),
        log = PrefsPaceDataRefreshLog(context),
    )

    @Provides
    @Singleton
    fun provideRaceResultStore(@ApplicationContext context: Context): RaceResultStore = RaceResultStore(context)

    @Provides
    @Singleton
    fun provideProfileStore(@ApplicationContext context: Context): ProfileStore = ProfileStore(context)

    @Provides
    @Singleton
    fun provideGarminPairingCoordinator(
        bridge: GarminBridge,
        templates: TemplateRepository,
        goals: GoalRepository,
        templateSync: GarminTemplateSyncService,
        goalSync: GarminGoalSyncService,
    ): GarminPairingCoordinator = GarminPairingCoordinator(
        bridge = bridge,
        templateRepo = templates,
        goalRepo = goals,
        templateSync = templateSync,
        goalSync = goalSync,
    )

    @Provides
    @Singleton
    fun provideWearSyncBridge(
        @ApplicationContext context: Context,
        templates: TemplateRepository,
        goals: GoalRepository,
        profileStore: ProfileStore,
    ): WearSyncBridge = PhoneWearSyncManager(
        context = context,
        templateRepo = templates,
        goalRepo = goals,
        profileStore = profileStore,
    )
}
