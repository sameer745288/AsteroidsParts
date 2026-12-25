
package dev.sam.asteroidsparts.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.MainSwitchTitle
import dev.sam.asteroidsparts.ui.theme.PageTitleFont
import dev.sam.asteroidsparts.ui.theme.PageTitleWeight
import dev.sam.asteroidsparts.ui.theme.settingsMasterOff
import dev.sam.asteroidsparts.ui.theme.settingsMasterOffContent
import dev.sam.asteroidsparts.ui.theme.settingsMasterOn
import dev.sam.asteroidsparts.ui.theme.settingsMasterOnContent
import dev.sam.asteroidsparts.ui.theme.settingsNavigationBackground
import dev.sam.asteroidsparts.ui.theme.settingsNavigationContent
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(
    title: String,
    onBack: (() -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior()


    Scaffold(
        modifier = Modifier.nestedScroll(
            scrollBehavior.nestedScrollConnection
        ),
        containerColor = MaterialTheme.colorScheme.settingsPageBackground,
        topBar = {
            LargeTopAppBar(
                title = { SettingsPageTitle(title) },
                navigationIcon = {
                    if (onBack != null) {
                        SettingsBackButton(onClick = onBack)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.settingsPageBackground,
                    scrolledContainerColor =
                        MaterialTheme.colorScheme.settingsPageBackground
                ),
                scrollBehavior = scrollBehavior
            )
        },
        content = content
    )
}

/** Keeps the size of the bar it is in. */
@Composable
fun SettingsPageTitle(title: String, maxLines: Int = Int.MAX_VALUE) = Text(title,
    fontFamily = PageTitleFont, fontWeight = PageTitleWeight, maxLines = maxLines,
    overflow = TextOverflow.Ellipsis)

@Composable
fun SettingsBackButton(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.padding(start = 8.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = colors.settingsNavigationBackground,
            contentColor = colors.settingsNavigationContent
        )
    ) {
        SettingsArrow(back = true)
    }
}

@Composable
fun SettingsArrow(back: Boolean = false) {
    val color = LocalContentColor.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Canvas(
        modifier = Modifier
            .size(24.dp)
            .then(
                if (back) Modifier.semantics {
                    contentDescription = "Navigate back"
                } else Modifier
            )
    ) {
        val w = size.width
        val h = size.height

        fun x(value: Float): Float =
            if (rtl) w * (1f - value) else w * value

        val stroke = 2.dp.toPx()

        if (back) {
            drawLine(
                color, Offset(x(.2f), h * .5f),
                Offset(x(.8f), h * .5f), stroke,
                StrokeCap.Round
            )
            drawLine(
                color, Offset(x(.2f), h * .5f),
                Offset(x(.5f), h * .2f), stroke,
                StrokeCap.Round
            )
            drawLine(
                color, Offset(x(.2f), h * .5f),
                Offset(x(.5f), h * .8f), stroke,
                StrokeCap.Round
            )
        } else {
            drawLine(
                color, Offset(x(.4f), h * .25f),
                Offset(x(.65f), h * .5f), stroke,
                StrokeCap.Round
            )
            drawLine(
                color, Offset(x(.65f), h * .5f),
                Offset(x(.4f), h * .75f), stroke,
                StrokeCap.Round
            )
        }
    }
}

fun preferenceShape(
    index: Int,
    count: Int
): RoundedCornerShape {
    val top = if (index == 0) 24.dp else 4.dp
    val bottom = if (index == count - 1) 24.dp else 4.dp

    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom
    )
}

@Composable
fun SettingsGroup(
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(
                    start = 16.dp,
                    top = 12.dp,
                    bottom = 10.dp
                )
            )
        }
        content()
    }
}

@Composable
fun SettingsPreference(
    title: String,
    summary: String,
    index: Int = 0,
    count: Int = 1,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(preferenceShape(index, count))
            .background(
                MaterialTheme.colorScheme.settingsPreferenceBackground
            )
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PreferenceText(
            title = title,
            summary = summary,
            enabled = enabled,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(16.dp))
        SettingsArrow()
    }
}

@Composable
fun SwitchPreference(
    title: String,
    summary: String,
    checked: Boolean,
    index: Int = 0,
    count: Int = 1,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(preferenceShape(index, count))
            .background(
                MaterialTheme.colorScheme.settingsPreferenceBackground
            )
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PreferenceText(
            title = title,
            summary = summary,
            enabled = enabled,
            modifier = Modifier.weight(1f)
        )

        Spacer(Modifier.width(16.dp))

        SettingsSwitch(checked = checked, enabled = enabled)
    }
}

@Composable
private fun PreferenceText(
    title: String,
    summary: String,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val alpha = if (enabled) 1f else 0.38f

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(
                alpha = alpha
            )
        )

        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                alpha = alpha
            )
        )
    }
}

/** The switch that turns a whole page on or off. */
@Composable
fun MainSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    offColor: Color = MaterialTheme.colorScheme.settingsMasterOff,
) {
    val colors = MaterialTheme.colorScheme
    val on = checked && enabled
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = if (on) colors.settingsMasterOn else offColor,
        contentColor = if (on) colors.settingsMasterOnContent else colors.settingsMasterOffContent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange
                )
                .heightIn(min = 68.dp)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MainSwitchTitle,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            SettingsSwitch(checked = checked, enabled = enabled)
        }
    }
}

/** The switch of every page, with a tick when on and a cross when off. */
@Composable
fun SettingsSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onCheckedChange: ((Boolean) -> Unit)? = null
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            val color = LocalContentColor.current

            Canvas(modifier = Modifier.size(16.dp)) {
                val w = size.width
                val h = size.height
                val stroke = 1.8.dp.toPx()

                if (checked) {
                    drawLine(
                        color,
                        Offset(w * .15f, h * .5f),
                        Offset(w * .4f, h * .75f),
                        stroke,
                        StrokeCap.Round
                    )

                    drawLine(
                        color,
                        Offset(w * .4f, h * .75f),
                        Offset(w * .85f, h * .25f),
                        stroke,
                        StrokeCap.Round
                    )
                } else {
                    drawLine(
                        color,
                        Offset(w * .25f, h * .25f),
                        Offset(w * .75f, h * .75f),
                        stroke,
                        StrokeCap.Round
                    )

                    drawLine(
                        color,
                        Offset(w * .75f, h * .25f),
                        Offset(w * .25f, h * .75f),
                        stroke,
                        StrokeCap.Round
                    )
                }
            }
        }
    )
}
