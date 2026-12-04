package com.dialplate.cgmbridge.core

object PackageMatcher {

    fun parseRules(rawRulesCsv: String): List<String> =
        rawRulesCsv.split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun normalize(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return when {
            t.endsWith(".*") -> t.dropLast(1)
            t.endsWith("*") -> t.dropLast(1)
            else -> "$t\u0000"
        }
    }

    fun matchesNormalized(packageName: String, normalizedRule: String): Boolean {
        if (normalizedRule.isEmpty()) return false
        return if (normalizedRule.endsWith('\u0000')) {
            packageName == normalizedRule.dropLast(1)
        } else {
            packageName.startsWith(normalizedRule)
        }
    }

    fun matches(packageName: String, rawRule: String): Boolean =
        matchesNormalized(packageName, normalize(rawRule))

    fun matchesAny(packageName: String, rawRulesCsv: String): Boolean =
        parseRules(rawRulesCsv).any { matches(packageName, it) }
}
