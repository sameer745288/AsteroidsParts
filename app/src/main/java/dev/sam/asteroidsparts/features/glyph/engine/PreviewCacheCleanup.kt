package dev.sam.asteroidsparts.features.glyph.engine

import java.io.File

/** Shared process-local first-use sweep. Never remove a snapshot created by a
 * live preview or generator in this process, nor unrelated cache entries. */
internal class PreviewCacheCleanup {
    private var prepared = false
    private val owned = Regex("glyph-(preview-[0-9a-f-]{36}\\.wav|alert-[0-9a-f-]{36}\\.tone|import-[0-9]+\\.tmp)")

    @Synchronized fun prepare(cache: File) {
        if (prepared) return
        cache.listFiles()?.filter { it.isFile && owned.matches(it.name) }?.forEach { it.delete() }
        prepared = true
    }
}

internal val previewCacheCleanup = PreviewCacheCleanup()
