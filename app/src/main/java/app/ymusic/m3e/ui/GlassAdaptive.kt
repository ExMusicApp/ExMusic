@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.ymusic.m3e.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon

// Элементы Material 3 Expressive, которые в стиле Glass заменяются нейтральными.

/** Индикатор загрузки: в Glass — обычное тонкое кольцо вместо перетекающих фигур. */
@Composable
internal fun LoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = LoadingIndicatorDefaults.indicatorColor,
) {
    if (StyleSettings.metro) MetroRing(modifier, color)
    else if (StyleSettings.flat) CircularProgressIndicator(modifier, color = color, strokeWidth = 2.5.dp)
    else androidx.compose.material3.LoadingIndicator(modifier, color = color)
}

/** Фигурная форма Material («печенье», «клевер» и т. п.): в Glass — круг. */
@Composable
internal fun RoundedPolygon.adaptiveShape(): Shape = if (StyleSettings.metro) androidx.compose.ui.graphics.RectangleShape else if (StyleSettings.liquid) CircleShape else toShape()
