package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaArtworkPolicyTest {
    @Test fun usesFirstAvailableArtworkCandidate() {
        assertEquals("album", MediaArtworkPolicy.firstAvailable(
            { "album" }, { "art" }, { "icon" }
        ))
    }

    @Test fun fallsBackWhenEarlierArtworkCandidateIsMissingOrThrows() {
        assertEquals("display-icon", MediaArtworkPolicy.firstAvailable<String>(
            { null }, { throw IllegalStateException("unsupported metadata") },
            { "display-icon" }
        ))
    }

    @Test fun skipsUnavailableArtworkCandidatesAndUsesTheNextUsableOne() {
        assertEquals("display-icon", MediaArtworkPolicy.firstAvailable(
            { "recycled-bitmap" }, { "display-icon" },
            isUsable = { it != "recycled-bitmap" }
        ))
    }

    @Test fun treatsAThrowingUsabilityCheckAsAnUnavailableCandidate() {
        assertEquals("fallback", MediaArtworkPolicy.firstAvailable(
            { "broken" }, { "fallback" },
            isUsable = { if (it == "broken") throw IllegalStateException("bitmap unavailable") else true }
        ))
    }

    @Test fun onlyCurrentArtworkTransitionMayApplyAnimationFrames() {
        org.junit.Assert.assertTrue(MediaArtworkTransitionPolicy.shouldApplyFrame(true))
        org.junit.Assert.assertFalse(MediaArtworkTransitionPolicy.shouldApplyFrame(false))
    }

    @Test fun returnsNullWhenNoArtworkCandidateCanBeRead() {
        assertNull(MediaArtworkPolicy.firstAvailable<String>(
            { null }, { throw IllegalArgumentException("bad metadata") }
        ))
    }

    @Test fun returnsNullWhenEveryArtworkCandidateIsRejected() {
        assertNull(MediaArtworkPolicy.firstAvailable(
            { "recycled" }, { "also-recycled" },
            isUsable = { false }
        ))
    }
}
