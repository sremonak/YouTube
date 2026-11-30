@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.vidora.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/** Material controls keep their semantics, focus, ripple, enabled state and touch targets.
 * Only their container is replaced; nested controls never capture their own backdrop. */
@Composable
fun LiquidButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape, colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = if (LocalGlass.current.enabled) PaddingValues(horizontal = 16.dp, vertical = 8.dp) else ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.Button(onClick, if (active) modifier.heightIn(min = VidoraSpace.touch).glass(shape, tint = colors.containerColor, fallbackAlpha = if (enabled) 0.94f else 0.3f) else modifier,
        enabled = enabled, shape = shape,
        colors = if (active) colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent) else colors,
        elevation = if (active) null else ButtonDefaults.buttonElevation(), contentPadding = contentPadding, content = content)
}

@Composable
fun LiquidTextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.TextButton(onClick,
        modifier = if (active) modifier.heightIn(min = VidoraSpace.touch).glass(CircleShape, fallbackAlpha = if (enabled) 0.18f else 0.10f) else modifier,
        enabled = enabled, content = content)
}

@Composable
fun LiquidOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick,
        modifier = if (LocalGlass.current.enabled) modifier.heightIn(min = VidoraSpace.touch).glass(ButtonDefaults.outlinedShape, fallbackAlpha = 0.22f) else modifier,
        enabled = enabled, border = if (LocalGlass.current.enabled) null else ButtonDefaults.outlinedButtonBorder(enabled), content = content)
}

@Composable
fun LiquidIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.IconButton(onClick,
        modifier = if (active) modifier.sizeIn(minWidth = VidoraSpace.touch, minHeight = VidoraSpace.touch) else modifier,
        enabled = enabled) {
        if (active) {
            // The visible disc is compact; the actual click/semantics target stays 48dp.
            Box(Modifier.size(36.dp).testTag("compact-glass-icon-disc").glass(CircleShape, fallbackAlpha = if (enabled) 0.22f else 0.10f),
                contentAlignment = androidx.compose.ui.Alignment.Center) {
                Box(Modifier.size(20.dp), contentAlignment = androidx.compose.ui.Alignment.Center) { content() }
            }
        } else content()
    }
}

@Composable
fun LiquidOutlinedCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    val active = LocalGlass.current.enabled
    androidx.compose.material3.OutlinedCard(
        modifier = if (active) modifier.liquidCardDepth(shape).glass(shape, fallbackAlpha = 0.26f) else modifier,
        shape = if (active) shape else CardDefaults.outlinedShape,
        colors = if (active) CardDefaults.outlinedCardColors(containerColor = Color.Transparent) else CardDefaults.outlinedCardColors(),
        border = if (active) BorderStroke(0.dp, Color.Transparent) else CardDefaults.outlinedCardBorder(), content = content)
}

@Composable
fun LiquidOutlinedCard(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    val active = LocalGlass.current.enabled
    androidx.compose.material3.OutlinedCard(onClick = onClick,
        modifier = if (active) modifier.liquidCardDepth(shape).glass(shape, fallbackAlpha = 0.26f) else modifier,
        enabled = enabled, shape = if (active) shape else CardDefaults.outlinedShape,
        colors = if (active) CardDefaults.outlinedCardColors(containerColor = Color.Transparent) else CardDefaults.outlinedCardColors(),
        border = if (active) BorderStroke(0.dp, Color.Transparent) else CardDefaults.outlinedCardBorder(), content = content)
}

@Composable
fun LiquidFilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val active = LocalGlass.current.enabled
    val shape = if (active) CircleShape else FilterChipDefaults.shape
    androidx.compose.material3.FilterChip(selected, onClick, label,
        // Keep the native 32dp painted chip inside its 48dp interaction target.
        // Applying glass to the outer modifier painted all the touch padding as a giant pill.
        modifier = modifier,
        enabled = enabled, leadingIcon = leadingIcon, trailingIcon = trailingIcon, shape = shape,
        colors = if (active) FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.22f),
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.60f),
        ) else FilterChipDefaults.filterChipColors(),
        border = if (active) BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)) else FilterChipDefaults.filterChipBorder(enabled, selected))
}

@Composable
fun LiquidAssistChip(onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, leadingIcon: (@Composable () -> Unit)? = null) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.AssistChip(onClick, label,
        modifier = modifier,
        colors = if (active) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.22f)) else AssistChipDefaults.assistChipColors(),
        leadingIcon = leadingIcon, shape = if (active) CircleShape else AssistChipDefaults.shape,
        border = if (active) BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)) else AssistChipDefaults.assistChipBorder(true))
}

@Composable
fun LiquidOutlinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, readOnly: Boolean = false, textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false, visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1,
    shape: Shape = if (LocalGlass.current.enabled) RoundedCornerShape(14.dp) else OutlinedTextFieldDefaults.shape,
) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.OutlinedTextField(value, onValueChange,
        modifier = if (active) modifier.glass(shape, fallbackAlpha = 0.32f) else modifier,
        enabled = enabled, readOnly = readOnly, textStyle = textStyle, label = label, placeholder = placeholder,
        leadingIcon = leadingIcon, trailingIcon = trailingIcon, isError = isError, visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        shape = shape, colors = if (active) OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = Color.Transparent, disabledBorderColor = Color.Transparent,
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
        ) else OutlinedTextFieldDefaults.colors())
}

@Composable
fun LiquidTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: (@Composable () -> Unit)? = null, singleLine: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    shape: Shape = TextFieldDefaults.shape, colors: TextFieldColors = TextFieldDefaults.colors(),
) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.TextField(value, onValueChange,
        modifier = if (active) modifier.glass(shape, fallbackAlpha = 0.32f) else modifier,
        placeholder = placeholder, singleLine = singleLine, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, shape = shape,
        colors = if (active) colors.copy(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent) else colors)
}

@Composable
fun LiquidDropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit) {
    val active = LocalGlass.current.enabled
    val shape = RoundedCornerShape(24.dp)
    androidx.compose.material3.DropdownMenu(expanded, onDismissRequest,
        modifier = if (active) modifier.glass(shape, fallbackAlpha = 0.97f) else modifier,
        shape = if (active) shape else MenuDefaults.shape,
        containerColor = if (active) Color.Transparent else MenuDefaults.containerColor,
        tonalElevation = if (active) 0.dp else MenuDefaults.TonalElevation,
        content = content)
}

@Composable
fun LiquidListItem(
    headlineContent: @Composable () -> Unit, modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null, supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null, trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.colors(),
) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.ListItem(headlineContent,
        modifier = if (active) modifier.padding(horizontal = 8.dp, vertical = 3.dp).glass(MaterialTheme.shapes.large, fallbackAlpha = 0.24f) else modifier,
        overlineContent = overlineContent, supportingContent = supportingContent, leadingContent = leadingContent, trailingContent = trailingContent,
        colors = if (active) colors.copy(containerColor = Color.Transparent) else colors)
}

@Composable
fun LiquidTopAppBar(title: @Composable () -> Unit, modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {},
    colors: TopAppBarColors = glassBarColors(),
) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.TopAppBar(title = title,
        modifier = if (active) modifier.glass(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp), fallbackAlpha = 0.32f) else modifier,
        navigationIcon = navigationIcon, actions = actions,
        expandedHeight = if (active) 56.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
        colors = if (active) colors.copy(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent) else colors)
}

@Composable
fun LiquidSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val active = LocalGlass.current.enabled
    androidx.compose.material3.Switch(checked, onCheckedChange,
        modifier = if (active) modifier.glass(CircleShape, fallbackAlpha = 0.24f) else modifier,
        enabled = enabled,
        colors = if (active) SwitchDefaults.colors(
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
            uncheckedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
        ) else SwitchDefaults.colors())
}

@Composable
fun LiquidSlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null) {
    androidx.compose.material3.Slider(value, onValueChange,
        modifier = if (LocalGlass.current.enabled) modifier.glass(CircleShape, fallbackAlpha = 0.20f).padding(horizontal = 8.dp) else modifier,
        enabled = enabled, valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished)
}

@Composable
fun LiquidFilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    LiquidButton(onClick, modifier, enabled, colors = ButtonDefaults.filledTonalButtonColors(), content = content)
}

/** A small stationary shadow only for cards, never one blur capture per button. */
@Composable
fun Modifier.liquidCardDepth(shape: Shape): Modifier =
    if (LocalGlass.current.enabled && LocalGlass.current.blurEnabled)
        this.shadow(4.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.10f))
    else this
