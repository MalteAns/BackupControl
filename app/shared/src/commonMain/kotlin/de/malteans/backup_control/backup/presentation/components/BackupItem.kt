package de.malteans.backup_control.backup.presentation.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import backupcontrol.app.shared.generated.resources.Res
import backupcontrol.app.shared.generated.resources.duration
import de.malteans.backup_control.backup.domain.Backup
import de.malteans.backup_control.backup.domain.BackupStatus
import org.jetbrains.compose.resources.stringResource

@Composable
fun BackupItem(
    backup: Backup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        onClick = onClick,
        enabled = backup.status != null,
        colors = when (backup.status) {
            BackupStatus.ERROR -> CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
            BackupStatus.WARNING -> CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            else -> CardDefaults.elevatedCardColors()
        },
        modifier = modifier
    ) {
        ListItem(
            headlineContent = { Text(backup.startTime?.date.toString()) },
            supportingContent = {
                Text(
                    text = "${stringResource(Res.string.duration)}: ${backup.duration?.formatDuration()?.asString() ?: "—"}",
                )
            },
            leadingContent = {
                Icon(
                    imageVector = when (backup.status) {
                        BackupStatus.SUCCESS -> Icons.Outlined.CheckCircle
                        BackupStatus.WARNING -> Icons.Outlined.Warning
                        BackupStatus.ERROR -> Icons.Outlined.ErrorOutline
                        null -> Icons.Outlined.HourglassEmpty
                    },
                    contentDescription = null
                )
            },
            trailingContent = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null
                )
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = LocalContentColor.current,
                leadingContentColor = LocalContentColor.current,
                trailingContentColor = LocalContentColor.current,
            ),
        )
    }
}
