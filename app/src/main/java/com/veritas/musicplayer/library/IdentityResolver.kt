package com.veritas.musicplayer.library

enum class FileIssueType {
    NO_SONG_ID,
    DUPLICATE_SONG_ID,
    UNREADABLE,
}

data class ExistingSongRef(
    val id: Long,
    val uuid: String?,
    val path: String,
)

sealed interface IdentityResolution {
    /** Case 1: File has UUID, and a song with that UUID is already at this path. */
    data class UpdateSameSong(val song: ExistingSongRef) : IdentityResolution

    /** Case 2: UUID matches a song at a different path whose file still exists. Path-only, flagged. */
    data class DuplicateId(
        val conflictingSong: ExistingSongRef,
        val existingAtCurrentPath: ExistingSongRef?,
    ) : IdentityResolution

    /** Case 3: UUID matches a song at a different path whose file is gone. Update path. */
    data class Moved(val song: ExistingSongRef, val newPath: String) : IdentityResolution

    /** Case 4: UUID found nowhere, and a song exists at this path. Adopt UUID. */
    data class AdoptUuid(val song: ExistingSongRef, val newUuid: String) : IdentityResolution

    /** Case 5: UUID found nowhere, and no song at this path. New song with UUID. */
    data class NewSong(val uuid: String) : IdentityResolution

    /** Case 6: No UUID in file, and a song exists at this path. Keep song, flag missing ID. */
    data class MissingIdInFile(val song: ExistingSongRef) : IdentityResolution

    /** Case 7: No UUID in file, and no song at this path. New song without UUID, flagged. */
    data object NewSongNoId : IdentityResolution
}

/**
 * Pure decision function for the 7 song identity cases (Section 5.3.4).
 */
object IdentityResolver {
    fun resolve(
        filePath: String,
        fileUuid: String?,
        existingByUuid: ExistingSongRef?,
        existingByPath: ExistingSongRef?,
        uuidTargetFileExists: Boolean,
    ): IdentityResolution {
        val cleanUuid = fileUuid?.trim()?.takeIf { it.isNotEmpty() }

        if (cleanUuid == null) {
            return if (existingByPath != null) {
                IdentityResolution.MissingIdInFile(existingByPath)
            } else {
                IdentityResolution.NewSongNoId
            }
        }

        if (existingByUuid != null) {
            if (existingByUuid.path == filePath) {
                return IdentityResolution.UpdateSameSong(existingByUuid)
            }
            return if (uuidTargetFileExists) {
                IdentityResolution.DuplicateId(
                    conflictingSong = existingByUuid,
                    existingAtCurrentPath = existingByPath,
                )
            } else {
                IdentityResolution.Moved(
                    song = existingByUuid,
                    newPath = filePath,
                )
            }
        }

        return if (existingByPath != null) {
            IdentityResolution.AdoptUuid(existingByPath, cleanUuid)
        } else {
            IdentityResolution.NewSong(cleanUuid)
        }
    }
}
