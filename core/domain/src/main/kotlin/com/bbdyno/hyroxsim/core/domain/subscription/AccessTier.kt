package com.bbdyno.hyroxsim.core.domain.subscription

/**
 * 사용자가 앱에서 쓸 수 있는 범위.
 *
 * iOS 에는 유료 앱 시절 구매자(`legacyBuyer`)가 있지만 안드로이드 앱은 유료로 나간 적이
 * 없어서 무료 / 구독 두 가지뿐이다.
 */
enum class AccessTier(val raw: String) {
    /** 일부 기능과 개수에 제한이 있다. */
    Free("free"),

    /** 구독 중. */
    Subscriber("subscriber");

    val isUnlocked: Boolean get() = this != Free

    companion object {
        fun fromRaw(raw: String?): AccessTier? = entries.firstOrNull { it.raw == raw }
    }
}

/** 구독해야 열리는 기능. 페이월이 "무엇 때문에 떴는지" 보여 줄 때도 쓴다. raw 값은 iOS 와 같다. */
enum class PremiumFeature(val raw: String) {
    UnlimitedHistory("unlimitedHistory"),
    UnlimitedTemplates("unlimitedTemplates"),
    AllTrainingSessions("allTrainingSessions"),
    LevelAssessment("levelAssessment"),
    WeaknessDiagnosis("weaknessDiagnosis"),
    FinishPrediction("finishPrediction"),
    TeamStrategy("teamStrategy"),
    TrainingPlan("trainingPlan"),
    RaceArchive("raceArchive"),
    ResultScan("resultScan"),
    ShareTemplates("shareTemplates"),
    SeasonReport("seasonReport"),
    CloudBackup("cloudBackup"),
    AiCoach("aiCoach"),
    VoiceGuide("voiceGuide");

    companion object {
        fun fromRaw(raw: String?): PremiumFeature? = entries.firstOrNull { it.raw == raw }
    }
}

/**
 * 무료 범위의 개수 제한과 기능 잠금을 한곳에서 판단한다.
 *
 * 화면마다 `tier == Free` 를 직접 비교하지 않고 이 타입에 묻는다. 제한 수치가 여기에만
 * 있어야 페이월 문구·스토어 설명·실제 동작이 어긋나지 않는다.
 */
data class FeatureGate(val tier: AccessTier) {

    @Suppress("UNUSED_PARAMETER")
    fun allows(feature: PremiumFeature): Boolean = tier.isUnlocked

    /** 기록 목록에서 최신순 `index` 번째 기록을 열어 볼 수 있는가. 기록 자체는 계속 저장된다. */
    fun canOpenHistory(index: Int): Boolean = tier.isUnlocked || index < FREE_HISTORY_LIMIT

    fun visibleHistoryCount(total: Int): Int =
        if (tier.isUnlocked) total else minOf(total, FREE_HISTORY_LIMIT)

    /** 커스텀 템플릿을 하나 더 만들 수 있는가. */
    fun canCreateCustomTemplate(existingCount: Int): Boolean =
        tier.isUnlocked || existingCount < FREE_CUSTOM_TEMPLATE_LIMIT

    /** 훈련 세션 목록에서 `index` 번째를 시작할 수 있는가. */
    fun canStartTrainingSession(index: Int): Boolean =
        tier.isUnlocked || index < FREE_TRAINING_SESSION_LIMIT

    fun canAddRaceResult(existingCount: Int): Boolean =
        tier.isUnlocked || existingCount < FREE_RACE_ARCHIVE_LIMIT

    fun canUseShareTemplate(index: Int): Boolean =
        tier.isUnlocked || index < FREE_SHARE_TEMPLATE_LIMIT

    companion object {
        const val FREE_HISTORY_LIMIT = 5
        const val FREE_CUSTOM_TEMPLATE_LIMIT = 1
        const val FREE_TRAINING_SESSION_LIMIT = 1
        const val FREE_RACE_ARCHIVE_LIMIT = 1
        const val FREE_SHARE_TEMPLATE_LIMIT = 1
    }
}
