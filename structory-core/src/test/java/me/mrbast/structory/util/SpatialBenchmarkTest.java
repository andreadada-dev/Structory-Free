package me.mrbast.structory.util;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SpatialBenchmarkTest {
 @Test void syntheticIndexBenchmarkCompletesWithoutWorldAccess(){assertTrue(SpatialBenchmarkCommand.measure().contains("20000/20000 hits"));}
}
