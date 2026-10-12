package com.bbdyno.hyroxsim.feature.racearchive

import android.content.Context
import android.net.Uri
import com.bbdyno.hyroxsim.core.domain.race.ParsedRaceResult
import com.bbdyno.hyroxsim.core.domain.race.RaceResultTextParser
import com.bbdyno.hyroxsim.core.domain.race.RecognizedTextAssembler
import com.bbdyno.hyroxsim.core.domain.race.RecognizedWord
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** 방금 읽어 낸 결과를 편집 화면으로 넘기는 자리. 편집 화면이 한 번 가져가면 비운다. */
@Singleton
class RaceScanDraft @Inject constructor() {
    @Volatile
    private var pending: ParsedRaceResult? = null

    fun put(result: ParsedRaceResult) {
        pending = result
    }

    fun take(): ParsedRaceResult? = pending.also { pending = null }
}

/**
 * 결과 화면 사진에서 구간 기록을 읽는다. 글자 인식은 기기 안에서만 한다 (ML Kit 번들 모델) —
 * 사진은 어디로도 보내지 않는다.
 */
@Singleton
class RaceResultScanner @Inject constructor() {

    /** @return 읽어 낸 값. 사진을 열 수 없거나 인식에 실패하면 null. */
    suspend fun scan(context: Context, uri: Uri): ParsedRaceResult? = withContext(Dispatchers.Default) {
        val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull() ?: return@withContext null
        val width = image.width.toDouble().takeIf { it > 0 } ?: return@withContext null
        val height = image.height.toDouble().takeIf { it > 0 } ?: return@withContext null

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val text = try {
            suspendCancellableCoroutine<Text?> { continuation ->
                recognizer.process(image)
                    .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                    .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
            }
        } finally {
            recognizer.close()
        } ?: return@withContext null

        val lines = text.textBlocks.flatMap { it.lines }.map { line ->
            line.elements.mapNotNull { element ->
                val box = element.boundingBox ?: return@mapNotNull null
                RecognizedWord(
                    text = element.text,
                    x = box.left / width,
                    y = box.top / height,
                    w = box.width() / width,
                    h = box.height() / height,
                )
            }
        }
        // 읽은 글자는 로그에 남기지 않는다 — 결과 화면에는 선수 이름이 있다.
        RaceResultTextParser.parse(RecognizedTextAssembler.lines(lines))
    }
}
