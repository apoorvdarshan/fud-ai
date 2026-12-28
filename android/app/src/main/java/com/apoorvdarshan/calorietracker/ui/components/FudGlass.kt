package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
fun FudGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = AppLayout.CardCorner,
    padding: Dp = 16.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    // AppCard's look, for the places that need a Box.
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(padding),
        contentAlignment = contentAlignment,
        content = content
    )
}

@Composable
fun FudGlassColumn(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = AppLayout.CardCorner,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    FudGlassSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        padding = 0.dp
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun FudGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle = TextStyle(
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    enabled: Boolean = true,
    /** A row inside the box, below the text. */
    footer: (@Composable () -> Unit)? = null
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        textStyle = textStyle,
        cursorBrush = SolidColor(AppColors.Calorie),
        modifier = modifier.fudGlassField(singleLine),
        decorationBox = { inner ->
            val content = @Composable { FudGlassFieldContent(value.isEmpty(), placeholder, singleLine, textStyle, inner) }
            if (footer == null) content() else Column { content(); footer() }
        }
    )
}

/** One line of text with its cursor, for a field whose text buttons change too. */
@Composable
fun FudGlassTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textStyle: TextStyle = TextStyle(
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium
    )
) = BasicTextField(
    value = value,
    onValueChange = onValueChange,
    singleLine = true,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    textStyle = textStyle,
    cursorBrush = SolidColor(AppColors.Calorie),
    modifier = modifier.fudGlassField(singleLine = true),
    decorationBox = { FudGlassFieldContent(value.text.isEmpty(), placeholder, singleLine = true, textStyle, it) }
)

@Composable
private fun Modifier.fudGlassField(singleLine: Boolean): Modifier = this
    .fillMaxWidth()
    .heightIn(min = if (singleLine) 52.dp else 118.dp)
    .clip(RoundedCornerShape(AppLayout.FieldCorner))
    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
    .padding(horizontal = 16.dp, vertical = 14.dp)

@Composable
private fun FudGlassFieldContent(
    isEmpty: Boolean,
    placeholder: String,
    singleLine: Boolean,
    textStyle: TextStyle,
    field: @Composable () -> Unit
) = Box(
    modifier = Modifier.fillMaxWidth(),
    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
) {
    if (isEmpty && placeholder.isNotBlank()) {
        Text(
            placeholder,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            fontSize = textStyle.fontSize,
            fontWeight = FontWeight.Medium
        )
    }
    field()
}

@Composable
fun FudGlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit
) {
    val backdrop = windowGlassBackdrop()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties
    ) {
        GlassDialogDim()
        Column(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .liquidGlass(backdrop, 32.dp, blur = 24.dp)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

@Composable
fun FudGlassPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    height: Dp = 54.dp,
    content: (@Composable RowScope.() -> Unit)? = null
) {
    val fill = if (enabled) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    val textColor = if (enabled) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(AppLayout.ButtonCorner))
            .background(fill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (content != null) {
            content()
        } else {
            Text(text, color = textColor, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        }
    }
}

@Composable
fun FudGlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = AppColors.Calorie,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(AppLayout.FieldCorner)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(color.copy(alpha = if (enabled) 0.12f else 0.06f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = color.copy(alpha = if (enabled) color.alpha else color.alpha * 0.38f),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun FudGlassDialogActions(
    primaryText: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    dismissText: String? = null,
    onDismiss: (() -> Unit)? = null,
    destructive: Boolean = false,
    primaryEnabled: Boolean = true
) {
    GlassAlertButtons(modifier) {
        if (dismissText != null && onDismiss != null) {
            TextButton(onClick = onDismiss) {
                Text(dismissText, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        val color = if (destructive) Color(0xFFFF453A) else AppColors.Calorie
        TextButton(onClick = onPrimary, enabled = primaryEnabled) {
            Text(
                primaryText, color = color.copy(alpha = if (primaryEnabled) 1f else 0.38f),
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold
            )
        }
    }
}
