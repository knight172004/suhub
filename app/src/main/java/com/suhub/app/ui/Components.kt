package com.suhub.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suhub.app.Motion
import com.suhub.app.Tokens

/** Shape-morphing Expressive loading indicator for short waits; holds still when motion is off. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SuhubLoading(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (Motion.enabled(context)) {
        LoadingIndicator(modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(Tokens.Radius12.dp)))
    }
}

/** A quiet loading block; pulses only when motion is allowed. */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, radius: Int = Tokens.Radius12) {
    val context = LocalContext.current
    val motion = Motion.enabled(context)
    val level: Float = if (motion) {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 850), repeatMode = RepeatMode.Reverse),
            label = "skeleton_alpha"
        )
        value
    } else {
        0.5f
    }
    Box(
        modifier
            .alpha(level)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(radius.dp))
    )
}

/** Placeholder card while a link preview is being read. */
@Composable
fun PreviewSkeleton(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Tokens.Radius20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().padding(Tokens.Space12.dp)) {
            SkeletonBlock(Modifier.fillMaxWidth().height(160.dp), Tokens.Radius12)
            Spacer(Modifier.height(Tokens.Space12.dp))
            SkeletonBlock(Modifier.fillMaxWidth(0.75f).height(16.dp), Tokens.Radius12)
            Spacer(Modifier.height(Tokens.Space8.dp))
            SkeletonBlock(Modifier.fillMaxWidth(0.4f).height(12.dp), Tokens.Radius12)
        }
    }
}

/** Placeholder rows while a list is loading. */
@Composable
fun SkeletonList(rows: Int = 3, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        repeat(rows) {
            SkeletonBlock(Modifier.fillMaxWidth().height(48.dp), Tokens.Radius16)
            Spacer(Modifier.height(Tokens.Space8.dp))
        }
    }
}

/** One plain line plus one action, used for empty lists and screens. */
@Composable
fun EmptyState(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** One plain error line plus one action. */
@Composable
fun ErrorState(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Tokens.Space4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.error,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** The one header style of the main screens: 28 sp bold, one line, never wraps. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/** A progress bar whose fill eases to the new value; holds still when motion is off. */
@Composable
fun SmoothProgress(progress: Float, modifier: Modifier = Modifier, thickness: Int = 6) {
    val context = LocalContext.current
    val target = progress.coerceIn(0f, 1f)
    val value = if (Motion.enabled(context)) {
        animateFloatAsState(
            targetValue = target,
            animationSpec = spring(stiffness = 380f, dampingRatio = 0.8f),
            label = "progress"
        ).value
    } else {
        target
    }
    LinearProgressIndicator(
        progress = value,
        modifier = modifier.fillMaxWidth().height(thickness.dp)
    )
}

/** Fades and lifts a newly shown row in; shows it at once when motion is off. */
@Composable
fun AppearIn(content: @Composable () -> Unit) {
    val context = LocalContext.current
    if (!Motion.enabled(context)) {
        content()
        return
    }
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 8 },
        exit = fadeOut(tween(120))
    ) {
        content()
    }
}
