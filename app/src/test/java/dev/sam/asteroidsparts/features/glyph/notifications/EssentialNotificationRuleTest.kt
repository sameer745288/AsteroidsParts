package dev.sam.asteroidsparts.features.glyph.notifications

import dev.sam.asteroidsparts.features.glyph.data.EssentialNotificationRule
import org.junit.Test

class EssentialNotificationRuleTest {
    @Test fun appOnlyUsesExactPackage() {
        val rule = EssentialNotificationRule("a", "Mail", listOf("org.example.mail"))
        check(rule.matches("org.example.mail", emptyList()))
        check(!rule.matches("org.example.mail.other", listOf("Mail")))
    }

    @Test fun keywordOnlyUsesCaseInsensitiveSubstring() {
        val rule = EssentialNotificationRule("a", "Urgent", keywords = listOf("urgent", "priority"))
        check(rule.matches("any.app", listOf("An URGENT update")))
        check(rule.matches("other.app", listOf("High priority")))
        check(!rule.matches("any.app", emptyList()))
    }

    @Test fun populatedFieldsMustBothMatch() {
        val rule = EssentialNotificationRule("a", "Work", listOf("mail.app", "chat.app"), listOf("urgent"))
        check(rule.matches("chat.app", listOf("Urgent")))
        check(!rule.matches("chat.app", listOf("Hello")))
        check(!rule.matches("other.app", listOf("Urgent")))
    }

    @Test fun invalidRulesNeverMatch() {
        listOf(EssentialNotificationRule("a", "Everything"),
            EssentialNotificationRule("a", "", listOf("mail.app")),
            EssentialNotificationRule("", "Mail", listOf("mail.app")),
            EssentialNotificationRule("a", "Blank keyword", keywords = listOf(" "))
        ).forEach { check(!it.matches("mail.app", listOf("anything"))) }
    }
}
