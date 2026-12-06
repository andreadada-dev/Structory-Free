package me.mrbast.structory.version;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VersionResolverTest {
    @Test void modernPaperVersionFamiliesSelectLatestAdapter() {
        for (String version : new String[] {
                "1.19.4-R0.1-SNAPSHOT",
                "1.20.6-R0.1-SNAPSHOT",
                "1.21.11-R0.1-SNAPSHOT",
                "26.1-R0.1-SNAPSHOT",
                "26.1.2.build.63-stable",
                "26.2.build.123-stable",
                "26.3.build.258-stable",
                "26.3"
        }) {
            assertEquals(VersionLatest.class, Version.resolveAdapterClass(version).orElseThrow(), version);
        }
    }

    @Test void legacyVersionsRetainOriginalAdapter() {
        for (String version : new String[] {"1.17.1-R0.1-SNAPSHOT", "1.18.2-R0.1-SNAPSHOT"}) {
            assertEquals(Version1718.class, Version.resolveAdapterClass(version).orElseThrow(), version);
        }
    }

    @Test void futureOrMalformedVersionsAreNotAutoCertified() {
        for (String version : new String[] {
                "1.16.5-R0.1-SNAPSHOT", "1.22-R0.1-SNAPSHOT",
                "26.4-rc1", "27.1.build.1-stable", "126.3",
                "26.30", "1.210", "", "unexpected"
        }) {
            assertTrue(Version.resolveAdapterClass(version).isEmpty(), version);
        }
        assertTrue(Version.resolveAdapterClass(null).isEmpty());
    }
}
