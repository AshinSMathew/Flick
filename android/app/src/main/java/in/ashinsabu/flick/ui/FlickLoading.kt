package `in`.ashinsabu.flick.ui

import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.R
import kotlinx.coroutines.delay

/** The parent supplies the available bounds, including any Scaffold insets. */
@Composable
internal fun FlickLoader(modifier: Modifier = Modifier.fillMaxSize()) {
    val resources = LocalContext.current.resources
    val logo = remember(resources) {
        // The official nodpi icon is 1254 px. Decode only what the 72 dp logo needs.
        BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher_round,
            BitmapFactory.Options().apply { inSampleSize = 4 }).asImageBitmap()
    }
    val accent = MaterialTheme.colorScheme.primary
    val rotation = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Flick orbit").animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1350, easing = LinearEasing)),
            label = "Orbit angle",
        )
    } else null

    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(100.dp).aspectRatio(1f).progressSemantics()
            .semantics { contentDescription = "Loading" }, contentAlignment = Alignment.Center) {
            // Only the cached ring layer rotates. The logo never moves or recomposes per frame.
            Spacer(Modifier.matchParentSize().graphicsLayer {
                rotationZ = rotation?.value ?: 0f
            }.drawWithCache {
                val width = size.minDimension * .032f
                val diameter = size.minDimension - width * 2
                val bounds = Size(diameter, diameter)
                val origin = Offset(width, width)
                val stroke = Stroke(width, cap = StrokeCap.Round)
                val trail = Brush.sweepGradient(
                    0f to accent.copy(alpha = .02f),
                    .32f to accent.copy(alpha = .25f),
                    .61f to accent,
                    .75f to Color(LIME),
                    1f to Color(LIME),
                )
                onDrawBehind {
                    drawCircle(accent.copy(alpha = .12f), diameter / 2, style = Stroke(width * .55f))
                    drawArc(trail, 0f, 270f, false, origin, bounds, style = stroke)
                }
            })
            Image(logo, contentDescription = null, modifier = Modifier.fillMaxSize(.72f))
        }
    }
}

/** Show only for a missing first result. Refreshes keep the mounted content and its scroll state. */
@Composable
internal fun LoadingContent(
    loading: Boolean,
    modifier: Modifier = Modifier.fillMaxSize(),
    content: @Composable BoxScope.() -> Unit,
) {
    val opacity by animateFloatAsState(if (loading) 0f else 1f, tween(180), label = "Reveal content")
    if (loading) FlickLoader(modifier)
    else Box(modifier.graphicsLayer { alpha = opacity }) { content() }
}

@Composable
internal fun StartupContent(
    loading: Boolean, failed: Boolean, retry: () -> Unit, content: @Composable () -> Unit,
) {
    var expired by remember(loading, failed) { mutableStateOf(false) }
    if (loading && !failed && !expired) LaunchedEffect(Unit) {
        // Only a failure deadline. Ready data is displayed immediately.
        delay(15_000)
        expired = true
    }
    LoadingContent(loading && !failed && !expired) {
        if (loading) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Body("Couldn’t load Flick.")
                Button({ expired = false; retry() }) { Text("Retry") }
            }
        } else content()
    }
}
