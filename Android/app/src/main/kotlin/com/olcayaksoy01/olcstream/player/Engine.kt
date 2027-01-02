package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.tr

import android.widget.FrameLayout
import com.olcayaksoy01.olcstream.data.PlayOptions

enum class PictureFit(val title: String) {
    Fit(tr("Otomatik")), Crop(tr("Sığdır")), Stretch(tr("Uzat")), Square("4:3"), Wide("16:9"), Cinema("21:9");

    val next get() = entries[(ordinal + 1) % entries.size]
    /** Parmakları açıp kapatmak yalnızca ilk üçü arasında büyütüp küçültür. */
    fun zoomed(opens: Boolean) = entries[if (ordinal > 2) (if (opens) 1 else 0) else (ordinal + if (opens) 1 else -1).coerceIn(0, 2)]
}

data class Track(val id: String, val label: String, val isSelected: Boolean)

/** Yayının neden açılmadığı, sıradaki denemeyi belirler. */
enum class Failure {
    /** Oynatıcı bu biçimi açamıyor, yayın sağlam. Öteki oynatıcı denenir. */
    Format,
    /** Sunucu isteği geri çevirdi. Aynı hesabın öteki adresi denenir. */
    Refused,
    /** Sunucuya ulaşılamıyor. Öteki hesaba geçilir. */
    Unreachable,
    /** Görüntü cihazın video çipine büyük. İşlemciyle çözmek zayıf cihazın belleğini doldurur, başka oynatıcı denenmez. */
    TooBig,
}

/** Gömülü oynatıcılar. Bütün çağrılar ana iş parçacığından yapılır. */
interface Engine {
    interface Listener {
        fun onReady()
        fun onBuffering()
        fun onEnded()
        fun onFailed(failure: Failure)
        fun onTracksChanged()
        fun onPlayingChanged(isPlaying: Boolean)
    }

    val name: String
    /** Açık yayının görüntüsü bu cihazın çözemeyeceği kadar büyük (4K). Yalnızca açılmadıysa sorulur. */
    val isTooBig: Boolean get() = false
    /** Sıradaki açılışta geçerli olur. */
    var options: PlayOptions
    val position: Long
    val duration: Long
    /** "1920x1080", bilinmiyorsa boş. */
    val resolution: String
    /** Görüntüsü olması gereken yayının ilk karesi çizildi. Yalnızca sesi olan yayında da doğrudur. */
    val hasPicture: Boolean get() = true
    val audioTracks: List<Track>
    val textTracks: List<Track>

    fun open(url: String, startAt: Long, isLive: Boolean, agent: String)
    fun play()
    fun pause()
    fun seek(position: Long)
    /** Bağlantı kapanınca döner: hesabın tek bağlantı hakkı varsa yenisi ancak ondan sonra açılır. */
    suspend fun close()
    fun attach(container: FrameLayout)
    fun detach()
    fun selectAudio(id: String)
    /** `null` altyazıyı kapatır. */
    fun selectText(id: String?)
    fun setFit(fit: PictureFit)
    fun setSpeed(speed: Float)
    /** 0 ile 1 arası, yalnızca bu yayının sesi. */
    fun setVolume(volume: Float)
    /** Ekrana çizilen kare sayısı, oynatıcı bilmiyorsa boş. Duran duyuruyu takılan yayından ayırır. */
    val frames: Int? get() = null
    /** Kapatıldıktan sonra çağrılır, oynatıcı bir daha kullanılmaz. */
    fun release()
}
