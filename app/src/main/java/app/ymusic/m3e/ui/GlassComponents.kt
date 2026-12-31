@file:OptIn(ExperimentalMaterial3Api::class)

package app.ymusic.m3e.ui

import androidx.compose.ui.graphics.drawscope.scale
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

// Стеклянные замены компонентов Material. В остальных стилях вызываются обычные material3.

/** Блик по кромке для кнопок и чипов. */
internal val GlassBorder = BorderStroke(
    1.dp,
    androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.10f)),
)

@Composable
internal fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
) {
    if (StyleSettings.metro) {
        MetroSwitch(checked, onCheckedChange, modifier)
        return
    }
    if (!StyleSettings.liquid) {
        androidx.compose.material3.Switch(checked, onCheckedChange, modifier, thumbContent)
        return
    }
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, label = "glassSwitch")
    val cs = MaterialTheme.colorScheme
    val toggle = if (onCheckedChange == null) Modifier
        else Modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
    Box(
        modifier.then(toggle).padding(vertical = 8.dp).size(64.dp, 30.dp).clip(CircleShape)
            .background(if (checked) cs.primary else cs.onSurface.copy(alpha = 0.18f))
            .border(GlassBorder, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(40.dp, 26.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
    }
}

@Composable
internal fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (StyleSettings.metro) {
        androidx.compose.material3.Slider(
            value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled,
            valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished,
            thumb = { Box(Modifier.size(8.dp, 24.dp).background(MaterialTheme.colorScheme.primary)) },
            track = { state ->
                val span = state.valueRange.endInclusive - state.valueRange.start
                val f = if (span > 0f) ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))) {
                    Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                }
            },
        )
        return
    }
    if (!StyleSettings.liquid) {
        androidx.compose.material3.Slider(
            value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled,
            valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished,
        )
        return
    }
    androidx.compose.material3.Slider(
        value = value, onValueChange = onValueChange, modifier = modifier.alpha(if (enabled) 1f else 0.4f),
        enabled = enabled, valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(36.dp, 24.dp).shadow(4.dp, CircleShape).background(Color.White, CircleShape)) },
        track = { state ->
            val span = state.valueRange.endInclusive - state.valueRange.start
            val f = if (span > 0f) ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        },
    )
}

/** Круглая отметка в духе iOS: для радиокнопок и флажков. */
@Composable
private fun GlassMark(on: Boolean, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.size(24.dp).clip(CircleShape)
            .background(if (on) cs.primary else cs.onSurface.copy(alpha = 0.08f))
            .border(1.5.dp, if (on) cs.primary else cs.onSurface.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Text("✓", color = cs.onPrimary, style = MaterialTheme.typography.labelLarge) }
}

@Composable
internal fun RadioButton(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    if (StyleSettings.metro) {
        MetroMark(selected, true, if (onClick == null) modifier else modifier.selectable(selected, role = Role.RadioButton, onClick = onClick).padding(12.dp))
        return
    }
    if (!StyleSettings.liquid) {
        androidx.compose.material3.RadioButton(selected, onClick, modifier)
        return
    }
    val click = if (onClick == null) Modifier else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick).padding(12.dp)
    GlassMark(selected, modifier.then(click))
}

@Composable
internal fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (StyleSettings.metro) {
        MetroMark(checked, false, if (onCheckedChange == null) modifier else modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange).padding(12.dp))
        return
    }
    if (!StyleSettings.liquid) {
        androidx.compose.material3.Checkbox(checked, onCheckedChange, modifier, enabled)
        return
    }
    val click = if (onCheckedChange == null) Modifier
        else Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange).padding(12.dp)
    GlassMark(checked, modifier.then(click).alpha(if (enabled) 1f else 0.4f))
}

@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val glass = StyleSettings.liquid
    val shape = if (glass) RoundedCornerShape(34.dp) else AlertDialogDefaults.shape
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest, confirmButton = { if (glass) BlurBehindDialog(); confirmButton() }, modifier = modifier.liquidPane(shape),
        dismissButton = dismissButton, title = title, text = text, shape = shape,
        containerColor = glassTint(if (glass) MaterialTheme.colorScheme.surfaceContainerHigh else AlertDialogDefaults.containerColor, 0.9f),
        properties = properties,
    )
}

/** Вместо ripple: в Glass нажатый элемент просто слегка затемняется / светлеет. */
private object GlassPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = GlassPressNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1
}

private class GlassPressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private var pressed = 0
    private val press = androidx.compose.animation.core.Animatable(0f)

    override fun onAttach() {
        pressed = 0
        coroutineScope.launch {
            source.interactions.collect {
                when (it) {
                    is PressInteraction.Press -> pressed++
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed--
                }
                invalidateDraw()
                val target = if (pressed > 0) 1f else 0f
                coroutineScope.launch {
                    press.animateTo(target, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 500f)) { invalidateDraw() }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        if (StyleSettings.liquid && !ThemeSettings.optimize) {
            // Сжимаем на ~8 dp: мелкие элементы заметно, широкие строки чуть-чуть.
            val shrink = (8.dp.toPx() / size.maxDimension.coerceAtLeast(1f)).coerceAtMost(0.1f)
            scale(1f - shrink * press.value) { this@draw.drawContent() }
        } else drawContent()
        if (pressed > 0) drawRect(Color.Gray.copy(alpha = if (StyleSettings.liquid) 0.08f else 0.16f))
    }
}

@Composable
internal fun StyleFeedback(content: @Composable () -> Unit) {
    val glass = StyleSettings.flat
    CompositionLocalProvider(
        LocalRippleConfiguration provides if (glass) null else LocalRippleConfiguration.current,
        LocalIndication provides if (glass) GlassPress else LocalIndication.current,
        content = content,
    )
}

/** Размывает приложение за диалогом (Android 12+; если устройство не умеет, флаг просто игнорируется). */
@Composable
private fun BlurBehindDialog() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || ThemeSettings.optimize) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.also { it.blurBehindRadius = 60 }
    }
}

@Composable
internal fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!StyleSettings.liquid) {
        androidx.compose.material3.DropdownMenu(expanded, onDismissRequest, modifier, content = content)
        return
    }
    androidx.compose.material3.DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier,
        shape = RoundedCornerShape(22.dp), border = GlassBorder,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f), content = content,
    )
}

@Composable
internal fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = StyleSettings.liquid
    // Свой цвет, заданный вызывающим, не трогаем.
    val color = if (glass && containerColor == BottomSheetDefaults.ContainerColor)
        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.93f) else containerColor
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismissRequest, modifier = modifier, sheetState = sheetState,
        shape = if (glass) RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp) else shape,
        containerColor = color, dragHandle = dragHandle, content = content,
    )
}

@Composable
internal fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    val glass = StyleSettings.liquid
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    androidx.compose.material3.OutlinedTextField(
        value = value, onValueChange = onValueChange, modifier = modifier, readOnly = readOnly, label = label,
        placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon, prefix = prefix,
        supportingText = supportingText, isError = isError, visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine,
        maxLines = maxLines, minLines = minLines,
        shape = if (glass) RoundedCornerShape(22.dp) else shape,
        colors = if (glass) OutlinedTextFieldDefaults.colors(
            focusedContainerColor = fill, unfocusedContainerColor = fill, errorContainerColor = fill,
            unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
        ) else colors,
    )
}

/** Круглая стеклянная кнопка-значок с заливкой. */
@Composable
internal fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    colors: IconButtonColors,
    source: androidx.compose.foundation.interaction.MutableInteractionSource,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.minimumInteractiveComponentSize().size(40.dp).clip(CircleShape)
            .background(if (enabled) colors.containerColor else colors.disabledContainerColor)
            .border(GlassBorder, CircleShape)
            .clickable(source, LocalIndication.current, enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) colors.contentColor else colors.disabledContentColor, content = content)
    }
}

/** Переключатель Windows 10: контурная «таблетка» с точкой. */
@Composable
private fun MetroSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val x by animateDpAsState(if (checked) 29.dp else 5.dp, label = "metroSwitch")
    val toggle = if (onCheckedChange == null) Modifier
        else Modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
    Box(
        modifier.then(toggle).padding(vertical = 12.dp).size(44.dp, 20.dp).clip(CircleShape)
            .background(if (checked) cs.primary else Color.Transparent)
            .border(2.dp, if (checked) cs.primary else cs.onSurface, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(10.dp).background(if (checked) cs.onPrimary else cs.onSurface, CircleShape))
    }
}
