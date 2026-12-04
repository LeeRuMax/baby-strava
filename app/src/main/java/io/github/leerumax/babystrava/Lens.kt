package io.github.leerumax.babystrava

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.display.DisplayManager
import android.util.Range
import android.view.Display
import android.view.Surface
import org.json.JSONObject
import org.webrtc.CapturerObserver
import org.webrtc.SurfaceTextureHelper
import org.webrtc.TextureBufferImpl
import org.webrtc.ThreadUtils
import org.webrtc.VideoCapturer
import org.webrtc.VideoFrame
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Camera van de babyfoon. WebRTC's eigen Camera2Capturer kent geen zoom, belichting of lamp; deze doet hetzelfde
 * (beeld via de SurfaceTextureHelper, draaiing als metadata, voorcamera ontspiegeld) plus die drie.
 * Alles wat de camera aanraakt loopt op de draad van de helper.
 */
class Lens(ctx: Context) : VideoCapturer {
    /**
     * Wat de camera nu doet en kan; gaat als JSON naar de kijkers. [licht] in stappen van 1 EV: 0 = automatisch,
     * < 0 donkerder (belichtingscorrectie), > 0 = elke stap 2× zoveel licht opvangen dan de automaat koos: eerst een
     * langere sluitertijd, dan een hogere ISO ([iso] en [sluiterNs] zijn dan de ingestelde waarden, anders 0).
     */
    data class Stand(
        val zoom: Float = 1f, val maxZoom: Float = 1f,
        val licht: Int = 0, val minLicht: Int = 0, val maxLicht: Int = 0, val iso: Int = 0, val sluiterNs: Long = 0,
        val lamp: Boolean = false, val lampKan: Boolean = false, val voor: Boolean = false,
    ) {
        fun json(): JSONObject = JSONObject().put("t", "lens").put("zoom", zoom.toDouble()).put("maxZoom", maxZoom.toDouble())
            .put("licht", licht).put("minLicht", minLicht).put("maxLicht", maxLicht).put("iso", iso).put("sluiterNs", sluiterNs)
            .put("lamp", lamp).put("lampKan", lampKan).put("voor", voor)

        /** "Licht automatisch", "Licht −1", "Licht +2 · ISO 1600 · 1/8 s". */
        fun lichtTekst(): String = when {
            licht == 0 -> "Licht automatisch"
            licht < 0 -> "Licht −${-licht}"
            iso > 0 && sluiterNs > 0 -> "Licht +$licht · ISO $iso · 1/${(1e9 / sluiterNs).roundToInt()} s"
            else -> "Licht +$licht"
        }

        /** Zoom en lamp; licht hangt van de sensor af en doet [Lens] zelf. */
        fun na(opdracht: String): Stand = when (opdracht) {
            "zoom+" -> copy(zoom = volgendeZoom(zoom, maxZoom, 1))
            "zoom-" -> copy(zoom = volgendeZoom(zoom, maxZoom, -1))
            "lamp" -> copy(lamp = !lamp && lampKan)
            else -> this
        }

        companion object {
            fun van(o: JSONObject) = Stand(
                o.optDouble("zoom", 1.0).toFloat(), o.optDouble("maxZoom", 1.0).toFloat(),
                o.optInt("licht"), o.optInt("minLicht"), o.optInt("maxLicht"), o.optInt("iso"), o.optLong("sluiterNs"),
                o.optBoolean("lamp"), o.optBoolean("lampKan"), o.optBoolean("voor"),
            )
        }
    }

    companion object {
        private val ZOOMS = listOf(1f, 1.5f, 2f, 3f, 4f, 6f, 8f)

        fun volgendeZoom(z: Float, max: Float, richting: Int): Float =
            if (richting > 0) (ZOOMS.firstOrNull { it > z + 0.01f } ?: max).coerceAtMost(max).coerceAtLeast(1f)
            else ZOOMS.lastOrNull { it < z - 0.01f } ?: 1f

        /** Uitsnede (links, boven, rechts, onder) van het actieve sensorvlak voor [zoom], gecentreerd. */
        fun uitsnede(b: Int, h: Int, zoom: Float): IntArray {
            val w = (b / zoom).roundToInt(); val k = (h / zoom).roundToInt()
            val l = (b - w) / 2; val t = (h - k) / 2
            return intArrayOf(l, t, l + w, t + k)
        }

        /** Langste sluitertijd bij meer licht: 1/4 s (beeld wordt dan 4 beelden per seconde; een slapende baby beweegt weinig). */
        const val MAX_SLUITER_NS = 250_000_000L

        /**
         * Handmatige belichting voor stap [k] > 0: 2^k × het licht van de automaat ([exp0] ns, ISO [iso0]).
         * Eerst de sluitertijd tot [expMax], de rest met ISO tot [isoMax].
         */
        fun nachtWaarden(exp0: Long, iso0: Int, k: Int, expMax: Long, isoMax: Int): Pair<Long, Int> {
            val doel = exp0.toDouble() * iso0 * (1 shl k)
            val exp = minOf(exp0 * (1L shl k), expMax).coerceAtLeast(exp0)
            return exp to (doel / exp).roundToInt().coerceIn(iso0, isoMax)
        }

        /** Hoeveel stappen van 2× er nog bij kunnen boven de automaat (0 = sensor zit al aan zijn grens). */
        fun maxStappen(exp0: Long, iso0: Int, expMax: Long, isoMax: Int): Int {
            if (exp0 <= 0 || iso0 <= 0) return 0
            val ruimte = expMax.toDouble() * isoMax / (exp0.toDouble() * iso0)
            return (ln(ruimte) / ln(2.0) + 1e-6).toInt().coerceIn(0, 10)
        }

        /** Laagste ondergrens bij het kleinste bereik dat [fps] haalt: in het donker mag de camera langer belichten. */
        fun fpsBereik(bereiken: List<Pair<Int, Int>>, fps: Int): Pair<Int, Int>? =
            bereiken.filter { it.second >= fps }.minWithOrNull(compareBy({ it.second }, { it.first }))
                ?: bereiken.minWithOrNull(compareBy({ -it.second }, { it.first }))
    }

    private val cm = ctx.getSystemService(CameraManager::class.java)
    private val dm = ctx.getSystemService(DisplayManager::class.java)
    private lateinit var helper: SurfaceTextureHelper
    private lateinit var observer: CapturerObserver
    /** Na elke wijziging (ook na wisselen), op de cameradraad. */
    var bijWijziging: ((Stand) -> Unit)? = null
    @Volatile var stand = Stand(); private set
    private var id: String? = null
    private var dev: CameraDevice? = null
    private var sessie: CameraCaptureSession? = null
    private var surface: Surface? = null
    private var gebied = Rect()
    private var bereik: Range<Int>? = null
    private var af: Int? = null
    private var perEv = 1
    private var aeMin = 0
    private var aeMax = 0
    /** Handmatige sensor (ISO/sluiter) mogelijk; zo niet, dan alleen belichtingscorrectie. */
    private var handmatig = false
    private var expMax = 0L
    private var isoMax = 0
    private var minFrameNs = 0L
    /** Laatste keuze van de automaat; bij handmatig licht de basis (bevroren). */
    private var autoExp = 0L
    private var autoIso = 0
    private var sensor = 0
    private var w = 1280
    private var h = 720
    private var fps = 15
    private var gestart = false
    @Volatile private var loopt = false

    override fun initialize(helper: SurfaceTextureHelper, ctx: Context, observer: CapturerObserver) {
        this.helper = helper; this.observer = observer
    }

    override fun startCapture(width: Int, height: Int, framerate: Int) {
        w = width; h = height; fps = framerate; loopt = true
        helper.startListening { frame(it) }
        helper.handler.post { open(id ?: kies(voor = false)) }
    }

    override fun stopCapture() {
        loopt = false
        ThreadUtils.invokeAtFrontUninterruptibly(helper.handler) { sluit() }
        helper.stopListening()
        observer.onCapturerStopped()
    }

    override fun changeCaptureFormat(width: Int, height: Int, framerate: Int) {}
    override fun dispose() {}
    override fun isScreencast() = false

    fun doe(opdracht: String) {
        helper.handler.post {
            if (!loopt) return@post
            when (opdracht) {
                "wissel" -> { val ander = kies(voor = !stand.voor); if (ander != id) { sluit(); open(ander) } }
                "licht+" -> licht(stand.licht + 1)
                "licht-" -> licht(stand.licht - 1)
                "stand" -> bijWijziging?.invoke(stand)
                else -> zet(stand.na(opdracht))
            }
        }
    }

    private fun licht(k: Int) {
        val s = stand
        if (k < s.minLicht || k > s.maxLicht) return
        if (k > 0 && handmatig) {
            val (exp, iso) = nachtWaarden(autoExp, autoIso, k, expMax, isoMax)
            zet(s.copy(licht = k, iso = iso, sluiterNs = exp))
        } else zet(s.copy(licht = k, iso = 0, sluiterNs = 0))
    }

    private fun zet(s: Stand) {
        stand = s
        herhaal()
        bijWijziging?.invoke(s)
    }

    private fun kies(voor: Boolean): String {
        val kant = if (voor) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        return cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == kant } ?: cm.cameraIdList.first()
    }

    @SuppressLint("MissingPermission") // toestemming is gevraagd vóór Camera.start
    private fun open(nieuw: String) {
        if (!loopt) return
        id = nieuw
        val k = cm.getCameraCharacteristics(nieuw)
        val maat = k[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]!!.getOutputSizes(SurfaceTexture::class.java)
            .minBy { abs(it.width - w) + abs(it.height - h) }
        helper.setTextureSize(maat.width, maat.height)
        sensor = k[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
        gebied = k[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE] ?: Rect(0, 0, maat.width, maat.height)
        bereik = k[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]
            ?.let { r -> fpsBereik(r.map { it.lower to it.upper }, fps) }?.let { Range(it.first, it.second) }
        af = CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO.takeIf { k[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]?.contains(it) == true }
        val ae = k[CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE]
        aeMin = ae?.lower ?: 0; aeMax = ae?.upper ?: 0
        perEv = k[CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP]?.let { (1 / it.toFloat()).roundToInt() }?.coerceAtLeast(1) ?: 1
        val expBereik = k[CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE]
        val isoBereik = k[CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE]
        handmatig = expBereik != null && isoBereik != null && k[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]
            ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
        expMax = minOf(expBereik?.upper ?: 0L, MAX_SLUITER_NS)
        isoMax = isoBereik?.upper ?: 0
        minFrameNs = 1_000_000_000L / fps
        autoExp = 0; autoIso = 0
        val maxZoom = (k[CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM] ?: 1f).coerceAtLeast(1f)
        // Andere sensor: licht terug op automatisch; meer licht kan pas als de automaat zijn eerste waarden gaf.
        val nu = Stand(
            zoom = stand.zoom.coerceIn(1f, maxZoom), maxZoom = maxZoom,
            licht = 0, minLicht = -((-aeMin) / perEv),
            maxLicht = if (handmatig) 0 else aeMax / perEv,
            lamp = false, lampKan = k[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true,
            voor = k[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT,
        )
        val opnieuw = Runnable { if (loopt && dev == null && id == nieuw) open(nieuw) }
        runCatching {
            cm.openCamera(nieuw, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    if (!loopt || id != nieuw) { d.close(); return }
                    dev = d
                    maakSessie(d, nu)
                }
                // Camera afgepakt (andere app) of fout: over 5 s opnieuw.
                override fun onDisconnected(d: CameraDevice) { d.close(); if (dev === d) { sluit(); helper.handler.postDelayed(opnieuw, 5_000) } }
                override fun onError(d: CameraDevice, fout: Int) { d.close(); if (dev === d) { sluit(); helper.handler.postDelayed(opnieuw, 5_000) } }
            }, helper.handler)
        }.onFailure { if (!gestart) observer.onCapturerStarted(false) else helper.handler.postDelayed(opnieuw, 5_000) }
    }

    @Suppress("DEPRECATION") // createCaptureSession(List, …) bestaat vanaf API 21; de opvolger pas vanaf 28
    private fun maakSessie(d: CameraDevice, s: Stand) {
        val sf = Surface(helper.surfaceTexture)
        surface = sf
        d.createCaptureSession(listOf(sf), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(cs: CameraCaptureSession) {
                if (dev !== d) { cs.close(); return }
                sessie = cs
                zet(s)
                if (!gestart) { gestart = true; observer.onCapturerStarted(true) }
            }
            override fun onConfigureFailed(cs: CameraCaptureSession) { cs.close() }
        }, helper.handler)
    }

    private fun herhaal() {
        val d = dev ?: return
        val cs = sessie ?: return
        val sf = surface ?: return
        val s = stand
        runCatching {
            val b = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
            b.addTarget(sf)
            b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            af?.let { b.set(CaptureRequest.CONTROL_AF_MODE, it) }
            if (s.licht > 0 && handmatig && s.sluiterNs > 0) {
                // Meer licht: automaat uit, eigen sluitertijd en ISO; beeldtempo volgt de sluitertijd.
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, s.sluiterNs)
                b.set(CaptureRequest.SENSOR_SENSITIVITY, s.iso)
                b.set(CaptureRequest.SENSOR_FRAME_DURATION, maxOf(s.sluiterNs, minFrameNs))
            } else {
                bereik?.let { b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, (s.licht * perEv).coerceIn(aeMin, aeMax))
            }
            b.set(CaptureRequest.FLASH_MODE, if (s.lamp) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
            val u = uitsnede(gebied.width(), gebied.height(), s.zoom)
            b.set(CaptureRequest.SCALER_CROP_REGION, Rect(u[0], u[1], u[2], u[3]))
            cs.setRepeatingRequest(b.build(), resultaat, helper.handler)
        }
    }

    /** Wat de automaat kiest bijhouden (basis voor meer licht) en kijkers laten weten hoeveel stappen er nog bij kunnen. */
    private val resultaat = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(cs: CameraCaptureSession, r: CaptureRequest, res: TotalCaptureResult) {
            if (!handmatig || stand.licht > 0) return
            autoExp = res[CaptureResult.SENSOR_EXPOSURE_TIME] ?: return
            autoIso = res[CaptureResult.SENSOR_SENSITIVITY] ?: return
            val max = maxStappen(autoExp, autoIso, expMax, isoMax)
            if (max != stand.maxLicht) { stand = stand.copy(maxLicht = max); bijWijziging?.invoke(stand) }
        }
    }

    private fun sluit() {
        runCatching { sessie?.close() }; sessie = null
        runCatching { dev?.close() }; dev = null
        surface?.release(); surface = null
    }

    /** Zoals WebRTC's Camera2Session: sensordraaiing uit de textuur halen en als metadata meegeven, voorcamera ontspiegelen. */
    private fun frame(f: VideoFrame) {
        if (!loopt || sessie == null) return
        val voor = stand.voor
        val m = Matrix().apply {
            preTranslate(0.5f, 0.5f)
            if (voor) preScale(-1f, 1f)
            preRotate(-sensor.toFloat())
            preTranslate(-0.5f, -0.5f)
        }
        val buf = (f.buffer as TextureBufferImpl).applyTransformMatrix(m, f.buffer.width, f.buffer.height)
        val scherm = when (dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation) {
            Surface.ROTATION_90 -> 90; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 270; else -> 0
        }
        val nieuw = VideoFrame(buf, (sensor + if (voor) scherm else 360 - scherm) % 360, f.timestampNs)
        observer.onFrameCaptured(nieuw)
        nieuw.release()
    }
}
