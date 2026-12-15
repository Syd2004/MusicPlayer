package com.veritas.musicplayer.library

import org.junit.Assert.assertEquals
import org.junit.Test

class IdentityResolverTest {

    private val songA = ExistingSongRef(id = 1L, uuid = "uuid-1", path = "/music/a.mp3")
    private val songB = ExistingSongRef(id = 2L, uuid = "uuid-2", path = "/music/b.mp3")
    private val songNoId = ExistingSongRef(id = 3L, uuid = null, path = "/music/c.mp3")

    @Test
    fun resolve_allSevenIdentityCases() {
        // Case 1: File has UUID, and song with that UUID is at this path -> UpdateSameSong
        assertEquals(
            IdentityResolution.UpdateSameSong(songA),
            IdentityResolver.resolve(
                filePath = "/music/a.mp3",
                fileUuid = "uuid-1",
                existingByUuid = songA,
                existingByPath = songA,
                uuidTargetFileExists = true,
            ),
        )

        // Case 2: UUID matches song at different path whose file still exists -> DuplicateId
        assertEquals(
            IdentityResolution.DuplicateId(conflictingSong = songA, existingAtCurrentPath = songB),
            IdentityResolver.resolve(
                filePath = "/music/b.mp3",
                fileUuid = "uuid-1",
                existingByUuid = songA,
                existingByPath = songB,
                uuidTargetFileExists = true,
            ),
        )

        // Case 3: UUID matches song at different path whose file is gone -> Moved
        assertEquals(
            IdentityResolution.Moved(song = songA, newPath = "/music/moved.mp3"),
            IdentityResolver.resolve(
                filePath = "/music/moved.mp3",
                fileUuid = "uuid-1",
                existingByUuid = songA,
                existingByPath = null,
                uuidTargetFileExists = false,
            ),
        )

        // Case 4: UUID found nowhere, song exists at this path -> AdoptUuid
        assertEquals(
            IdentityResolution.AdoptUuid(song = songNoId, newUuid = "uuid-new"),
            IdentityResolver.resolve(
                filePath = "/music/c.mp3",
                fileUuid = "uuid-new",
                existingByUuid = null,
                existingByPath = songNoId,
                uuidTargetFileExists = false,
            ),
        )

        // Case 5: UUID found nowhere, no song at this path -> NewSong
        assertEquals(
            IdentityResolution.NewSong(uuid = "uuid-brand-new"),
            IdentityResolver.resolve(
                filePath = "/music/new.mp3",
                fileUuid = "uuid-brand-new",
                existingByUuid = null,
                existingByPath = null,
                uuidTargetFileExists = false,
            ),
        )

        // Case 6: No UUID in file, song exists at this path -> MissingIdInFile
        assertEquals(
            IdentityResolution.MissingIdInFile(song = songA),
            IdentityResolver.resolve(
                filePath = "/music/a.mp3",
                fileUuid = null,
                existingByUuid = null,
                existingByPath = songA,
                uuidTargetFileExists = false,
            ),
        )

        // Case 7: No UUID in file, no song at this path -> NewSongNoId
        assertEquals(
            IdentityResolution.NewSongNoId,
            IdentityResolver.resolve(
                filePath = "/music/noid.mp3",
                fileUuid = "   ",
                existingByUuid = null,
                existingByPath = null,
                uuidTargetFileExists = false,
            ),
        )
    }
}
