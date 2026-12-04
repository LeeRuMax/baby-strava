package io.github.leerumax.babystrava

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** De foto bij een dagboekmoment of van de baby: het veld sessie is daar het foto-id (bestand <id>.jpg in de fotomap). */
val Ev.foto: String? get() = sessie?.takeIf { type == T.DAGBOEK || type == T.BABY }

/**
 * Foto's staan als verkleinde JPEG in de app-map, niet in de database: de logregel wijst ernaar met een id.
 * Zo blijft het logboek klein; de bestanden gaan apart naar de partner (Protocol.fotos…) en in de backup.
 */
object Fotos {
    private val ID = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    val BESTAND = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.jpg")
    const val MAX_ZIJDE = 1600
    const val MAX_BYTES = 4_000_000

    /** Telt op als er een foto bij komt (gekozen, van de partner of uit een backup); schermen laden dan opnieuw. */
    val versie = MutableStateFlow(0)

    fun map(ctx: Context): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "fotos").apply { mkdirs() }

    /** Null bij een id dat geen foto-id is (dus ook nooit een pad buiten de map). */
    fun bestand(map: File, id: String): File? = if (ID.matches(id)) File(map, "$id.jpg") else null

    /** Foto's waar het logboek naar wijst maar die hier niet staan. */
    fun ontbrekend(db: Db, map: File): List<String> = db.fotoIds().filter { bestand(map, it)?.exists() == false }

    fun lees(map: File, id: String): ByteArray? = bestand(map, id)?.takeIf { it.exists() && it.length() <= MAX_BYTES }?.readBytes()

    /** Een foto van de partner of uit een backup neerzetten; bestaat hij al, dan blijft hij staan. */
    fun schrijf(map: File, id: String, bytes: ByteArray): Boolean {
        val f = bestand(map, id) ?: return false
        if (f.exists() || bytes.isEmpty() || bytes.size > MAX_BYTES) return false
        val tmp = File(map, "$id.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { tmp.delete(); return false }
        versie.value++
        return true
    }

    /** Gekozen foto verkleinen (langste zijde [MAX_ZIJDE]) en bewaren; geeft het nieuwe foto-id, of null als het geen plaatje is. */
    fun bewaar(ctx: Context, uri: Uri): String? = runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= 28) verkleind(ImageDecoder.createSource(ctx.contentResolver, uri))
        // ponytail: Android 8 kent ImageDecoder niet; daar zonder draaiing uit de EXIF. Onze telefoons zijn nieuwer.
        else ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }!!
        bewaar(map(ctx), bmp)
    }.getOrNull()

    fun bewaar(map: File, bmp: Bitmap): String {
        val id = nieuwId()
        File(map, "$id.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        versie.value++
        return id
    }

    /** Rechtop (EXIF) en niet groter dan nodig; software-bitmap zodat hij als JPEG weggeschreven kan worden. */
    @androidx.annotation.RequiresApi(28)
    fun verkleind(bron: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(bron) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val (b, h) = maat(info.size.width, info.size.height, MAX_ZIJDE)
        d.setTargetSize(b, h)
    }

    /** Breedte en hoogte met de langste zijde hooguit [max]; kleiner dan dat blijft zoals het is. */
    fun maat(b: Int, h: Int, max: Int): Pair<Int, Int> {
        val s = max.toFloat() / maxOf(b, h)
        return if (s >= 1f) b to h else (b * s).roundToInt().coerceAtLeast(1) to (h * s).roundToInt().coerceAtLeast(1)
    }

    /** Voor op het scherm: ongeveer [max] pixels aan de langste zijde. */
    fun laad(map: File, id: String, max: Int): Bitmap? {
        val f = bestand(map, id)?.takeIf { it.exists() } ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    /** Foto's waar geen regel meer naar wijst (moment weg, andere foto gekozen), ouder dan een dag, opruimen. */
    fun ruimOp(db: Db, map: File, nu: Long = System.currentTimeMillis()): Int {
        val nodig = db.fotoIds().toSet()
        return map.listFiles().orEmpty().count { f ->
            (BESTAND.matches(f.name) && f.name.removeSuffix(".jpg") !in nodig || f.name.endsWith(".tmp")) && nu - f.lastModified() > DAG && f.delete()
        }
    }
}

private val KIEZER = ActivityResultContracts.PickVisualMedia()

/**
 * De fotokiezer van Android: geen toestemming nodig, de app krijgt alleen de gekozen foto. Die wordt verkleind bewaard
 * en [klaar] krijgt het foto-id. Geeft de functie die de kiezer opent.
 */
@Composable
fun fotoKiezer(klaar: (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val kies = rememberLauncherForActivityResult(KIEZER) { uri ->
        if (uri != null) scope.launch { withContext(Dispatchers.IO) { Fotos.bewaar(ctx, uri) }?.let(klaar) }
    }
    return { kies.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/**
 * Toont foto [id]; zolang hij er niet is (nog onderweg van de partner) [leeg].
 * ponytail: elke foto in beeld wordt apart ingelezen, zonder cache; pas nodig bij honderden foto's in het dagboek.
 */
@Composable
fun Foto(id: String?, modifier: Modifier = Modifier, max: Int = 480, schaal: ContentScale = ContentScale.Crop, leeg: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    val v by Fotos.versie.collectAsState()
    val bmp by produceState<ImageBitmap?>(null, id, v, max) {
        value = id?.let { withContext(Dispatchers.IO) { runCatching { Fotos.laad(Fotos.map(ctx), it, max)?.asImageBitmap() }.getOrNull() } }
    }
    val b = bmp
    if (b != null) Image(b, null, modifier, contentScale = schaal) else leeg()
}

/** Foto schermvullend; tik om te sluiten. */
@Composable
fun FotoGroot(id: String, sluit: () -> Unit) = Dialog(onDismissRequest = sluit, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = sluit), contentAlignment = Alignment.Center) {
        Foto(id, Modifier.fillMaxSize(), max = Fotos.MAX_ZIJDE, schaal = ContentScale.Fit)
    }
}

/** Ronde babyfoto; zonder foto het babygezichtje. */
@Composable
fun BabyFoto(baby: Ev?, groot: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(groot).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Foto(baby?.foto, Modifier.fillMaxSize(), max = 256) { Icoon(R.drawable.ic_child_care, Modifier.size(groot * 0.45f)) }
    }
}
