package com.watchfield.wear.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/**
 * Low-latency SoundPool player for original God Field / Dogfield SFX in assets/audio/.
 * Safe in Robolectric/JVM unit tests (all SoundPool calls are guarded with runCatching).
 */
class WatchSoundPlayer(private val context: Context) {
    private val soundPool: SoundPool? = runCatching {
        SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
    }.getOrNull()

    private val soundIds = mutableMapOf<String, Int>()
    private val loadedIds = mutableSetOf<Int>()
    private val pendingPlay = mutableSetOf<Int>()

    init {
        soundPool?.setOnLoadCompleteListener { pool, sampleId, status ->
            if (status == 0) {
                loadedIds.add(sampleId)
                if (pendingPlay.remove(sampleId)) {
                    runCatching { pool.play(sampleId, 0.85f, 0.85f, 1, 0, 1f) }
                }
            } else {
                pendingPlay.remove(sampleId)
            }
        }
        preloadCore()
    }

    private fun preloadCore() {
        val core = listOf(
            "click",
            "select-item",
            "cancel-item",
            "command",
            "alert",
            "start-game",
            "start-turn",
            "turn-player",
            "hit",
            "miss",
            "deal-damage",
            "deal-dark-damage",
            "block",
            "reflect",
            "bounce",
            "safe",
            "poor",
            "pray",
            "exchange",
            "buy",
            "boost-hp",
            "boost-mp",
            "boost-cp",
            "add-curse",
            "remove-curses",
            "set-guardian",
            "phenomenon",
            "die",
            "win-game",
            "draw-game",
            "tiebreak",
            "time-gauge-alarm",
            "gift",
            "add-item",
            "revive",
            "use-no-items",
            "target-player",
        )
        core.forEach { loadSound(it) }
    }

    private fun loadSound(name: String): Int? {
        val pool = soundPool ?: return null
        soundIds[name]?.let { return it }
        val sampleId = runCatching {
            context.assets.openFd("audio/$name.mp3").use { afd ->
                pool.load(afd, 1)
            }
        }.getOrNull() ?: return null
        if (sampleId > 0) {
            soundIds[name] = sampleId
            return sampleId
        }
        return null
    }

    fun play(name: String) {
        val pool = soundPool ?: return
        val sampleId = loadSound(name) ?: return
        if (sampleId in loadedIds) {
            runCatching { pool.play(sampleId, 0.85f, 0.85f, 1, 0, 1f) }
        } else {
            pendingPlay.add(sampleId)
        }
    }

    fun release() {
        runCatching { soundPool?.release() }
        soundIds.clear()
        loadedIds.clear()
        pendingPlay.clear()
    }
}
