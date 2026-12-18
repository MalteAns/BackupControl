package de.malteans.backup_control.backup.domain

import kotlinx.serialization.Serializable

@Serializable
enum class BackupStatus {
    SUCCESS,
    WARNING,
    ERROR,
}
