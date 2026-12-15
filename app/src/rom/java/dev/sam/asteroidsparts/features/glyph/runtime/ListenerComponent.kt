package dev.sam.asteroidsparts.features.glyph.runtime

import android.content.ComponentName
import android.content.Context

internal fun listenerComponent(context: Context) = ComponentName(context, dev.sam.asteroidsparts.features.glyph.runtime.RomNotificationListener::class.java)
