package com.example.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.SystemClock
import kotlin.random.Random

/** Short sounds of the sword and its hits. One voice pool, everything loaded up front. */
class CombatSounds(context: Context) {

    private class Cue(val files: List<String>, val volume: Float, val gapMs: Long, val spread: Float = 0.06f, val alternate: Boolean = false) {
        var lastMs = 0L
        var next = 0
    }

    private val cues = mapOf(
        "corte" to Cue(listOf("ataque1.mp3", "ataque2.mp3"), 0.85f, 45, 0.03f, alternate = true),
        "corte2" to Cue(listOf("ataque2.mp3", "ataque1.mp3"), 0.85f, 45, 0.03f, alternate = true),
        "corte3" to Cue(listOf("poder.mp3"), 0.95f, 120, 0.02f),
        "pesado" to Cue(listOf("pesado"), 0.70f, 80),
        "acerto" to Cue(listOf("acerto0", "acerto1", "acerto2"), 0.62f, 38, 0.10f),
        "forte" to Cue(listOf("forte0", "forte1"), 0.85f, 70),
        "pancada" to Cue(listOf("pancada"), 0.80f, 120),
        "raio" to Cue(listOf("poder.mp3"), 0.90f, 200, 0.02f),
        "trovao" to Cue(listOf("poder.mp3"), 1.0f, 300, 0.02f),
        "final" to Cue(listOf("final"), 0.90f, 400, 0f),
        "cinza" to Cue(listOf("cinza"), 0.50f, 90),
        "aparo" to Cue(listOf("aparo"), 0.90f, 100, 0.03f),
        "bloqueio" to Cue(listOf("bloqueio"), 0.70f, 100),
        "dano" to Cue(listOf("dano"), 0.70f, 150),
        "golpe_errante" to Cue(listOf("golpe_errante"), 0.55f, 60, 0.12f),
        "flecha" to Cue(listOf("flecha"), 0.55f, 60, 0.08f),
        "garra" to Cue(listOf("garra"), 0.80f, 120, 0.05f),
        "coluna" to Cue(listOf("coluna"), 0.70f, 90, 0.08f),
        "aviso" to Cue(listOf("aviso"), 0.32f, 60, 0.04f),
        "acende" to Cue(listOf("acende"), 0.75f, 500, 0f),
        "trovoada" to Cue(listOf("trovoada0", "trovoada1"), 0.55f, 2500, 0.10f)
    )

    private val pool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val ids: Map<String, Int> = cues.values.flatMap { it.files }.distinct().mapNotNull { file ->
        // A sound that fails to load only stays silent; the fight goes on
        runCatching { context.assets.openFd(if (file.contains('.')) "sons/$file" else "sons/$file.wav").use { pool.load(it, 1) } }.getOrNull()?.let { file to it }
    }.toMap()

    fun play(name: String) {
        val cue = cues[name] ?: return
        val now = SystemClock.uptimeMillis()
        if (now - cue.lastMs < cue.gapMs) return
        cue.lastMs = now
        val file = if (cue.alternate) cue.files[cue.next++ % cue.files.size]
            else cue.files[Random.nextInt(cue.files.size)]
        val id = ids[file] ?: return
        val rate = 1f + (Random.nextFloat() * 2f - 1f) * cue.spread
        pool.play(id, cue.volume, cue.volume, 1, 0, rate)
    }

    // Chuva ambiente do video de Johnny, em loop baixo enquanto a tela chuvosa vive.
    // Sem o arquivo ainda, fica silencioso; o jogo segue normal.
    // Loop longo sem emenda (30s, volume constante): o loop curto antigo
    // picotava a cada 1,8s. Sem o arquivo novo ainda, usa o antigo.
    private val chuva: MediaPlayer? = runCatching {
        MediaPlayer().apply {
            val arquivo = try {
                context.assets.openFd("sons/chuva-constante.mp3")
            } catch (e: Exception) {
                context.assets.openFd("sons/chuva.mp3")
            }
            arquivo.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            isLooping = true
            setVolume(0.28f, 0.28f)
            setOnPreparedListener { it.start() }
            prepareAsync()
        }
    }.getOrNull()

    fun release() {
        runCatching { chuva?.stop() }
        chuva?.release()
        pool.release()
    }
}
