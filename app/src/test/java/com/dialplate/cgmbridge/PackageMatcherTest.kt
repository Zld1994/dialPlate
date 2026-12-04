package com.dialplate.cgmbridge

import com.dialplate.cgmbridge.core.PackageMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageMatcherTest {

    @Test
    fun exactRuleMatchesOnlyExactPackage() {
        assertTrue(PackageMatcher.matches("com.ottai.tag", "com.ottai.tag"))
        assertFalse(PackageMatcher.matches("com.ottai.tag2", "com.ottai.tag"))
        assertFalse(PackageMatcher.matches("com.ottai.tag.professional", "com.ottai.tag"))
    }

    @Test
    fun dotStarRuleMatchesSubPackagesWithoutFalsePrefixOverlap() {
        assertTrue(PackageMatcher.matches("com.ottai.tag", "com.ottai.*"))
        assertTrue(PackageMatcher.matches("com.ottai.seas", "com.ottai.*"))
        assertTrue(PackageMatcher.matches("com.ottai.tag.professional", "com.ottai.*"))
        assertFalse(PackageMatcher.matches("com.ottaix.tag", "com.ottai.*"))
    }

    @Test
    fun bareStarRuleMatchesBaseAndSuffixVariants() {
        assertTrue(PackageMatcher.matches("com.microtech.aidexx", "com.microtech.aidexx*"))
        assertTrue(PackageMatcher.matches("com.microtech.aidexx.mgdl", "com.microtech.aidexx*"))
        assertFalse(PackageMatcher.matches("com.microtech.other", "com.microtech.aidexx*"))
    }

    @Test
    fun matchesAnyHandlesCommaSeparatedAndBlankRules() {
        val rules = "com.ottai.*, com.microtech.aidexx*"
        assertTrue(PackageMatcher.matchesAny("com.ottai.tag", rules))
        assertTrue(PackageMatcher.matchesAny("com.microtech.aidexx.mgdl", rules))
        assertFalse(PackageMatcher.matchesAny("com.sisensing.sisensingcgm", rules))
        assertFalse(PackageMatcher.matchesAny("com.ottai.tag", ""))
    }
}
