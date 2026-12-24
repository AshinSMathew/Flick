package `in`.ashinsabu.flick.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.*
import java.io.File

internal data class Card(val route: Route?, val total: Long, val comparison: String) {
    fun privateCopy() = copy(route=null)
    suspend fun draw(context: Context, square: Boolean): Bitmap {
        val h = if (square) 1080 else 1920
        val image = createBitmap(1080,h)
        val canvas = Canvas(image)
        canvas.drawColor(NIGHT)
        val view = frame(route,total).copy(zoom=1f)
        val globe = Earth.load(context).sphere(view,if (square) 500 else 860)
        canvas.withTranslation(540f,if (square) 355f else 670f) {
            earth(globe,view,if (square) 222f else 392f,2.6f,route,total)
        }
        val brand = context.resources.getFont(`in`.ashinsabu.flick.R.font.spacegrotesk)
        val body = context.resources.getFont(`in`.ashinsabu.flick.R.font.sora)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
        fun line(text: String, y: Int, size: Int, color: Int = -1, bold: Boolean = false) {
            ink.color=color
            ink.typeface=if (bold) Typeface.create(brand,Typeface.BOLD) else body
            ink.textSize=size.toFloat()
            ink.textSize *= (920f/ink.measureText(text)).coerceAtMost(1f)
            canvas.drawText(text,540f,y.toFloat(),ink)
        }
        val small = if (square) 34 else 42
        line(if (total==0L) "MY SCROLL JOURNEY" else "MY THUMB HAS BEEN PLACES.",if (square) 88 else 194,44,LIME,true)
        line(journeyDistance(total),if (square) 691 else 1240,if (square) 102 else 134,LIME,true)
        line("Lifetime scrolling distance",if (square) 742 else 1305,small)
        if (route != null) {
            line("Virtual journey from "+route.origin.name,if (square) 800 else 1410,small)
            line(route.location(route.progress(total)),if (square) 844 else 1466,small,-1,true)
        }
        line(comparison,if (square) 912 else 1570,small)
        line("Flick    /    Every scroll counts.",if (square) 1010 else 1750,36,LIME,true)
        if (route != null) line("City data adapted from GeoNames.org · CC BY 4.0",if (square) 1046 else 1790,20,0xffabb6af.toInt())
        return image
    }
}

private suspend fun shareCard(context: Context, image: Bitmap) {
    val uri = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir,"journey-cards").apply { mkdirs() }
        folder.listFiles()?.filter { System.currentTimeMillis()-it.lastModified()>86_400_000 }?.forEach { it.delete() }
        val file = File.createTempFile("Flick-", ".png", folder)
        file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) }
        FileProvider.getUriForFile(context,context.packageName+".journey",file)
    }
    val intent = Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent,"Share journey"))
}

@Composable
internal fun JourneyShare(route: Route?, total: Long, comparison: String, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot = remember { Card(route,total,comparison) }
    var square by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val card = if (hidden) snapshot.privateCopy() else snapshot
    var preview by remember(card,square) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(card,square) {
        error=false
        try { preview=withContext(Dispatchers.Default) { card.draw(context,square) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error=true }
        catch (_: OutOfMemoryError) { error=true }
    }
    AlertDialog(onDismissRequest=dismiss,title={ Text("Share journey") },text={
        Column(Modifier.verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally) {
            val bitmap = preview
            if (bitmap != null) Image(bitmap.asImageBitmap(),"Journey preview",
                Modifier.heightIn(max=330.dp).aspectRatio(if (square) 1f else 9f/16))
            else if (!error) CircularProgressIndicator()
            if (error) Body("Couldn’t prepare or share the image.")
            Row(verticalAlignment=Alignment.CenterVertically) {
                FilterChip(!square,{square=false},{Text("Story")},enabled=!sending)
                Spacer(Modifier.width(8.dp))
                FilterChip(square,{square=true},{Text("Square")},enabled=!sending)
            }
            if (snapshot.route != null) Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(hidden,{ hidden=it },enabled=!sending)
                Text("Hide cities and route")
            }
        }
    },confirmButton={
        TextButton({
            val bitmap = preview ?: return@TextButton
            sending=true
            scope.launch {
                try { shareCard(context,bitmap) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { error=true }
                finally { sending=false }
            }
        },enabled=preview!=null && !sending) { Text("Share") }
    },dismissButton={ TextButton(dismiss) { Text("Close") } })
}
