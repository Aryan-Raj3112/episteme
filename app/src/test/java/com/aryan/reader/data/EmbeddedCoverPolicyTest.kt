package com.aryan.reader.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedCoverPolicyTest {

    @Test
    fun keepsAReasonableOriginalCoverByteForByte() {
        assertTrue(
            canStoreEmbeddedCoverDirectly(
                byteCount = 900_000,
                width = 1600,
                height = 2400,
            )
        )
        assertTrue(
            canStoreEmbeddedCoverDirectly(
                byteCount = DIRECT_EMBEDDED_COVER_MAX_BYTES.toInt(),
                width = EMBEDDED_COVER_ORIGINAL_MAX_DIMENSION,
                height = EMBEDDED_COVER_ORIGINAL_MAX_DIMENSION,
            )
        )
    }

    @Test
    fun reencodesOversizedBytesOrDimensions() {
        assertFalse(
            canStoreEmbeddedCoverDirectly(
                byteCount = DIRECT_EMBEDDED_COVER_MAX_BYTES.toInt() + 1,
                width = 1600,
                height = 2400,
            )
        )
        assertFalse(
            canStoreEmbeddedCoverDirectly(
                byteCount = 500_000,
                width = EMBEDDED_COVER_ORIGINAL_MAX_DIMENSION + 1,
                height = 2400,
            )
        )
        assertFalse(
            canStoreEmbeddedCoverDirectly(
                byteCount = 500_000,
                width = 1600,
                height = EMBEDDED_COVER_ORIGINAL_MAX_DIMENSION + 1,
            )
        )
    }

    @Test
    fun rejectsEmptyOrInvalidDimensions() {
        assertFalse(canStoreEmbeddedCoverDirectly(byteCount = 0, width = 1200, height = 1800))
        assertFalse(canStoreEmbeddedCoverDirectly(byteCount = 1000, width = 0, height = 1800))
        assertFalse(canStoreEmbeddedCoverDirectly(byteCount = 1000, width = 1200, height = 0))
    }
}
