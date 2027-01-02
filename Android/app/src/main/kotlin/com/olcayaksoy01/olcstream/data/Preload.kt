package com.olcayaksoy01.olcstream.data

import kotlin.concurrent.thread

/**
 * Eski Android bazı sınıfları kurulumda doğrulayamaz, ilk kullanıldıkları anda doğrular. Zayıf televizyonda bu, açılışın ilk karesini
 * 0,4 saniye bekletiyordu. Aynı iş burada, ekran kurulmadan önce arka planda yapılır. Bulunamayan sınıf atlanır.
 *
 * Yalnızca başlangıcı başka sınıfa dayanmayanlar eklenir: okhttp'nin Platform sınıfı sırasından önce açılınca uygulama kapanıyordu.
 */
object Preload {
    fun start() {
        // Android 10 ve sonrası bunları kurulumda doğrular.
        if (android.os.Build.VERSION.SDK_INT > 28) return
        thread(name = "hazirlik", priority = Thread.NORM_PRIORITY) {
            // Sıra, açılışta gerekme sırasıdır. Adlar tek tek yazılır: küçültme ancak böyle yeni adlarını koyar.
            val all = ArrayList<Class<*>>()
            load { all += Class.forName("androidx.activity.ComponentActivity") }
            load { all += Class.forName("com.olcayaksoy01.olcstream.MainActivity") }
            load { all += Class.forName("androidx.compose.ui.platform.AndroidComposeView") }
            load { all += Class.forName("com.olcayaksoy01.olcstream.data.Notifier") }
            load { all += Class.forName("androidx.compose.ui.graphics.AndroidBlendMode_androidKt") }
            load { all += Class.forName("com.olcayaksoy01.olcstream.ui.LookScreensKt") }
            load { all += Class.forName("androidx.compose.ui.graphics.layer.GraphicsLayerV23") }
            load { all += Class.forName("androidx.compose.ui.graphics.BlendModeColorFilter") }
            load { all += Class.forName("androidx.compose.ui.input.pointer.MotionEventAdapter") }
            load { all += Class.forName("androidx.core.graphics.TypefaceCompat") }
            // İlk video açılırken gerekenler.
            load { all += Class.forName("androidx.media3.common.util.Util") }
            load { all += Class.forName("androidx.media3.exoplayer.mediacodec.MediaCodecUtil") }
            load { all += Class.forName("androidx.media3.exoplayer.audio.DefaultAudioSink") }
            load { all += Class.forName("androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider") }
            load { all += Class.forName("androidx.media3.exoplayer.audio.AudioTrackAudioOutput") }
            load { all += Class.forName("androidx.media3.datasource.DataSpec") }
            load { all += Class.forName("androidx.media3.exoplayer.video.MediaCodecVideoRenderer") }
            // Radyo sekmesine girince gerekenler.
            load { all += Class.forName("androidx.activity.result.IntentSenderRequest") }
            load { all += Class.forName("androidx.media3.session.MediaSessionService") }
            load { all += Class.forName("com.olcayaksoy01.olcstream.player.RadioService") }
            // Yukarıdaki çağrıları küçültme yalnızca sınıfın kendisine çevirir, hazırlamayı atar. Asıl iş budur.
            for (one in all) load { Class.forName(one.name, true, one.classLoader) }
        }
    }

    private inline fun load(one: () -> Unit) { try { one() } catch (_: ReflectiveOperationException) {} catch (_: LinkageError) {} }
}
