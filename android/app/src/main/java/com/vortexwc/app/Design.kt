package com.vortexwc.app

import android.graphics.Color.TRANSPARENT
import android.graphics.Color.argb
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours, letters and pieces that every screen shares. */

private val ACCENT = Color(0xFF1D5BDB)
private val ACCENT_ON_DARK = Color(0xFF6BA4FF)

// background and surface are also in res/values/colors.xml: Android paints them before Compose does.
private val LIGHT = lightColorScheme(
    primary = ACCENT,
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFE6EEFD), // buttons that do not stand out
    onSecondaryContainer = ACCENT,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF111113),
    surface = Color.White,
    onSurface = Color(0xFF111113),
    surfaceVariant = Color(0xFFEFEFF4), // fields
    onSurfaceVariant = Color(0xFF5F5F66), // secondary text
    outlineVariant = Color(0xFFDCDCE1), // lines between rows
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEFEFF4),
    surfaceTint = Color.White,
    error = Color(0xFFC81E3A),
)
private val DARK = darkColorScheme(
    primary = ACCENT_ON_DARK,
    onPrimary = Color.White,
    secondaryContainer = Color(0xFF1B2D4D),
    onSecondaryContainer = Color(0xFF8DB9FF),
    background = Color.Black,
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFA5A5AD),
    outlineVariant = Color(0xFF38383A),
    surfaceContainer = Color(0xFF2C2C2E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF3A3A3C),
    surfaceTint = Color(0xFF1C1C1E),
    error = Color(0xFFFF7A85),
)

private val dark @Composable get() = MaterialTheme.colorScheme.background == DARK.background
val successColor @Composable get() = if (dark) Color(0xFF4CD471) else Color(0xFF167A36)
val warningColor @Composable get() = if (dark) Color(0xFFFFB84D) else Color(0xFF945200)
private val filledButton @Composable get() = if (dark) Color(0xFF2563EB) else ACCENT
val mutedColor @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

private fun letters(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = if (size > 24) (-0.4).sp else 0.sp)

private val TYPOGRAPHY = Typography(
    headlineLarge = letters(34, 40, FontWeight.Bold), // name of the screen
    headlineSmall = letters(20, 26, FontWeight.SemiBold), // dialogs
    titleLarge = letters(20, 25, FontWeight.SemiBold),
    titleMedium = letters(17, 22, FontWeight.SemiBold),
    bodyLarge = letters(17, 22),
    bodyMedium = letters(15, 21),
    bodySmall = letters(13, 18),
    labelLarge = letters(16, 21, FontWeight.SemiBold), // buttons
    labelMedium = letters(13, 18, FontWeight.Medium),
    labelSmall = letters(11, 14, FontWeight.Medium),
)

val CardShape = RoundedCornerShape(20.dp)
val ControlShape = RoundedCornerShape(14.dp)
private val EDGE = 16.dp

/** Whether the phone shows text so large that two things may not fit side by side. */
val largeText: Boolean
    @Composable get() = LocalDensity.current.fontScale > 1.3f

/** Follows the light or dark mode of the phone. */
@Composable
fun VortexWCTheme(content: @Composable () -> Unit) {
    val night = isSystemInDarkTheme()
    val activity = LocalContext.current as? ComponentActivity
    DisposableEffect(night) {
        activity?.enableEdgeToEdge(
            SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { night },
            SystemBarStyle.auto(argb(0xE6, 0xF2, 0xF2, 0xF7), argb(0x80, 0, 0, 0)) { night },
        )
        // Without its own shade, the bar of buttons has the colour of the screen.
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.window.isNavigationBarContrastEnforced = false
            activity.window.navigationBarColor = if (night) argb(0xF2, 0, 0, 0) else argb(0xF2, 0xF2, 0xF2, 0xF7)
        }
        onDispose {}
    }
    MaterialTheme(
        colorScheme = if (night) DARK else LIGHT,
        typography = TYPOGRAPHY,
        shapes = Shapes(extraSmall = ControlShape, extraLarge = RoundedCornerShape(24.dp)),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
    }
}

/** The background of a screen, clear of the system bars. The content is centred on tablets. */
@Composable
fun Screen(content: @Composable ColumnScope.() -> Unit) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding()
    ) {
        Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(), content = content)
    }
}

/** A [Screen] whose content scrolls. */
@Composable
fun ScrollingScreen(spacing: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) = Screen {
    Column(
        verticalArrangement = Arrangement.spacedBy(spacing),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = EDGE, end = EDGE, top = 8.dp, bottom = 24.dp),
        content = content
    )
}

/** The way back and, below, the name of the screen. */
@Composable
fun Header(title: String, back: String, onBack: () -> Unit) {
    Column {
        BackButton(back, onClick = onBack)
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() }
        )
    }
}

@Composable
fun BackButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(start = 0.dp, end = 12.dp),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Icon(painterResource(R.drawable.ic_back), contentDescription = null, modifier = Modifier.size(24.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A block of free content. */
@Composable
fun MainCard(content: @Composable ColumnScope.() -> Unit) = Group {
    Column(
        modifier = Modifier.padding(EDGE),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

/** A block of rows, with an optional name above. */
@Composable
fun Group(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        title?.let { GroupTitle(it) }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(MaterialTheme.colorScheme.surface),
                content = content
            )
        }
    }
}

@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.padding(horizontal = 4.dp).semantics { heading() }
    )
}

/** Between two rows. [start] leaves the icons out of it. */
@Composable
fun RowDivider(start: Dp = EDGE) {
    HorizontalDivider(
        thickness = 0.7.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = start)
    )
}

val ICON_ROW_INSET = 58.dp

/** What is at the end of a row, to tell what pressing it does. */
enum class RowEnd(@DrawableRes val icon: Int) {
    OPENS(R.drawable.ic_forward), CHOOSES(R.drawable.ic_choose), LEAVES(R.drawable.ic_external)
}

@Composable
fun GroupRow(
    title: String,
    @DrawableRes icon: Int? = null,
    detail: String? = null,
    value: String? = null,
    end: RowEnd? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val valueBelow = value != null && largeText
    RowFrame(Modifier.clickable(enabled = enabled, role = role, onClick = onClick).alpha(if (enabled) 1f else 0.5f)) {
        icon?.let { IconTile(it) }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = mutedColor) }
            if (valueBelow) Text(value.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = mutedColor)
        }
        value?.takeUnless { valueBelow }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                color = mutedColor,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 180.dp)
            )
        }
        end?.let {
            Icon(painterResource(it.icon), contentDescription = null, tint = mutedColor, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun RowFrame(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
            .heightIn(min = 54.dp)
            .padding(horizontal = EDGE, vertical = 10.dp),
        content = content
    )
}

/** An icon on a tinted square. */
@Composable
fun IconTile(@DrawableRes icon: Int) = Tile {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
}

@Composable
fun Tile(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSecondaryContainer) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
        ) { content() }
    }
}

/** A row that opens a menu with everything there is to choose from. */
@Composable
fun <T> PickerRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        GroupRow(
            title = label,
            icon = icon,
            value = options.firstOrNull { it.first == selected }?.second.orEmpty(),
            end = RowEnd.CHOOSES,
            enabled = enabled,
            role = Role.DropdownList,
            onClick = { open = true }
        )
        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(end = EDGE)) {
            DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
                options.forEach { (value, text) ->
                    val chosen = value == selected
                    DropdownMenuItem(
                        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
                        trailingIcon = {
                            if (chosen) {
                                Icon(
                                    painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        onClick = {
                            open = false
                            onSelect(value)
                        },
                        modifier = Modifier.semantics { this.selected = chosen }
                    )
                }
            }
        }
    }
}

@Composable
fun SwitchRow(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    RowFrame(Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            thumbContent = {}, // keeps the same size on and off
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = filledButton,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = if (dark) Color(0xFF636366) else Color(0xFFAEAEB2),
                uncheckedBorderColor = Color.Transparent,
            )
        )
    }
}

/** Two or three options side by side. */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, enabled: Boolean, onSelect: (T) -> Unit) {
    val track = if (dark) Color(0xFF1C1C1E) else Color(0xFFE4E4EA)
    val thumb = if (dark) Color(0xFF55555A) else Color.White
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(track)
            .alpha(if (enabled) 1f else 0.5f)
    ) {
        BoxWithConstraints(modifier = Modifier.matchParentSize().padding(3.dp)) {
            val width = maxWidth / options.size
            val start by animateDpAsState(width * index, label = "segment")
            Box(
                modifier = Modifier
                    .offset(x = start)
                    .width(width)
                    .fillMaxHeight()
                    .shadow(2.dp, RoundedCornerShape(11.dp))
                    .background(thumb, RoundedCornerShape(11.dp))
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.selectableGroup()) {
            options.forEach { (value, text) ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = value == selected, enabled = enabled, role = Role.Tab) { onSelect(value) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/** The main action of a screen. */
@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = ControlShape,
        colors = ButtonDefaults.buttonColors(containerColor = filledButton, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 52.dp)
    ) { Text(text, textAlign = TextAlign.Center) }
}

@Composable
fun SoftButton(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = if (small) RoundedCornerShape(50) else ControlShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (small) 6.dp else 12.dp),
        modifier = modifier.heightIn(min = if (small) 36.dp else 52.dp)
    ) {
        icon?.let { Icon(painterResource(it), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp)) }
        Text(text, style = if (small) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Fields are a plain grey shape, without lines. */
@Composable
fun fieldColors() = MaterialTheme.colorScheme.surfaceVariant.let { fill ->
    TextFieldDefaults.colors(
        focusedContainerColor = fill,
        unfocusedContainerColor = fill,
        disabledContainerColor = fill,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
    )
}

/** Something to bear in mind about what is on screen. */
@Composable
fun Warning(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = warningColor)
