package dev.sam.asteroidsparts.features.glyph.data

/** Keyed by ContactsContract LOOKUP_KEY; no phone numbers or names are persisted. */
internal data class ContactCallRule(val pattern: String, val reverse: Boolean)
