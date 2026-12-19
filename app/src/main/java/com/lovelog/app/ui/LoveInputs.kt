package com.lovelog.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private val DATE_INPUT_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)
private val TIME_INPUT_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)

fun formatDateInput(raw: String): String {
    val digits = raw.filter { it.isDigit() }.take(8)
    return buildString {
        append(digits.take(4))
        if (digits.length > 4) {
            append('-')
            append(digits.substring(4, minOf(6, digits.length)))
        }
        if (digits.length > 6) {
            append('-')
            append(digits.substring(6))
        }
    }
}

fun formatTimeInput(raw: String): String {
    val digits = raw.filter { it.isDigit() }.take(4)
    return buildString {
        append(digits.take(2))
        if (digits.length > 2) {
            append(':')
            append(digits.substring(2))
        }
    }
}

fun parseDateInput(text: String): LocalDate? =
    runCatching { LocalDate.parse(text, DATE_INPUT_FORMATTER) }.getOrNull()

fun parseTimeInput(text: String): LocalTime? =
    runCatching { LocalTime.parse(text, TIME_INPUT_FORMATTER) }.getOrNull()

fun LocalDate.toInputText(): String = format(DATE_INPUT_FORMATTER)

fun LocalTime.toInputText(): String = format(TIME_INPUT_FORMATTER)

private fun splitInputDigits(digits: String, widths: List<Int>): List<String> {
    var cursor = 0
    return widths.map { width ->
        val part = digits.drop(cursor).take(width)
        cursor += width
        part
    }
}

private fun charWidthDp(width: Int): Int = when (width) {
    4 -> 40
    2 -> 21
    else -> width * 10
}

/**
 * 分段日期 / 时间输入框。点进哪一段就整段选中；键入的数字先覆盖首位，再补后面；
 * 一段输满后自动跳到下一段。
 */
@Composable
fun LoveDateTimeField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    isTime: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val widths = remember(isTime) { if (isTime) listOf(2, 2) else listOf(4, 2, 2) }
    val separators = remember(isTime) { if (isTime) listOf(":") else listOf("-", "-") }
    val totalDigits = remember(widths) { widths.sum() }
    val externalDigits = value.filter { it.isDigit() }.take(totalDigits)
    val segmentValues = remember(widths) {
        mutableStateListOf<TextFieldValue>().apply {
            splitInputDigits(externalDigits, widths).forEach { add(TextFieldValue(it, TextRange(it.length))) }
        }
    }
    val focusRequesters = remember(widths) { List(widths.size) { FocusRequester() } }
    val focusManager = LocalFocusManager.current
    var focusedIndex by remember { mutableStateOf(-1) }
    val placeholderParts = remember(placeholder, widths) {
        val digits = placeholder.filter { it.isDigit() }
        if (digits.length >= totalDigits) splitInputDigits(digits.take(totalDigits), widths) else null
    }

    LaunchedEffect(externalDigits) {
        val currentDigits = segmentValues.joinToString("") { it.text }
        if (currentDigits != externalDigits) {
            val parts = splitInputDigits(externalDigits, widths)
            for (index in widths.indices) {
                segmentValues[index] = TextFieldValue(parts[index], TextRange(parts[index].length))
            }
        }
    }

    fun publish() {
        val parts = segmentValues.map { it.text }
        onValueChange(if (parts.all { it.isEmpty() }) "" else parts.joinToString(separator = "") { it }.let { digits ->
            val rebuilt = splitInputDigits(digits, widths)
            buildString {
                rebuilt.forEachIndexed { index, part ->
                    if (index > 0) append(separators[index - 1])
                    append(part)
                }
            }
        })
    }

    val anyFocused = focusedIndex in widths.indices
    val allEmpty = segmentValues.all { it.text.isEmpty() }

    Row(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clip(shape)
                    .background(scheme.surfaceContainerHigh)
                    .border(
                        1.dp,
                        when {
                            isError -> scheme.error.copy(alpha = 0.8f)
                            anyFocused -> scheme.primary.copy(alpha = 0.8f)
                            else -> scheme.outlineVariant.copy(alpha = 0.55f)
                        },
                        shape
                    )
                    .padding(horizontal = 10.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = if (isError) scheme.error else scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (placeholderParts == null && allEmpty) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.62f),
                            maxLines = 1
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        widths.forEachIndexed { index, width ->
                            if (index > 0) {
                                Text(
                                    text = separators[index - 1],
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            val focused = focusedIndex == index
                            val hint = placeholderParts?.getOrNull(index).orEmpty()
                            BasicTextField(
                                value = segmentValues[index],
                                onValueChange = { next ->
                                    if (!enabled) return@BasicTextField
                                    val old = segmentValues[index]
                                    // 手指点进已聚焦的分段时，CoreTextField 会先上报一个折叠光标；此时强制整段选中。
                                    if (next.text == old.text && next.selection.collapsed) {
                                        segmentValues[index] = old.copy(
                                            selection = TextRange(0, old.text.length),
                                            composition = null
                                        )
                                        return@BasicTextField
                                    }
                                    val digits = next.text.filter { it.isDigit() }.take(width)
                                    segmentValues[index] = TextFieldValue(digits, TextRange(digits.length))
                                    publish()
                                    if (digits.length >= width && index < widths.lastIndex) {
                                        focusManager.moveFocus(FocusDirection.Next)
                                    }
                                },
                                enabled = enabled,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    letterSpacing = 0.sp
                                ),
                                cursorBrush = SolidColor(scheme.primary),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .width(charWidthDp(width).dp)
                                    .heightIn(min = 28.dp)
                                    .focusRequester(focusRequesters[index])
                                    .onFocusChanged { state ->
                                        if (state.isFocused) {
                                            focusedIndex = index
                                            val length = segmentValues[index].text.length
                                            segmentValues[index] = segmentValues[index].copy(
                                                selection = TextRange(0, length),
                                                composition = null
                                            )
                                        } else if (focusedIndex == index) {
                                            focusedIndex = -1
                                        }
                                    },
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (focused) scheme.primary.copy(alpha = 0.14f) else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (segmentValues[index].text.isEmpty() && hint.isNotEmpty()) {
                                            Text(
                                                text = hint,
                                                style = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
                                                color = scheme.onSurfaceVariant.copy(alpha = 0.58f),
                                                maxLines = 1
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                        }
                    }
                }
            }
}

@Composable
fun FieldErrorText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 5.dp)
    )
}
