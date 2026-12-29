package com.cocytus.ttshw

import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

object OcrHelper {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val chineseRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    private val japaneseRecognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }
    private val koreanRecognizer by lazy {
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    }
    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognize(image: InputImage): String? = coroutineScope {
        val jobs = listOf(
            async { runCatching { latinRecognizer.process(image).await().text }.getOrDefault("") },
            async { runCatching { chineseRecognizer.process(image).await().text }.getOrDefault("") },
            async { runCatching { japaneseRecognizer.process(image).await().text }.getOrDefault("") },
            async { runCatching { koreanRecognizer.process(image).await().text }.getOrDefault("") },
            async { runCatching { devanagariRecognizer.process(image).await().text }.getOrDefault("") }
        )
        jobs.awaitAll()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .maxByOrNull { it.length }
    }
}
