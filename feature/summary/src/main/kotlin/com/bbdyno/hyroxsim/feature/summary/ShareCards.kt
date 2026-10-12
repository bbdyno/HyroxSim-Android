package com.bbdyno.hyroxsim.feature.summary

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.FileProvider
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.share.ShareCardData
import com.bbdyno.hyroxsim.core.domain.share.ShareCardLabels
import com.bbdyno.hyroxsim.core.domain.share.ShareTemplate
import com.bbdyno.hyroxsim.core.domain.share.SummaryShareCardContent
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * 공유 이미지를 다른 앱에 넘겨 주는 창구. `cacheDir/share/` 아래 파일만 내보낸다.
 * 다른 모듈의 `FileProvider` 와 매니페스트에서 부딪히지 않게 이름을 따로 둔다.
 */
class ShareFileProvider : FileProvider()

/** 그려서 파일로 저장해 둔 공유 이미지 한 장. */
class ShareCard(
    val template: ShareTemplate,
    /** 실제로 공유되는 PNG (정해진 픽셀 크기 그대로). */
    val file: File,
    /** 고르는 화면에 보여 줄 줄인 그림. */
    val preview: Bitmap,
)

object ShareCards {

    private const val LOG_TAG = "ShareCard"
    private const val DIRECTORY = "share"
    private const val PREVIEW_WIDTH = 480

    private fun authority(context: Context) = "${context.packageName}.share"

    /**
     * 세 레이아웃을 모두 그려 `cacheDir/share/` 에 PNG 로 저장한다. 오래 걸리므로 메인 스레드 밖에서 부른다.
     * 이전에 만든 이미지는 지운다 — 캐시에 마지막 한 벌만 남는다.
     */
    fun renderAll(context: Context, workout: CompletedWorkout, topPercent: Double?): List<ShareCard> {
        val labels = ShareCardLabels(
            running = context.getString(R.string.share_running),
            topFormat = context.getString(R.string.share_top_format),
            goalFormat = context.getString(R.string.share_goal_format),
        )
        val finished = Date(workout.finishedAtEpochMs)
        val renderer = ShareCardRenderer(
            data = ShareCardData.from(
                workout, topPercent,
                dateText = DateFormat.getDateInstance(DateFormat.MEDIUM).format(finished),
                labels = labels,
            ),
            classic = SummaryShareCardContent.from(
                workout,
                dateText = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(finished),
                labels = labels,
            ),
            strings = ShareCardStrings(
                finish = context.getString(R.string.share_finish),
                vsGoal = context.getString(R.string.summary_vs_goal),
                tagline = context.getString(R.string.share_tagline),
            ),
        )

        val directory = File(context.cacheDir, DIRECTORY)
        directory.mkdirs()
        directory.listFiles()?.forEach { it.delete() }
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        // 받는 앱이 주소로 그림을 기억해 두는 일이 있어서 기록마다 파일 이름을 다르게 한다.
        val prefix = workout.id.filter { it.isLetterOrDigit() }.take(8).ifEmpty { "workout" }

        return ShareTemplate.entries.map { template ->
            val bitmap = renderer.render(template)
            val file = File(directory, "hyroxsim-$prefix-${template.id}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (debuggable) {
                Log.d(LOG_TAG, "layout=${template.id} size=${bitmap.width}x${bitmap.height} file=${file.absolutePath}")
            }
            val preview = Bitmap.createScaledBitmap(
                bitmap, PREVIEW_WIDTH, PREVIEW_WIDTH * bitmap.height / bitmap.width, true,
            )
            if (preview !== bitmap) bitmap.recycle()
            ShareCard(template, file, preview)
        }
    }

    /**
     * 이미지를 공유 시트로 넘긴다. iOS 와 같이 글자 요약도 같이 붙인다.
     * @return 공유 시트를 띄웠으면 true.
     */
    fun share(context: Context, card: ShareCard, text: String, chooserTitle: String): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, authority(context), card.file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            // 공유 시트가 미리보기를 그리려면 주소가 ClipData 에도 있어야 한다.
            clipData = ClipData.newRawUri(chooserTitle, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }.isSuccess
}
